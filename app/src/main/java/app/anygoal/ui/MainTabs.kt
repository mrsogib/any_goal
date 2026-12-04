package app.anygoal.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.anygoal.data.VAULT_FILE
import app.anygoal.data.takeTree
import app.anygoal.engine.Decisions
import app.anygoal.focus.AllowList
import app.anygoal.focus.FocusPermissions
import app.anygoal.model.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TITLES = listOf("Today", "Plan", "Settings")

@Composable
fun MainScreen(ui: UiState, vm: MainViewModel) {
    val v = ui.vault ?: return
    var history by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        if (history) {
            TextButton(onClick = { history = false }, modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 8.dp)) { Text("Back") }
            Box(Modifier.weight(1f)) { HistoryTab(v) }
        } else {
            TabRow(selectedTabIndex = ui.tab.coerceIn(0, 2)) {
                TITLES.forEachIndexed { i, t ->
                    Tab(selected = ui.tab == i, onClick = { vm.setTab(i) }, text = { Text(t) }, modifier = Modifier.heightIn(min = 56.dp))
                }
            }
            Box(Modifier.weight(1f)) {
                when (ui.tab) {
                    0 -> TodayTab(v, vm) { history = true }
                    1 -> PlanTab(v, vm)
                    else -> SettingsTab(ui, v, vm)
                }
            }
            if (ui.isHome) {
                TextButton(onClick = { vm.openGrid() }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Back to home screen") }
            }
        }
    }
}

@Composable
private fun TabColumn(content: @Composable ColumnScope.() -> Unit) {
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

@Composable
fun TodayTab(v: Vault, vm: MainViewModel, onHistory: () -> Unit) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val home = remember(tick) { isDefaultHome(ctx) }
    val ready = remember(tick) { FocusPermissions.canEnforce(ctx) }
    var setup by remember { mutableStateOf(false) }
    val action = v.currentAction()
    TabColumn {
        Text(v.objective?.title ?: "", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoLine("Milestone", v.currentMilestone()?.title)
                InfoLine("This week", v.currentOutcome()?.title)
                InfoLine("Next move", action?.let { "${it.title}  (${it.minutes} min)" })
                if (v.objective?.paused == true) Text("This objective is paused.")
            }
        }
        BigButton("Check in", primary = true) { vm.manualCheckIn() }
        if (!home || !ready) {
            Hint("Finish setup so Any Goal can show up when you go Home and keep your chosen apps only.")
            BigButton("Set up focus lock") { setup = true }
        }
        TextButton(onClick = onHistory, modifier = Modifier.heightIn(min = 48.dp)) { Text("History") }
    }
    if (setup) FocusSetupDialog(onClose = { setup = false })
}

@Composable
fun PlanTab(v: Vault, vm: MainViewModel) {
    val o = v.objective ?: return
    val m = v.currentMilestone()
    val w = v.currentOutcome()
    val a = v.currentAction()
    var obj by remember(o.id) { mutableStateOf(o.title) }
    var why by remember(o.id) { mutableStateOf(o.why) }
    var date by remember(o.id) { mutableStateOf(o.targetDate ?: "") }
    var ms by remember(m?.id) { mutableStateOf(m?.title ?: "") }
    var oc by remember(w?.id) { mutableStateOf(w?.title ?: "") }
    var ac by remember(a?.id) { mutableStateOf(a?.title ?: "") }
    var min by remember(a?.id) { mutableStateOf(a?.minutes ?: 15) }
    TabColumn {
        Field("Long-term objective", obj, "obj_title", minLines = 2) { obj = it }
        Field("Why it matters", why, "obj_why", minLines = 2) { why = it }
        Field("Current milestone", ms, "milestone_edit") { ms = it }
        Field("This week's outcome", oc, "outcome_edit") { oc = it }
        Field("Next action", ac, "action_edit") { ac = it }
        MinutesRow(min) { min = it }
        BigButton("Save", primary = true, enabled = obj.isNotBlank()) {
            vm.change { x, n -> Decisions.syncPlan(x, n, obj, why, date, ms, oc, ac, min) }
        }
        Collapsible("More") {
            Field("Target date (optional, YYYY-MM-DD)", date, "obj_date") { date = it }
            if (m != null) BigButton("Milestone is done") { vm.change { x, n -> Decisions.finishMilestone(x, n, m.id) } }
            if (w != null) BigButton("This week's outcome is done") { vm.change { x, n -> Decisions.finishOutcome(x, n, w.id) } }
            if (o.paused) BigButton("Resume this objective") { vm.change { x, n -> Decisions.resume(x, n) } }
            else BigButton("Pause this objective") { vm.change { x, n -> Decisions.pause(x, n) } }
        }
    }
}

private fun label(d: Decision) = when (d) {
    Decision.START -> "Started a task session"
    Decision.DONE -> "Finished an action"
    Decision.SMALLER -> "Made an action smaller or clearer"
    Decision.PLAN -> "Planned"
    Decision.SCHEDULE -> "Scheduled for later"
    Decision.REST -> "Took an intentional rest"
    Decision.NOT_TODAY -> "Chose not today"
    Decision.DISMISS -> "Not now"
    Decision.PAUSE -> "Paused the objective"
    Decision.RESUME -> "Resumed the objective"
    Decision.NOTE -> "Added a note"
    Decision.STOP -> "Dropped an action"
    Decision.EMERGENCY -> "Left early (emergency exit)"
}

@Composable
fun HistoryTab(v: Vault) {
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm") }
    val zone = remember { ZoneId.systemDefault() }
    if (v.checkIns.isEmpty()) {
        TabColumn { Text("Nothing here yet. Your sessions and choices will appear here, newest first.") }
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(v.checkIns.reversed(), key = { it.id }) { c ->
            Column {
                Text(fmt.format(Instant.ofEpochMilli(c.at).atZone(zone)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(label(c.decision), style = MaterialTheme.typography.bodyLarge)
                if (!c.note.isNullOrBlank()) Text(c.note, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun SettingsTab(ui: UiState, v: Vault, vm: MainViewModel) {
    val ctx = LocalContext.current
    val s = v.settings
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val byp = listOf(15, 30, 60, 120)
    var setup by remember { mutableStateOf(false) }
    val tick = rememberResumeTick()
    val ready = remember(tick) { FocusPermissions.canEnforce(ctx) }
    TabColumn {
        Collapsible("Focus apps and lock") {
            Hint(if (ready) "Focus lock is on." else "Focus lock needs two Android permissions.")
            BigButton(if (ready) "Review permissions" else "Turn on focus lock") { setup = true }
            AppPicker(s.allowedApps) { list ->
                vm.updateSettings { it.copy(allowedApps = AllowList.normalize(list, FocusPermissions.phonePackage(ctx))) }
            }
        }
        Collapsible("When Any Goal asks") {
            TriggerEditor(s) { n -> vm.updateSettings { n } }
            QuietEditor(s) { n -> vm.updateSettings { n } }
            SwitchRow("Skip prompts for today", v.state.skipUntil > System.currentTimeMillis()) { vm.setSkipToday(it) }
            Hint("After an emergency exit or Not now, stay quiet for:")
            ChoiceRow(byp.map { "$it min" }, byp.indexOf(s.bypassCooldownMinutes).coerceAtLeast(0), { i -> vm.updateSettings { it.copy(bypassCooldownMinutes = byp[i]) } })
            if (Build.VERSION.SDK_INT >= 33) BigButton("Allow reminder notifications") { notif.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        Collapsible("Data and privacy") { PrivacySection(ui, vm) }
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
