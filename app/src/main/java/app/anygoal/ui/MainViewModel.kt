package app.anygoal.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.anygoal.data.*
import app.anygoal.engine.*
import app.anygoal.focus.FocusController
import app.anygoal.focus.FocusPermissions
import app.anygoal.focus.LockRules
import app.anygoal.focus.LockStore
import app.anygoal.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

enum class Phase { LOADING, ONBOARDING, LOCKED, RECOVER, READY }
enum class Screen { INTENT, GRID, MAIN }

sealed interface Pending {
    data class Restore(val uri: Uri) : Pending
    data class Import(val uri: Uri) : Pending
}

data class UiState(
    val phase: Phase = Phase.LOADING,
    val vault: Vault? = null,
    val screen: Screen = Screen.MAIN,
    val tab: Int = 0,
    val prompt: Prompt? = null,
    val isHome: Boolean = false,
    val message: String? = null,
    val recoverMessage: String? = null,
    val busy: Boolean = false,
    val folderName: String? = null,
    val encrypted: Boolean = false,
    val pending: Pending? = null,
    val lock: Int = 0,
    val lockEndsAt: Long = 0,
    val emergency: Boolean = false,
    val permDialog: Boolean = false,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = VaultRepository(app)
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private data class Launch(val home: Boolean, val manual: Boolean, val emergency: Boolean)

    private var launch: Launch? = null
    private fun now() = System.currentTimeMillis()

    init {
        load()
    }

    private fun friendly(e: Throwable): String = when (e) {
        is StorageException -> e.message ?: "Storage problem."
        is VaultCodec.VaultException -> e.message ?: "The vault file is not valid."
        else -> "Something went wrong. Please try again."
    }

    private fun msg(text: String) = _ui.update { it.copy(message = text, busy = false) }
    fun clearMessage() = _ui.update { it.copy(message = null) }

    private fun load() {
        viewModelScope.launch {
            when (val r = repo.load()) {
                LoadResult.Empty -> _ui.update { it.copy(phase = Phase.ONBOARDING) }
                is LoadResult.Loaded -> ready(r.vault)
                LoadResult.NeedsPassphrase -> _ui.update { it.copy(phase = Phase.LOCKED) }
                is LoadResult.Failed -> _ui.update { it.copy(phase = Phase.RECOVER, recoverMessage = r.message) }
            }
        }
    }

    private suspend fun ready(v: Vault) {
        val label = withContext(Dispatchers.IO) { repo.folderLabel() }
        _ui.update {
            it.copy(phase = Phase.READY, vault = v, folderName = label, encrypted = repo.encrypted, pending = null, busy = false, recoverMessage = null)
        }
        applyLaunch()
    }

    // ---- launch handling (Home button, notification, or app icon) ----

    fun onLaunch(home: Boolean, manual: Boolean, emergency: Boolean = false) {
        launch = Launch(home, manual, emergency)
        if (_ui.value.phase == Phase.READY) applyLaunch()
    }

    private fun applyLaunch() {
        val l = launch ?: return
        val st = _ui.value
        val v = st.vault ?: return
        if (st.phase != Phase.READY) return
        launch = null
        val n = now()
        val app = getApplication<Application>()
        val phase = LockStore.phase(app, n)
        if (phase > 0) {
            // A session is in force: always come back to the session screen.
            _ui.update {
                it.copy(
                    screen = Screen.INTENT, lock = phase, lockEndsAt = LockStore.endsAt(app),
                    isHome = l.home || it.isHome, prompt = it.prompt ?: PromptEngine.select(v, n),
                    emergency = it.emergency || l.emergency,
                )
            }
            return
        }
        when {
            l.manual -> showIntent("manual", null, l.home)
            l.home -> {
                if (v.objective?.paused == true) {
                    _ui.update { it.copy(screen = Screen.GRID, isHome = true) }
                    return
                }
                val d = ShowPolicy.shouldShow(v.settings, v.state, n)
                if (d.show) showIntent(d.reason.name, d.reason, true)
                else _ui.update { it.copy(screen = Screen.GRID, isHome = true) }
            }
            else -> _ui.update { it.copy(screen = Screen.MAIN, isHome = false) }
        }
    }

    private fun showIntent(trigger: String, reason: ShowReason?, home: Boolean) {
        val v = _ui.value.vault ?: return
        val n = now()
        val p = PromptEngine.select(v, n)
        val nv = Decisions.markShown(Decisions.recordPrompt(v, p, n, trigger), n, reason)
        // A task is waiting: lock the screen until it is done (or an emergency exit).
        val gate = v.currentAction() != null && p.type != PromptType.RESTING && p.type != PromptType.OBJECTIVE_PAUSED
        if (gate) FocusController.begin(getApplication<Application>())
        _ui.update {
            it.copy(
                vault = nv, prompt = p, screen = Screen.INTENT, isHome = home,
                lock = if (gate) LockRules.GATE else 0, lockEndsAt = 0,
            )
        }
        persist(nv)
    }

    fun manualCheckIn() = showIntent("manual", null, _ui.value.isHome)
    fun closeIntent() = _ui.update { it.copy(screen = if (it.isHome) Screen.GRID else Screen.MAIN) }
    fun openGrid() = _ui.update { it.copy(screen = Screen.GRID) }
    fun openMain() = _ui.update { it.copy(screen = Screen.MAIN) }
    fun goPlan() = _ui.update { it.copy(screen = Screen.MAIN, tab = 1) }
    fun setTab(i: Int) = _ui.update { it.copy(tab = i) }

    // ---- changing data ----

    private fun persist(v: Vault) {
        viewModelScope.launch {
            try {
                repo.save(v)
            } catch (e: Exception) {
                msg("Could not save: ${friendly(e)}")
            }
        }
    }

    fun change(refresh: Boolean = false, t: (Vault, Long) -> Vault) {
        val cur = _ui.value.vault ?: return
        val n = now()
        val nv = t(cur, n)
        _ui.update { it.copy(vault = nv, prompt = if (refresh) PromptEngine.select(nv, n) else it.prompt) }
        persist(nv)
    }

    fun updateSettings(t: (UserSettings) -> UserSettings) = change { v, _ -> v.copy(settings = t(v.settings)) }

    fun setSkipToday(on: Boolean) = change { v, n ->
        val end = Instant.ofEpochMilli(n).atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        v.copy(state = v.state.copy(skipUntil = if (on) end else 0L))
    }

    fun intentDismiss() {
        change { v, n -> Decisions.dismiss(v, n) }
        closeIntent()
    }

    // ---- focus sessions ----

    fun startSession() {
        val a = _ui.value.vault?.currentAction() ?: return
        if (!FocusPermissions.canEnforce(getApplication<Application>())) {
            _ui.update { it.copy(permDialog = true) }
            return
        }
        beginRun(a.minutes)
    }

    fun startWithoutLock() {
        val a = _ui.value.vault?.currentAction() ?: return
        beginRun(a.minutes)
    }

    private fun beginRun(minutes: Int) {
        val app = getApplication<Application>()
        change { v, n -> Decisions.start(v, n) }
        FocusController.run(app, minutes)
        _ui.update { it.copy(lock = LockRules.RUNNING, lockEndsAt = LockStore.endsAt(app), permDialog = false) }
    }

    fun closePermDialog() = _ui.update { it.copy(permDialog = false) }

    fun finishSession() {
        FocusController.end(getApplication<Application>())
        change(true) { v, n -> Decisions.complete(v, n) }
        _ui.update { it.copy(lock = 0, lockEndsAt = 0) }
    }

    fun extendSession() {
        val app = getApplication<Application>()
        FocusController.extend(app, 10)
        _ui.update { it.copy(lockEndsAt = LockStore.endsAt(app)) }
    }

    fun requestEmergency() = _ui.update { it.copy(emergency = true) }
    fun cancelEmergency() = _ui.update { it.copy(emergency = false) }

    fun confirmEmergency() {
        FocusController.end(getApplication<Application>())
        change { v, n -> Decisions.emergencyExit(v, n) }
        _ui.update { it.copy(lock = 0, lockEndsAt = 0, emergency = false) }
        closeIntent()
    }

    /** Safety net: if a lock ended by itself (time cap), release the screen. */
    fun refreshLock() {
        if (_ui.value.lock > 0 && LockStore.phase(getApplication<Application>()) == 0) {
            _ui.update { it.copy(lock = 0, lockEndsAt = 0, emergency = false) }
            closeIntent()
        }
    }

    fun pauseObjective() {
        change { v, n -> Decisions.pause(v, n) }
        closeIntent()
    }

    // ---- setup, restore, unlock ----

    fun finishOnboarding(d: OnboardingData, folder: Uri?, pass: String?) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            try {
                val v = Decisions.fromOnboarding(d, now())
                repo.create(v, folder, pass?.toCharArray())
                launch = null
                val label = withContext(Dispatchers.IO) { repo.folderLabel() }
                _ui.update {
                    it.copy(phase = Phase.READY, vault = v, screen = Screen.MAIN, tab = 0, folderName = label, encrypted = repo.encrypted, busy = false)
                }
            } catch (e: Exception) {
                msg(friendly(e))
            }
        }
    }

    fun restore(uri: Uri, pass: String?) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, pending = null) }
            when (val r = repo.restoreFrom(uri, pass?.toCharArray())) {
                is Restore.Ok -> {
                    launch = null
                    ready(r.vault)
                    _ui.update { it.copy(screen = Screen.MAIN, tab = 0, message = "Your data was restored.") }
                }
                Restore.NeedsPassphrase -> _ui.update { it.copy(busy = false, pending = Pending.Restore(uri)) }
                is Restore.Error -> msg(r.message)
            }
        }
    }

    fun unlock(pass: String) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            when (val r = repo.unlock(pass.toCharArray())) {
                is Restore.Ok -> ready(r.vault)
                is Restore.Error -> msg(r.message)
                Restore.NeedsPassphrase -> msg("A passphrase is required.")
            }
        }
    }

    fun startOver() {
        viewModelScope.launch {
            repo.forget()
            _ui.value = UiState(phase = Phase.ONBOARDING)
        }
    }

    // ---- data and privacy ----

    fun exportBackup() {
        viewModelScope.launch {
            val v = _ui.value.vault ?: return@launch
            try {
                msg("Saved ${repo.exportBackup(v)} in your folder.")
            } catch (e: Exception) {
                msg(friendly(e))
            }
        }
    }

    fun importFile(uri: Uri, pass: String?) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, pending = null) }
            when (val r = repo.importFile(uri, pass?.toCharArray())) {
                is Restore.Ok -> {
                    _ui.update { it.copy(vault = r.vault, prompt = null, busy = false, message = "Backup imported.") }
                    persist(r.vault)
                }
                Restore.NeedsPassphrase -> _ui.update { it.copy(busy = false, pending = Pending.Import(uri)) }
                is Restore.Error -> msg(r.message)
            }
        }
    }

    fun cancelPending() = _ui.update { it.copy(pending = null) }

    fun changeFolder(uri: Uri) {
        viewModelScope.launch {
            val v = _ui.value.vault ?: return@launch
            try {
                repo.changeFolder(v, uri)
                val label = withContext(Dispatchers.IO) { repo.folderLabel() }
                _ui.update { it.copy(folderName = label, message = "Folder updated. Your data was saved there.") }
            } catch (e: Exception) {
                msg(friendly(e))
            }
        }
    }

    fun deleteVault() {
        viewModelScope.launch {
            repo.deleteAll()
            _ui.value = UiState(phase = Phase.ONBOARDING, message = "Your vault was deleted.")
        }
    }
}
