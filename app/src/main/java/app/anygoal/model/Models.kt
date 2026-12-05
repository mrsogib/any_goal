package app.anygoal.model

import kotlinx.serialization.Serializable
import java.util.UUID

const val SCHEMA_VERSION = 2
const val VAULT_FORMAT = "anygoal-vault"
const val MAX_PLAN_DAYS = 183 // about 6 months

fun newId(): String = UUID.randomUUID().toString()

/** Time of day for a task. You plan tasks in MORNING, AFTERNOON and EVENING; the other three are gaps used for overdue tasks. */
@Serializable
enum class Slot { MORNING, MIDDAY, AFTERNOON, LATE_AFTERNOON, EVENING, NIGHT }

@Serializable enum class TaskStatus { PENDING, STARTED, DONE }

@Serializable enum class Decision { START, DONE, LATER, MOVED, EMERGENCY }

@Serializable
data class Goal(
    val id: String = newId(), val title: String, val why: String = "",
    val startDate: String, val days: Int, val createdAt: Long, val updatedAt: Long,
    /** Priority among active goals: 0 is the top. Ignored once the goal is finished. */
    val rank: Int = 0,
    /** Set when you finish the goal. Finished goals are kept as achievements and have no priority. */
    val finishedAt: Long? = null,
)

@Serializable
data class Task(
    val id: String = newId(), val goalId: String, val title: String,
    val date: String, val slot: Slot, val status: TaskStatus = TaskStatus.PENDING,
    val originalDate: String, val laterCount: Int = 0, val snoozeUntil: Long = 0,
    val rescheduled: Boolean = false, val createdAt: Long, val updatedAt: Long, val doneAt: Long? = null,
)

@Serializable
data class CheckIn(val id: String = newId(), val at: Long, val decision: Decision, val taskId: String? = null, val note: String? = null)

@Serializable
data class UserSettings(
    val morningMin: Int = 8 * 60,
    val afternoonMin: Int = 14 * 60,
    val eveningMin: Int = 19 * 60,
    val quietEnabled: Boolean = true,
    val quietStartMin: Int = 23 * 60,
    val quietEndMin: Int = 6 * 60,
    val repeatMinutes: Int = 10,
    val laterMinutes: Int = 30,
    val maxLater: Int = 2,
    val unlockWatcher: Boolean = true,
    val lockMinutes: Int = 60,
    /** Apps usable during a task session (Phone is always allowed and not stored here). Max 7. */
    val allowedApps: List<String> = emptyList(),
)

@Serializable
data class ShowState(val lastShownAt: Long = 0, val bypassUntil: Long = 0)

@Serializable
data class VaultMetadata(
    val schemaVersion: Int = SCHEMA_VERSION, val vaultId: String = newId(),
    val createdAt: Long, val updatedAt: Long, val appVersion: String = "0.2.0", val storageMode: String = "standard",
)

@Serializable
data class Vault(
    val meta: VaultMetadata,
    val goals: List<Goal> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val checkIns: List<CheckIn> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val state: ShowState = ShowState(),
) {
    companion object {
        fun empty(now: Long) = Vault(VaultMetadata(createdAt = now, updatedAt = now))
    }
}

/** Schedule-only copy kept in app-private storage for reminders. It never contains goal or task text. */
@Serializable
data class MirrorTask(val id: String, val date: String, val slot: Slot, val snoozeUntil: Long = 0, val started: Boolean = false)

@Serializable
data class Mirror(
    val settings: UserSettings,
    val state: ShowState,
    val tasks: List<MirrorTask> = emptyList(),
    val lastReminderAt: Long = 0,
)

data class OnboardingData(val goalTitle: String, val why: String, val days: Int, val settings: UserSettings)

/** Goals still in progress, in priority order (top first). */
fun Vault.activeGoals(): List<Goal> =
    goals.filter { it.finishedAt == null }.sortedWith(compareBy({ it.rank }, { it.createdAt }))

/** Finished goals (achievements), newest first. */
fun Vault.finishedGoals(): List<Goal> =
    goals.filter { it.finishedAt != null }.sortedByDescending { it.finishedAt }
