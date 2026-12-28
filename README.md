# Shokz Filler for Android

Fill a Shokz headset plugged into the phone over USB OTG with music and audiobooks. Companion of
the desktop application, with the same features and file layout, and no shared code.

## Features

- **Music**: Top 100 of your country and of the world, song and playlist search, your YouTube Music
  playlists (sign in), artist pages, sort and filter, listen before sending.
- **Send list**: review and reorder, choose or create a folder; files are numbered after the ones
  already there and copied strictly in playback order.
- **Audiobooks** (Audiobookshelf): one folder per book, one numbered MP3 per chapter, optional
  offline Piper announcement (8 voices, downloaded on first use), preview, speed.
- **Headset**: free space, folders, rename, move, confirmed delete, add audio files, listen.
- **Transfers**: 3 downloads, 2 conversions, 1 copy at a time; cancel, retry, resume interrupted
  copies. A file already on the headset is recognised by its source tag, not by its name.
- Settings, mono per source, changelog, guided tour, and self-update from GitHub releases.

Output is MP3 CBR 192 kbps, 44.1 kHz. Nothing on the headset is ever overwritten.

## Limits

- Android may refuse the top folder of some volumes in its picker: choose a folder inside it.
- The queue is lost if Android kills the process; interrupted copies can be resumed afterwards.
- YouTube limits connections that ask too much; wait a while and retry.

## Build

Needs the Android SDK (platform 37) and a JDK 21 in `~/Android/jdk-21` (or `SHOKZ_JDK`).

    . scripts/env.sh
    ./gradlew testDebugUnitTest lintRelease assembleRelease

Install `app/build/outputs/apk/release/app-arm64-v8a-release.apk` on a phone (`x86_64` on an
emulator). Use release builds to judge speed: Compose is slow in debug builds. The build downloads
pinned, checksum-verified yt-dlp and sherpa-onnx releases. Publishing: `docs/releasing.md`.

A local Audiobookshelf-like server is reached from an emulator at `10.0.2.2`. To fake a removable
headset on an emulator:

    adb shell sm set-virtual-disk true
    adb shell sm list-disks                 # e.g. disk:7,424
    adb shell sm partition disk:7,424 public

## License

GPL-3.0, required by [youtubedl-android](https://github.com/yausername/youtubedl-android), which
ships Python, yt-dlp, ffmpeg and QuickJS in the APK. Speech uses
[sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (1.13.x: 2.x no longer phonemizes Piper text).
