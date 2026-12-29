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
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout

/**
 * Block mode. While a FOCUS phase is running and the user opens an app that is not allowed,
 * a full-screen plain "focus plate" covers everything at once, the calm session screen is
 * brought back, and the plate is removed. This hides the brief glimpse of Home, Recents or
 * the other app.
 *
 * With "Display over other apps" allowed, the plate is a real overlay window and is also put
 * up BEFORE the user leaves the session screen (see cover()), so Home and Recents never show
 * through. Without that permission it falls back to an accessibility overlay and only reacts
 * after Android reports the change.
 * It only watches which app came to the front; it never reads screen content
 * (canRetrieveWindowContent = false) and stores nothing.
 * Breaks are free time: nothing is blocked then.
 */
class BlockService : AccessibilityService() {

    companion object {
        /** The running service, so the session screen can ask for the plate at once. */
        @Volatile private var instance: BlockService? = null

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

        /** True when the user allowed "Display over other apps" for this app. */
        fun canDraw(c: Context): Boolean = Settings.canDrawOverlays(c)

        /** The user is leaving the session screen (Home, Recents): cover the screen right now. */
        fun cover() { instance?.coverIfBlocking() }

        /** The session screen is back in front: take the plate away. */
        fun uncover() { instance?.scheduleHide() }

        /** System parts that must keep working: notification shade, dialogs, calls. */
        private val SYSTEM_OK = setOf(
            "com.android.systemui", "android",
            "com.android.incallui", "com.android.server.telecom"
        )
        private const val PLATE_MIN_MS = 400L    // plate stays at least this long (no flicker)

        // CHANGED (what): safety limit of the plate 1.5 s -> 5 s; new retry constants.
        // (how) the plate now waits for the session screen instead of leaving on a short timer;
        // the limit only exists so a failed start can never leave an opaque plate on the phone.
        // (why) fast repeated Home presses used to outlast the 1.5 s timer and show the launcher.
        private const val PLATE_MAX_MS = 5000L
        private const val MIN_GAP_MS = 250L      // events closer than this share one bounce
        private const val RETRY_MS = 400L        // bounce again while a blocked app is still in front
        private const val MAX_RETRIES = 10
    }

    private val handler = Handler(Looper.getMainLooper())
    private var plate: View? = null
    private var plateAt = 0L
    private var lastBack = 0L
    private val hidePlate = Runnable { removePlate() }

    // CHANGED (what): the service remembers that a blocked app is in front and keeps sending
    // the user back until the session screen really arrives.
    // (how) foreign is set by a blocked-app event and cleared when the session screen (or an
    // allowed app) is reported; retry runs every RETRY_MS (at most MAX_RETRIES times) while it
    // is set, and every new blocked-app event starts the count again.
    // (why) pressing Home many times quickly: the old 800 ms pause between bounces ignored
    // the later presses, and pressing Home on the launcher gives no new event, so nothing
    // brought the user back from the phone's home screen.
    private var foreign = false
    private var retries = 0
    private val retry = object : Runnable {
        override fun run() {
            if (!foreign || !isBlocking() || retries >= MAX_RETRIES) return
            retries++
            bounce()
            handler.postDelayed(this, RETRY_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    private fun isBlocking(): Boolean = FocusState.phase == Phase.FOCUS && Prefs.block(this)

    // CHANGED (what): the event handler was reorganised and no longer stops when the plate is
    // already up.
    // (how) the plate (showPlate) is separate from the bounce back (startActivity): an event
    // for a blocked app always asks for the session screen, even when cover() put the plate
    // up first, and starts the retry loop (see foreign / retry). An allowed app or the
    // session screen in front takes the plate away and stops the retries.
    // (why) with the plate up before the event arrives, the old "already covering, stop"
    // check would have skipped the bounce back and left the user on the launcher.
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        val now = SystemClock.elapsedRealtime()

        // The session screen is back in front (or focus time is over): stop, take the plate away.
        if (pkg == packageName || FocusState.phase != Phase.FOCUS) {
            foreign = false
            handler.removeCallbacks(retry)
            if (plate != null) scheduleHide()
            return
        }
        if (!isBlocking()) return
        if (isAllowed(pkg, e.className?.toString())) {
            foreign = false
            handler.removeCallbacks(retry)
            if (plate != null && pkg in Prefs.allowed(this)) scheduleHide()   // an allowed app is in front
            return
        }

        // A blocked app is in front: send the user back now, and keep doing so until it works.
        foreign = true
        retries = 0
        if (now - lastBack >= MIN_GAP_MS) bounce()
        handler.removeCallbacks(retry)
        handler.postDelayed(retry, RETRY_MS)
    }

    /** Covers the screen and brings the session screen to the front. */
    private fun bounce() {
        lastBack = SystemClock.elapsedRealtime()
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

    private fun coverIfBlocking() {
        if (isBlocking()) showPlate()
    }

    /** Removes the plate after a short minimum, so it never flickers. */
    private fun scheduleHide() {
        if (plate == null) return
        handler.removeCallbacks(hidePlate)
        val now = SystemClock.elapsedRealtime()
        handler.postDelayed(hidePlate, maxOf(plateAt + PLATE_MIN_MS - now, 100L))
    }

    // CHANGED (what): the plate is a plain screen in the app background colour, with no text,
    // and it is a "Display over other apps" window when that permission is granted.
    // (how) window type: TYPE_APPLICATION_OVERLAY (Android 8+) or TYPE_PHONE (Android 6, 7)
    // with the permission, otherwise the accessibility overlay as before. If Android refuses
    // the first type, the accessibility overlay is tried.
    // (why) owner wants the funny text gone and the glimpse of system screens gone for good.
    @Suppress("DEPRECATION")
    private fun showPlate() {
        if (plate != null) {
            // CHANGED (what): asking for the plate while it is already up keeps it up.
            // (how) cancels a pending removal and restarts the minimum and safety times.
            // (why) a removal scheduled after the first Home press must not take the plate
            // away right after the user pressed Home again.
            handler.removeCallbacks(hidePlate)
            plateAt = SystemClock.elapsedRealtime()
            handler.postDelayed(hidePlate, PLATE_MAX_MS)
            return
        }
        Ui.init(this)
        val v = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val types = ArrayList<Int>()
        if (canDraw(this)) {
            types.add(
                if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else WindowManager.LayoutParams.TYPE_PHONE
            )
        }
        types.add(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)

        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        for (type in types) {
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type, flags, PixelFormat.OPAQUE
            )
            if (Build.VERSION.SDK_INT >= 28) {
                lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            try {
                wm.addView(v, lp)
                plate = v
                plateAt = SystemClock.elapsedRealtime()
                handler.removeCallbacks(hidePlate)
                handler.postDelayed(hidePlate, PLATE_MAX_MS)
                return
            } catch (ex: Exception) {
                // this window type was refused: try the next one; if none works, the plain
                // bounce back to the session screen still happens
            }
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
        instance = null
        foreign = false
        handler.removeCallbacks(retry)
        removePlate()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        foreign = false
        handler.removeCallbacks(retry)
        removePlate()
        super.onDestroy()
    }

    override fun onInterrupt() {}
}
