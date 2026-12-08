package fr.luba.poc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import fr.luba.poc.Clock
import fr.luba.poc.ble.RobotUi
import fr.luba.poc.i18n.I18n
import fr.luba.poc.i18n.tr
import fr.luba.poc.maintenance.BladeLimitSource
import fr.luba.poc.maintenance.BladeMaintenanceSettings
import fr.luba.poc.maintenance.BladeWear
import fr.luba.poc.maintenance.CasterDrift
import fr.luba.poc.maintenance.CasterDriftStore
import fr.luba.poc.ui.components.*
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.MammotionColors
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.roundToInt

/** Front casters: drifts against the steering counted by [CasterDrift], and the cleaning noted here. */
@Composable
private fun CasterGroup(robotId: String) {
    val robots by CasterDriftStore.flow.collectAsState()
    val robot = robots[robotId] ?: CasterDriftStore.Robot()
    val now = Clock.now()
    val recent = robot.episodes.filter { now - it.at in 0..CasterDrift.WINDOW_MS }
    SettingsGroup(title = tr("Front casters", "Roulettes avant")) {
        KeyValueRow(tr("Turned against the steering (14 days)", "Virages contre la direction (14 jours)"),
            CasterDrift.Side.entries.joinToString(" · ") { side -> "${recent.count { it.side == side }} " + tr("to the ${side.en}", "vers la ${side.fr}") })
        val side = CasterDrift.due(recent, now, null)
        if (side != null) SafetyNotice(CasterDrift.warning(side, recent.count { it.side == side }))
        else InfoNote(tr("A robot that keeps turning the same way against its steering usually has clogged or dry front casters; a reminder is sent after ${CasterDrift.EPISODES} such drifts.",
            "Un robot qui tourne sans cesse du même côté contre sa direction a souvent les roulettes avant encrassées ou sèches ; un rappel est envoyé après ${CasterDrift.EPISODES} dérives de ce genre."))
        SecondaryPillButton(tr("Casters cleaned", "Roulettes nettoyées"), { CasterDriftStore.cleaned(robotId) }, Modifier.fillMaxWidth(), enabled = robot.episodes.isNotEmpty())
    }
}

/**
 * Service → Maintenance: counters read over Bluetooth (`rpt_maintain`, no Mammotion account needed) and blade
 * reminder. Read only towards the robot: the blade change is noted on the phone, the robot counter is not reset.
 */
