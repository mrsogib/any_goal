package com.mrsogib.focus

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Setup screen. While a session runs, it shows a way back to the calm session screen. */
class MainActivity : Activity() {

    private var cfg = Config()
    private val h = Handler(Looper.getMainLooper())
    private val loop = object : Runnable {
        override fun run() {
            refresh()
            h.postDelayed(this, 500)
        }
    }

    private lateinit var tvPhase: TextView
    private lateinit var tvTime: TextView
    private lateinit var tvInfo: TextView
    private lateinit var bar: ProgressBar
    // CHANGED (what): the Start button is replaced by two slide-to-start controls.
    // (how) slideTop sits above everything, slideMain where the Start button was; each has a
    // track as wide as the screen. Both must be taken to the end, in any order; the first one
    // stays latched (green, "Ready") until the second is done, then the session starts.
    // (why) owner wants starting a session to be impossible by accident (no single tap).
    private lateinit var slideTop: SlideToStart
    private lateinit var slideMain: SlideToStart
    private lateinit var btnOpen: Button
    private lateinit var setupBox: LinearLayout
    private lateinit var pomoGroup: LinearLayout
    private lateinit var simpleGroup: LinearLayout
    private lateinit var tvStats: TextView

    // CHANGED (what): one TimeRow per time setting; they all stay on screen.
    private lateinit var rowTotal: TimeRow
    private lateinit var rowFocus: TimeRow
    private lateinit var rowShort: TimeRow
    private lateinit var rowLong: TimeRow
    private lateinit var rowRemind: TimeRow

    // CHANGED (what): new flag, true while the Today / Last 7 days text is up to date.
    // (how) set false on resume and while a session runs; refresh() recomputes the stats
    // only when it is false and then sets it true.
    // (why) refresh() runs twice a second and used to read the stats from storage on every
    // run (14+ reads and 8 date formatters per second). They only change when a session ends.
    private var statsFresh = false

    /** Puts both slide controls back at the start (also used as the latch time-out). */
    private val resetSliders = Runnable {
        if (::slideTop.isInitialized) slideTop.reset()
        if (::slideMain.isInitialized) slideMain.reset()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Prefs.load(this)
        Ui.init(this)
        setContentView(build())
        Ui.applyBars(window)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        statsFresh = false   // CHANGED: stats are re-read once when the screen comes back (see statsFresh)
        h.post(loop)
    }

    override fun onPause() {
        h.removeCallbacks(loop)
        h.removeCallbacks(resetSliders)
        resetSliders.run()   // leaving the screen disarms a half-done start
        super.onPause()
    }

    private fun update(c: Config) {
        cfg = c
        Prefs.save(this, c)
    }

    private val mins: (Int) -> String = { "$it min" }

    private fun dur(m: Int) = when {
        m < 60 -> "$m min"
        m % 60 == 0 -> "${m / 60} h"
        else -> "${m / 60} h ${m % 60} min"
    }

