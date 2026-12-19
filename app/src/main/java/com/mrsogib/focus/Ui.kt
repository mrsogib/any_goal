package com.mrsogib.focus

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.TextView

/** Small shared helpers so every screen looks the same. */
object Ui {
    val BG = 0xFF101114.toInt()
    val CARD = 0xFF1A1C21.toInt()
    val TEXT = 0xFFECEDEF.toInt()
    val MUTED = 0xFF8A8F98.toInt()
    val ACCENT = 0xFF4F8EF7.toInt()
    val GREEN = 0xFF3DDC97.toInt()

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

    fun button(c: Context, label: String, color: Int, onClick: () -> Unit) = Button(c).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        setTextColor(0xFFFFFFFF.toInt())
        background = rounded(c, color, 28)
        stateListAnimator = null
        setOnClickListener { onClick() }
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
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }
}
