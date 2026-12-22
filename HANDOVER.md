# AirBuzz local features — handover (2026-12-22)

Branch `local/features` (from tag v0.9.26), local only, never pushed. Commits as Rafli Hidayat.
- `75142c2` Timer: dial + 5/10/15/30, foreground service, overlay countdown (SYSTEM_ALERT_WINDOW), buzz at end. Adds `BandCommand.Pattern`, `Engine.buzz`, bottom tabs.
- `da642b5` Tap to buzz (Home), Patterns tab, Reminders tab (snooze 10 min, inexact alarms, re-arm at boot).
- Code: `app/src/main/java/com/davort/airbuzz/feature/` + `ui/{TimerScreen,PatternsScreen,RemindersScreen,TapToBuzz,TabBar}.kt`.

APK (debug, same key as installed 0.9.26 debug): `~/Desktop/AirBuzz-0.9.26-features-debug.apk`.
Verified on emulator only; nothing on the real band yet. NOT installed on the Pixel Fold — ask the user first (`adb install -r` keeps data).

Build: JAVA_HOME=jbr-21, ANDROID_HOME=~/Library/Android/sdk, NDK 27.2, `git submodule update --init --recursive`, `./gradlew :app:assembleDebug`.

## Open decisions / next
1. Workouts design review (flow: list → editor intervals/rounds → run screen + overlay + band cues → summary). Not built.
2. Flip/Split band test first: add a test screen with custom pulse/pause timing; user approved testing first.
3. Per-feature on/off switches (Features in Settings): off = entry hidden, background stopped, no permissions. Tap to buzz gets a switch too.
4. Global quiet hours silencing all buzzes except silent alarm (user: needed).
5. 7 extra features (user: "masukkan semua"); proposed order: per-contact patterns → Maps turn buzz (2 left/3 right) → RR price alerts from RR app notifications (find package on phone; no API) → silent alarm → calendar 5-min/start → prayer times (local Kemenag calc) → find-my-phone.
6. Find my phone: research if band can signal phone; user wants proximity (closer = stronger). Only 2 strengths, so likely closer = denser taps via BLE RSSI; fallback "find band".
Proposed order above awaits user OK.
