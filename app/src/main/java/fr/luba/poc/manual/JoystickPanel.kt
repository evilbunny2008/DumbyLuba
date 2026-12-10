package fr.luba.poc.manual

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import fr.luba.poc.map.Point
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.components.SecondaryPillButton
import fr.luba.poc.ui.theme.Dimens
import androidx.compose.ui.Modifier
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.ble.RobotUi
import fr.luba.poc.camera.LiveCameraView
import fr.luba.poc.i18n.I18n
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.components.InfoNote
import fr.luba.poc.ui.components.LubaCheckRow
import fr.luba.poc.ui.components.NoteTone
import fr.luba.poc.ui.components.SettingsGroup
import fr.luba.poc.ui.components.SliderRow
import fr.luba.poc.ui.components.StatusNote
import fr.luba.poc.map.GateSide

/** Manual control page content: supervision and speed, large camera view, then the joystick deck. */
@Composable
fun JoystickPanel(robot: RobotBle, state: RobotUi, belowControls: @Composable () -> Unit = {}) {
    val drive = rememberManualDrive(robot, state)
    ManualErrorDialog(robot, state)
    // Mow while driving: reset on leaving the page, so it never carries over (recording by driving, a later visit).
    DisposableEffect(robot) { onDispose { robot.setManualMowing(false) } }
    SettingsGroup(title = tr("Preparation", "Préparation")) {
        LubaCheckRow(title = tr("I am supervising the robot", "Je supervise le robot"), checked = drive.confirmed, onCheckedChange = { drive.confirmed = it }, enabled = !drive.held)
        LubaCheckRow(title = tr("Mow while driving (blades on)", "Tondre en pilotant (lames en marche)"), checked = state.manualMowing,
            onCheckedChange = robot::setManualMowing, enabled = state.manualMowing || drive.confirmed)
        SliderRow(tr("Maximum speed", "Vitesse maximale"), drive.speed, { drive.speed = it }, valueRange = 10f..100f,
            valueLabel = "${drive.speedPercent} % · ≈ ${String.format(I18n.locale, "%.1f", Joystick.estimatedLinearMps(drive.speedPercent))} m/s", enabled = !drive.held)
    }
    // Large camera view above the joysticks (the view can be hidden).
    LiveCameraView(Modifier.fillMaxWidth(), large = true)
    SettingsGroup(title = tr("Controls", "Commandes")) {
        JoystickDeck(drive, state.manualActive, speedControl = false)
        if (!drive.confirmed) InfoNote(tr("Tick \"I am supervising the robot\" to unlock the joysticks.", "Cochez « Je supervise le robot » pour déverrouiller les joysticks."))
        if (state.manualStatus.isNotBlank()) StatusNote(state.manualStatus, tone = if (state.manualActive) NoteTone.WARNING else NoteTone.INFO)
    }
    belowControls()
    WashSpotGroup(robot, state)
    GateGroup(robot, state)
    InfoNote(tr("Releasing a joystick resets its axis to zero; releasing both stops the robot. The response is progressive beyond the 12 % dead zone; a tick is felt at each third of the travel and at the end stop. ",
        "Relâcher un joystick remet son axe à zéro ; relâcher les deux arrête le robot. La réponse est progressive au-delà de la zone morte de 12 % ; un cran se fait sentir à chaque tiers de la course et en butée. ") +
        tr("100 % ≈ 1 m/s and 45 °/s, the Mammotion joystick ceiling (estimated m/s, measured up to 0.5 m/s).", "100 % ≈ 1 m/s et 45 °/s, plafond du joystick Mammotion (m/s estimés, mesurés jusqu'à 0,5 m/s)."))
}

/**
 * Washing spot ([fr.luba.poc.map.WashSpot]): saved where the robot stands (driven there with the joysticks), then
 * reached on its own with the blades stopped, like a move to a point (straight exit first when it is on its dock).
 */
