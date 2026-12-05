package app.anygoal.focus

import android.content.Context
import android.content.Intent

/** Small private record of the lock. It never contains your task text. */
object LockStore {
    private const val PREFS = "anygoal_lock"
    private fun p(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun phase(ctx: Context, now: Long = System.currentTimeMillis()): Int {
        val raw = p(ctx).getInt("phase", 0)
        val eff = LockRules.effective(raw, p(ctx).getLong("startedAt", 0), now, p(ctx).getLong("endsAt", 0))
        if (raw != 0 && eff == 0) p(ctx).edit().clear().apply()
        return eff
    }

    fun endsAt(ctx: Context): Long = p(ctx).getLong("endsAt", 0)

    fun begin(ctx: Context, now: Long = System.currentTimeMillis()) {
        p(ctx).edit().putInt("phase", LockRules.GATE).putLong("startedAt", now).putLong("endsAt", 0).apply()
    }

    fun run(ctx: Context, minutes: Int, now: Long = System.currentTimeMillis()) {
        p(ctx).edit().putInt("phase", LockRules.RUNNING).putLong("startedAt", now).putLong("endsAt", now + minutes * 60_000L).apply()
    }

    fun extend(ctx: Context, minutes: Int, now: Long = System.currentTimeMillis()) {
        val e = maxOf(endsAt(ctx), now) + minutes * 60_000L
        p(ctx).edit().putLong("endsAt", e).apply()
    }

    fun end(ctx: Context) {
        p(ctx).edit().clear().apply()
    }
}

object FocusController {
    fun begin(ctx: Context) {
        LockStore.begin(ctx)
        ensureService(ctx)
    }

    fun run(ctx: Context, minutes: Int) {
        LockStore.run(ctx, minutes)
        ensureService(ctx)
    }

    fun extend(ctx: Context, minutes: Int) = LockStore.extend(ctx, minutes)

    fun end(ctx: Context) {
        LockStore.end(ctx)
        try {
            ctx.stopService(Intent(ctx, FocusService::class.java))
        } catch (_: Exception) {
        }
    }

    private fun ensureService(ctx: Context) {
        if (!FocusPermissions.canEnforce(ctx)) return
        try {
            ctx.startForegroundService(Intent(ctx, FocusService::class.java))
        } catch (_: Exception) {
        }
    }
}
