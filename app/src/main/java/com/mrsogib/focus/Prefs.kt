package com.mrsogib.focus

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** User settings. totalMin is the hard cap for one session (max 180 = 3 hours). */
data class Config(
    val pomodoro: Boolean = true,
    val totalMin: Int = 120,
    val focusMin: Int = 25,
    val shortMin: Int = 5,
    val longMin: Int = 15,
    val remindMin: Int = 30,   // used in simple (non-pomodoro) mode
    val water: Boolean = true,
    val move: Boolean = true,
    val walk: Boolean = true,
    val eyes: Boolean = true,
    val sound: Boolean = true,
    val keepOn: Boolean = true
)

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("focus", Context.MODE_PRIVATE)

    fun load(c: Context): Config {
        val p = sp(c)
        val d = Config()
        return Config(
            p.getBoolean("pomo", d.pomodoro), p.getInt("total", d.totalMin),
            p.getInt("focus", d.focusMin), p.getInt("short", d.shortMin),
            p.getInt("long", d.longMin), p.getInt("remind", d.remindMin),
            p.getBoolean("water", d.water), p.getBoolean("move", d.move),
            p.getBoolean("walk", d.walk), p.getBoolean("eyes", d.eyes),
            p.getBoolean("sound", d.sound), p.getBoolean("keepOn", d.keepOn)
        )
    }

    fun save(c: Context, g: Config) {
        sp(c).edit()
            .putBoolean("pomo", g.pomodoro).putInt("total", g.totalMin)
            .putInt("focus", g.focusMin).putInt("short", g.shortMin)
            .putInt("long", g.longMin).putInt("remind", g.remindMin)
            .putBoolean("water", g.water).putBoolean("move", g.move)
            .putBoolean("walk", g.walk).putBoolean("eyes", g.eyes)
            .putBoolean("sound", g.sound).putBoolean("keepOn", g.keepOn)
            .apply()
    }

    private fun day(ts: Long) = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(ts))

    /** Adds a finished/stopped session to today's stats. Under 1 minute is ignored. */
    fun addSession(c: Context, focusedMs: Long) {
        if (focusedMs < 60_000) return
        val k = day(System.currentTimeMillis())
        val p = sp(c)
        p.edit()
            .putLong("sec_$k", p.getLong("sec_$k", 0) + focusedMs / 1000)
            .putInt("n_$k", p.getInt("n_$k", 0) + 1)
            .apply()
    }

    /** Today: (focused minutes, sessions). */
    fun today(c: Context): Pair<Long, Int> {
        val k = day(System.currentTimeMillis())
        val p = sp(c)
        return Pair(p.getLong("sec_$k", 0) / 60, p.getInt("n_$k", 0))
    }

    /** Focused minutes over the last 7 days (today included). */
    fun week(c: Context): Long {
        val p = sp(c)
        val cal = Calendar.getInstance()
        var sum = 0L
        repeat(7) {
            sum += p.getLong("sec_" + day(cal.timeInMillis), 0)
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return sum / 60
    }

    // ---------- session screen: allowed apps and display ----------

    /** Ordered package names shown in the bottom row of the session screen. */
    fun allowed(c: Context): List<String> =
        (sp(c).getString("allowed", "") ?: "").split("\n").filter { it.isNotBlank() }

    fun setAllowed(c: Context, list: List<String>) {
        sp(c).edit().putString("allowed", list.joinToString("\n")).apply()
    }

    /** Name shown for an app: the user's own name, else the label saved when it was allowed. */
    fun appName(c: Context, pkg: String): String =
        sp(c).getString("nm_$pkg", null) ?: sp(c).getString("dl_$pkg", null) ?: pkg

    fun hasCustomName(c: Context, pkg: String) = sp(c).getString("nm_$pkg", null) != null

    fun setDefaultLabel(c: Context, pkg: String, label: String) {
        sp(c).edit().putString("dl_$pkg", label).apply()
    }

    /** Blank name = back to the app's own name. */
    fun setCustomName(c: Context, pkg: String, name: String) {
        val e = sp(c).edit()
        if (name.isBlank()) e.remove("nm_$pkg") else e.putString("nm_$pkg", name.trim())
        e.apply()
    }

    /** 0 = icon only, 1 = name only, 2 = icon and name. */
    fun appMode(c: Context): Int = sp(c).getInt("appMode", 2)
    fun setAppMode(c: Context, m: Int) { sp(c).edit().putInt("appMode", m).apply() }

    /** Strict = screen pinning, no other apps can be opened during a session. */
    fun strict(c: Context): Boolean = sp(c).getBoolean("strict", false)
    fun setStrict(c: Context, b: Boolean) { sp(c).edit().putBoolean("strict", b).apply() }

    /** Block mode: bring the session screen back when a non-allowed app opens (needs Accessibility). */
    fun block(c: Context): Boolean = sp(c).getBoolean("block", false)
    fun setBlock(c: Context, b: Boolean) { sp(c).edit().putBoolean("block", b).apply() }
}