@Composable
private fun WashSpotGroup(robot: RobotBle, state: RobotUi) {
    var note by remember { mutableStateOf<Pair<String, NoteTone>?>(null) }
    // Drive started from here: its progress and result are shown below, not those of another drive (sync, map).
    var started by remember { mutableStateOf(false) }
    val spot = state.washSpot
    val moving = state.navTest.running
    SettingsGroup(title = tr("Washing spot", "Lieu de lavage")) {
        val here = state.telemetry.x?.let { x -> state.telemetry.y?.let { y -> Point(x, y) } }
        InfoNote(if (spot == null) tr("Drive the robot to where you hose it down, then save that spot: it can then drive there by itself, blades stopped.",
                "Conduisez le robot là où vous le lavez au jet, puis enregistrez ce lieu : il pourra ensuite s'y rendre seul, lames arrêtées.")
            else tr("Saved spot (%.1f m, %.1f m)", "Lieu enregistré (%.1f m, %.1f m)").format(I18n.locale, spot.x, spot.y) +
                (here?.let { tr(" · robot %.1f m away", " · robot à %.1f m").format(I18n.locale, it.distance(spot)) } ?: ""))
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
            SecondaryPillButton(if (spot == null) tr("Save spot here", "Enregistrer ici") else tr("Move spot here", "Déplacer ici"), {
                started = false
                note = robot.setWashSpotHere()?.let { it to NoteTone.WARNING } ?: (tr("Washing spot saved", "Lieu de lavage enregistré") to NoteTone.INFO)
            }, Modifier.weight(1f), enabled = !moving && !state.manualActive)
            if (moving) PrimaryPillButton(tr("Stop", "Arrêter"), {
                robot.stopNavTest(tr("Drive to the washing spot stopped", "Trajet vers le lieu de lavage arrêté"), userInitiated = true)
            }, Modifier.weight(1f))
            else PrimaryPillButton(tr("Go to washing spot", "Aller au lavage"), { note = null; started = true; robot.goToWashSpot() }, Modifier.weight(1f),
                enabled = spot != null && !state.manualActive)
        }
        if (spot != null && !moving) SecondaryPillButton(tr("Remove the washing spot", "Supprimer le lieu de lavage"), { robot.clearWashSpot(); note = null }, Modifier.fillMaxWidth())
        val status = note ?: state.navTest.status.takeIf { started }?.let { it to if (moving) NoteTone.WARNING else NoteTone.INFO }
        status?.let { (text, tone) -> StatusNote(text, tone = tone) }
    }
}

/**
 * Front gate stops ([fr.luba.poc.map.GateSpot], user 2026-12-05): inside the gate on the way out, outside it on the way
 * back to the dock. Saved where the robot stands; reached on its own, blades stopped, then a notification asks to open
 * the gate.
 */
@Composable
private fun GateGroup(robot: RobotBle, state: RobotUi) {
    var note by remember { mutableStateOf<Pair<String, NoteTone>?>(null) }
    var started by remember { mutableStateOf<GateSide?>(null) }
    val moving = state.navTest.running
    SettingsGroup(title = tr("Front gate", "Portail")) {
        InfoNote(tr("Two stops: in front of the gate on the way out, and outside it on the way back to the dock. Drive the robot to each and save it. When the robot reaches one, this phone notifies you to open the gate.",
            "Deux arrêts : devant le portail pour sortir, et de l'autre côté pour revenir à la base. Conduisez le robot à chacun et enregistrez-le. Quand le robot en atteint un, ce téléphone vous avertit d'ouvrir le portail."))
        val here = state.telemetry.x?.let { x -> state.telemetry.y?.let { y -> Point(x, y) } }
        GateSide.entries.forEach { side ->
            val spot = robot.gateSpot(side)
            Text(side.label + (spot?.let { tr(" · (%.1f m, %.1f m)", " · (%.1f m, %.1f m)").format(I18n.locale, it.x, it.y) +
                (here?.let { h -> tr(" · robot %.1f m away", " · robot à %.1f m").format(I18n.locale, h.distance(spot)) } ?: "") } ?: tr(" · not saved", " · non enregistré")),
                style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(if (spot == null) tr("Save here", "Enregistrer ici") else tr("Move here", "Déplacer ici"), {
                    started = null
                    note = robot.setGateSpotHere(side)?.let { it to NoteTone.WARNING } ?: (tr("${side.label} saved", "${side.label} enregistré") to NoteTone.INFO)
                }, Modifier.weight(1f), enabled = !moving && !state.manualActive)
                if (moving && started == side) PrimaryPillButton(tr("Stop", "Arrêter"), {
                    robot.stopNavTest(tr("Drive to the gate stopped", "Trajet vers le portail arrêté"), userInitiated = true)
                }, Modifier.weight(1f))
                else PrimaryPillButton(tr("Go there", "Y aller"), { note = null; started = side; robot.goToGate(side) }, Modifier.weight(1f),
                    enabled = spot != null && !moving && !state.manualActive)
            }
            if (spot != null && !moving) TextButton({ robot.clearGateSpot(side); note = null }) { Text(tr("Remove", "Supprimer")) }
        }
        val status = note ?: state.navTest.status.takeIf { started != null }?.let { it to if (moving) NoteTone.WARNING else NoteTone.INFO }
        status?.let { (text, tone) -> StatusNote(text, tone = tone) }
    }
}
