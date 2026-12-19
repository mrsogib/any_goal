package com.mrsogib.focus

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView

/**
 * Shared look. The theme FOLLOWS THE SYSTEM (owner rule): call Ui.init(context) at the top
 * of every Activity.onCreate so the colours match the current light/dark setting.
 * Android recreates the screen when the system theme changes, which runs init again.
 */
object Ui {

    // CHANGED (what): the two colour sets are now two constants, DARK and LIGHT.
    // (how) a small Palette class holds one set; BG, CARD, ... read from the active one.
    // (why) before, the dark values were written twice (as defaults and again in init) and
    // every colour was a separate mutable field. Now each colour exists once per theme.
    private class Palette(
        val bg: Int, val card: Int, val text: Int, val muted: Int, val accent: Int,
        val green: Int, val track: Int, val btn2: Int, val calm: Int, val hint: Int
    )

    private val DARK = Palette(
        bg = 0xFF101114.toInt(), card = 0xFF1A1C21.toInt(), text = 0xFFECEDEF.toInt(),
        muted = 0xFF8A8F98.toInt(), accent = 0xFF4F8EF7.toInt(), green = 0xFF3DDC97.toInt(),
        track = 0xFF2A2D34.toInt(), btn2 = 0xFF2A2D34.toInt(), calm = 0xFFC9CCD2.toInt(),
        hint = 0xFF4A4E57.toInt()
    )

    private val LIGHT = Palette(
        bg = 0xFFF6F7F9.toInt(), card = 0xFFFFFFFF.toInt(), text = 0xFF1B1D21.toInt(),
        muted = 0xFF6B7078.toInt(), accent = 0xFF2F6FE0.toInt(), green = 0xFF1FA971.toInt(),
        track = 0xFFDDE0E6.toInt(), btn2 = 0xFFE3E6EB.toInt(), calm = 0xFF4A4F57.toInt(),
        hint = 0xFFB5B9C0.toInt()
    )

    private var p = DARK              // active palette, dark until init() runs
    var night = true; private set

    // Same names as before, so no other file needed a change.
    val BG: Int get() = p.bg
    val CARD: Int get() = p.card
    val TEXT: Int get() = p.text
    val MUTED: Int get() = p.muted
    val ACCENT: Int get() = p.accent
    val GREEN: Int get() = p.green
    val TRACK: Int get() = p.track     // progress bar background
    val BTN2: Int get() = p.btn2       // secondary buttons
    val CALM: Int get() = p.calm       // calm message on the session screen
    val HINT: Int get() = p.hint       // very faint hints

    fun init(c: Context) {
        night = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        p = if (night) DARK else LIGHT
    }

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    fun rounded(c: Context, color: Int, r: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(c, r).toFloat()
    }

    // CHANGED (what): the thin outlined circle for the session screen's info button.
    // (how) moved here from SessionActivity, where it lived in an odd private object
    // called GradientDrawable2; same drawing, same colour (MUTED), same 1 dp stroke.
    // (why) every drawable helper is now in one place.
    fun ring(c: Context) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.TRANSPARENT)
        setStroke(dp(c, 1), MUTED)
    }

    fun text(c: Context, s: String, size: Float, color: Int) = TextView(c).apply {
        text = s
        textSize = size
        setTextColor(color)
    }

    fun button(
        c: Context, label: String, color: Int, textColor: Int = 0xFFFFFFFF.toInt(),
        onClick: () -> Unit
    ) = Button(c).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        setTextColor(textColor)
        background = rounded(c, color, 28)
        stateListAnimator = null
        setOnClickListener { onClick() }
    }

    /** Bar colours plus dark or light bar icons. Call after setContentView. */
    @Suppress("DEPRECATION")
    fun applyBars(w: Window) {
        w.statusBarColor = BG
        w.navigationBarColor = BG
        if (Build.VERSION.SDK_INT >= 30) {
            val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            w.insetsController?.setSystemBarsAppearance(if (night) 0 else light, light)
        } else {
            w.decorView.systemUiVisibility = lightFlags()
        }
    }

    // CHANGED (what): the light-navigation-bar flag is added only on Android 8+.
    // (how) the status-bar flag (Android 6+) is always used; the navigation flag joins it
    // when SDK_INT >= 26.
    // (why) SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR does not exist on Android 6 and 7.
    @Suppress("DEPRECATION")
    private fun lightFlags(): Int {
        if (night) return 0
        var f = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        if (Build.VERSION.SDK_INT >= 26) f = f or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        return f
    }

    /** Full immersive mode: no status bar, no navigation bar (swipe shows them briefly). */
    @Suppress("DEPRECATION")
    fun hideBars(w: Window) {
        if (Build.VERSION.SDK_INT >= 30) {
            w.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            // CHANGED (what): added LAYOUT_FULLSCREEN and LAYOUT_HIDE_NAVIGATION.
            // (how) same flags as before plus these two.
            // (why) without them the screen shrank when the navigation keys appeared and the
            // bottom app row jumped up; now the layout size does not depend on the bars.
            w.decorView.systemUiVisibility = lightFlags() or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    // CHANGED (what): new edgeToEdge() for the session screen.
    // (how) the window is drawn under the status bar, the navigation bar and the camera
    // cut-out. Android 11+: setDecorFitsSystemWindows(false). Android 6-10: layout flags
    // on the decor view (applyBars() must run first because it sets the flags from zero).
    // Android 9+: the cut-out mode lets the window use the cut-out area.
    // (why) with the bars hidden the cut-out area stayed black while the app was light
    // (or dark), which looked like a black status bar.
    @Suppress("DEPRECATION")
    fun edgeToEdge(w: Window) {
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = w.attributes
            lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            w.attributes = lp
        }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false)
        } else {
            w.decorView.systemUiVisibility = w.decorView.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    // CHANGED (what): new padForBars() keeps a screen clear of the system bars and cut-out.
    // (how) pads the view by the bar sizes measured as if the bars were ALWAYS visible
    // (Android 11+: getInsetsIgnoringVisibility; older: stable insets; Android 9+: plus the
    // cut-out), so the padding never changes when bars show or hide.
    // (why) the apps row and the top bar stay in the same place with or without navigation
    // keys, and never sit under the status bar, the keys or the camera cut-out.
    @Suppress("DEPRECATION")
    fun padForBars(root: View) {
        root.setOnApplyWindowInsetsListener { v, insets ->
            var l: Int; var t: Int; var r: Int; var b: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                l = i.left; t = i.top; r = i.right; b = i.bottom
            } else {
                l = insets.stableInsetLeft; t = insets.stableInsetTop
                r = insets.stableInsetRight; b = insets.stableInsetBottom
                if (Build.VERSION.SDK_INT >= 28) {
                    insets.displayCutout?.let {
                        l = maxOf(l, it.safeInsetLeft); t = maxOf(t, it.safeInsetTop)
                        r = maxOf(r, it.safeInsetRight); b = maxOf(b, it.safeInsetBottom)
                    }
                }
            }
            v.setPadding(l, t, r, b)
            insets
        }
    }
}
