package app.anygoal.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.anygoal.data.*
import app.anygoal.engine.Decisions
import app.anygoal.engine.Planner
import app.anygoal.focus.FocusController
import app.anygoal.focus.LockRules
import app.anygoal.focus.LockStore
import app.anygoal.model.*
import app.anygoal.notify.DueLauncher
import app.anygoal.notify.WatcherService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class Phase { LOADING, ONBOARDING, LOCKED, RECOVER, READY }
enum class Screen { DUE, MAIN }

sealed interface Pending {
    data class Restore(val uri: Uri) : Pending
    data class Import(val uri: Uri) : Pending
}

data class UiState(
    val phase: Phase = Phase.LOADING,
    val vault: Vault? = null,
    val screen: Screen = Screen.MAIN,
    val tab: Int = 0,
    val message: String? = null,
    val recoverMessage: String? = null,
    val busy: Boolean = false,
    val folderName: String? = null,
    val encrypted: Boolean = false,
    val pending: Pending? = null,
    val lock: Int = 0,
    val lockEndsAt: Long = 0,
    val emergency: Boolean = false,
    val startTaskId: String? = null,
    /** True when you opened the task screen yourself (Commit The Session) instead of a reminder. */
    val manualDue: Boolean = false,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = VaultRepository(app)
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private data class Launch(val due: Boolean, val emergency: Boolean)

    private var launch: Launch? = null
    private fun now() = System.currentTimeMillis()
    private fun ctx() = getApplication<Application>()

    init {
        load()
    }

    private fun friendly(e: Throwable): String = when (e) {
        is StorageException -> e.message ?: "Storage problem."
        is VaultCodec.VaultException -> e.message ?: "The vault file is not valid."
        else -> "Something went wrong. Please try again."
    }

    private fun msg(text: String) = _ui.update { it.copy(message = text, busy = false) }
    fun say(text: String) = msg(text)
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
        WatcherService.sync(ctx(), v.settings.unlockWatcher)
        applyLaunch()
    }

    // ---- launch handling (reminder, notification, or app icon) ----

    fun onLaunch(due: Boolean, emergency: Boolean = false) {
        launch = Launch(due, emergency)
        if (_ui.value.phase == Phase.READY) applyLaunch()
    }

    private fun applyLaunch() {
        val l = launch ?: return
        val st = _ui.value
        if (st.vault == null || st.phase != Phase.READY) return
        launch = null
        val phase = LockStore.phase(ctx(), now())
        if (phase > 0) {
            // A task session is in force: always come back to the task screen.
            _ui.update { it.copy(screen = Screen.DUE, lock = phase, lockEndsAt = LockStore.endsAt(ctx()), emergency = it.emergency || l.emergency) }
            return
        }
        if (l.due) showDue(false)
    }

    /** Full-screen task screen. [manual] = you pressed Commit The Session, so it lists everything left today. */
    fun showDue(manual: Boolean) {
        val v = _ui.value.vault ?: return
        val n = now()
        val list = if (manual) Planner.remainingToday(v, n) else Planner.dueNow(v, n)
        if (list.isEmpty()) {
            if (manual) msg("Nothing planned for the rest of today.")
            return
        }
        DueLauncher.clear(ctx())
        val gate = list.any { it.status == TaskStatus.PENDING }
        if (gate) FocusController.begin(ctx())
        val nv = Decisions.markShown(v, n)
        _ui.update { it.copy(vault = nv, screen = Screen.DUE, lock = if (gate) LockRules.GATE else 0, lockEndsAt = 0, manualDue = manual) }
        persist(nv)
    }

    fun closeDue() {
        FocusController.end(ctx())
        _ui.update { it.copy(screen = Screen.MAIN, lock = 0, lockEndsAt = 0, manualDue = false) }
    }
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

    fun change(t: (Vault, Long) -> Vault) {
        val cur = _ui.value.vault ?: return
        val nv = t(cur, now())
        _ui.update { it.copy(vault = nv) }
        persist(nv)
    }

    fun updateSettings(t: (UserSettings) -> UserSettings) {
        change { v, _ -> v.copy(settings = t(v.settings)) }
        _ui.value.vault?.let { WatcherService.sync(ctx(), it.settings.unlockWatcher) }
    }

    // ---- task session ----

    fun askStart(taskId: String) = _ui.update { it.copy(startTaskId = taskId) }
    fun cancelStart() = _ui.update { it.copy(startTaskId = null) }

    fun confirmStart(minutes: Int) {
        val id = _ui.value.startTaskId ?: return
        change { v, n -> Decisions.startTask(v, n, id).let { it.copy(settings = it.settings.copy(lockMinutes = minutes)) } }
        FocusController.run(ctx(), minutes)
        _ui.update { it.copy(startTaskId = null, lock = LockRules.RUNNING, lockEndsAt = LockStore.endsAt(ctx())) }
    }

    fun finishTask(id: String) {
        FocusController.end(ctx())
        change { v, n -> Decisions.finishTask(v, n, id) }
        afterAction()
    }

    fun laterTask(id: String) {
        val s = _ui.value.vault?.settings ?: return
        FocusController.end(ctx())
        change { v, n -> Decisions.later(v, n, id, s.laterMinutes, s.maxLater) }
        afterAction()
    }

    /** After Finish or Later: show what is left, or close the screen when nothing is due. */
    private fun afterAction() {
        val v = _ui.value.vault ?: return
        val n = now()
        val list = if (_ui.value.manualDue) Planner.remainingToday(v, n) else Planner.dueNow(v, n)
        when {
            list.isEmpty() -> {
                FocusController.end(ctx())
                _ui.update { it.copy(lock = 0, lockEndsAt = 0, screen = Screen.MAIN, manualDue = false, message = "Nothing due right now. Well done.") }
            }
            list.any { it.status == TaskStatus.PENDING } -> {
                FocusController.begin(ctx())
                _ui.update { it.copy(lock = LockRules.GATE, lockEndsAt = 0) }
            }
            else -> _ui.update { it.copy(lock = 0, lockEndsAt = 0) }
        }
    }

    fun requestEmergency() = _ui.update { it.copy(emergency = true) }
    fun cancelEmergency() = _ui.update { it.copy(emergency = false) }

    fun confirmEmergency() {
        FocusController.end(ctx())
        change { v, n -> Decisions.emergencyExit(v, n) }
        _ui.update { it.copy(lock = 0, lockEndsAt = 0, emergency = false, screen = Screen.MAIN, manualDue = false) }
    }

    /** Safety net: if a lock ended by itself (the time you chose, or the safety cap), release the screen. */
    fun refreshLock() {
        if (_ui.value.lock > 0 && LockStore.phase(ctx()) == 0) {
            _ui.update { it.copy(lock = 0, lockEndsAt = 0, emergency = false) }
        }
    }

    // ---- setup, restore, unlock ----

    fun finishOnboarding(d: OnboardingData, folder: Uri?, pass: String?) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            try {
                val v = Decisions.fromOnboarding(d, now(), LocalDate.now())
                repo.create(v, folder, pass?.toCharArray())
                launch = null
                val label = withContext(Dispatchers.IO) { repo.folderLabel() }
                _ui.update {
                    it.copy(phase = Phase.READY, vault = v, screen = Screen.MAIN, tab = 1, folderName = label, encrypted = repo.encrypted, busy = false)
                }
                WatcherService.sync(ctx(), v.settings.unlockWatcher)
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

    // ---- data and backups ----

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
                    _ui.update { it.copy(vault = r.vault, busy = false, message = "Backup imported.") }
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
