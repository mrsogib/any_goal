# Any Goal (v1.0 initial)

Minimal focus timer in pure Kotlin. No libraries, only Android platform APIs.

## What it does
- Session length from **1 minute (the default)** up to **3 hours** (hard cap in `TimePlan` and
  `FocusService.begin()`).
- **No pause and no early end**: a session cannot be paused or stopped. It ends by itself.
- **Starting is deliberately hard** (`SlideToStart`): there is no Start button. Two slide controls
  must both be taken along their whole, screen-wide track: one above everything, one where the
  Start button used to be. Any order; the first stays latched (green, "Ready") until the second
  is done, then the session starts. A tap or a short slide does nothing, only a finger on the
  thumb starts a slide, and a lone latched slider resets after 10 s or when the screen is left.
- **Pomodoro mode**: focus, short break, long break every 4th round, until the session ends.
  Each break notification suggests water, stretch/exercise, a walk or an eye rest
  (each can be switched off).
- **Simple mode**: one block with periodic reminders.
- Runs as a foreground service (works with the screen off); the notification shows the end time
  and a live countdown (Android 7+), with no buttons.
- Stats: focused minutes today and in the last 7 days.
- Theme **follows the system** (light or dark), on every screen.

## Time settings (`TimePlan`)
- All five times are always visible: session length, focus, short break, long break, reminder.
  Under each slider its current minimum and maximum are written.
- The limits follow each other: focus <= session, short break <= focus, long break >= short
  break, reminder <= session. When a limit moves, the other sliders adapt (a slider with only one
  possible value is shown but cannot move). The mode toggle only dims the group it does not use.
- **Auto-fit**: for a session length, focus and break lengths close to 25 / 5 / 15 min are chosen
  so the session ends exactly when a focus block ends. A value still equal to the automatic one
  follows the session length; a value set by hand is kept and only clamped to the new limits.
- Slider stops: every minute below 10, every 5 up to 60, every 10 above.

## Calm session screen (SessionActivity)
- Empty middle. Only during a break, a gentle break idea appears there.
- Top bar: a **big, light clock** (left; its digits are as tall as the app icons) and an **i**
  button (right). Each press of **i** shows only the **time left at that moment** (no countdown,
  no buttons); it hides after **2 seconds**, and pressing again shows the new value.
- Bottom area: the **10 slots** you filled, 5 per row, 2 rows, each app in the place you gave it
  (gaps stay blank). Every row has the same height as the top bar. Hidden only in Strict mode.
- Back button is ignored on purpose.

## Session screen settings
- Labels: icon only / name only / icon and name.
- **10 slots** laid out like the focus screen. An empty slot is a dashed circle with **+**:
  tap it to pick an app. Tap an app to get **Replace**, **Rename** and **Remove** buttons.
  The phone's default dialer app sits in slot 1 until you change it.
- **Strict mode**: screen pinning. Android asks for confirmation; while pinned, no
  other app can open, so the app row is hidden.
  Without strict mode, the app cannot stop the user leaving through the Home button.

## Block mode (only allowed apps usable)
- Settings > **Block other apps during focus**, then switch Any Goal on in Android
  Accessibility (if Android says "Restricted setting": App info > menu > Allow
  restricted settings).
- Also allow **Display over other apps** (button in the same settings page).
- During a running FOCUS phase, opening any app that is not allowed brings the calm
  screen straight back. Allowed apps, keyboards, notification shade, permission
  pop-ups and calls keep working. Breaks are free time.
- A plain full-screen **focus plate** covers the screen. With "Display over other apps" it is
  put up the moment the user presses Home or Recents on the session screen (before the other
  screen is drawn, `SessionActivity.onUserLeaveHint` -> `BlockService.cover`), so nothing shows
  through. Leaving an ALLOWED app cannot be seen in advance, so there the plate appears as soon
  as Android reports the change (event delay set to 0). Without the permission it uses an
  accessibility overlay and only the second case exists.
