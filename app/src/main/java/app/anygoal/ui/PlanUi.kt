package app.anygoal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.anygoal.engine.DayState
import app.anygoal.engine.Decisions
import app.anygoal.engine.Planner
import app.anygoal.engine.Slots
import app.anygoal.model.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** "My Goals": calendar, goals with progress bars, and the screens to build each plan. */
@Composable
fun PlanTab(v: Vault, vm: MainViewModel) {
    var goalId by rememberSaveable { mutableStateOf<String?>(null) }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = goalId != null || day != null || adding) {
        if (day != null) day = null else if (adding) adding = false else goalId = null
    }
    val d = day
    val g = v.goals.firstOrNull { it.id == goalId }
    when {
        d != null -> DayScreen(v, vm, d) { day = null }
        adding -> NewGoalScreen(v, vm) { adding = false }
        g != null -> GoalScreen(v, vm, g) { goalId = null }
        else -> PlanHome(v, vm, onDay = { day = it.toString() }, onGoal = { goalId = it }, onAdd = { adding = true })
    }
}

private fun goalDayText(g: Goal, today: LocalDate): String {
    val start = LocalDate.parse(g.startDate)
    val end = Planner.goalEnd(g)
    return when {
        today.isBefore(start) -> "Starts $start"
        today.isAfter(end) -> "Plan ended $end"
        else -> "Day ${ChronoUnit.DAYS.between(start, today) + 1} of ${g.days}"
    }
}

