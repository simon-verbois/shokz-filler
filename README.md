<a id="readme-top"></a>

<div align="center">
  <a href="https://simon-verbois.github.io/shokz-filler-android/">
    <img src="docs/assets/logo.svg" alt="Shokz Filler for Android logo" width="80" height="80">
  </a>
  <h1>Shokz Filler for Android</h1>
  <p>Fill a Shokz headset plugged into your phone or tablet with music and audiobooks.</p>
  <p>
    <a href="#getting-started"><strong>Get started</strong></a>
    · <a href="https://simon-verbois.github.io/shokz-filler-android/">Website</a>
    · <a href="https://github.com/simon-verbois/shokz-filler-android/issues">Report an issue</a>
  </p>
</div>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="Source license: MIT"></a>
  <a href="#prerequisites"><img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84" alt="Android 8.0 or newer"></a>
  <a href="https://github.com/simon-verbois/shokz-filler-android/releases/latest"><img src="https://img.shields.io/github/v/release/simon-verbois/shokz-filler-android" alt="Latest release"></a>
</p>

<details>
  <summary>Table of contents</summary>

- [About the project](#about-the-project)
- [Getting started](#getting-started)
- [Usage](#usage)
- [Roadmap](#roadmap)
- [Contributing](#contributing)
- [License](#license)
- [Support the project](#support-the-project)
- [Contact](#contact)
- [Acknowledgments](#acknowledgments)

</details>

## About the project

[![Music chart with songs selected, headset content and audiobook list, with demo data](docs/screenshots/overview.webp)](https://simon-verbois.github.io/shokz-filler-android/)

Shokz headsets with MP3 storage only need files, in the right order. This application prepares and
copies them from an Android phone or tablet plugged into the headset over USB OTG, without a
computer. It is the companion of the [desktop application](https://github.com/simon-verbois/shokz-filler),
with the same features and file layout, and no shared code.

- **Music**: Top 100 of your country and of the world, song and playlist search, your YouTube Music
  playlists (sign in), artist pages, sort and filter.
- **Listen before sending**: songs, audiobooks and headset files, with Android's media controls in the
  notification and on the lock screen.
- **Send list**: review and reorder, choose or create a folder; files are numbered after the ones
  already there and copied strictly in playback order.
- **Audiobooks** (Audiobookshelf): one folder per book, one numbered MP3 per chapter, optional
  offline Piper announcement (8 voices, downloaded on first use).
- **Headset**: free space, folders, rename, move, confirmed delete, add audio files, listen.
- **Transfers**: progress, cancel, retry and resume of interrupted copies. A file already on the
  headset is recognised by its source tag, not by its name.
- Phone and tablet layouts, guided tour, and updates from GitHub releases.
- Interface in English, French, Dutch, German and Spanish, following the phone's language.

Output is MP3 CBR 192 kbps, 44.1 kHz. Nothing on the headset is ever overwritten.

### Built with

[Kotlin](https://kotlinlang.org/) · [Jetpack Compose](https://developer.android.com/compose) ·
[youtubedl-android](https://github.com/yausername/youtubedl-android) (yt-dlp, ffmpeg) ·
[sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Piper voices)

## Getting started

### Prerequisites

- A phone or tablet with Android 8.0 or newer and USB OTG.
- A Shokz headset with MP3 storage, such as OpenSwim Pro, its cable and the adapter your phone needs.
- Optional: an Audiobookshelf server, a YouTube Music account for your own playlists.

### Installation

1. From the [latest release](https://github.com/simon-verbois/shokz-filler-android/releases/latest),
   download `Shokz-Filler-android-arm64-v8a.apk` (`x86_64` is for emulators).
2. Open the file and allow your browser or file manager to install applications.
3. Plug the headset in USB mode, open **Headset**, tap **Choose headset** and confirm the folder.

The application is in no store. It checks the GitHub releases itself, verifies the published
SHA-256 and asks before installing; the check can be turned off in Settings.

## Usage

1. In **YT Music**, open a chart or search, and tap **+** on the songs you want.
2. Tap **Send to Shokz**, check the order, choose a folder, confirm.
3. Follow the copies in **Transfers**, then unplug the headset.

<p>
  <img src="docs/screenshots/music.webp" width="240" height="533" alt="Chart with three songs selected">
  <img src="docs/screenshots/headset.webp" width="240" height="533" alt="Headset content with free space, book folders and songs">
  <img src="docs/screenshots/transfers.webp" width="240" height="533" alt="Finished chapter transfers">
</p>

Limits:

- Android may refuse the top folder of some volumes in its picker: choose a folder inside it.
- The queue is lost if Android kills the process; interrupted copies can be resumed afterwards.
- YouTube limits connections that ask too much; wait a while and retry.

## Roadmap

See [open issues](https://github.com/simon-verbois/shokz-filler-android/issues) and
[CHANGELOG.md](CHANGELOG.md).

## Contributing

Report problems in the [issues](https://github.com/simon-verbois/shokz-filler-android/issues) with
your Android version, device and the message shown. To propose a change, set up the project with
[docs/development.md](docs/development.md) and run:

```sh
. scripts/env.sh
./gradlew testDebugUnitTest lintRelease assembleRelease
```

## License

The original Shokz Filler source code is available under the [MIT License](LICENSE).
The combined APK is distributed under [GPL-3.0](LICENSES/GPL-3.0.txt) because it links
[youtubedl-android](https://github.com/yausername/youtubedl-android). Bundled dependencies
retain their own licenses.

## Support the project

If Shokz Filler is useful to you, you can
[buy me a coffee](https://buymeacoffee.com/simonverbois).
Reporting issues, sharing the project and contributing also help.

<a href="https://buymeacoffee.com/simonverbois"><img src="docs/assets/buy-me-a-coffee.png" width="178" height="50" alt="Support the project on Buy Me a Coffee"></a>

## Contact

[Simon Verbois](https://github.com/simon-verbois) ·
[Project issues](https://github.com/simon-verbois/shokz-filler-android/issues)

## Acknowledgments

- [youtubedl-android](https://github.com/yausername/youtubedl-android), [yt-dlp](https://github.com/yt-dlp/yt-dlp) and [FFmpeg](https://ffmpeg.org/).
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) and [Piper](https://github.com/rhasspy/piper) voices.
- [Best-README-Template](https://github.com/othneildrew/Best-README-Template) for the README structure.

<p align="right"><a href="#readme-top">Back to top</a></p>
