package app.anygoal.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.anygoal.data.VAULT_FILE
import app.anygoal.data.takeTree
import app.anygoal.engine.Decisions
import app.anygoal.engine.Planner
import app.anygoal.engine.Slots
import app.anygoal.focus.AllowList
import app.anygoal.focus.FocusPermissions
import app.anygoal.model.*
import java.time.format.DateTimeFormatter

private val TITLES = listOf("Today", "My Goals", "Settings")

@Composable
fun MainScreen(ui: UiState, vm: MainViewModel) {
    val v = ui.vault ?: return
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = ui.tab.coerceIn(0, 2)) {
            TITLES.forEachIndexed { i, t ->
                Tab(selected = ui.tab == i, onClick = { vm.setTab(i) }, text = { Text(t) }, modifier = Modifier.heightIn(min = 56.dp))
            }
        }
        Box(Modifier.weight(1f)) {
            when (ui.tab) {
                0 -> TodayTab(v, vm)
                1 -> PlanTab(v, vm)
                else -> SettingsTab(ui, v, vm)
            }
        }
    }
}

@Composable
internal fun TabColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun InfoLine(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

/** One task in a list. Overdue and moved tasks use a different colour and show the date they were due. */
@Composable
fun TaskLine(v: Vault, t: Task, todayStr: String, onDone: (() -> Unit)?, onRemove: (() -> Unit)? = null) {
    val goal = v.goals.firstOrNull { it.id == t.goalId }
    val done = t.status == TaskStatus.DONE
    val late = !done && (t.date < todayStr || t.rescheduled)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                t.title, style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (done) TextDecoration.LineThrough else null,
            )
            val info = buildString {
                append(goal?.title ?: "")
                if (late) append("  ·  Due ${t.originalDate}")
                if (t.status == TaskStatus.STARTED) append("  ·  In progress")
                if (done) append("  ·  Done")
            }
            Text(info, style = MaterialTheme.typography.labelMedium, color = if (late) overdueColor() else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!done) onDone?.let { TextButton(onClick = it, modifier = Modifier.heightIn(min = 48.dp)) { Text("Done") } }
        onRemove?.let { TextButton(onClick = it, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove") } }
    }
}

@Composable
fun GoalProgress(v: Vault, g: Goal, prefix: String = "") {
    val (done, total) = Planner.progress(v, g.id)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(prefix + g.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text("$done of $total", style = MaterialTheme.typography.labelLarge)
        }
        LinearProgressIndicator(progress = { if (total == 0) 0f else done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun TodayTab(v: Vault, vm: MainViewModel) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val ready = remember(tick) { FocusPermissions.canEnforce(ctx) }
    var setup by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val today = Planner.dateOf(now)
    val todayStr = today.toString()
    val todayTasks = Planner.tasksOn(v, todayStr)
    val overdue = Planner.overdue(v, now)
    val fmt = remember { DateTimeFormatter.ofPattern("EEEE, d MMMM") }
    TabColumn {
        Text(today.format(fmt), style = MaterialTheme.typography.headlineSmall)
        if (v.activeGoals().isEmpty()) Hint("Add a goal in My Goals.")
        if (overdue.isNotEmpty()) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = overdueContainer())) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${overdue.size} overdue", style = MaterialTheme.typography.titleMedium, color = overdueColor())
                    Hint("Oldest was due ${overdue.first().originalDate}. Any Goal can suggest free gaps for them.")
                    BigButton("Review and reschedule") { review = true }
                }
            }
        }
        BigButton("Commit The Session", primary = true) { vm.showDue(true) }
        SectionTitle("ToDo")
        if (todayTasks.isEmpty()) Hint("No tasks today.")
        Slots.ALL.forEach { slot ->
            val list = todayTasks.filter { it.slot == slot }
            if (list.isNotEmpty()) {
                val m = Slots.minute(v.settings, slot)
                Text("${Slots.label(slot)}  ·  %02d:%02d".format(m / 60, m % 60), style = MaterialTheme.typography.labelLarge)
                list.forEach { t -> TaskLine(v, t, todayStr, onDone = { vm.change { x, n -> Decisions.finishTask(x, n, t.id) } }) }
            }
        }
        if (v.activeGoals().isNotEmpty()) {
            SectionTitle("Progress")
            v.activeGoals().forEachIndexed { i, g -> GoalProgress(v, g, "#${i + 1}  ") }
        }
        if (!ready) {
            Hint("Turn on the lock so only your chosen apps open while a task runs.")
            BigButton("Turn on lock") { setup = true }
        }
    }
    if (review) ProposalsDialog(v, vm) { review = false }
    if (setup) FocusSetupDialog(onClose = { setup = false })
}