    // CHANGED (what): seekRow() is replaced by the TimeRow class: a slider whose minimum,
    // maximum and value can be changed from outside, with its limits written under it.
    // (how) the slider stops on the values of TimePlan.steps(min, max); set() rebuilds the
    // stops (silently, no callbacks) when another setting changes the limits; a move by the
    // user goes to onTime(), which lets TimePlan adjust the other rows.
    // (why) owner wants every time setting visible, auto-adjusted, and with limits that
    // follow each other.
    private inner class TimeRow(
        parent: ViewGroup,
        private val label: String,
        private val fmt: (Int) -> String,
        private val field: TimePlan.Field
    ) {
        private val tv = Ui.text(this@MainActivity, "", 14f, Ui.TEXT)
        private val sb = SeekBar(this@MainActivity)
        private val tvMin = Ui.text(this@MainActivity, "", 11f, Ui.HINT)
        private val tvMax = Ui.text(this@MainActivity, "", 11f, Ui.HINT).apply { gravity = Gravity.END }
        private var vals: List<Int> = listOf(0)
        private var silent = false

        init {
            val box = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, Ui.dp(this@MainActivity, 8), 0, 0)
            }
            val limits = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            limits.addView(tvMin, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            limits.addView(tvMax, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            box.addView(tv)
            box.addView(sb)
            box.addView(limits)
            parent.addView(box)
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (silent || !fromUser) return
                    tv.text = "$label: ${fmt(vals[p])}"
                    onTime(field, vals[p], this@TimeRow)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        private fun nearest(v: Int): Int =
            vals.indices.minByOrNull { Math.abs(vals[it] - v) } ?: 0

        /** Sets the limits and the value without telling anyone. */
        fun set(lo: Int, hi: Int, value: Int) {
            silent = true
            vals = TimePlan.steps(lo, hi)
            sb.max = vals.size - 1
            sb.progress = nearest(value)
            sb.isEnabled = vals.size > 1     // one possible value: shown, but nothing to move
            tv.text = "$label: ${fmt(value)}"
            tvMin.text = fmt(lo)
            tvMax.text = fmt(hi)
            silent = false
        }

        /** Chooses the stop nearest to [value], as if the user had moved the slider there. */
        fun pick(value: Int) {
            val i = nearest(value)
            silent = true
            sb.progress = i
            silent = false
            tv.text = "$label: ${fmt(vals[i])}"
            onTime(field, vals[i], this)
        }
    }

    /** One time setting was changed by the user: apply it, let the others adapt, show it all. */
    private fun onTime(field: TimePlan.Field, value: Int, source: TimeRow?) {
        update(TimePlan.adapt(cfg, field, value))
        syncRows(source)
    }

    /** Puts every row's limits and value in line with cfg (the row being dragged is skipped). */
    private fun syncRows(skip: TimeRow? = null) {
        fun put(row: TimeRow, r: TimePlan.Range, v: Int) { if (row !== skip) row.set(r.min, r.max, v) }
        put(rowTotal, TimePlan.totalRange(), cfg.totalMin)
        put(rowFocus, TimePlan.focusRange(cfg.totalMin), cfg.focusMin)
        put(rowShort, TimePlan.shortRange(cfg.focusMin), cfg.shortMin)
        put(rowLong, TimePlan.longRange(cfg.shortMin, cfg.totalMin), cfg.longMin)
        put(rowRemind, TimePlan.remindRange(cfg.totalMin), cfg.remindMin)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val p = Ui.dp(this@MainActivity, 16)
        setPadding(p, p, p, p)
        background = Ui.rounded(this@MainActivity, Ui.CARD, 16)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(this@MainActivity, 16) }
    }

