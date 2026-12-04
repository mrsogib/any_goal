package app.anygoal.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.anygoal.focus.FocusPermissions
import kotlinx.coroutines.delay

fun isDefaultHome(ctx: Context): Boolean {
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val ri = ctx.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
    return ri?.activityInfo?.packageName == ctx.packageName
}

/** Changes every time the screen comes back (for example after the user visits Android settings). */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick += 1 }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    return tick
}

@Composable
fun Collapsible(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(if (open) "−" else "+", style = MaterialTheme.typography.titleLarge)
        }
        if (open) Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean, onAllow: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$label: ${if (ok) "on" else "off"}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (!ok) Button(onClick = onAllow, modifier = Modifier.heightIn(min = 48.dp)) { Text("Allow") }
    }
}

@Composable
fun FocusSetupDialog(onClose: () -> Unit, onStartWithout: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val overlay = remember(tick) { FocusPermissions.hasOverlay(ctx) }
    val usage = remember(tick) { FocusPermissions.hasUsage(ctx) }
    val home = remember(tick) { isDefaultHome(ctx) }
    fun open(i: Intent) {
        try {
            ctx.startActivity(i)
        } catch (_: Exception) {
            ctx.startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Turn on focus lock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "During a session, only the apps you chose can be opened. Any Goal needs two Android permissions for this. " +
                        "It uses them only to see which app is in front and to show its own cover screen. Nothing is stored or sent.",
                )
                StatusRow("Display over other apps", overlay) { open(FocusPermissions.overlayIntent(ctx)) }
                StatusRow("Usage access", usage) { open(FocusPermissions.usageIntent()) }
                StatusRow("Home app (recommended)", home) { open(Intent(Settings.ACTION_HOME_SETTINGS)) }
                if (onStartWithout != null) BigButton("Start without lock this time", onClick = onStartWithout)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(if (overlay && usage) "Done" else "Close") } },
    )
}

@Composable
fun EmergencyDialog(onConfirm: () -> Unit, onCancel: () -> Unit) {
    var secs by remember { mutableStateOf(5) }
    LaunchedEffect(Unit) {
        while (secs > 0) {
            delay(1000)
            secs -= 1
        }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Leave early?") },
        text = { Text("This ends your session without finishing the task. It is noted in History, without judgment.") },
        confirmButton = { TextButton(onClick = onConfirm, enabled = secs == 0) { Text(if (secs > 0) "Leave early ($secs)" else "Leave early") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Stay") } },
    )
}
