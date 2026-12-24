package fr.luba.poc.camera

import android.graphics.Bitmap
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
import kotlin.math.roundToInt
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

/**
 * The last live picture from the gateway phone, cut to its part with no black corner ([PhoneCamera.Live.clear]) and
 * fitted in [modifier]; nothing while there is none.
 */
@Composable
fun GatewayLiveImage(modifier: Modifier, scale: ContentScale = ContentScale.Fit) {
    val live by PhoneCamera.live.collectAsStateWithLifecycle()
    val bitmap = remember(live) { live?.let(::clearBitmap)?.asImageBitmap() }
    if (bitmap != null) Image(bitmap, contentDescription = null, contentScale = scale, modifier = modifier)
}

private fun clearBitmap(live: PhoneCamera.Live): Bitmap? {
    val whole = BitmapFactory.decodeByteArray(live.jpeg, 0, live.jpeg.size) ?: return null
    val (x, y, w, h) = clearPixels(whole.width, whole.height, live.clear)
    if (x == 0 && y == 0 && w == whole.width && h == whole.height) return whole
    return Bitmap.createBitmap(whole, x, y, w, h).also { if (it !== whole) whole.recycle() }
}

/** [clear] fractions as pixels of a [width] × [height] picture: x, y, width, height, always inside it. */
internal fun clearPixels(width: Int, height: Int, clear: FloatArray): List<Int> {
    val x = (clear[0] * width).roundToInt().coerceIn(0, width - 1)
    val y = (clear[1] * height).roundToInt().coerceIn(0, height - 1)
    return listOf(x, y, (clear[2] * width).roundToInt().coerceIn(1, width - x), (clear[3] * height).roundToInt().coerceIn(1, height - y))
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
    return liveAspect(live?.clearWidth?.roundToInt() ?: 0, live?.clearHeight?.roundToInt() ?: 0)
}

internal fun liveAspect(width: Int, height: Int): Float =
    if (width <= 0 || height <= 0) 16f / 9f else (width.toFloat() / height).coerceIn(1f, MAX_LIVE_ASPECT)

private const val MAX_LIVE_ASPECT = 2.4f
