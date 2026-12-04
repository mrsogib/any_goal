package app.anygoal.notify

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.anygoal.MainActivity
import app.anygoal.R
import app.anygoal.data.MirrorStore
import app.anygoal.engine.ReminderPlan

object ReminderScheduler {
    const val ACTION = "app.anygoal.REMINDER"
    const val CHANNEL = "checkin"

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 1, Intent(ctx, AlarmReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val at = MirrorStore.read(ctx)?.let { ReminderPlan.next(it, System.currentTimeMillis()) }
        if (at == null) am.cancel(pending(ctx)) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx))
    }

    fun cancel(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx))
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val m = MirrorStore.read(ctx) ?: return
        val now = System.currentTimeMillis()
        if (ReminderPlan.mayNotify(m, now)) {
            post(ctx)
            MirrorStore.write(ctx, m.copy(lastReminderAt = now))
        }
        ReminderScheduler.schedule(ctx)
    }

    private fun post(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ReminderScheduler.CHANNEL, "Check-in reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, 2,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_CHECKIN, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // The text never contains your goal.
        val n: Notification = Notification.Builder(ctx, ReminderScheduler.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Any Goal")
            .setContentText("A quiet moment to check in, whenever you are ready.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(1001, n)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) ReminderScheduler.schedule(ctx)
    }
}
