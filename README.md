# Focus (v1.0 initial)

Minimal focus timer in pure Kotlin. No libraries, only Android platform APIs.

## What it does
- Session length up to **3 hours** (hard cap in `FocusService.begin()` and the slider).
- **Pomodoro mode**: focus, short break, long break every 4th round, until the cap.
  Each break notification suggests water, stretch/exercise, a walk or an eye rest
  (each can be switched off).
- **Simple mode**: one block with periodic reminders (10-60 min).
- Runs as a foreground service (works with the screen off), live countdown and
  Pause / Resume / Stop in the notification.
- Stats: focused minutes today and in the last 7 days.

## Calm session screen (SessionActivity)
- Near-blank screen, soft rotating messages. No countdown up front.
- Thin top bar: small clock (left) and an **i** button (right).
  Tapping **i** shows time left, session left, round, focused time and Pause / End.
  It hides itself after **2 seconds** unless tapped again first.
- Thin bottom bar (same height as the top bar): the apps you allowed.
- Back button is ignored on purpose. Use End in the info panel or the notification.

## Session screen settings
- Labels: icon only / name only / icon and name.
- Choose allowed apps and give each a custom name.
- **Strict mode**: screen pinning. Android asks for confirmation; while pinned, no
  other app can open, so the app row is hidden.
  Without strict mode, the app cannot stop the user leaving through the Home button.

## Owner rules (do not break)
- Version stays 1.0 until the owner says otherwise (`app/build.gradle.kts`).
- Session never longer than 180 minutes.
- Top and bottom bars share one height (`BAR_DP` in `SessionActivity`).
- Info panel auto-hides after 2 s (`HIDE_MS`).
- Messages stay calm and gentle, never pushy.
- README stays inside the project zip.

## Build
GitHub Actions (`.github/workflows/build.yml`) builds the debug APK on every push
and uploads `app-debug.apk` as an artifact. Locally: `gradle assembleDebug`
(Gradle 8.7, JDK 17).

## Files
- `MainActivity` setup and status
- `SessionActivity` calm screen
- `SettingsActivity` labels, allowed apps, strict mode
- `FocusService` timer engine, notifications
- `FocusState` live state, `Prefs` storage, `Ui` shared helpers
