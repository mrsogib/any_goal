package com.mrsogib.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * User settings. totalMin is the length of one session (1 to 180 minutes, 3 hours is the hard cap).
 * The time values always go through TimePlan.normalize so they fit each other.
 */
data class Config(
    val pomodoro: Boolean = true,
    // CHANGED (what): the default session length is now 1 minute (was 120).
    // (how) only the default changed; the other times are pulled into their limits by
    // TimePlan.normalize when settings are loaded, so a 1 minute session gets a 1 minute focus.
    // (why) owner wants a 1 minute default.
    val totalMin: Int = 1,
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
        // CHANGED: the loaded values go through TimePlan.normalize so they always fit each other.
        return TimePlan.normalize(Config(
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
        ))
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

    // ---------- session screen: the 10 app slots and display ----------

    const val SLOTS = 10

    // CHANGED (what): allowed apps are now 10 fixed slots (5 per row, 2 rows) that can have
    // gaps, instead of a plain list.
    // (how) stored under the key "slots", one package per line, an empty line = empty slot.
    // If "slots" was never saved: an old "allowed" list is carried over, otherwise slot 1 gets
    // the phone's default dialer app and is saved at once.
    // (why) owner wants to place apps on the focus screen by hand, and the default phone app
    // allowed from the start.
    fun slots(c: Context): List<String> {
        val p = sp(c)
        val raw = p.getString("slots", null)
        val list: List<String> = when {
            raw != null -> raw.split("\n")
            p.contains("allowed") -> (p.getString("allowed", "") ?: "").split("\n").filter { it.isNotBlank() }
            else -> listOf(defaultDialer(c) ?: "").also { setSlots(c, padSlots(it)) }
        }
        return padSlots(list)
    }

    private fun padSlots(list: List<String>) = List(SLOTS) { list.getOrNull(it) ?: "" }

    fun setSlots(c: Context, list: List<String>) {
        sp(c).edit().putString("slots", padSlots(list).joinToString("\n")).apply()
    }

    /** Apps that may be opened during focus time: the filled slots, in order. */
    fun allowed(c: Context): List<String> = slots(c).filter { it.isNotBlank() }

    /** The phone's default dialer package, or null when the phone has none. */
    private fun defaultDialer(c: Context): String? {
        try {
            val tm = c.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val pkg = tm?.defaultDialerPackage
            if (!pkg.isNullOrBlank()) return pkg
        } catch (e: Exception) { /* fall through to the dial intent below */ }
        try {
            val pkg = c.packageManager
                .resolveActivity(Intent(Intent.ACTION_DIAL), PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
            if (pkg != null && pkg != "android") return pkg
        } catch (e: Exception) { /* no dialer */ }
        return null
    }

    // CHANGED (what): app names are looked up from the phone when no own name is saved.
    // (how) order: the user's own name, the app's current label, an older saved label, the package.
    // (why) the default dialer is allowed without ever passing through the settings screen, so
    // no label was saved for it.
    private fun systemLabel(c: Context, pkg: String): String? = try {
        val pm = c.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { null }

    /** The app's own name (ignores any custom name). */
    fun systemName(c: Context, pkg: String): String =
        systemLabel(c, pkg) ?: sp(c).getString("dl_$pkg", null) ?: pkg

    /** Name shown for an app on the session screen: the user's own name, else the app's name. */
    fun appName(c: Context, pkg: String): String =
        sp(c).getString("nm_$pkg", null) ?: systemName(c, pkg)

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
