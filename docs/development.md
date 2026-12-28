# Development

Needs the Android SDK (platform 37) and a JDK 21 in `~/Android/jdk-21` (or `SHOKZ_JDK`).

    . scripts/env.sh
    ./gradlew testDebugUnitTest lintRelease assembleRelease

Install `app/build/outputs/apk/release/app-arm64-v8a-release.apk` on a phone (`x86_64` on an
emulator). Use release builds to judge speed: Compose is slow in debug builds. The build downloads
pinned, checksum-verified yt-dlp and sherpa-onnx releases. sherpa-onnx stays on 1.13.x: 2.x no
longer phonemizes Piper text. Publishing: `releasing.md`.

A local Audiobookshelf-like server is reached from an emulator at `10.0.2.2`. To fake a removable
headset on an emulator:

    adb shell sm set-virtual-disk true
    adb shell sm list-disks                 # e.g. disk:7,424
    adb shell sm partition disk:7,424 public

The screenshots in `screenshots/` use invented songs and books only.

The site is built from `site-template.html` and `locales/` with `python3 scripts/build_site.py` (output in
`build/site`). A new text goes in all five locale files.
