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
- Messages stay calm and gentle, never pushy.
- Works on Android 6 (API 23) up to Android 16 and newer. Any API newer than 23 must sit behind a
  `Build.VERSION.SDK_INT` check, with an older-version fallback.
- Session screen draws edge to edge: no black strip under the status bar or camera cut-out, and
  the top bar and app row stay in the same place whether the navigation keys are shown or not
  (`Ui.edgeToEdge`, `Ui.padForBars`).
- README stays inside the project zip.

## Build
GitHub Actions (`.github/workflows/build.yml`) builds the debug APK on every push
and uploads `app-debug.apk` as an artifact. Locally: `gradle assembleDebug`
(Gradle 8.7, JDK 17).

## Project layout
Source is in `app/src/main/java/com/mrsogib/focus/` (one flat package; the class names are
referenced from the manifest and Android's saved Accessibility setting, so do not move them).

| File | Role |
| --- | --- |
| `MainActivity` | setup screen and status (header, setup card, stats card) |
| `SessionActivity` | calm session screen (message, top bar, info panel, app rows) |
| `SettingsActivity` | labels, allowed apps, Block mode, Strict mode |
| `FocusService` | timer engine and notifications |
| `BlockService` | accessibility service for Block mode and the focus plate |
| `FocusState` | live timer state shared by service and screens |
| `Prefs` | saved settings, allowed apps, daily stats (`Config` = timer settings) |
| `Ui` | light/dark palettes (`DARK`, `LIGHT`) and shared view helpers |

Resources: `res/values` (+ `values-night`) hold the app name, the Block mode description and the
window background colour (must match `Ui.BG`); `res/xml/block_service.xml` configures the
accessibility service; `res/drawable` holds the icon parts and the notification icon `ic_stat`; `res/mipmap-*` holds the launcher icon.

## Cleanup pass (organise and optimise, no behaviour change)
Every changed place in the code carries a `CHANGED (what / how / why)` comment.
- `Ui`: each theme's colours exist once as a palette; the info-button ring moved here.
- `Prefs`: stats day key comes from one cached date formatter per thread (same `yyyyMMdd` keys,
  old stats are kept); `Config` is filled with named arguments; unchanged app labels are no
  longer re-written.
- `MainActivity`: the stats text is read from storage once per visit and after a session
  ends, not twice a second; `build()` split into header, setup and stats parts.
- `SessionActivity`: calm messages are a constant; top bar and info panel built in their own
  functions.
- `SettingsActivity`: one helper for the Block and Strict switches.
- `FocusService`: one shared `PendingIntent` flags constant.
- Manifest: the app label comes from `@string/app_name`.
- App icon: the focus (crosshair) logo as white outlines on a blue gradient. Android 8+ uses the
  adaptive icon (`mipmap-anydpi-v26`, `ic_launcher_background`, `ic_launcher_foreground`);
  Android 6 and 7 use the PNGs in `mipmap-*dpi`. Both are drawn from the same measurements.
- README: removed a rule that was listed twice, added the layout above.

## Android versions (6 to 16+)
- `minSdk` 23, `targetSdk` and `compileSdk` 34. Apps built for 34 also run on Android 15 and 16.
- Android 6 and 7: no notification channels (priority, sound and vibration are set on the
  notification) and no live countdown inside the notification (text shows the end time).
  Android 6 and 7 have no system dark mode, so the app stays light there.
- Android 8+: notification channels, foreground service start, light navigation bar icons.
- Android 9+: camera cut-out is used by the session screen; Android 11+: new insets API.
- Raising `targetSdk` to 35 or higher forces edge-to-edge on every screen; the session screen
  is already ready for it, the setup and settings screens would then need bar padding too.
