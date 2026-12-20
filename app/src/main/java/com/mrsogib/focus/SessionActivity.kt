package com.mrsogib.focus

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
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
 *  - an empty middle (only a gentle break idea appears there during a break)
 *  - thin top bar: a big, light clock (left) and an info button (right)
 *  - bottom area: the apps the user placed on the 10 slots (5 per row, 2 rows)
 * Owner rules: the top bar and every app row have the SAME height (BAR_DP); the info button
 * shows only the time left at the moment of the press (no countdown) and hides after 2 seconds;
 * the clock's digits are as tall as the app icons; no pause and no end during a session.
 */
class SessionActivity : Activity() {

    companion object {
        private const val BAR_DP = 56      // top bar and every app row share this height
        private const val PER_ROW = 5      // apps per row, 2 rows max (10 slots)
        private const val HIDE_MS = 2000L

        // CHANGED (what): one place for the icon size, also used for the clock.
        // (how) 32 dp when only icons show, 26 dp when names show too (same sizes as before).
        // (why) the clock's digits must be exactly as tall as an app icon.
        private fun iconDp(mode: Int) = if (mode == 0) 32 else 26

        // Height of the digits compared with the text size of the light sans-serif font.
        private const val DIGIT_RATIO = 0.71f
    }

    private val h = Handler(Looper.getMainLooper())
    private val born = SystemClock.elapsedRealtime()

    private lateinit var clock: TextClock
    private lateinit var tipView: TextView
    private lateinit var panel: LinearLayout
    private lateinit var meta: TextView
    private lateinit var rowBox: LinearLayout   // bottom area: up to 2 rows x 5 slots

    private var shown = ""
    private var locked = false

