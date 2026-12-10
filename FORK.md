# Justream fork notes

Justream is a fork of PipePipe. The goal is to stay easy to update from upstream.

## Branches
- `justream`: the app. Work here.
- `fork/main`: the history before the rename to generic names.
- `origin/*`: upstream PipePipe (`InfinityLoop1308/PipePipeClient`).

PipePipeExtractor follows the same layout, also with a `justream` branch.

## Taking upstream changes
```
git fetch origin
git checkout justream
git merge origin/dev
```
Conflicts should stay small, because of the rules below.

## Rules that keep merges cheap
- **Upstream names stay.** Never rename upstream packages (`org.schabi.newpipe…`), modules or files. A rename touches every file upstream later edits.
- **Fork code goes in fork files.** Put features in new classes and resources. In an upstream file, add a short call into fork code rather than rewriting the method.
- **No app name in code or resources.** Use generic, descriptive names (`AppTheme`, `radius_m`, `shorts_page`). The user-visible name lives only in `strings.xml` (`app_name`) and `app/build.gradle` (`applicationId`, APK name).
- **Theming has one home.** See the map at the top of `res/values/design_tokens.xml`:
  - `colors_palette.xml`: the light, dark and black palettes.
  - `styles_design.xml`: type, shapes and component styles.
  - `design_tokens.xml`: radii, elevation, spacing, alphas, scrims, and colours drawn over video.
  - `ui/theme/Surfaces.java`: backgrounds for views built in code.
  - `ui/theme/ThemeOverlays.java`: the accent. Each service has one hue (YouTube coral, BiliBili pink, NicoNico violet; unknown services get coral), and every coloured part is built from it. Settings always win, in this order: eye protection (monochrome), then plugin themes, then wallpaper colours.
  - `ui/theme/AppTheme.kt`: the same palette for Compose.
  - `util/Motion.java`: springs and press feedback.

  Components ask `Surfaces` for a role (floating, card, selected) instead of hard-coding numbers.
