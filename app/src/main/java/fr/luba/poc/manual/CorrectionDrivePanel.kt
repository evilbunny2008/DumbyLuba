package fr.luba.poc.manual

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.ble.RobotUi
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.components.LubaCheckRow
import fr.luba.poc.ui.components.NoteTone
import fr.luba.poc.ui.components.StatusNote
import fr.luba.poc.ui.theme.Dimens

/**
 * Compact manual control shown in the map correction editor: drive the mower to a boundary corner, then drop the
 * point on it (the editor snaps a dragged point onto the mower). Same safety as the manual page: supervision ticked,
 * releasing both joysticks stops the robot, leaving the editor stops it (2026-12-05, user request).
 */
@Composable
fun CorrectionDrivePanel(robot: RobotBle, state: RobotUi) {
    val drive = rememberManualDrive(robot, state)
    ManualErrorDialog(robot, state)
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
        LubaCheckRow(title = tr("I am supervising the robot", "Je supervise le robot"), checked = drive.confirmed,
            onCheckedChange = { drive.confirmed = it }, enabled = !drive.held)
        JoystickDeck(drive, state.manualActive, padHeight = 112.dp)
        if (state.manualStatus.isNotBlank()) StatusNote(state.manualStatus, tone = if (state.manualActive) NoteTone.WARNING else NoteTone.INFO)
    }
}
