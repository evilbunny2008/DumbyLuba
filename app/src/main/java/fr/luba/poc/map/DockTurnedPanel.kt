package fr.luba.poc.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import fr.luba.poc.ble.RobotUi
import fr.luba.poc.i18n.tr
import fr.luba.poc.simulation.BaseStore
import fr.luba.poc.simulation.MapBase
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.components.SecondaryPillButton
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.MammotionColors

/**
 * Prompt to set the station again once the robot's real exits show its dock turned away from the direction its map
 * records ([BaseStore.turnedExit]). Self-check 29 alone never said so: it clears by itself a minute after docking, and
 * nothing is shown for it meanwhile. Only on the dock, charging, with nothing running, as the command requires
 * ([fr.luba.poc.ble.RobotBle.resetChargingStation]). Answered either way, it comes back only if the dock turns further.
 */
@Composable
internal fun DockTurnedPanel(state: RobotUi, store: BaseStore, base: MapBase?, onSetStation: () -> Unit) {
    val docked = state.ready && state.telemetry.chargeState in setOf(1, 2)
    val idle = !state.robotRoute.running && !state.navTest.running && !state.manualActive && !state.handingOver
    // Read again at each docking and each end of a route: the gateway's exits come back with the mowing's results.
    val exit = remember(store, base, docked, idle) { if (docked && idle) store.turnedExit(base) else null } ?: return
    var closed by remember(exit) { mutableStateOf(false) }
    var asked by remember(exit) { mutableStateOf(false) }
    if (closed) return
    val turned = Math.round(exit.turnedBy() ?: return)
    MapPanel(tr("Charging station turned", "Base de charge tournée")) {
        Text(state.stationResetStatus.takeIf { asked && it.isNotBlank() } ?: tr("The mower leaves its station about $turned° away from the direction its map records. " +
            "If the station is where you want it, \"Set the station here\" records it again where the mower stands.",
            "Le robot quitte sa base à environ $turned° de la direction enregistrée dans sa carte. " +
            "Si la base est bien en place, « Définir la base ici » l'enregistre à nouveau là où se trouve le robot."),
            style = MaterialTheme.typography.bodyMedium, color = MammotionColors.TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
            SecondaryPillButton(if (asked) tr("Close", "Fermer") else tr("Not now", "Pas maintenant"), { store.turnedSeen(exit); closed = true }, Modifier.weight(1f),
                enabled = !state.stationResetPending)
            PrimaryPillButton(tr("Set the station here", "Définir la base ici"), { asked = true; store.turnedSeen(exit); onSetStation() }, Modifier.weight(1f),
                enabled = !state.stationResetPending)
        }
    }
}
