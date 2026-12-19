package fr.luba.poc.vision

import fr.luba.poc.Clock
import fr.luba.poc.map.Point
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Question asked when the gateway's camera stops a mowing or a map sync for an object (2026-12-11, user: the mower
 * should pause and a notification with the frame should ask whether the detection should be ignored). The task waits
 * up to [WAIT_MS] for the answer: [Answer.IGNORE] resumes on the spot and the gateway ignores that kind of object within
 * [IGNORE_RADIUS_M] of there for the rest of the task ([ignored]); [Answer.AVOID] (2026-12-13, user: avoid where possible,
 * not stop, but ask first as there are many false detections) goes round it at once, as no answer does after the wait:
 * bypass or pause for a mowing, outline planned again round it (or failed) for a sync.
 */
object CameraCheck {
    enum class Answer { IGNORE, AVOID }

    /** [obstacle]: id of the obstacle saved from this detection, deleted when it is ignored. */
    data class Question(val id: Long, val label: String, val score: Int, val at: Long, val spot: Point?,
                        val obstacle: String? = null, val photo: String? = null)

    /** Spot where a kind of object was ignored, for the current task. */
    data class Ignored(val label: String, val x: Double, val y: Double)

    const val WAIT_MS = 120_000L
    const val IGNORE_RADIUS_M = 3.0
    /** A question explains a stop only this long after it was asked. */
    const val FRESH_MS = 20_000L

    private val mutablePending = MutableStateFlow<Question?>(null)
    val pending: StateFlow<Question?> = mutablePending.asStateFlow()
    private val answers = MutableStateFlow<Pair<Long, Answer>?>(null)
    private val mutableIgnored = MutableStateFlow<List<Ignored>>(emptyList())
    val ignored: StateFlow<List<Ignored>> = mutableIgnored.asStateFlow()

    @Synchronized fun ask(label: String, score: Int, spot: Point?, obstacle: String?, now: Long = Clock.now()): Question {
        val q = Question(now, label, score, now, spot, obstacle)
        mutablePending.value = q
        return q
    }

    /** Question pending on the gateway that runs the mowing, shown on the watching pilot ([fr.luba.poc.ble.MissionMirror]). */
    @Synchronized fun mirror(q: Question?) { if (mutablePending.value?.id != q?.id) mutablePending.value = q }

    /** The marked frame of the stop, when it arrives after the question. */
    @Synchronized fun attachPhoto(path: String, takenAt: Long): Question? {
        val q = mutablePending.value ?: return null
        if (q.photo != null || kotlin.math.abs(takenAt - q.at) > FRESH_MS) return null
        return q.copy(photo = path).also { mutablePending.value = it }
    }

    /** Question asked less than [FRESH_MS] ago and not answered yet. */
    fun fresh(now: Long = Clock.now()): Question? = mutablePending.value?.takeIf { now - it.at in 0..FRESH_MS }

    @Synchronized fun answer(answer: Answer, id: Long? = null) {
        val q = mutablePending.value ?: return
        if (id != null && id != q.id) return
        if (answer == Answer.IGNORE) q.spot?.let { s -> mutableIgnored.value = mutableIgnored.value + Ignored(q.label, s.x, s.y) }
        answers.value = q.id to answer
        mutablePending.value = null
    }

    /** The answer to [question], null after [timeoutMs] without one (the question is then withdrawn). */
    suspend fun await(question: Question, timeoutMs: Long = WAIT_MS): Answer? {
        val answer = withTimeoutOrNull(timeoutMs.milliseconds) { answers.first { it?.first == question.id }!!.second }
        if (answer == null) synchronized(this) { if (mutablePending.value?.id == question.id) mutablePending.value = null }
        return answer
    }

    /** Question withdrawn (task ended). */
    @Synchronized fun withdraw() { mutablePending.value = null }

    /** End of the task: its ignored spots are forgotten. */
    fun clearIgnored() { mutableIgnored.value = emptyList() }

    /** VISION frame field: `label,x,y` joined with ';'. */
    fun encode(list: List<Ignored>): String = list.joinToString(";") {
        "${it.label.replace(Regex("[,;#|]"), " ")},${String.format(Locale.ROOT, "%.2f", it.x)},${String.format(Locale.ROOT, "%.2f", it.y)}"
    }

    fun decode(text: String): List<Ignored> = text.split(';').mapNotNull { part ->
        val p = part.split(',')
        if (p.size != 3) null else Ignored(p[0], p[1].toDoubleOrNull() ?: return@mapNotNull null, p[2].toDoubleOrNull() ?: return@mapNotNull null)
    }

    /** Detection [label] seen with the robot at [robot]: ignored by the user near there for this task. */
    fun isIgnored(label: String, robot: Point?, list: List<Ignored>): Boolean =
        robot != null && list.any { it.label == label && Point(it.x, it.y).distance(robot) <= IGNORE_RADIUS_M }

    /** Tests only. */
    internal fun reset() { mutablePending.value = null; answers.value = null; mutableIgnored.value = emptyList() }
}
