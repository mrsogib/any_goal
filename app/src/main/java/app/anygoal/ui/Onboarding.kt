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

@Composable
fun OnboardingScreen(
    onFinish: (OnboardingData, Uri?, String?) -> Unit,
    onRestore: (Uri) -> Unit,
) {
    val ctx = LocalContext.current
    var step by rememberSaveable { mutableStateOf(0) }
    var objective by rememberSaveable { mutableStateOf("") }
    var why by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf("") }
    var milestone by rememberSaveable { mutableStateOf("") }
    var outcome by rememberSaveable { mutableStateOf("") }
    var action by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf(15) }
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
                Text(
                    "A calm screen that keeps one long-term goal in front of you, and asks one useful question at a time.",
                    style = MaterialTheme.typography.titleMedium,
                )
                Hint("Everything stays on your phone, in a folder you choose. No internet access, no accounts, no tracking.")
                BigButton("Get started", primary = true) { step = 1 }
                BigButton("Restore existing data") { pickRestore.launch(null) }
                Hint("Reinstalling? Choose Restore, then pick the same folder you used before.")
            }
            1 -> {
                Text("Your long-term objective", style = MaterialTheme.typography.headlineSmall)
                Field("Long-term objective", objective, "objective", minLines = 2) { objective = it }
                Hint("Example: Build a UX portfolio strong enough to apply for product design roles.")
                Field("Why it matters (optional)", why, "why", minLines = 2) { why = it }
                Field("Target date (optional, YYYY-MM-DD)", target, "target") { target = it }
            }
            2 -> {
                Text("Where you are now", style = MaterialTheme.typography.headlineSmall)
                Field("Current milestone", milestone, "milestone") { milestone = it }
                Field("This week's outcome", outcome, "outcome") { outcome = it }
                Field("Next concrete action", action, "action") { action = it }
                Text("How long will the action take?", style = MaterialTheme.typography.titleMedium)
                MinutesRow(minutes) { minutes = it }
                Hint("You can leave these empty now. Any Goal will ask for them later, one at a time.")
            }
            3 -> {
                Text("When should Any Goal ask?", style = MaterialTheme.typography.headlineSmall)
                TriggerEditor(settings) { settings = it }
                QuietEditor(settings) { settings = it }
                Hint("Every screen has Continue and Emergency bypass, so you can always leave. You can edit all of this later.")
            }
            4 -> {
                Text("Where your data lives", style = MaterialTheme.typography.headlineSmall)
                Hint("Choose or create a folder, for example \"Any Goal Data\". Your vault file stays there even if you uninstall the app.")
                Text("Storage mode", style = MaterialTheme.typography.titleMedium)
                ChoiceRow(listOf("Standard (easy recovery)", "Encrypted (passphrase)"), if (encrypted) 1 else 0, { encrypted = it == 1 })
                if (encrypted) {
                    Hint("You must remember this passphrase. It is never stored. If you forget it, your data cannot be opened by anyone, including us.")
                    Field("Passphrase (8+ characters)", pass, "pass", password = true) { pass = it }
                    Field("Repeat passphrase", pass2, "pass2", password = true) { pass2 = it }
                    if (pass.isNotEmpty() && !passOk) Hint("The passphrase must be at least 8 characters and match.")
                }
                BigButton(if (folder == null) "Choose folder" else "Folder chosen. Tap to change", primary = folder == null) { pickFolder.launch(null) }
                SwitchRow("Skip for now. My data will be lost if I uninstall.", skipFolder) { skipFolder = it }
            }
            else -> {
                Text("Show it when you go Home", style = MaterialTheme.typography.headlineSmall)
                Text("To see Any Goal when you press Home, choose it as your default Home app in Android settings. You can open that setting from the Today tab.")
                Hint("Android does not let any app run on every unlock. Any Goal appears when the Home screen is shown, and you can always use Check in or the gentle reminders.")
                Hint("Nothing traps you: you can leave from every screen.")
            }
        }

        if (step > 0) {
            val last = step == 5
            val canNext = when (step) {
                1 -> objective.isNotBlank()
                4 -> storageOk
                else -> true
            }
            BigButton(if (last) "Finish" else "Next", primary = true, enabled = canNext) {
                if (!last) {
                    step += 1
                } else {
                    if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
                    onFinish(
                        OnboardingData(
                            objective = objective, why = why, targetDate = target.ifBlank { null },
                            milestone = milestone, outcome = outcome, action = action, minutes = minutes, settings = settings,
                        ),
                        folder?.let { Uri.parse(it) },
                        if (encrypted) pass else null,
                    )
                }
            }
            BigButton("Back") { step -= 1 }
        }
    }
}
