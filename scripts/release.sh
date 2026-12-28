#!/usr/bin/env bash
# Dates the changelog, tags YYYY.W.N and pushes; the pipeline builds, signs and publishes.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

[[ "$(git symbolic-ref --quiet --short HEAD)" == main ]] || { echo "Releases are made from main." >&2; exit 1; }
[[ -z "$(git status --porcelain)" ]] || { echo "Commit or remove working-tree changes first." >&2; exit 1; }
git remote get-url origin >/dev/null || { echo "Git remote 'origin' does not exist." >&2; exit 1; }

year="$(date +%G)"
week="$((10#$(date +%V)))"
max=0
while read -r tag; do
  if [[ "$tag" =~ ^${year}\.${week}\.([1-9][0-9]*)$ ]] && ((BASH_REMATCH[1] > max)); then
    max="${BASH_REMATCH[1]}"
  fi
done < <({ git tag --list; git ls-remote --tags --refs origin | sed 's#.*refs/tags/##'; cat VERSION; } | sort -u)
tag="${year}.${week}.$((max + 1))"

awk '/^## Unreleased/ {on=1; next} /^## / {on=0} on && /^- / {found=1} END {exit !found}' CHANGELOG.md || {
  echo "CHANGELOG.md needs entries under '## Unreleased'." >&2
  exit 1
}

source scripts/env.sh
./gradlew testDebugUnitTest lintRelease

printf '%s\n' "$tag" >VERSION
sed -i "s/^## Unreleased.*/## Unreleased\n\n## ${tag} - $(date +%F)/" CHANGELOG.md
git add VERSION CHANGELOG.md
git commit -m "Release ${tag}"
git tag -a "$tag" -m "Release ${tag}"
git push --atomic origin "HEAD:refs/heads/main" "refs/tags/${tag}"
echo "Release ${tag} pushed."
