package app.anygoal.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.anygoal.focus.AllowList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Choose up to 7 apps that stay usable during a focus session. Phone is always allowed. */
@Composable
fun AppPicker(selected: List<String>, onChange: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    val apps by produceState(emptyList<AppEntry>()) { value = withContext(Dispatchers.IO) { Apps.launchable(ctx, excludePhone = true) } }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Hint("Phone is always allowed. Pick up to ${AllowList.MAX_CHOSEN} more, for example an AI app, Files, or a music or video player. (${selected.size}/${AllowList.MAX_CHOSEN})")
        apps.forEach { a ->
            val on = a.pkg in selected
            val canToggle = on || AllowList.canAdd(selected)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                    value = on, enabled = canToggle, role = Role.Checkbox,
                    onValueChange = { checked -> onChange(if (checked) selected + a.pkg else selected - a.pkg) },
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (a.icon != null) Image(bitmap = a.icon, contentDescription = null, modifier = Modifier.size(32.dp)) else Spacer(Modifier.size(32.dp))
                Text(a.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Checkbox(checked = on, onCheckedChange = null, enabled = canToggle)
            }
        }
    }
}