    private fun toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = label
        setTextColor(Ui.TEXT)
        isChecked = on
        setPadding(0, Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 8))
        setOnCheckedChangeListener { _, b -> onChange(b) }
    }

    private fun check(label: String, on: Boolean, onChange: (Boolean) -> Unit) = CheckBox(this).apply {
        text = label
        setTextColor(Ui.TEXT)
        isChecked = on
        setOnCheckedChangeListener { _, b -> onChange(b) }
    }

    // CHANGED (what): build() is split into buildHeader(), buildSetup() and buildStats().
    // (how) the code of each part moved over unchanged; build() calls them in the same
    // order as before (header, setup card, stats card) and then applyGroups().
    // (why) one 100-line function mixed three unrelated parts of the screen.
    private fun build(): View {
        val pad = Ui.dp(this, 20)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        buildHeader(root)
        root.addView(buildSetup())
        root.addView(buildStats())
        applyGroups()
        return ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(root)
        }
    }

    /** Title, phase, big time, progress bar, info line and the Start / Open buttons. */
    private fun buildHeader(root: LinearLayout) {
        // CHANGED: first slide control, above everything on the screen (see slideTop).
        slideTop = SlideToStart(this, "Slide to start") { onSlid() }
        root.addView(slideTop, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 56)).apply { bottomMargin = Ui.dp(this@MainActivity, 16) })

        root.addView(Ui.text(this, "Any Goal", 22f, Ui.TEXT).apply { setTypeface(typeface, Typeface.BOLD) })

        tvPhase = Ui.text(this, "READY", 13f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.15f
            setPadding(0, Ui.dp(this@MainActivity, 24), 0, 0)
        }
        tvTime = Ui.text(this, "", 64f, Ui.TEXT).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressBackgroundTintList = ColorStateList.valueOf(Ui.TRACK)
        }
        tvInfo = Ui.text(this, "", 13f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@MainActivity, 8), 0, 0)
        }
        root.addView(tvPhase); root.addView(tvTime); root.addView(bar); root.addView(tvInfo)

        val btns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@MainActivity, 16), 0, 0)
        }
        // CHANGED (what): no Stop button and no Start button; a second slide control sits here.
        // (how) the old Start button's place now holds slideMain (see the field comment).
        // (why) no single tap may start a session; no pause and no early end either.
        slideMain = SlideToStart(this, "Slide to start") { onSlid() }
        btns.addView(slideMain, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 56)))
        root.addView(btns)
        btnOpen = Ui.button(this, "Open focus screen", Ui.BTN2, Ui.TEXT) {
            startActivity(Intent(this, SessionActivity::class.java))
        }
        root.addView(btnOpen, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)).apply { topMargin = Ui.dp(this@MainActivity, 8) })
    }

    /** The setup card (hidden while a session runs). */
    private fun buildSetup(): LinearLayout {
        setupBox = card()
        setupBox.addView(toggle("Pomodoro mode (focus + breaks)", cfg.pomodoro) {
            update(cfg.copy(pomodoro = it)); applyGroups()
        })
        rowTotal = TimeRow(setupBox, "Session length", ::dur, TimePlan.Field.TOTAL)
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@MainActivity, 8), 0, 0)
        }
        for (m in listOf(30, 60, 90, 120, 180)) {
            chips.addView(Ui.text(this, dur(m), 13f, Ui.ACCENT).apply {
                setPadding(0, Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 6))
                setOnClickListener { rowTotal.pick(m) }
            })
        }
        setupBox.addView(chips)

        // CHANGED (what): the Pomodoro rows and the reminder row are both always on screen.
        // (how) applyGroups() only dims the group that the chosen mode does not use; all
        // sliders keep working and adapt to each other through TimePlan.
        // (why) owner: no time setting may disappear.
        pomoGroup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rowFocus = TimeRow(pomoGroup, "Focus", mins, TimePlan.Field.FOCUS)
        rowShort = TimeRow(pomoGroup, "Short break", mins, TimePlan.Field.SHORT)
        rowLong = TimeRow(pomoGroup, "Long break (every 4th)", mins, TimePlan.Field.LONG)
        setupBox.addView(pomoGroup)

        simpleGroup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rowRemind = TimeRow(simpleGroup, "Remind me every", mins, TimePlan.Field.REMIND)
        setupBox.addView(simpleGroup)
        syncRows()

        setupBox.addView(Ui.text(this, "Break ideas", 14f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@MainActivity, 16), 0, 0)
        })
        setupBox.addView(check("Drink water", cfg.water) { update(cfg.copy(water = it)) })
        setupBox.addView(check("Stretch / light exercise", cfg.move) { update(cfg.copy(move = it)) })
        setupBox.addView(check("Walk", cfg.walk) { update(cfg.copy(walk = it)) })
        setupBox.addView(check("Rest your eyes", cfg.eyes) { update(cfg.copy(eyes = it)) })
        setupBox.addView(toggle("Sound and vibration", cfg.sound) { update(cfg.copy(sound = it)) })
        setupBox.addView(toggle("Keep screen on", cfg.keepOn) { update(cfg.copy(keepOn = it)) })
        setupBox.addView(Ui.button(this, "Session screen settings", Ui.BTN2, Ui.TEXT) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)).apply {
            topMargin = Ui.dp(this@MainActivity, 12)
        })
        return setupBox
    }

    /** The "Today / Last 7 days" card. */
    private fun buildStats(): LinearLayout {
        val stats = card()
        tvStats = Ui.text(this, "", 14f, Ui.TEXT).apply { setLineSpacing(0f, 1.3f) }
        stats.addView(tvStats)
        return stats
    }

    // CHANGED (what): the group the chosen mode does not use is dimmed, not hidden.
    // (how) alpha 0.5 instead of visibility GONE; the sliders still work.
    // (why) owner: other time settings must not get hidden.
    private fun applyGroups() {
        pomoGroup.alpha = if (cfg.pomodoro) 1f else 0.5f
        simpleGroup.alpha = if (cfg.pomodoro) 0.5f else 1f
    }

    private fun send(action: String) {
        val i = Intent(this, FocusService::class.java).setAction(action)
        // CHANGED (what): startForegroundService only on Android 8+, plain startService below.
        // (how) added the SDK_INT check to the same condition.
        // (why) startForegroundService does not exist on Android 6 and 7, where startService
        // is the correct call (FocusService calls startForeground itself).
        if (action == FocusService.ACTION_START && Build.VERSION.SDK_INT >= 26) startForegroundService(i)
        else startService(i)
    }

    /** One slide control reached the end. Both latched = start; otherwise wait for the other. */
    private fun onSlid() {
        h.removeCallbacks(resetSliders)
        if (slideTop.latched && slideMain.latched) {
            resetSliders.run()
            startSession()
        } else {
            // CHANGED (what): a lone latched slider un-latches itself after 10 seconds.
            // (how) the reset is posted again each time a slider latches.
            // (why) otherwise a half-done start could stay armed for a later accidental slide.
            h.postDelayed(resetSliders, 10_000L)
        }
    }

    private fun startSession() {
        if (FocusState.phase != Phase.IDLE) return
        if (Prefs.block(this) && !BlockService.isEnabled(this)) {
            Toast.makeText(this, "Block mode is on, but Accessibility is off for Any Goal",
                Toast.LENGTH_LONG).show()
        }
        send(FocusService.ACTION_START)
        startActivity(Intent(this, SessionActivity::class.java))
    }

    private fun refresh() {
        val s = FocusState
        val running = s.phase != Phase.IDLE
        if (running) statsFresh = false   // CHANGED: a session is on, so the stats will change when it ends
        setupBox.visibility = if (running) View.GONE else View.VISIBLE
        val slideVis = if (running) View.GONE else View.VISIBLE
        slideTop.visibility = slideVis
        slideMain.visibility = slideVis
        btnOpen.visibility = if (running) View.VISIBLE else View.GONE

        val color = if (s.phase == Phase.SHORT || s.phase == Phase.LONG) Ui.GREEN else Ui.ACCENT
        bar.progressTintList = ColorStateList.valueOf(color)

        if (running) {
            val ref = SystemClock.elapsedRealtime()
            val rem = s.phaseEnd - ref
            val label = when (s.phase) {
                Phase.SHORT -> "SHORT BREAK"
                Phase.LONG -> "LONG BREAK"
                else -> "FOCUS"
            }
            tvPhase.text = label
            tvTime.text = FocusState.fmt(rem)
            val len = (s.phaseEnd - s.phaseStart).coerceAtLeast(1)
            bar.progress = ((1.0 - rem.toDouble() / len) * 1000).toInt().coerceIn(0, 1000)
            val round = if (cfg.pomodoro) " · Round ${if (s.phase == Phase.FOCUS) s.cycle + 1 else s.cycle}" else ""
            tvInfo.text = "Session left ${FocusState.fmt(s.sessionEnd - ref)}$round"
        } else {
            tvPhase.text = "READY"
            tvTime.text = FocusState.fmt((if (cfg.pomodoro) cfg.focusMin else cfg.totalMin) * 60_000L)
            bar.progress = 0
            tvInfo.text = if (cfg.pomodoro)
                "Up to ${dur(cfg.totalMin)} · ${cfg.focusMin} min focus, ${cfg.shortMin} min breaks"
            else "One ${dur(cfg.totalMin)} block · reminder every ${cfg.remindMin} min"
            // CHANGED (what): the stats text is rebuilt only when statsFresh is false.
            // (how) same text as before, wrapped in the flag check.
            // (why) see statsFresh: avoids re-reading storage every 500 ms.
            if (!statsFresh) {
                val (min, n) = Prefs.today(this)
                tvStats.text = "Today: $min min focused · $n session${if (n == 1) "" else "s"}\n" +
                    "Last 7 days: ${Prefs.week(this)} min"
                statsFresh = true
            }
        }
    }
}
