package com.mrsogib.focus

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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

    // ---------- timer settings ----------

    // CHANGED (what): load() now fills Config with named arguments.
    // (how) same keys, same defaults, same order of reads; only "pomodoro = ..." etc. added.
    // (why) twelve positional values in a row are easy to swap by mistake when edited later.
    fun load(c: Context): Config {
        val p = sp(c)
        val d = Config()
        return Config(
            pomodoro = p.getBoolean("pomo", d.pomodoro),
            totalMin = p.getInt("total", d.totalMin),
            focusMin = p.getInt("focus", d.focusMin),
            shortMin = p.getInt("short", d.shortMin),
            longMin = p.getInt("long", d.longMin),
            remindMin = p.getInt("remind", d.remindMin),
            water = p.getBoolean("water", d.water),
            move = p.getBoolean("move", d.move),
            walk = p.getBoolean("walk", d.walk),
            eyes = p.getBoolean("eyes", d.eyes),
            sound = p.getBoolean("sound", d.sound),
            keepOn = p.getBoolean("keepOn", d.keepOn)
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

    // ---------- stats ----------

    // CHANGED (what): the day key ("20261219") comes from one cached SimpleDateFormat per
    // thread instead of a new one on every call.
    // (how) ThreadLocal keeps it thread-safe; the time zone is refreshed on each use so a
    // changed phone time zone still gives the right day, exactly like before. Same
    // "yyyyMMdd" keys, so old stats stay. java.time was NOT used because it needs Android 8.
    // (why) the old code built a new formatter on every call; week() did that seven times,
    // and the main screen used to call week() twice a second.
    private val DAY_FMT = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyyMMdd", Locale.US)
    }

    private fun day(ts: Long): String {
        val f = DAY_FMT.get()!!
        f.timeZone = TimeZone.getDefault()
        return f.format(Date(ts))
    }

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

    // CHANGED (what): setDefaultLabel skips the write when the label is already saved.
    // (how) compares with the stored value first and returns early.
    // (why) the settings list called this for every allowed app each time it opened, which
    // queued a disk write per app for no change.
    fun setDefaultLabel(c: Context, pkg: String, label: String) {
        val p = sp(c)
        if (p.getString("dl_$pkg", null) == label) return
        p.edit().putString("dl_$pkg", label).apply()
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
