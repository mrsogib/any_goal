# Any Goal

A calm, private Android app for one long-term goal. It shows the next small step, and when you start a task it keeps only the apps you chose open until you finish.

> **Privacy statement:** This app does not request internet access, does not send data anywhere, and stores data only in the folder you choose.

## How it works (simple)

1. **Intent Screen** appears (when you go Home, or when you tap Check in). It shows your goal, this week's outcome and the next small action.
2. Tap **Start now**. A timer starts and **focus lock** begins: only **Phone** and the apps you picked (up to 7 more, 8 total) can be opened.
3. Tap **I finished it** when done. The lock ends. If you need more time, tap **Add 10 minutes**.
4. The only other way out is **Emergency exit**. It asks you to wait 5 seconds and confirm, and it is written in History as "Left early", without judgment.

If your goal has no milestone, outcome or action yet, Any Goal just asks for it. There is a **Not now** button for those setup questions only, because there is no task to finish yet.

Three tabs only: **Today**, **Plan**, **Settings**. Settings sections are collapsed by default: *Focus apps and lock*, *When Any Goal asks*, *Data and privacy*.

## Focus lock: what it does and does not do

Android has no built-in "kiosk for one app list" for normal apps, so Any Goal uses two special permissions that **you** turn on:

- **Display over other apps:** lets Any Goal show a plain cover screen ("Finish your task first") on top of an app you did not choose. The cover has two buttons: *Back to my task* and *Emergency exit*.
- **Usage access:** lets Any Goal see which app is currently in front, nothing else. It never reads app content.

How it behaves:

- A small foreground service runs **only during a session** and checks the front app about every 0.7 seconds. Android shows its notification (with an **Emergency exit** action) the whole time.
- Always allowed: Phone and the in-call screen, the keyboard, system UI (notifications, quick settings), permission dialogs, and the emergency dialer.
- Your chosen apps can only be changed **outside a session**. The Settings screen is not reachable during one.
- It **fails open**: a session that was never started ends after 20 minutes, and no lock can last longer than 2 hours. If the service is killed (for example by aggressive battery saving on some phones), the cover disappears.
- Without the two permissions, or if you tap *Start without lock this time*, the session still runs as a timer, but nothing is blocked.
- This is a self-control tool, not tamper-proof security. You can still reboot, use safe mode, or remove the permissions. That is deliberate: you stay in control.

## Android limits

1. Android has no "unlocked" hook for apps. The closest reliable option is being the **Home app**. Choose Any Goal in Android settings (**Settings > Apps > Default apps > Home app**, wording differs by phone). The Today tab has a **Set up focus lock** button that opens the right screens.
2. Some phones show Home inconsistently after unlock. Check in and reminder notifications still work.
3. Reminder alarms are inexact (Android may delay them to save battery).
4. Android 13 and above asks before showing notifications.

## Build locally

You need Android Studio with JDK 17.

1. Open this folder in Android Studio and let Gradle sync. (If it wants a wrapper, install Gradle 8.7 and run `gradle wrapper --gradle-version 8.7` once. CI does not need it.)
2. Unit tests: `gradle :app:testDebugUnitTest`
3. Debug APK: `gradle :app:assembleDebug` (output: `app/build/outputs/apk/debug/app-debug.apk`)
4. UI test (emulator or phone): `gradle :app:connectedDebugAndroidTest`

## GitHub Actions APK

1. Push to GitHub (commands at the bottom).
2. Open **Actions > Build debug APK**. It runs on every push, or start it with **Run workflow**.
3. Open the finished run, download the artifact **any-goal-debug-apk** (a zip with `app-debug.apk`).

## Install on a phone

1. Copy `app-debug.apk` to the phone and open it from Files.
2. Allow "Install unknown apps" for that file manager only, then tap Install.
3. Open Any Goal and finish setup. Then use **Today > Set up focus lock** and allow the two permissions.

## Data survives uninstall

