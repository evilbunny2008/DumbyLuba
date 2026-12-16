package fr.luba.poc.ble

import android.os.SystemClock
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.AddedMowPath
import fr.luba.poc.map.Point
import fr.luba.poc.quietly
import fr.luba.poc.simulation.DeadReckoning
import fr.luba.poc.simulation.ExactPathFollower
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds

/** Run of an exact mowing path, shown on the map page. */
data class MowPathRunUi(val pathId: Long? = null, val name: String = "", val running: Boolean = false, val status: String = "",
                        val segment: Int = 0, val segments: Int = 0, val remainingM: Double? = null, val rejoin: Point? = null)

/**
 * Drives an exact mowing path ([AddedMowPath]) with the blades on: move to its start (or to where an interrupted run of
 * the same path stopped), then [ExactPathFollower] from the pilot at 200 ms.
 *
 * On purpose, none of the route safety surfaces apply on the path itself (no corridor, no envelope check against the
 * map): it goes where it was driven, right up to the edges of a gutter. What still stops it: STOP, the robot's own
 * protections (bumper, lift, tilt), lost link, lost RTK FIX for more than [FIX_WAIT_MS], blades not confirmed, no
 * progress for [STALL_MS]. A stopped run keeps where it was on the path: the next run of that path resumes from the
 * nearest point of the path, not from the start.
 */
internal class MowPathRunner(private val host: RobotBle) {
    companion object {
        /**
         * Forward speed along the path (joystick units, about 7.6 cm/s): as slow as the robot reliably drives (below about
         * 60 it hardly moves, [fr.luba.poc.simulation.RangeArrival.APPROACH_MIN_LINEAR]), to follow the line as exactly as it
         * can (user 2026-12-16). Blades on: the slow pass also cuts cleaner.
         */
        const val LINEAR = 80
        /** Pivot speed in place (joystick units, about 6.6°/s): slow for less overshoot with a heading once a second, above the ≈ 25-unit stall. */
        const val PIVOT = 60
        /** Start reached by the move to a point. */
        const val START_M = 0.30
        const val FIX_WAIT_MS = 20_000L
        const val STALL_MS = 30_000L
        private const val TICK_MS = 200L
    }

    private val state get() = host.state
    private val commands get() = host.commands
    private var job: Job? = null
    /** Interrupted run: path id → (segment, point where it stopped on the path). */
    private val stopped = mutableMapOf<Long, Pair<Int, Point>>()
    /** Points of the path when it was interrupted: a path edited since then starts again from its beginning. */
    private val stoppedPoints = mutableMapOf<Long, List<Point>>()

    private fun ui(block: (MowPathRunUi) -> MowPathRunUi) = host.update { it.copy(mowPathRun = block(it.mowPathRun)) }
    private fun here(): Point? = state.value.telemetry.let { t -> t.x?.let { x -> t.y?.let { y -> Point(x, y) } } }

    /** Why the path cannot be started now, null when it can. */
    fun refusal(path: AddedMowPath): String? {
        val s = state.value
        return when {
            !s.ready -> tr("Robot not connected", "Robot non connecté")
            job?.isActive == true -> tr("A path is already running", "Un chemin est déjà en cours")
            s.robotRoute.running || s.navTest.running || s.mowing.active -> tr("Stop the current route first", "Arrêtez d'abord le trajet en cours")
            s.manualActive || s.driven != null -> tr("Leave manual control first", "Quittez d'abord le pilotage manuel")
            !s.telemetry.rtkFix -> tr("No RTK FIX position", "Pas de position RTK FIX")
            path.points.size < 2 -> tr("Path too short", "Chemin trop court")
            else -> null
        }
    }

    fun start(path: AddedMowPath) {
        refusal(path)?.let { reason -> ui { it.copy(pathId = path.id, name = path.name, status = reason) }; return }
        job = host.viewModelScope.launch {
            ui { MowPathRunUi(path.id, path.name, running = true, status = tr("Starting", "Démarrage"), segments = path.points.size - 1) }
            var outcome = "FAIL"
            var reason = ""
            try {
                run(path)
                outcome = "PASS"; reason = tr("Path mowed to its end", "Chemin tondu jusqu'au bout")
            } catch (e: CancellationException) {
                reason = tr("Stopped", "Arrêté"); throw e
            } catch (e: Exception) {
                reason = e.message ?: e.javaClass.simpleName
                quietly { host.purgeQueuedCommands(); host.send(commands.manualBlades(false, height()), "MOW_PATH_BLADES_OFF"); host.send(commands.stop(), "MOW_PATH_FAIL_STOP") }
            } finally {
                host.event("mow_path_end", tr("Mowing path ${path.name}: $reason", "Chemin de tonte ${path.name} : $reason"),
                    mapOf("outcome" to outcome, "pathId" to path.id, "resumeSegment" to stopped[path.id]?.first))
                ui { it.copy(running = false, status = reason) }
                job = null
            }
        }
    }

