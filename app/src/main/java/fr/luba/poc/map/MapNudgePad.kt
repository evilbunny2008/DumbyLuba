package fr.luba.poc.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.components.Segmented
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.MammotionColors

/**
 * Arrow buttons of the point editor: each tap moves the chosen point, or the side before or after it, [Nudge.STEP_M]
 * in the direction shown on screen (whatever the map's rotation). 2026-12-16, user: shift a wall or side 5 cm at a
 * time instead of dragging it. The side being moved is drawn thick on the map (Side 1 / Side 2: either side of the point).
 *
 * [onStep] receives the screen direction: (0, -1) up, (1, 0) right.
 */
@Composable
fun NudgePad(target: NudgeTarget, sides: Boolean, onTarget: (NudgeTarget) -> Unit, onStep: (Int, Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = MammotionColors
    Surface(shape = MaterialTheme.shapes.large, color = colors.Surface, shadowElevation = 6.dp, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = Dimens.Md, vertical = Dimens.Sm), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.Md)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.Xs)) {
                Text(tr("Move by ${(Nudge.STEP_M * 100).toInt()} cm", "Déplacer de ${(Nudge.STEP_M * 100).toInt()} cm"),
                    style = MaterialTheme.typography.labelLarge, color = colors.TextSecondary)
                if (sides) Segmented(listOf(NudgeTarget.SIDE_BEFORE to tr("Side 1", "Côté 1"), NudgeTarget.POINT to tr("Point", "Point"),
                    NudgeTarget.SIDE_AFTER to tr("Side 2", "Côté 2")), target, onTarget)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Arrow(Icons.Rounded.KeyboardArrowUp, tr("Up", "Haut")) { onStep(0, -1) }
                Row {
                    Arrow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, tr("Left", "Gauche")) { onStep(-1, 0) }
                    Spacer(Modifier.size(44.dp))
                    Arrow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Right", "Droite")) { onStep(1, 0) }
                }
                Arrow(Icons.Rounded.KeyboardArrowDown, tr("Down", "Bas")) { onStep(0, 1) }
            }
        }
    }
}

@Composable
private fun Arrow(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(44.dp)) { Icon(icon, contentDescription = label) }
}
