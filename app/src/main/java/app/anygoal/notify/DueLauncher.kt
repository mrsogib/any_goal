package app.anygoal.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import app.anygoal.MainActivity
import app.anygoal.R
import app.anygoal.focus.FocusPermissions
import app.anygoal.focus.LockRules
import app.anygoal.focus.LockStore

/** Brings the full-screen task screen up (or, if Android does not allow that, posts a gentle notification). */
object DueLauncher {
    const val CHANNEL = "due"
    const val NOTIF_ID = 1001

    private fun inCall(ctx: Context): Boolean {
        val mode = ctx.getSystemService(AudioManager::class.java)?.mode ?: return false
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE
    }

    private fun intent(ctx: Context): Intent = Intent(ctx, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        .putExtra(MainActivity.EXTRA_DUE, true)

    fun prompt(ctx: Context) {
        if (inCall(ctx)) return
        if (LockStore.phase(ctx) == LockRules.RUNNING) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Tasks due", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 3, intent(ctx), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // The text never contains your goals or tasks.
        nm.notify(
            NOTIF_ID,
            android.app.Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Any Goal")
                .setContentText("Tasks are due. Open when you are ready.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
        if (FocusPermissions.hasOverlay(ctx)) {
            try {
                ctx.startActivity(intent(ctx))
            } catch (_: Exception) {
            }
        }
    }

    fun clear(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID)
    }
}
