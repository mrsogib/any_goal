package app.anygoal.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.anygoal.engine.Decisions
import app.anygoal.focus.LockRules
import app.anygoal.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class Sub { HOME, SMALLER, NOTE, DEFINE_NEXT }

@Composable
fun IntentScreen(ui: UiState, vm: MainViewModel) {
    val v = ui.vault ?: return
    val prompt = ui.prompt ?: return
    val action = v.currentAction()
    val locked = ui.lock > 0
    val running = ui.lock == LockRules.RUNNING

    var sub by rememberSaveable { mutableStateOf(Sub.HOME) }
    var text by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf(15) }
    var showWhy by rememberSaveable { mutableStateOf(false) }
    var noteLabel by rememberSaveable { mutableStateOf("A short note") }
    var nowTick by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(running) {
        if (running) {
            while (true) {
                delay(1000)
                nowTick = System.currentTimeMillis()
            }
        }
    }

    fun open(s: Sub, prefill: String = "", label: String = "A short note") {
        text = prefill
        noteLabel = label
        sub = s
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("What matters", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (locked) TextButton(onClick = { vm.requestEmergency() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Emergency exit") }
        }
        Text(v.objective?.title ?: "", style = MaterialTheme.typography.headlineMedium)
        if (!v.objective?.why.isNullOrBlank()) {
            TextButton(onClick = { showWhy = !showWhy }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (showWhy) "Hide why it matters" else "Why it matters")
            }
            if (showWhy) Text(v.objective?.why ?: "", style = MaterialTheme.typography.bodyLarge)
        }
        val context = listOfNotNull(v.currentMilestone()?.title, v.currentOutcome()?.title).joinToString("  ·  ")
        if (context.isNotBlank()) {
            Text(context, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Next move", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(action.title, style = MaterialTheme.typography.titleLarge)
                    Text("${action.minutes} min", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (running && sub == Sub.HOME) {
            val remaining = ((ui.lockEndsAt - nowTick) / 1000).coerceAtLeast(0)
            Text("%02d:%02d".format(remaining / 60, remaining % 60), style = MaterialTheme.typography.displayLarge)
            if (remaining == 0L) Text("Time is up. Did you finish?", style = MaterialTheme.typography.titleMedium)
            BigButton("I finished it", primary = true) { vm.finishSession() }
            BigButton("Add 10 minutes") { vm.extendSession() }
        } else {
            Text(prompt.question, style = MaterialTheme.typography.titleLarge)
            when (sub) {
                Sub.HOME -> when (prompt.type) {
                    PromptType.DEFINE_MILESTONE -> {
                        Field("Next milestone", text, "define") { text = it }
                        BigButton("Save", primary = true, enabled = text.isNotBlank()) {
                            vm.change(true) { x, n -> Decisions.addMilestone(x, n, text) }
                            text = ""
                        }
                        BigButton("Not now") { vm.intentDismiss() }
                    }
                    PromptType.DEFINE_OUTCOME -> {
                        Field("This week's outcome", text, "define") { text = it }
                        BigButton("Save", primary = true, enabled = text.isNotBlank()) {
                            vm.change(true) { x, n -> Decisions.addOutcome(x, n, text) }
                            text = ""
                        }
                        BigButton("Not now") { vm.intentDismiss() }
                    }
                    PromptType.DEFINE_ACTION -> {
                        Field("Smallest concrete next action", text, "define") { text = it }
                        MinutesRow(minutes) { minutes = it }
                        BigButton("Save", primary = true, enabled = text.isNotBlank()) {
                            vm.change(true) { x, n -> Decisions.setAction(x, n, text, minutes) }
                            text = ""
                        }
                        BigButton("Not now") { vm.intentDismiss() }
                    }
                    PromptType.OBJECTIVE_PAUSED -> {
                        BigButton("Resume this objective", primary = true) { vm.change(true) { x, n -> Decisions.resume(x, n) } }
                        BigButton("Not now") { vm.intentDismiss() }
                    }
                    PromptType.RESTING -> {
                        BigButton("End rest and continue", primary = true) { vm.change(true) { x, _ -> Decisions.endRest(x) } }
                        BigButton("Not now") { vm.intentDismiss() }
                    }
                    PromptType.AFTER_COMPLETION -> {
                        BigButton("Set my next action", primary = true) { open(Sub.DEFINE_NEXT) }
                        BigButton("Done for now") { vm.intentDismiss() }
                    }
                    PromptType.STUCK_ACTION -> if (action != null) {
                        BigButton("Make it smaller or clearer", primary = true) { minutes = action.minutes; open(Sub.SMALLER, action.title) }
                        BigButton("It is blocked") { open(Sub.NOTE, "", "What is blocking it?") }
                        BigButton("It is no longer important") { vm.change(true) { x, n -> Decisions.dropAction(x, n) } }
                    }
                    else -> if (action != null) {
                        BigButton("Start now", primary = true) { vm.startSession() }
                        BigButton("Make it smaller") { minutes = action.minutes; open(Sub.SMALLER, action.title) }
                    }
                }
                Sub.SMALLER -> {
                    Field("Rewrite it so it feels doable", text, "smaller", minLines = 2) { text = it }
                    MinutesRow(minutes) { minutes = it }
                    BigButton("Save", primary = true, enabled = text.isNotBlank()) {
                        vm.change(true) { x, n -> Decisions.rewrite(x, n, text, minutes) }
                        sub = Sub.HOME
                    }
                    BigButton("Cancel") { sub = Sub.HOME }
                }
                Sub.NOTE -> {
                    Field(noteLabel, text, "note", minLines = 3) { text = it }
                    BigButton("Save", primary = true, enabled = text.isNotBlank()) {
                        vm.change(true) { x, n -> Decisions.note(x, n, text) }
                        sub = Sub.HOME
                    }
                    BigButton("Cancel") { sub = Sub.HOME }
                }
                Sub.DEFINE_NEXT -> {
                    Field("Smallest concrete next action", text, "define") { text = it }
                    MinutesRow(minutes) { minutes = it }
                    BigButton("Save", primary = true, enabled = text.isNotBlank()) {
                        vm.change(true) { x, n -> Decisions.setAction(x, n, text, minutes) }
                        text = ""
                        sub = Sub.HOME
                    }
                    BigButton("Cancel") { sub = Sub.HOME }
                }
            }
        }

        if (locked) {
            Spacer(Modifier.height(8.dp))
            AllowedAppsStrip(v.settings.allowedApps)
        }
    }
}

/** Phone plus the apps you chose. This is the only way to other apps during a session. */
@Composable
private fun AllowedAppsStrip(chosen: List<String>) {
    val ctx = LocalContext.current
    val apps by produceState(emptyList<AppEntry>(), chosen) {
        value = withContext(Dispatchers.IO) { listOfNotNull(Apps.phone(ctx)) + Apps.byPackages(ctx, chosen) }
    }
    Text("Apps you can use now", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        apps.forEach { a ->
            Column(
                Modifier.width(72.dp).heightIn(min = 72.dp).clickable { Apps.launch(ctx, a.pkg) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (a.icon != null) Image(bitmap = a.icon, contentDescription = null, modifier = Modifier.size(48.dp))
                Text(a.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
