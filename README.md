# Any Goal

A calm, private Android app that keeps **one long-term goal** in front of you. It shows a full-screen **Intent Screen** with your objective, your current milestone, this week's outcome and your next small action, and asks one useful question at a time.

It is not a task manager. It is a quiet nudge back to what matters.

> **Privacy statement:** This app does not request internet access, does not send data anywhere, and stores data only in the folder you choose.

## What it does

- **Intent Screen:** objective, optional "why it matters" (collapsed), milestone, weekly outcome, next action with time estimate, and one context-specific question.
- **Big, low-friction buttons:** Start now, Make it smaller, Plan / break it down, Schedule later, Intentional rest, Not today, Continue to phone. "Not today" asks one gentle follow-up: *What would make this easier tomorrow?*
- **Local rules engine** (no AI, no internet): `engine/PromptEngine.kt`. Rules run top to bottom and the first match wins. They are listed in the code with comments and covered by unit tests.
- **Show-or-not policy** for the Home screen: `ShowPolicy` (first open each day, every N hours, before a focus time, evening review, manual only, quiet hours, skip today, rest cooldown, bypass cooldown).
- **Tabs:** Today, Objective, Plan, History, Settings, Data and Privacy.
- **No shaming:** no streaks, no red overdue warnings, no guilt wording. Notifications never contain your goal.
- Light and dark mode, large tap targets, text labels on every control.

## Android limits you should know

1. **Android has no "device unlocked" hook for apps.** The most reliable way to appear "before the app grid" is to be the **Home (launcher) app**. Any Goal can be selected as your Home app, and then shows the Intent Screen whenever the Home screen is shown, if your rules say it should.
2. Some phone makers and Android versions bring the Home screen up inconsistently after unlock. So Any Goal also works as a normal app, with a manual **Check in** button and optional **gentle reminder notifications**.
3. After you tap **Continue to phone**, Any Goal shows its own simple app grid (all launchable apps). Android does not allow an app to "hand over" to the previous launcher silently, so there is also a **Choose a different Home app** button that opens Android's Home app setting.
4. There are **no overlays, no accessibility service, no lock-screen tricks**. You can always leave: every screen has **Continue to phone / Dismiss**, and an **Emergency bypass** button. The Back button also always leaves the Intent Screen.
5. Reminder alarms are inexact (Android may delay them a little to save battery). This avoids needing the exact-alarm permission.
6. Android 13 and above asks permission before showing notifications.

## How to choose it as your default Home app

1. Install the app and finish setup.
2. Open the **Today** tab and tap **Open Home app settings**, or go to Android **Settings > Apps > Default apps > Home app** (the path differs by phone maker).
3. Choose **Any Goal**.
4. Press the Home button. To go back to your old launcher later, choose it again in the same setting.

## Build locally

You need Android Studio (recent version) with JDK 17.

1. Open this folder in Android Studio and let Gradle sync.
   - If Android Studio asks for a Gradle wrapper, install Gradle 8.7 once and run `gradle wrapper --gradle-version 8.7` in this folder (optional; CI does not need it).
2. Run unit tests: `gradle :app:testDebugUnitTest`
3. Build the debug APK: `gradle :app:assembleDebug`
   The APK is at `app/build/outputs/apk/debug/app-debug.apk`.
4. UI test (needs an emulator or phone): `gradle :app:connectedDebugAndroidTest`

## Get the APK from GitHub Actions

1. Push this project to a GitHub repository (see the end of this file).
2. Open the repo's **Actions** tab. The workflow **Build debug APK** runs on every push. You can also start it with **Run workflow**.
3. Open the finished run. Under **Artifacts**, download **any-goal-debug-apk**. It is a zip that contains `app-debug.apk`.

## Install the APK on a phone

1. Copy `app-debug.apk` to the phone (USB, a cloud drive you already use, or a message to yourself).
2. Open it from the Files app. Android will ask you to allow installs from that app ("Install unknown apps"). Allow it for that one app only.
3. Tap **Install**. Debug APKs are signed with a debug key, which is fine for personal use.

## How your data survives uninstall

Normal app storage is deleted when you uninstall. So Any Goal saves your vault **in a folder you choose**, using Android's Storage Access Framework folder picker.

