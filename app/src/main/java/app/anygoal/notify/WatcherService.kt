package app.anygoal.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import app.anygoal.R
import app.anygoal.data.MirrorStore
import app.anygoal.engine.ReminderPlan

/**
 * Optional small always-on service (you can turn it off in Reminders). It does two things:
 *  - notices when you unlock the phone and shows your due tasks,
 *  - checks every 30 seconds whether a task's time has come and the reminder should repeat.
 * It reads only times and flags, never task text. Nothing is sent anywhere.
 */
class WatcherService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var registered = false

    private val unlock = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_USER_PRESENT) check(true)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            check(false)
            handler.postDelayed(this, 30_000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val n = notification()
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTIF_ID, n)
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!registered) {
            registerReceiver(unlock, IntentFilter(Intent.ACTION_USER_PRESENT))
            registered = true
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (registered) {
            try {
                unregisterReceiver(unlock)
            } catch (_: Exception) {
            }
            registered = false
        }
        super.onDestroy()
    }

    private fun check(onUnlock: Boolean) {
        val m = MirrorStore.read(this) ?: return
        if (!m.settings.unlockWatcher) {
            stopSelf()
            return
        }
        val now = System.currentTimeMillis()
        if (ReminderPlan.dueNow(m, now).isEmpty()) return
        if (ReminderPlan.isQuiet(m.settings, now) || m.state.bypassUntil > now) return
        val last = maxOf(m.state.lastShownAt, m.lastReminderAt)
        val gap = if (onUnlock) 20_000L else m.settings.repeatMinutes * 60_000L
        if (now - last < gap) return
        DueLauncher.prompt(this)
        MirrorStore.write(this, m.copy(lastReminderAt = now))
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Watching task times", NotificationManager.IMPORTANCE_MIN))
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Any Goal is watching your task times")
            .setContentText("Turn this off anytime in Reminders.")
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val NOTIF_ID = 2002
        private const val CHANNEL = "watch"

        fun sync(ctx: Context, enabled: Boolean) {
            try {
                if (enabled) ctx.startForegroundService(Intent(ctx, WatcherService::class.java))
                else ctx.stopService(Intent(ctx, WatcherService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