@Composable
private fun PlanHome(v: Vault, vm: MainViewModel, onDay: (LocalDate) -> Unit, onGoal: (String) -> Unit, onAdd: () -> Unit) {
    var ym by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val today = Planner.dateOf(System.currentTimeMillis())
    val active = v.activeGoals()
    val finished = v.finishedGoals()
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy") }
    TabColumn {
        MonthCalendar(v, YearMonth.parse(ym), today, { ym = YearMonth.parse(ym).minusMonths(1).toString() }, { ym = YearMonth.parse(ym).plusMonths(1).toString() }, onDay)
        Hint("Tap a day to see or add tasks. Green = done, hollow = coming up, amber = overdue.")
        SectionTitle("Goals in priority order")
        if (active.isEmpty()) Hint("No active goals. Add one below.")
        active.forEachIndexed { i, g ->
            Card(Modifier.fillMaxWidth().clickable { onGoal(g.id) }) {
                Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("#${i + 1}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(g.title, style = MaterialTheme.typography.titleMedium)
                        Text(goalDayText(g, today), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        GoalProgress(v, g)
                    }
                    Column {
                        TextButton(onClick = { vm.change { x, _ -> Decisions.moveGoal(x, g.id, i - 1) } }, enabled = i > 0, modifier = Modifier.heightIn(min = 48.dp)) { Text("↑") }
                        TextButton(onClick = { vm.change { x, _ -> Decisions.moveGoal(x, g.id, i + 1) } }, enabled = i < active.size - 1, modifier = Modifier.heightIn(min = 48.dp)) { Text("↓") }
                    }
                }
            }
        }
        BigButton("Add a goal", primary = true, onClick = onAdd)
        if (finished.isNotEmpty()) {
            Collapsible("Achievements (${finished.size})") {
                finished.forEach { g ->
                    val (done, total) = Planner.progress(v, g.id)
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("★  ${g.title}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Finished ${Planner.dateOf(g.finishedAt ?: 0L).format(fmt)}  ·  $done of $total tasks done",
                                style = MaterialTheme.typography.labelMedium,
                            )
                            TextButton(onClick = { vm.change { x, n -> Decisions.reopenGoal(x, n, g.id) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reopen this goal") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthCalendar(
    v: Vault, ym: YearMonth, today: LocalDate,
    onPrev: () -> Unit, onNext: () -> Unit, onDay: (LocalDate) -> Unit,
) {
    val first = ym.atDay(1)
    val offset = first.dayOfWeek.value - 1
    val len = ym.lengthOfMonth()
    val rows = (offset + len + 6) / 7
    val green = MaterialTheme.colorScheme.primary
    val amber = overdueColor()
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val todayBg = MaterialTheme.colorScheme.primaryContainer
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onPrev, modifier = Modifier.heightIn(min = 48.dp)) { Text("‹") }
            Text(
                ym.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
            )
            TextButton(onClick = onNext, modifier = Modifier.heightIn(min = 48.dp)) { Text("›") }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = grey)
            }
        }
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val dayNum = r * 7 + c - offset + 1
                    if (dayNum in 1..len) {
                        val date = ym.atDay(dayNum)
                        val st = Planner.dayState(v, date.toString(), today.toString())
                        Column(
                            Modifier.weight(1f).heightIn(min = 52.dp)
                                .background(if (date == today) todayBg else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { onDay(date) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text("$dayNum", style = MaterialTheme.typography.bodyMedium)
                            when (st) {
                                DayState.ALL_DONE -> Text("●", color = green, style = MaterialTheme.typography.labelSmall)
                                DayState.OPEN -> Text("○", color = grey, style = MaterialTheme.typography.labelSmall)
                                DayState.OVERDUE -> Text("●", color = amber, style = MaterialTheme.typography.labelSmall)
                                DayState.NONE -> Text(" ", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DayScreen(v: Vault, vm: MainViewModel, dateStr: String, onBack: () -> Unit) {
    val date = LocalDate.parse(dateStr)
    val today = Planner.dateOf(System.currentTimeMillis()).toString()
    var title by rememberSaveable { mutableStateOf("") }
    var goalIdx by rememberSaveable { mutableStateOf(0) }
    var slotIdx by rememberSaveable { mutableStateOf(0) }
    val tasks = Planner.tasksOn(v, dateStr)
    val goals = v.activeGoals()
    TabColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
            Text(date.format(DateTimeFormatter.ofPattern("EEEE, d MMM yyyy")), style = MaterialTheme.typography.titleMedium)
        }
        if (tasks.isEmpty()) Hint("No tasks on this day.")
        tasks.forEach { t ->
            TaskLine(
                v, t, today,
                onDone = { vm.change { x, n -> Decisions.finishTask(x, n, t.id) } },
                onRemove = { vm.change { x, _ -> Decisions.removeTask(x, t.id) } },
            )
        }
        SectionTitle("Add a task")
        if (goals.isEmpty()) {
            Hint("Add a goal first.")
        } else {
            Field("Task", title, "day_task") { title = it }
            if (goals.size > 1) {
                Hint("Which goal?")
                ChoiceRow(goals.map { it.title }, goalIdx.coerceIn(0, goals.size - 1), { goalIdx = it })
            }
            Hint("Time of day")
            ChoiceRow(Slots.PLANNABLE.map { Slots.label(it) }, slotIdx, { slotIdx = it })
            BigButton("Add task", primary = true, enabled = title.isNotBlank()) {
                val gid = goals[goalIdx.coerceIn(0, goals.size - 1)].id
                vm.change { x, n -> Decisions.addTask(x, n, gid, title, dateStr, Slots.PLANNABLE[slotIdx]) }
                title = ""
            }
        }
    }
}

@Composable
private fun NewGoalScreen(v: Vault, vm: MainViewModel, onBack: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(0) }
    var title by rememberSaveable { mutableStateOf("") }
    var why by rememberSaveable { mutableStateOf("") }
    var days by rememberSaveable { mutableStateOf(30) }
    var pos by rememberSaveable { mutableStateOf(Int.MAX_VALUE) }
    val active = v.activeGoals()
    val today = LocalDate.now().toString()
    TabColumn {
        TextButton(onClick = { if (step == 1) step = 0 else onBack() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
        if (step == 0) {
            Field("Goal", title, "new_goal", minLines = 2) { title = it }
            Field("Why it matters (optional)", why, "new_why", minLines = 2) { why = it }
            Text("How many days is the plan?", style = MaterialTheme.typography.titleMedium)
            ChoiceRow(PLAN_DAYS.map { "$it days" }, PLAN_DAYS.indexOf(days).coerceAtLeast(0), { days = PLAN_DAYS[it] })
            BigButton(if (active.isEmpty()) "Create goal" else "Next: set priority", primary = true, enabled = title.isNotBlank()) {
                if (active.isEmpty()) {
                    vm.change { x, n -> Decisions.addGoal(x, n, title, why, today, days, 0) }
                    onBack()
                } else {
                    pos = active.size
                    step = 1
                }
            }
        } else {
            val p = pos.coerceIn(0, active.size)
            Text("Where does this goal sit in your priorities?", style = MaterialTheme.typography.titleMedium)
            Hint("#1 is the most important. Use the arrows on the highlighted card to move it.")
            val items = active.map<Goal, String?> { it.title }.toMutableList()
            items.add(p, null)
            items.forEachIndexed { i, name ->
                if (name == null) {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("#${i + 1}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text("NEW", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(title, style = MaterialTheme.typography.titleMedium)
                            }
                            Column {
                                TextButton(onClick = { pos = p - 1 }, enabled = p > 0, modifier = Modifier.heightIn(min = 48.dp)) { Text("↑") }
                                TextButton(onClick = { pos = p + 1 }, enabled = p < active.size, modifier = Modifier.heightIn(min = 48.dp)) { Text("↓") }
                            }
                        }
                    }
                } else {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("#${i + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(name, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            BigButton("Create goal at #${p + 1}", primary = true) {
                vm.change { x, n -> Decisions.addGoal(x, n, title, why, today, days, p) }
                onBack()
            }
        }
    }
}

@Composable
private fun GoalScreen(v: Vault, vm: MainViewModel, g: Goal, onBack: () -> Unit) {
    var title by remember(g.id) { mutableStateOf(g.title) }
    var why by remember(g.id) { mutableStateOf(g.why) }
    var days by remember(g.id) { mutableStateOf(g.days) }
    var repeat by remember { mutableStateOf(false) }
    var split by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var finish by remember { mutableStateOf(false) }
    val opts = (PLAN_DAYS + days).distinct().sorted()
    val rank = v.activeGoals().indexOfFirst { it.id == g.id }
    val openTasks = v.tasks.count { it.goalId == g.id && it.status != TaskStatus.DONE }
    TabColumn {
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
        if (rank >= 0) Text("Priority #${rank + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Field("Goal", title, "goal_edit", minLines = 2) { title = it }
        Field("Why it matters", why, "goal_why_edit", minLines = 2) { why = it }
        Text("Plan length", style = MaterialTheme.typography.titleMedium)
        ChoiceRow(opts.map { "$it days" }, opts.indexOf(days), { days = opts[it] })
        BigButton("Save", primary = true, enabled = title.isNotBlank()) {
            vm.change { x, n -> Decisions.updateGoal(x, n, g.id, title, why, days) }
        }
        GoalProgress(v, g)
        SectionTitle("Build the plan")
        Hint("Add single tasks from the calendar: tap a day. Or use these shortcuts:")
        BigButton("Repeat a routine") { repeat = true }
        BigButton("Split the goal into steps") { split = true }
        SectionTitle("Done with this goal?")
        BigButton("Finish this goal") { finish = true }
        BigButton("Delete this goal") { delete = true }
    }
    if (finish) {
        AlertDialog(
            onDismissRequest = { finish = false },
            title = { Text("Finish this goal?") },
            text = {
                Text(
                    "It moves to Achievements and keeps all its tasks. It leaves the priority list, and the goals below it move up. " +
                        if (openTasks > 0) "Its $openTasks open tasks stop appearing and stop reminders." else "Every task is already done.",
                )
            },
            confirmButton = { TextButton(onClick = { finish = false; vm.change { x, n -> Decisions.finishGoal(x, n, g.id) }; onBack() }) { Text("Finish") } },
            dismissButton = { TextButton(onClick = { finish = false }) { Text("Not yet") } },
        )
    }
    if (repeat) RepeatDialog(v, vm, g) { repeat = false }
    if (split) SplitDialog(v, vm, g) { split = false }
    if (delete) {
        AlertDialog(
            onDismissRequest = { delete = false },
            title = { Text("Delete this goal?") },
            text = { Text("The goal and all its tasks are removed. This cannot be undone.") },
            confirmButton = { TextButton(onClick = { delete = false; vm.change { x, _ -> Decisions.deleteGoal(x, g.id) }; onBack() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { delete = false }) { Text("Cancel") } },
        )
    }
}

private fun planStart(g: Goal): LocalDate {
    val today = Planner.dateOf(System.currentTimeMillis())
    val start = LocalDate.parse(g.startDate)
    return if (start.isAfter(today)) start else today
}

@Composable
private fun RepeatDialog(v: Vault, vm: MainViewModel, g: Goal, onClose: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var slot by remember { mutableStateOf(0) }
    var countIdx by remember { mutableStateOf(0) }
    val counts = listOf(7, 14, 30, g.days)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Repeat a routine") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Task that repeats every day", title, "repeat_title") { title = it }
                ChoiceRow(Slots.PLANNABLE.map { Slots.label(it) }, slot, { slot = it })
                Hint("For how long?")
                ChoiceRow(listOf("7 days", "14 days", "30 days", "Whole plan"), countIdx, { countIdx = it })
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    var added = 0
                    vm.change { x, n ->
                        val (nv, c) = Decisions.repeatRoutine(x, n, g.id, title, Slots.PLANNABLE[slot], planStart(g), counts[countIdx])
                        added = c
                        nv
                    }
                    vm.say("Added $added tasks.")
                    onClose()
                },
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun SplitDialog(v: Vault, vm: MainViewModel, g: Goal, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var perDay by remember { mutableStateOf(0) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Split the goal into steps") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("One step per line", text, "split_steps", minLines = 5) { text = it }
                Hint("How many steps a day?")
                ChoiceRow(listOf("1 a day", "2 a day", "3 a day"), perDay, { perDay = it })
                Hint("Steps are placed in order, starting today, in the morning (then evening, then afternoon).")
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    var added = 0
                    vm.change { x, n ->
                        val (nv, c) = Decisions.splitSteps(x, n, g.id, text.lines(), planStart(g), perDay + 1)
                        added = c
                        nv
                    }
                    vm.say("Added $added tasks.")
                    onClose()
                },
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
