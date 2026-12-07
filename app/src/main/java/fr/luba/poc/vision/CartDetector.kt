package fr.luba.poc.vision

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp

/**
 * The garden cart (2026-12-06): a one-class detector trained on the PC (MediaPipe Model Maker, MobileNet multi-avg,
 * 256×256 float) from 200 frames of the cart taken by the robot on the slab, lawn, pavers and paver edge, plus cart-free
 * frames of the yard. The user wants it driven round, not stopped for; it "moves about depending where it was left".
 *
 * WATCH ONLY for now: [GatewayVision.cart] logs what it scores, nothing drives on it, until real mowing shows how often
 * it false-alarms (held-back test: carts ≥ 0.69, cart-free ≤ 0.59).
 *
 * Unlike [ObstacleDetector]'s model this one has no post-processing of its own: two raw outputs, box encodings
 * `[1, N, 4]` (y, x, h, w against the anchors in [ANCHORS]) and class logits `[1, N, 2]` (background, cart). Only the
 * best anchor is decoded ([best]): one cart at a time is all the watch needs.
 */
class CartDetector private constructor(private val interpreter: Interpreter, private val anchors: FloatArray) : AutoCloseable {
    private val side = interpreter.getInputTensor(0).shape()[1]
    private val buffer = ByteBuffer.allocateDirect(side * side * 3 * 4).order(ByteOrder.nativeOrder())
    private val pixels = IntArray(side * side)
    private val boxIndex: Int
    private val logitIndex: Int
    private val boxes: ByteBuffer
    private val logits: ByteBuffer

    init {
        val outs = (0 until interpreter.outputTensorCount).map { interpreter.getOutputTensor(it) }
        val n = anchors.size / 4
        boxIndex = outs.indexOfFirst { it.shape().contentEquals(intArrayOf(1, n, 4)) }
        logitIndex = outs.indexOfFirst { it.shape().contentEquals(intArrayOf(1, n, 2)) }
        check(outs.size == 2 && boxIndex >= 0 && logitIndex >= 0 && outs.all { it.dataType() == DataType.FLOAT32 } &&
            interpreter.getInputTensor(0).dataType() == DataType.FLOAT32) {
            "Unsupported cart model: " + outs.joinToString { it.shape().contentToString() }
        }
        boxes = ByteBuffer.allocateDirect(outs[boxIndex].numBytes()).order(ByteOrder.nativeOrder())
        logits = ByteBuffer.allocateDirect(outs[logitIndex].numBytes()).order(ByteOrder.nativeOrder())
    }

    var lastMs = 0L
        private set

    /** The most cart-like box in [frame] (squashed to the model's square input, as in training), null if none decodes. */
    fun detect(frame: Bitmap): Detection? {
        val scaled = if (frame.width == side && frame.height == side) frame else frame.scale(side, side)
        scaled.getPixels(pixels, 0, side, 0, 0, side, side)
        if (scaled !== frame) scaled.recycle()
        buffer.rewind()
        for (p in pixels) {
            buffer.putFloat((((p shr 16) and 255) - 127.5f) / 127.5f)
            buffer.putFloat((((p shr 8) and 255) - 127.5f) / 127.5f)
            buffer.putFloat(((p and 255) - 127.5f) / 127.5f)
        }
        buffer.rewind(); boxes.rewind(); logits.rewind()
        val start = System.nanoTime()
        interpreter.runForMultipleInputsOutputs(arrayOf(buffer), mapOf(boxIndex to boxes as Any, logitIndex to logits as Any))
        lastMs = (System.nanoTime() - start) / 1_000_000
        boxes.rewind(); logits.rewind()
        val b = FloatArray(boxes.capacity() / 4).also { boxes.asFloatBuffer().get(it) }
        val l = FloatArray(logits.capacity() / 4).also { logits.asFloatBuffer().get(it) }
        return best(b, l, anchors)
    }

    override fun close() = interpreter.close()

    companion object {
        const val MODEL = "vision/cart.tflite"
        const val ANCHORS = "vision/cart_anchors.bin"
        const val LABEL = "cart"

        fun create(context: Context, threads: Int = 2): CartDetector {
            val bytes = context.assets.open(MODEL).use { it.readBytes() }
            val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); rewind() }
            val raw = context.assets.open(ANCHORS).use { it.readBytes() }
            val anchors = FloatArray(raw.size / 4).also { ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
            val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(threads))
            return try {
                CartDetector(interpreter, anchors).also { detector ->
                    val blank = createBitmap(64, 64)
                    try { detector.detect(blank) } finally { blank.recycle() }
                }
            } catch (refused: Exception) { interpreter.close(); throw refused }
        }

        /**
         * Best anchor of raw outputs: [boxes] (ty, tx, th, tw per anchor), [logits] (background, cart per anchor) and
         * [anchors] (y centre, x centre, height, width, normalised). Box sizes are exponential, scales 1 (the model's
         * `tensors_decoding_options`); the score is the sigmoid of the cart logit.
         */
        fun best(boxes: FloatArray, logits: FloatArray, anchors: FloatArray): Detection? {
            val n = anchors.size / 4
            if (n == 0 || boxes.size < n * 4 || logits.size < n * 2) return null
            var i = 0
            for (k in 1 until n) if (logits[k * 2 + 1] > logits[i * 2 + 1]) i = k
            val ay = anchors[i * 4]; val ax = anchors[i * 4 + 1]; val ah = anchors[i * 4 + 2]; val aw = anchors[i * 4 + 3]
            val yc = boxes[i * 4] * ah + ay; val xc = boxes[i * 4 + 1] * aw + ax
            val h = exp(boxes[i * 4 + 2]) * ah; val w = exp(boxes[i * 4 + 3]) * aw
            val score = 1f / (1f + exp(-logits[i * 2 + 1]))
            return Detection(LABEL, score, (xc - w / 2).coerceIn(0f, 1f), (yc - h / 2).coerceIn(0f, 1f),
                (xc + w / 2).coerceIn(0f, 1f), (yc + h / 2).coerceIn(0f, 1f))
        }
    }
}
