package app.anygoal.focus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import app.anygoal.MainActivity
import app.anygoal.R
import app.anygoal.data.MirrorStore

/**
 * Runs only while a focus session is active. Every 0.7 seconds it checks which app is in front.
 * If it is not one of your chosen apps, it shows a plain cover screen with two buttons:
 * "Back to my task" and "Emergency exit". It never reads app content, and stores and sends nothing.
 * It stops by itself when the session ends, and it fails open: if anything breaks, the cover goes away.
 */
class FocusService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: LinearLayout? = null
    private var timeView: TextView? = null
    private var lastQuery = 0L
    private var current: String? = null
    private var chosen: Set<String> = emptySet()
    private var always: Set<String> = emptySet()

    private val tick = object : Runnable {
        override fun run() {
            if (step()) handler.postDelayed(this, 700)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = notification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ID, n)
        chosen = MirrorStore.read(this)?.settings?.allowedApps?.toSet() ?: emptySet()
        always = FocusPermissions.alwaysAllowed(this)
        current = packageName
        lastQuery = System.currentTimeMillis() - 5_000
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        hideOverlay()
        super.onDestroy()
    }

    private fun step(): Boolean {
        val now = System.currentTimeMillis()
        if (LockStore.phase(this, now) == LockRules.NONE) {
            hideOverlay()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return false
        }
        if (!FocusPermissions.canEnforce(this)) {
            hideOverlay()
            return true
        }
        poll(now)
        val fg = current
        if (fg == null || AllowList.isAllowed(fg, packageName, chosen, always)) hideOverlay() else showOverlay(now)
        return true
    }

    @Suppress("DEPRECATION")
    private fun poll(now: Long) {
        val usm = getSystemService(UsageStatsManager::class.java) ?: return
        val events = usm.queryEvents(lastQuery, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) current = e.packageName
        }
        lastQuery = now - 2_000
    }

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    private fun openApp(emergency: Boolean) {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra(MainActivity.EXTRA_EMERGENCY, emergency),
        )
    }

    private fun showOverlay(now: Long) {
        if (overlay == null) {
            val root = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(0xF2101620.toInt())
                setPadding(dp(32), dp(32), dp(32), dp(32))
                isClickable = true
            }
            val title = TextView(this).apply { text = "Finish your task first"; textSize = 26f; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
            val time = TextView(this).apply { textSize = 18f; setTextColor(0xFFB4BCCB.toInt()); gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(24)) }
            val back = Button(this).apply { text = "Back to my task"; minHeight = dp(56); setOnClickListener { openApp(false) } }
            val exit = Button(this).apply { text = "Please Don't Quit"; minHeight = dp(56); setOnClickListener { openApp(true) } }
            val lpBtn = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) }
            root.addView(title)
            root.addView(time)
            root.addView(back, lpBtn)
            root.addView(exit, lpBtn)
            val lp = WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            )
            try {
                getSystemService(WindowManager::class.java).addView(root, lp)
                overlay = root
                timeView = time
            } catch (_: Exception) {
                return
            }
        }
        val ends = LockStore.endsAt(this)
        timeView?.text = if (ends > now) "${(ends - now) / 60_000 + 1} min left" else "Your task is waiting."
    }

    private fun hideOverlay() {
        overlay?.let {
            try {
                getSystemService(WindowManager::class.java).removeView(it)
            } catch (_: Exception) {
            }
        }
        overlay = null
        timeView = null
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Focus session", NotificationManager.IMPORTANCE_LOW))
        fun pi(code: Int, emergency: Boolean) = PendingIntent.getActivity(
            this, code,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_EMERGENCY, emergency)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val exit = Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_notification), "Please Don't Quit", pi(11, true)).build()
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Any Goal task session")
            .setContentText("Only your chosen apps are open. Finish your task, or use Please Don't Quit.")
            .setContentIntent(pi(10, false))
            .addAction(exit)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val NOTIF_ID = 2001
        private const val CHANNEL = "focus"
    }
}
