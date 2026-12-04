package app.anygoal

import app.anygoal.engine.Decisions
import app.anygoal.model.*
import java.time.LocalDateTime
import java.time.ZoneOffset

const val NOW = 1_800_000_000_000L
const val DAY = 86_400_000L
val UTC: ZoneOffset = ZoneOffset.UTC

fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
    LocalDateTime.of(y, mo, d, h, mi).toInstant(ZoneOffset.UTC).toEpochMilli()

fun onboarding(milestone: String = "Case study 1", outcome: String = "Finish research", action: String = "Write three findings") =
    OnboardingData("Build a UX portfolio", "Meaningful work", "2027-06-01", milestone, outcome, action, 15, UserSettings())

fun fullVault(now: Long = NOW): Vault = Decisions.fromOnboarding(onboarding(), now)
