package fr.luba.poc.camera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import fr.luba.poc.Clock
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.i18n.tr
import fr.luba.poc.vision.PhoneCamera
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * Obstacle photo with the gateway phone's own camera ([ObstaclePhotoUi.CAMERA_GATEWAY]): once the robot is still after
 * its back-off, a still is asked over the gateway link (as for the Camera page's preview) and kept when it arrives.
 * The gateway opens its camera for it and sends the still once the exposure has settled, so it shows the robot stopped.
 */
@Composable
internal fun GatewayObstaclePhoto(robot: RobotBle, request: ObstaclePhotoRequest?) {
    LaunchedEffect(request?.id, request?.readyAt) {
        val r = request?.takeIf { it.camera == ObstaclePhotoUi.CAMERA_GATEWAY } ?: return@LaunchedEffect
        val readyAt = r.readyAt ?: return@LaunchedEffect
        val deadline = readyAt + ObstaclePhotoUi.HOLD_MS - 500
        val before = PhoneCamera.preview.value
        var askedAt = 0L
        var sent = false
        while (Clock.now() < deadline) {
            val now = Clock.now()
            val shot = PhoneCamera.preview.value
            if (sent && shot != null && shot !== before) {
                robot.obstaclePhotoCaptured(r.id, shot.jpeg, ObstaclePhotoUi.CAMERA_GATEWAY,
                    ObstaclePhotoTiming(fresh = true, afterStopMs = now - readyAt))
                return@LaunchedEffect
            }
            // Asked again if nothing came (a request lost with a Wi-Fi drop).
            if (now - askedAt >= RETRY_MS) {
                PhoneCamera.requestPreview()
                if (robot.pushPhoneCamera()) { sent = true; askedAt = now }
                else if (!sent && now - readyAt > RETRY_MS) {
                    robot.obstaclePhotoFailed(r.id, tr("gateway not connected", "passerelle non connectée")); return@LaunchedEffect
                }
            }
            delay(200.milliseconds)
        }
        robot.obstaclePhotoFailed(r.id, tr("no picture from the gateway phone within ${ObstaclePhotoUi.HOLD_MS / 1000} s",
            "aucune image du téléphone passerelle en ${ObstaclePhotoUi.HOLD_MS / 1000} s"))
    }
}

private const val RETRY_MS = 6_000L
