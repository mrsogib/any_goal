package app.anygoal.focus

/** Pure rules (no Android), so they can be unit tested. */
object LockRules {
    const val NONE = 0
    const val GATE = 1      // Intent Screen is up, task not started yet
    const val RUNNING = 2   // task session running
    const val MAX_MS = 2L * 3_600_000L   // safety: a lock can never last longer than 2 hours
    const val GATE_MS = 20L * 60_000L    // safety: a lock that was never started ends after 20 minutes

    /** Returns the lock phase that is really in force at [now]. Locks always fail open (they end by themselves). */
    fun effective(phase: Int, startedAt: Long, now: Long, endsAt: Long = 0): Int {
        if (phase == NONE) return NONE
        if (now - startedAt > MAX_MS) return NONE
        if (phase == GATE && now - startedAt > GATE_MS) return NONE
        if (phase == RUNNING && endsAt > 0 && now > endsAt) return NONE // the lock length you chose at Start
        return phase
    }
}

object AllowList {
    /** Phone counts as one of the 8. */
    const val MAX_APPS = 8
    const val MAX_CHOSEN = MAX_APPS - 1

    fun isAllowed(pkg: String, own: String, chosen: Set<String>, always: Set<String>): Boolean =
        pkg == own || pkg in always || pkg in chosen

    fun normalize(chosen: List<String>, phone: String?): List<String> =
        chosen.filter { it != phone }.distinct().take(MAX_CHOSEN)

    fun canAdd(chosen: Collection<String>): Boolean = chosen.size < MAX_CHOSEN
}
