package com.mrsogib.focus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.util.Date

/**
 * Runs the timer as a foreground service so it keeps going with the screen off.
 * Simple mode : one block (max 3 h) with periodic water/move/walk/eye reminders.
 * Pomodoro    : focus -> short break (long break every 4th round) until the 3 h cap,
 *               each break notification suggests one of the enabled activities.
 */
class FocusService : Service() {

    companion object {
        const val ACTION_START = "com.mrsogib.focus.START"
        const val ACTION_PAUSE = "com.mrsogib.focus.PAUSE"
        const val ACTION_RESUME = "com.mrsogib.focus.RESUME"
        const val ACTION_STOP = "com.mrsogib.focus.STOP"
        private const val CH_RUN = "run"
        private const val CH_ALERT = "alert"
        private const val CH_QUIET = "quiet"
        private const val ID_RUN = 1
        private const val ID_ALERT = 2

        // CHANGED (what): one shared constant for the PendingIntent flags.
        // (how) FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT, exactly the flags used before.
        // (why) the same two-flag expression was repeated in openIntent() and actionIntent().
        private const val PI_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }

    private val handler = Handler(Looper.getMainLooper())
    private var cfg = Config()
    private var lastTick = 0L
    private var nextRemind = 0L
    private var tipIdx = 0
    private var wl: PowerManager.WakeLock? = null

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (FocusState.phase != Phase.IDLE) handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> begin()
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_STOP -> if (FocusState.phase == Phase.IDLE) stopSelf() else finish(false)
            else -> if (FocusState.phase == Phase.IDLE) stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        releaseWake()
        super.onDestroy()
    }

    // ---------- session control ----------

    private fun begin() {
        if (FocusState.phase != Phase.IDLE) return
        cfg = Prefs.load(this)
        val now = SystemClock.elapsedRealtime()
        // Hard cap: a session can never be longer than 3 hours.
        val total = cfg.totalMin.coerceIn(5, 180) * 60_000L
        val first = if (cfg.pomodoro) cfg.focusMin * 60_000L else total
        FocusState.apply {
            sessionEnd = now + total
            phase = Phase.FOCUS
            paused = false
            cycle = 0
            focusedMs = 0
            tip = ""
            tipUntil = 0
            phaseStart = now
            phaseEnd = minOf(now + first, sessionEnd)
        }
        lastTick = now
        nextRemind = now + cfg.remindMin * 60_000L
        tipIdx = 0

        val n = runningNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID_RUN, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID_RUN, n)
        }
        // Keeps the CPU awake so the 1 s ticker is not frozen with the screen off.
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "focus:timer").apply {
            acquire(4 * 60 * 60 * 1000L)
        }
        handler.postDelayed(ticker, 1000)
    }

    private fun pause() {
        val s = FocusState
        if (s.phase == Phase.IDLE || s.paused) return
        val now = SystemClock.elapsedRealtime()
        if (s.phase == Phase.FOCUS) s.focusedMs += now - lastTick
        s.paused = true
        s.pausedAt = now
        updateRunning()
    }

    private fun resume() {
        val s = FocusState
        if (!s.paused) return
        val now = SystemClock.elapsedRealtime()
        val d = now - s.pausedAt
        // Shift every deadline by the paused time, the session cap moves too.
        s.phaseStart += d
        s.phaseEnd += d
        s.sessionEnd += d
        nextRemind += d
        lastTick = now
        s.paused = false
        updateRunning()
    }

    private fun finish(completed: Boolean) {
        handler.removeCallbacks(ticker)
        val s = FocusState
        val now = SystemClock.elapsedRealtime()
        if (!s.paused && s.phase == Phase.FOCUS) s.focusedMs += now - lastTick
        val ms = s.focusedMs
        s.tip = ""
        Prefs.addSession(this, ms)
        s.phase = Phase.IDLE
        s.paused = false
        releaseWake()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (completed) alert("Session complete", "You focused for ${ms / 60_000} min. Well done!")
        stopSelf()
    }

    private fun releaseWake() {
        wl?.let { if (it.isHeld) it.release() }
        wl = null
    }

    // ---------- ticking ----------

    private fun tick() {
        val s = FocusState
        if (s.paused || s.phase == Phase.IDLE) return
        val now = SystemClock.elapsedRealtime()
        if (s.phase == Phase.FOCUS) s.focusedMs += now - lastTick
        lastTick = now

        if (now >= s.sessionEnd) { finish(true); return }
        if (now >= s.phaseEnd) { nextPhase(now); return }

        // Simple mode: periodic reminder while the timer keeps running.
        if (!cfg.pomodoro && now >= nextRemind) {
            nextRemind += cfg.remindMin * 60_000L
            if (s.sessionEnd - now > 60_000) {
                val tip = nextTip()
                s.tip = tip
                s.tipUntil = now + 60_000   // shown calmly for one minute
                alert("Quick break?", tip)
            }
        }
    }

    private fun nextPhase(now: Long) {
        val s = FocusState
        val len: Long
        if (s.phase == Phase.FOCUS) {
            s.cycle++
            val long = s.cycle % 4 == 0
            s.phase = if (long) Phase.LONG else Phase.SHORT
            val min = if (long) cfg.longMin else cfg.shortMin
            len = min * 60_000L
            val tip = if (long && cfg.walk) "Take a proper walk" else nextTip()
            s.tip = tip
            s.tipUntil = 0
            alert(if (long) "Long break · $min min" else "Break · $min min", tip)
        } else {
            s.phase = Phase.FOCUS
            len = cfg.focusMin * 60_000L
            s.tip = ""
            alert("Back to focus", "Round ${s.cycle + 1} · ${cfg.focusMin} min")
        }
        s.phaseStart = now
        s.phaseEnd = minOf(now + len, s.sessionEnd)
        lastTick = now
        updateRunning()
    }

    // ---------- break ideas ----------

    private fun nextTip(): String {
        val list = buildList {
            if (cfg.water) add("Drink a glass of water")
            if (cfg.move) add("Stand up, stretch or do a few squats")
            if (cfg.walk) add("Take a short walk")
            if (cfg.eyes) add("Look 20 ft away for 20 seconds")
        }
        return if (list.isEmpty()) "Rest for a moment" else list[tipIdx++ % list.size]
    }

    // ---------- notifications ----------

    private fun createChannels() {
        // CHANGED (what): channels are created only on Android 8+ (API 26).
        // (how) early return below that; the notifications get their importance, sound and
        // vibration directly from builder() instead.
        // (why) notification channels do not exist on Android 6 and 7, so the old code
        // would crash there.
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_RUN, "Running timer", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Break reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 200, 300)
            }
        )
        // Used when "sound and vibration" is switched off in the app.
        nm.createNotificationChannel(
            NotificationChannel(CH_QUIET, "Silent reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    // CHANGED (what): one builder() helper creates every notification builder.
    // (how) Android 8+ uses the channel; Android 6/7 get the same behaviour set on the
    // notification: low priority for the running timer, high priority with default sound
    // and the same vibration for break alerts, no sound or vibration for the silent kind.
    // (why) Notification.Builder(context, channelId) only exists from Android 8.
    @Suppress("DEPRECATION")
    private fun builder(channel: String): Notification.Builder {
        if (Build.VERSION.SDK_INT >= 26) return Notification.Builder(this, channel)
        val b = Notification.Builder(this)
        when (channel) {
            CH_RUN -> b.setPriority(Notification.PRIORITY_LOW)
            CH_ALERT -> b.setPriority(Notification.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_SOUND)
                .setVibrate(longArrayOf(0, 300, 200, 300))
            else -> b.setPriority(Notification.PRIORITY_DEFAULT)
        }
        return b
    }

    /** During a session, tapping a notification returns to the calm session screen. */
    private fun openIntent(): PendingIntent {
        val cls = if (FocusState.phase != Phase.IDLE) SessionActivity::class.java else MainActivity::class.java
        return PendingIntent.getActivity(
            this, 0, Intent(this, cls), PI_FLAGS
        )
    }

    private fun actionIntent(action: String, code: Int): PendingIntent = PendingIntent.getService(
        this, code, Intent(this, FocusService::class.java).setAction(action), PI_FLAGS
    )

    private fun action(title: String, action: String, code: Int): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_stat), title, actionIntent(action, code)
        ).build()

    private fun runningNotification(): Notification {
        val s = FocusState
        val now = SystemClock.elapsedRealtime()
        val label = when (s.phase) {
            Phase.SHORT -> "Short break"
            Phase.LONG -> "Long break"
            else -> "Focus"
        }
        val b = builder(CH_RUN)
            .setSmallIcon(R.drawable.ic_stat)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent())
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        if (s.paused) {
            b.setContentTitle("Paused · $label").setContentText("Tap Resume to continue")
            b.addAction(action("Resume", ACTION_RESUME, 1))
        } else {
            val endClock = android.text.format.DateFormat.getTimeFormat(this)
                .format(Date(System.currentTimeMillis() + (s.sessionEnd - now)))
            // The system draws the live countdown, so no per-second updates are needed.
            b.setContentTitle(label).setContentText("Session ends at $endClock")
            // CHANGED (what): the live countdown in the notification is set only on Android 7+.
            // (how) the three calls moved inside an API 24 check; text is unchanged.
            // (why) setChronometerCountDown does not exist on Android 6, which still shows
            // the title and the "Session ends at" time.
            if (Build.VERSION.SDK_INT >= 24) {
                b.setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setWhen(System.currentTimeMillis() + (s.phaseEnd - now))
            }
            b.addAction(action("Pause", ACTION_PAUSE, 2))
        }
        b.addAction(action("Stop", ACTION_STOP, 3))
        return b.build()
    }

    private fun updateRunning() {
        getSystemService(NotificationManager::class.java).notify(ID_RUN, runningNotification())
    }

    private fun alert(title: String, text: String) {
        val n = builder(if (cfg.sound) CH_ALERT else CH_QUIET)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openIntent())
            .build()
        getSystemService(NotificationManager::class.java).notify(ID_ALERT, n)
    }
}
