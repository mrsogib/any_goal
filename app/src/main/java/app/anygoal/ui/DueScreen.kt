package app.anygoal.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.anygoal.engine.Planner
import app.anygoal.engine.Slots
import app.anygoal.focus.LockRules
import app.anygoal.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The soft full-screen task screen. It stays until you Start or Finish a task (Later is limited). */
@Composable
fun DueScreen(ui: UiState, vm: MainViewModel) {
    val v = ui.vault ?: return
    val s = v.settings
    var nowTick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            nowTick = System.currentTimeMillis()
        }
    }
    val tasks = if (ui.manualDue) Planner.remainingToday(v, nowTick) else Planner.dueNow(v, nowTick)
    val running = tasks.firstOrNull { it.status == TaskStatus.STARTED }
    val shown = if (running != null) listOf(running) else tasks
    val locked = ui.lock > 0

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (running != null) "In progress" else "Due now", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (locked) TextButton(onClick = { vm.requestEmergency() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Please Don't Quit") }
        }

        if (shown.isEmpty()) {
            Text("All done for now. Well done.", style = MaterialTheme.typography.headlineMedium)
        } else {
            Text(
                if (running != null) "Finish this one when you are done." else if (shown.size == 1) "One task is waiting." else "${shown.size} tasks are waiting.",
                style = MaterialTheme.typography.headlineSmall,
            )
        }

        shown.forEach { t ->
            val goal = v.goals.firstOrNull { it.id == t.goalId }
            val rank = v.activeGoals().indexOfFirst { it.id == t.goalId }
            val late = t.rescheduled
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = if (late) overdueContainer() else MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text((if (rank >= 0) "#${rank + 1}  " else "") + (goal?.title ?: ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(t.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        Slots.label(t.slot) + if (late) "  ·  Due ${t.originalDate}" else "",
                        style = MaterialTheme.typography.bodyMedium, color = if (late) overdueColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (t.status == TaskStatus.STARTED) {
                        if (ui.lock == LockRules.RUNNING && ui.lockEndsAt > nowTick) {
                            Text("Lock ends in ${(ui.lockEndsAt - nowTick) / 60_000 + 1} min", style = MaterialTheme.typography.bodyMedium)
                        }
                        BigButton("Finish", primary = true) { vm.finishTask(t.id) }
                    } else {
                        BigButton("Start", primary = true) { vm.askStart(t.id) }
                        if (!ui.manualDue) {
                            val left = s.maxLater - t.laterCount
                            BigButton("Later ($left left)", enabled = left > 0) { vm.laterTask(t.id) }
                        }
                    }
                }
            }
        }

        if (!locked || shown.isEmpty()) BigButton(if (shown.isEmpty()) "Close" else "Close for now") { vm.closeDue() }
        if (locked) {
            Spacer(Modifier.height(8.dp))
            AllowedAppsStrip(s.allowedApps)
        }
    }
}

/** Phone plus the apps you chose. This is the only way to other apps during a task. */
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
