package fr.luba.poc.maintenance

import fr.luba.poc.i18n.tr
import kotlin.math.abs
import kotlin.math.sign

/**
 * Robot turning against its steering: a sign that the front casters are clogged or dry and drag to one side.
 *
 * Yuka mini, 2026-12-04 09:34:48–52, recording an outline next to the area B: for 3 s the app commanded a full turn
 * to the left (angular +48 to +80, then a pivot at +100) while the heading went down from 291° to 250°, turning right at
 * about 8°/s; the recording was abandoned on a 46 cm deviation. The front casters were clogged: hosed out and lubricated,
 * per the user.
 *
 * Heading in degrees anticlockwise, positive angular turns anticlockwise (left), as in the robot's reports and commands.
 */
object CasterDrift {
    enum class Side(val en: String, val fr: String) { LEFT("left", "gauche"), RIGHT("right", "droite") }

    /** One stretch of at least [Detector.MIN_MS] where the robot turned at least [Detector.AGAINST_DEG] against the command. */
    data class Episode(val at: Long, val side: Side, val againstDeg: Double, val durationMs: Long, val angular: Int)

    /** Episodes kept to decide, and the period they are counted over. */
    const val WINDOW_MS = 14L * 24 * 3600 * 1000
    /** Episodes pulling the same way before the warning, and the share of the recent ones they must make up. */
    const val EPISODES = 3
    const val SHARE = 0.75
    /** No second warning before this delay, unless the casters were marked cleaned in between. */
    const val REPEAT_MS = 7L * 24 * 3600 * 1000

    /** Event of an episode (fields side, againstDeg, durationMs, angular), relayed from the gateway to the pilot. */
    const val EVENT = "caster_drift"

    /**
     * Side the robot keeps pulling to, when the casters likely need cleaning and lubricating: at least [EPISODES]
     * episodes to that side in the last [WINDOW_MS], making at least [SHARE] of all of them (a slope pulls both ways
     * depending on the direction driven; clogged casters always the same way). Null otherwise, or within [REPEAT_MS]
     * of the previous warning.
     */
    fun due(episodes: List<Episode>, now: Long, warnedAt: Long?): Side? {
        if (warnedAt != null && now - warnedAt in 0 until REPEAT_MS) return null
        val recent = episodes.filter { now - it.at in 0..WINDOW_MS }
        if (recent.isEmpty()) return null
        return Side.entries.firstOrNull { side ->
            val same = recent.count { it.side == side }
            same >= EPISODES && same >= SHARE * recent.size
        }
    }

    fun warning(side: Side, count: Int): String = tr(
        "The robot keeps turning to the ${side.en} against its steering ($count times recently): the front casters may be clogged or dry. Hose them out and lubricate them with a water-repellent lubricant.",
        "Le robot tourne sans cesse vers la ${side.fr} contre sa direction ($count fois récemment) : les roulettes avant sont peut-être encrassées ou sèches. Nettoyez-les au jet et lubrifiez-les avec un lubrifiant hydrofuge.")

    /**
     * Watches the commands and the reported heading of one drive. Only a sustained steering command counts: at least
     * [MIN_ANGULAR] the same way for [MIN_MS], forward or turning on the spot; the robot turning the opposite way by
     * [AGAINST_DEG] over that time is an episode. One episode at most every [GAP_MS].
     */
    class Detector {
        private var since = -1L
        private var lastHeading = 0.0
        /** Heading change since [since], unwrapped step by step: a loop past 180° stays a turn the way commanded. */
        private var turned = 0.0
        private var sign = 0
        private var peakAngular = 0
        private var lastEpisode = -GAP_MS

        fun reset() { since = -1L; sign = 0; peakAngular = 0 }

        /** Command written at [now] with the latest reported [heading] (null: unknown or stale). */
        fun update(now: Long, linear: Int, angular: Int, heading: Double?): Episode? {
            if (heading == null || !heading.isFinite() || linear < 0 || abs(angular) < MIN_ANGULAR) { reset(); return null }
            val s = angular.sign
            if (since < 0 || s != sign) { since = now; lastHeading = heading; turned = 0.0; sign = s; peakAngular = angular; return null }
            if (abs(angular) > abs(peakAngular)) peakAngular = angular
            // 2026-12-28: the whole change wrapped to ±180° read every U-turn loop past 180° as a 135–180° turn the
            // wrong way (54 false episodes that morning). Steps between two reports are far below 180°.
            turned += ((heading - lastHeading) % 360 + 540) % 360 - 180
            lastHeading = heading
            val against = -s * turned
            if (now - since < MIN_MS || against < AGAINST_DEG || now - lastEpisode < GAP_MS) return null
            val episode = Episode(now, if (turned < 0) Side.RIGHT else Side.LEFT, against, now - since, peakAngular)
            lastEpisode = now
            reset()
            return episode
        }

        companion object {
            const val MIN_ANGULAR = 30
            const val MIN_MS = 2000L
            const val AGAINST_DEG = 6.0
            const val GAP_MS = 10_000L
        }
    }
}
