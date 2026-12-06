package fr.luba.poc.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.GateSide
import fr.luba.poc.ui.components.LubaDialog
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.components.SecondaryPillButton

/**
 * Mission stopped at the gate ([fr.luba.poc.ble.RobotBle.awaitGateOpen]), shown over any screen: "Gate open" lets the
 * robot drive on. "Later" only hides the prompt; the robot keeps waiting (the notification's button still works).
 */
@Composable
fun GateWaitDialog(side: GateSide?, onOpened: () -> Unit) {
    var hidden by remember(side) { mutableStateOf(false) }
    if (side == null || hidden) return
    val inside = side == GateSide.INSIDE
    LubaDialog(onDismissRequest = { hidden = true }, title = if (inside) tr("Open the front gate", "Ouvrir le portail") else tr("Robot outside the gate", "Robot devant le portail"), content = {
        Text(if (inside) tr("The robot is stopped in front of the gate, blades off, on its way out. Open the gate, then tap Gate open.",
                "Le robot est arrêté devant le portail, lames arrêtées, pour sortir. Ouvrir le portail, puis appuyer sur Portail ouvert.")
            else tr("The robot is stopped outside the gate, blades off, on its way back in. Open the gate, then tap Gate open.",
                "Le robot est arrêté devant le portail, lames arrêtées, pour rentrer. Ouvrir le portail, puis appuyer sur Portail ouvert."),
            style = MaterialTheme.typography.bodyMedium)
    }, footer = {
        PrimaryPillButton(tr("Gate open", "Portail ouvert"), onOpened, Modifier.fillMaxWidth())
        SecondaryPillButton(tr("Later", "Plus tard"), { hidden = true }, Modifier.fillMaxWidth())
    })
}
