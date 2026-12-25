package fr.luba.poc.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import fr.luba.poc.auth.AccountMode
import fr.luba.poc.auth.CameraCommand
import fr.luba.poc.auth.CloudUi
import fr.luba.poc.auth.CloudViewModel
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.ble.RobotUi
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.ServicePage
import fr.luba.poc.ui.components.*
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.MammotionColors
import fr.luba.poc.vision.CameraGeometry
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Camera used for the obstacle photo (saved setting, shared by the Camera and Obstacles pages). */
@Composable
fun ObstaclePhotoCameraChoice(robot: RobotBle, state: RobotUi) {
    val camera = state.obstaclePhoto.camera
    val enabled = state.obstaclePhoto.enabled && !AccountMode.observe()
    Text(tr("Photo camera", "Caméra de la photo"), style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
        ChoiceTile(Icons.Rounded.PhoneAndroid, tr("Gateway phone", "Téléphone passerelle"), camera == ObstaclePhotoUi.CAMERA_GATEWAY,
            { CameraSource.choose(robot, true, ObstaclePhotoUi.CAMERA_GATEWAY) }, Modifier.weight(1f), enabled = state.obstaclePhoto.enabled)
        ChoiceTile(Icons.Rounded.Videocam, tr("Front / left", "Avant / gauche"), camera == ObstaclePhotoUi.CAMERA_FRONT,
            { CameraSource.choose(robot, false, ObstaclePhotoUi.CAMERA_FRONT) }, Modifier.weight(1f), enabled = enabled)
        ChoiceTile(Icons.Rounded.Videocam, tr("Right", "Droite"), camera == ObstaclePhotoUi.CAMERA_RIGHT,
            { CameraSource.choose(robot, false, ObstaclePhotoUi.CAMERA_RIGHT) }, Modifier.weight(1f), enabled = enabled)
    }
    Text(if (camera == ObstaclePhotoUi.CAMERA_GATEWAY) tr("The gateway phone takes the photo with its own camera, through the prism, laid out as set on the Camera page; the live view on the map and in manual control shows it too (about 2 pictures a second, over the gateway link). No Mammotion account or cloud stream needed.",
            "Le téléphone passerelle prend la photo avec sa propre caméra, par le prisme, cadrée comme réglé sur la page Caméra ; la vue en direct sur la carte et en pilotage manuel la montre aussi (environ 2 images par seconde, par la passerelle). Ni compte ni flux cloud Mammotion nécessaires.")
        else if (camera == ObstaclePhotoUi.CAMERA_RIGHT) tr("The right camera is requested together with the front camera; without an image from it, the front camera is the fallback at the end of the wait.", "La caméra droite est demandée avec la caméra avant ; sans image d'elle, la caméra avant sert de secours en fin d'attente.")
        else tr("Front camera, like the Mammotion app.", "Caméra avant, comme l'app Mammotion."), style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
}

/** Choice of the displayed camera. */
object CameraChoice {
    /** The right camera (uid 2) is only published if the token requests it: restart needed if the current stream does not include it. */
    fun needsRestart(target: Int, playing: Boolean, busy: Boolean, sessionBothFront: Boolean): Boolean =
        target == 2 && playing && !busy && !sessionBothFront
}

/**
 * Camera (debug): robot video stream through Agora, like the Mammotion app and Mammotion-HA.
 *
 * 1. `stream/token` token requested from the Mammotion cloud (account connected): on recent firmware (`fpv_info`),
 *    this request starts publishing; otherwise `vi_switch=1` is sent to the multimedia module.
 * 2. The shared player ([CameraController], driven by [CameraHost]) joins the channel as an audience member and
 *    shows the chosen camera (uid 1 or 2); the page shows that same player.
 * 3. Over 4G, `refresh_fpv` every 3 s; on stop, the channel is left then `vi_switch=0` is sent.
 *
 * Video commands go through the robot link (Bluetooth or gateway) if it is ready, otherwise through the cloud
 * ([fr.luba.poc.auth.CloudReadOnly] barrier). No movement or blade command.
 */
@Composable
fun CameraPage(robot: RobotBle, state: RobotUi, cloud: CloudViewModel, cloudState: CloudUi, back: () -> Unit) {
    val camera = cloudState.camera
    val robotCamera = state.camera
    val controller = CameraController
    var bothFront by rememberSaveable { mutableStateOf(controller.target == 2) }
    val playing = camera.credentials != null
    val viaRobot = state.ready
    val latestCloud by rememberUpdatedState(cloudState)
    val latestState by rememberUpdatedState(state)

    DisposableEffect(Unit) {
        controller.pageVisible = true
        onDispose {
            controller.pageVisible = false
            // The stream stays open only if it serves an obstacle photo in progress or the live view (movement in
            // progress): the latter takes it over instead of seeing it cut then requested again.
            if (latestState.obstaclePhoto.request == null && !controller.photoOwned && !LiveCamera.wantedNow &&
                (latestCloud.camera.credentials != null || latestCloud.camera.busy))
                stopCamera(robot, cloud, latestCloud)
        }
    }

    PushedPage(ServicePage.CAMERA.title, back, bottomBar = {
        Column(Modifier.fillMaxWidth().padding(Dimens.Md), verticalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
            if (playing) PrimaryPillButton(tr("Stop the stream", "Arrêter le flux"), { stopCamera(robot, cloud, cloudState) }, Modifier.fillMaxWidth())
            else if (camera.busy) PrimaryPillButton(tr("Cancel the request", "Annuler la demande"), { cloud.stopCamera() }, Modifier.fillMaxWidth())
            else PrimaryPillButton(tr("Show camera", "Afficher la caméra"), { controller.photoOwned = false; cloud.requestCamera(bothFront) },
                Modifier.fillMaxWidth(), enabled = cloudState.connected)
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Restart (new token)", "Relancer (nouveau jeton)"), { controller.stop(); cloud.requestCamera(bothFront) },
                    Modifier.weight(1f), enabled = !camera.busy && cloudState.connected)
                SecondaryPillButton(tr("Force vi_switch=1", "Forcer vi_switch=1"), { cameraCommand(robot, cloud, CameraCommand.VIDEO_ON) }, Modifier.weight(1f), enabled = viaRobot || cloudState.connected)
            }
        }
    }) {
        InfoNote(tr("Video playback only: no movement or blade command. The stream goes through the Mammotion cloud and Agora: " +
            "the robot must be online (Wi-Fi or 4G) and the Mammotion account connected (Me tab). Over 4G, video time counts against the Mammotion quota.",
            "Lecture vidéo seule : aucune commande de mouvement ni de lame. Le flux passe par le cloud Mammotion et Agora : " +
            "le robot doit être en ligne (Wi-Fi ou 4G) et le compte Mammotion connecté (onglet Moi). En 4G, le temps de vidéo est décompté du quota Mammotion."))
        if (!cloudState.connected) SafetyNotice(tr("Mammotion account not connected: connect it in Me → Mammotion account to get the video token.", "Compte Mammotion non connecté : connectez-le dans Moi → Compte Mammotion pour obtenir le jeton vidéo."))
        PhoneCameraSetup(robot)
        var calibrating by rememberSaveable { mutableStateOf(false) }
        val marks = remember { mutableStateListOf<CameraGeometry.Companion.Mark>() }
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black, MaterialTheme.shapes.medium)) {
            CameraPlayerView(Modifier.fillMaxSize())
            if (calibrating) CalibrationOverlay(marks)
            WheelPathOverlay(!calibrating && playing && controller.target == 1)
        }
        CameraCalibration(calibrating, { calibrating = it; marks.clear() }, marks, controller.target, playing)
        SettingsGroup(title = tr("Stream", "Flux")) {
            KeyValueRow(tr("State", "État"), camera.status)
            KeyValueRow(tr("Player", "Lecteur"), controller.status)
            if (controller.stats.isNotBlank()) KeyValueRow(tr("Reception", "Réception"), controller.stats)
            KeyValueRow(tr("Published cameras", "Caméras publiées"), controller.users.joinToString().ifEmpty { "—" })
            camera.credentials?.let { KeyValueRow("Session", it.summary) }
            camera.robot?.let { KeyValueRow(tr("Account robot", "Robot du compte"), it.name) }
            if (camera.lastCommand.isNotBlank()) KeyValueRow(tr("Last command", "Dernière commande"), camera.lastCommand)
        }
        SettingsGroup(title = tr("Displayed camera", "Caméra affichée")) {
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                ChoiceTile(Icons.Rounded.Videocam, tr("Front / left (1)", "Avant / gauche (1)"), controller.target == 1, { controller.select(1) }, Modifier.weight(1f))
                ChoiceTile(Icons.Rounded.Videocam, tr("Right (2)", "Droite (2)"), controller.target == 2, {
                    controller.select(2); bothFront = true
                    // Token without the right camera: the robot does not publish it, stream restarted with both front cameras.
                    if (CameraChoice.needsRestart(2, playing, camera.busy, camera.bothFront)) {
                        controller.stop(); cloud.requestCamera(bothFront = true)
                    }
                }, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(tr("Also request the right camera", "Demander aussi la caméra droite"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                LubaSwitch(bothFront, { bothFront = it }, enabled = !playing)
            }
            Text(tr("The Mammotion app only requests the front camera. Choosing \"Right\" requests both cameras (stream restarted if needed).", "L'app Mammotion ne demande que la caméra avant. Choisir « Droite » demande les deux caméras (flux relancé si besoin)."),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        }
        SettingsGroup(title = tr("Obstacle photo after a contact", "Photo de l'obstacle après un contact")) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(tr("Photograph the obstacle after the back-off", "Photographier l'obstacle après le recul"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                LubaSwitch(state.obstaclePhoto.enabled, robot::setObstaclePhotoEnabled)
            }
            ObstaclePhotoCameraChoice(robot, state)
            if (state.obstaclePhoto.status.isNotBlank()) KeyValueRow(tr("Last photo", "Dernière photo"), state.obstaclePhoto.status)
            Text(tr("Photos taken: Service → Obstacles.", "Photos prises : Service → Obstacles."), style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        }
        SettingsGroup(title = tr("Robot (telemetry)", "Robot (télémétrie)")) {
            KeyValueRow(tr("Video command link", "Liaison des commandes vidéo"), if (viaRobot) tr("robot (Bluetooth / gateway)", "robot (Bluetooth / passerelle)") else tr("Mammotion cloud", "cloud Mammotion"))
            KeyValueRow("FPV (fpv_info)", robotCamera.fpvLabel)
            KeyValueRow(tr("Robot network", "Réseau du robot"), robotCamera.netLabel + if (robotCamera.mobileStream) tr(" · refresh_fpv every 3 s", " · refresh_fpv toutes les 3 s") else "")
            if (robotCamera.usedNet == 0) Text(tr("Robot without Wi-Fi or 4G: the cloud will not be able to request the video from it.", "Robot sans Wi-Fi ni 4G : le cloud ne pourra pas lui demander la vidéo."),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
            KeyValueRow(tr("Last vi_switch ack", "Dernier accusé vi_switch"), CameraRobotState.ackLabel(robotCamera.lastAck))
            if (!viaRobot) Text(tr("Robot not connected to the app: FPV and network unknown, video commands go through the cloud.", "Robot non connecté à l'application : FPV et réseau inconnus, les commandes vidéo passent par le cloud."),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        }
    }
}

/** Spots of the camera calibration, in order: metres in front of the front bumper, metres to its right. */
private val CALIBRATION_SPOTS = listOf(0.5 to 0.0, 1.0 to 0.0, 1.5 to 0.0, 1.0 to 0.5)

/**
 * Taps on the live view during the calibration ([CameraGeometry.fit]): the stream is 4:3, shown centred in the 16:9 box
 * (black bands left and right), so a tap is turned into a fraction of the picture itself. Marks already placed are dots.
 */
@Composable
private fun BoxScope.CalibrationOverlay(marks: MutableList<CameraGeometry.Companion.Mark>) {
    Canvas(Modifier.matchParentSize().pointerInput(Unit) {
        detectTapGestures { tap ->
            val spot = CALIBRATION_SPOTS.getOrNull(marks.size) ?: return@detectTapGestures
            val w = size.width.toFloat(); val h = size.height.toFloat()
            val picture = minOf(w, h * 4f / 3f); val left = (w - picture) / 2f
            val x = (tap.x - left) / picture; val y = tap.y / h
            if (x in 0f..1f && y in 0f..1f) marks += CameraGeometry.Companion.Mark(spot.first, spot.second, x.toDouble(), y.toDouble())
        }
    }) {
        val picture = minOf(size.width, size.height * 4f / 3f); val left = (size.width - picture) / 2f
        marks.forEach { m ->
            val at = Offset(left + m.x.toFloat() * picture, m.y.toFloat() * size.height)
            drawCircle(Color.Black, 9f, at); drawCircle(Color(0xFFFFC107), 6f, at)
        }
    }
}

/**
 * Camera calibration (2026-12-05, user): marks on the ground at measured spots, tapped in the live view, give how the
 * front camera sees the ground ([CameraGeometry]); saved on this phone and sent to the gateway with its camera watch.
 */
@Composable
private fun CameraCalibration(active: Boolean, onActive: (Boolean) -> Unit, marks: MutableList<CameraGeometry.Companion.Mark>, target: Int, playing: Boolean) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    var geometry by remember { mutableStateOf(CameraGeometry.current) }
    SettingsGroup(title = tr("Camera calibration", "Étalonnage de la caméra")) {
        Text(if (geometry.calibrated) tr("Measured: horizon at %.0f %% of the height, lens %.2f m behind the bumper, %.2f m of ground across the picture at 1 m"
                .format(Locale.ROOT, geometry.horizon * 100, geometry.behindM, 1.0 / geometry.fx),
            "Mesuré : horizon à %.0f %% de la hauteur, objectif à %.2f m derrière le pare-chocs, %.2f m de sol sur la largeur de l'image à 1 m"
                .format(Locale.ROOT, geometry.horizon * 100, geometry.behindM, 1.0 / geometry.fx))
            else tr("Not measured: the camera places what it sees from estimates, which can be tens of centimetres off sideways.",
                "Non mesurée : la caméra situe ce qu'elle voit à partir d'estimations, qui peuvent se tromper de plusieurs dizaines de centimètres sur le côté."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        if (!active) {
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Calibrate", "Étalonner"), { message = null; onActive(true) }, Modifier.weight(1f), enabled = playing && target == 1)
                if (geometry.calibrated) SecondaryPillButton(tr("Back to estimates", "Revenir aux estimations"), {
                    CameraGeometry.save(context, null); geometry = CameraGeometry.current; message = null }, Modifier.weight(1f))
            }
            if (!playing || target != 1) Text(tr("Show the front camera (1) first.", "Affichez d'abord la caméra avant (1)."),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        } else {
            InfoNote(tr("Mower stopped on flat, level ground. Mark each spot on the ground (a cross of tape or a coin), measuring from the middle of the front bumper, then tap the mark in the picture. One mark at a time: remove the previous one.",
                "Robot arrêté sur un sol plat et de niveau. Marquez chaque point au sol (une croix de ruban ou une pièce), mesuré depuis le milieu du pare-chocs avant, puis touchez le repère dans l'image. Un repère à la fois : retirez le précédent."))
            val next = CALIBRATION_SPOTS.getOrNull(marks.size)
            if (next != null) Text(tr("Mark ${marks.size + 1}/${CALIBRATION_SPOTS.size}: %s m in front of the bumper%s".format(Locale.ROOT, "%.1f".format(Locale.ROOT, next.first),
                    if (next.second == 0.0) ", straight ahead" else ", %.1f m to the right".format(Locale.ROOT, next.second)),
                "Repère ${marks.size + 1}/${CALIBRATION_SPOTS.size} : %s m devant le pare-chocs%s".format(Locale.ROOT, "%.1f".format(Locale.ROOT, next.first),
                    if (next.second == 0.0) ", droit devant" else ", %.1f m à droite".format(Locale.ROOT, next.second))),
                style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Undo the last", "Annuler le dernier"), { if (marks.isNotEmpty()) marks.removeAt(marks.size - 1) }, Modifier.weight(1f), enabled = marks.isNotEmpty())
                SecondaryPillButton(tr("Cancel", "Annuler"), { onActive(false) }, Modifier.weight(1f))
            }
            if (next == null) PrimaryPillButton(tr("Save the calibration", "Enregistrer l'étalonnage"), {
                val (fitted, refusal) = CameraGeometry.fit(marks.toList())
                if (fitted != null) { CameraGeometry.save(context, fitted); geometry = fitted; onActive(false)
                    message = tr("Calibration saved: the gateway uses it from the next drive.", "Étalonnage enregistré : la passerelle l'utilise dès le prochain trajet.") }
                else message = refusal
            }, Modifier.fillMaxWidth())
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
