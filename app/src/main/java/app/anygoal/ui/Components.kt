package app.anygoal.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.anygoal.model.UserSettings

val MINUTES = listOf(5, 10, 15, 25, 45, 60)

@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val m = modifier.fillMaxWidth().heightIn(min = 56.dp)
    if (primary) {
        Button(onClick = onClick, modifier = m, enabled = enabled) { Text(text, style = MaterialTheme.typography.titleMedium) }
    } else {
        OutlinedButton(onClick = onClick, modifier = m, enabled = enabled) { Text(text, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
fun Field(
    label: String,
    value: String,
    tag: String,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    password: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        minLines = minLines,
        singleLine = password,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = modifier.fillMaxWidth().testTag(tag),
    )
}

@Composable
fun ChoiceRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label ->
            if (i == selected) {
                Button(onClick = { onSelect(i) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
            } else {
                OutlinedButton(onClick = { onSelect(i) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
            }
        }
    }
}

@Composable
fun MinutesRow(value: Int, onChange: (Int) -> Unit) {
    ChoiceRow(MINUTES.map { "$it min" }, MINUTES.indexOf(value), { onChange(MINUTES[it]) })
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
fun TimeButton(label: String, minutes: Int, onChange: (Int) -> Unit) {
    val ctx = LocalContext.current
    OutlinedButton(
        onClick = { TimePickerDialog(ctx, { _, h, m -> onChange(h * 60 + m) }, minutes / 60, minutes % 60, true).show() },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) { Text("$label: %02d:%02d".format(minutes / 60, minutes % 60)) }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun PassphraseDialog(title: String, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var p by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Field("Passphrase", p, "passphrase", password = true) { p = it } },
        confirmButton = { TextButton(onClick = { onSubmit(p) }, enabled = p.isNotEmpty()) { Text("Unlock") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
fun TriggerEditor(s: UserSettings, onChange: (UserSettings) -> Unit) {
    val auto = !s.manualOnly
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SwitchRow("First time I open the launcher each day", s.triggerFirstOpen && auto) {
            onChange(s.copy(triggerFirstOpen = it, manualOnly = false))
        }
        SwitchRow("Every few hours", s.triggerEveryN && auto) { onChange(s.copy(triggerEveryN = it, manualOnly = false)) }
        if (s.triggerEveryN && auto) {
            val hs = listOf(1, 2, 3, 4, 6, 8, 12)
            ChoiceRow(hs.map { "${it}h" }, hs.indexOf(s.everyNHours).coerceAtLeast(0), { onChange(s.copy(everyNHours = hs[it])) })
        }
        SwitchRow("Before my focus time", s.triggerFocus && auto) { onChange(s.copy(triggerFocus = it, manualOnly = false)) }
        if (s.triggerFocus && auto) TimeButton("Focus time", s.focusMinutes) { onChange(s.copy(focusMinutes = it)) }
        SwitchRow("Evening review", s.triggerEvening && auto) { onChange(s.copy(triggerEvening = it, manualOnly = false)) }
        if (s.triggerEvening && auto) TimeButton("Review time", s.eveningMinutes) { onChange(s.copy(eveningMinutes = it)) }
        SwitchRow("Manual only (no automatic prompts)", s.manualOnly) { onChange(s.copy(manualOnly = it)) }
    }
}

@Composable
fun QuietEditor(s: UserSettings, onChange: (UserSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SwitchRow("Quiet hours (no prompts)", s.quietEnabled) { onChange(s.copy(quietEnabled = it)) }
        if (s.quietEnabled) {
            TimeButton("Starts", s.quietStartMin) { onChange(s.copy(quietStartMin = it)) }
            TimeButton("Ends", s.quietEndMin) { onChange(s.copy(quietEndMin = it)) }
        }
    }
}
