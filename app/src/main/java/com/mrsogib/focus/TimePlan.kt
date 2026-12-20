package com.mrsogib.focus

import kotlin.math.abs

/**
 * The five time settings (session length, focus, short break, long break, reminder) are tied
 * together here so they always make sense with each other. Nothing is hidden: each setting
 * keeps its slider, but the slider's minimum and maximum follow the other settings.
 *
 *  - Limits: focus can never be longer than the session, a short break never longer than
 *    focus, a long break never shorter than a short break, and so on (see the *Range
 *    functions).
 *  - Auto-fit: for a given session length, suggest() picks focus and break lengths close to
 *    25 / 5 / 15 minutes that make the session END exactly when a focus block ends (no tiny
 *    leftover block, no session that stops in the middle of a break).
 *  - Following: a value that still equals what auto-fit would have chosen is "automatic" and
 *    follows changes; a value the user set by hand is kept and only clamped into the new limits.
 */
object TimePlan {

    enum class Field { TOTAL, FOCUS, SHORT, LONG, REMIND }

    class Range(val min: Int, val max: Int)

    const val TOTAL_MIN = 1      // minutes
    const val TOTAL_MAX = 180    // hard cap: 3 hours

    // ---------- limits, each one depends on the others ----------

    fun totalRange() = Range(TOTAL_MIN, TOTAL_MAX)
    fun focusRange(total: Int) = Range(minOf(10, total), minOf(60, total))
    fun shortRange(focus: Int) = Range(minOf(3, focus), minOf(15, focus))
    fun longRange(short: Int, total: Int): Range {
        val lo = maxOf(short, minOf(10, total))
        return Range(lo, maxOf(lo, minOf(30, total)))
    }
    fun remindRange(total: Int) = Range(minOf(10, total), minOf(60, total))

    private fun Int.within(r: Range) = coerceIn(r.min, r.max)

    // ---------- auto-fit ----------

    private class Plan(val focus: Int, val short: Int, val long: Int, val remind: Int)

    private fun autoShort(focus: Int) = ((focus + 2) / 5).within(shortRange(focus))
    private fun autoLong(short: Int, total: Int) = (3 * short).within(longRange(short, total))

    /**
     * Focus, breaks and reminder that suit a session of [total] minutes. Tries every number of
     * focus rounds with focus 15..35 min and short break 3..8 min, keeps the plans whose rounds
     * and breaks add up to exactly [total] (a long break replaces every 4th short one, as the
     * timer does) and takes the one closest to 25 / 5. Sessions under 15 minutes are one block.
     */
    private fun suggest(total: Int): Plan {
        var best: Plan? = null
        var bestCost = Int.MAX_VALUE
        if (total >= 15) {
            for (rounds in 1..total / 15) for (f in 15..35) for (s in 3..8) {
                val l = autoLong(s, total)
                val breaks = rounds - 1
                val longs = breaks / 4
                if (rounds * f + (breaks - longs) * s + longs * l != total) continue
                val cost = abs(f - 25) + 2 * abs(s - 5)
                if (cost < bestCost) { bestCost = cost; best = Plan(f, s, l, 0) }
            }
        }
        val f = best?.focus ?: 25.within(focusRange(total))
        val s = best?.short ?: autoShort(f)
        val l = best?.long ?: autoLong(s, total)
        return Plan(f, s, l, 30.within(remindRange(total)))
    }

    // ---------- keeping everything consistent ----------

    /** Pulls every value into its limits, in the order the limits depend on each other. */
    fun normalize(c: Config): Config {
        val t = c.totalMin.within(totalRange())
        val f = c.focusMin.within(focusRange(t))
        val s = c.shortMin.within(shortRange(f))
        val l = c.longMin.within(longRange(s, t))
        val r = c.remindMin.within(remindRange(t))
        return c.copy(totalMin = t, focusMin = f, shortMin = s, longMin = l, remindMin = r)
    }

    /** The user moved one slider: apply it and let the other settings adapt. */
    fun adapt(c: Config, field: Field, value: Int): Config {
        val was = suggest(c.totalMin)
        val autoF = c.focusMin == was.focus
        val autoS = c.shortMin == was.short
        val autoL = c.longMin == was.long
        val autoR = c.remindMin == was.remind

        var t = c.totalMin
        var f = c.focusMin
        var s = c.shortMin
        var l = c.longMin
        var r = c.remindMin
        when (field) {
            Field.TOTAL -> {
                t = value.within(totalRange())
                val now = suggest(t)
                if (autoF) f = now.focus
                if (autoS) s = now.short
                if (autoL) l = now.long
                if (autoR) r = now.remind
            }
            Field.FOCUS -> {
                f = value
                if (autoS) s = autoShort(f.within(focusRange(t)))
                if (autoL) l = autoLong(s, t)
            }
            Field.SHORT -> {
                s = value
                if (autoL) l = autoLong(s, t)
            }
            Field.LONG -> l = value
            Field.REMIND -> r = value
        }
        return normalize(c.copy(totalMin = t, focusMin = f, shortMin = s, longMin = l, remindMin = r))
    }

    // ---------- slider stops ----------

    /**
     * Values a slider can stop on between [lo] and [hi]: every minute below 10, every 5 minutes
     * up to 60, every 10 minutes above. Fine control where it matters, short sliders everywhere.
     */
    fun steps(lo: Int, hi: Int): List<Int> {
        val out = ArrayList<Int>()
        var v = lo
        while (v < hi) {
            out.add(v)
            val step = if (v < 10) 1 else if (v < 60) 5 else 10
            v = if (step == 1) v + 1 else (v / step + 1) * step
        }
        out.add(hi)
        return out
    }
}
