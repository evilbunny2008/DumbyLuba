package fr.luba.poc.camera

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.components.ChoiceTile
import fr.luba.poc.ui.components.InfoNote
import fr.luba.poc.ui.components.LubaCheckRow
import fr.luba.poc.ui.components.NoteTone
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.components.SecondaryPillButton
import fr.luba.poc.ui.components.SettingsGroup
import fr.luba.poc.ui.components.StatusNote
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.MammotionColors
import fr.luba.poc.vision.CameraGeometry
import fr.luba.poc.vision.PhoneCamera
import fr.luba.poc.vision.PhoneCameraSettings
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Spots of the phone camera calibration: metres in front of the front bumper, metres to its right. */
private val PHONE_SPOTS = listOf(0.5 to 0.0, 1.0 to 0.0, 1.5 to 0.0, 1.0 to 0.5)

/**
 * Which camera the gateway's obstacle watch uses, and the setup of the gateway phone's own camera through its prism
 * ([PhoneCamera]): turn, mirror, level and crop, checked on stills the gateway sends back, then the ground calibration
 * on those stills. 2026-12-23, user: replace the robot's video stream, which kept dropping out, for obstacle avoidance.
 */
@Composable
fun PhoneCameraSetup(robot: RobotBle) {
    val s by PhoneCamera.settings.collectAsStateWithLifecycle()
    val preview by PhoneCamera.preview.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var calibrating by remember { mutableStateOf(false) }
    // Live picture while setting up (not while calibrating: the marks are tapped on a still).
    var liveOn by remember { mutableStateOf(false) }
    val liveFrame by PhoneCamera.live.collectAsStateWithLifecycle()
    GatewayLiveFeed(robot, liveOn && !calibrating)
    val marks = remember { mutableStateListOf<CameraGeometry.Companion.Mark>() }

    fun ask() {
        PhoneCamera.requestPreview()
        if (robot.pushPhoneCamera()) { pending = true; message = null }
        else message = tr("Gateway not connected: the picture comes from the gateway phone.", "Passerelle non connectée : l'image vient du téléphone passerelle.")
    }
    fun change(next: PhoneCameraSettings) {
        val layoutChanged = !next.sameLayout(s)
        val reset = layoutChanged && s.geometry.calibrated
        PhoneCamera.update(if (reset) next.copy(geometry = PhoneCamera.DEFAULT_GEOMETRY) else next)
        robot.pushPhoneCamera()
        if (reset) message = tr("Picture changed: the calibration was for the old one and is back to estimates.",
            "Image modifiée : l'étalonnage valait pour l'ancienne et revient aux estimations.")
        if (layoutChanged) { calibrating = false; marks.clear(); refreshKey++ }
    }
    // A new still once the layout stops changing.
    LaunchedEffect(refreshKey) { if (refreshKey > 0) { delay(800.milliseconds); ask() } }
    LaunchedEffect(preview) { pending = false }
    LaunchedEffect(pending) {
        if (pending) { delay(20.seconds); if (pending) { pending = false
            message = tr("No picture from the gateway: check it runs this version and allows the camera (gateway home screen).",
                "Pas d'image de la passerelle : vérifiez qu'elle a cette version et autorise la caméra (écran d'accueil de la passerelle).") } }
    }

    SettingsGroup(title = tr("Obstacle camera", "Caméra des obstacles")) {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
            ChoiceTile(Icons.Rounded.Videocam, tr("Mower's camera", "Caméra du robot"), !s.usePhone, { CameraSource.choose(robot, false, robot.state.value.obstaclePhoto.camera) }, Modifier.weight(1f))
            ChoiceTile(Icons.Rounded.PhoneAndroid, tr("Gateway phone", "Téléphone passerelle"), s.usePhone, { CameraSource.choose(robot, true) }, Modifier.weight(1f))
        }
        Text(if (s.usePhone) tr("The gateway watches with its own camera through the prism: no video stream from the mower or the Mammotion cloud. The gateway app must stay on screen.",
                "La passerelle surveille avec sa propre caméra par le prisme : aucun flux vidéo du robot ni du cloud Mammotion. L'app de la passerelle doit rester à l'écran.")
            else tr("The gateway watches the mower's front camera stream, through the Mammotion cloud.", "La passerelle surveille le flux de la caméra avant du robot, par le cloud Mammotion."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        Text(tr("The same choice sets the live view, and the switch on the live view sets both.", "Le même choix règle la vue en direct, et le bouton de la vue en direct règle les deux."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
    }

    SettingsGroup(title = tr("Gateway phone camera", "Caméra du téléphone passerelle")) {
        // Two layouts (the case bends with a cold pack inside, which moves the picture): each keeps its own turn,
        // levelling, crop and calibration; the changes below go to the one in use.
        val layout by PhoneCamera.layout.collectAsStateWithLifecycle()
        fun useLayout(slot: Int) {
            if (!PhoneCamera.useLayout(slot)) return
            robot.pushPhoneCamera(); calibrating = false; marks.clear(); refreshKey++
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
            ChoiceTile(Icons.Rounded.Crop, tr("Normal", "Normal"), layout == PhoneCamera.LAYOUT_NORMAL,
                { useLayout(PhoneCamera.LAYOUT_NORMAL) }, Modifier.weight(1f))
            ChoiceTile(Icons.Rounded.AcUnit, tr("Cold pack in", "Pain de glace"), layout == PhoneCamera.LAYOUT_COLD_PACK,
                { useLayout(PhoneCamera.LAYOUT_COLD_PACK) }, Modifier.weight(1f))
        }
        Text(tr("Two crops: the case bends with a cold pack inside and moves the picture. Each keeps its own turn, levelling, crop and calibration; the settings below change the one selected.",
            "Deux rognages : le boîtier se déforme avec un pain de glace et déplace l'image. Chacun garde sa rotation, son niveau, son rognage et son étalonnage ; les réglages ci-dessous changent celui choisi."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        val current = preview
        val live = liveFrame?.takeIf { liveOn && !calibrating }
        val bitmap = remember(current, live) { (live?.jpeg ?: current?.jpeg)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
        // The live picture is the whole crop as the gateway frames it now, so the lines go on it as on an up-to-date still.
        val upToDate = live == null && current != null && current.settings.sameLayout(s)
        if (bitmap != null) {
            Box(Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height).background(Color.Black, MaterialTheme.shapes.medium)) {
                Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
                if (upToDate || live != null) PreviewOverlay(s, if (calibrating) marks else null)
                if (live != null) ClearFrame(live.clear)
            }
            if (live != null) Text(tr("Live picture of the whole crop. The live view on the map shows the box of the yellow, red and blue lines; the white frame is the part with no black corner, shown in manual control and in map sync.",
                "Image en direct de tout le rognage. La vue en direct sur la carte montre le cadre des lignes jaune, rouge et bleues ; le cadre blanc est la partie sans coin noir, montrée en conduite manuelle et dans la synchro de la carte."),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
            else if (!upToDate) Text(tr("Picture taken before the last change: refresh it.", "Image prise avant le dernier réglage : rafraîchissez-la."),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        } else Text(tr("No picture yet.", "Pas encore d'image."), style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        LubaCheckRow(title = tr("Live picture (about 2 a second)", "Image en direct (environ 2 par seconde)"), checked = liveOn, onCheckedChange = { liveOn = it })
        PrimaryPillButton(if (pending) tr("Waiting for the gateway…", "En attente de la passerelle…") else tr("Refresh the picture", "Rafraîchir l'image"),
            { ask() }, Modifier.fillMaxWidth(), enabled = !pending)
        message?.let { StatusNote(it, tone = NoteTone.WARNING) }

        if (!calibrating) {
            Text(tr("Make the picture upright, the right way round and level, then crop off the mirrored edges and anything that is not the view ahead (a crop below 0 %% widens that side). Yellow: horizon; red: %.2f m ahead of the bumper; blue: the band ahead.".format(Locale.ROOT, PhoneCamera.NEAR_AHEAD_M),
                "Mettez l'image droite, à l'endroit et de niveau, puis rognez les bords en miroir et ce qui n'est pas la vue devant (un rognage sous 0 %% élargit ce côté). Jaune : horizon ; rouge : %.2f m devant le pare-chocs ; bleu : la bande devant.".format(Locale.ROOT, PhoneCamera.NEAR_AHEAD_M)),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Turn 90°", "Tourner de 90°"), { change(s.copy(quarterTurns = s.quarterTurns + 1)) }, Modifier.weight(1f))
            }
            LubaCheckRow(title = tr("Mirror (the prism flips the picture)", "Miroir (le prisme inverse l'image)"), checked = s.mirror, onCheckedChange = { change(s.copy(mirror = it)) })
            Stepper(tr("Level", "Niveau"), "%+.1f°".format(Locale.ROOT, s.rollDeg), listOf(-5.0, -0.5, 0.5, 5.0)) { change(s.copy(rollDeg = s.rollDeg + it)) }
            Stepper(tr("Crop left", "Rogner à gauche"), pct(s.cropLeft), CROP_STEPS) { change(s.copy(cropLeft = s.cropLeft + it)) }
            Stepper(tr("Crop right", "Rogner à droite"), pct(s.cropRight), CROP_STEPS) { change(s.copy(cropRight = s.cropRight + it)) }
            Stepper(tr("Crop top", "Rogner en haut"), pct(s.cropTop), CROP_STEPS) { change(s.copy(cropTop = s.cropTop + it)) }
            Stepper(tr("Crop bottom", "Rogner en bas"), pct(s.cropBottom), CROP_STEPS) { change(s.copy(cropBottom = s.cropBottom + it)) }
        }
    }

    SettingsGroup(title = tr("Gateway camera calibration", "Étalonnage de la caméra passerelle")) {
        val g = s.geometry
        Text(if (g.calibrated) tr("Measured: horizon at %.0f %% of the height, lens %.2f m behind the bumper, %.2f m of ground across the picture at 1 m"
                .format(Locale.ROOT, g.horizon * 100, g.behindM, 1.0 / g.fx),
            "Mesuré : horizon à %.0f %% de la hauteur, objectif à %.2f m derrière le pare-chocs, %.2f m de sol sur la largeur de l'image à 1 m"
                .format(Locale.ROOT, g.horizon * 100, g.behindM, 1.0 / g.fx))
            else tr("Not measured: distances to what the camera sees are rough estimates until it is calibrated. Set up the picture first: changing it afterwards resets the calibration.",
                "Non mesurée : les distances de ce que voit la caméra sont des estimations grossières jusqu'à l'étalonnage. Réglez d'abord l'image : la modifier ensuite remet l'étalonnage à zéro."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        if (!calibrating) {
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Calibrate", "Étalonner"), { marks.clear(); message = null; calibrating = true }, Modifier.weight(1f), enabled = upToDate(preview, s))
                if (g.calibrated) SecondaryPillButton(tr("Back to estimates", "Revenir aux estimations"), {
                    change(s.copy(geometry = PhoneCamera.DEFAULT_GEOMETRY)) }, Modifier.weight(1f))
            }
        } else {
            InfoNote(tr("Mower stopped on flat, level ground. Put one mark at a time on the ground at the spot below (a cross of tape or a coin), measured from the middle of the front bumper, refresh the picture, then tap where the mark touches the ground.",
                "Robot arrêté sur un sol plat et de niveau. Posez un repère à la fois au sol à l'endroit indiqué (une croix de ruban ou une pièce), mesuré depuis le milieu du pare-chocs avant, rafraîchissez l'image, puis touchez là où le repère touche le sol."))
            val next = PHONE_SPOTS.getOrNull(marks.size)
            if (next != null) Text(tr("Mark ${marks.size + 1}/${PHONE_SPOTS.size}: %.1f m in front of the bumper%s".format(Locale.ROOT, next.first,
                    if (next.second == 0.0) ", straight ahead" else ", %.1f m to the right".format(Locale.ROOT, next.second)),
                "Repère ${marks.size + 1}/${PHONE_SPOTS.size} : %.1f m devant le pare-chocs%s".format(Locale.ROOT, next.first,
                    if (next.second == 0.0) ", droit devant" else ", %.1f m à droite".format(Locale.ROOT, next.second))),
                style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Undo the last", "Annuler le dernier"), { if (marks.isNotEmpty()) marks.removeAt(marks.size - 1) }, Modifier.weight(1f), enabled = marks.isNotEmpty())
                SecondaryPillButton(tr("Cancel", "Annuler"), { calibrating = false; marks.clear() }, Modifier.weight(1f))
            }
            if (next == null) PrimaryPillButton(tr("Save the calibration", "Enregistrer l'étalonnage"), {
                val (fitted, refusal) = CameraGeometry.fit(marks.toList(), PhoneCamera.MAX_BEHIND_M)
                if (fitted != null) {
                    change(s.copy(geometry = fitted)); calibrating = false; marks.clear()
                    message = tr("Calibration saved and sent to the gateway.", "Étalonnage enregistré et envoyé à la passerelle.")
                } else message = refusal
            }, Modifier.fillMaxWidth())
        }
    }
}

private val CROP_STEPS = listOf(-0.05, -0.01, 0.01, 0.05)
private fun pct(v: Double) = "%.0f %%".format(Locale.ROOT, v * 100)
private fun upToDate(preview: PhoneCamera.Preview?, s: PhoneCameraSettings) = preview != null && preview.settings.sameLayout(s)

/** A setting with its value and buttons that add each of [steps]. */
@Composable
private fun Stepper(label: String, value: String, steps: List<Double>, onStep: (Double) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        steps.filter { it < 0 }.forEach { step -> TextButton({ onStep(step) }) { Text(fmt(step)) } }
        Text(value, style = MaterialTheme.typography.titleSmall, color = MammotionColors.Value)
        steps.filter { it > 0 }.forEach { step -> TextButton({ onStep(step) }) { Text(fmt(step)) } }
    }
}

/** Step label: crop steps (fractions up to 5 %) in percent, level steps in degrees. */
private fun fmt(step: Double): String = if (abs(step) <= 0.05) "%+.0f".format(Locale.ROOT, step * 100) else "%+.1f".format(Locale.ROOT, step)

/** The part of a live picture shown by the live views ([PhoneCamera.Live.clear]), framed in white. */
@Composable
private fun BoxScope.ClearFrame(clear: FloatArray) {
    Canvas(Modifier.matchParentSize()) {
        val at = Offset(clear[0] * size.width, clear[1] * size.height)
        val box = Size(clear[2] * size.width, clear[3] * size.height)
        drawRect(Color.Black.copy(alpha = 0.6f), at, box, style = Stroke(6f))
        drawRect(Color.White, at, box, style = Stroke(3f))
    }
}

/**
 * Lines over an up-to-date still or the live picture: horizon, the near row and the band ahead ([PhoneCamera.rules]); during the calibration,
 * taps add [marks] (fractions of the picture) for the next spot.
 */
@Composable
private fun BoxScope.PreviewOverlay(s: PhoneCameraSettings, marks: MutableList<CameraGeometry.Companion.Mark>?) {
    val rules = PhoneCamera.rules(s.geometry)
    val tap = if (marks == null) Modifier else Modifier.pointerInput(Unit) {
        detectTapGestures { at ->
            val spot = PHONE_SPOTS.getOrNull(marks.size) ?: return@detectTapGestures
            val x = at.x / size.width; val y = at.y / size.height
            if (x in 0f..1f && y in 0f..1f) marks += CameraGeometry.Companion.Mark(spot.first, spot.second, x.toDouble(), y.toDouble())
        }
    }
    Canvas(Modifier.matchParentSize().then(tap)) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
        fun hLine(y: Float, color: Color) = drawLine(color, Offset(0f, y * size.height), Offset(size.width, y * size.height), 3f, pathEffect = dash)
        fun vLine(x: Float) = drawLine(Color(0xFF42A5F5), Offset(x * size.width, rules.horizon * size.height), Offset(x * size.width, size.height), 3f, pathEffect = dash)
        hLine(rules.horizon, Color(0xFFFFC107))
        hLine(rules.nearBottom, Color(0xFFEF5350))
        vLine(rules.aheadLeft); vLine(rules.aheadRight)
        marks?.forEach { m ->
            val at = Offset(m.x.toFloat() * size.width, m.y.toFloat() * size.height)
            drawCircle(Color.Black, 9f, at); drawCircle(Color(0xFFFFC107), 6f, at)
        }
    }
}
