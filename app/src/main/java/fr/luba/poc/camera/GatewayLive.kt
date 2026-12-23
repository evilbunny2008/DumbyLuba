package fr.luba.poc.camera

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.vision.PhoneCamera
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * Live picture from the gateway phone's own camera, in place of the Mammotion cloud stream: while [wanted], this
 * screen holds the live request ([PhoneCamera.holdLive]) and repeats it over the gateway link every
 * [PhoneCamera.LIVE_KEEPALIVE_MS]; the gateway sends about two stills a second and stops on its own
 * [PhoneCamera.LIVE_HOLD_MS] after the last request, so a pilot that goes away never leaves it streaming.
 */
@Composable
fun GatewayLiveFeed(robot: RobotBle, wanted: Boolean) {
    LaunchedEffect(wanted) {
        if (!wanted) return@LaunchedEffect
        PhoneCamera.holdLive(true)
        try {
            while (true) { robot.pushPhoneCamera(); delay(PhoneCamera.LIVE_KEEPALIVE_MS.milliseconds) }
        } finally {
            PhoneCamera.holdLive(false)
            if (!PhoneCamera.liveWanted) robot.pushPhoneCamera()
        }
    }
}

/** The last live picture from the gateway phone, fitted in [modifier]; nothing while there is none. */
@Composable
fun GatewayLiveImage(modifier: Modifier, scale: ContentScale = ContentScale.Fit) {
    val live by PhoneCamera.live.collectAsStateWithLifecycle()
    val bitmap = remember(live) { live?.let { BitmapFactory.decodeByteArray(it.jpeg, 0, it.jpeg.size)?.asImageBitmap() } }
    if (bitmap != null) Image(bitmap, contentDescription = null, contentScale = scale, modifier = modifier)
}

/** A recent live picture from the gateway phone is at hand (checked twice a second). */
@Composable
fun gatewayLiveFresh(): Boolean {
    val fresh by produceState(PhoneCamera.freshLive() != null) {
        while (true) { value = PhoneCamera.freshLive() != null; delay(500.milliseconds) }
    }
    return fresh
}

/**
 * Shape for the live view from the gateway phone: its picture's own, so it fills the view without black bands,
 * kept between square and [MAX_LIVE_ASPECT] (the rest is cut by [ContentScale.Crop]); 16:9 until a picture comes.
 */
@Composable
fun gatewayLiveAspect(): Float {
    val live by PhoneCamera.live.collectAsStateWithLifecycle()
    return liveAspect(live?.width ?: 0, live?.height ?: 0)
}

internal fun liveAspect(width: Int, height: Int): Float =
    if (width <= 0 || height <= 0) 16f / 9f else (width.toFloat() / height).coerceIn(1f, MAX_LIVE_ASPECT)

private const val MAX_LIVE_ASPECT = 2.4f
