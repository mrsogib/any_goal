package app.anygoal.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.anygoal.data.MirrorStore
import app.anygoal.engine.ReminderPlan

/** Backup reminders using alarms, for when the always-on watcher is switched off or stopped by the phone. */
object ReminderScheduler {
    const val ACTION = "app.anygoal.REMINDER"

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
        if (ReminderPlan.shouldPrompt(m, now)) {
            DueLauncher.prompt(ctx)
            MirrorStore.write(ctx, m.copy(lastReminderAt = now))
        }
        ReminderScheduler.schedule(ctx)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        ReminderScheduler.schedule(ctx)
        if (MirrorStore.read(ctx)?.settings?.unlockWatcher == true) WatcherService.sync(ctx, true)
    }
}
