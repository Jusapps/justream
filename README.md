<p align="center">
  <img src="docs/brand/feature-graphic-1024x500.png" alt="Justream: your videos, without the noise. No ads. No account needed." width="760">
</p>

<p align="center">
  <a href="https://github.com/Jusapps/justream/releases/latest"><img src="https://img.shields.io/badge/release-v5.6.2-e0305a" alt="Latest release: v5.6.2"></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B-3ddc84?logo=android&logoColor=white" alt="Android 7.0 or newer">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licence-GPL--3.0-blue" alt="Licence: GPL-3.0"></a>
  <a href="https://codeberg.org/NullPointerException/PipePipe"><img src="https://img.shields.io/badge/fork%20of-PipePipe-ff8a5c" alt="A fork of PipePipe"></a>
</p>

<p align="center">
  <b>A calm, lightweight video app for YouTube, BiliBili and NicoNico.</b><br>
  No ads, no account, no Google Play services needed. Justream is a fork of
  <a href="https://codeberg.org/NullPointerException/PipePipe">PipePipe</a>, itself built on
  <a href="https://github.com/TeamNewPipe/NewPipe">NewPipe</a>, with a redesigned look and a few extras of its own.
</p>

<p align="center">
  <a href="https://github.com/Jusapps/justream/releases/latest"><b>Download the latest APK</b></a> ·
  <a href="#features">Features</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#build-from-source">Build from source</a>
</p>

---

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/1-home.png" width="200" alt="For you, with the mini player"><br><sub><b>For you</b><br>with the mini player</sub></td>
    <td align="center"><img src="docs/screenshots/2-search.png" width="200" alt="Search results"><br><sub><b>Search</b><br>videos, channels, playlists</sub></td>
    <td align="center"><img src="docs/screenshots/3-player.png" width="200" alt="The video page and player"><br><sub><b>Player</b><br>quality, speed, queue, SponsorBlock</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/4-menu.png" width="200" alt="The menu: services and sections"><br><sub><b>Menu</b><br>services and sections</sub></td>
    <td align="center"><img src="docs/screenshots/5-tuck.png" width="200" alt="The mini player tucked away at the side"><br><sub><b>Tuck away</b><br>the mini player keeps playing</sub></td>
    <td></td>
  </tr>
</table>

<sub>Screenshots are from an emulator with a fresh install, showing the Blender Studio open movies.</sub>

## Features

### New in Justream
- **A redesigned look:** a floating search pill and bottom bar, one type scale on the golden ratio set in Inter, and a soft frosted border around dialogs, menus and floating bars. The search field grows smoothly out of the home pill.
- **A mini player that stays out of the way:** it floats between the search pill and the bottom bar, stays above the keyboard, and can be flung to the side of the screen, where it keeps playing behind a small tab. The pop-up player over other apps docks and tucks away the same way.
- **For you:** a home feed built from your own past searches, kept on the phone.
- **Shorts:** a full-screen vertical player you swipe through, and a Shorts filter in YouTube search.
- **Android Auto:** audio in the car, and video on the car's screen while parked. Video stops as soon as the car moves.
- **Sturdier YouTube playback:** falls back to other YouTube player clients when one is blocked, and starts the video before related videos and likes have loaded.
- **Small fixes:** replay after a video ends works on the first tap, and search tells "something went wrong" apart from "no results".

### From PipePipe and NewPipe
- **Several services:** YouTube, BiliBili and NicoNico, with live streams and live chat, and danmaku-style bullet comments where the service has them.
- **Play your way:** in the background with the screen off, in a pop-up window over other apps, or full screen; a play queue, playback speed, quality and audio-track choice, and a sleep timer.
- **SponsorBlock** skips sponsor segments, intros and other marked parts of YouTube videos. **DeArrow** (off by default) swaps clickbait titles and thumbnails for community ones.
- **Subscriptions without an account:** a feed of new videos from channels you follow, kept on the phone, with import and export.
- **Downloads** of video, audio and subtitles.
- **Local playlists and watch history**, and backup and restore of all of it.
- **Cast to another device** running the app on the same network, and **Android TV** support.
- **Plugins** (off by default) from repositories you add.

## Privacy

- **No account, no ads, no analytics, and no Google Play services needed.** Subscriptions, playlists, history, searches and settings stay on your phone.
- **Who the app talks to:**
  - the video services themselves (YouTube, BiliBili, NicoNico), to load and play what you open. For YouTube this includes the check Google requires before it serves a video;
  - **SponsorBlock** (`sponsor.ajay.app`, on by default) to find the segments to skip; **DeArrow** uses the same service when you turn it on. Both can be switched off in Settings;
  - plugin repositories, only if you enable plugins.
