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

    private class SeekRow(val box: LinearLayout, val bar: SeekBar)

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
    private lateinit var btnMain: Button
    private lateinit var btnStop: Button
    private lateinit var btnOpen: Button
    private lateinit var setupBox: LinearLayout
    private lateinit var pomoGroup: LinearLayout
    private lateinit var simpleGroup: LinearLayout
    private lateinit var tvStats: TextView
    private lateinit var totalRow: SeekRow

    // CHANGED (what): new flag, true while the Today / Last 7 days text is up to date.
    // (how) set false on resume and while a session runs; refresh() recomputes the stats
    // only when it is false and then sets it true.
    // (why) refresh() runs twice a second and used to read the stats from storage on every
    // run (14+ reads and 8 date formatters per second). They only change when a session ends.
    private var statsFresh = false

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
        super.onPause()
    }

    private fun update(c: Config) {
        cfg = c
        Prefs.save(this, c)
    }

    private fun dur(m: Int) = when {
        m < 60 -> "$m min"
        m % 60 == 0 -> "${m / 60} h"
        else -> "${m / 60} h ${m % 60} min"
    }

    private fun seekRow(
        parent: ViewGroup, label: String, min: Int, max: Int, step: Int, value: Int,
        fmt: (Int) -> String, onChange: (Int) -> Unit
    ): SeekRow {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(this@MainActivity, 8), 0, 0)
        }
        val tv = Ui.text(this, "$label: ${fmt(value)}", 14f, Ui.TEXT)
        val sb = SeekBar(this)
        sb.max = (max - min) / step
        sb.progress = (value - min) / step
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = min + p * step
                tv.text = "$label: ${fmt(v)}"
                onChange(v)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(tv)
        box.addView(sb)
        parent.addView(box)
        return SeekRow(box, sb)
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

    /** Title, phase, big time, progress bar, info line and the Start / Stop / Open buttons. */
    private fun buildHeader(root: LinearLayout) {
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
        btnMain = Ui.button(this, "Start", Ui.ACCENT) { onMain() }
        btnStop = Ui.button(this, "Stop", Ui.BTN2, Ui.TEXT) { send(FocusService.ACTION_STOP) }
        val lp = { LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1f).apply { marginEnd = Ui.dp(this@MainActivity, 8) } }
        btns.addView(btnMain, lp())
        btns.addView(btnStop, lp())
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
        totalRow = seekRow(setupBox, "Session length (max 3 h)", 15, 180, 5, cfg.totalMin, ::dur) {
            update(cfg.copy(totalMin = it))
        }
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@MainActivity, 8), 0, 0)
        }
        for (m in listOf(30, 60, 90, 120, 180)) {
            chips.addView(Ui.text(this, dur(m), 13f, Ui.ACCENT).apply {
                setPadding(0, Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 6))
                setOnClickListener { totalRow.bar.progress = (m - 15) / 5 }
            })
        }
        setupBox.addView(chips)

        pomoGroup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        seekRow(pomoGroup, "Focus", 10, 60, 5, cfg.focusMin, { "$it min" }) { update(cfg.copy(focusMin = it)) }
        seekRow(pomoGroup, "Short break", 3, 15, 1, cfg.shortMin, { "$it min" }) { update(cfg.copy(shortMin = it)) }
        seekRow(pomoGroup, "Long break (every 4th)", 10, 30, 5, cfg.longMin, { "$it min" }) { update(cfg.copy(longMin = it)) }
        setupBox.addView(pomoGroup)

        simpleGroup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        seekRow(simpleGroup, "Remind me every", 10, 60, 5, cfg.remindMin, { "$it min" }) { update(cfg.copy(remindMin = it)) }
        setupBox.addView(simpleGroup)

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

    private fun applyGroups() {
        pomoGroup.visibility = if (cfg.pomodoro) View.VISIBLE else View.GONE
        simpleGroup.visibility = if (cfg.pomodoro) View.GONE else View.VISIBLE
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

    private fun onMain() {
        val s = FocusState
        when {
            s.phase == Phase.IDLE -> {
                if (Prefs.block(this) && !BlockService.isEnabled(this)) {
                    Toast.makeText(this, "Block mode is on, but Accessibility is off for Any Goal",
                        Toast.LENGTH_LONG).show()
                }
                send(FocusService.ACTION_START)
                startActivity(Intent(this, SessionActivity::class.java))
            }
            s.paused -> send(FocusService.ACTION_RESUME)
            else -> send(FocusService.ACTION_PAUSE)
        }
    }

    private fun refresh() {
        val s = FocusState
        val running = s.phase != Phase.IDLE
        if (running) statsFresh = false   // CHANGED: a session is on, so the stats will change when it ends
        setupBox.visibility = if (running) View.GONE else View.VISIBLE
        btnStop.visibility = if (running) View.VISIBLE else View.GONE
        btnOpen.visibility = if (running) View.VISIBLE else View.GONE

        val color = if (s.phase == Phase.SHORT || s.phase == Phase.LONG) Ui.GREEN else Ui.ACCENT
        bar.progressTintList = ColorStateList.valueOf(color)

        if (running) {
            val ref = s.ref()
            val rem = s.phaseEnd - ref
            val label = when (s.phase) {
                Phase.SHORT -> "SHORT BREAK"
                Phase.LONG -> "LONG BREAK"
                else -> "FOCUS"
            }
            tvPhase.text = if (s.paused) "PAUSED · $label" else label
            tvTime.text = FocusState.fmt(rem)
            val len = (s.phaseEnd - s.phaseStart).coerceAtLeast(1)
            bar.progress = ((1.0 - rem.toDouble() / len) * 1000).toInt().coerceIn(0, 1000)
            val round = if (cfg.pomodoro) " · Round ${if (s.phase == Phase.FOCUS) s.cycle + 1 else s.cycle}" else ""
            tvInfo.text = "Session left ${FocusState.fmt(s.sessionEnd - ref)}$round"
            btnMain.text = if (s.paused) "Resume" else "Pause"
        } else {
            tvPhase.text = "READY"
            tvTime.text = FocusState.fmt((if (cfg.pomodoro) cfg.focusMin else cfg.totalMin) * 60_000L)
            bar.progress = 0
            tvInfo.text = if (cfg.pomodoro)
                "Up to ${dur(cfg.totalMin)} · ${cfg.focusMin} min focus, ${cfg.shortMin} min breaks"
            else "One ${dur(cfg.totalMin)} block · reminder every ${cfg.remindMin} min"
            btnMain.text = "Start"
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
