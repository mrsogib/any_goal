package com.mrsogib.focus

/** Phases of a session. IDLE means nothing is running. */
enum class Phase { IDLE, FOCUS, SHORT, LONG }

/**
 * Live timer state. The service writes it, the screen only reads it.
 * Both run on the main thread of the same process, so a plain object is enough.
 * All times use SystemClock.elapsedRealtime() so wall-clock changes cannot break the timer.
 */
object FocusState {
    // CHANGED (what): removed the "paused" flag, the pause time and ref().
    // (how) nothing sets them any more; code that used ref() now reads the clock directly.
    // (why) owner rule: no pause and no early end during a session.
    @Volatile var phase = Phase.IDLE
    var phaseStart = 0L
    var phaseEnd = 0L
    var sessionEnd = 0L
    var cycle = 0          // finished focus rounds
    var focusedMs = 0L     // only real focus time, breaks excluded
    var tip = ""          // gentle break suggestion shown on the session screen
    var tipUntil = 0L      // 0 = show while the phase lasts, else hide after this time

    fun fmt(ms: Long): String {
        val s = (maxOf(ms, 0L) + 999) / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }
}