@Composable
internal fun MaintenancePage(state: RobotUi, back: () -> Unit, modifier: Modifier = Modifier, onRestart: () -> String? = { null },
                             onReconnectWifi: () -> String? = { null }) {
    val settings by BladeMaintenanceSettings.flow.collectAsState()
    val robotId = state.selected?.address
    val m = state.telemetry.maintenance
    var confirm by remember { mutableStateOf(false) }
    PushedPage(ServicePage.MAINTENANCE.title, back, modifier, bottomBar = {
        PrimaryPillButton(tr("Blades replaced", "Lames changées"), { confirm = true }, Modifier.fillMaxWidth(), enabled = m != null && robotId != null)
    }) {
        if (m == null) InfoNote(if (state.ready) tr("Waiting for the robot's maintenance counters (sent about every second).", "En attente des compteurs d'entretien du robot (envoyés environ chaque seconde).")
            else tr("Connect the robot (gateway or direct Bluetooth) to read its maintenance counters.", "Connectez le robot (passerelle ou Bluetooth direct) pour lire ses compteurs d'entretien."))
        m?.let { counters ->
            val status = BladeWear.status(counters, settings.changes[robotId], settings.intervalHours)
            SettingsGroup(title = tr("Blades", "Lames")) {
                val ratio = status.ratio
                KeyValueRow(tr("Used since the change", "Utilisées depuis le changement").takeIf { status.source == BladeLimitSource.LOCAL } ?: tr("Robot blade counter", "Compteur lames du robot"),
                    "${Format.num(status.usedHours, 1)} h" + (status.limitSeconds?.let { " / ${(it / 3600.0).roundToInt()} h" } ?: ""),
                    valueColor = if (status.due) MammotionColors.Danger else MammotionColors.TextPrimary)
                ratio?.let { LubaProgress(it.toFloat().coerceIn(0f, 1f), Modifier.fillMaxWidth()) }
                when (status.source) {
                    BladeLimitSource.LOCAL -> KeyValueRow(tr("Last change", "Dernier changement"),
                        SimpleDateFormat("dd/MM/yyyy", I18n.locale).format(Date(requireNotNull(status.changedAt))))
                    BladeLimitSource.ROBOT -> InfoNote(tr("Threshold set in the Mammotion app. Tap Blades replaced after a change to follow your own interval.",
                        "Seuil réglé dans l'app Mammotion. Appuyez sur Lames changées après un changement pour suivre votre propre intervalle."))
                    BladeLimitSource.NONE -> InfoNote(tr("Date of the last change unknown: tap Blades replaced when you replace them; a reminder is then sent after the interval below.",
                        "Date du dernier changement inconnue : appuyez sur Lames changées quand vous les remplacez ; un rappel est ensuite envoyé après l'intervalle ci-dessous."))
                }
                if (status.due) SafetyNotice(status.detail + tr(": replace them (robot off, gloves).", " : changez-les (robot éteint, gants)."))
                SliderRow(tr("Change every", "Changer toutes les"), settings.intervalHours.toFloat(), { BladeMaintenanceSettings.setInterval((it / 10).roundToInt() * 10) },
                    BladeMaintenanceSettings.HOURS.first.toFloat()..BladeMaintenanceSettings.HOURS.last.toFloat(),
                    valueLabel = tr("${settings.intervalHours} h of rotation", "${settings.intervalHours} h de rotation"),
                    steps = (BladeMaintenanceSettings.HOURS.last - BladeMaintenanceSettings.HOURS.first) / 10 - 1)
            }
            SettingsGroup(title = tr("Robot counters", "Compteurs du robot")) {
                KeyValueRow(tr("Distance traveled", "Distance parcourue"), "${Format.num(counters.mileageMeters / 1000.0, 1)} km")
                KeyValueRow(tr("Working time", "Temps de travail"), "${Format.num(counters.workSeconds / 3600.0, 1)} h")
                KeyValueRow(tr("Battery cycles", "Cycles de batterie"), "${counters.batteryCycles}")
                KeyValueRow(tr("Blade counter (robot)", "Compteur lames (robot)"), "${Format.num(counters.bladeUsedSeconds / 3600.0, 1)} h" +
                    if (counters.bladeWarnSeconds > 0) tr(" / alert at ${(counters.bladeWarnSeconds / 3600.0).roundToInt()} h", " / alerte à ${(counters.bladeWarnSeconds / 3600.0).roundToInt()} h") else "")
                state.telemetry.lastMaintenanceAt?.let { KeyValueRow(tr("Read at", "Lu à"), SimpleDateFormat("HH:mm:ss", I18n.locale).format(Date(it))) }
            }
        }
        if (robotId != null) CasterGroup(robotId)
        // RestartGroup withdrawn 2026-12-08: `todev_reset_system` erased the robot's Wi-Fi networks ([RecoveryActions.restartRobot]).
        WifiGroup(state.ready, state.telemetry, onReconnectWifi)
    }
    if (confirm && m != null && robotId != null) LubaDialog({ confirm = false }, title = tr("Blades replaced?", "Lames changées ?"),
        content = {
            Text(tr("The robot's blade counter (${Format.num(m.bladeUsedSeconds / 3600.0, 1)} h) becomes the reference: the reminder comes back after ${settings.intervalHours} h of rotation. Nothing is sent to the robot.",
                "Le compteur lames du robot (${Format.num(m.bladeUsedSeconds / 3600.0, 1)} h) devient la référence : le rappel revient après ${settings.intervalHours} h de rotation. Rien n'est envoyé au robot."),
                style = MaterialTheme.typography.bodyMedium, color = MammotionColors.TextPrimary)
        },
        footer = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Cancel", "Annuler"), { confirm = false }, Modifier.weight(1f))
                PrimaryPillButton(tr("Confirm", "Confirmer"), {
                    BladeMaintenanceSettings.markChanged(robotId, m.bladeUsedSeconds, Clock.now()); confirm = false
                }, Modifier.weight(1f))
            }
        })
}

