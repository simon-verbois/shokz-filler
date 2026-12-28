#!/usr/bin/env bash
# Signed APKs with the names and checksums the in-app updater expects, in dist/.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
[[ -n "${SHOKZ_KEYSTORE_PATH:-}" || -f .local/signing/release.jks ]] || { echo "The distribution key is missing." >&2; exit 1; }
./gradlew assembleRelease
rm -rf dist
mkdir dist
for abi in arm64-v8a x86_64; do
  name="Shokz-Filler-android-${abi}.apk"
  cp "app/build/outputs/apk/release/app-${abi}-release.apk" "dist/${name}"
  "$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)/apksigner" verify "dist/${name}"
  (cd dist && sha256sum "$name" >"${name}.sha256")
done
ls -l dist
