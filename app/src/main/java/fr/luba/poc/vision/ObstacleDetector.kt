package fr.luba.poc.vision

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor

/**
 * EfficientDet-Lite0 (COCO, int8, `assets/vision`) run by the TensorFlow Lite interpreter on the gateway's CPU.
 *
 * The model ends with its own detection post-processing: four outputs, boxes `[1, N, 4]` (ymin, xmin, ymax, xmax,
 * normalised), classes `[1, N]`, scores `[1, N]` and count `[1]`. They are told apart by shape and values rather than
 * by order, which differs between exports.
 */
class ObstacleDetector private constructor(private val interpreter: Interpreter, private val labels: List<String>) : AutoCloseable {
    private val input = interpreter.getInputTensor(0)
    private val side = input.shape()[1]
    private val quantised = input.dataType() == DataType.UINT8 || input.dataType() == DataType.INT8
    private val buffer = ByteBuffer.allocateDirect(side * side * 3 * if (quantised) 1 else 4).order(ByteOrder.nativeOrder())
    private val pixels = IntArray(side * side)
    /** Output buffers sized from the tensors themselves: never a shape mismatch at run time. */
    private val outputs = (0 until interpreter.outputTensorCount).associateWith { i ->
        ByteBuffer.allocateDirect(interpreter.getOutputTensor(i).numBytes()).order(ByteOrder.nativeOrder())
    }

    init {
        // 2026-12-02 19:26: the first model (raw anchors, [1, 19206, 90]) crashed the gateway app and its robot link.
        // Only a model with its own post-processing is accepted, checked once here.
        val shapes = (0 until interpreter.outputTensorCount).map { interpreter.getOutputTensor(it) }
        check(shapes.size == 4 && shapes.all { it.dataType() == DataType.FLOAT32 } && shapes.count { it.numElements() == 1 } == 1 &&
            shapes.any { t -> t.shape().lastOrNull() == 4 && shapes.count { it.numElements() * 4 == t.numElements() } == 2 }) {
            "Unsupported detection model outputs: " + shapes.joinToString { it.shape().contentToString() }
        }
    }
    /** Duration of the last inference, ms. */
    var lastMs = 0L
        private set

    /** Objects in [frame] (any size: scaled to the model input), boxes normalised to the frame. */
    fun detect(frame: Bitmap): List<Detection> {
        val scaled = if (frame.width == side && frame.height == side) frame else frame.scale(side, side)
        scaled.getPixels(pixels, 0, side, 0, 0, side, side)
        if (scaled !== frame) scaled.recycle()
        buffer.rewind()
        for (p in pixels) {
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            if (quantised) { buffer.put(r.toByte()); buffer.put(g.toByte()); buffer.put(b.toByte()) }
            else { buffer.putFloat((r - 127.5f) / 127.5f); buffer.putFloat((g - 127.5f) / 127.5f); buffer.putFloat((b - 127.5f) / 127.5f) }
        }
        buffer.rewind()
        val start = System.nanoTime()
        outputs.values.forEach { it.rewind() }
        interpreter.runForMultipleInputsOutputs(arrayOf(buffer), outputs.mapValues { it.value as Any })
        lastMs = (System.nanoTime() - start) / 1_000_000
        return decode(outputs.values.map { out -> out.rewind(); FloatArray(out.capacity() / 4).also { out.asFloatBuffer().get(it) } }, labels)
    }

    override fun close() = interpreter.close()

    companion object {
        const val MODEL = "vision/efficientdet_lite0.tflite"
        const val LABELS = "vision/coco_labels.txt"

        fun create(context: Context, threads: Int = 2): ObstacleDetector {
            val bytes = context.assets.open(MODEL).use { it.readBytes() }
            val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); rewind() }
            val labels = context.assets.open(LABELS).bufferedReader().readLines()
            val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(threads))
            return try {
                // One run on a blank frame: a model that cannot run fails here, before any drive relies on it.
                ObstacleDetector(interpreter, labels).also { detector ->
                    val blank = createBitmap(64, 64)
                    try { detector.detect(blank) } finally { blank.recycle() }
                }
            } catch (refused: Exception) { interpreter.close(); throw refused }
        }

        /**
         * Detections from the model's flattened outputs: the one 4·N long holds the boxes, among the N long ones the
         * classes are whole numbers and the scores lie in 0..1; the single value is the count.
         */
        fun decode(outputs: List<FloatArray>, labels: List<String>): List<Detection> {
            val count = outputs.firstOrNull { it.size == 1 }?.get(0)?.toInt()
            val rest = outputs.filter { it.size > 1 }
            val boxes = rest.firstOrNull { o -> rest.any { it.size * 4 == o.size } } ?: return emptyList()
            val n = boxes.size / 4
            val lists = rest.filter { it.size == n }
            if (lists.size < 2) return emptyList()
            val used = minOf(n, count ?: n)
            // Scores of the reported detections are fractions; classes are whole numbers.
            val classes = lists.firstOrNull { l -> (0 until used).all { l[it] == floor(l[it]) } } ?: lists[0]
            val scores = lists.first { it !== classes }
            return (0 until used).mapNotNull { i ->
                val label = labels.getOrNull(classes[i].toInt())?.takeIf { it.isNotBlank() && it != "???" } ?: return@mapNotNull null
                Detection(label, scores[i], boxes[i * 4 + 1].coerceIn(0f, 1f), boxes[i * 4].coerceIn(0f, 1f),
                    boxes[i * 4 + 3].coerceIn(0f, 1f), boxes[i * 4 + 2].coerceIn(0f, 1f))
            }
        }
    }
}
