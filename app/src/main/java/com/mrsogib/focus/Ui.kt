package com.mrsogib.focus

import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.TextView

/**
 * Shared look. The theme FOLLOWS THE SYSTEM (owner rule): call Ui.init(context) at the top
 * of every Activity.onCreate so the colours match the current light/dark setting.
 * Android recreates the screen when the system theme changes, which runs init again.
 */
object Ui {
    var night = true; private set

    // Dark defaults; init() switches them for light mode.
    var BG = 0xFF101114.toInt(); private set
    var CARD = 0xFF1A1C21.toInt(); private set
    var TEXT = 0xFFECEDEF.toInt(); private set
    var MUTED = 0xFF8A8F98.toInt(); private set
    var ACCENT = 0xFF4F8EF7.toInt(); private set
    var GREEN = 0xFF3DDC97.toInt(); private set
    var TRACK = 0xFF2A2D34.toInt(); private set   // progress bar background
    var BTN2 = 0xFF2A2D34.toInt(); private set    // secondary buttons
    var CALM = 0xFFC9CCD2.toInt(); private set    // calm message on the session screen
    var HINT = 0xFF4A4E57.toInt(); private set    // very faint hints

    fun init(c: Context) {
        night = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        if (night) {
            BG = 0xFF101114.toInt(); CARD = 0xFF1A1C21.toInt()
            TEXT = 0xFFECEDEF.toInt(); MUTED = 0xFF8A8F98.toInt()
            ACCENT = 0xFF4F8EF7.toInt(); GREEN = 0xFF3DDC97.toInt()
            TRACK = 0xFF2A2D34.toInt(); BTN2 = 0xFF2A2D34.toInt()
            CALM = 0xFFC9CCD2.toInt(); HINT = 0xFF4A4E57.toInt()
        } else {
            BG = 0xFFF6F7F9.toInt(); CARD = 0xFFFFFFFF.toInt()
            TEXT = 0xFF1B1D21.toInt(); MUTED = 0xFF6B7078.toInt()
            ACCENT = 0xFF2F6FE0.toInt(); GREEN = 0xFF1FA971.toInt()
            TRACK = 0xFFDDE0E6.toInt(); BTN2 = 0xFFE3E6EB.toInt()
            CALM = 0xFF4A4F57.toInt(); HINT = 0xFFB5B9C0.toInt()
        }
    }

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    fun rounded(c: Context, color: Int, r: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(c, r).toFloat()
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

    @Suppress("DEPRECATION")
    private fun lightFlags(): Int =
        if (night) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

    /** Full immersive mode: no status bar, no navigation bar (swipe shows them briefly). */
    @Suppress("DEPRECATION")
    fun hideBars(w: Window) {
        if (Build.VERSION.SDK_INT >= 30) {
            w.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            w.decorView.systemUiVisibility = lightFlags() or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }
}
