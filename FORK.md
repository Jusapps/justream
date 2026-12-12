# Justream fork notes

Justream is a fork of PipePipe. The goal is to stay easy to update from upstream.

## Repositories and branches
The app and the extractor stay two separate git histories, each a plain fork of its upstream,
so upstream changes merge in as usual. Both live in one GitHub repository,
`Jusapps/justream` (remote `origin`):
- `main`: the app (local branch `justream` of PipePipeClient). Work here.
- `extractor`: the extractor (local branch `justream` of PipePipeExtractor).

Upstream is the remote `upstream`: `InfinityLoop1308/PipePipeClient` (branch `dev`) and
`InfinityLoop1308/PipePipeExtractor` (branch `main`). `fork/main` is the history before the
rename to generic names.

The app builds the extractor from source (`includeBuild('../PipePipeExtractor')` in
`settings.gradle`), so check both out side by side:
```
git clone -b main      git@github.com:Jusapps/justream.git PipePipeClient
git clone -b extractor git@github.com:Jusapps/justream.git PipePipeExtractor
```

The application id is `org.jusapps.justream`. Only `applicationId` in `app/build.gradle`
carries it; the Java packages stay upstream's `org.schabi.newpipe`.

## Release builds
`./release.sh` builds the release APKs signed with the Justream release key. The key is not in
the repository: it lives in `~/.ssh/justream-release.jks`, with its passwords in
`~/.ssh/justream-release.properties` (or the file `JUSTREAM_KEY` points to). Keep a backup of
both: Android only installs an update signed with the same key, so losing it means users have
to uninstall (losing their data) to move to a new one.

Versions are upstream's release version with one digit added for our own patch: PipePipe 5.6.2
gives 5.6.21, 5.6.22 and so on; PipePipe 5.6.3 gives 5.6.31. `appVersionName` and
`baseVersionCode` in `app/build.gradle` stay upstream's; `forkPatch` there adds the digit (back
to 1 when upstream's version changes). Releases on GitHub use tag and title `v<version>`, the
APKs `Justream_<version>-<abi>-release.apk` plus `-universal-`; notes under `### New Features`,
`### Bug Fixes`, `### Performance` and `### UI`, opening with the PipePipe version it is based on.

## Taking upstream changes
Only from PipePipe's releases, never its development branch. Releases are tagged in
`InfinityLoop1308/PipePipe`, which pins one commit of each part: for tag `vX.Y.Z`, the commits are
the `PipePipeClient` and `PipePipeExtractor` entries of
`https://api.github.com/repos/InfinityLoop1308/PipePipe/contents?ref=vX.Y.Z`.
```
git fetch upstream
git checkout justream
git merge <client commit of the release>     # in PipePipeExtractor: its extractor commit
git push origin justream:main # in PipePipeExtractor: git push origin justream:extractor
```
Merge, don't rebase, so the published history never changes. Then set `forkPatch` to 1.
Conflicts should stay small, because of the rules below.

## Rules that keep merges cheap
- **Upstream names stay.** Never rename upstream packages (`org.schabi.newpipe…`), modules or files. A rename touches every file upstream later edits.
- **Fork code goes in fork files.** Put features in new classes and resources. In an upstream file, add a short call into fork code rather than rewriting the method.
- **No app name in code or resources.** Use generic, descriptive names (`AppTheme`, `radius_m`, `shorts_page`). The user-visible name lives only in `strings.xml` (`app_name`) and `app/build.gradle` (`applicationId`, APK name).
- **Theming has one home.** See the map at the top of `res/values/design_tokens.xml`:
  - `colors_palette.xml`: the light, dark and black palettes.
  - `styles_design.xml`: type, shapes and component styles.
  - `design_tokens.xml`: the golden scale (16 x sqrt(phi)^n: 6, 8, 10, 13, 16, 20, 26, 33, 42, 54, 68) for type, radii, spacing and pill sizes; also alphas, scrims, and colours drawn over video.
  - `ui/theme/Surfaces.java`: backgrounds for views built in code.
  - `ui/theme/TypeScale.java` with `AppViewInflater.java`: every inflated text view snaps to the type scale and is set in Inter, keeping its weight; monospace is kept. The themes install it through `viewInflaterClass`, so upstream layouts need no edits.
  - `ui/theme/GlassHalo.java`: the frosted band around floating elements (search pill, bottom pills, mini player, menu card). It blurs the live content behind on Android 12+, and draws a tint alone on older versions.
  - `ui/theme/GlassCardDrawable.java`: the background of every dialog, pop-up menu and sheet (`dialog_bg`, `popup_bg`). It shows a rounded card on a band of the screen behind, captured once and blurred. Dialog themes set `windowClipToOutline=false` so the band can show.
  - `ui/theme/ThemeOverlays.java`: the accent. Each service has one hue (YouTube coral, BiliBili pink, NicoNico violet; unknown services get coral), and every coloured part is built from it. Settings always win, in this order: eye protection (monochrome), then plugin themes, then wallpaper colours.
  - `ui/theme/AppTheme.kt`: the same palette for Compose.
  - `util/Motion.java`: springs and press feedback.

  Components ask `Surfaces` for a role (floating, card, selected) instead of hard-coding numbers.
  Classes that only XML names (the inflater, the glass drawables) are kept from R8 in `app/proguard-rules.pro`.