- During setup you choose (or create) a folder, for example **Any Goal Data**. Pick a subfolder: Android 11 and above does not let apps use the top of storage or the Downloads folder.
- Any Goal writes `anygoal-vault.json` there after every change. You can also create `anygoal-backup-YYYY-MM-DD.json` files from **Data and Privacy > Export backup**.
- Those files stay in the folder when you uninstall the app.
- Backup and vault files are **versioned** (`schemaVersion`) so future app versions can migrate them.
- If you skip the folder in setup, data stays in private app storage and **is deleted on uninstall**. The app warns you about this.

### Restore after reinstall

1. Install Any Goal again and open it.
2. Tap **Restore existing data**.
3. Pick the **same folder** you used before.
4. If the vault is encrypted, type your passphrase.

Why you must pick the folder again: uninstalling keeps the files, but Android removes the old app's permission to the folder. The new install has to be given access again.

You can also restore from a single backup file: **Data and Privacy > Import / restore from a backup file**. Invalid, damaged or newer-version files are rejected with a plain message and nothing is changed.

## Storage modes and encryption

- **Standard:** readable JSON. Easiest to recover.
- **Encrypted:** the vault is encrypted with **AES-256-GCM** (authenticated, so tampering is detected). The key is made from your passphrase with **PBKDF2-HMAC-SHA256** (210,000 rounds, random salt, random IV on every save).
- The passphrase is **never stored** anywhere, because a key kept in app storage would be lost on uninstall. After the app process restarts, Any Goal asks for the passphrase to unlock.
- **If you forget the passphrase, the data cannot be recovered by anyone.** Keep a standard backup elsewhere if that worries you.
- Backups follow the current mode (an encrypted vault creates encrypted backups).

## What is stored, and where

- In your folder: objective, reason, milestones, weekly outcomes, actions, prompt history, decisions (completed, postponed, paused, rest), optional notes, timestamps, schedule settings.
- In private app storage, always: a small **schedule copy** (times and on/off flags, no goal text) so reminders can work offline, plus the folder link and storage mode.
- No device identifiers, no analytics, no crash reporting, no ads, no accounts. No logging of your content (the app contains no logging calls).
- Cloud backup and device-transfer of app data are turned off in the manifest.

## Dependencies (all minimal, all offline)

| Dependency | Why |
|---|---|
| Jetpack Compose BOM, `compose.ui`, `material3` | The user interface (Material 3) |
| `androidx.core:core-ktx` | Kotlin helpers, bitmap conversion for the app grid |
| `androidx.activity:activity-compose` | Compose host, folder and file pickers, back handling |
| `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose` | ViewModel and lifecycle-aware state |
| `androidx.documentfile` | Reading and writing files in the folder you picked |
| `kotlinx-serialization-json` | JSON vault format (also runs in plain JVM unit tests) |
| `junit` (test) | Unit tests |
| `compose.ui:ui-test-junit4`, `ui-test-manifest`, `androidx.test.ext:junit`, `androidx.test:runner` (test) | The onboarding UI test |

Encryption uses the standard Java `javax.crypto` classes. No third-party crypto library.

## Project layout

```
app/src/main/java/app/anygoal/
  MainActivity.kt          Launcher / Home entry point
  model/Models.kt          Data classes (UUIDs, schema version, timestamps)
  engine/PromptEngine.kt   Rules engine, ShowPolicy, ReminderPlan, ScheduleOptions
  engine/Decisions.kt      Pure state changes (complete, postpone, rest, plan...)
  data/VaultCodec.kt       JSON + AES-GCM encryption + migration
  data/Stores.kt           Folder (SAF) store, private store, schedule copy
  data/Repository.kt       Load, save, restore, import, export, delete
  notify/Reminders.kt      Gentle reminders (alarm + notification + boot)
  ui/                      Compose screens and ViewModel
app/src/test/              Unit tests (rules, JSON, encryption, manifest)
app/src/androidTest/       UI test and installed-permission test
.github/workflows/build.yml
```

## Changing the rules

Open `engine/PromptEngine.kt`. Each rule is a numbered block in `select()`. Change the order or the constants (`STUCK_POSTPONES`, `OVERDUE_MS`, `STALE_MS`). Run `gradle :app:testDebugUnitTest` to check you did not break anything. A future optional local AI module could be added by wrapping `select()` behind an interface; nothing like that is included now.

## Put it on GitHub

```
cd AnyGoal
git init
git add .
git commit -m "Any Goal MVP"
git branch -M main
git remote add origin https://github.com/<your-user>/any-goal.git
git push -u origin main
```
Create the empty repository `any-goal` on github.com first (no README, no .gitignore). Then open the **Actions** tab as described above.