@Composable
private fun ProposalsDialog(v: Vault, vm: MainViewModel, onClose: () -> Unit) {
    val props = remember(v) { Planner.proposals(v, System.currentTimeMillis()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Overdue tasks") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (props.isEmpty()) {
                    Text("No free gap was found before the plans end. Open the goal in My Goals and add days, or edit the tasks.")
                } else {
                    props.forEach { p ->
                        val t = v.tasks.firstOrNull { it.id == p.taskId }
                        if (t != null) {
                            Column {
                                Text(t.title, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Due ${t.originalDate}  →  ${p.date}, ${Slots.label(p.slot)}",
                                    style = MaterialTheme.typography.labelMedium, color = overdueColor(),
                                )
                                TextButton(onClick = { vm.change { x, n -> Decisions.moveTask(x, n, p.taskId, p.date, p.slot) } }) { Text("Confirm") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (props.size > 1) vm.change { x, n -> props.fold(x) { acc, p -> Decisions.moveTask(acc, n, p.taskId, p.date, p.slot) } } else onClose()
            }) { Text(if (props.size > 1) "Confirm all" else "Close") }
        },
        dismissButton = { if (props.size > 1) TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
fun SettingsTab(ui: UiState, v: Vault, vm: MainViewModel) {
    val ctx = LocalContext.current
    val s = v.settings
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var setup by remember { mutableStateOf(false) }
    val tick = rememberResumeTick()
    val ready = remember(tick) { FocusPermissions.canEnforce(ctx) }
    val repeats = listOf(10, 15)
    TabColumn {
        Collapsible("Allowed Apps in Session") {
            Hint(if (ready) "Lock is on." else "The lock needs two Android permissions.")
            BigButton(if (ready) "Review permissions" else "Turn on lock") { setup = true }
            AppPicker(s.allowedApps) { list ->
                vm.updateSettings { it.copy(allowedApps = AllowList.normalize(list, FocusPermissions.phonePackage(ctx))) }
            }
        }
        Collapsible("Reminders") {
            SwitchRow("Show tasks right after unlock (small always-on notification)", s.unlockWatcher) { on -> vm.updateSettings { it.copy(unlockWatcher = on) } }
            Hint("If you have not started, remind me again every:")
            ChoiceRow(repeats.map { "$it min" }, repeats.indexOf(s.repeatMinutes).coerceAtLeast(0), { i -> vm.updateSettings { it.copy(repeatMinutes = repeats[i]) } })
            TimeButton("Morning starts", s.morningMin) { m -> vm.updateSettings { it.copy(morningMin = m) } }
            TimeButton("Afternoon starts", s.afternoonMin) { m -> vm.updateSettings { it.copy(afternoonMin = m) } }
            TimeButton("Evening starts", s.eveningMin) { m -> vm.updateSettings { it.copy(eveningMin = m) } }
            QuietEditor(s) { n -> vm.updateSettings { n } }
            if (Build.VERSION.SDK_INT >= 33) BigButton("Allow notifications") { notif.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        Collapsible("Data and Backups") { PrivacySection(ui, vm) }
    }
    if (setup) FocusSetupDialog(onClose = { setup = false })
}

@Composable
private fun PrivacySection(ui: UiState, vm: MainViewModel) {
    val ctx = LocalContext.current
    var confirmImport by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) { takeTree(ctx, uri); vm.changeFolder(uri) }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.importFile(uri, null)
    }
    InfoLine("Internet access", "Not requested")
    InfoLine("Storage folder", ui.folderName ?: "None chosen. Data is in app storage and will be deleted on uninstall.")
    InfoLine("Storage mode", if (ui.encrypted) "Encrypted with your passphrase" else "Standard (readable JSON)")
    InfoLine("Vault file", VAULT_FILE)
    BigButton("Choose or change folder") { pickFolder.launch(null) }
    BigButton("Export backup", primary = true) { vm.exportBackup() }
    BigButton("Import / restore from a backup file") { confirmImport = true }
    Hint("This app does not request internet access, does not send data anywhere, and stores data only in the folder you choose.")
    BigButton("Delete local vault") { typed = ""; confirmDelete = true }
    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text("Replace your current data?") },
            text = { Text("Importing replaces what is in Any Goal now with the backup file you pick.") },
            confirmButton = { TextButton(onClick = { confirmImport = false; pickFile.launch(arrayOf("*/*")) }) { Text("Choose file") } },
            dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete your vault?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This deletes the vault file and all data in it. Backup files you exported stay in your folder. This cannot be undone.")
                    Field("Type DELETE to confirm", typed, "confirm_delete") { typed = it }
                }
            },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteVault() }, enabled = typed == "DELETE") { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
