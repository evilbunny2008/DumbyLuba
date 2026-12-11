package fr.luba.poc.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.ByteArrayOutputStream
import java.util.Locale

/** The stop frame with its detection drawn on it (box, label, score), at most [MAX_WIDTH] wide; the frame as is if it cannot be decoded. */
object VisionPhotoMark {
    const val MAX_WIDTH = 960

    fun mark(jpeg: ByteArray, detection: Detection): ByteArray = runCatching {
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return jpeg
        val scale = minOf(1f, MAX_WIDTH.toFloat() / decoded.width)
        val bitmap = (if (scale < 1f) Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
            else decoded).copy(Bitmap.Config.ARGB_8888, true)
        val w = bitmap.width.toFloat(); val h = bitmap.height.toFloat()
        val canvas = Canvas(bitmap)
        val stroke = maxOf(3f, w / 240f)
        val box = Paint().apply { color = Color.RED; style = Paint.Style.STROKE; strokeWidth = stroke; isAntiAlias = true }
        canvas.drawRect(detection.left * w, detection.top * h, detection.right * w, detection.bottom * h, box)
        val text = "${detection.label} ${String.format(Locale.ROOT, "%.0f", detection.score * 100)} %"
        val paint = Paint().apply { color = Color.WHITE; textSize = maxOf(18f, w / 30f); isAntiAlias = true }
        val back = Paint().apply { color = Color.RED }
        val tx = detection.left * w
        val ty = (detection.top * h - stroke).coerceAtLeast(paint.textSize + 4)
        canvas.drawRect(tx, ty - paint.textSize - 4, tx + paint.measureText(text) + 8, ty + 4, back)
        canvas.drawText(text, tx + 4, ty, paint)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        out.toByteArray()
    }.getOrDefault(jpeg)
}
