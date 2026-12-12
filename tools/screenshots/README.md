# README screenshots

The screenshots in `docs/screenshots/` come from an Android emulator with a fresh install:
no sign-in, no subscriptions, history or downloads. Never take them on a real phone or
account. They show the Blender Studio open movies, which are neutral and openly licensed.

1. Free memory first: stop Gradle (`./gradlew --stop`) and check `free -m`. The emulator
   needs about 2.8 GB of host RAM.
2. Start an Android 14 x86_64 emulator (Google APIs) without a window:
   ```bash
   ANDROID_AVD_HOME=~/.config/.android/avd \
     ~/Documents/Projects/sdk/emulator/emulator -avd jusms-shots -no-window -memory 1536 \
     -no-audio -no-boot-anim -no-snapshot-save &
   E="adb -s emulator-5554"          # always name the device when a phone is attached too
   $E wait-for-device
   ```
3. Install the x86_64 release APK and set up a clean screen:
   ```bash
   $E install -r app/build/outputs/apk/release/Justream_<version>-x86_64-release.apk
   $E shell pm grant org.jusapps.justream android.permission.POST_NOTIFICATIONS
   $E shell cmd uimode night yes
   $E shell settings put global sysui_demo_allowed 1
   $E shell am broadcast -a com.android.systemui.demo -e command enter
   $E shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1041
   $E shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
   $E shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e mobile show -e datatype none -e level 4
   $E shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
   ```
4. In the app (1080×2400 coordinates): search `blender open movie`, open *Spring*, tap the
   video to show the controls, go back so the video becomes the mini player (For you now
   shows Blender videos), open the ☰ menu, and drag the mini player off the right edge to
   tuck it away. For the drag use `input motionevent DOWN/MOVE/UP` in small steps; a fast
   `input swipe` reads as a tap. Avoid tabs that show other people's names or avatars
   (comments), and related videos that aren't Blender's.
5. Capture each screen with `$E exec-out screencap -p > shot.png`.
6. Shrink to 540×1200 into `docs/screenshots/` (`1-home`, `2-search`, `3-player`, `4-menu`,
   `5-tuck`), e.g. with Pillow: `Image.open(p).resize((540, 1200), Image.LANCZOS)`.
7. Stop the emulator straight away: `adb -s emulator-5554 emu kill`.

The banner and icon in `docs/brand/` and the Android TV banner come from
`tools/brand/make_brand.py`.