- During setup you choose (or create) a folder, for example **Any Goal Data**. Pick a subfolder: Android 11 and above does not allow the top of storage or Downloads.
- Any Goal writes `anygoal-vault.json` there after every change. **Settings > Data and privacy > Export backup** creates `anygoal-backup-YYYY-MM-DD.json`.
- The files stay when you uninstall. Files are versioned (`schemaVersion`) for future migrations.
- If you skip the folder, data stays in private app storage and **is deleted on uninstall**. The app warns you.

### Restore after reinstall

1. Install and open Any Goal, tap **Restore existing data**.
2. Pick the **same folder**. (Uninstalling keeps the files, but Android removes the old folder permission, so you must pick it again.)
3. If the vault is encrypted, enter your passphrase.

You can also restore from one file: **Data and privacy > Import / restore from a backup file**. Invalid, damaged or too-new files are rejected with a plain message and nothing changes.

## Encryption

- **Standard:** readable JSON, easiest recovery.
- **Encrypted:** AES-256-GCM (tampering is detected). Key from your passphrase via PBKDF2-HMAC-SHA256, 210,000 rounds, random salt, fresh IV on every save.
- The passphrase is **never stored**, because a stored key would be lost on uninstall. Any Goal asks for it after the app process restarts.
- **If you forget the passphrase, nobody can recover the data.**

## What is stored where

- In your folder: objective, reason, milestones, outcomes, actions, history, notes, settings, and the package names of your chosen apps.
- In private app storage: a small schedule copy (times and flags, plus the chosen app package names, no goal text), the folder link, the storage mode, and a tiny lock record (phase and end time, never your task text).
- No analytics, ads, accounts, device identifiers, or crash reporting. No logging calls in the code. Cloud backup and device transfer are switched off.

## Permissions (all explained)

| Permission | Why |
|---|---|
| `POST_NOTIFICATIONS` | Gentle reminders and the session notification |
| `RECEIVE_BOOT_COMPLETED` | Re-plan reminders after reboot |
| `SYSTEM_ALERT_WINDOW` | The cover screen over apps you did not choose |
| `PACKAGE_USAGE_STATS` | See which app is in front during a session |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | The session service Android requires to show a notification |

There is **no Internet permission**. A unit test fails the build if it is ever added.

## Dependencies

| Dependency | Why |
|---|---|
| Compose BOM, `compose.ui`, `material3` | Interface |
| `core-ktx` | Kotlin helpers, icons for the app list |
| `activity-compose` | Compose host, folder and file pickers, back handling |
| `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose` | ViewModel, lifecycle-aware state |
| `documentfile` | Reading and writing in your chosen folder |
| `kotlinx-serialization-json` | JSON vault format |
| test: `junit`, `ui-test-junit4`, `ui-test-manifest`, `androidx.test.ext:junit`, `androidx.test:runner` | Tests |

Encryption uses standard `javax.crypto`. No third-party crypto.

## Project layout

```
app/src/main/java/app/anygoal/
  MainActivity.kt        Launcher / Home entry point
  model/Models.kt        Data classes (UUIDs, schema version, timestamps)
  engine/                PromptEngine (rules), ShowPolicy, ReminderPlan, Decisions
  focus/                 FocusService (cover screen), LockStore, rules, permissions
  data/                  VaultCodec (JSON + AES-GCM), Stores (folder), Repository
  notify/Reminders.kt    Gentle reminders
  ui/                    Screens: Onboarding, IntentScreen, MainTabs, Settings...
app/src/test/            Rules, JSON, encryption, focus rules, manifest tests
app/src/androidTest/     Onboarding UI test, installed-permission test
.github/workflows/build.yml
```

## Changing the rules

`engine/PromptEngine.kt`: each rule is a numbered block in `select()`. Safety limits for the lock are in `focus/FocusRules.kt` (`MAX_MS`, `GATE_MS`, `MAX_CHOSEN`).

## Put it on GitHub

```
cd AnyGoal
git init
git add .
git commit -m "Any Goal"
git branch -M main
git remote add origin https://github.com/<your-user>/any-goal.git
git push -u origin main
```
Create the empty repository `any-goal` on github.com first (no README, no .gitignore).
