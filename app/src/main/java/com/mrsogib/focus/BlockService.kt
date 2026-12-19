package com.mrsogib.focus

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Block mode. While a FOCUS phase is running (not paused) and the user opens an app that
 * is not allowed, a full-screen "focus plate" covers everything at once, the calm session
 * screen is brought back, and the plate is removed. This hides the brief glimpse of Home,
 * Recents or the other app. The plate is an accessibility overlay: no extra permission.
 * It only watches which app came to the front; it never reads screen content
 * (canRetrieveWindowContent = false) and stores nothing.
 * Breaks and pauses are free time: nothing is blocked then.
 */
class BlockService : AccessibilityService() {

    companion object {
        /** True when the user has switched this service on in Android's Accessibility settings. */
        fun isEnabled(c: Context): Boolean {
            val v = Settings.Secure.getString(
                c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val cn = ComponentName(c, BlockService::class.java)
            return v.split(":").any {
                it.equals(cn.flattenToString(), true) || it.equals(cn.flattenToShortString(), true)
            }
        }

        /** System parts that must keep working: notification shade, dialogs, calls. */
        private val SYSTEM_OK = setOf(
            "com.android.systemui", "android",
            "com.android.incallui", "com.android.server.telecom"
        )
        private const val PLATE_MIN_MS = 400L    // plate stays at least this long (no flicker)
        private const val PLATE_MAX_MS = 1500L   // safety: plate never stays longer than this
    }

    private val handler = Handler(Looper.getMainLooper())
    private var plate: View? = null
    private var plateAt = 0L
    private var lastBack = 0L
    private val hidePlate = Runnable { removePlate() }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val s = FocusState
        val pkg = e.packageName?.toString() ?: return
        val now = SystemClock.elapsedRealtime()

        // The session screen is back in front: take the plate away (after a short minimum).
        if (plate != null && (pkg == packageName || s.phase != Phase.FOCUS)) {
            handler.removeCallbacks(hidePlate)
            handler.postDelayed(hidePlate, maxOf(plateAt + PLATE_MIN_MS - now, 100L))
            return
        }

        if (s.phase != Phase.FOCUS || s.paused) return
        if (!Prefs.block(this)) return
        if (plate != null) return                       // already covering
        if (isAllowed(pkg, e.className?.toString())) return

        if (now - lastBack < 800) return
        lastBack = now
        showPlate()
        startActivity(
            Intent(this, SessionActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        )
    }

    private fun isAllowed(pkg: String, cls: String?): Boolean {
        if (pkg == packageName) return true
        if (pkg == "com.android.systemui") {
            // Notification shade is fine, but on some phones Recents lives in System UI.
            return cls?.contains("recents", true) != true
        }
        if (pkg in SYSTEM_OK) return true
        if (pkg.contains("permissioncontroller")) return true   // permission pop-ups
        if (pkg in Prefs.allowed(this)) return true
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        return imm.enabledInputMethodList.any { it.packageName == pkg }   // keyboards
    }

    // ---------- focus plate ----------

    private fun showPlate() {
        if (plate != null) return
        Ui.init(this)
        val v = FrameLayout(this).apply {
            setBackgroundColor(Ui.BG)
            addView(TextView(this@BlockService).apply {
                text = "Gently back to your focus"
                textSize = 20f
                setTextColor(Ui.CALM)
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).addView(v, lp)
            plate = v
            plateAt = SystemClock.elapsedRealtime()
            handler.postDelayed(hidePlate, PLATE_MAX_MS)
        } catch (ex: Exception) {
            plate = null   // overlay refused: the plain bounce-back still works
        }
    }

    private fun removePlate() {
        handler.removeCallbacks(hidePlate)
        plate?.let {
            try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
            catch (ex: Exception) { /* already gone */ }
        }
        plate = null
    }

    override fun onUnbind(intent: Intent?): Boolean {
        removePlate()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        removePlate()
        super.onDestroy()
    }

    override fun onInterrupt() {}
}
