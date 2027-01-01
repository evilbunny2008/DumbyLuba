package fr.luba.poc.autonomy

import fr.luba.poc.quietly
import fr.luba.poc.vision.PathAhead
import fr.luba.poc.diagnostics.HeightSequence
import fr.luba.poc.diagnostics.MotionProgressGuard
import fr.luba.poc.diagnostics.NavSafety
import fr.luba.poc.i18n.tr
import fr.luba.poc.maintenance.CasterDrift
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotPose
import fr.luba.poc.map.SignalCoverage
import fr.luba.poc.obstacles.FollowObstacleGuard
import fr.luba.poc.protocol.CollisionLatch
import fr.luba.poc.protocol.Commands
import fr.luba.poc.protocol.OffMapLatch
import fr.luba.poc.protocol.SelfCheck
import fr.luba.poc.protocol.Telemetry
import fr.luba.poc.simulation.AdaptiveSpeed
import fr.luba.poc.simulation.BladeSpinUp
import fr.luba.poc.simulation.DeadReckoning
import fr.luba.poc.simulation.SlopeMemory
import fr.luba.poc.simulation.TiltSlip
import fr.luba.poc.simulation.DockExit
import fr.luba.poc.simulation.DriftRecovery
import fr.luba.poc.simulation.PathFollower
import fr.luba.poc.simulation.PivotSlide
import fr.luba.poc.simulation.PivotSlideMeter
import fr.luba.poc.simulation.PositioningGrace
import fr.luba.poc.simulation.ProtectionPause
import fr.luba.poc.simulation.RangeArrival
import fr.luba.poc.simulation.ReturnDrift
import fr.luba.poc.simulation.RouteBladeGate
import fr.luba.poc.simulation.RouteRecharge
import fr.luba.poc.simulation.SimEdge
import fr.luba.poc.simulation.SlideSample
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CancellationException

/**
 * Tracking of a route prepared by the pilot, run by the host (gateway placed on the robot).
 *
 * This is the pilot's `followAll` / `followPath` loop, same guards, same thresholds, same commands: successive blade
 * ranges, manual mode (bumper), blade gate confirmed by telemetry, height, 1 Hz positions with predicted pose, 30 cm
 * deviation (drift up to 1 m tolerated on the return to base, [ReturnDrift]), lack of progress, chassis envelope, added
 * obstacles. It decides no bypass, recharge or docking: anything other than "continue" stops the robot (STOP, blades OFF
 * done by the host) and goes back to the pilot as an outcome ([LegOutcome]).
 *
 * Language: the stop reasons, event texts and progress statuses below are sent to the pilot in the gateway phone's
 * language. Reasons the pilot compares use the shared English wording (e.g. "Robot envelope outside the safe corridor",
 * "Bumper contact"); [DriftRecovery.OBSTACLE_RESERVE] and ProtectionPause texts come from their own packages.
 */
