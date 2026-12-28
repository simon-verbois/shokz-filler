# Publishing a version

The application is in no store. It is installed once by hand from the GitHub releases of
`simon-verbois/shokz-filler-android`, then updates itself (`update/`).

## Version

`VERSION` is the single source: displayed version and Android `versionCode`
(`year × 1,000,000 + week × 10,000 + number`). Published versions are `YYYY.W.N`; `0.1.0` (code 1)
between them. Every visible change adds a bullet under `## Unreleased` in `CHANGELOG.md`.

## Creating a version

On a clean `main`, run `scripts/release.sh` (tests and lint, version and changelog, tag, push to
Forgejo), then, from the machine holding the signing key:

    scripts/build_release.sh      # signed APKs and checksums in dist/
    scripts/publish_github.sh     # public source and GitHub release

The public repository receives the history without `CLAUDE.md`, the agent folders and `.forgejo`.
`.forgejo/workflows/release.yml` does the same two steps on its own once the secrets below exist and
the variable `SHOKZ_CI_RELEASE` is `true`. It has never run yet.

The updater needs these exact assets: `Shokz-Filler-android-<abi>.apk` and `<name>.sha256`, for
`arm64-v8a` and `x86_64`, and the tag must be the version.

## Signing key

`.local/signing/release.jks` and `signing.properties` (ignored by Git) sign every build.
**Back them up**: without the same key Android refuses to update an installed application.

## Forgejo secrets

| Secret | Content |
|---|---|
| `SHOKZ_KEYSTORE_BASE64` | `release.jks` in base64 |
| `SHOKZ_KEYSTORE_PASSWORD`, `SHOKZ_KEY_ALIAS`, `SHOKZ_KEY_PASSWORD` | from `signing.properties` |
| `GITHUBPAT_TOKEN` | GitHub token with content write access to the public repository |
