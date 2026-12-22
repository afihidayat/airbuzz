# AirBuzz local features — handover (2026-12-22)

Branch `local/features` (from tag v0.9.26). Personal project; commits as Rafli Hidayat <rafli.hidayat99@gmail.com>.
- `75142c2` Timer: dial + 5/10/15/30, foreground service, overlay countdown (SYSTEM_ALERT_WINDOW), buzz at end. Adds `BandCommand.Pattern`, `Engine.buzz`, bottom tabs.
- `da642b5` Tap to buzz (Home), Patterns tab, Reminders tab (snooze 10 min, inexact alarms, re-arm at boot).
- Code: `app/src/main/java/com/davort/airbuzz/feature/` + `ui/{TimerScreen,PatternsScreen,RemindersScreen,TapToBuzz,TabBar}.kt`.

APK (debug, same key as installed 0.9.26 debug): `~/Desktop/AirBuzz-0.9.26-features-debug.apk`.
Installed on the owner's phone (debug, `adb install -r` keeps data) on 22 Dec; not yet tried with the real band. Ask before each install.

Build: JAVA_HOME=jbr-21, ANDROID_HOME=~/Library/Android/sdk, NDK 27.2, `git submodule update --init --recursive`, `./gradlew :app:assembleDebug`.

- Workouts, Settings → Features (per-tool switches), Settings → Band test, quiet times for feature buzzes: `feature/{Workouts,Overlay}.kt`, `ui/{WorkoutsScreen,FeatureScreens}.kt`. Checked on the emulator (run, stop, summary, switches hide tabs and tiles).

## Next (order agreed 22 Dec)
1. On the band: Band test gaps (Flip/Split), workout cues, quiet times.
2. Per contact: done 22 Dec (`feature/ContactBuzz.kt`, `ui/ContactBuzzScreen.kt`; Alerts → Per contact). First-run rules come from `app/src/main/assets/contact_rules.txt`, which is local only (in `.git/info/exclude`) so names stay out of the public repo. Next: Maps turn buzz (2 left / 3 right) → stock alerts from Yahoo Finance (options to report first: read the Yahoo Finance app's alert notifications vs. poll quotes) → silent alarm (the one buzz that ignores quiet times) → calendar 5 min before/at start → prayer times (local Kemenag calculation) → find my phone (closer = denser taps via BLE RSSI; fallback "find band").