class LegRunner(
    private val env: LegEnv,
    private val spec: LegSpec,
    private val path: List<SimEdge>,
    /** Envelope surface of the main route; null: no envelope check. */
    private val guard: EnvelopeGuard?,
    /** Physical surface for escapes (`escape` edges); null: the main surface. */
    private val physicalGuard: EnvelopeGuard?,
    /** Slip remembered by place, kept by the gateway from one leg to the next ([PathFollower.slope]). */
    private val slopeMemory: SlopeMemory? = null,
    /** Sideways slip expected from the phone's tilt ([PathFollower.slipSensor]), kept by the gateway across legs. */
    private val tiltSlip: TiltSlip? = null,
) {
    private val commands = Commands()

    /**
     * Chassis swept along the route over [reach] metres ahead of the robot's foot on its edge, shifted by the robot's
     * current offset from it (segments and the turns between them): clear on [guard]. A projection straight on along the
     * heading leaves a narrow surface where the route bends to cross into the next zone: 2026-12-07 08:32–08:35, on the
     * way to area A, four stops with the robot 3 to 18 cm off its line, each followed by a back-off. User:
     * pauses before crossing area borders on the way to the area being mowed.
     */
    private fun alongRouteClear(guard: EnvelopeGuard, position: Point, reach: Double, start: Int): Boolean {
        if (start !in path.indices) return false
        val first = path[start]
        val t = PathFollower.progressOf(position, first).coerceIn(0.0, 1.0)
        val foot = Point(first.a.x + (first.b.x - first.a.x) * t, first.a.y + (first.b.y - first.a.y) * t)
        val dx = position.x - foot.x; val dy = position.y - foot.y
        fun shifted(p: Point) = Point(p.x + dx, p.y + dy)
        var from = foot
        var left = reach
        var previous: Double? = null
        var i = start
        while (left > 1e-3 && i < path.size) {
            val edge = path[i]
            val length = from.distance(edge.b)
            if (length > 1e-6) {
                val heading = PathFollower.headingOf(edge)
                previous?.let { h -> if (abs(PathFollower.turnDegrees(path[i - 1], edge)) > 1.0 &&
                    guard.motionCollision(RobotPose(shifted(from), h), RobotPose(shifted(from), heading)) != null) return false }
                val step = min(length, left)
                val to = Point(from.x + (edge.b.x - from.x) * step / length, from.y + (edge.b.y - from.y) * step / length)
                if (guard.motionCollision(RobotPose(shifted(from), heading), RobotPose(shifted(to), heading)) != null) return false
                left -= step; previous = heading
            }
            from = edge.b; i++
        }
        return true
    }
    private val reckoning = DeadReckoning(commandDelayMs = DeadReckoning.ROUTE_COMMAND_DELAY_MS, calibration = spec.calibration,
        publishedBehindM = DeadReckoning.PUBLISHED_POINT_BEHIND_M)
    private val recharge = RouteRecharge(maxOf(spec.returnPercent, 10), maxOf(spec.returnPercent + 5, 15))
    /** Return threshold last watched: from the robot's position with [LegSpec.returnCost], otherwise the frozen one. */
    private var watched = recharge.low

    private fun returnRequired(battery: Int, x: Double?, y: Double?): Boolean {
        val cost = spec.returnCost; val approach = spec.baseApproach
        watched = if (cost != null && approach != null && x != null && y != null) cost.threshold(Point(x, y), approach) else recharge.low
        return battery <= watched
    }
    private val trail = ArrayDeque<Point>()
    /** Pivot slide on a slope, tracked from one range of the route tracking to the next. */
    private val slide = PivotSlide()
    /** Slides known to the pilot ([LegSpec.slideField]): prediction and corner vertices. */
    private val slideVelocity: ((Point) -> Point?)? = spec.slideField?.takeUnless { it.isEmpty }?.let { field -> field::velocity }
    /** Slides measured during pivots, handed to the pilot (`pivot_slide` event). */
    private val slideMeter = PivotSlideMeter()
    /** Short positioning loss ridden through (self-check 41 under a raised play house, 2026-10-25). */
    private val positioningGrace = PositioningGrace()
    /** Robot turning against its steering: front casters to clean ([CasterDrift]), reported to the pilot. */
    private val casterDrift = CasterDrift.Detector()
    private var ridingPositioning = false

    init { reckoning.slide = slideVelocity }

    private fun reportSlide(sample: SlideSample) =
        env.event(PIVOT_SLIDE_EVENT, tr("Pivot slide measured", "Glissement au pivot mesuré"), mapOf("x" to sample.x, "y" to sample.y, "vx" to sample.vx,
            "vy" to sample.vy, "seconds" to sample.seconds, "atMs" to sample.atMs))
    private var index = 0
    /** Movement commands waiting to be written (label → queueing time), observed write delay. */
    private val queuedMoves = LinkedHashMap<String, Long>()
    private var moveSeq = 0L
    private var writeMaxMs = 0L
    private var writeCount = 0
    private var writeTotalMs = 0L
    /** Keepalives and error queries put off because frames were still waiting ([LINK_BACKLOG_LATE_MS]); moves sent on that many ticks. */
    private var deferredFrames = 0
    private var movesSent = 0
    /** Last measured and predicted pose (diagnostics of a stop). */
    private var lastDiagnostic: Map<String, Any?> = emptyMap()

    private fun moveWritten(label: String, at: Long) = synchronized(queuedMoves) {
        val queued = queuedMoves.remove(label) ?: return@synchronized
        val latency = (at - queued).coerceAtLeast(0)
        writeMaxMs = maxOf(writeMaxMs, latency); writeCount++; writeTotalMs += latency
    }

    /** Queueing → GATT write delay of movement commands (slow gateway: real delay under-compensated). */
    private fun writeSummary(): Map<String, Any?> = synchronized(queuedMoves) {
        mapOf("moveWrites" to writeCount, "moveWriteAvgMs" to if (writeCount > 0) writeTotalMs / writeCount else null,
            "moveWriteMaxMs" to writeMaxMs, "movesNotWritten" to queuedMoves.size, "movesSent" to movesSent, "deferredFrames" to deferredFrames)
    }

    /** Track of the last measured points (every 3 cm), for the back-off after a contact. */
    fun recentTrail(): List<Point> = trail.toList()

    fun calibration() = reckoning.calibration

    /** Follows the route from [LegSpec.from] to the end; the outcome of a safety stop is a FAILED [LegResult]. */
    suspend fun run(): LegResult {
        require(spec.from in path.indices) { tr("Start edge ${spec.from} outside the route of ${path.size} edges", "Arête de départ ${spec.from} hors du trajet de ${path.size} arêtes") }
        PathAhead.points = emptyList()
        return try {
            if (spec.dockExit) return exitDock()
            val reached = followAll(spec.from)
            if (reached >= path.size) LegResult(spec.legId, LegOutcome.DONE, path.size, calibration = calibration())
            else LegResult(spec.legId, LegOutcome.LOW_BATTERY, reached, tr("Low battery threshold $watched %", "Seuil bas de batterie $watched %"), calibration = calibration())
        } catch (encounter: LegEncounter) {
            if (encounter.contact != null)
                LegResult(spec.legId, LegOutcome.CONTACT, encounter.index, encounter.message.orEmpty(), encounter.contact, calibration = calibration(), trail = recentTrail())
            else LegResult(spec.legId, LegOutcome.OBSTACLE_ADDED, encounter.index, encounter.message.orEmpty(),
                obstacleIds = encounter.added.map { it.id }, calibration = calibration(), trail = recentTrail())
        } catch (cancel: CancellationException) {
            // Requested interruption: it propagates (as an IllegalStateException it would be taken for a safety stop).
            throw cancel
        } catch (failure: IllegalStateException) {
            failed(failure.message ?: tr("Safety stop", "Arrêt de sécurité"))
        } catch (failure: IllegalArgumentException) {
            // Missing or invalid robot data (position, heading, state absent): same handling as a refused check.
            failed(tr("Invalid robot data: ${failure.message ?: failure.javaClass.simpleName}", "Donnée robot invalide : ${failure.message ?: failure.javaClass.simpleName}"))
        } finally {
            PathAhead.points = emptyList()
        }
    }

    /**
     * Leaving the station run here (same loop as the pilot over direct Bluetooth): slow forward motion along the
     * base → link point axis, no pivot, 10 cm corridor, envelope and obstacles checked, then STOP and loss of the charging
     * contact confirmed. Bumper not armed (leaving the station), states 11/15/20/39 accepted.
     */
    private suspend fun exitDock(): LegResult {
        check(path.size == 1) { tr("Station exit: a single edge expected (${path.size})", "Sortie de station : une seule arête attendue (${path.size})") }
        val exit = DockExit(path[0].a, path[0].b, spec.dockRestHeading?.takeIf { it.isFinite() })
        val begin = env.now()
        val motionProgress = MotionProgressGuard()
        val stall = ReportStall()
        // Robot still where the exit started: it may take a few seconds to answer the first commands ([DockExit.FIRST_MOTION_MS]).
        var exitOrigin: Point? = null; var exitSince = begin
        val pileLeave = PileLeave()
        var exitOverlapLogged = false
        var nextSync = begin; var nextReports = begin
        var seq = 0L
        if (spec.shown) env.progress(LegProgress(spec.legId, 1, 1, tr("Station exit", "Sortie de station"), false))
        while (true) {
            val view = env.view()
            val now = env.now()
            env.hostFailure()?.let { error(it) }
            env.linkProblem()?.let { error(it) }
            if (now >= nextSync) { env.send(commands.sync(), "ROUTE_SYNC"); nextSync = now + 5000 }
            if (now >= nextReports) { env.send(commands.reports(true, periodMs = 200), "ROUTE_REPORTS_KEEP"); nextReports = now + 8000 }
            when (stall.step(now, ReportStall.stale(now - view.devicePrevious, now - view.positionPrevious))) {
                ReportStall.Step.STOP -> {
                    env.purge(); env.send(commands.movement(0, 0), "ROUTE_DOCK_EXIT_STALL_STOP")
                    stallEvent(stall, now, view, 1)
                    env.delay(200); continue
                }
                ReportStall.Step.WAIT -> { env.delay(200); continue }
                ReportStall.Step.RESUMED -> {
                    motionProgress.reset(); exitOrigin = null; exitSince = now
                    env.event(ReportStall.EVENT + "_end", ReportStall.resumeText(), mapOf("edge" to 1, "hold" to stall.count))
                }
                ReportStall.Step.RUN, ReportStall.Step.FAIL -> Unit
            }
            val live = view.telemetry
            NavSafety.tickFailure(now - view.devicePrevious, live.battery, live.sensorStatus, false, -1)?.let { error(it) }
            NavSafety.automaticPositionFailure(now - view.positionPrevious, live.x, live.y)?.let { error(it) }
            val position = Point(requireNotNull(live.x), requireNotNull(live.y))
            val reported = requireNotNull(live.heading).also { check(it.isFinite()) }
            // Robot ignoring the exit while it charges: the firmware's own leave-dock, then the way to the link point ([PileLeave]).
            val standing = exitOrigin ?: position.also { exitOrigin = it }
            when (pileLeave.step(now, position, standing, exitSince, live.chargeState != null && live.chargeState != 0)) {
                PileLeave.Step.SEND -> {
                    env.purge(); env.send(commands.stop(), "ROUTE_DOCK_EXIT_HOLD")
                    env.send(commands.leaveDock(), "ROUTE_DOCK_LEAVE_PILE")
                    env.event(PileLeave.EVENT, tr("Robot not moving off its station while charging: Mammotion leave-dock requested",
                        "Robot immobile sur sa station en charge : sortie de station Mammotion demandée"),
                        mapOf("x" to position.x, "y" to position.y, "battery" to live.battery, "chargeState" to live.chargeState, "waitedMs" to now - exitSince))
                    env.delay(200); continue
                }
                PileLeave.Step.WAIT -> { env.delay(200); continue }
                PileLeave.Step.TIMEOUT -> error(tr("Mammotion leave-dock not finished in ${PileLeave.TIMEOUT_MS / 1000} s", "Sortie de station Mammotion non terminée en ${PileLeave.TIMEOUT_MS / 1000} s"))
                PileLeave.Step.TOO_FAR -> error(tr("Mammotion leave-dock went further than %.1f m", "Sortie de station Mammotion allée au-delà de %.1f m").format(PileLeave.MAX_M))
                PileLeave.Step.DONE -> return afterFirmwareLeave(live, position, reported, standing, begin)
                PileLeave.Step.APP -> Unit
            }
            check(SelfCheck.nominal(live.selfCheck)) { tr("Robot protection active (${live.selfCheck})", "Protection robot active (${live.selfCheck})") }
            check(live.robotState in listOf(11, 15, 20, 39)) { tr("Robot state incompatible with the station (state ${live.robotState})", "État robot incompatible avec la station (état ${live.robotState})") }
            if (trail.lastOrNull()?.distance(position)?.let { it > 0.03 } != false) {
                trail.addLast(position); while (trail.size > TRAIL_POINTS) trail.removeFirst()
            }
            lastDiagnostic = mapOf("x" to position.x, "y" to position.y, "reportedHeading" to reported, "axis" to exit.axis, "bendDeg" to exit.bend,
                "positionAgeMs" to now - view.positionPrevious, "robotState" to live.robotState, "chargeState" to live.chargeState)
            val step = exit.step(position, reported)
            if (step.done) break
            check(now - begin < 60_000) { tr("Station exit timed out: link point not reached", "Sortie de station expirée : point de liaison non atteint") }
            val origin = exitOrigin ?: position.also { exitOrigin = it }
            if (position.distance(origin) >= DockExit.STARTED_M)
                check(!motionProgress.blocked(position, view.positionPrevious, now, step.linear)) { tr("Station exit stuck for 3 s", "Sortie de station bloquée depuis 3 s") }
            else check(now - exitSince < DockExit.FIRST_MOTION_MS) {
                tr("Station exit stuck: the robot did not start moving in ${DockExit.FIRST_MOTION_MS / 1000} s", "Sortie de station bloquée : le robot n'a pas démarré en ${DockExit.FIRST_MOTION_MS / 1000} s") }
            val rad = Math.toRadians(step.heading)
            val reach = minOf(0.10, position.distance(path[0].b))
            val next = RobotPose(Point(position.x + reach * cos(rad), position.y + reach * sin(rad)), step.heading)
            val envelopeGuard = physicalGuard ?: guard
            if (envelopeGuard != null && envelopeGuard.motionCollision(RobotPose(position, step.heading), next) != null) {
                // Chassis already overlapping the free surface on its station (learnt obstacle or no-go zone near the
                // base, RTK offset): same rule as a robot overlapping a border, the remaining straight exit must only
                // move it away and end inside the free surface ([TrajectoryEnvelope.leavesStraight]).
                val overlapping = !envelopeGuard.poseSafe(RobotPose(position, step.heading))
                check(overlapping && envelopeGuard.leavesStraight(position, path[0].b, step.heading)) { DockExit.envelopeRefusal(position, path[0].a, overlapping) }
                if (!exitOverlapLogged) {
                    exitOverlapLogged = true
                    env.event("route_dock_exit_overlap", tr("Chassis overlapping the free surface on the base: straight exit allowed while it only moves away",
                        "Châssis débordant de la surface libre sur la base : sortie tout droit admise tant qu'elle ne fait que s'en éloigner"),
                        mapOf("x" to position.x, "y" to position.y, "heading" to step.heading, "baseDistanceM" to position.distance(path[0].a)))
                }
            }
            check(obstacleHits(position, next.position, false).isEmpty()) { tr("Obstacle on the station exit", "Obstacle sur la sortie de station") }
            env.send(commands.movement(step.linear, 0), "ROUTE_DOCK_EXIT #${++seq}")
            env.delay(200)
        }
        env.purge(); env.send(commands.stop(), "ROUTE_DOCK_EXIT_STOP")
        val deadline = env.now() + 5000
        while (env.view().telemetry.chargeState != 0) {
            check(env.now() < deadline) { tr("Station exit not confirmed (charging contact still reported)", "Sortie de station non confirmée (contact de charge toujours signalé)") }
            env.delay(200)
        }
        env.event("route_dock_exit", tr("Slow straight exit to the link point", "Sortie rectiligne lente jusqu'au point de liaison"), mapOf("durationMs" to env.now() - begin,
            "headingJumpDeg" to exit.headingJump, "bendDeg" to exit.bend))
        return LegResult(spec.legId, LegOutcome.DONE, path.size, calibration = calibration(), trail = recentTrail())
    }

    /**
     * Robot left off its station by the firmware ([PileLeave]), [position] and [heading] as it stands. The straight exit
     * is not carried on: the firmware may leave the robot turned (about 90° in the field: the exit then drove 28 cm out
     * of its corridor). Within [PileLeave.NEAR_M] of the link point the exit is over and the route starts from here;
     * otherwise the usual tracking, which turns the robot first, brings it there with the bumper watched.
     */
    private suspend fun afterFirmwareLeave(live: Telemetry, position: Point, heading: Double, standing: Point, begin: Long): LegResult {
        // Checked here: the tracking below rides through a self-check 25 already up at its start ([InheritedOffMap]).
        check(SelfCheck.nominal(live.selfCheck)) { tr("Robot protection active (${live.selfCheck})", "Protection robot active (${live.selfCheck})") }
        check(live.robotState in listOf(11, 15, 20, 39)) { tr("Robot state incompatible with the station (state ${live.robotState})", "État robot incompatible avec la station (état ${live.robotState})") }
        val approach = path[0].b
        val remaining = position.distance(approach)
        env.event(PileLeave.EVENT + "_done", tr("Off the station by the Mammotion leave-dock", "Hors de la station par la sortie Mammotion"),
            mapOf("x" to position.x, "y" to position.y, "heading" to heading, "distanceM" to position.distance(standing), "toLinkPointM" to remaining))
        if (remaining > PileLeave.NEAR_M) {
            val link = spec.copy(from = 0, cutting = false, shown = false, watchBattery = false, departure = false, lastArrivalM = null,
                baseApproach = null, sampling = false, dockExit = false)
            val reached = LegRunner(env, link, listOf(SimEdge(position, approach, false)), guard, physicalGuard, slopeMemory, tiltSlip).run()
            if (reached.outcome != LegOutcome.DONE) return reached.copy(outcome = LegOutcome.FAILED, index = 0)
        }
        env.purge(); env.send(commands.stop(), "ROUTE_DOCK_EXIT_STOP")
        env.event("route_dock_exit", tr("Left the station by the Mammotion leave-dock", "Station quittée par la sortie Mammotion"), mapOf("durationMs" to env.now() - begin))
        return LegResult(spec.legId, LegOutcome.DONE, path.size, calibration = calibration(), trail = recentTrail())
    }

    /** Start of a [ReportStall] hold, relayed to the pilot's log. */
    private fun stallEvent(stall: ReportStall, now: Long, view: RobotView, edge: Int) =
        env.event(ReportStall.EVENT, ReportStall.holdText(), mapOf("edge" to edge, "hold" to stall.count,
            "stateAgeMs" to now - view.devicePrevious, "positionAgeMs" to now - view.positionPrevious))

    /** Safety stop: pose, delays and track reported to the pilot (Fold log) for the test analysis. */
    private fun failed(text: String): LegResult {
        quietly { env.event("leg_failure", tr("Autonomous route tracking stopped: $text", "Suivi autonome arrêté : $text"), lastDiagnostic + writeSummary() + mapOf("edge" to index + 1, "edges" to path.size)) }
        return LegResult(spec.legId, LegOutcome.FAILED, index, text, calibration = calibration(), trail = recentTrail())
    }

    private suspend fun followAll(from: Int): Int {
        var at = from
        while (at < path.size) {
            // Blades continuous within a zone: stop only when the zone changes and for the base.
            val blades = spec.cutting && path[at].bladesOn
            var to = at + 1
            while (to < path.size && (spec.cutting && path[to].bladesOn) == blades) to++
            val reached = if (spec.lastArrivalM != null && to == path.size) followPath(at, to, spec.lastArrivalM) else followPath(at, to, null)
            if (reached < to) return reached
            at = to
        }
        return path.size
    }

    private fun obstacleHits(position: Point, next: Point, escaping: Boolean): List<LegObstacle> =
        env.obstacles().filter { obstacle ->
            FollowObstacleGuard.intrudes(Point(obstacle.x, obstacle.y), position, next, obstacle.radiusM,
                obstacle.exclusionRadiusM, obstacle.planned, escaping)
        }

    /** Pauses in the robot's reports during the range followed, for [checkTurning]. Out of [followPath], at its size limit (tools/check-dex-registers.py). */
    private var rangeStall = ReportStall()
    private fun reportCaster(e: CasterDrift.Episode, edge: Int, position: Point) {
        env.event(CasterDrift.EVENT, tr("Robot turned %.0f° to the %s against its steering", "Robot tourné de %.0f° vers la %s contre sa direction")
            .format(e.againstDeg, tr(e.side.en, e.side.fr)), mapOf("side" to e.side.name, "againstDeg" to e.againstDeg,
            "durationMs" to e.durationMs, "angular" to e.angular, "edge" to edge, "x" to position.x, "y" to position.y))
    }

    private fun reportTurnRetry(edge: Int, position: Point, reportedHeading: Double, retried: Int) {
        env.event("route_turn_retry", tr("No rotation for ${TurnStart.STALL_MS / 1000} s: spin asked again ($retried/${TurnStart.STALL_RETRIES})",
            "Aucune rotation depuis ${TurnStart.STALL_MS / 1000} s : pivot redemandé ($retried/${TurnStart.STALL_RETRIES})"),
            mapOf("edge" to edge, "x" to position.x, "y" to position.y, "heading" to reportedHeading))
    }

    private fun newStall() = ReportStall().also { rangeStall = it }
    private fun checkTurning(bladeBits: Int) = check(bladeBits == 1) { rangeStall.bladesStopped(env.now()) }

    /** Follows path[from until to) with a single blade state, without STOP at aligned vertices. Returns the index reached. */
    private suspend fun followPath(from: Int, to: Int, lastArrivalM: Double?): Int {
        val heightMm = spec.heightMm
        val atBase = spec.baseApproach != null && path[to - 1].b == spec.baseApproach
        val finalArrivalM = lastArrivalM ?: if (atBase) 0.05 else RangeArrival.TARGET_M
        index = from
        if (spec.watchBattery) {
            val start = env.view(); val startAt = env.now()
            val live = start.telemetry
            NavSafety.tickFailure(startAt - start.devicePrevious, live.battery, live.sensorStatus, true, RouteRecharge.RESERVE_PERCENT)?.let { error(it) }
            if (returnRequired(requireNotNull(live.battery), live.x, live.y)) return from
        }
        val blades = spec.cutting && path[from].bladesOn
        check((from until to).all { (spec.cutting && path[it].bladesOn) == blades }) { tr("Inconsistent blade range", "Plage de lames incohérente") }
        fun showIndex(i: Int) {
            if (spec.shown) env.progress(LegProgress(spec.legId, i + 1, path.size, "${if (blades) tr("Cutting", "Coupe") else tr("Transit, blades OFF", "Transit lames OFF")} · ${i + 1}/${path.size}", blades))
        }
        showIndex(from)
        // Manual mode (state 20) also with blades OFF: the firmware only publishes the bumper contact (-1014) that way.
        // Except when leaving the station, and while recording an outline (manual mode would end the recording).
        val recording = spec.drawState != null
        val bumperWatch = !spec.departure && !recording
        // Blades refused before any command (gateway battery too low); blades-OFF ranges are still followed.
        if (blades) env.cuttingFailure()?.let { error(it) }
        if ((blades || bumperWatch) && env.view().telemetry.robotState != 20) {
            env.send(commands.manualMow(1, 0, heightMm), "ROUTE_MANUAL_MODE")
            val modeDeadline = env.now() + 3000
            while (env.view().telemetry.robotState != 20) {
                env.linkProblem()?.let { error(it) }
                check(env.now() < modeDeadline) {
                    if (blades) tr("Manual mowing mode not confirmed", "Mode tonte manuelle non confirmé") else tr("Bumper detection inactive: manual mode with blades OFF not confirmed", "Détection bumper inactive : mode manuel lames OFF non confirmé") }
                env.hostFailure()?.let { error(it) }
                env.delay(200)
            }
        }
        // Stop only when the blade state changes; OFF confirmed before any link.
        env.send(commands.stop(), "ROUTE_WAYPOINT_STOP")
        reckoning.sent(env.now(), 0, 0)
        val bladeGate = RouteBladeGate.unique("ROUTE_BLADES_${from}_${if (blades) "ON" else "OFF"}", blades)
        env.onWritten { label, at -> bladeGate.written(label, at); if (label.startsWith("ROUTE_MOVE")) moveWritten(label, at) }
        // Recording an outline: no blade command (it would put the robot in manual mode); blades stopped, read as for any
        // blades-OFF range.
        if (recording && !blades) bladeGate.written(bladeGate.label, env.now())
        else env.send(if (blades || !bumperWatch) commands.manualBlades(blades, heightMm) else commands.manualMow(1, 0, heightMm), bladeGate.label)
        val begin = env.now()
        val meters = (from until to).sumOf { path[it].meters }
        // Long range (full border): proportional budget, at least 5 cm/s on average.
        val budgetMs = 120_000L + (meters / 0.05 * 1000).toLong()
        val motionProgress = MotionProgressGuard()
        // First motion command of the range: rotation started progressively from standstill ([TurnStart]).
        var motionStart = -1L
        val pivotStall = PivotStall()
        val escapeLatch = FollowObstacleGuard.EscapeLatch()
        // Forward arcs on the blades-on ranges only. 2026-12-14 (1.48.9, withdrawn before install): on blades-off ranges too,
        // the arc of the dock-exit transit put the chassis out of its safe corridor before the no-room check could pivot,
        // and a pivot U-turn link exists because a rolling turn does not fit inside the zone there.
        val follower = PathFollower(path, from, to, finalArrivalM).also { it.slide = slideVelocity; it.slope = slopeMemory; it.slipSensor = tiltSlip; it.rocking = spec.rocking && blades }
        val returnFrom = ReturnDrift.returnFrom(path, spec.baseApproach)
        // End of range confirmed by a position measured after the stop (except the base approach, followed by docking).
        val arrival = if (atBase) null else RangeArrival(DeadReckoning.ROUTE_COMMAND_DELAY_MS)
        var fixAt = 0L
        var progressAt = begin; var best = Double.POSITIVE_INFINITY; var bestIndex = from
        var bladeObserved = !blades; var keepalive = 0L; var queryAt = 0L; var lastProgressAt = 0L
        var bladeObservedAt: Long? = null
        // Robot link kept alive here as the pilot does (sync every 5 s, report subscription every 8 s): during an autonomous
        // route tracking, the pilot writes nothing. Renewed from the start: the pilot's subscription expires 10 s after its last
        // renewal (up to 8 s before the launch), otherwise positions stop at the start of the tracking.
        var nextSync = begin; var nextReports = begin
        val stall = newStall()
        val heightSince = env.wall()
        val heightBudgetMs = HeightSequence.timeoutMs(env.view().telemetry.bladeHeightMm, heightMm)
        var heightReady = !blades || spec.fixedHeight
        /** Protection raised while waiting for the contact code: time and stop reason if no contact follows. */
        var latch: Pair<Long, String>? = null
        // Blades-OFF range starting under 25 with the bumper and lift clear ([OffMapLatch.offPath]): the robot is still
        // outside its task area after a recovery and this range is the way back in. 2026-12-24 18:43:46: the 1 m link
        // back onto the route stopped on that same 25 before its first move, the mowing ended there and the user had to
        // drive it forward by hand. Carried through until 25 clears or for [INHERITED_OFF_MAP_M] at most; a new 25 after
        // it cleared, a contact code or a bumper or lift bit stop as usual.
        val inherited = InheritedOffMap.at(env.view().telemetry, blades)
        inherited?.let { env.event("route_inherited_off_map", tr("Range started outside the task area (self-check 25, sensors clear): driven back in",
            "Tronçon commencé hors de la zone de travail (self-check 25, capteurs libres) : retour dans la zone"),
            mapOf("edge" to from, "x" to it.from.x, "y" to it.from.y, "maxM" to INHERITED_OFF_MAP_M)) }
        // Bumper contact on the main edges: bypass rather than stopping the mission.
        env.armBypass(spec.shown)
        try {
            while (true) {
                // Robot view before the time: a report arriving in between (other thread) would have a negative age.
                val view = env.view()
                val now = env.now()
                env.contact()?.let { contact -> throw LegEncounter(follower.index, contact, emptyList(), tr("Bumper contact (${contact.code})", "Contact bumper (${contact.code})")) }
                env.hostFailure()?.let { error(it) }
                if (blades) env.cuttingFailure()?.let { error(it) }
                env.linkProblem()?.let { error(it) }
                if (now >= nextSync) { env.send(commands.sync(), "ROUTE_SYNC"); nextSync = now + 5000 }
                if (now >= nextReports) { env.send(commands.reports(true, periodMs = 200), "ROUTE_REPORTS_KEEP"); nextReports = now + 8000 }
                // Reports paused for a few seconds (robot camera starting, a late position): robot stopped and waited for
                // ([ReportStall]). Blades on too since 2026-12-20 (a 2.9 s gap in the positions ended a mowing until resumed by
                // hand): the robot stands with its blades turning, as while they spin up, and the firmware still stops them
                // on a lift.
                when (stall.step(now, ReportStall.stale(now - view.devicePrevious, now - view.positionPrevious))) {
                    ReportStall.Step.STOP -> {
                        env.purge(); env.send(commands.movement(0, 0), "ROUTE_STALL_STOP"); reckoning.sent(now, 0, 0)
                        stallEvent(stall, now, view, follower.index + 1)
                        env.delay(200); continue
                    }
                    ReportStall.Step.WAIT -> {
                        // Manual mode kept alive as for any commanded stop.
                        if (blades && now >= keepalive) { env.send(commands.manualBlades(true, heightMm), "ROUTE_STALL_BLADES_KEEPALIVE"); keepalive = now + 600 }
                        else if (!blades && bumperWatch && now >= keepalive) { env.send(commands.manualMow(1, 0, heightMm), "ROUTE_BUMPER_KEEPALIVE_OFF"); keepalive = now + 500 }
                        env.send(commands.movement(0, 0), "ROUTE_STALL_WAIT"); reckoning.sent(now, 0, 0)
                        env.delay(200); continue
                    }
                    ReportStall.Step.RESUMED -> {
                        // Restart from standstill: progress timers and the gentle turn start begin again.
                        motionProgress.reset(); progressAt = now; motionStart = -1L
                        env.event(ReportStall.EVENT + "_end", ReportStall.resumeText(), mapOf("edge" to follower.index + 1, "hold" to stall.count))
                    }
                    ReportStall.Step.RUN, ReportStall.Step.FAIL -> Unit
                }
                val live = view.telemetry
                NavSafety.automaticPositionFailure(now - view.positionPrevious, live.x, live.y)?.let { error(it) }
                NavSafety.tickFailure(now - view.devicePrevious, live.battery, live.sensorStatus, true, RouteRecharge.RESERVE_PERCENT)?.let { error(it) }
                // Beyond the robot's own map: self-check 25 published on the leg's sections is not a contact ([OffMapLatch]),
                // blades on or off (a mowing leg in an area drawn on the phone only); for a blade-OFF move to a point
                // ([LegSpec.latchFree]), nowhere as long as the bumper and lift are clear. A real contact still stops it
                // through the bumper bits and the contact code.
                val offMapLatch = (spec.offMapSections.isNotEmpty() && OffMapLatch.ignored(live.selfCheck, live.sensorStatus,
                    OffMapLatch.onSections(live.x?.let { x -> live.y?.let { y -> Point(x, y) } }, spec.offMapSections))) ||
                    (!blades && spec.latchFree && OffMapLatch.joystickIgnored(live.selfCheck, live.sensorStatus)) || inherited?.holds(live) == true
                val protectionUp = !(live.robotState in (if (spec.departure) listOf(11, 15, 20, 39) else listOfNotNull(11, 20, spec.drawState)) && (SelfCheck.nominal(live.selfCheck) || offMapLatch))
                // Protection waiting for the contact code: cleared, or delay elapsed without contact → stop on the protection.
                latch?.let { (since, reason) -> if (!protectionUp || now - since >= CollisionLatch.CONTACT_GRACE_MS) error(reason) }
                // Positioning loss (weak satellite signal) with the robot still driving: ridden through for a few seconds.
                val riding = protectionUp && latch == null &&
                    positioningGrace.rides(now, live.robotState, live.selfCheck, live.x?.let { x -> live.y?.let { y -> Point(x, y) } })
                if (!protectionUp) positioningGrace.reset()
                if (riding && !ridingPositioning) env.event(PositioningGrace.EVENT,
                    tr("Positioning lost (self-check ${live.selfCheck}): route continued for a few seconds", "Positionnement perdu (self-check ${live.selfCheck}) : trajet poursuivi quelques secondes"),
                    mapOf("selfCheck" to live.selfCheck, "edge" to follower.index, "x" to live.x, "y" to live.y,
                        "maxMs" to PositioningGrace.MAX_MS, "maxM" to PositioningGrace.MAX_M))
                if (!riding && ridingPositioning && protectionUp) env.event(PositioningGrace.EVENT + "_spent",
                    tr("Positioning still lost after the grace: robot stopped", "Positionnement toujours perdu après le délai de grâce : robot arrêté"),
                    mapOf("selfCheck" to live.selfCheck, "elapsedMs" to positioningGrace.elapsedMs(now), "edge" to follower.index))
                ridingPositioning = riding
                if (protectionUp && !riding) {
                    val reason = ProtectionPause.reason(live.robotState, live.selfCheck)
                    // Collision lock (25) published before the contact code (2026-10-15, 11:00:06): immediate stop, then the
                    // contact read from the error history gives the back-off and the bypass ([CollisionLatch]).
                    if (latch == null) {
                        if (!CollisionLatch.mayAnnounceContact(live.robotState, live.selfCheck)) error(reason)
                        latch = now to reason
                        env.purge(); env.send(commands.movement(0, 0), "ROUTE_LATCH_STOP"); reckoning.sent(now, 0, 0)
                        env.event("route_latch_wait", tr("Robot protection: stopped, waiting for the contact code", "Protection du robot : arrêt, code de contact attendu"), mapOf("selfCheck" to live.selfCheck,
                            "robotState" to live.robotState, "edge" to follower.index, "graceMs" to CollisionLatch.CONTACT_GRACE_MS))
                        keepalive = 0L; queryAt = 0L
                    }
                    // Blades stopped, manual mode kept alive (the robot only publishes the contact that way), errors queried.
                    if ((blades || bumperWatch) && now >= keepalive) { env.send(commands.manualMow(1, 0, heightMm), "ROUTE_LATCH_BUMPER_OFF"); keepalive = now + 500 }
                    if (now >= queryAt) { env.send(commands.errorQuery(), "ROUTE_LATCH_ERRORS"); queryAt = now + 500 }
                    env.delay(100); continue
                }
                val published = Point(requireNotNull(live.x), requireNotNull(live.y))
                val reportedHeading = requireNotNull(live.heading).also { check(it.isFinite()) }
                val bladeBits = (requireNotNull(live.sensorStatus) shr 9) and 7
                if (blades && bladeGate.confirmed(view.devicePrevious, bladeBits)) bladeObserved = true
                if (!blades && !(bladeGate.confirmed(view.devicePrevious, bladeBits))) {
                    check(now - begin < 3000) { tr("Blade stop not confirmed", "Arrêt lames non confirmé") }
                    env.delay(200); continue
                }
                if (!heightReady) {
                    if (HeightSequence.reached(live, heightMm, heightSince)) {
                        heightReady = true
                        env.event("route_height", tr("Height $heightMm mm reported before cutting", "Hauteur $heightMm mm rapportée avant la coupe"), mapOf("waitMs" to now - begin))
                    } else {
                        check(now - begin < heightBudgetMs) { tr("Height $heightMm mm not reported (${live.bladeHeightMm ?: "—"} mm)", "Hauteur $heightMm mm non rapportée (${live.bladeHeightMm ?: "—"} mm)") }
                        if (blades && bladeObserved) checkTurning(bladeBits)
                        if (spec.shown) env.progress(LegProgress(spec.legId, from + 1, path.size, tr("Height setting $heightMm mm · ${live.bladeHeightMm ?: "—"} mm reported", "Réglage hauteur $heightMm mm · ${live.bladeHeightMm ?: "—"} mm rapportés"), blades))
                        progressAt = now
                        env.delay(200); continue
                    }
                }
                // Blades up to speed before moving ([BladeSpinUp]).
                if (blades && bladeObserved && bladeObservedAt == null) bladeObservedAt = now
                if (BladeSpinUp.holding(blades, bladeObservedAt, now)) {
                    check(bladeObserved || now - begin < 5000) { tr("Blade rotation not confirmed", "Rotation lames non confirmée") }
                    if (bladeObserved) checkTurning(bladeBits)
                    if (spec.shown) env.progress(LegProgress(spec.legId, from + 1, path.size, tr("Blades spinning up", "Lancement des lames"), blades))
                    // Blade command renewed as while moving: without it the robot pips, then drops the start (1.28.3).
                    if (now >= keepalive) { env.send(commands.manualBlades(true, heightMm), "ROUTE_BLADES_KEEPALIVE"); keepalive = now + 600 }
                    if (now >= queryAt) { env.send(commands.errorQuery(), "ROUTE_ERRORS"); queryAt = now + 500 }
                    env.send(commands.movement(0, 0), "ROUTE_WAIT_BLADES"); reckoning.sent(now, 0, 0)
                    motionProgress.reset(); progressAt = now
                    env.delay(200); continue
                }
                if (spec.watchBattery && returnRequired(requireNotNull(live.battery), published.x, published.y)) {
                    env.purge(); env.send(commands.stop(), "ROUTE_LOW_BATTERY_STOP")
                    return follower.index
                }
                if (blades && bladeObserved) checkTurning(bladeBits)
                if (blades) check(bladeObserved || now - begin < 5000) { tr("Blade rotation not confirmed", "Rotation lames non confirmée") }
                // Positions at 1 Hz: command on the predicted pose, checks on the measured pose.
                // Published heading realigned on the travelled direction (the LUBA 2 may publish a wrong heading when stopped).
                val fixed = view.positionPrevious != fixAt
                if (fixed) { fixAt = view.positionPrevious; reckoning.fix(published, reportedHeading, fixAt) }
                val heading = reckoning.heading(reportedHeading)
                // Rotation centre: the published point is 8 cm behind it ([DeadReckoning.PUBLISHED_POINT_BEHIND_M]).
                val position = reckoning.measured ?: reckoning.center(published, heading)
                if (fixed) slideMeter.update(position, env.wall(), reckoning.rotationSlide)?.let(::reportSlide)
                val headingTrusted = reckoning.headingConfirmed
                env.confirmedHeading(heading.takeIf { headingTrusted })
                val predicted = reckoning.predict(now) ?: RobotPose(position, heading)
                lastDiagnostic = mapOf("x" to position.x, "y" to position.y, "publishedX" to published.x, "publishedY" to published.y,
                    "reportedHeading" to reportedHeading, "heading" to heading,
                    "headingTrusted" to headingTrusted, "predictedX" to predicted.position.x, "predictedY" to predicted.position.y,
                    "predictedHeading" to predicted.headingDegrees, "positionAgeMs" to now - view.positionPrevious,
                    "deviationM" to follower.deviation(position), "robotState" to live.robotState)
                val previousIndex = follower.index
                val speedPercent = spec.speedPercent
                // Heading not confirmed, or pivot not measured yet: slow advance; adaptive speed on the slowed stretches and degraded RTK.
                val setLinear = AdaptiveSpeed.setLinear(speedPercent, spec.speedCaps, path, follower.index, predicted.position, live, env.wall(), spec.adaptiveSpeed)
                // Slope slow-down ([PathFollower.slopeSpeedLimit]) off since 1.49.49: in the field it slowed flat ground too
                // (slip remembered there) and at about 0.15 m/s the heading swung about 27° every second, against about 7° at
                // full speed. Kept in PathFollower for a later, narrower trigger.
                val linearLimit = if (!headingTrusted) minOf(setLinear, DeadReckoning.UNCONFIRMED_LINEAR) else reckoning.postPivotLinear(setLinear)
                val command = follower.command(predicted.position, predicted.headingDegrees, linearLimit,
                    PathFollower.angularLimit(speedPercent).let { if (recording) minOf(it, fr.luba.poc.mapsync.MapSyncPlanner.TRACE_ANGULAR) else it },
                    reckoning.degreesPerUnit, reckoning.metersPerUnit,
                    RangeArrival.APPROACH_MIN_LINEAR, follower.deviation(position), reckoning.rotationCalibrated)
                index = follower.index
                // Slope state and the command it gave, in the failure report (2026-12-12: no way to tell from the logs
                // why the mower kept turning towards the fence on the footpath slope).
                val tilt = env.tilt()
                lastDiagnostic = lastDiagnostic + follower.slopeDiagnostics() + mapOf("linearCmd" to command.linear,
                    "angularCmd" to command.angular, "tiltX" to tilt?.x, "tiltY" to tilt?.y, "tiltZ" to tilt?.z)
                // Route ahead for the gateway camera: an object beside it is no reason to stop ([PathAhead]).
                PathAhead.points = PathAhead.ahead(position, (follower.index until to).map { path[it].b })
                if (follower.index != previousIndex) showIndex(follower.index)
                val edge = path[follower.index]
                // Return to base: drift tolerated up to 1 m, chassis inside the safe surface and outside the base zone.
                // Pivot on a slope: slide tolerated up to 60 cm during the pivot and the reconvergence (2026-10-15).
                val sliding = slide.update(follower.pivoting, position, follower.deviation(position))
                ReturnDrift.failure(follower.deviation(position), follower.index, follower.index >= returnFrom, position, spec.baseZone, sliding) { p ->
                    guard?.bodySafe(p) ?: false }?.let { error(it) }
                if (spec.sampling && spec.shown && edge.cutting) {
                    val near = (maxOf(from, follower.index - 1)..minOf(to - 1, follower.index + 1)).map { path[it] }.filter { it.cutting }.map { listOf(it.a, it.b) }
                    SignalCoverage.sample(live, env.wall(), near, env.tilt())?.let { sample -> env.sample(sample) }
                }
                if (trail.lastOrNull()?.distance(position)?.let { it > 0.03 } != false) {
                    trail.addLast(position); while (trail.size > TRAIL_POINTS) trail.removeFirst()
                }
                if (spec.shown && now - lastProgressAt >= 1000) {
                    lastProgressAt = now
                    env.progress(LegProgress(spec.legId, follower.index + 1, path.size, "${if (blades) tr("Cutting", "Coupe") else tr("Transit, blades OFF", "Transit lames OFF")} · ${follower.index + 1}/${path.size}", blades))
                }
                if (command.done) {
                    // Very short range: wait for blade confirmation while stopped rather than failing.
                    if (blades && !bladeObserved) { env.send(commands.movement(0, 0), "ROUTE_WAIT_BLADES"); reckoning.sent(now, 0, 0); env.delay(200); continue }
                    when (RangeArrival.settle(arrival, now, fixAt, position, follower, path[to - 1].b)) {
                        null -> {
                            // Commanded stop: standing still is normal, blades and bumper detection kept alive.
                            motionProgress.reset(); progressAt = now
                            if (blades && now >= keepalive) { env.send(commands.manualBlades(true, heightMm), "ROUTE_BLADES_KEEPALIVE"); keepalive = now + 600 }
                            if (!blades && bumperWatch && now >= keepalive) { env.send(commands.manualMow(1, 0, heightMm), "ROUTE_BUMPER_KEEPALIVE_OFF"); keepalive = now + 500 }
                            if (now >= queryAt) { env.send(commands.errorQuery(), "ROUTE_ERRORS"); queryAt = now + 500 }
                            env.send(commands.movement(0, 0), "ROUTE_SETTLE $to"); reckoning.sent(now, 0, 0); env.delay(200); continue
                        }
                        false -> {
                            env.event("route_settle", tr("Stopped before the end point of the range: approach resumed", "Arrêt avant le point de fin de plage : approche reprise"), mapOf("edge" to to, "approach" to arrival?.approaches,
                                "distanceM" to arrival?.distanceM, "remainingM" to arrival?.remainingM, "x" to position.x, "y" to position.y))
                            continue
                        }
                        true -> break
                    }
                }
                val distance = position.distance(edge.b)
                if (follower.index > bestIndex || distance < best - 0.03) { bestIndex = follower.index; best = distance; progressAt = now }
                val linear = command.linear
                if (motionStart < 0 && (linear != 0 || command.angular != 0)) motionStart = now
                val angular = TurnStart.limit(command.angular, now - motionStart, spec.gentleStart)
                when (pivotStall.update(now, linear, angular, reportedHeading)) {
                    PivotStall.Verdict.BLOCKED -> error(TurnStart.blocked(follower.index + 1))
                    PivotStall.Verdict.RETRY -> {
                        // Spin ignored for 3 s: stopped, then asked again from standstill (ramp restarted).
                        reportTurnRetry(follower.index + 1, position, reportedHeading, pivotStall.retried)
                        env.send(commands.movement(0, 0), "ROUTE_TURN_RETRY"); reckoning.sent(now, 0, 0); env.delay(TurnStart.STALL_PAUSE_MS)
                        motionStart = -1L; progressAt = env.now(); continue
                    }
                    PivotStall.Verdict.TURNING -> {}
                }
                if (linear == 0 || follower.rockingNow) progressAt = now
                check(now - progressAt < 15000) { tr("No progress for 15 s (edge ${follower.index + 1})", "Absence de progression depuis 15 s (arête ${follower.index + 1})") }
                check(now - begin < budgetMs) { tr("Range too long: %.0f m not covered in %d s", "Plage trop longue : %.0f m non parcourus en %d s").format(meters, budgetMs / 1000) }
                // Multi-point turn ([PathFollower.rocking]): back and forth on purpose, watched like a pivot.
                check(!motionProgress.blocked(position, view.positionPrevious, now, if (follower.rockingNow) 0 else linear)) { tr("Presumed blockage: no translation for 3 s, bumper contact not confirmed", "Blocage présumé : aucune translation depuis 3 s, contact bumper non confirmé") }
                val rad = Math.toRadians(heading)
                // Projection in front of the robot: distance travelled before the next position (1 Hz) and the reaction,
                // bounded by the next stop (corner or end of range).
                // Backwards stroke of a multi-point turn: the projection is behind the robot.
                val reach = if (linear < 0) -0.25 else minOf(maxOf(0.25, linear * reckoning.metersPerUnit * 1.5), command.stopDistanceM)
                // Forward: along the arc the steering commands, not straight on along the current heading. 2026-12-07
                // 09:43–09:44 on the way to the gate at (4, 23), weaving: the straight projection left the corridor while
                // the robot was already turning back, and each such stop meant a back-off (user: pauses when nearing
                // another area in transit, although a suitable route was already plotted).
                val turn = if (linear > 0) (angular * reckoning.degreesPerUnit * reach / (linear * reckoning.metersPerUnit))
                    .coerceIn(-PROJECTION_TURN_MAX_DEGREES, PROJECTION_TURN_MAX_DEGREES) else 0.0
                // Checked as a straight move along the chord of that arc, chassis along the chord (the envelope models
                // translations and pivots, not both at once).
                val chordHeading = heading + turn / 2
                val chord = Math.toRadians(chordHeading)
                val projectedFrom = if (linear > 0) RobotPose(position, chordHeading) else RobotPose(position, heading)
                val next = if (linear == 0) RobotPose(position, heading + if (angular > 0) 6.0 else -6.0)
                    else if (linear < 0) RobotPose(Point(position.x + reach * cos(rad), position.y + reach * sin(rad)), heading)
                    else RobotPose(Point(position.x + reach * cos(chord), position.y + reach * sin(chord)), chordHeading)
                // Escape out of an obstacle reserve: same checks, obstacles at their physical radius.
                val escapeEdge = follower.escaping(position)
                val escaping = escapeLatch.update(escapeEdge) { obstacleHits(position, next.position, false).isNotEmpty() }
                val intruding = obstacleHits(position, next.position, escaping)
                // Stroke of a multi-point turn without room (obstacle, edge of the zone): this turn pivots in place, as before.
                if (follower.rockingNow && (intruding.isNotEmpty() || spec.baseZone?.tooCloseToTurn(position) == true ||
                        (headingTrusted && guard?.motionCollision(projectedFrom, next) != null))) {
                    follower.noRoom(); continue }
                // Obstacle added during the mission (absent from the prepared route): bypass.
                val added = intruding.filter { !it.planned }
                if (spec.shown && added.isNotEmpty()) throw LegEncounter(follower.index, null, added, tr("Obstacle added on the route", "Obstacle ajouté sur le trajet"))
                // Obstacle already bypassed by the route: the pilot resumes with a back-off and a link ([DriftRecovery]).
                check(intruding.isEmpty()) { if (added.isEmpty()) DriftRecovery.OBSTACLE_RESERVE else tr("Local obstacle added inside the robot envelope", "Obstacle local ajouté dans l'enveloppe robot") }
                val envelopeGuard = if (escapeEdge) physicalGuard ?: guard else guard
                // Oriented envelope only with a confirmed heading; otherwise slow advance, centre and deviation checked.
                // Escape in a straight line of a chassis already overlapping an edge: allowed while it only moves away.
                val leaving = escapeEdge && next.position != position && envelopeGuard?.leavesStraight(position, next.position, projectedFrom.headingDegrees) == true
                check(!headingTrusted || envelopeGuard == null || leaving || envelopeGuard.motionCollision(projectedFrom, next) == null ||
                    (linear > 0 && envelopeGuard.poseSafe(RobotPose(position, heading)) && alongRouteClear(envelopeGuard, position, reach, follower.index))) { tr("Robot envelope outside the safe corridor", "Enveloppe robot hors du couloir sûr") }
                // Frames still waiting (slow link, 2026-12-06 gateway on 2.4 GHz Wi-Fi): keepalives and queries wait, at most
                // [LINK_BACKLOG_LATE_MS] late, so the move goes first, as the joystick only sends on an empty queue.
                val backlog = env.pendingWrites() > 0
                fun due(at: Long): Boolean = now >= at && (!backlog || now >= at + LINK_BACKLOG_LATE_MS).also { if (!it) deferredFrames++ }
                if (blades && due(keepalive)) { env.send(commands.manualBlades(true, heightMm), "ROUTE_BLADES_KEEPALIVE"); keepalive = now + 600 }
                if (!blades && bumperWatch && due(keepalive)) { env.send(commands.manualMow(1, 0, heightMm), "ROUTE_BUMPER_KEEPALIVE_OFF"); keepalive = now + 500 }
                // Bumper contact read from the error history: queried twice per second.
                if (due(queryAt)) { env.send(commands.errorQuery(), "ROUTE_ERRORS"); queryAt = now + 500 }
                movesSent++
                val moveLabel = "ROUTE_MOVE ${follower.index} $linear $angular #${++moveSeq}"
                synchronized(queuedMoves) { queuedMoves[moveLabel] = now; while (queuedMoves.size > 50) queuedMoves.remove(queuedMoves.keys.first()) }
                env.send(commands.movement(linear, angular), moveLabel)
                reckoning.sent(now, linear, angular)
                casterDrift.update(now, linear, angular, reportedHeading)?.let { reportCaster(it, follower.index + 1, position) }
                env.delay(200)
            }
        } finally { env.armBypass(false); env.onWritten(null); env.confirmedHeading(null); slideMeter.flush()?.let(::reportSlide) }
        env.purge(); env.send(commands.stop(), "ROUTE_SEGMENT_STOP")
        reckoning.sent(env.now(), 0, 0)
        return to
    }

    companion object {
        /** Distance a blades-OFF range that starts outside the task area may drive under that 25 to get back in. */
        const val INHERITED_OFF_MAP_M = 1.5
        /** Longest delay of a keepalive or error query behind a write backlog: keepalives at most 1.1 s apart, queries 1.1 s. */
        const val LINK_BACKLOG_LATE_MS = 600L
        /** Largest turn of the projected arc of the envelope check (the steering's own turn over the projection). */
        const val PROJECTION_TURN_MAX_DEGREES = 30.0
        const val TRAIL_POINTS = 400
        /** Event for a measured pivot slide (fields x, y, vx, vy, seconds, atMs), relayed to the pilot. */
        const val PIVOT_SLIDE_EVENT = "pivot_slide"
    }
}

/**
 * A blades-OFF range that started under 25 with the sensors clear ([OffMapLatch.offPath]), at [from]: that 25 is
 * carried through while it lasts, within [LegRunner.INHERITED_OFF_MAP_M] of [from]; once it clears or the robot gets
 * further, it is over for the range.
 */
internal class InheritedOffMap private constructor(val from: Point) {
    private var active = true

    fun holds(t: Telemetry): Boolean {
        if (!active) return false
        val here = t.x?.let { x -> t.y?.let { y -> Point(x, y) } }
        if (!OffMapLatch.offPath(t.selfCheck, t.sensorStatus) || here == null || here.distance(from) > LegRunner.INHERITED_OFF_MAP_M) active = false
        return active
    }

    companion object {
        fun at(t: Telemetry, blades: Boolean): InheritedOffMap? {
            if (blades || !OffMapLatch.offPath(t.selfCheck, t.sensorStatus)) return null
            val x = t.x ?: return null; val y = t.y ?: return null
            return InheritedOffMap(Point(x, y))
        }
    }
}
