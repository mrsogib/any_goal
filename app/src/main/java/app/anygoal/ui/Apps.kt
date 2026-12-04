package app.anygoal.ui

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import app.anygoal.focus.FocusPermissions

data class AppEntry(val label: String, val pkg: String, val icon: ImageBitmap?)

object Apps {
    private fun bmp(f: () -> Drawable): ImageBitmap? = try {
        f().toBitmap(96, 96).asImageBitmap()
    } catch (e: Exception) {
        null
    }

    fun launchable(ctx: Context, excludePhone: Boolean): List<AppEntry> {
        val pm = ctx.packageManager
        val phone = FocusPermissions.phonePackage(ctx)
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0)
            .filter { it.activityInfo.packageName != ctx.packageName && !(excludePhone && it.activityInfo.packageName == phone) }
            .distinctBy { it.activityInfo.packageName }
            .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName, bmp { it.loadIcon(pm) }) }
            .sortedBy { it.label.lowercase() }
    }

    fun phone(ctx: Context): AppEntry? {
        val p = FocusPermissions.phonePackage(ctx) ?: return null
        val pm = ctx.packageManager
        return AppEntry("Phone", p, bmp { pm.getApplicationIcon(p) })
    }

    fun byPackages(ctx: Context, pkgs: List<String>): List<AppEntry> {
        val pm = ctx.packageManager
        return pkgs.mapNotNull { p ->
            try {
                AppEntry(pm.getApplicationInfo(p, 0).loadLabel(pm).toString(), p, bmp { pm.getApplicationIcon(p) })
            } catch (e: Exception) {
                null
            }
        }
    }

    fun launch(ctx: Context, pkg: String) {
        val pm = ctx.packageManager
        val i = pm.getLaunchIntentForPackage(pkg)
            ?: (if (pkg == FocusPermissions.phonePackage(ctx)) Intent(Intent.ACTION_DIAL) else null)
            ?: return
        try {
            ctx.startActivity(i)
        } catch (_: Exception) {
        }
    }
}