- **No update checks and no crash reporting in the background.** When something breaks, the app shows the error and you decide whether to share it.

## Report a problem

When something breaks, the error screen offers to send the report by email to **jusresolve@libreda.cc** or to open an [issue on GitHub](https://github.com/Jusapps/justream/issues). You see the report first and nothing is sent unless you choose to.

## Install

1. Download an APK from [Releases](https://github.com/Jusapps/justream/releases/latest) and open it. Your phone may ask you to allow installs from your browser or file manager.
   - `arm64-v8a`: almost all phones from recent years. Pick this one if unsure.
   - `universal`: runs on any device, but is larger.
   - `armeabi-v7a`: older 32-bit phones.
   - `x86_64` / `x86`: emulators, Chromebooks, and [Waydroid](https://waydro.id/) on Linux.
2. Updates install over the previous version and keep your data.

Justream uses its own app ID (`org.jusapps.justream`), so it installs next to PipePipe or NewPipe rather than replacing them.

**Check the APK is genuine.** Every release is signed with the same key. Its SHA-256 certificate fingerprint is:

```
9A:BB:ED:4F:DD:F8:95:89:AB:CC:57:35:04:C3:BF:FC:C6:03:AE:96:EC:17:2E:08:40:21:6E:6F:9F:77:89:6F
```

```bash
apksigner verify --print-certs Justream_5.6.2-arm64-v8a-release.apk   # from Android SDK build-tools
```

## Build from source

Justream is two repositories' worth of code kept as two branches of this one, so each stays a plain fork of its upstream:

| Branch | What | Upstream |
|---|---|---|
| `main` | the app | [PipePipeClient](https://github.com/InfinityLoop1308/PipePipeClient) |
| `extractor` | the library that reads the video services | [PipePipeExtractor](https://github.com/InfinityLoop1308/PipePipeExtractor) |

The app builds the extractor from source, so check both out side by side. You need **JDK 25** and the Android SDK.

```bash
git clone -b main      https://github.com/Jusapps/justream.git PipePipeClient
git clone -b extractor https://github.com/Jusapps/justream.git PipePipeExtractor
cd PipePipeClient
./gradlew assembleRelease
# → app/build/outputs/apk/release/Justream_<version>-<abi>-release.apk
```

- **Signing:** `./release.sh` builds the release APKs (four ABIs plus universal) signed with the key named in `~/.ssh/justream-release.properties`, or the file `JUSTREAM_KEY` points to. Without a key, `assembleRelease` gives unsigned APKs: sign them yourself, or build `./gradlew assembleDebug` to try it out. Neither can update an official release.
- **Low on RAM?** Add `--max-workers=1 -Dorg.gradle.jvmargs="-Xmx3g"` to the Gradle command, or run `MAX_WORKERS=1 ./release.sh`.
- **Working on the fork:** [FORK.md](FORK.md) has the rules that keep upstream merges cheap, the theming map and the release steps.

## Credits

Justream stands on the work of others:

- [NewPipe](https://github.com/TeamNewPipe/NewPipe) and the [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) by Team NewPipe and contributors: GPL-3.0
- [PipePipe](https://codeberg.org/NullPointerException/PipePipe) by InfinityLoop1308 and contributors: GPL-3.0
- [SponsorBlock](https://sponsor.ajay.app/) and [DeArrow](https://dearrow.ajay.app/) by Ajay Ramachandran and contributors; their data is CC BY-NC-SA 4.0
- [ExoPlayer](https://github.com/google/ExoPlayer), [OkHttp](https://github.com/square/okhttp), [Picasso](https://github.com/square/picasso), [Markwon](https://github.com/noties/Markwon), [ACRA](https://github.com/ACRA/acra) and [AndroidX](https://developer.android.com/jetpack): Apache 2.0
- [jsoup](https://jsoup.org/) and [Groupie](https://github.com/lisawray/groupie): MIT
- [Inter](https://rsms.me/inter/) by Rasmus Andersson and [LXGW WenKai](https://github.com/lxgw/LxgwWenKai): SIL Open Font License 1.1

Justream is not affiliated with YouTube, Google, BiliBili or NicoNico, nor with the PipePipe or NewPipe projects.

## Licence

Justream is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License version 3**, as published by the Free Software Foundation. It comes with no warranty. See [LICENSE](LICENSE).

NewPipe and PipePipe are copyright their authors and contributors; their copyright notices are kept in the source files. Justream's own changes are copyright © 2026 Jusapps, under the same licence.
