package fr.luba.poc.vision

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.mutableStateOf
import fr.luba.poc.ui.components.SecondaryPillButton
import android.graphics.BitmapFactory
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.luba.poc.Clock
import fr.luba.poc.auth.CloudUi
import fr.luba.poc.auth.CloudViewModel
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.camera.CameraController
import fr.luba.poc.camera.CameraSnapshot
import fr.luba.poc.camera.stopCamera
import fr.luba.poc.i18n.tr
import fr.luba.poc.quietly
import fr.luba.poc.ui.components.InfoNote
import fr.luba.poc.ui.components.KeyValueRow
import fr.luba.poc.ui.components.LubaCheckRow
import fr.luba.poc.ui.components.NoteTone
import fr.luba.poc.ui.components.SettingsGroup
import fr.luba.poc.ui.components.StatusNote
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.graphics.Bitmap

/** Minimum gap between two stream requests of the gateway (a refused token is not retried in a loop). */
private const val REQUEST_GAP_MS = 30_000L
/** The robot's front camera (Agora uid 1). */
private const val FRONT_CAMERA = 1

private fun thermal(context: Context): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0 else 0

/**
 * Gateway side of [GatewayVision], always composed on the gateway phone: requests the robot's camera stream while the
 * watch wants it (shown by [fr.luba.poc.camera.CameraHost]'s thumbnail, which must stay on screen to decode), analyses
 * snapshots at [GatewayVision.intervalMs] and stops the stream once the watch no longer wants it.
 */
