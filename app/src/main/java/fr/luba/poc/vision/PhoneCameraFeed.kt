package fr.luba.poc.vision

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.luba.poc.Clock
import fr.luba.poc.i18n.tr
import fr.luba.poc.quietly
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Turns, flips, levels and crops a camera picture as [PhoneCameraSettings] say ([PhoneCamera.window]). */
object PhoneFrameProcessor {
    fun process(src: Bitmap, s: PhoneCameraSettings, maxSide: Int = PhoneCamera.MAX_SIDE): Bitmap {
        val win = PhoneCamera.window(src.width, src.height, s)
        val k = min(1.0, maxSide / max(win.width, win.height))
        val outW = max(1, (win.width * k).roundToInt()); val outH = max(1, (win.height * k).roundToInt())
        val m = Matrix().apply {
            postTranslate(-src.width / 2f, -src.height / 2f)
            postRotate(90f * s.quarterTurns)
            if (s.mirror) postScale(-1f, 1f)
            postRotate(s.rollDeg.toFloat())
            postTranslate(-win.centerX.toFloat(), -win.centerY.toFloat())
            postScale(k.toFloat(), k.toFloat())
            postTranslate(outW / 2f, outH / 2f)
        }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** [out] (a [process]ed frame) cut to the part the camera really sees ([PhoneCamera.clearWindow]), as a JPEG. */
    fun clearJpeg(out: Bitmap, srcWidth: Int, srcHeight: Int, s: PhoneCameraSettings): ByteArray {
        val win = PhoneCamera.window(srcWidth, srcHeight, s)
        val clear = PhoneCamera.clearWindow(srcWidth, srcHeight, s)
        val k = out.width / win.width
        val x = ((clear.centerX - clear.width / 2 - (win.centerX - win.width / 2)) * k).roundToInt().coerceIn(0, out.width - 1)
        val y = ((clear.centerY - clear.height / 2 - (win.centerY - win.height / 2)) * k).roundToInt().coerceIn(0, out.height - 1)
        val w = (clear.width * k).roundToInt().coerceIn(1, out.width - x)
        val h = (clear.height * k).roundToInt().coerceIn(1, out.height - y)
        if (x == 0 && y == 0 && w == out.width && h == out.height) return jpeg(out)
        val part = Bitmap.createBitmap(out, x, y, w, h)
        return try { jpeg(part) } finally { if (part !== out) part.recycle() }
    }

    fun jpeg(bitmap: Bitmap, quality: Int = 85): ByteArray =
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
}

/**
 * Gateway: this phone's back camera while [active] (a drive with the phone camera chosen, or a pilot's preview),
 * analysed without any preview on screen. Frames go to [PhoneCamera.frame], at most every [PhoneCamera.FRAME_GAP_MS].
 * Bound to the screen's lifecycle: with the gateway app in the background the frames stop, and the watch's
 * lost-image rule stops a drive as it does when the robot's stream drops.
 */
@Composable
fun PhoneCameraFeed(active: Boolean) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    DisposableEffect(active) {
        if (!active) return@DisposableEffect onDispose { }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            PhoneCamera.failed(tr("Camera permission not granted on the gateway", "Permission caméra non accordée sur la passerelle"))
            return@DisposableEffect onDispose { }
        }
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "phone-camera").apply { isDaemon = true } }
        var lastAt = 0L
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setResolutionSelector(ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(ResolutionStrategy(Size(960, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                .build())
            .build()
        analysis.setAnalyzer(executor) { image ->
            try {
                val now = Clock.now()
                if (now - lastAt < PhoneCamera.FRAME_GAP_MS) return@setAnalyzer
                lastAt = now
                val raw = image.toBitmap()
                val settings = PhoneCamera.settings.value
                val rawWidth = raw.width; val rawHeight = raw.height
                val out = try { PhoneFrameProcessor.process(raw, settings) } finally { raw.recycle() }
                try {
                    PhoneCamera.frame(PhoneFrameProcessor.jpeg(out), now, GatewayVision.photoSender) {
                        PhoneFrameProcessor.clearJpeg(out, rawWidth, rawHeight, settings)
                    }
                } finally { out.recycle() }
            } catch (error: Throwable) {
                // A bad frame must never take the gateway app (and the robot link) down.
                PhoneCamera.failed(tr("Camera frame failed: ${error.message ?: error.javaClass.simpleName}",
                    "Image de la caméra en échec : ${error.message ?: error.javaClass.simpleName}"))
            } finally { image.close() }
        }
        var provider: ProcessCameraProvider? = null
        var disposed = false
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (disposed) return@addListener
            val cameras = runCatching { future.get() }.getOrNull()
            if (cameras == null) { PhoneCamera.failed(tr("Camera unavailable", "Caméra indisponible")); return@addListener }
            provider = cameras
            runCatching { cameras.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, analysis); PhoneCamera.opened() }
                .onFailure { PhoneCamera.failed(tr("Camera not opened: ${it.message ?: it.javaClass.simpleName}", "Caméra non ouverte : ${it.message ?: it.javaClass.simpleName}")) }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            quietly { provider?.unbind(analysis) }
            analysis.clearAnalyzer()
            executor.shutdown()
            PhoneCamera.closed()
        }
    }
}
