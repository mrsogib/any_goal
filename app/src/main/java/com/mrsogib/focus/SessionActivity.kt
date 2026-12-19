package com.mrsogib.focus

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView

/**
 * The calm screen shown for the whole session:
 *  - almost blank, only a soft message (no countdown up front)
 *  - thin top bar: small clock (left) and an info button (right)
 *  - thin bottom bar: the apps the user allowed
 * Owner rules: both bars have the SAME height (BAR_DP); the info panel hides itself
 * after 2 seconds unless the user taps the button again first.
 */
class SessionActivity : Activity() {

    companion object {
        private const val BAR_DP = 56
        private const val HIDE_MS = 2000L
        private const val MSG_EVERY_MS = 45_000L
    }

    private val h = Handler(Looper.getMainLooper())
    private val born = SystemClock.elapsedRealtime()
    private val calm = listOf(
        "Breathe in slowly.\nOne thing at a time.",
        "You're doing well.\nStay with it, gently.",
        "No rush.\nJust the next small step.",
        "Let your shoulders drop.",
        "This quiet time is yours.",
        "Steady and soft.\nThat is enough.",
        "It's okay to go slowly."
    )

    private lateinit var cfg: Config
    private lateinit var msg: TextView
    private lateinit var panel: LinearLayout
    private lateinit var meta: TextView
    private lateinit var btnPause: TextView
    private lateinit var row: LinearLayout
    private lateinit var rowScroll: HorizontalScrollView

    private var shown = ""
    private var msgIdx = 0
    private var lastChange = born
    private var locked = false
    private var dialogOpen = false

