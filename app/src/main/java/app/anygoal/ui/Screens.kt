package app.anygoal.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.anygoal.data.takeTree

@Composable
fun LockedScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    var pass by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) { takeTree(ctx, uri); vm.restore(uri, null) }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Any Goal is locked", style = MaterialTheme.typography.headlineMedium)
        Hint("Your vault is encrypted. Enter your passphrase to open it. It is never stored on this phone.")
        Field("Passphrase", pass, "pass", password = true) { pass = it }
        BigButton("Unlock", primary = true, enabled = pass.isNotEmpty()) { vm.unlock(pass) }
        BigButton("Use a different folder") { pick.launch(null) }
    }
}

@Composable
fun RecoverScreen(message: String?, vm: MainViewModel) {
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) { takeTree(ctx, uri); vm.restore(uri, null) }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("We could not open your data", style = MaterialTheme.typography.headlineMedium)
        Text(message ?: "Something went wrong.", style = MaterialTheme.typography.bodyLarge)
        Hint("This often happens after a reinstall: Android removes the old folder permission. Choose your data folder again.")
        BigButton("Choose the folder again", primary = true) { pick.launch(null) }
        BigButton("Set up again from the start") { vm.startOver() }
        Hint("Setting up again does not delete files in your folder.")
    }
}
