package fr.luba.poc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.luba.poc.ble.MowPathRunUi
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.AddedMowPath
import fr.luba.poc.ui.theme.MammotionColors

/** Start of an exact mowing path (Mowing zones panel, [fr.luba.poc.map.ExactPathChoice]), set by the robot screen ([fr.luba.poc.RobotScreen]). */
object MowPathActions {
    var run: ((AddedMowPath) -> Unit)? = null
}

/**
 * Exact mowing path being driven, over any screen: name, status, Stop. After the run, the outcome stays until dismissed.
 */
@Composable
fun MowPathRunCard(run: MowPathRunUi, onStop: () -> Unit, modifier: Modifier = Modifier) {
    var dismissed by remember(run.pathId, run.running) { mutableStateOf(false) }
    if (run.pathId == null || run.status.isBlank() || dismissed) return
    val colors = MammotionColors
    Surface(shape = MaterialTheme.shapes.large, color = colors.Surface, shadowElevation = 6.dp, modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(tr("Mowing path ${run.name}", "Chemin de tonte ${run.name}"), style = MaterialTheme.typography.titleSmall)
                Text(run.status, style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary, maxLines = 2)
            }
            if (run.running) TextButton(onClick = onStop) { Text(tr("Stop", "Arrêter"), color = colors.Danger) }
            else TextButton(onClick = { dismissed = true }) { Text(tr("OK", "OK")) }
        }
    }
}
