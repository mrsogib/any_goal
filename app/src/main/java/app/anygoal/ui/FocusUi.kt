package app.anygoal.ui

import android.content.Context
import android.content.Intent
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
        text = { Text("This ends your task session without finishing. It is noted without judgment, and reminders pause for 30 minutes.") },
        confirmButton = { TextButton(onClick = onConfirm, enabled = secs == 0) { Text(if (secs > 0) "Leave early ($secs)" else "Leave early") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Stay") } },
    )
}

/** Asked at Start: how long may the lock stay on if you forget to press Finish? */
@Composable
fun StartLockDialog(initialMinutes: Int, onStart: (Int) -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val ready = remember(tick) { FocusPermissions.canEnforce(ctx) }
    val options = listOf(30, 60, 120)
    var sel by remember { mutableStateOf(options.indexOf(initialMinutes).coerceAtLeast(0)) }
    var setup by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Start this task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("If you forget to press Finish, how long may the lock stay on? Only your chosen apps open until then.")
                ChoiceRow(listOf("30 min", "1 hour", "2 hours"), sel, { sel = it })
                if (!ready) {
                    Hint("Lock is off because two permissions are missing. The task still starts.")
                    TextButton(onClick = { setup = true }) { Text("Turn on lock") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onStart(options[sel]) }) { Text("Start") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
    if (setup) FocusSetupDialog(onClose = { setup = false })
}
