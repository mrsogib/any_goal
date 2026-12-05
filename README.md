# Any Goal

Plan your goals day by day, then get soft, full-screen reminders that stay until you start or finish the work. Private, offline, and green.

> **Privacy statement:** This app does not request internet access, does not send data anywhere, and stores data only in the folder you choose.

## How it works

1. **My Goals:** add as many goals as you like. Each goal has its own plan, from 7 days up to about 6 months (183 days). Goals are **ranked**: #1 is your top priority. Use the arrows to reorder. When you add a new goal, Any Goal shows your list and lets you move the new goal to the spot you want before it is created.
2. **Build each plan** your way (you can mix):
   - tap a day on the calendar and type that day's tasks,
   - **Repeat a routine** (the same task every day),
   - **Split the goal into steps** (one line = one task, 1 to 3 a day).
3. Every task has a **time of day**: Morning (08:00), Afternoon (14:00) or Evening (19:00). You can change those times in Settings. There are no minutes and no timers.
4. When a task's time comes, a **soft full screen** shows everything that is due, from all goals, in time order. It stays until you **Start** or **Finish**. Extra buttons: **Later** (30 minutes, at most 2 times per task) and **Please Don't Quit** (emergency exit, 5-second wait).
5. If you do not start, the screen comes back every **10 or 15 minutes** (your choice), and again right after you **unlock the phone**.
6. Press **Start** and choose how long the lock may stay on if you forget Finish (30 min, 1 hour or 2 hours). While the task runs, only **Phone** and your chosen apps (up to 7 more, 8 in total) can be opened.
7. **Commit The Session** (on Today) opens the task screen yourself, with everything left for today.

### Priorities and achievements

- Priority decides the order inside the same time of day (the task screen, Today, and each day), and who gets the earliest free gap for overdue tasks.
- **Finish this goal** (open the goal) moves it to **Achievements**. Nothing is deleted: the goal and all its tasks are kept, with the date it was finished. A finished goal has no priority, so the goals below it move up. Its open tasks stop appearing and stop reminders.
- **Reopen this goal** brings an achievement back at the bottom of your priorities.

### Overdue tasks

A task not done by the end of its day becomes **overdue**. Overdue tasks use their own amber colour and always show the date they were due. Any Goal suggests free gaps for them on any day until that goal's plan ends. A gap is a time of day with no task: Morning, Afternoon and Evening, plus in-between periods (Midday, Late afternoon, Night). **You confirm each suggestion** (or tap Confirm all). Nothing moves by itself.

### Seeing progress

**Today** shows your ToDo list first, then a progress bar for each goal. **My Goals** has a month calendar: green dot = all done, hollow dot = coming up, amber dot = overdue. The whole app is a soft green that follows light and dark mode.

## Focus lock: what it does and does not do

Android has no built-in way to allow only some apps, so Any Goal uses two special permissions that **you** switch on:

- **Display over other apps:** shows a plain cover screen ("Finish your task first") over any app you did not choose. The cover has *Back to my task* and *Please Don't Quit*.
- **Usage access:** lets Any Goal see which app is in front. It never reads app content.

How it behaves:

- A small service runs only while a task screen or a task is active, and checks the front app about every 0.7 seconds.
- Always allowed: Phone and the in-call screen, the keyboard, system UI (notifications, quick settings), permission dialogs, and the emergency dialer.
- Your chosen apps can only be changed **outside a task**.
- It **fails open**: a task screen you never answered ends its lock after 20 minutes, a running task lock ends at the time you chose, and no lock can last longer than 2 hours. If the phone stops the service, the cover disappears.
- Without the two permissions, tasks still work as reminders and checklists, but nothing is blocked.
- This is a self-control tool, not tamper-proof security. You can still reboot, use safe mode, or remove the permissions.

## Reminders and the "after unlock" part

- **Always-on watcher (optional, on by default):** a tiny ongoing notification ("Any Goal is watching your task times"). It notices when you unlock the phone and shows your due tasks, and repeats the reminder every 10 or 15 minutes. Turn it off in **Settings > Reminders**.
- **Backup alarms:** even without the watcher, an alarm at each time of day posts a gentle notification ("Tasks are due") that never shows your task text.
- Quiet hours (default 23:00 to 06:00) never interrupt you. Calls are never interrupted either.
- **Honest limit:** to open the full screen from the background, Android needs the "Display over other apps" permission, and some newer phones (Android 15 and above) are stricter. If Android refuses, you still get the notification and can tap it. Phone makers with aggressive battery saving may stop the watcher; the alarms still work.

## Build locally

You need Android Studio with JDK 17.

