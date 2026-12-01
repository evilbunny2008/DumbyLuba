package fr.luba.poc.manual

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.ble.RobotUi
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.components.LubaDialog
import fr.luba.poc.ui.components.NoteTone
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.components.StatusNote

/**
 * Joystick refused or stopped by a fault ([RobotUi.manualError]): pop-up over the manual control pages until
 * acknowledged. The status note under the joysticks was out of sight unless the page was scrolled (2026-12-01).
 */
@Composable
fun ManualErrorDialog(robot: RobotBle, state: RobotUi) {
    val error = state.manualError ?: return
    LubaDialog(onDismissRequest = robot::acknowledgeManualError, title = tr("Manual control stopped", "Pilotage manuel arrêté"),
        content = { StatusNote(error, tone = NoteTone.DANGER) },
        footer = { PrimaryPillButton(tr("OK", "OK"), robot::acknowledgeManualError, Modifier.fillMaxWidth()) })
}
