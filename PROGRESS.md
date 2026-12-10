# Justream: progress and open items

*Last updated: 10 December 2026, branch `justream`*

Justream is a YouTube client forked from PipePipe. It aims to be smoother and harder to block than stock PipePipe. Rules for staying mergeable with upstream are in [FORK.md](FORK.md).

## Where things are
| | |
|---|---|
| App | `PipePipeClient`, branch `justream` |
| Extractor | `PipePipeExtractor`, branch `justream`, used as an included build |
| History before the generic rename | branch `fork/main` in both repos |
| Upstream | `origin` = InfinityLoop1308/PipePipeClient and PipePipeExtractor |
| App ID / name | `com.devgear.justream` / Justream |
| Release APK | `app/build/outputs/apk/release/Justream_<ver>-arm64-v8a-release.apk` |

### Build
JDK 25. This machine has 14 GB of RAM, so keep the low-memory flags:
```
export JAVA_HOME=$(ls -d ~/.jdks/jdk-25* | head -1)
KEY_PATH=$HOME/.android/debug.keystore KEY_STORE_PASSWORD=android \
KEY_ALIAS=androiddebugkey KEY_PASSWORD=android \
./gradlew assembleRelease --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process \
  -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=768m"
adb install -r app/build/outputs/apk/release/Justream_*-arm64-v8a-release.apk
```

## Done

### Speed and resilience (extractor and app)
- **Blocked player clients:** when YouTube blocks one player client, the app falls back to another. Secondary requests can no longer fail a video.
- **Progressive loading:** playback starts as soon as the streams are known. Related videos and likes arrive afterwards.
- **Faster first frame:** time from opening a link to the first frame went from about 2.9 s to 1.7–2.2 s on the bench build.
- **Search errors:** "Something went wrong" is now told apart from "No results", with a retry and a hint about VPNs.
- **Shorts search type:** added to the extractor.
- **Measuring:** `~/Documents/PipeFork/tools/measure.sh` reports timings from the `YT_PERF` / `YT_PLAYER` logcat lines.

### Look and feel
- **Theme:** Material 3 "Clean" with neutral surfaces and the Inter font.
- **Accent colours:** one per service. YouTube is coral, BiliBili pink, NicoNico violet, and any unknown service gets coral. Settings take priority, in this order: eye protection (monochrome), then theme plugins, then wallpaper colours.
- **Theming in one place:**
  - `colors_palette.xml`: the palettes.
  - `styles_design.xml`: text, shape and component styles.
  - `design_tokens.xml`: radii, elevation, spacing, alphas, and colours drawn over video.
  - `ui/theme/Surfaces`: backgrounds for views built in code.
  - `ui/theme/ThemeOverlays`: the accent.
  - `util/Motion`: animation.
- **Navigation:** a compact floating bar, centred and only as wide as its items, with the selected tab named. Home and the video page share it, and it hides while you scroll down.
- **Top bar:** a Google-style search field. A menu card pulls down from it and replaces the side drawer.
- **Video page:** a Compose header, big video cards in the feed, and the long-press menu as a bottom sheet.
- **Mini player:** a floating tile you can drag, pinch to resize, and browse underneath.
- **Player controls:**
  - Round, frosted centre buttons and a rounded seek bar.
  - One icon set across the player, the notification and the mini player.
  - Quality, speed, captions, audio language and fit show an icon with a small value label. Press and hold any top-row control to see its name.
- **Logo and splash:** a new logo and an animated splash screen.
- **Motion:** depth transitions between screens, springs and haptic ticks.

### Features
- **Shorts:** a vertical, endless Shorts player. Drag the progress line to seek. Watch history is recorded. A clear message shows when Shorts are hidden.
- **For you:** a tab built only from your past searches, empty if you have none.
- **Comments:** attached pictures show inside the comment; GIFs animate on Android 9 and newer. Tap a picture to see it full screen. Bilibili's http picture links are upgraded to https.
- **Multi-select:** press and hold to select, then drag to select more. The single-item options are under ⋮ → More options.
- **Search filters:** a swipeable bottom sheet with chips.
- **Android Auto:** video plays only while parked, behind a switch.
- **Popup player:** takes the video's shape and defaults to 720p.
- **Upstream prompts off:** `AppConfig.UPSTREAM_PROMPTS = false` turns off PipePipe's updater, announcements and donation prompts.

### Housekeeping
- **Renamed:** PlaYt became Justream, with a new app ID; the old app and its data were removed from the phone.
- **Generic names:** no app name in code or resources. Upstream packages and modules keep their names, so PipePipe changes still merge cleanly.
- **Removed:** Google Cast (TV / Chromecast). The phone never received the TV's network discovery replies, and screen mirroring covers TV playback.

## Open items

### Needs checking
- [ ] **Service accent colours:** not yet seen on the phone, because eye protection is on. Turn it off, then switch between YouTube and BiliBili.
- [ ] **Animated GIFs in comments:** not seen animating yet. Bilibili still pictures work. YouTube comment pictures are untested.
- [ ] **Multi-select:** long-press and drag were tested in search results only. Feed, history, playlists and bookmarks share the code but are untested.
- [ ] **Upstream merge:** try one on `justream` (`git fetch origin && git merge origin/dev`) to confirm conflicts stay small.
- [ ] **Hide-on-scroll on the video page:** check that it doesn't fight the bar's own position when the video sheet is half open.

### Known issues
- [ ] **Rare long stall:** sometimes there are several seconds between fetching a video page and it becoming playable (seen 5 s and 10.8 s). Not reproducible yet. `measure.sh` saves logs of runs over 4 s to `tools/slow-logs/`.
- [ ] **VPN and search:** some searches fail through the phone's VPN, which exits in Singapore. The app now explains this, but it can't fix it.
- [ ] **Stuck media sessions:** sessions were seen stuck as "playing" after an interrupted cast. This may be moot now that Cast is gone. Watch for broken playback after a call or another app takes audio.
- [ ] **No name on ⌄ and Share:** press-and-hold shows no name there, because those buttons already have their own long-press actions.

### Cleanup
- [ ] **Hard-coded colours** remain in the live chat (`ChatAdapter`, `ChatPanelController`), the Android Auto screen (`CarVideo`), and the player seek bar and Shorts gradients. Move them to `design_tokens.xml`.
- [ ] **Unused service themes:** upstream service themes for SoundCloud, PeerTube, media.ccc.de and Bandcamp are unused here. Leave them alone; removing them would only cause merge conflicts.

### Release
- [ ] **Signing:** the app is signed with the debug key. Create a real release key before sharing the APK.
- [ ] **Updates:** there is no update feed of its own. PipePipe's updater is turned off.
- [ ] **Play Store:** keep the app off the devgear Play Store account.

### Ideas offered, not decided
- [ ] **TV as a second screen:** use screen mirroring so the TV shows only the video and the phone shows the controls.
- [ ] **Android Auto:** a server-controlled Parked switch, and a test with the Desktop Head Unit. The official route for video needs Android 17, Google's allowlist and the Play Store; the phone has Android 14.
- [ ] **Write-up:** a summary of the project for a manager.
