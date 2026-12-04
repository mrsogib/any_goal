package app.anygoal.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Simple app grid, shown when Any Goal is the Home app and no session is running. */
@Composable
fun GridScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val apps by produceState(emptyList<AppEntry>()) { value = withContext(Dispatchers.IO) { Apps.launchable(ctx, excludePhone = false) } }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Check in", primary = true, modifier = Modifier.weight(1f)) { vm.manualCheckIn() }
            BigButton("Settings", modifier = Modifier.weight(1f)) { vm.openMain() }
        }
        LazyVerticalGrid(columns = GridCells.Fixed(4), modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(apps) { a ->
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable { Apps.launch(ctx, a.pkg) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (a.icon != null) Image(bitmap = a.icon, contentDescription = null, modifier = Modifier.size(48.dp))
                    Text(a.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
