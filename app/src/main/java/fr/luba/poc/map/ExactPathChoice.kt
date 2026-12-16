package fr.luba.poc.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.MowPathActions
import fr.luba.poc.ui.components.InfoNote
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.MammotionColors

/**
 * Exact mowing paths in the Mowing zones panel, beside whole zones and painting (user 2026-12-16: not under Correct the
 * map). Lists the recorded paths the map applies ([RobotMap.mowPaths]); Start closes the panel and runs the chosen one
 * ([MowPathActions.run]), followed on the run card with its Stop.
 */
@Composable
internal fun ExactPathChoice(map: RobotMap, enabled: Boolean, onStarted: () -> Unit) {
    val colors = MammotionColors
    val paths = map.mowPaths
    var chosenId by rememberSaveable { mutableStateOf<Long?>(null) }
    val chosen = paths.firstOrNull { it.id == chosenId } ?: paths.singleOrNull()
    if (paths.isEmpty()) {
        InfoNote(tr("No exact path recorded. Record one from Manual → Record by driving.",
            "Aucun trajet exact enregistré. Enregistrez-en un depuis Manuel → Enregistrer en pilotant."))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.Xs)) {
        paths.forEach { path ->
            val selected = path.id == chosen?.id
            Surface(onClick = { chosenId = path.id }, enabled = enabled, shape = MaterialTheme.shapes.medium,
                color = if (selected) colors.GreenSoft else colors.SurfaceMuted, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = Dimens.Md, vertical = Dimens.Sm), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                    Icon(if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, contentDescription = null,
                        modifier = Modifier.size(20.dp), tint = if (selected) colors.GreenDeep else colors.TextSecondary)
                    Text(path.name.ifBlank { path.label }, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Text("${MapCorrections.meters(path.lengthM)} m", style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary)
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        PrimaryPillButton(tr("Mow this path", "Tondre ce trajet"), {
            chosen?.let { path -> MowPathActions.run?.let { run -> onStarted(); run(path) } }
        }, enabled = enabled && chosen != null && MowPathActions.run != null)
    }
}