    /** Stop asked from the page or by the global STOP (which also stops the motors and blades). */
    fun cancel(reason: String) {
        if (job?.isActive != true) return
        job?.cancel(CancellationException(reason))
    }

    /** Forget where an interrupted run of [pathId] stopped: the next run starts from the beginning. */
    fun forget(pathId: Long) { stopped.remove(pathId); stoppedPoints.remove(pathId) }
    fun resumable(pathId: Long): Boolean = pathId in stopped

    private fun height(): Int = state.value.cutHeights.clamp(state.value.telemetry.bladeHeightMm ?: state.value.cutHeights.defaultMm)

    private suspend fun run(path: AddedMowPath) {
        val resume = stopped[path.id]?.takeIf { stoppedPoints[path.id] == path.points }
        val (startSegment, entry) = resume ?: (0 to path.points.first())
        host.event("mow_path_start", tr("Mowing path ${path.name}: ${if (resume != null) "resuming on the path" else "from its start"}",
            "Chemin de tonte ${path.name} : ${if (resume != null) "reprise sur le chemin" else "depuis son début"}"),
            mapOf("pathId" to path.id, "points" to path.points.size, "lengthM" to path.lengthM, "segment" to startSegment, "x" to entry.x, "y" to entry.y))
        // 1. To the start (or the resume point) with an ordinary move to a point, blades stopped.
        val at = here()
        if (at == null || at.distance(entry) > START_M) {
            ui { it.copy(status = tr("Driving to the path start", "Trajet vers le début du chemin")) }
            host.startPointNavigation(entry)
            check(withTimeoutOrNull(15_000.milliseconds) { state.first { it.navTest.running } } != null) {
                state.value.navTest.status.ifBlank { tr("Move to the path start did not begin", "Le trajet vers le début du chemin n'a pas démarré") } }
            val end = state.first { !it.navTest.running }
            val reached = here()
            check(end.navTest.outcome == "PASS" && reached != null && reached.distance(entry) <= START_M) {
                tr("Path start not reached: ${end.navTest.status}", "Début du chemin non atteint : ${end.navTest.status}") }
        }
        // 2. Along the path, blades on.
        follow(path, startSegment)
        stopped.remove(path.id)
    }

