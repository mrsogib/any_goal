package app.anygoal.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import app.anygoal.model.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TITLES = listOf("Today", "Objective", "Plan", "History", "Settings", "Data and Privacy")

@Composable
fun MainScreen(ui: UiState, vm: MainViewModel) {
    val v = ui.vault ?: return
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = ui.tab, edgePadding = 8.dp) {
            TITLES.forEachIndexed { i, t ->
                Tab(selected = ui.tab == i, onClick = { vm.setTab(i) }, text = { Text(t) }, modifier = Modifier.heightIn(min = 48.dp))
            }
        }
        Box(Modifier.weight(1f)) {
            when (ui.tab) {
                0 -> TodayTab(v, vm)
                1 -> ObjectiveTab(v, vm)
                2 -> PlanTab(v, vm)
                3 -> HistoryTab(v)
                4 -> SettingsTab(v, vm)
                else -> PrivacyTab(ui, vm)
            }
        }
        if (ui.isHome) {
            TextButton(onClick = { vm.openGrid() }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Back to home screen") }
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

private fun isDefaultHome(ctx: Context): Boolean {
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val ri = ctx.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
    return ri?.activityInfo?.packageName == ctx.packageName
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
private fun ItemRow(title: String, actions: List<Pair<String, () -> Unit>>) {
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Row {
            actions.forEach { (label, f) -> TextButton(onClick = f, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) } }
        }
    }
}

@Composable
fun TodayTab(v: Vault, vm: MainViewModel) {
    val ctx = LocalContext.current
    val home = remember { isDefaultHome(ctx) }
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
        if (action != null) BigButton("I finished the next action") { vm.change { x, n -> Decisions.complete(x, n) } }
        SectionTitle("Home app")
        Text(
            if (home) "Any Goal is your Home app. It can appear when you press Home."
            else "Any Goal is not your Home app yet. Choose it in Android settings to see the Intent Screen when you go Home.",
        )
        if (!home) {
            BigButton("Open Home app settings") {
                try {
                    ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                } catch (e: Exception) {
                    ctx.startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
        }
        Hint("Android does not let apps run on every unlock. If the screen does not appear, use Check in, or turn on gentle reminders in Settings.")
    }
}

@Composable
fun ObjectiveTab(v: Vault, vm: MainViewModel) {
    val o = v.objective ?: return
    var title by remember(o.id) { mutableStateOf(o.title) }
    var why by remember(o.id) { mutableStateOf(o.why) }
    var date by remember(o.id) { mutableStateOf(o.targetDate ?: "") }
    TabColumn {
        Field("Long-term objective", title, "obj_title", minLines = 2) { title = it }
        Field("Why it matters", why, "obj_why", minLines = 2) { why = it }
        Field("Target date (optional, YYYY-MM-DD)", date, "obj_date") { date = it }
        BigButton("Save", primary = true, enabled = title.isNotBlank()) {
            vm.change { x, n -> Decisions.setObjective(x, n, title, why, date) }
        }
        if (o.paused) BigButton("Resume this objective") { vm.change { x, n -> Decisions.resume(x, n) } }
        else BigButton("Pause this objective") { vm.change { x, n -> Decisions.pause(x, n) } }
        Hint("While paused, Any Goal does not ask you anything about it.")
    }
}

@Composable
fun PlanTab(v: Vault, vm: MainViewModel) {
    var ms by rememberSaveable { mutableStateOf("") }
    var oc by rememberSaveable { mutableStateOf("") }
    var ac by rememberSaveable { mutableStateOf("") }
    var min by rememberSaveable { mutableStateOf(15) }
    val cur = v.currentMilestone()
    val out = v.currentOutcome()
    val act = v.currentAction()
    TabColumn {
        SectionTitle("Milestones")
        v.milestones.filter { !it.done }.forEach { m ->
            ItemRow(
                if (m.id == cur?.id) "Current: ${m.title}" else m.title,
                listOf(
                    "Done" to { vm.change { x, n -> Decisions.finishMilestone(x, n, m.id) } },
                    "Remove" to { vm.change { x, _ -> Decisions.removeMilestone(x, m.id) } },
                ),
            )
        }
        Field("Add a milestone", ms, "add_milestone") { ms = it }
        BigButton("Add milestone", enabled = ms.isNotBlank()) {
            vm.change { x, n -> Decisions.addMilestone(x, n, ms) }
            ms = ""
        }

        if (cur != null) {
            SectionTitle("This week's outcome")
            v.outcomes.filter { it.milestoneId == cur.id && !it.done }.forEach { o ->
                ItemRow(
                    o.title,
                    listOf(
                        "Done" to { vm.change { x, n -> Decisions.finishOutcome(x, n, o.id) } },
                        "Remove" to { vm.change { x, _ -> Decisions.removeOutcome(x, o.id) } },
                    ),
                )
            }
            Field("Add an outcome", oc, "add_outcome") { oc = it }
            BigButton("Add outcome", enabled = oc.isNotBlank()) {
                vm.change { x, n -> Decisions.addOutcome(x, n, oc) }
                oc = ""
            }
        }

        if (out != null) {
            SectionTitle("Next action")
            if (act != null) {
                ItemRow(
                    "${act.title} (${act.minutes} min)",
                    listOf(
                        "Done" to { vm.change { x, n -> Decisions.complete(x, n) } },
                        "Drop" to { vm.change { x, n -> Decisions.dropAction(x, n) } },
                    ),
                )
            }
            Field(if (act == null) "Set the next action" else "Replace the next action", ac, "add_action") { ac = it }
            MinutesRow(min) { min = it }
            BigButton("Save action", enabled = ac.isNotBlank()) {
                vm.change { x, n -> Decisions.setAction(x, n, ac, min) }
                ac = ""
            }
        }
    }
}

private fun label(d: Decision) = when (d) {
    Decision.START -> "Started the next action"
    Decision.DONE -> "Finished an action"
    Decision.SMALLER -> "Made an action smaller or clearer"
    Decision.PLAN -> "Planned"
    Decision.SCHEDULE -> "Scheduled for later"
    Decision.REST -> "Took an intentional rest"
    Decision.NOT_TODAY -> "Chose not today"
    Decision.DISMISS -> "Continued to phone"
    Decision.PAUSE -> "Paused the objective"
    Decision.RESUME -> "Resumed the objective"
    Decision.NOTE -> "Added a note"
    Decision.STOP -> "Dropped an action"
}

@Composable
fun HistoryTab(v: Vault) {
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm") }
    val zone = remember { ZoneId.systemDefault() }
    if (v.checkIns.isEmpty()) {
        TabColumn { Text("Nothing here yet. Your check-ins will appear here, with the newest first.") }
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
fun SettingsTab(v: Vault, vm: MainViewModel) {
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val s = v.settings
    val rest = listOf(6, 12, 24, 48)
    val byp = listOf(15, 30, 60, 120)
    TabColumn {
        SectionTitle("When should Any Goal ask?")
        TriggerEditor(s) { n -> vm.updateSettings { n } }
        SectionTitle("Quiet hours")
        QuietEditor(s) { n -> vm.updateSettings { n } }
        SectionTitle("Skip prompts")
        SwitchRow("Skip prompts for today", v.state.skipUntil > System.currentTimeMillis()) { vm.setSkipToday(it) }
        SectionTitle("After intentional rest, stay quiet for")
        ChoiceRow(rest.map { "${it}h" }, rest.indexOf(s.restCooldownHours).coerceAtLeast(0), { i -> vm.updateSettings { it.copy(restCooldownHours = rest[i]) } })
        SectionTitle("Emergency bypass and Continue")
        Hint("Every screen has Continue and Emergency bypass. After either, Any Goal stays quiet for:")
        ChoiceRow(byp.map { "$it min" }, byp.indexOf(s.bypassCooldownMinutes).coerceAtLeast(0), { i -> vm.updateSettings { it.copy(bypassCooldownMinutes = byp[i]) } })
        SectionTitle("Gentle reminders")
        Hint("Reminders are plain notifications that never show your goal text.")
        if (Build.VERSION.SDK_INT >= 33) {
            BigButton("Allow notifications") { notif.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
}

@Composable
fun PrivacyTab(ui: UiState, vm: MainViewModel) {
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
    TabColumn {
        InfoLine("Internet access", "Not requested")
        InfoLine("Storage folder", ui.folderName ?: "None chosen. Data is in app storage and will be deleted on uninstall.")
        InfoLine("Storage mode", if (ui.encrypted) "Encrypted with your passphrase" else "Standard (readable JSON)")
        InfoLine("Vault file", VAULT_FILE)
        BigButton("Choose or change folder") { pickFolder.launch(null) }
        BigButton("Export backup", primary = true) { vm.exportBackup() }
        BigButton("Import / restore from a backup file") { confirmImport = true }
        Hint("This app does not request internet access, does not send data anywhere, and stores data only in the folder you choose.")
        SectionTitle("Danger zone")
        BigButton("Delete local vault") { typed = ""; confirmDelete = true }
    }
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
