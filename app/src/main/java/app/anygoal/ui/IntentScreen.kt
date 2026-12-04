package app.anygoal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.anygoal.engine.ScheduleOptions
import app.anygoal.model.*
import kotlinx.coroutines.delay

private enum class Sub { HOME, SMALLER, SCHEDULE, FOLLOWUP, NOTE, DOING, DEFINE_NEXT }

@Composable
fun IntentScreen(ui: UiState, vm: MainViewModel) {
    val v = ui.vault ?: return
    val prompt = ui.prompt ?: return
    val action = v.currentAction()
    val milestone = v.currentMilestone()
    val outcome = v.currentOutcome()

    var sub by rememberSaveable { mutableStateOf(Sub.HOME) }
    var fromFollowUp by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf(15) }
    var remaining by rememberSaveable { mutableStateOf(900) }
    var showWhy by rememberSaveable { mutableStateOf(false) }
    var noteLabel by rememberSaveable { mutableStateOf("A short note") }

    fun open(s: Sub, prefill: String = "", label: String = "A short note") {
        text = prefill
        noteLabel = label
        sub = s
    }
    fun finishSub() {
        if (fromFollowUp) {
            fromFollowUp = false
            sub = Sub.HOME
            vm.closeIntent()
        } else {
            sub = Sub.HOME
        }
    }
    fun cancelSub() {
        sub = if (fromFollowUp) Sub.FOLLOWUP else Sub.HOME
    }

    LaunchedEffect(sub) {
        if (sub == Sub.DOING) {
            while (remaining > 0) {
                delay(1000)
                remaining -= 1
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("What matters", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { vm.emergencyBypass() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Emergency bypass") }
        }
        Text(v.objective?.title ?: "", style = MaterialTheme.typography.headlineMedium)
        if (!v.objective?.why.isNullOrBlank()) {
            TextButton(onClick = { showWhy = !showWhy }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (showWhy) "Hide why it matters" else "Why it matters")
            }
            if (showWhy) Text(v.objective?.why ?: "", style = MaterialTheme.typography.bodyLarge)
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Line("Milestone", milestone?.title)
                Line("This week", outcome?.title)
                Line("Next move", action?.let { "${it.title}  (${it.minutes} min)" })
            }
        }

        Text(
            if (sub == Sub.FOLLOWUP) "What would make this easier tomorrow?" else prompt.question,
            style = MaterialTheme.typography.titleLarge,
        )

        when (sub) {
            Sub.HOME -> when (prompt.type) {
                PromptType.DEFINE_MILESTONE -> {
                    Field("Next milestone", text, "define") { text = it }
                    BigButton("Save milestone", primary = true, enabled = text.isNotBlank()) {
                        vm.change(true) { x, n -> Decisions.addMilestone(x, n, text) }
                        text = ""
                    }
                }
                PromptType.DEFINE_OUTCOME -> {
                    Field("This week's outcome", text, "define") { text = it }
                    BigButton("Save outcome", primary = true, enabled = text.isNotBlank()) {
                        vm.change(true) { x, n -> Decisions.addOutcome(x, n, text) }
                        text = ""
                    }
                }
                PromptType.DEFINE_ACTION -> {
                    Field("Smallest concrete next action", text, "define") { text = it }
                    MinutesRow(minutes) { minutes = it }
                    BigButton("Save action", primary = true, enabled = text.isNotBlank()) {
                        vm.change(true) { x, n -> Decisions.setAction(x, n, text, minutes) }
                        text = ""
                    }
                }
                PromptType.OBJECTIVE_PAUSED -> {
                    BigButton("Resume this objective", primary = true) { vm.change(true) { x, n -> Decisions.resume(x, n) } }
                }
                PromptType.RESTING -> {
                    BigButton("End rest and continue", primary = true) { vm.change(true) { x, _ -> Decisions.endRest(x) } }
                }
                PromptType.AFTER_COMPLETION -> {
                    BigButton("Continue: define the next action", primary = true) { open(Sub.DEFINE_NEXT) }
                    BigButton("Plan / break it down") { vm.goPlan() }
                    BigButton("Intentional stop") { vm.intentRest() }
                }
                PromptType.STUCK_ACTION -> if (action != null) {
                    BigButton("It is too big") { minutes = action.minutes; open(Sub.SMALLER, action.title) }
                    BigButton("It is unclear") { minutes = action.minutes; open(Sub.SMALLER, action.title) }
                    BigButton("It is blocked") { open(Sub.NOTE, "", "What is blocking it?") }
                    BigButton("It is no longer important") { vm.change(true) { x, n -> Decisions.dropAction(x, n) } }
                }
                else -> if (action != null) {
                    if (prompt.type == PromptType.SMALLEST_STEP || prompt.type == PromptType.RE_ENGAGE) {
                        Field("Smallest visible step", text, "step") { text = it }
                        BigButton("Use this step", enabled = text.isNotBlank()) {
                            vm.change(true) { x, n -> Decisions.rewrite(x, n, text, action.minutes) }
                            text = ""
                        }
                    }
                    if (prompt.type == PromptType.RISK_CHECK) {
                        Field("A short note (optional)", text, "risk", minLines = 2) { text = it }
                        BigButton("Save note", enabled = text.isNotBlank()) {
                            vm.change(true) { x, n -> Decisions.note(x, n, text) }
                            text = ""
                        }
                    }
                    BigButton("Start now", primary = true) {
                        vm.change { x, n -> Decisions.start(x, n) }
                        remaining = action.minutes * 60
                        sub = Sub.DOING
                    }
                    BigButton("Make it smaller") { minutes = action.minutes; open(Sub.SMALLER, action.title) }
                    BigButton("Plan / break it down") { vm.goPlan() }
                    BigButton("Schedule later") { sub = Sub.SCHEDULE }
                    BigButton("Intentional rest") { vm.intentRest() }
                    BigButton("Not today") {
                        vm.change { x, n -> Decisions.notToday(x, n) }
                        fromFollowUp = true
                        sub = Sub.FOLLOWUP
                    }
                }
            }

            Sub.SMALLER -> {
                Field("Rewrite it so it feels doable", text, "smaller", minLines = 2) { text = it }
                MinutesRow(minutes) { minutes = it }
                BigButton("Save", primary = true, enabled = text.isNotBlank()) {
                    vm.change(true) { x, n -> Decisions.rewrite(x, n, text, minutes) }
                    finishSub()
                }
                BigButton("Cancel") { cancelSub() }
            }

            Sub.SCHEDULE -> {
                val now = System.currentTimeMillis()
                ScheduleOptions.list(now).forEach { (label, at) ->
                    BigButton(label) {
                        vm.change(true) { x, n -> Decisions.schedule(x, n, at) }
                        finishSub()
                    }
                }
                BigButton("Cancel") { cancelSub() }
            }

            Sub.FOLLOWUP -> {
                BigButton("Write a note") { open(Sub.NOTE) }
                BigButton("Reduce the task") { minutes = action?.minutes ?: 15; open(Sub.SMALLER, action?.title ?: "") }
                BigButton("Schedule a time") { sub = Sub.SCHEDULE }
                BigButton("Pause the objective") { fromFollowUp = false; vm.pauseObjective() }
                BigButton("I don't know") { fromFollowUp = false; sub = Sub.HOME; vm.closeIntent() }
            }

            Sub.NOTE -> {
                Field(noteLabel, text, "note", minLines = 3) { text = it }
                BigButton("Save note", primary = true, enabled = text.isNotBlank()) {
                    vm.change(true) { x, n -> Decisions.note(x, n, text) }
                    finishSub()
                }
                BigButton("Cancel") { cancelSub() }
            }

            Sub.DOING -> {
                Text("%02d:%02d".format(remaining / 60, remaining % 60), style = MaterialTheme.typography.displayLarge)
                Text(action?.title ?: "", style = MaterialTheme.typography.titleMedium)
                BigButton("I finished it", primary = true) {
                    vm.change(true) { x, n -> Decisions.complete(x, n) }
                    sub = Sub.HOME
                }
                BigButton("Stop for now") { sub = Sub.HOME }
            }

            Sub.DEFINE_NEXT -> {
                Field("Smallest concrete next action", text, "define") { text = it }
                MinutesRow(minutes) { minutes = it }
                BigButton("Save action", primary = true, enabled = text.isNotBlank()) {
                    vm.change(true) { x, n -> Decisions.setAction(x, n, text, minutes) }
                    text = ""
                    sub = Sub.HOME
                }
                BigButton("Cancel") { sub = Sub.HOME }
            }
        }

        Spacer(Modifier.height(8.dp))
        BigButton(if (ui.isHome) "Continue to phone" else "Dismiss") { vm.intentDismiss() }
    }
}

@Composable
private fun Line(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}
