package app.anygoal.focus

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

object FocusPermissions {
    fun hasOverlay(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    @Suppress("DEPRECATION")
    fun hasUsage(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java) ?: return false
        val op = "android:get_usage_stats"
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(op, Process.myUid(), ctx.packageName)
        else ops.checkOpNoThrow(op, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun canEnforce(ctx: Context): Boolean = hasOverlay(ctx) && hasUsage(ctx)

    fun overlayIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))

    fun usageIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

    fun phonePackage(ctx: Context): String? {
        try {
            ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { return it }
        } catch (_: Exception) {
        }
        val ri = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_DIAL), PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName?.takeIf { it != "android" }
    }

    /** System pieces that must keep working during a session: calls, keyboard, system UI, permission dialogs. */
    fun alwaysAllowed(ctx: Context): Set<String> {
        val s = mutableSetOf(
            "com.android.systemui", "android", "com.android.server.telecom", "com.android.incallui",
            "com.android.emergency", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.google.android.dialer", "com.samsung.android.incallui",
        )
        phonePackage(ctx)?.let { s.add(it) }
        try {
            ctx.getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.forEach { s.add(it.packageName) }
        } catch (_: Exception) {
        }
        return s
    }
}
