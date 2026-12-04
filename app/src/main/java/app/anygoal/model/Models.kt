package app.anygoal.model

import kotlinx.serialization.Serializable
import java.util.UUID

const val SCHEMA_VERSION = 1
const val VAULT_FORMAT = "anygoal-vault"

fun newId(): String = UUID.randomUUID().toString()

@Serializable enum class ActionStatus { ACTIVE, DONE, DROPPED }

@Serializable
enum class Decision { START, DONE, SMALLER, PLAN, SCHEDULE, REST, NOT_TODAY, DISMISS, PAUSE, RESUME, NOTE, STOP, EMERGENCY }

@Serializable
enum class PromptType {
    ONBOARDING, OBJECTIVE_PAUSED, RESTING, DEFINE_MILESTONE, DEFINE_OUTCOME, DEFINE_ACTION,
    AFTER_COMPLETION, STUCK_ACTION, RE_ENGAGE, SMALLEST_STEP, TIME_CHECK, RISK_CHECK
}

@Serializable
data class Objective(
    val id: String = newId(), val title: String, val why: String = "", val targetDate: String? = null,
    val paused: Boolean = false, val createdAt: Long, val updatedAt: Long,
)

@Serializable
data class Milestone(
    val id: String = newId(), val title: String, val done: Boolean = false, val createdAt: Long, val updatedAt: Long,
)

@Serializable
data class WeeklyOutcome(
    val id: String = newId(), val milestoneId: String, val title: String, val done: Boolean = false,
    val createdAt: Long, val updatedAt: Long,
)

@Serializable
data class NextAction(
    val id: String = newId(), val outcomeId: String, val title: String, val minutes: Int = 15,
    val status: ActionStatus = ActionStatus.ACTIVE, val postponeCount: Int = 0, val scheduledFor: Long? = null,
    val createdAt: Long, val updatedAt: Long, val completedAt: Long? = null,
)

@Serializable
data class CheckIn(
    val id: String = newId(), val at: Long, val decision: Decision, val actionId: String? = null, val note: String? = null,
)

@Serializable
data class PromptEvent(
    val id: String = newId(), val at: Long, val type: PromptType, val trigger: String, val decision: Decision? = null,
)

@Serializable
data class UserSettings(
    val triggerFirstOpen: Boolean = true,
    val triggerEveryN: Boolean = false,
    val everyNHours: Int = 4,
    val triggerFocus: Boolean = false,
    val focusMinutes: Int = 9 * 60,
    val triggerEvening: Boolean = false,
    val eveningMinutes: Int = 20 * 60,
    val manualOnly: Boolean = false,
    val quietEnabled: Boolean = true,
    val quietStartMin: Int = 22 * 60,
    val quietEndMin: Int = 7 * 60,
    val restCooldownHours: Int = 24,
    val bypassCooldownMinutes: Int = 30,
    /** Apps usable during a focus session (Phone is always allowed and not stored here). Max 7. */
    val allowedApps: List<String> = emptyList(),
)

/** Small runtime state used by the "should I show the Intent Screen now?" rules. */
@Serializable
data class ShowState(
    val lastShownAt: Long = 0,
    val lastFirstOpenDate: String = "",
    val lastEveningDate: String = "",
    val restUntil: Long = 0,
    val bypassUntil: Long = 0,
    val skipUntil: Long = 0,
)

@Serializable
data class VaultMetadata(
    val schemaVersion: Int = SCHEMA_VERSION, val vaultId: String = newId(),
    val createdAt: Long, val updatedAt: Long, val appVersion: String = "0.1.0", val storageMode: String = "standard",
)

@Serializable
data class Vault(
    val meta: VaultMetadata,
    val objective: Objective? = null,
    val milestones: List<Milestone> = emptyList(),
    val outcomes: List<WeeklyOutcome> = emptyList(),
    val actions: List<NextAction> = emptyList(),
    val checkIns: List<CheckIn> = emptyList(),
    val promptEvents: List<PromptEvent> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val state: ShowState = ShowState(),
) {
    companion object {
        fun empty(now: Long) = Vault(VaultMetadata(createdAt = now, updatedAt = now))
    }
}

/** Only schedule flags and times (no goal text). Kept in app-private storage so reminders work offline. */
@Serializable
data class Mirror(
    val settings: UserSettings,
    val state: ShowState,
    val scheduledAt: Long? = null,
    val paused: Boolean = false,
    val lastReminderAt: Long = 0,
)

data class OnboardingData(
    val objective: String, val why: String, val targetDate: String?,
    val milestone: String, val outcome: String, val action: String, val minutes: Int,
    val settings: UserSettings,
)

fun Vault.currentMilestone(): Milestone? = milestones.firstOrNull { !it.done }

fun Vault.currentOutcome(): WeeklyOutcome? {
    val m = currentMilestone() ?: return null
    return outcomes.firstOrNull { it.milestoneId == m.id && !it.done }
}

fun Vault.currentAction(): NextAction? {
    val o = currentOutcome() ?: return null
    return actions.firstOrNull { it.outcomeId == o.id && it.status == ActionStatus.ACTIVE }
}
