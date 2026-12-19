# Any Goal (v1.0 initial)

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

- Theme **follows the system** (light or dark), on every screen.

## Calm session screen (SessionActivity)
- Near-blank screen, soft rotating messages. No countdown up front.
- Thin top bar: small clock (left) and an **i** button (right).
  Tapping **i** shows time left, session left, round, focused time and Pause / End.
  It hides itself after **2 seconds** unless tapped again first.
- Bottom area: the apps you allowed, 5 per row, 2 rows at most (10 apps). Every row has the same height as the top bar. Hidden only in Strict mode.
- Back button is ignored on purpose. Use End in the info panel or the notification.

## Session screen settings
- Labels: icon only / name only / icon and name.
- Choose allowed apps and give each a custom name.
- **Strict mode**: screen pinning. Android asks for confirmation; while pinned, no
  other app can open, so the app row is hidden.
  Without strict mode, the app cannot stop the user leaving through the Home button.

## Block mode (only allowed apps usable)
- Settings > **Block other apps during focus**, then switch Any Goal on in Android
  Accessibility (if Android says "Restricted setting": App info > menu > Allow
  restricted settings).
- During a running FOCUS phase, opening any app that is not allowed brings the calm
  screen straight back. Allowed apps, keyboards, notification shade, permission
  pop-ups and calls keep working. Breaks and pauses are free time.
- A full-screen **focus plate** (accessibility overlay, no extra permission) covers the
  screen the instant a blocked app appears, so the glimpse of Home/Recents/the app is hidden;
  it is removed once the session screen is in front.
- `BlockService` only sees which app came to the front; it never reads screen content.
- Recommended: Block mode ON, Strict mode OFF (strict pinning hides the app row).

## Owner rules (do not break)
- App theme always follows the system light/dark setting (`Ui.init` in every `onCreate`).
- Version stays 1.0 until the owner says otherwise (`app/build.gradle.kts`).
- Session never longer than 180 minutes.
- The user must not be able to use non-allowed apps during focus time (Block mode).
- Top bar and every app row share one height (`BAR_DP` in `SessionActivity`); 5 apps per row, 2 rows max (`PER_ROW`).
- Info panel auto-hides after 2 s (`HIDE_MS`).
- The user must not be able to use non-allowed apps during focus (Block mode).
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
