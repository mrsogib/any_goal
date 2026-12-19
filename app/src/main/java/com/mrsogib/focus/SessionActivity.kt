package com.mrsogib.focus

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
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
        private const val BAR_DP = 56      // top bar and every app row share this height
        private const val PER_ROW = 5       // apps per row, 2 rows max
        private const val HIDE_MS = 2000L
        private const val MSG_EVERY_MS = 45_000L
        // CHANGED (what): the calm messages moved from a per-screen field into the companion.
        // (how) same seven texts, same order; refresh() now reads CALM_MESSAGES.
        // (why) the list never changes, so it is built once instead of for every screen,
        // and all constants of this screen sit together.
        private val CALM_MESSAGES = listOf(
            "Breathe in slowly.\nOne thing at a time.",
            "You're doing well.\nStay with it, gently.",
            "No rush.\nJust the next small step.",
            "Let your shoulders drop.",
            "This quiet time is yours.",
            "Steady and soft.\nThat is enough.",
            "It's okay to go slowly."
        )
    }

    private val h = Handler(Looper.getMainLooper())
    private val born = SystemClock.elapsedRealtime()

    private lateinit var cfg: Config
    private lateinit var msg: TextView
    private lateinit var panel: LinearLayout
    private lateinit var meta: TextView
    private lateinit var btnPause: TextView
    private lateinit var rowBox: LinearLayout   // bottom area: up to 2 rows x 5 apps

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
        Ui.init(this)
        if (cfg.keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(build())
        Ui.applyBars(window)
        // CHANGED: draw under the bars and cut-out (no black strip); see Ui.edgeToEdge.
        // Runs after applyBars on purpose (applyBars sets the system flags from zero).
        Ui.edgeToEdge(window)
    }

    private fun build(): View {
        val bar = Ui.dp(this, BAR_DP)
        val root = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        // CHANGED: constant padding for the bars and cut-out, so nothing moves when the
        // navigation keys show or hide; see Ui.padForBars.
        Ui.padForBars(root)

        // Calm message in the middle.
        msg = TextView(this).apply {
            textSize = 22f
            setTextColor(Ui.CALM)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
            setPadding(Ui.dp(this@SessionActivity, 40), 0, Ui.dp(this@SessionActivity, 40), 0)
            alpha = 0f
        }
        root.addView(msg, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        addTopBar(root, bar)
        addInfoPanel(root, bar)

        // Bottom area: allowed apps, 5 per row, 2 rows at most. Each row is as tall
        // as the top bar. Plain layouts (no scrolling) so the apps are always visible.
        rowBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(rowBox, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        return root
    }

    // CHANGED (what): the top bar and the info panel are built in addTopBar() and
    // addInfoPanel() instead of inside build().
    // (how) the code moved over unchanged, called in the same order (message, top bar,
    // panel, app rows) so the layering on screen is the same.
    // (why) build() was one 90-line function; each part is now readable on its own.
    /** Thin top bar: clock left, info button right. */
    private fun addTopBar(root: FrameLayout, bar: Int) {
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SessionActivity, 16), 0, Ui.dp(this@SessionActivity, 12), 0)
        }
        val clock = TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "H:mm"
            textSize = 20f
            setTextColor(Ui.MUTED)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }
        top.addView(clock, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val info = TextView(this).apply {
            text = "i"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Ui.MUTED)
            background = Ui.ring(this@SessionActivity)
            setOnClickListener { toggle() }
        }
        top.addView(info, LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)))
        root.addView(top, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, bar, Gravity.TOP))
    }

    /** Info panel: appears under the button, hides itself after 2 s. */
    private fun addInfoPanel(root: FrameLayout, bar: Int) {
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
        rowBox.removeAllViews()
        rowBox.visibility = if (strict) View.GONE else View.VISIBLE
        if (strict) return
        val mode = Prefs.appMode(this)   // 0 icon, 1 name, 2 both
        val rowH = Ui.dp(this, BAR_DP)
        val cellW = resources.displayMetrics.widthPixels / PER_ROW
        val cells = mutableListOf<View>()
        for (pkg in Prefs.allowed(this).take(PER_ROW * 2)) {
            val icon = try { packageManager.getApplicationIcon(pkg) }
            catch (e: PackageManager.NameNotFoundException) { continue }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setOnClickListener { openApp(pkg) }
            }
            if (mode != 1) {
                val size = Ui.dp(this, if (mode == 0) 32 else 26)
                cell.addView(ImageView(this).apply { setImageDrawable(icon) },
                    LinearLayout.LayoutParams(size, size))
            }
            if (mode != 0) {
                cell.addView(TextView(this).apply {
                    text = Prefs.appName(this@SessionActivity, pkg)
                    textSize = if (mode == 1) 13f else 10f
                    setTextColor(Ui.MUTED)
                    maxLines = 1
                    maxWidth = cellW - Ui.dp(this@SessionActivity, 8)
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                })
            }
            cells.add(cell)
        }
        if (cells.isEmpty()) {
            // Faint hint so an empty row is never a mystery.
            rowBox.addView(Ui.text(this, "Allow apps in settings", 12f, Ui.HINT).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH))
            return
        }
        for (chunk in cells.chunked(PER_ROW)) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for (c in chunk) line.addView(c, LinearLayout.LayoutParams(cellW, rowH))
            rowBox.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH))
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
                msgIdx = (msgIdx + 1) % CALM_MESSAGES.size
                lastChange = now
            }
            CALM_MESSAGES[msgIdx]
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
