package app.anygoal

import app.anygoal.engine.Decisions
import app.anygoal.model.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

val UTC: ZoneOffset = ZoneOffset.UTC

fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
    LocalDateTime.of(y, mo, d, h, mi).toInstant(ZoneOffset.UTC).toEpochMilli()

/** Saturday 5 Dec 2026, 12:00 UTC. */
val NOW: Long = at(2026, 12, 5, 12, 0)
const val TODAY = "2026-12-05"

/** One goal (1 Dec to 30 Dec) with three tasks today: morning, afternoon, evening. */
fun fullVault(): Vault {
    var v = Decisions.fromOnboarding(OnboardingData("Learn calculus", "For the exam", 30, UserSettings()), NOW, LocalDate.of(2026, 12, 1))
    val g = v.goals[0].id
    v = Decisions.addTask(v, NOW, g, "Read chapter 1", TODAY, Slot.MORNING)
    v = Decisions.addTask(v, NOW, g, "Solve 10 problems", TODAY, Slot.AFTERNOON)
    v = Decisions.addTask(v, NOW, g, "Review notes", TODAY, Slot.EVENING)
    return v
}

fun Vault.taskByTitle(title: String): Task = tasks.first { it.title == title }
