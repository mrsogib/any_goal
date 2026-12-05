package app.anygoal.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.anygoal.data.VaultCodec
import app.anygoal.data.takeTree
import app.anygoal.model.OnboardingData
import app.anygoal.model.UserSettings

private val settingsSaver = Saver<UserSettings, String>(
    save = { VaultCodec.json.encodeToString(UserSettings.serializer(), it) },
    restore = { VaultCodec.json.decodeFromString(UserSettings.serializer(), it) },
)

val PLAN_DAYS = listOf(7, 14, 30, 60, 90, 180)

@Composable
fun OnboardingScreen(
    onFinish: (OnboardingData, Uri?, String?) -> Unit,
    onRestore: (Uri) -> Unit,
) {
    val ctx = LocalContext.current
    var step by rememberSaveable { mutableStateOf(0) }
    var title by rememberSaveable { mutableStateOf("") }
    var why by rememberSaveable { mutableStateOf("") }
    var days by rememberSaveable { mutableStateOf(30) }
    var settings by rememberSaveable(stateSaver = settingsSaver) { mutableStateOf(UserSettings()) }
    var encrypted by rememberSaveable { mutableStateOf(false) }
    var pass by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var skipFolder by rememberSaveable { mutableStateOf(false) }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            takeTree(ctx, uri)
            folder = uri.toString()
        }
    }
    val pickRestore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            takeTree(ctx, uri)
            onRestore(uri)
        }
    }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val passOk = !encrypted || (pass.length >= 8 && pass == pass2)
    val storageOk = (folder != null || skipFolder) && passOk

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (step) {
            0 -> {
                Text("Any Goal", style = MaterialTheme.typography.displaySmall)
                Text("Plan your goals day by day. Get gentle full-screen reminders until the work is done.", style = MaterialTheme.typography.titleMedium)
                Hint("Everything stays on your phone, in a folder you choose. No internet access, no accounts, no tracking.")
                BigButton("Get started", primary = true) { step = 1 }
                BigButton("Restore existing data") { pickRestore.launch(null) }
            }
            1 -> {
                Text("Your first goal", style = MaterialTheme.typography.headlineSmall)
                Field("Goal", title, "goal_title", minLines = 2) { title = it }
                Field("Why it matters (optional)", why, "goal_why", minLines = 2) { why = it }
                Text("How many days is the plan?", style = MaterialTheme.typography.titleMedium)
                ChoiceRow(PLAN_DAYS.map { "$it days" }, PLAN_DAYS.indexOf(days).coerceAtLeast(0), { days = PLAN_DAYS[it] })
                Hint("You can add more goals later, and plan their tasks day by day.")
            }
            2 -> {
                Text("Apps you can use while working", style = MaterialTheme.typography.headlineSmall)
                Hint("When you press Start on a task, only these apps can be opened until you finish. You can change them anytime, but not during a task.")
                AppPicker(settings.allowedApps) { settings = settings.copy(allowedApps = it) }
            }
            else -> {
                Text("Where your data lives", style = MaterialTheme.typography.headlineSmall)
                Hint("Choose or create a folder, for example \"Any Goal Data\". Your vault stays there even if you uninstall.")
                ChoiceRow(listOf("Standard", "Encrypted"), if (encrypted) 1 else 0, { encrypted = it == 1 })
                if (encrypted) {
                    Hint("Remember this passphrase. It is never stored. If you forget it, nobody can open your data.")
                    Field("Passphrase (8+ characters)", pass, "pass", password = true) { pass = it }
                    Field("Repeat passphrase", pass2, "pass2", password = true) { pass2 = it }
                    if (pass.isNotEmpty() && !passOk) Hint("At least 8 characters, and both must match.")
                }
                BigButton(if (folder == null) "Choose folder" else "Folder chosen. Tap to change", primary = folder == null) { pickFolder.launch(null) }
                SwitchRow("Skip for now. My data will be lost if I uninstall.", skipFolder) { skipFolder = it }
            }
        }

        if (step > 0) {
            val last = step == 3
            val canNext = when (step) {
                1 -> title.isNotBlank()
                3 -> storageOk
                else -> true
            }
            BigButton(if (last) "Finish" else "Next", primary = true, enabled = canNext) {
                if (!last) {
                    step += 1
                } else {
                    if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
                    onFinish(
                        OnboardingData(goalTitle = title, why = why, days = days, settings = settings),
                        folder?.let { Uri.parse(it) },
                        if (encrypted) pass else null,
                    )
                }
            }
            BigButton("Back") { step -= 1 }
        }
    }
}