    private val loop = object : Runnable {
        override fun run() {
            refresh()
            h.postDelayed(this, 500)
        }
    }
    private val hidePanel = Runnable { panel.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        if (Prefs.load(this).keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(build())
        Ui.applyBars(window)
        // Draw under the bars and cut-out (no black strip); see Ui.edgeToEdge.
        // Runs after applyBars on purpose (applyBars sets the system flags from zero).
        Ui.edgeToEdge(window)
    }

    private fun build(): View {
        val bar = Ui.dp(this, BAR_DP)
        val root = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        // Constant padding for the bars and cut-out, so nothing moves when the navigation
        // keys show or hide; see Ui.padForBars.
        Ui.padForBars(root)

        // CHANGED (what): the calm messages ("Breathe in slowly." ...) are gone. The middle
        // only shows a break idea while a break is on.
        // (how) the seven texts and the 45 s rotation were removed; this view is kept for the
        // break idea only and is empty otherwise.
        // (why) owner asked for the center texts to go.
        tipView = TextView(this).apply {
            textSize = 22f
            setTextColor(Ui.CALM)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
            setPadding(Ui.dp(this@SessionActivity, 40), 0, Ui.dp(this@SessionActivity, 40), 0)
            alpha = 0f
        }
        root.addView(tipView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        addTopBar(root, bar)
        addInfoPanel(root, bar)

        // Bottom area: the slots, 5 per row, 2 rows at most. Each row is as tall as the
        // top bar. Plain layouts (no scrolling) so the apps are always visible.
        rowBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(rowBox, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        return root
    }

    /** Thin top bar: big clock left, info button right. */
    private fun addTopBar(root: FrameLayout, bar: Int) {
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SessionActivity, 16), 0, Ui.dp(this@SessionActivity, 12), 0)
        }
        // CHANGED (what): the clock is big, light (not bold) and its digits are as tall as an
        // app icon (text size set in sizeClock, from onResume).
        // (how) light font, no extra font padding, slightly tighter letters as is usual for
        // large light text (letter spacing -0.02 em).
        // (why) owner wants a bigger, calmer clock that matches the icon height.
        clock = TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "H:mm"
            setTextColor(Ui.MUTED)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            includeFontPadding = false
            letterSpacing = -0.02f
        }
        top.addView(clock, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val info = TextView(this).apply {
            text = "i"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Ui.MUTED)
            background = Ui.ring(this@SessionActivity)
            setOnClickListener { showLeft() }
        }
        top.addView(info, LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30)))
        root.addView(top, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, bar, Gravity.TOP))
    }

    /** Text size so the clock's digits are as tall as the app icons in the current label mode. */
    private fun sizeClock(mode: Int) {
        val digitPx = Ui.dp(this, iconDp(mode))
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, digitPx / DIGIT_RATIO)
    }

    // CHANGED (what): the info panel holds one line, the time left, and no buttons.
    // (how) Pause, End, round and "focused so far" are removed; the text is set when the
    // button is pressed and does not tick.
    // (why) owner wants only the time left at that instant, and no pause or end.
    /** Info panel: appears under the button, hides itself after 2 s. */
    private fun addInfoPanel(root: FrameLayout, bar: Int) {
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12),
                Ui.dp(this@SessionActivity, 16), Ui.dp(this@SessionActivity, 12))
            background = Ui.rounded(this@SessionActivity, Ui.CARD, 14)
            visibility = View.GONE
        }
        meta = Ui.text(this, "", 16f, Ui.TEXT)
        panel.addView(meta)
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
        sizeClock(Prefs.appMode(this))
        buildRow(strict)
        h.post(loop)
    }

    override fun onPause() {
        h.removeCallbacks(loop)
        super.onPause()
    }

    // CHANGED (what): when the user leaves with Home or Recents, the plate goes up at once.
    // (how) onUserLeaveHint runs BEFORE the other screen is drawn; it asks BlockService to
    // show the plate (only if Block mode is on and a focus phase is running). Opening an
    // allowed app from the row does not trigger it (openApp sets NO_USER_ACTION).
    // (why) so Home or Recents never show through for even a moment.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        BlockService.cover()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            Ui.hideBars(window)
            BlockService.uncover()   // this screen is in front and drawn: the plate can go
        }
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

    // ---------- apps on the slots ----------

    // CHANGED (what): the row shows the 10 slots in their places, gaps included.
    // (how) slot 1-5 is the first row, 6-10 the second; an empty slot (or an app that is no
    // longer installed) is a blank cell. Rows start at the first row and stop at the last row
    // that has an app, so a single row sits at the bottom as before.
    // (why) owner places the apps by hand, so their position must stay as set in settings.
    private fun buildRow(strict: Boolean) {
        rowBox.removeAllViews()
        rowBox.visibility = if (strict) View.GONE else View.VISIBLE
        if (strict) return
        val mode = Prefs.appMode(this)   // 0 icon, 1 name, 2 both
        val rowH = Ui.dp(this, BAR_DP)
        val cellW = resources.displayMetrics.widthPixels / PER_ROW
        val cells = Prefs.slots(this).map { pkg -> if (pkg.isBlank()) null else appCell(pkg, mode, cellW) }
        val lastRow = (0 until 2).lastOrNull { r -> (0 until PER_ROW).any { cells[r * PER_ROW + it] != null } }
        if (lastRow == null) {
            // Faint hint so an empty row is never a mystery.
            rowBox.addView(Ui.text(this, "Add apps in settings", 12f, Ui.HINT).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH))
            return
        }
        for (r in 0..lastRow) {
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for (c in 0 until PER_ROW) {
                line.addView(cells[r * PER_ROW + c] ?: View(this), LinearLayout.LayoutParams(0, rowH, 1f))
            }
            rowBox.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH))
        }
    }

    /** One app cell, or null when the app is not installed any more. */
    private fun appCell(pkg: String, mode: Int, cellW: Int): View? {
        val icon = try { packageManager.getApplicationIcon(pkg) }
        catch (e: PackageManager.NameNotFoundException) { return null }
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setOnClickListener { openApp(pkg) }
        }
        if (mode != 1) {
            val size = Ui.dp(this, iconDp(mode))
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
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
            })
        }
        return cell
    }

    private fun openApp(pkg: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg) ?: return
        // NO_USER_ACTION: opening an allowed app on purpose is not "leaving", so the block
        // plate (see onUserLeaveHint) must not go up.
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        startActivity(i)
    }

    // ---------- info button ----------

    /** Shows the time left right now. Pressing again shows the new value and restarts the 2 s. */
    private fun showLeft() {
        val left = FocusState.sessionEnd - SystemClock.elapsedRealtime()
        meta.text = "${FocusState.fmt(left)} left"
        panel.visibility = View.VISIBLE
        h.removeCallbacks(hidePanel)
        h.postDelayed(hidePanel, HIDE_MS)
    }

    // ---------- break idea and end of session ----------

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
        } else ""
        if (target != shown) {
            shown = target
            tipView.animate().alpha(0f).setDuration(500).withEndAction {
                tipView.text = shown
                tipView.animate().alpha(if (shown.isEmpty()) 0f else 1f).setDuration(900).start()
            }.start()
        }
    }
}
