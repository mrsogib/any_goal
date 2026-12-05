package app.anygoal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@Composable
fun Root(vm: MainViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(ui.message) {
        ui.message?.let {
            snack.showSnackbar(it)
            vm.clearMessage()
        }
    }
    LaunchedEffect(ui.lock) {
        while (ui.lock > 0) {
            delay(5000)
            vm.refreshLock()
        }
    }
    val ready = ui.phase == Phase.READY
    // While a lock is in force, nothing but the task screen is shown.
    val screen = if (ready && ui.lock > 0) Screen.DUE else ui.screen

    BackHandler(enabled = ready && screen == Screen.DUE) { if (ui.lock == 0) vm.closeDue() }

    Scaffold(snackbarHost = { SnackbarHost(snack) }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).imePadding()) {
            when (ui.phase) {
                Phase.LOADING -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                Phase.ONBOARDING -> OnboardingScreen(
                    onFinish = { d, folder, pass -> vm.finishOnboarding(d, folder, pass) },
                    onRestore = { vm.restore(it, null) },
                )
                Phase.LOCKED -> LockedScreen(vm)
                Phase.RECOVER -> RecoverScreen(ui.recoverMessage, vm)
                Phase.READY -> when (screen) {
                    Screen.DUE -> DueScreen(ui, vm)
                    Screen.MAIN -> MainScreen(ui, vm)
                }
            }
            ui.pending?.let { p ->
                PassphraseDialog(
                    title = "This backup is encrypted",
                    onSubmit = { pass ->
                        when (p) {
                            is Pending.Restore -> vm.restore(p.uri, pass)
                            is Pending.Import -> vm.importFile(p.uri, pass)
                        }
                    },
                    onCancel = { vm.cancelPending() },
                )
            }
            if (ui.startTaskId != null) {
                StartLockDialog(
                    initialMinutes = ui.vault?.settings?.lockMinutes ?: 60,
                    onStart = { vm.confirmStart(it) },
                    onCancel = { vm.cancelStart() },
                )
            }
            if (ui.emergency && ui.lock > 0) EmergencyDialog(onConfirm = { vm.confirmEmergency() }, onCancel = { vm.cancelEmergency() })
            if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
}