1. Open this folder in Android Studio and let Gradle sync. (If it wants a wrapper: install Gradle 8.7 and run `gradle wrapper --gradle-version 8.7` once. CI does not need it.)
2. Unit tests: `gradle :app:testDebugUnitTest`
3. Debug APK: `gradle :app:assembleDebug` (output: `app/build/outputs/apk/debug/app-debug.apk`)
4. UI test (emulator or phone): `gradle :app:connectedDebugAndroidTest`

## GitHub Actions APK

1. Push to GitHub.
2. Open **Actions > Build debug APK** (it runs on every push, or use **Run workflow**).
3. Download the artifact **any-goal-debug-apk** (a zip containing `app-debug.apk`).

## Install on a phone

1. Copy `app-debug.apk` to the phone and open it from Files.
2. Allow "Install unknown apps" for that file manager only, then tap Install.
3. Open Any Goal, finish setup, then allow the two focus-lock permissions when asked (Today > Turn on lock).

## Data survives uninstall

- During setup you choose (or create) a folder, for example **Any Goal Data** (pick a subfolder: Android 11 and above blocks the top of storage and Downloads).
- Any Goal writes `anygoal-vault.json` there after every change. **Settings > Data and Backups > Export backup** creates `anygoal-backup-YYYY-MM-DD.json`.
- The files stay when you uninstall. Files are versioned (`schemaVersion`) for migrations. Old version-1 vaults (single objective) are converted automatically to one goal plus its open action.
- If you skip the folder, data lives in private app storage and **is deleted on uninstall**. The app warns you.

### Restore after reinstall

1. Install and open Any Goal, tap **Restore existing data**.
2. Pick the **same folder** (uninstalling keeps the files, but Android removes the old folder permission).
3. If the vault is encrypted, enter your passphrase.

You can also restore one file: **Data and Backups > Import / restore from a backup file**. Invalid, damaged or too-new files are rejected with a plain message and nothing changes.

## Encryption

- **Standard:** readable JSON, easiest recovery.
- **Encrypted:** AES-256-GCM (tampering is detected). Key from your passphrase via PBKDF2-HMAC-SHA256 (210,000 rounds, random salt, fresh IV on every save).
- The passphrase is **never stored** (a stored key would be lost on uninstall). Any Goal asks for it after the app process restarts.
- **If you forget the passphrase, nobody can recover the data.**

## What is stored where

- In your folder: goals, tasks, a small log of starts, finishes, Later and emergency exits, settings, and the package names of your chosen apps.
- In private app storage: a schedule copy (times, flags, task ids and chosen app package names, **no goal or task text**), the folder link, the storage mode, and a tiny lock record (never your task text).
- No analytics, ads, accounts, device identifiers or crash reporting. No logging calls. Cloud backup and device transfer are switched off.

## Permissions

| Permission | Why |
|---|---|
| `POST_NOTIFICATIONS` | Gentle reminders and the session notifications |
| `RECEIVE_BOOT_COMPLETED` | Re-plan reminders and restart the watcher after reboot |
| `SYSTEM_ALERT_WINDOW` | The cover screen over apps you did not choose, and opening the task screen from the background |
| `PACKAGE_USAGE_STATS` | See which app is in front during a task |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | The task-lock service and the optional watcher, which Android requires to show a notification |

There is **no Internet permission**. A unit test fails the build if it is ever added.

## Dependencies

| Dependency | Why |
|---|---|
| Compose BOM, `compose.ui`, `material3` | Interface |
| `core-ktx` | Kotlin helpers, app icons |
| `activity-compose` | Compose host, folder and file pickers, back handling |
| `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose` | ViewModel, lifecycle-aware state |
| `documentfile` | Reading and writing in your chosen folder |
| `kotlinx-serialization-json` | JSON vault format |
| test: `junit`, `ui-test-junit4`, `ui-test-manifest`, `androidx.test.ext:junit`, `androidx.test:runner` | Tests |

Encryption uses standard `javax.crypto`. No third-party crypto.

## Project layout

```
app/src/main/java/app/anygoal/
  MainActivity.kt        Entry point (icon, reminder, notification)
  model/Models.kt        Goal, Task, Slot, settings, vault (schema v2)
  engine/                Planner (due, overdue, gap suggestions), Decisions, ReminderPlan
  focus/                 FocusService (cover screen), LockStore, rules, permissions
  notify/                DueLauncher, WatcherService, alarms, boot receiver
  data/                  VaultCodec (JSON + AES-GCM + migration), Stores, Repository
  ui/                    Today, My Goals (calendar, goals, days), Settings, task screen
app/src/test/            Planner, decisions, reminders, JSON, encryption, focus rules, manifest
app/src/androidTest/     Onboarding UI test, installed-permission test
.github/workflows/build.yml
```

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