    private val loop = object : Runnable {
        override fun run() {
            refresh()
            h.postDelayed(this, 500)
        }
    }
    private val hidePanel = Runnable { panel.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Prefs.load(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG
        if (cfg.keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(build())
    }

    private fun build(): View {
        val bar = Ui.dp(this, BAR_DP)
        val root = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }

        // Calm message in the middle.
        msg = TextView(this).apply {
            textSize = 22f
            setTextColor(0xFFC9CCD2.toInt())
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
            setPadding(Ui.dp(this@SessionActivity, 40), 0, Ui.dp(this@SessionActivity, 40), 0)
            alpha = 0f
        }
        root.addView(msg, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        // Thin top bar: clock left, info button right.
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SessionActivity, 16), 0, Ui.dp(this@SessionActivity, 12), 0)
        }
        val clock = TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "H:mm"
            textSize = 15f
            setTextColor(Ui.MUTED)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }
        top.addView(clock, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val info = TextView(this).apply {
            text = "i"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Ui.MUTED)
            background = GradientDrawable2.ring(this@SessionActivity)
            setOnClickListener { toggle() }
        }
        top.addView(info, LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)))
        root.addView(top, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, bar, Gravity.TOP))

        // Info panel: appears under the button, hides itself after 2 s.
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12),
                Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12))
            background = Ui.rounded(this@SessionActivity, Ui.CARD, 14)
            visibility = View.GONE
        }
        meta = Ui.text(this, "", 14f, Ui.TEXT).apply { setLineSpacing(0f, 1.3f) }
        panel.addView(meta)
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Ui.dp(this@SessionActivity, 10), 0, 0)
        }
        btnPause = Ui.text(this, "Pause", 14f, Ui.ACCENT).apply {
            setPadding(0, Ui.dp(this@SessionActivity, 6), Ui.dp(this@SessionActivity, 20), Ui.dp(this@SessionActivity, 6))
            setOnClickListener { pauseOrResume() }
        }
        val end = Ui.text(this, "End", 14f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@SessionActivity, 6), 0, Ui.dp(this@SessionActivity, 6))
            setOnClickListener { confirmEnd() }
        }
        actions.addView(btnPause)
        actions.addView(end)
        panel.addView(actions)
        root.addView(panel, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END).apply {
            topMargin = bar
            rightMargin = Ui.dp(this@SessionActivity, 12)
        })

        // Thin bottom bar: allowed apps (same height as the top bar).
        row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        rowScroll = HorizontalScrollView(this).apply {
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            addView(row, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        root.addView(rowScroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, bar, Gravity.BOTTOM))
        return root
    }

    override fun onResume() {
        super.onResume()
        Ui.hideBars(window)
        val strict = Prefs.strict(this)
        // Strict mode: screen pinning. Other apps cannot open, so the app row is hidden.
        if (strict && !locked) {
            try { startLockTask(); locked = true } catch (e: Exception) { /* pinning refused */ }
        }
        buildRow(strict)
        h.post(loop)
    }

    override fun onPause() {
        h.removeCallbacks(loop)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) Ui.hideBars(window)
    }

    override fun onDestroy() {
        h.removeCallbacks(hidePanel)
        unlock()
        super.onDestroy()
    }

    /** Back does nothing here on purpose: the screen stays calm and in place. */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
    }

    private fun unlock() {
        if (locked) {
            try { stopLockTask() } catch (e: Exception) { /* not pinned */ }
            locked = false
        }
    }

    // ---------- allowed apps ----------

    private fun buildRow(strict: Boolean) {
        row.removeAllViews()
        rowScroll.visibility = if (strict) View.GONE else View.VISIBLE
        if (strict) return
        val mode = Prefs.appMode(this)   // 0 icon, 1 name, 2 both
        for (pkg in Prefs.allowed(this)) {
            val icon = try { packageManager.getApplicationIcon(pkg) }
            catch (e: PackageManager.NameNotFoundException) { continue }
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(Ui.dp(this@SessionActivity, 14), 0, Ui.dp(this@SessionActivity, 14), 0)
                setOnClickListener { openApp(pkg) }
            }
            if (mode != 1) {
                val size = Ui.dp(this, if (mode == 0) 32 else 26)
                item.addView(ImageView(this).apply { setImageDrawable(icon) },
                    LinearLayout.LayoutParams(size, size))
            }
            if (mode != 0) {
                item.addView(TextView(this).apply {
                    text = Prefs.appName(this@SessionActivity, pkg)
                    textSize = if (mode == 1) 13f else 10f
                    setTextColor(Ui.MUTED)
                    maxLines = 1
                    maxWidth = Ui.dp(this@SessionActivity, 84)
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                })
            }
            row.addView(item, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    private fun openApp(pkg: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg) ?: return
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i)
    }

    // ---------- info panel ----------

    private fun toggle() {
        if (panel.visibility == View.VISIBLE) {
            h.removeCallbacks(hidePanel)
            panel.visibility = View.GONE
        } else {
            updateMeta()
            panel.visibility = View.VISIBLE
            scheduleHide()
        }
    }

    private fun scheduleHide() {
        h.removeCallbacks(hidePanel)
        if (!dialogOpen) h.postDelayed(hidePanel, HIDE_MS)
    }

    private fun updateMeta() {
        val s = FocusState
        val ref = s.ref()
        val label = when (s.phase) {
            Phase.SHORT -> "Break left"
            Phase.LONG -> "Long break left"
            else -> "Focus left"
        }
        val lines = mutableListOf(
            "$label   ${FocusState.fmt(s.phaseEnd - ref)}",
            "Session left   ${FocusState.fmt(s.sessionEnd - ref)}"
        )
        if (cfg.pomodoro) lines.add("Round ${if (s.phase == Phase.FOCUS) s.cycle + 1 else s.cycle}")
        lines.add("Focused so far   ${s.focusedMs / 60_000} min")
        meta.text = lines.joinToString("\n")
        btnPause.text = if (s.paused) "Resume" else "Pause"
    }

    private fun pauseOrResume() {
        send(if (FocusState.paused) FocusService.ACTION_RESUME else FocusService.ACTION_PAUSE)
        updateMeta()
        scheduleHide()
    }

    private fun confirmEnd() {
        dialogOpen = true
        h.removeCallbacks(hidePanel)
        AlertDialog.Builder(this)
            .setMessage("End this session? You can begin again whenever you like.")
            .setPositiveButton("End") { _, _ -> send(FocusService.ACTION_STOP) }
            .setNegativeButton("Keep going", null)
            .setOnDismissListener {
                dialogOpen = false
                Ui.hideBars(window)
                scheduleHide()
            }
            .show()
    }

    private fun send(action: String) {
        startService(Intent(this, FocusService::class.java).setAction(action))
    }

    // ---------- calm message ----------

    private fun refresh() {
        val s = FocusState
        val now = SystemClock.elapsedRealtime()
        if (s.phase == Phase.IDLE) {
            // Short grace period: the service may still be starting.
            if (now - born > 2500) { unlock(); finish() }
            return
        }
        val tipActive = s.tip.isNotEmpty() && (s.tipUntil == 0L || now < s.tipUntil)
        val target = if (tipActive) {
            val lead = if (s.phase == Phase.FOCUS) "A small pause, if you like." else "A gentle pause."
            "$lead\n\n${s.tip}"
        } else {
            if (now - lastChange > MSG_EVERY_MS) {
                msgIdx = (msgIdx + 1) % calm.size
                lastChange = now
            }
            calm[msgIdx]
        }
        if (target != shown) {
            shown = target
            msg.animate().alpha(0f).setDuration(500).withEndAction {
                msg.text = shown
                msg.animate().alpha(1f).setDuration(900).start()
            }.start()
        }
        if (panel.visibility == View.VISIBLE) updateMeta()
    }
}

/** Thin outlined circle used for the info button. */
private object GradientDrawable2 {
    fun ring(c: android.content.Context) = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.OVAL
        setColor(Color.TRANSPARENT)
        setStroke(Ui.dp(c, 1), Ui.MUTED)
    }
}