- **Home pressed many times quickly**: the service remembers that a blocked app is in front and
  sends the user back every 0.4 s (up to 10 times) until the session screen is really there; a
  new Home press while the plate is up keeps the plate up (`BlockService.foreign`, `retry`,
  `showPlate`). The plate leaves only once the session screen has window focus (safety limit 5 s).
- `BlockService` only sees which app came to the front; it never reads screen content.
- With no pause or end, the only ways out of a running session are waiting for it to end or
  restarting the phone. Keep sessions short while testing.
- Recommended: Block mode ON, Strict mode OFF (strict pinning hides the app row).

## Owner rules (do not break)
- App theme always follows the system light/dark setting (`Ui.init` in every `onCreate`).
- Version stays 1.0 until the owner says otherwise (`app/build.gradle.kts`).
- Default session is 1 minute; never longer than 180 minutes.
- No pause and no end during a session (no buttons in the app or the notification).
- A session starts only when BOTH slide controls were taken to the end (any order). No single tap
  may ever start one.
- Repeated Home presses must never leave the user on the phone's home screen during focus time.
- The default phone app is allowed from the start.
- The user must not be able to use non-allowed apps during focus time (Block mode).
- Top bar and every app row share one height (`BAR_DP` in `SessionActivity`); 5 apps per row, 2 rows max (`PER_ROW`).
- The info button shows only the time left at the press (no countdown) and hides after 2 s (`HIDE_MS`).
- The clock's digits are as tall as the app icons, light weight, never bold.
- No time setting is ever hidden; their limits follow each other (`TimePlan`).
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
| `MainActivity` | setup screen and status (header, setup card with the time sliders, stats card) |
| `SessionActivity` | calm session screen (clock, time-left button, 10 app slots) |
| `SettingsActivity` | labels, 10 app slots, Block mode, overlay permission, Strict mode |
| `FocusService` | timer engine and notifications |
| `BlockService` | accessibility service for Block mode and the focus plate overlay |
| `FocusState` | live timer state shared by service and screens |
| `Prefs` | saved settings, the 10 slots, daily stats (`Config` = timer settings) |
| `SlideToStart` | the slide control that replaces the Start button |
| `TimePlan` | limits, auto-fit and slider stops for the five time settings |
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

## Second round (features, as asked)
Every changed place carries a `CHANGED (what / how / why)` comment.
- Session screen: info button = time left only; calm center texts removed (break ideas stay);
  clock big and light; no pause or end anywhere; slots keep their places.
- Settings: 10 slots with + / Replace / Rename / Remove; "Display over other apps" row.
- Defaults: 1 minute session; default dialer app in slot 1.
- Time settings: `TimePlan`, all sliders visible with linked limits and auto-fit.
- Block mode: real overlay plate, plate up before leaving the session screen, no event delay.

## Third round (as asked)
Every changed place carries a `CHANGED (what / how / why)` comment.
- Start: Start button replaced by two slide-to-start controls (`SlideToStart`, `MainActivity.onSlid`).
- Block mode: fast repeated Home presses no longer reach the phone's home screen (retry loop,
  plate kept up, 800 ms pause between bounces removed).

## Android versions (6 to 16+)
- `minSdk` 23, `targetSdk` and `compileSdk` 34. Apps built for 34 also run on Android 15 and 16.
- Android 6 and 7: no notification channels (priority, sound and vibration are set on the
  notification) and no live countdown inside the notification (text shows the end time).
  Android 6 and 7 have no system dark mode, so the app stays light there.
- Android 8+: notification channels, foreground service start, light navigation bar icons, `TYPE_APPLICATION_OVERLAY` for the plate (Android 6 and 7 use `TYPE_PHONE`).
- Android 9+: camera cut-out is used by the session screen; Android 11+: new insets API.
- Raising `targetSdk` to 35 or higher forces edge-to-edge on every screen; the session screen
  is already ready for it, the setup and settings screens would then need bar padding too.
