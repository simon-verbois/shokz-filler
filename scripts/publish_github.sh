#!/usr/bin/env bash
# Publishes the tagged version and dist/ on the public GitHub repository, without the private
# agent and CI files. Needs a signed-in gh or GH_TOKEN and scripts/build_release.sh run before.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
tag="$(tr -d '\r\n' <VERSION)"
repository="simon-verbois/shokz-filler-android"
[[ "$(git rev-parse "${tag}^{commit}")" == "$(git rev-parse HEAD)" ]] || { echo "HEAD is not the ${tag} release." >&2; exit 1; }
ls dist/*.apk >/dev/null

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

gh="$(command -v gh || true)"
if [[ -z "$gh" ]]; then
  version="2.96.0"
  url="https://github.com/cli/cli/releases/download/v${version}"
  curl -fsSL --retry 3 -o "$work/gh_${version}_linux_amd64.tar.gz" "$url/gh_${version}_linux_amd64.tar.gz"
  curl -fsSL --retry 3 "$url/gh_${version}_checksums.txt" |
    grep " gh_${version}_linux_amd64.tar.gz$" | (cd "$work" && sha256sum -c -)
  tar -xzf "$work/gh_${version}_linux_amd64.tar.gz" -C "$work"
  gh="$work/gh_${version}_linux_amd64/bin/gh"
fi

git clone --quiet --no-local . "$work/mirror"
(
  cd "$work/mirror"
  git checkout --quiet -B main "$tag"
  FILTER_BRANCH_SQUELCH_WARNING=1 git filter-branch --force \
    --index-filter 'git rm -r --cached --quiet --ignore-unmatch .agents .claude .forgejo CLAUDE.md' \
    --msg-filter 'grep -viE "^co-authored-by:.*(claude|anthropic|codex|openai|copilot)"' \
    --prune-empty -- main >/dev/null
  git tag -f "$tag" main >/dev/null
  git -c credential.helper= -c credential.helper="!$gh auth git-credential" \
    push --force "https://github.com/${repository}.git" main:main "refs/tags/${tag}"
)

awk -v v="## ${tag} - " 'index($0, v) == 1 {on=1; next} /^## / {on=0} on' CHANGELOG.md >"$work/notes.md"
"$gh" release create "$tag" dist/* --repo "$repository" --verify-tag \
  --title "Shokz Filler for Android ${tag}" --notes-file "$work/notes.md"