    private suspend fun follow(path: AddedMowPath, startSegment: Int) {
        val heightMm = height()
        val follower = ExactPathFollower(path.points, startSegment)
        val reckoning = DeadReckoning(commandDelayMs = DeadReckoning.ROUTE_COMMAND_DELAY_MS, calibration = host.calibration.saved())
        fun keep() { stopped[path.id] = follower.segment to follower.reached; stoppedPoints[path.id] = path.points }
        try {
            // Manual mowing mode (bumper contact published only that way), then the blades, confirmed spinning.
            host.send(commands.manualMow(1, 0, heightMm), "MOW_PATH_MANUAL_MODE")
            waitFor(3_000, tr("Manual mowing mode not confirmed", "Mode tonte manuelle non confirmé")) { state.value.telemetry.robotState == 20 }
            host.bladeMayBeOn = true
            ui { it.copy(status = tr("Blades spinning up", "Lancement des lames")) }
            val spinStart = SystemClock.elapsedRealtime()
            while (true) {
                host.send(commands.manualBlades(true, heightMm), "MOW_PATH_BLADES_ON", periodic = true)
                host.send(commands.movement(0, 0), "MOW_PATH_WAIT_BLADES")
                if (bladesSpinning()) break
                check(SystemClock.elapsedRealtime() - spinStart < 6_000) { tr("Blade rotation not confirmed", "Rotation lames non confirmée") }
                delay(600.milliseconds)
            }
            delay(1500.milliseconds)
            var fixAt = 0L
            var lostFixSince: Long? = null
            var keepalive = 0L; var queryAt = 0L
            var lastMode = follower.mode
            var bestRemaining = Double.MAX_VALUE; var progressAt = SystemClock.elapsedRealtime()
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val s = state.value
                val t = s.telemetry
                check(s.ready) { tr("Robot link lost", "Liaison robot perdue") }
                check(t.robotState == 20) { tr("Robot protection (state ${t.robotState}): stopped on the path", "Protection du robot (état ${t.robotState}) : arrêt sur le chemin") }
                check(bladesSpinning()) { tr("Blade rotation interrupted", "Rotation des lames interrompue") }
                val x = t.x; val y = t.y; val heading = t.heading
                // Without FIX: stopped in place (blades kept), up to FIX_WAIT_MS for the position to come back.
                if (!t.rtkFix || x == null || y == null || heading == null || !heading.isFinite()) {
                    val since = lostFixSince ?: now.also { lostFixSince = it }
                    check(now - since < FIX_WAIT_MS) { tr("RTK FIX lost for ${FIX_WAIT_MS / 1000} s on the path", "RTK FIX perdu depuis ${FIX_WAIT_MS / 1000} s sur le chemin") }
                    host.send(commands.movement(0, 0), "MOW_PATH_WAIT_FIX"); reckoning.sent(now, 0, 0)
                    ui { it.copy(status = tr("Waiting for RTK FIX", "Attente du RTK FIX")) }
                    if (now >= keepalive) { host.send(commands.manualBlades(true, heightMm), "MOW_PATH_BLADES_KEEPALIVE", periodic = true); keepalive = now + 600 }
                    progressAt = now
                    delay(TICK_MS.milliseconds); continue
                }
                lostFixSince = null
                val published = Point(x, y)
                if (host.positionPrevious != fixAt) { fixAt = host.positionPrevious; reckoning.fix(published, heading, fixAt) }
                val pose = reckoning.predict(now)
                val position = pose?.position ?: published
                val predictedHeading = pose?.headingDegrees ?: heading
                val c = follower.command(position, predictedHeading, LINEAR, PIVOT)
                if (c.mode != lastMode) {
                    host.event("mow_path_mode", when (c.mode) {
                        ExactPathFollower.Mode.RETURN -> tr("Off the path by ${"%.2f".format(c.offM)} m: back to where it veered off", "Hors du chemin de ${"%.2f".format(c.offM)} m : retour au point de sortie")
                        ExactPathFollower.Mode.REALIGN -> tr("Back on the path: turning to its direction", "Revenu sur le chemin : orientation dans son sens")
                        ExactPathFollower.Mode.FOLLOW -> tr("Following the path again", "Suivi du chemin repris")
                        ExactPathFollower.Mode.DONE -> tr("End of the path", "Fin du chemin")
                    }, mapOf("mode" to c.mode.name, "segment" to c.segment, "offM" to c.offM, "x" to position.x, "y" to position.y,
                        "rejoinX" to c.rejoin?.x, "rejoinY" to c.rejoin?.y))
                    lastMode = c.mode
                }
                keep()
                val remaining = follower.remainingM()
                ui { it.copy(segment = c.segment, remainingM = remaining, rejoin = c.rejoin, status = when (c.mode) {
                    ExactPathFollower.Mode.FOLLOW -> tr("Mowing the path · ${"%.1f".format(remaining)} m left", "Tonte du chemin · ${"%.1f".format(remaining)} m restants")
                    ExactPathFollower.Mode.RETURN -> tr("Drifted: going back to the path", "Dérive : retour sur le chemin")
                    ExactPathFollower.Mode.REALIGN -> tr("Turning to the path direction", "Orientation dans le sens du chemin")
                    ExactPathFollower.Mode.DONE -> tr("End of the path", "Fin du chemin")
                }) }
                if (c.done) break
                if (remaining < bestRemaining - 0.03 || c.mode != ExactPathFollower.Mode.FOLLOW && c.linear == 0) {
                    bestRemaining = minOf(bestRemaining, remaining); progressAt = now }
                check(now - progressAt < STALL_MS) { tr("No progress along the path for ${STALL_MS / 1000} s", "Aucune progression sur le chemin depuis ${STALL_MS / 1000} s") }
                if (now >= keepalive) { host.send(commands.manualBlades(true, heightMm), "MOW_PATH_BLADES_KEEPALIVE"); keepalive = now + 600 }
                if (now >= queryAt) { host.send(commands.errorQuery(), "MOW_PATH_ERRORS"); queryAt = now + 500 }
                host.send(commands.movement(c.linear, c.angular), "MOW_PATH_MOVE ${c.segment} ${c.linear} ${c.angular}")
                reckoning.sent(now, c.linear, c.angular)
                delay(TICK_MS.milliseconds)
            }
            host.purgeQueuedCommands()
            host.send(commands.movement(0, 0), "MOW_PATH_END")
            host.send(commands.manualBlades(false, heightMm), "MOW_PATH_BLADES_OFF")
            host.send(commands.stop(), "MOW_PATH_STOP")
            host.bladeMayBeOn = false
        } catch (e: Throwable) {
            // Stopped part way: the next run of this path resumes from here, on the path.
            keep()
            throw e
        }
    }

    private fun bladesSpinning(): Boolean = state.value.telemetry.sensorStatus?.let { ((it shr 9) and 7) == 1 } == true

    private suspend fun waitFor(ms: Long, failure: String, ok: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + ms
        while (!ok()) {
            check(SystemClock.elapsedRealtime() < deadline) { failure }
            delay(200.milliseconds)
        }
    }
}