@Composable
fun GatewayVisionHost(robot: RobotBle, cloud: CloudViewModel, cloudState: CloudUi) {
    val context = LocalContext.current
    val vision by GatewayVision.status.collectAsStateWithLifecycle()
    val camera = cloudState.camera
    val playing = camera.credentials != null
    // This phone's own camera through its prism ([PhoneCamera]) in place of the robot's stream, when chosen.
    val phone by PhoneCamera.settings.collectAsStateWithLifecycle()
    val previewing by PhoneCamera.previewing.collectAsStateWithLifecycle()
    val streaming by PhoneCamera.streaming.collectAsStateWithLifecycle()
    val usePhone = phone.usePhone
    val phoneActive = previewing || streaming || (usePhone && vision.wanted)
    PhoneCameraFeed(phoneActive)
    var lastRequest by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        GatewayVision.load(context)
        PhoneCamera.load(context)
        while (true) { GatewayVision.tick(); PhoneCamera.tick(); delay(250.milliseconds) }
    }
    LaunchedEffect(vision.wanted, cloudState.connected, playing, camera.busy, usePhone) {
        if (vision.wanted && !usePhone && cloudState.connected && !playing && !camera.busy) {
            val wait = lastRequest + REQUEST_GAP_MS - Clock.now()
            if (wait > 0) delay(wait.milliseconds)
            lastRequest = Clock.now()
            CameraController.select(FRONT_CAMERA)
            cloud.requestCamera()
        } else if ((!vision.wanted || usePhone) && (playing || camera.busy) && !CameraController.pageVisible) {
            stopCamera(robot, cloud, cloud.state.value)
        }
    }
    val feeding = if (usePhone) phoneActive else playing
    LaunchedEffect(vision.wanted, feeding, usePhone) {
        if (!vision.wanted || !feeding) { GatewayVision.streamLost(); return@LaunchedEffect }
        val detector = withContext(Dispatchers.Default) { runCatching { ObstacleDetector.create(context) } }.getOrElse {
            GatewayVision.failed(tr("Detector not loaded: ${it.message ?: it.javaClass.simpleName}", "Détecteur non chargé : ${it.message ?: it.javaClass.simpleName}"))
            return@LaunchedEffect
        }
        // The cart model, watch only ([CartDetector]): if it cannot load or run, the obstacle watch carries on without it.
        var cart = withContext(Dispatchers.Default) { runCatching { CartDetector.create(context) }.getOrNull() }
        // Any failure of the analysis ends the watch with its reason: it must never take the gateway app (and with it
        // the robot's Bluetooth link) down, as on 2026-12-02 19:26 and 19:30.
        try {
            var lastPhoneAt = 0L
            while (true) {
                delay(GatewayVision.intervalMs(thermal(context)).milliseconds)
                val shot = if (usePhone) {
                    // A frame not yet analysed: none new (camera closed, app in the background) leaves the watch's
                    // lost-image rule to stop a drive.
                    val frame = PhoneCamera.latest?.takeIf { it.at > lastPhoneAt } ?: continue
                    lastPhoneAt = frame.at
                    CameraSnapshot(frame.jpeg, frame.at, 0L)
                } else {
                    if (CameraController.firstFrameAt == null) continue
                    CameraController.snapshot() ?: continue
                }
                if (shot.jpeg.isEmpty()) continue
                withContext(Dispatchers.Default) {
                    val bitmap = BitmapFactory.decodeByteArray(shot.jpeg, 0, shot.jpeg.size) ?: return@withContext
                    val armed = GatewayVision.status.value.armed
                    var cartMs = 0L
                    val (found, pixels, cartSeen) = try {
                        val c = if (armed) cart?.let { model ->
                            runCatching { model.detect(bitmap).also { cartMs = model.lastMs } }
                                .getOrElse { quietly { model.close() }; cart = null; null }
                        } else null
                        Triple(detector.detect(bitmap), pixels(bitmap), c)
                    } finally { bitmap.recycle() }
                    GatewayVision.cart(context, cartSeen, shot.jpeg, cartMs)
                    GatewayVision.frame(context, found, shot.frameAt?.takeIf { it > 0 } ?: Clock.now(), shot.jpeg, detector.lastMs,
                        luma = GatewayVision.meanLuma(pixels.first, step = 7))
                    // "Seek weeds" mowing: green plants on the gravel, placed and sent to the pilot ([WeedScan]).
                    if (PathAhead.seekWeeds) GatewayVision.weeds(WeedScan.blobs(pixels.first, pixels.second, pixels.first.size / pixels.second,
                        PhoneCamera.watchGeometry().horizon))
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            GatewayVision.failed(tr("Analysis stopped: ${error.message ?: error.javaClass.simpleName}", "Analyse arrêtée : ${error.message ?: error.javaClass.simpleName}"))
        } finally { quietly { detector.close() }; quietly { cart?.close() } }
    }
}

/** ARGB pixels of [bitmap] and its width. */
private fun pixels(bitmap: Bitmap): Pair<IntArray, Int> {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return pixels to bitmap.width
}

/** Gateway home card: switch, account requirement and the watch's state. */
@Composable
fun GatewayVisionCard(cloudConnected: Boolean) {
    val context = LocalContext.current
    val vision by GatewayVision.status.collectAsStateWithLifecycle()
    val phone by PhoneCamera.settings.collectAsStateWithLifecycle()
    val phoneProblem by PhoneCamera.problem.collectAsStateWithLifecycle()
    var permitted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it }
    SettingsGroup(title = tr("Camera obstacle watch", "Surveillance d'obstacles par caméra")) {
        LubaCheckRow(title = tr("Avoid obstacles the camera sees", "Éviter les obstacles vus par la caméra"),
            checked = vision.enabled, onCheckedChange = { GatewayVision.setEnabled(context, it) })
        KeyValueRow(tr("Camera", "Caméra"), if (phone.usePhone) tr("This phone, through the prism (set on the pilot)", "Ce téléphone, par le prisme (réglé sur le pilote)")
            else tr("Robot's front camera", "Caméra avant du robot"))
        if (phone.usePhone && !permitted) {
            StatusNote(tr("This phone's camera needs the camera permission.", "La caméra de ce téléphone a besoin de l'autorisation caméra."), tone = NoteTone.WARNING)
            SecondaryPillButton(tr("Allow the camera", "Autoriser la caméra"), { askPermission.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth())
        }
        phoneProblem?.let { StatusNote(it, tone = NoteTone.WARNING) }
        if (vision.enabled && !phone.usePhone && !cloudConnected) StatusNote(tr("Sign in to the Mammotion account on this phone (Me tab): the camera stream comes through it.",
            "Connectez le compte Mammotion sur ce téléphone (onglet Moi) : le flux caméra passe par lui."), tone = NoteTone.WARNING)
        if (vision.enabled) {
            KeyValueRow(tr("State", "État"), vision.text)
            if (vision.live) KeyValueRow(tr("Analysis", "Analyse"), "${vision.inferenceMs} ms")
            vision.lastStop?.let { KeyValueRow(tr("Last stop", "Dernier arrêt"), it) }
            if (GatewayVision.plannedSkipped > 0) KeyValueRow(tr("Saved furniture passed", "Meubles connus passés"), "${GatewayVision.plannedSkipped}")
            if (GatewayVision.besideSkipped > 0) KeyValueRow(tr("Objects beside the route", "Objets à côté du trajet"), "${GatewayVision.besideSkipped}")
            if (GatewayVision.plantsSkipped > 0) KeyValueRow(tr("Plants driven through", "Plantes traversées"), "${GatewayVision.plantsSkipped}")
            if (GatewayVision.cartSeen > 0 || GatewayVision.cartBest > 0f) KeyValueRow(tr("Cart model (watch only)", "Modèle chariot (observation)"),
                "${GatewayVision.cartSeen} · max ${"%.2f".format(java.util.Locale.ROOT, GatewayVision.cartBest)}")
            if (GatewayVision.outsideSkipped > 0) KeyValueRow(tr("Objects outside the outline being recorded", "Objets hors du contour enregistré"), "${GatewayVision.outsideSkipped}")
        }
        InfoNote(tr("During the pilot's automatic drives (routes, drives to a point, map sync) this phone watches the robot's front camera. An object close ahead pauses the robot and the pilot asks, with the frame, whether to ignore it or go round it (no answer: it goes round). A person or animal, or the image lost while driving, pauses it until the way is clear. Drives to a point stop. The robot's own sensors still apply.",
            "Pendant les trajets automatiques du pilote (parcours, trajets vers un point, synchronisation de carte), ce téléphone surveille la caméra avant du robot. Un objet proche devant met le robot en pause et le pilote demande, avec l'image, s'il faut l'ignorer ou le contourner (sans réponse : il le contourne). Une personne ou un animal, ou l'image perdue en roulant, le met en pause jusqu'à ce que la voie soit libre. Les trajets vers un point s'arrêtent. Les capteurs du robot restent actifs."),
            Modifier.fillMaxWidth())
    }
}