/**
 * Robot's own Wi-Fi ([fr.luba.poc.ble.RobotBle.reconnectWifi]): its last reported Wi-Fi and cloud links, its saved
 * networks once asked, and a button that makes it rejoin them without a reboot.
 */
@Composable
private fun WifiGroup(ready: Boolean, t: fr.luba.poc.protocol.Telemetry, onReconnect: () -> String?) {
    var note by remember { mutableStateOf<Pair<String, NoteTone>?>(null) }
    SettingsGroup(title = tr("Robot Wi-Fi", "Wi-Fi du robot")) {
        val status = when (t.wifiConnected) {
            null -> tr("Not reported yet (about once a minute)", "Pas encore signalé (environ une fois par minute)")
            true -> if (t.iotConnected == true) tr("Connected, cloud reachable", "Connecté, cloud joignable") else tr("Connected, cloud not reachable", "Connecté, cloud injoignable")
            false -> tr("Not connected", "Non connecté")
        }
        StatusNote(status, tone = if (t.wifiConnected == true && t.iotConnected == true) NoteTone.INFO else NoteTone.WARNING)
        t.savedWifi?.let { saved ->
            Text(if (saved.isEmpty()) tr("No saved network: set the Wi-Fi up again in the Mammotion app.", "Aucun réseau enregistré : reconfigurer le Wi-Fi dans l'app Mammotion.")
                else tr("Saved networks: ${saved.size}", "Réseaux enregistrés : ${saved.size}"),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        }
        Text(tr("Makes the robot rejoin its saved Wi-Fi networks, without a restart. Driving through Bluetooth is not affected.",
            "Fait rejoindre au robot ses réseaux Wi-Fi enregistrés, sans redémarrage. Le pilotage par Bluetooth n'est pas affecté."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        note?.let { (text, tone) -> StatusNote(text, tone = tone) }
        SecondaryPillButton(tr("Restart the robot's Wi-Fi", "Relancer le Wi-Fi du robot"), {
            note = onReconnect()?.let { tr("Not sent: $it", "Pas envoyé : $it") to NoteTone.WARNING }
                ?: (tr("Sent: the status above updates within a minute or two", "Envoyé : l'état ci-dessus se met à jour d'ici une ou deux minutes") to NoteTone.INFO)
        }, Modifier.fillMaxWidth(), enabled = ready)
    }
}

/**
 * Robot restart ([fr.luba.poc.ble.RobotBle.restartRobot]), after a confirmation: the robot reboots where it stands, the
 * link drops for a minute or two then comes back by itself. Refused while the robot is doing something.
 */
@Composable
private fun RestartGroup(ready: Boolean, onRestart: () -> String?) {
    var asking by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<Pair<String, NoteTone>?>(null) }
    SettingsGroup(title = tr("Robot", "Robot")) {
        Text(tr("Restarts the robot's system where it stands, as with its power button. Use it when the robot stops answering route commands.",
            "Redémarre le système du robot là où il se trouve, comme avec son bouton marche. À utiliser quand le robot ne répond plus aux commandes de trajet."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        note?.let { (text, tone) -> StatusNote(text, tone = tone) }
        SecondaryPillButton(tr("Restart the robot", "Redémarrer le robot"), { asking = true }, Modifier.fillMaxWidth(), enabled = ready)
    }
    if (asking) LubaDialog({ asking = false }, title = tr("Restart the robot?", "Redémarrer le robot ?"),
        content = {
            Text(tr("The robot reboots where it stands. The link drops for a minute or two and comes back by itself; any paused mowing can be resumed afterwards.",
                "Le robot redémarre là où il se trouve. La liaison coupe une ou deux minutes puis revient seule ; une tonte en pause peut être reprise ensuite."),
                style = MaterialTheme.typography.bodyMedium, color = MammotionColors.TextPrimary)
        },
        footer = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Cancel", "Annuler"), { asking = false }, Modifier.weight(1f))
                PrimaryPillButton(tr("Restart", "Redémarrer"), {
                    asking = false
                    note = onRestart()?.let { tr("Not restarted: $it", "Pas redémarré : $it") to NoteTone.WARNING }
                        ?: (tr("Restart sent: the robot reconnects in a minute or two", "Redémarrage envoyé : le robot se reconnecte d'ici une ou deux minutes") to NoteTone.INFO)
                }, Modifier.weight(1f))
            }
        })
}
