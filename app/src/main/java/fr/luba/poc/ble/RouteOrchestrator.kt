@file:Suppress("DEPRECATION")
package fr.luba.poc.ble

import fr.luba.poc.autonomy.LegResult
import fr.luba.poc.vision.CameraCheck
import fr.luba.poc.autonomy.WheelStall
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import fr.luba.poc.Clock
import fr.luba.poc.alerts.*
import fr.luba.poc.autonomy.GatewayDetachment
import fr.luba.poc.autonomy.LegFrames
import fr.luba.poc.autonomy.LegObstacle
import fr.luba.poc.autonomy.LegOutcome
import fr.luba.poc.autonomy.LegProgress
import fr.luba.poc.autonomy.LegRunner
import fr.luba.poc.autonomy.LegSpec
import fr.luba.poc.autonomy.PileLeave
import fr.luba.poc.autonomy.RemoteLegs
import fr.luba.poc.autonomy.PivotStall
import fr.luba.poc.autonomy.TurnStart
import fr.luba.poc.diagnostics.*
import fr.luba.poc.difficulty.DifficultyKind
import fr.luba.poc.gateway.GatewayLink
import fr.luba.poc.gateway.GatewayOta
import fr.luba.poc.history.MowingCalibration
import fr.luba.poc.history.TaskEventType
import fr.luba.poc.history.TaskKind
import fr.luba.poc.history.TrackingLink
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.*
import fr.luba.poc.mowing.*
import fr.luba.poc.obstacles.*
import fr.luba.poc.vision.CameraStop
import fr.luba.poc.planning.DockClearance
import fr.luba.poc.planning.ReturnLaneStore
import fr.luba.poc.planning.RoutePlanning
import fr.luba.poc.protocol.*
import fr.luba.poc.simulation.*
import java.time.LocalTime
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import fr.luba.poc.maintenance.CasterDrift
import fr.luba.poc.vision.WeedScan
import android.app.Application
import fr.luba.poc.autonomy.TiltMountSpec
import fr.luba.poc.map.PhoneMount
import fr.luba.poc.map.ReliefSettings

/**
 * Route missions (mowing, surveys, station trips): preparation, tracking from the phone or by the gateway, recharge and resume, checkpoints and gateway update resume.
 *
 * Extracted from [RobotBle] by delegation: the host keeps the shared link and state, this class owns its own
 * state; the forwarders below list what it still reads from the host.
 */
@SuppressLint("MissingPermission")
internal class RouteOrchestrator(private val host: RobotBle) {
    /** Robot turning against its steering during local tracking ([fr.luba.poc.maintenance.CasterDrift]). */
    private val casterDrift = CasterDrift.Detector()
    // Host members used here (forwarders keep the moved code unchanged).
    private fun update(block: (RobotUi) -> RobotUi) = host.update(block)
    private fun event(kind: String, text: String, fields: Map<String, Any?> = emptyMap()) = host.event(kind, text, fields)
    private val alerts get() = host.alerts
    private val returnLanes = ReturnLaneStore(host.getApplication()) { c -> event("route_return_lane", c.logText, c.fields) } // lanes alternated against ruts ([ReturnLanes])
    private var bladeHeightRequest
        get() = host.bladeHeightRequest
        set(value) { host.bladeHeightRequest = value }
    private var bladeMayBeOn
        get() = host.bladeMayBeOn
        set(value) { host.bladeMayBeOn = value }
    private var bladeOffPending
        get() = host.bladeOffPending
        set(value) { host.bladeOffPending = value }
    private var bladeOffWrittenAt
        get() = host.bladeOffWrittenAt
        set(value) { host.bladeOffWrittenAt = value }
    private var bladeStopVerified
        get() = host.bladeStopVerified
        set(value) { host.bladeStopVerified = value }
    private val checkpointWrites get() = host.checkpointWrites
    private var closing
        get() = host.closing
        set(value) { host.closing = value }
    private var commands
        get() = host.commands
        set(value) { host.commands = value }
    private var confirmedHeading: Double?
        get() = host.confirmedHeading
        set(value) { host.confirmedHeading = value }
    private var devicePrevious
        get() = host.devicePrevious
        set(value) { host.devicePrevious = value }
    private val difficulties get() = host.difficulties
    private var gatewayOutageSince
        get() = host.gatewayOutageSince
        set(value) { host.gatewayOutageSince = value }
    private var gatt: RobotLink?
        get() = host.gatt
        set(value) { host.gatt = value }
    private val handler get() = host.handler
    private var heightTarget: Int?
        get() = host.heightTarget
        set(value) { host.heightTarget = value }
    private var lastTelemetry
        get() = host.lastTelemetry
        set(value) { host.lastTelemetry = value }
    private val legs get() = host.legs
    /** Blades turning per the robot's own report (sensor bits 9–11 = 1), null without a report: drawn trail colour. */
    private fun bladesSpinning(t: Telemetry): Boolean? = t.sensorStatus?.let { ((it shr 9) and 7) == 1 }
    private val log get() = host.log
    private val navigation get() = host.navigation
    private val obstaclePhotos get() = host.obstaclePhotos
    private var periodic: Job?
        get() = host.periodic
        set(value) { host.periodic = value }
    private var positionPrevious
        get() = host.positionPrevious
        set(value) { host.positionPrevious = value }
    private var preparationJob: Job?
        get() = host.preparationJob
        set(value) { host.preparationJob = value }
    private val queue get() = host.queue
    private var readyAt
        get() = host.readyAt
        set(value) { host.readyAt = value }
    private val recovery get() = host.recovery
    private var remoteLegActive
        get() = host.remoteLegActive
        set(value) { host.remoteLegActive = value }
    /**
     * Mowing paused between two legs, robot stopped (gateway Bluetooth congestion, camera pause, link coming back): a
     * camera stop arriving then only extends the pause ([noteVisionStop]). 2026-12-06 15:40: a lost image reported during
     * the 5 s congestion pause ended the mowing with its report; the user: should be a pause, not a pop-up and failure.
     */
    @Volatile private var routeSettling = false
    private var routeBladeGate: RouteBladeGate?
        get() = host.routeBladeGate
        set(value) { host.routeBladeGate = value }
    private var routeBypassArmed
        get() = host.routeBypassArmed
        set(value) { host.routeBypassArmed = value }
    private var routeContact: RouteContact?
        get() = host.routeContact
        set(value) { host.routeContact = value }
    private var routeIntent: RouteIntent?
        get() = host.routeIntent
        set(value) { host.routeIntent = value }
    private val safetyTests get() = host.safetyTests
    private var slideField
        get() = host.slideField
        set(value) { host.slideField = value }
    private val state get() = host.state
    private val calibration get() = host.calibration
    private val signalSurveys get() = host.signalSurveys
    private var current: RobotBle.Operation?
        get() = host.current
        set(value) { host.current = value }
    private val taskHistory get() = host.taskHistory
    private val trailStore get() = host.trailStore
    private val trailWrites get() = host.trailWrites
    private var userDisconnected
        get() = host.userDisconnected
        set(value) { host.userDisconnected = value }
    private var workWindowEnding
        get() = host.workWindowEnding
        set(value) { host.workWindowEnding = value }

    /**
     * Tracking handed to the gateway ([fr.luba.poc.autonomy.LegRunner] on the Redmi): waits for its outcome while keeping
     * the map up to date (progress, trail, signal surveys), never writing to the robot. Returns the index reached like
     * `followAll`, or throws [ObstacleEncounter] / a safety stop error.
     */
    internal suspend fun runRemoteLeg(link: GatewayLink, spec: LegSpec, path: List<SimEdge>,
                                     obstacles: () -> List<LocalObstacle>, planned: () -> Set<String>, originOf: (Int) -> Int,
                                     navProgress: ((LegProgress) -> Unit)? = null): Int {
        // Read-only mode: the gateway writes the leg itself, out of reach of the send() barrier, so it is refused here.
        ModelSupport.refusal(state.value.selected?.name)?.let { error(it) }
        fun legObstacles() = obstacles().map { o -> LegObstacle(o.id, o.x, o.y, o.radiusM, o.exclusionRadiusM, o.id in planned()) }
        // Move to a point ([navProgress]): progress and trail kept by the navigation screen, not by the mowing route.
        val shown = spec.shown && navProgress == null
        val manoeuvreStats = ManoeuvreStats(path)
        val callbacks = object : RemoteLegs.Callbacks {
            override fun progress(progress: LegProgress) {
                navProgress?.let { show -> show(progress.copy(status = progress.status + if (progress.orphan) tr(" · Wi-Fi lost, the robot carries on alone", " · Wi-Fi coupé, le robot poursuit seul") else "")); return }
                if (!shown) return
                update { it.copy(robotRoute = it.robotRoute.copy(index = progress.index,
                    status = progress.status + if (progress.orphan) tr(" · Wi-Fi lost, the robot carries on alone", " · Wi-Fi coupé, le robot poursuit seul") else "")) }
                val live = state.value.telemetry
                val x = live.x; val y = live.y
                // Published point (8 cm behind the centre): enough for the duration, speed and deviation of a manoeuvre.
                if (progress.index >= 1) manoeuvreStats.update(Clock.now(), progress.index - 1,
                    if (x != null && y != null) Point(x, y) else null)?.let { host.logManoeuvre(it, "gateway") }
                if (x != null && y != null && progress.index >= 1) originOf(progress.index - 1).let { origin -> if (origin >= 0) recordMissionProgress(origin, Point(x, y)) }
            }
            override fun sample(sample: SignalSample) = signalSurveys.recordSurveySample(sample)
            override fun gatewayEvent(kind: String, text: String, fields: Map<String, Any?>) {
                host.event("gateway_leg_$kind", text, fields)
                if (kind == PileLeave.EVENT) host.dockExit.firmwareLeft = true
                if (kind == GatewayDetachment.EVENT) handler.post { alerts.gatewayDetached(text, fields) }
                if (kind == CasterDrift.EVENT) {
                    val side = CasterDrift.Side.entries.firstOrNull { it.name == fields["side"] }
                    val against = (fields["againstDeg"] as? Number)?.toDouble()
                    if (side != null && against != null) host.casterDrift(CasterDrift.Episode(Clock.now(), side, against,
                        (fields["durationMs"] as? Number)?.toLong() ?: 0L, (fields["angular"] as? Number)?.toInt() ?: 0), "gateway", logged = true)
                }
                // Slide measured by the gateway during a pivot: same learning as with local tracking.
                if (kind == LegRunner.PIVOT_SLIDE_EVENT) {
                    fun num(key: String) = (fields[key] as? Number)?.toDouble()
                    val x = num("x"); val y = num("y"); val vx = num("vx"); val vy = num("vy"); val seconds = num("seconds")
                    if (x != null && y != null && vx != null && vy != null && seconds != null)
                        handler.post { difficulties.learnSlide(SlideSample(x, y, vx, vy, seconds, (fields["atMs"] as? Number)?.toLong() ?: Clock.now()), "gateway") }
                }
            }
        }
        // The gateway alone writes to the robot as soon as tracking starts: nothing more is written from here (hold released on any exit),
        // and writes already queued or in flight finish first. A pilot write arriving after LEG_START would interrupt the tracking.
        remoteLegActive = true
        var leg: RemoteLegs.Leg? = null
        var delivered = false
        var windowAbort = false
        var stallAbort: String? = null
        val result = try {
            val drainUntil = SystemClock.elapsedRealtime() + 4000
            while ((queue.any { it is RobotBle.Operation.Write } || current is RobotBle.Operation.Write) && SystemClock.elapsedRealtime() < drainUntil) delay(50.milliseconds)
            check(queue.none { it is RobotBle.Operation.Write } && current !is RobotBle.Operation.Write) { tr("Writes to the robot still in progress: autonomous tracking not started", "Écritures encore en cours vers le robot : suivi autonome non lancé") }
            val started = legs.start(spec, callbacks)
            leg = started
            // Sending impossible (link closed): nothing is handed to the gateway, no hold is set.
            if (started.result.isCompleted) { legs.release(started); leg = null; started.result.await() }
            link.holdUntil = Long.MAX_VALUE
            if (spec.cutting && (spec.from until path.size).any { path[it].bladesOn }) bladeMayBeOn = true
            // Task history: one more tracking handed to the gateway (compared with tracking from the pilot).
            if (shown) update { s -> s.mowingRecord?.let { r -> s.copy(mowingRecord = r.copy(gatewayLegs = r.gatewayLegs + 1,
                links = r.links + TrackingLink.GATEWAY)) } ?: s }
            // New tracking accepted by the gateway: the phone is back on the robot, the drop marker goes away.
            if (state.value.gatewayDrop != null) update { it.copy(gatewayDrop = null) }
            event("gateway_leg_start", tr("Tracking handed to the gateway", "Suivi confié à la passerelle"), mapOf("leg" to spec.legId, "from" to spec.from, "edges" to path.size, "shown" to shown,
                "cutting" to spec.cutting, "sampling" to spec.sampling, "obstacles" to spec.obstacles.size))
            // Mowing leg: its edges' prepared edges saved with the progress, so a pilot restarted while the gateway carries
            // on alone can credit what it mowed ([creditGatewayLeg]).
            if (shown) routeCheckpoint?.let { checkpoint -> routePlan?.let { plan ->
                routeCheckpoint = checkpoint.copy(gatewayLeg = GatewayLegMap.of(spec.legId, path.size) { i -> originOf(i).takeIf { it >= 0 }?.let(plan::engineEdge) })
                    .also { persistCheckpoint(it, force = true) } } }
            var sentObstacles = spec.obstacles
            wheelStallReason = null
            legWaiting = true
            while (!started.result.isCompleted) {
                // Wheel stalled against something ([WheelStall]): the tracking is stopped, then recovered like a refused turn.
                wheelStallReason?.let { reason ->
                    wheelStallReason = null
                    if (stallAbort == null) {
                        stallAbort = reason
                        started.abort()
                        event("gateway_leg_wheel_stall", tr("Wheel stalled: tracking stop requested, back-off and gentle restart follow",
                            "Roue bloquée : arrêt du suivi demandé, recul et redémarrage doux à suivre"), mapOf("leg" to spec.legId, "reason" to reason))
                    }
                }
                // End of the working hours during a mowing handed to the gateway: stop requested, the outcome returns the edge reached.
                if (workWindowEnding && spec.watchBattery && !windowAbort) {
                    windowAbort = true
                    started.abort()
                    event("gateway_leg_work_window", tr("Mission stop (working hours or rain): tracking stop requested from the gateway", "Arrêt de mission (plage horaire ou pluie) : arrêt du suivi demandé à la passerelle"), mapOf("leg" to spec.legId))
                }
                val now = SystemClock.elapsedRealtime()
                val live = state.value.telemetry
                val x = live.x; val y = live.y
                // Route trail from the telemetry received (good Wi-Fi); the trail during the outage comes with the outcome.
                if (shown && x != null && y != null && positionPrevious != 0L && now - positionPrevious in 0..2000) {
                    // Same point as the trail returned by the gateway and as local tracking: the rotation center.
                    val here = DeadReckoning.rotationCenter(Point(x, y), live.heading)
                    update { it.copy(robotRoute = it.robotRoute.driven(here, bladesSpinning(live))) }
                }
                if (gatewayOutageSince != 0L) {
                    val outage = tr("Gateway Wi-Fi lost for ${(now - gatewayOutageSince) / 1000} s · the robot carries on alone", "Wi-Fi de la passerelle perdu depuis ${(now - gatewayOutageSince) / 1000} s · le robot poursuit seul")
                    if (navProgress != null) update { it.copy(navTest = it.navTest.copy(status = outage)) }
                    else update { it.copy(robotRoute = it.robotRoute.copy(status = outage)) }
                }
                // Obstacle added or discovered during tracking: the gateway checks the trajectory against the updated list.
                val known = legObstacles()
                if (known != sentObstacles) {
                    if (!started.obstacles(known)) event("gateway_leg_obstacles_unsent", tr("Obstacle list (${known.size}) not sent to the gateway", "Liste d'obstacles (${known.size}) non transmise à la passerelle"))
                    sentObstacles = known
                }
                delay(150.milliseconds)
            }
            legWaiting = false
            try { started.result.await().also { delivered = true
                routeCheckpoint?.takeIf { it.gatewayLeg?.legId == spec.legId }?.let { routeCheckpoint = it.copy(gatewayLeg = null) } } }
            catch (lost: RemoteLegs.LostLeg) {
                // Edge reached: last reported progress (current edge, numbered from 1), otherwise the starting one.
                val reached = started.lastProgress?.index?.minus(1)?.coerceIn(spec.from, path.size - 1) ?: spec.from
                event("gateway_leg_lost", lost.message ?: tr("Tracking lost by the gateway", "Suivi perdu par la passerelle"), mapOf("leg" to spec.legId, "from" to spec.from, "index" to reached))
                throw RouteLegLost(reached, lost.message ?: tr("Tracking lost by the gateway", "Suivi perdu par la passerelle"))
            }
        } finally {
            legWaiting = false
            val mine = leg
            if (mine == null) remoteLegActive = false   // tracking never handed over
            // Only the still-current tracking touches the hold: a tracking run cancelled then replaced must not release the new one's hold.
            else if (legs.current === mine) {
                remoteLegActive = false
                if (delivered) link.holdUntil = 0L
                // Outcome not received (cancellation, local failure, unreadable frame): the gateway may still be tracking, order it to stop.
                else { mine.abort(); link.holdUntil = Clock.now() + RobotBle.ABORT_HOLD_MS }
                legs.release(mine)
            }
        }
        result.calibration?.let(calibration::store)
        // Stop not confirmed by the gateway (robot link, GATT write…): the robot state is uncertain, do not continue.
        if (!result.stopConfirmed && result.outcome != LegOutcome.ABORTED)
            error(tr("Robot stop not confirmed by the gateway (${result.outcome}${result.text.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()})", "Arrêt du robot non confirmé par la passerelle (${result.outcome}${result.text.takeIf { it.isNotBlank() }?.let { " : $it" }.orEmpty()})"))
        fun mergeTrail() {
            if (result.trail.isEmpty() || navProgress != null) return
            update { it.copy(robotRoute = it.robotRoute.copy(trail = MissionTrail.merge(it.robotRoute.trail, result.trail))) }
        }
        event("gateway_leg_result", tr("Tracking returned by the gateway: ${result.outcome}", "Suivi rendu par la passerelle : ${result.outcome}"), mapOf("leg" to result.legId, "index" to result.index,
            "text" to result.text, "stopConfirmed" to result.stopConfirmed))
        if (windowAbort && result.outcome == LegOutcome.ABORTED) {
            check(result.stopConfirmed) { tr("Robot stop not confirmed by the gateway at the end of the working hours (${result.text})", "Arrêt du robot non confirmé par la passerelle en fin de plage horaire (${result.text})") }
            mergeTrail()
            return result.index
        }
        return when (result.outcome) {
            LegOutcome.DONE -> path.size
            LegOutcome.LOW_BATTERY -> result.index
            LegOutcome.CONTACT -> {
                mergeTrail()
                val c = requireNotNull(result.contact) { tr("Contact without pose", "Contact sans pose") }
                throw ObstacleEncounter(result.index, RouteContact(c.code, c.x, c.y, c.heading, c.atMs), emptyList(), tr("Bumper contact (${c.code})", "Contact bumper (${c.code})"))
            }
            LegOutcome.OBSTACLE_ADDED -> {
                mergeTrail()
                throw ObstacleEncounter(result.index, null, obstacles().filter { it.id in result.obstacleIds }, tr("Obstacle added on the route", "Obstacle ajouté sur le trajet"))
            }
            LegOutcome.FAILED -> {
                // Turn refused by the robot (-2804, reported as a Bluetooth delay): back-off and gentle restart ([TurnStart]).
                if (TurnStart.refused(result.text)) { mergeTrail(); throw RouteTurnRefused(result.index, result.text) }
                // Off the trajectory (deviation, footprint outside the corridor): the mission can resume from the returned edge.
                if (DriftRecovery.recoverable(result.text)) { mergeTrail(); throw RouteDrift(result.index, result.text) }
                // Transient protection raised by the robot: the mission waits for it to clear, then resumes.
                if (ProtectionPause.pausable(result.text)) { mergeTrail(); throw RouteProtection(result.index, result.text) }
                // Wheels turning without moving: the mission can defer the segment ([SmartResume]).
                if (SmartResume.blockage(result.text)) { mergeTrail(); throw RouteBlocked(result.index, result.text) }
                // Congested Bluetooth link on the gateway, robot stop confirmed (checked above): resumed like a lost tracking.
                if (LinkStall.transient(result.text)) { mergeTrail(); throw RouteLegLost(result.index, result.text, stall = true) }
                error(result.text)
            }
            LegOutcome.ABORTED -> {
                // Stopped for a wheel stall ([WheelStall]): back-off and gentle restart, a second one at the same spot stops.
                stallAbort?.let { mergeTrail(); throw RouteTurnRefused(result.index, it) }
                // Stopped by the gateway camera ([CameraStop]): its stop event comes just before this outcome.
                val note = takeVisionNote() ?: run { delay(500.milliseconds); takeVisionNote() }
                if (note != null) {
                    mergeTrail()
                    // Asked with the frame first ([CameraCheck], many false detections): ignored, resumed at once without
                    // going round; "Go round" or no answer, gone round where possible, else paused and resumed (2026-12-13,
                    // user: avoid where possible, not stop).
                    if (cameraAnswer(note) == CameraCheck.Answer.IGNORE)
                        throw RouteLegLost(result.index, note.reason, camera = true, settleMs = 0L, stale = false)
                    if (note.obstacle != null && CameraStop.action(note.label, placed = true) == CameraStop.Action.BYPASS)
                        throw ObstacleEncounter(result.index, null, listOf(note.obstacle), note.reason)
                    throw RouteLegLost(result.index, note.reason, camera = true, settleMs = CameraStop.settleMs(note.label), stale = note.stale)
                }
                // Camera stop event lost in a gateway Wi-Fi cut: recognised from the outcome's own text.
                if (CameraStop.aborted(result.text)) { mergeTrail(); throw RouteLegLost(result.index, result.text, camera = true, settleMs = CameraStop.STALE_SETTLE_MS,
                    stale = !CameraStop.obstacleAbort(result.text)) }
                error(tr("Autonomous tracking interrupted: ${result.text}", "Suivi autonome interrompu : ${result.text}"))
            }
        }
    }

    /** Camera stop received during a tracking handed to the gateway ([noteVisionStop]). */
    private class VisionNote(val reason: String, val label: String?, val obstacle: LocalObstacle?, val at: Long, val stale: Boolean = false)
    @Volatile private var visionNote: VisionNote? = null

    /**
     * Camera stop of the gateway during a mowing it tracks: kept for the tracking's outcome, which goes round the object
     * or pauses ([CameraStop]). False outside such a tracking: the caller stops the route as before.
     */
    internal fun noteVisionStop(reason: String, label: String?, stale: Boolean, obstacle: LocalObstacle?): Boolean {
        if (!state.value.robotRoute.running) return false
        if (!remoteLegActive) {
            // A lost image between two legs (recovery being planned, back-off): nothing to stop that the route does not
            // already hold; 2026-12-07 09:24:02 it ended the mowing with a report instead.
            if (!routeSettling && !stale) return false
            event("route_camera_stop_paused", tr("Camera stop while the mowing is paused: the pause goes on", "Arrêt caméra pendant la pause de la tonte : la pause continue"),
                mapOf("label" to label, "stale" to stale))
            return true
        }
        visionNote = VisionNote(reason, if (stale) null else label, obstacle, SystemClock.elapsedRealtime(), stale)
        event("route_camera_stop", reason, mapOf("label" to label, "stale" to stale, "obstacle" to obstacle?.id,
            "action" to CameraStop.action(if (stale) null else label, obstacle != null).name))
        return true
    }

    /** The user's answer to the camera question of [note] ([CameraCheck]), the robot paused meanwhile; null: none asked or no answer. */
    private suspend fun cameraAnswer(note: VisionNote): CameraCheck.Answer? {
        if (note.stale || note.label == null) return null
        val question = CameraCheck.fresh() ?: return null
        event("route_camera_question", tr("Camera stop: waiting for the user to say whether to ignore it", "Arrêt caméra : attente de l'avis de l'utilisateur"),
            mapOf("label" to question.label, "score" to question.score))
        val waiting = tr("${note.reason} · paused: ignore it or go round? (notification)", "${note.reason} · en pause : l'ignorer ou contourner ? (notification)")
        update { it.copy(robotRoute = it.robotRoute.copy(phase = RoutePhase.FOLLOWING, status = waiting)) }
        val answer = CameraCheck.await(question)
        event("route_camera_answer", tr("Camera stop answered: ${answer?.name ?: "no answer"}", "Arrêt caméra : réponse ${answer?.name ?: "aucune"}"),
            mapOf("label" to question.label, "answer" to answer?.name))
        return answer
    }

    private fun takeVisionNote(): VisionNote? {
        val note = visionNote ?: return null
        visionNote = null
        return note.takeIf { SystemClock.elapsedRealtime() - it.at <= CameraStop.NOTE_MAX_AGE_MS }
    }
    private var routeJob: Job? = null
    /**
     * Places where the robot refused to turn ([TurnStart]) with their instant (elapsed ms), kept across resumes for
     * [TURN_REFUSAL_MEMORY_MS]: a mowing resumed by hand from such a place restarts gently, and a new refusal there stops it.
     */
    private val turnRefusals = mutableListOf<Pair<Point, Long>>()
    /** Physical geometry of the current route, for clearance segments. */
    private var routePhysicalRoutes: TrajectoryPlanner? = null
    /** Short positioning loss ridden through during a route ([PositioningGrace]), kept from one range to the next. */
    private val routePositioningGrace = PositioningGrace()
    private var routeRidingPositioning = false
    /**
     * Contacts at the limit of the task area ([fr.luba.poc.simulation.EdgeContact]) of the current route: drawn border and
     * bumper points of the limit contacts already handled (their count is the mission's). Kept here rather than as locals of
     * the route coroutine: every local captured by its local functions widens their calls, and the coroutine body went past
     * the Dalvik register threshold of the Fold build (`checkFoldDexRegisters`, 235 > 224).
     */
    private var routeEdgeBorder: EdgeContact.Border? = null
    private val routeEdgeLimits = mutableListOf<Point>()
    /** Tracking running on the gateway: stop it first (it stops the robot), before any stop order from here. */
    internal fun releaseRemoteLeg() {
        if (remoteLegActive || legs.current != null) {
            remoteLegActive = false
            legs.current?.abort()
            // Wi-Fi cut at that moment: keep the link a little longer so the stop order still gets through.
            (gatt as? GatewayLink)?.holdUntil = Clock.now() + RobotBle.ABORT_HOLD_MS
        }
    }
    internal fun cancelRobotRoute(reason: String) {
        // Recharge cycle: a link lost there is resumed on the base ([DockResume]), not in the field.
        val wasRecharging = rechargeCycle
        rechargeCycle = false
        visionNote = null
        // A question left open by the stopped mowing is withdrawn.
        if (CameraCheck.pending.value != null) { CameraCheck.withdraw(); alerts.resolve(AlertKind.CAMERA_CHECK) }
        (gatt as? GatewayLink)?.visionSeekWeeds = false
        taskHistory.historyEnd(reason, completed = false)
        releaseRemoteLeg()
        signalSurveys.flushSurveys()
        routeJob?.cancel(); routeJob = null
        routeCheckpoint?.let { checkpoint ->
            routeCheckpoint = null; routePlan = null
            persistCheckpoint(checkpoint.copy(interruption = reason, updatedAt = Clock.now()), force = true)
            event("mission_checkpoint_interrupted", tr("Mowing interrupted: progress kept for resume", "Tonte interrompue : avancement conservé pour reprise"),
                mapOf("reason" to reason, "edge" to checkpoint.edge, "progress" to checkpoint.progress))
            val engine = checkpointEngine
            if (engine != null && routeIntent == RouteIntent.FOLLOW && !wasRecharging && resumable(reason)) {
                if (!TransientResume.transient(reason)) deferRepeatedExit(engine, checkpoint)
                planFieldResume(engine, reason)
            }
        }
        if (state.value.robotRoute.running) update { it.copy(robotRoute = it.robotRoute.copy(running=false,phase=if(it.robotRoute.phase==RoutePhase.COMPLETE) RoutePhase.COMPLETE else RoutePhase.STOPPED,status=reason)) }
        // Difficulties of the finished route: presumed obstacles and avoided zones for the next routes.
        difficulties.publishDifficulties(state.value.difficulties.events, persist = false)
    }

    /**
     * [avoidance]: presumed obstacles and avoided zones counted by the preparation of [engine], so that the resume
     * re-prepares the same plan; null for a map preparation, which follows the current difficulties. Supervised tests
     * (border, painted zone) prepare without them.
     */
    fun startRobotRoute(engine: MowingSimulation, cutting: Boolean, heightMm: Int, avoidance: MissionAvoidance? = null): Boolean =
        startOrDriveIn(engine) { startRoute(engine,RobotRoute.cuttingAllowed(engine.preview,cutting),heightMm,RouteIntent.FOLLOW,planningAvoidance=avoidance) }

    /**
     * Resume of the interrupted mowing: [engine] must be re-prepared from the saved preview.
     * Refused if the resulting plan differs (map, base, access or obstacles changed) or if the robot differs.
     */
    fun resumeRobotRoute(engine: MowingSimulation, skipTo: MissionResume? = null): Boolean {
        val checkpoint = state.value.missionCheckpoint
        if (checkpoint == null) { update { it.copy(robotRoute = it.robotRoute.copy(status = tr("Start refused: no mowing to resume", "Départ refusé : aucune tonte à reprendre"))) }; return false }
        return startOrDriveIn(engine) { startRoute(engine, checkpoint.cutting, checkpoint.heightMm, RouteIntent.FOLLOW, checkpoint, skipTo) }
    }

    /**
     * [engine] of an automatic resume (rain, passing fault, dock, lift) prepared again on the current map, as "Resume"
     * does, when the map changed since the stop; [engine] itself otherwise, or when it cannot be prepared again (the
     * start then refuses as before). 2026-12-10: re-docked 8 cm from the base, the station was observed again and the
     * map changed, so the rain resume was refused ("The route must use the connected robot's map").
     */
    /**
     * Gateway phone on the robot as set in the terrain settings ([ReliefSettings]): mount angle (saved with
     * the flat-ground reference, or chosen by hand) and the reference itself; null when neither is known.
     */
    private fun tiltMount(): TiltMountSpec? = runCatching {
        val app = host.getApplication<Application>()
        val mount = ReliefSettings.mount(app); val calibration = ReliefSettings.calibration(app)
        val angle = (if (mount == PhoneMount.CALIBRATED || mount == PhoneMount.AUTO) calibration?.angle else null) ?: mount.angle
        if (angle == null && calibration == null) null else TiltMountSpec(angle, calibration?.reference)
    }.getOrNull()

    internal suspend fun reprepared(engine: MowingSimulation): MowingSimulation {
        val map = state.value.robotMap
        if (engine.map.samePlanAs(map) || !map.complete) return engine
        val checkpoint = state.value.missionCheckpoint ?: return engine
        return try {
            val store = BaseStore(host.getApplication(), map)
            val base = store.resolve(map) ?: return engine
            withContext(Dispatchers.Default) {
                RoutePlanning.resume(checkpoint, map, base, store.accesses(), state.value.obstacles, state.value.difficulties,
                    engine.config.copy(baseEntryHeadingDegrees = base.entryHeadingDegrees, baseApproachMeters = base.approachDistanceM),
                    recordedBoundary = !map.source.contains("DÉMONSTRATION", true))
            }.also { event("auto_resume_reprepared", tr("Map changed since the stop: route prepared again for the automatic resume", "Carte modifiée depuis l'arrêt : trajet re-préparé pour la reprise automatique"),
                mapOf("edge" to checkpoint.edge)) }
        } catch (cancel: CancellationException) { throw cancel }
        catch (error: Exception) {
            event("auto_resume_reprepare_failed", tr("Route not prepared again for the automatic resume: ${error.message}", "Trajet non re-préparé pour la reprise automatique : ${error.message}"))
            engine
        }
    }

    private var backInsideJob: Job? = null
    /**
     * Progress of a new mowing of [engine] before it moves: what [startRoute] saves, and what the pilot hands over to the
     * gateway ([MissionHandover]) so that the gateway resumes it from its very start.
     */
    internal fun freshCheckpoint(engine: MowingSimulation, robotId: String, cutting: Boolean, heightMm: Int, planningAvoidance: MissionAvoidance?,
                                 now: Long = Clock.now(), fingerprint: String = MissionProgress.fingerprint(engine.edges),
                                 recharge: RouteRecharge = RouteRecharge(engine.config.returnPercent.toInt(), engine.config.resumePercent.toInt()),
                                 range: MowRange? = MowRange.of(engine.config).takeUnless { it.whole }): MissionCheckpoint =
        MissionCheckpoint(robotId, MissionProgress.mapKey(engine.map), fingerprint, engine.edges.size, engine.preview,
            cutting, heightMm, recharge.low, recharge.high, totalMeters = MissionProgress.totalCuttingMeters(engine.edges), startedAt = now,
            avoidance = planningAvoidance ?: MissionAvoidance.of(state.value.difficulties), bladeZones = engine.bladeZones,
            base = missionBase(engine)).let { fresh -> range?.checkpoint(engine.edges, fresh) ?: fresh }
    /** An automatic resume or a drive back in is due: the mowing is not over ([MissionHosting]). */
    internal fun resumePending(): Boolean =
        listOf(gatewayUpdateResume, liftResumeJob, dockResumeJob, fieldResumeJob, backInsideJob).any { it?.isActive == true }
    /** Why the last [startRoute] was refused, null when it started: only a planning refusal drives the robot in. */
    private var startRefusal: Exception? = null

    /**
     * Where to drive the robot before starting again when its chassis sticks out over the edge of its area (centre
     * inside or just outside), away from the base: [PointPlanner.wellInside]. Null when the chassis is inside, the robot
     * is docked or near the base, or no such place exists.
     */
    private fun edgeTarget(engine: MowingSimulation): Point? {
        val t = state.value.telemetry
        val x = t.x ?: return null; val y = t.y ?: return null; val heading = t.heading ?: return null
        if (t.chargeState in setOf(1, 2)) return null
        val here = Point(x, y)
        val base = MapBase(engine.base, "route", entryHeadingDegrees = engine.config.baseEntryHeadingDegrees, approachDistanceM = engine.config.baseApproachMeters)
        if (BaseDeparture.inSafetyZone(base, here)) return null
        val physical = RoutePlanning.physical(state.value.robotMap, state.value.planningObstacles)
        if (DriftRecovery.bodyInside(physical, here, heading)) return null
        val target = PointPlanner.wellInside(state.value.robotMap, here) ?: return null
        event("route_edge_drive_in", tr("Start refused with the chassis over the edge: robot driven into the area first", "Départ refusé, châssis au-delà du bord : robot ramené dans la zone d'abord"),
            mapOf("x" to x, "y" to y, "heading" to heading, "targetX" to target.x, "targetY" to target.y, "meters" to here.distance(target)))
        return target
    }

    /**
     * Where to drive the robot before a start: it stopped beyond its task area (self-check 25 with the bumper and lift
     * clear, [OffMapLatch]), so the robot refuses to work. Null when the robot is inside, or nowhere inside is found.
     */
    private fun offMapTarget(): Point? {
        val t = state.value.telemetry
        if (t.selfCheck != CollisionLatch.VALUE || t.x == null || t.y == null) return null
        if (!OffMapLatch.ignored(t.selfCheck, host.guardSensors(t.sensorStatus), beyond = true)) return null
        return PointPlanner.backInside(state.value.robotMap, Point(t.x, t.y))
    }

    /**
     * [start] at once, or, the robot standing beyond its task area, after driving it back inside with blades OFF
     * ([driveBackInside]). 2026-12-06, user: drive the robot back inside automatically instead of showing errors.
     */
    /**
     * Straight reverse to where the robot can turn ([DriftRecovery.reverseEscape]): first with the usual chassis checks,
     * then with the chassis allowed [RoutePlanning.EDGE_ESCAPE_TOLERANCE_M] over the zone edges ([RoutePlanning.edgeTolerant])
     * when it already stands over one. The target and the planner its back-off is checked with; null when neither fits.
     */
    private fun edgeEscape(engine: MowingSimulation, physical: TrajectoryPlanner, position: Point, heading: Double,
                           routes: TrajectoryPlanner = engine.routes): Pair<Point, TrajectoryPlanner>? {
        DriftRecovery.reverseEscape(routes, physical, position, heading)?.let { return it to physical }
        val tolerant = RoutePlanning.edgeTolerant(engine.map, state.value.planningObstacles)
        return DriftRecovery.reverseEscape(routes, tolerant, position, heading)?.let { it to tolerant }
    }

    private fun startOrDriveIn(engine: MowingSimulation, start: () -> Boolean): Boolean {
        if (backInsideJob?.isActive == true) return false
        val target = offMapTarget() ?: run {
            startRefusal = null
            if (start()) return true
            // Refused by the planning (not by a guard) with the chassis over the edge of the area: driven in first, then
            // started again. 2026-12-09, user: a weed mow stopped with the robot 13 cm inside an edge, its chassis out, and
            // every start was refused ("Link unreachable … No safe local link"); "if the mower is out of bounds like that
            // the app should drive it into the area first". The drive in above only ran on the robot's own self-check 25.
            (startRefusal as? IllegalArgumentException)?.let { edgeTarget(engine) } ?: return false
        }
        backInsideJob = host.viewModelScope.launch {
            val failure = driveBackInside(target)
            // A refused start reports itself (status, event, notification).
            if (failure == null) { val _ = start() }
            else update { it.copy(robotRoute = it.robotRoute.copy(status = tr("Start refused: $failure", "Départ refusé : $failure"))) }
        }
        return true
    }

    /**
     * Drives the robot, blades OFF, to [target] inside its task area (move to a point, which ignores self-check 25 beyond
     * the map), then waits for the robot to lift 25. Null once inside and nominal, otherwise why not.
     */
    private suspend fun driveBackInside(target: Point): String? {
        val t = state.value.telemetry
        event("route_back_inside", tr("Robot beyond its task area: driven back inside before mowing", "Robot hors de sa zone de travail : ramené à l'intérieur avant la tonte"),
            mapOf("x" to t.x, "y" to t.y, "targetX" to target.x, "targetY" to target.y))
        host.status(tr("Robot outside the task area: driving it back inside, blades OFF", "Robot hors de la zone de travail : retour à l'intérieur, lames OFF"))
        host.startPointNavigation(target)
        if (!state.value.navTest.running) return state.value.navTest.status
        val began = SystemClock.elapsedRealtime()
        while (state.value.navTest.running) {
            if (SystemClock.elapsedRealtime() - began > 180_000L) return tr("drive back inside too long", "retour à l'intérieur trop long")
            delay(300.milliseconds)
        }
        // A finished move clears its saved destination; an interrupted one is not offered for resume.
        if (state.value.pointResume != null) host.navigation.discardPointResume()
        val ended = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - ended < 10_000L) {
            val live = state.value.telemetry
            if (SelfCheck.nominal(live.selfCheck) && !PointPlanner.beyondMapped(state.value.robotMap, live.x?.let { x -> live.y?.let { y -> Point(x, y) } })) {
                event("route_back_inside_done", tr("Robot back inside its task area", "Robot revenu dans sa zone de travail"), mapOf("x" to live.x, "y" to live.y))
                // Robot state fresh again after the move's own stop.
                delay(1500.milliseconds)
                return null
            }
            delay(300.milliseconds)
        }
        val failure = tr("robot still outside its task area (${state.value.navTest.status})", "robot toujours hors de sa zone de travail (${state.value.navTest.status})")
        event("route_back_inside_failed", failure)
        return failure
    }

    /** Explicit abandon: the progress is erased, the next mowing starts from the beginning. */
    fun discardMissionCheckpoint() {
        if (state.value.robotRoute.running) return
        val id = state.value.missionCheckpoint?.robotId ?: return
        update { it.copy(missionCheckpoint = null) }
        checkpointWrites.trySend(id to null)
        trailWrites.trySend(RobotBle.TrailWrite(id, 0L, null)); routeTrailMission = null
        event("mission_checkpoint_discarded", tr("Mowing progress abandoned by the user", "Avancement de tonte abandonné par l'utilisateur"))
    }

    internal var routeCheckpoint: MissionCheckpoint? = null
    /** Exits beyond the task area of the current mowing, across its automatic resumes ([ExitMemory]). */
    internal val exitMemory = ExitMemory()
    private var routePlan: MissionEdges? = null
    private var routeEngineEdges: List<SimEdge> = emptyList()
    private var checkpointSavedAt = 0L
    private var checkpointSavedMeters = 0.0
    /** Start ([MissionCheckpoint.startedAt]) of the mowing the displayed trail belongs to; null outside mowing. */
    private var routeTrailMission: Long? = null
    private var trailSavedAt = 0L

    /**
     * The stripes are finished and the robot is on its way home: the bar shows 100 % (2026-12-25: it showed 99 % for the
     * whole return, the checkpoint only finished at the approach point, its cut metres a little under the plan's).
     */
    @Volatile private var stripesFinished = false

    /** Memory and disk; written at most every 5 s or every 2 m of cutting, unless [force]. */
    private fun persistCheckpoint(checkpoint: MissionCheckpoint, force: Boolean = false) {
        // Cutting progress of the mowing bar: only during this mission's route.
        update { it.copy(missionCheckpoint = checkpoint, robotRoute = if (it.robotRoute.running && routeCheckpoint != null)
            it.robotRoute.copy(cutProgress = if (stripesFinished) 1.0 else checkpoint.progress) else it.robotRoute) }
        val now = SystemClock.elapsedRealtime()
        if (!force && now - checkpointSavedAt < 5000 && abs(checkpoint.doneMeters - checkpointSavedMeters) < 2.0) return
        checkpointSavedAt = now; checkpointSavedMeters = checkpoint.doneMeters
        checkpointWrites.trySend(checkpoint.robotId to checkpoint)
        // Mowing trail: at most every 15 s, immediately at start, on resume and on interruption.
        if (routeTrailMission == checkpoint.startedAt && (force || now - trailSavedAt >= 15_000)) {
            trailSavedAt = now
            trailWrites.trySend(RobotBle.TrailWrite(checkpoint.robotId, checkpoint.startedAt, state.value.robotRoute.trail))
        }
    }

    /** Position measured on edge [routeIndex] of the main route. */
    /**
     * Outcome of a gateway leg this pilot no longer followed ([RemoteLegs.orphanResult]): the gateway mowed on alone
     * (no time limit since 1.48.17). Where it stopped is saved with the interrupted mowing and credited at its resume,
     * instead of mowing that part again (2026-12-15: about 20 min mowed twice after the pilot restarted).
     */
    internal fun creditGatewayLeg(result: LegResult) {
        val checkpoint = state.value.missionCheckpoint
        val map = checkpoint?.gatewayLeg?.takeIf { it.legId == result.legId }
        val t = state.value.telemetry
        val position = result.trail.lastOrNull() ?: if (t.x != null && t.y != null) DeadReckoning.rotationCenter(Point(t.x, t.y), t.heading) else null
        val legIndex = if (result.outcome == LegOutcome.DONE) (map?.size ?: 1) - 1 else result.index
        val edge = map?.reached(legIndex.coerceAtLeast(0))
        event("gateway_leg_credited", if (checkpoint == null || map == null || edge == null || position == null)
                tr("Gateway tracking finished without this pilot: nothing to credit", "Suivi de la passerelle fini sans ce pilote : rien à créditer")
            else tr("Gateway tracking finished without this pilot (${result.outcome}): what it mowed is credited at the resume", "Suivi de la passerelle fini sans ce pilote (${result.outcome}) : ce qu'elle a tondu est crédité à la reprise"),
            mapOf("leg" to result.legId, "outcome" to result.outcome.name, "index" to result.index, "text" to result.text, "edge" to edge,
                "checkpointEdge" to checkpoint?.edge, "x" to position?.x, "y" to position?.y, "known" to (map != null)))
        if (checkpoint == null || map == null || edge == null || position == null || routeCheckpoint != null) return
        val next = checkpoint.copy(gatewayLeg = null, gatewayReached = PlanPos(edge, position))
        update { it.copy(missionCheckpoint = next) }
        checkpointWrites.trySend(next.robotId to next)
    }

    /** [saved] with the progress of a gateway leg finished without the pilot ([creditGatewayLeg]), on the prepared [edges]. */
    private fun gatewayCredited(saved: MissionCheckpoint, edges: List<SimEdge>): MissionCheckpoint {
        val reached = saved.gatewayReached ?: return saved
        val point = reached.point ?: return saved.copy(gatewayReached = null)
        val next = runCatching { SmartResume.advance(saved, edges, reached.edge, point, Clock.now()) }.getOrNull()
        event("gateway_leg_credit_applied", tr("Progress of the gateway's tracking alone applied to the resume", "Avancement du suivi seul de la passerelle appliqué à la reprise"),
            mapOf("from" to saved.edge, "to" to next?.edge, "doneBefore" to saved.doneMeters, "doneAfter" to next?.doneMeters))
        return (next ?: saved).copy(gatewayReached = null)
    }

    private fun recordMissionProgress(routeIndex: Int, position: Point) {
        val checkpoint = routeCheckpoint ?: return
        val plan = routePlan ?: return
        if (routeIndex >= plan.mowingTo) { finishCheckpoint(tr("All mowing stripes covered", "Toutes les bandes de tonte parcourues")); return }
        val edge = plan.engineEdge(routeIndex) ?: return
        SmartResume.advance(checkpoint, routeEngineEdges, edge, position, Clock.now())?.let { next ->
            routeCheckpoint = next; persistCheckpoint(next)
        }
    }

    private fun finishCheckpoint(reason: String) {
        taskHistory.historyMowingDone()
        val checkpoint = routeCheckpoint ?: return
        routeCheckpoint = null; routePlan = null
        // Stripes finished: the bar shows 100 % during the return to base.
        update { it.copy(missionCheckpoint = null, robotRoute = it.robotRoute.copy(cutProgress = it.robotRoute.cutProgress?.let { 1.0 })) }
        checkpointWrites.trySend(checkpoint.robotId to null)
        trailWrites.trySend(RobotBle.TrailWrite(checkpoint.robotId, checkpoint.startedAt, null))
        event("mission_checkpoint_done", reason, mapOf("resumes" to checkpoint.resumes, "rechargeCycles" to checkpoint.rechargeCycles))
    }

    /**
     * Charging station. Recharge: the official Mammotion return from wherever the robot is (2026-12-01, the user's
     * choice: no supervision needed, like the Mammotion app); refused, or not started by the robot within 15 s, the local
     * DumbyLuba route to the approach point in front of the base (blades OFF), then docking through the official return
     * ([startRoute], docking phase).
     */
    fun baseAction(engine: MowingSimulation, leave: Boolean, rescued: Boolean = false): Boolean {
        val intent = if (leave) RouteIntent.LEAVE_BASE else RouteIntent.RETURN_TO_BASE
        if (intent == RouteIntent.RETURN_TO_BASE) {
            // Off the zones the robot holds: neither the Mammotion return nor the local route starts from there; taken
            // back onto the nearest zone that reaches the dock first, then the return ([ReturnRescue]).
            if (!rescued && outsideZones(engine) && rescue(engine)) return true
            if (state.value.nativeReturnActive || state.value.telemetry.robotState == 14) {
                update { it.copy(nativeReturnStatus=tr("Mammotion return already in progress", "Retour Mammotion déjà en cours")) }; return false
            }
            val local = { takeOverForReturn(); event("native_return_fallback", tr("Mammotion return not possible: local route to the base", "Retour Mammotion impossible : trajet local vers la base"),
                mapOf("status" to state.value.nativeReturnStatus))
                startRoute(engine,false,state.value.telemetry.bladeHeightMm ?: 60,intent) || (!rescued && rescue(engine)) }
            // "Recharge" goes, whatever else is going on (2026-12-18, user: it answered "Finish the current activity" while
            // the joysticks were in use): joystick drive, a map sync and a test drive are stopped first, and the robot is
            // given a moment to leave its manual mode (state 20), in which it ignores the Mammotion return.
            if (takeOverForReturn() || state.value.telemetry.robotState == MANUAL_STATE) {
                host.viewModelScope.launch {
                    val started = SystemClock.elapsedRealtime()
                    while ((state.value.telemetry.robotState == MANUAL_STATE || state.value.manualActive || state.value.navTest.running) &&
                        SystemClock.elapsedRealtime() - started < TAKE_OVER_WAIT_MS) delay(200.milliseconds)
                    if (!recovery.nativeReturnToBase { val _ = local() }) { val _ = local() }
                }
                return true
            }
            if (recovery.nativeReturnToBase { val _ = local() }) return true
            return local()
        }
        return startRoute(engine,false,state.value.telemetry.bladeHeightMm ?: 60,intent)
    }

    /** Robot centre beyond the zones it holds (self-check 25, or off the planner's surface). */
    private fun outsideZones(engine: MowingSimulation): Boolean {
        val t = state.value.telemetry
        val x = t.x ?: return false; val y = t.y ?: return false
        if (t.chargeState in setOf(1, 2)) return false
        return t.selfCheck == OFF_MAP_SELF_CHECK || runCatching { !engine.routes.bodySafe(Point(x, y)) }.getOrDefault(false)
    }

    /**
     * Blades-off move onto the nearest zone in the robot's memory from which the dock can be reached, then the return
     * again (once). False when there is no such zone within reach or the move is refused.
     */
    private fun rescue(engine: MowingSimulation): Boolean {
        val t = state.value.telemetry
        val x = t.x ?: return false; val y = t.y ?: return false
        val here = Point(x, y)
        takeOverForReturn()
        val dock = runCatching { engine.routes.localSurfaceId(engine.baseApproach) }.getOrNull() ?: return false
        val target = ReturnRescue.target(state.value.robotMap, here) { p -> engine.routes.bodySafe(p) && engine.routes.localSurfaceId(p) == dock }
        if (target == null) {
            event("return_rescue_none", tr("Recharge: no zone that reaches the dock within ${ReturnRescue.MAX_DISTANCE_M.toInt()} m", "Recharge : aucune zone menant à la base à moins de ${ReturnRescue.MAX_DISTANCE_M.toInt()} m"),
                mapOf("x" to x, "y" to y))
            return false
        }
        val name = target.zone.name.ifBlank { tr("zone", "zone") }
        event("return_rescue", tr("Recharge: off the mapped zones, moving onto \"$name\" first (blades off)", "Recharge : hors des zones, déplacement d'abord sur « $name » (lames arrêtées)"),
            mapOf("x" to x, "y" to y, "targetX" to target.point.x, "targetY" to target.point.y, "distanceM" to target.distanceM, "zone" to target.zone.id))
        host.navigation.startMapNavigation(NavConfig(pointDestination = true, linearSpeed = PathFollower.linearFor(state.value.trajectorySpeedPercent),
            angularSpeed = PathFollower.angularLimit(state.value.trajectorySpeedPercent), automatic = true, maxDurationMs = RESCUE_MAX_MS, maxRadiusM = 200.0),
            target.point, direct = true)
        if (!state.value.navTest.running) {
            event("return_rescue_refused", host.state.value.navTest.status.ifBlank { tr("move refused", "déplacement refusé") })
            return false
        }
        update { it.copy(robotRoute = it.robotRoute.copy(status = tr("Off the mapped zones: moving onto \"$name\" (${"%.1f".format(java.util.Locale.ROOT, target.distanceM)} m), then back to the dock",
            "Hors des zones : déplacement sur « $name » (${"%.1f".format(java.util.Locale.ROOT, target.distanceM)} m), puis retour à la base"))) }
        host.viewModelScope.launch {
            val started = SystemClock.elapsedRealtime()
            while (state.value.navTest.running && SystemClock.elapsedRealtime() - started < RESCUE_MAX_MS + 10_000) delay(500.milliseconds)
            val now = state.value.telemetry
            val inside = now.x != null && now.y != null && runCatching { engine.routes.bodySafe(Point(now.x, now.y)) }.getOrDefault(false)
            event("return_rescue_end", if (inside) tr("Back on a mapped zone: returning to the dock", "De retour sur une zone : retour à la base")
                else tr("Move onto the zone not completed", "Déplacement sur la zone non terminé"), mapOf("x" to now.x, "y" to now.y, "inside" to inside))
            if (inside) { delay(1500.milliseconds); val _ = baseAction(engine, false, rescued = true) }
            else update { it.copy(robotRoute = it.robotRoute.copy(status = tr("Could not get back onto a mapped zone: drive the robot onto one, then Recharge",
                "Impossible de revenir sur une zone : conduisez le robot sur une zone, puis Recharge"))) }
        }
        return true
    }

    /** Stops what would refuse a return to base (joystick drive, a map sync, a test drive); true if anything was stopped. */
    private fun takeOverForReturn(): Boolean {
        val reason = tr("Recharge requested", "Recharge demandée")
        var stopped = false
        if (host.mapSync.state.value.running) { host.mapSync.stop(reason); stopped = true }
        if (state.value.navTest.running) { host.stopNavTest(reason, userInitiated = true); stopped = true }
        if (state.value.manualActive) { host.stopManual(reason); stopped = true }
        if (stopped) event("return_take_over", tr("Recharge: current activity stopped first", "Recharge : activité en cours arrêtée d'abord"))
        return stopped
    }

    /**
     * Base used to prepare [engine], for the resume: the current base of its map if it matches the route exactly
     * (point, axis and approach); otherwise null and resume on the current base, as before 0.64.2.
     */
    private fun missionBase(engine: MowingSimulation): MapBase? = runCatching {
        BaseStore(host.getApplication(), engine.map).resolve(engine.map)
    }.getOrNull()?.takeIf { it.point.distance(engine.base) < 1e-6 &&
        it.entryHeadingDegrees == engine.config.baseEntryHeadingDegrees && it.approachDistanceM == engine.config.baseApproachMeters }

    private fun startRoute(engine: MowingSimulation, cutting: Boolean, startHeightMm: Int, intent: RouteIntent, savedIn: MissionCheckpoint? = null,
                           skipTo: MissionResume? = null, planningAvoidance: MissionAvoidance? = null): Boolean {
        // The gateway's outcome of a leg it ran alone is being fetched: resumed once it is known, not from the older progress.
        if (savedIn != null && legs.reconcilingSince != 0L && System.nanoTime() / 1_000_000 - legs.reconcilingSince < RECONCILE_WAIT_MS) {
            update { it.copy(robotRoute = it.robotRoute.copy(status = tr("Fetching what the gateway mowed alone: resume again in a few seconds", "Récupération de ce que la passerelle a tondu seule : reprenez dans quelques secondes"))) }
            return false
        }
        val saved = savedIn?.takeIf { intent == RouteIntent.FOLLOW && it.edgeCount == engine.edges.size }?.let { gatewayCredited(it, engine.edges) } ?: savedIn
        // Current height: that of the pass in progress ([SimEdge.heightMm], passes of decreasing height), reused by
        // the runs, the blade keep-alives, the back-offs and the blade stop.
        var heightMm = startHeightMm
        // A new mowing: detections ignored during an earlier task stop again; a resume keeps them.
        if (saved == null) CameraCheck.clearIgnored()
        try {
            RobotRoute.requireExecutable(engine.preview)
            check(!state.value.silenceTest.running) { tr("Finish the command cutoff test first", "Terminer l'essai de coupure des commandes") }
            // Read-only mode: no route (mowing, survey, move, return or base exit) on a model that is not validated.
            ModelSupport.refusal(state.value.selected?.name)?.let { error(it) }
            val robotId = requireNotNull(state.value.selected?.address) { tr("No robot selected", "Robot non sélectionné") }
            val engineFingerprint = if (intent == RouteIntent.FOLLOW) MissionProgress.fingerprint(engine.edges) else ""
            if (saved != null) {
                check(intent == RouteIntent.FOLLOW && saved.robotId == robotId) { tr("Resume reserved for the robot of the interrupted mowing", "Reprise réservée au robot de la tonte interrompue") }
                check(saved.mapKey == MissionProgress.mapKey(engine.map)) { tr("Map changed since the interruption: resume impossible, start a new mowing", "Carte modifiée depuis l'interruption : reprise impossible, relancer une tonte") }
                check(saved.planFingerprint == engineFingerprint && saved.edgeCount == engine.edges.size) {
                    tr("Re-prepared route differs (base, access or obstacles changed): resume impossible, start a new mowing", "Trajet re-préparé différent (base, accès ou obstacles modifiés) : reprise impossible, relancer une tonte") }
            }
            // "Resume further on": point chosen on the map, further along the remaining stripes, without overlap.
            if (saved != null && skipTo != null) check(saved.linear) { tr("Resume further on unavailable: the remainder was reordered (smart resume)", "Reprendre plus loin indisponible : le reste a été réordonné (reprise intelligente)") }
            val savedResume = saved?.let { MissionProgress.skipped(it, engine.edges, skipTo) }?.let { held ->
                // Robot moved by hand further along a blades-off stretch (through a gate it waited at): goes on from there.
                val live = state.value.telemetry
                val here = live.x?.let { x -> live.y?.let { y -> Point(x, y) } }
                if (skipTo != null || here == null || live.chargeState in setOf(1,2)) held
                else SmartResume.movedAhead(engine.edges, held, here, Clock.now())?.also { moved ->
                    event("mission_resume_moved_ahead", tr("Robot moved along the route since the stop: resumes from where it stands", "Robot avancé le long du trajet depuis l'arrêt : reprise là où il se trouve"),
                        mapOf("fromEdge" to held.edge, "toEdge" to moved.edge, "x" to here.x, "y" to here.y))
                } ?: held
            }
            val skippedNow = if (saved != null && savedResume != null) savedResume.skippedMeters - saved.skippedMeters else 0.0
            if (savedResume != null) check(!SmartResume.mowingDone(engine.edges, savedResume)) { tr("Mowing already finished: use return to base", "Tonte déjà terminée : utiliser le retour à la base") }
            state.value.cutHeights.requireHeight(heightMm)
            // Working hours: neither mowing nor leaving the base outside them; return to base remains allowed.
            if (intent != RouteIntent.RETURN_TO_BASE) WorkWindowSetting.value.refusal(LocalTime.now())?.let { error(it) }
            val recharge = RouteRecharge(engine.config.returnPercent.toInt(), engine.config.resumePercent.toInt())
            // Watched return threshold: the low threshold, or the [FinishPolicy] floor while finishing a mowing below the low threshold.
            var lowWatch = recharge.low
            // Never Die Outside ([ReturnReserve]): far from the base, the return cost plus the reserve raises the watched threshold.
            val returnReserve = ReturnReserve.sanitize(Math.round(engine.config.returnReservePercent).toInt(), recharge.low)
            var returnDetour = ReturnReserve.DEFAULT_DETOUR
            var reserveWatch = recharge.low
            var reserveWatchAt = 0L
            check(engine.config.baseEntryHeadingDegrees != null) { tr("Real base axis required for docking", "Axe réel de la base requis pour l'accostage") }
            val t = state.value.telemetry
            val initiallyDocked = t.chargeState in setOf(1,2)
            if (intent==RouteIntent.LEAVE_BASE) check(initiallyDocked) { tr("Charging contact required to leave the base", "Contact de charge requis pour sortir de la base") }
            if (intent.returnsToBase && initiallyDocked) {
                update { it.copy(robotRoute=it.robotRoute.copy(status=tr("Already on the base: charging observed", "Déjà sur la base : charge observée"))) }; return true
            }
            if (initiallyDocked) check(t.x != null && t.y != null && Point(t.x,t.y).distance(engine.base) <= 0.25) { tr("Charging observed far from the configured base", "Charge observée loin de la base configurée") }
            check(!state.value.taskStopPending && !state.value.robotRoute.running && !state.value.manualActive && !state.value.mowing.active &&
                !state.value.navTest.running && !state.value.teach.running && preparationJob?.isActive != true && heightTarget == null && !bladeMayBeOn && !bladeOffPending &&
                !state.value.backOffPending && !state.value.unlockPending) { tr("Finish the current activity first", "Terminer l'activité en cours") }
            check(state.value.ready && gatt != null && !closing && log.healthy && queue.size <= 4) { tr("BLE not ready", "BLE non prêt") }
            check(engine.map.samePlanAs(state.value.robotMap) && engine.map.complete) { tr("The route must use the connected robot's map", "Le trajet doit utiliser la carte du robot connecté") }
            NavSafety.startFailure(state.value.selected?.name, SystemClock.elapsedRealtime()-devicePrevious,
                t.battery,if (initiallyDocked && t.robotState in setOf(11,15,39)) 11 else t.robotState,host.guardSensors(t.sensorStatus),t.selfCheck,state.value.campaign.running,
                state.value.bladeTestActive,state.value.mapLoading,heightMm,if(initiallyDocked) -1 else RouteRecharge.RESERVE_PERCENT,heights = state.value.cutHeights,
                // 25 with the bumper and lift clear beyond the robot's own zones (on a passage, an area drawn on the phone):
                // "outside the task area", not a contact; the route carries on from there ([PointPlanner.beyondRobotMap]).
                ignoreOffMapLatch = OffMapLatch.ignored(t.selfCheck,host.guardSensors(t.sensorStatus),
                    PointPlanner.beyondRobotMap(state.value.robotMap,t.x?.let { x -> t.y?.let { y -> Point(x,y) } })))?.let { error(it) }
            NavSafety.automaticPositionFailure(SystemClock.elapsedRealtime()-positionPrevious,t.x,t.y)?.let { error(it) }
            // Physical geometry (obstacles at their real radius, no margin): possible clearance at the start.
            val physicalRoutes = RoutePlanning.physical(engine.map, state.value.planningObstacles,
                recordedBoundary = !engine.map.source.contains("DÉMONSTRATION", true))
            routePhysicalRoutes = physicalRoutes
            // Chassis sticking out of the safe surface away from the base: backed off into it first, the route planned from there.
            // On the dock without charging contact (seated crooked, or a full battery that stopped the charge): outside every zone, so
            // a route planned from the pose was refused ("Link unreachable: base / access → …"). Same slow straight exit as from the
            // contacts ([BaseDeparture], as for a move to a point), then the route from the link point.
            val offContactExit = !initiallyDocked && intent == RouteIntent.FOLLOW && MapBase(engine.base, "route",
                entryHeadingDegrees = engine.config.baseEntryHeadingDegrees, approachDistanceM = engine.config.baseApproachMeters).let { base ->
                    BaseDeparture.inSafetyZone(base, Point(requireNotNull(t.x),requireNotNull(t.y))) &&
                        BaseDeparture.required(base, Point(requireNotNull(t.x),requireNotNull(t.y)), false) != null }
            val fromDock = initiallyDocked || offContactExit
            var startBackOff = if (fromDock || intent != RouteIntent.FOLLOW) null else DriftRecovery.startBackOff(physicalRoutes,
                Point(requireNotNull(t.x),requireNotNull(t.y)), requireNotNull(t.heading), state.value.robotRoute.trail.takeLast(400))
            val routeStart = if (fromDock) engine.baseApproach else startBackOff ?: Point(requireNotNull(t.x),requireNotNull(t.y))
            // Resume from the base (after a recharge): order of the remainder that minimises the transit ([SmartResume]).
            val smartResume = if (savedResume != null && skipTo == null && fromDock) runCatching {
                val dockHeading = (engine.dockEntryHeading + 180.0) % 360.0
                SmartResume.afterRecharge(engine.edges, savedResume, engine.baseApproach, dockHeading, engine.baseApproach, dockHeading, SmartResume.linkMeters(engine.routes))
            }.getOrNull() else null
            val resume = smartResume?.checkpoint ?: savedResume
            // New mowing limited to a part of the route ([MowRange]): linked blades OFF to its start, return after its stop.
            val range = if (intent == RouteIntent.FOLLOW && saved == null) MowRange.of(engine.config).takeUnless { it.whole } else null
            val rangeStart = range?.resume(engine.edges)
            smartResume?.let { choice -> event("route_smart_resume", tr("Resume from the base reordered: shortest transit", "Reprise depuis la base réordonnée : transit le plus court"),
                mapOf("defaultTransitM" to choice.defaultTransitM, "transitM" to choice.transitM, "entryX" to choice.entry.x, "entryY" to choice.entry.y,
                    "portions" to 1 + choice.checkpoint.deferred.size)) }
            // Obstacles near the docking corridor: same adjusted margin as when computing the route ([DockClearance]),
            // for the Fold's guards as well as the gateway's.
            val dockCorridor = DockClearance.corridor(engine.base, engine.config.baseEntryHeadingDegrees, engine.config.baseApproachMeters)
            fun dockFitted(obstacles: List<LocalObstacle>) = DockClearance.fit(obstacles, dockCorridor)
            dockFitted(state.value.obstacles).filter { o -> state.value.obstacles.firstOrNull { it.id == o.id }?.let { o.marginM < it.marginM } == true }.forEach { o ->
                event("obstacle_dock_margin", tr("Obstacle margin reduced near the docking corridor", "Marge d'obstacle réduite près du couloir d'accostage"), mapOf("id" to o.id, "x" to o.x, "y" to o.y,
                    "radiusM" to o.radiusM, "marginM" to o.marginM, "savedMarginM" to state.value.obstacles.firstOrNull { it.id == o.id }?.marginM))
            }
            fun planFrom(from: Point) = (if (intent == RouteIntent.FOLLOW) RobotRoute.missionEdges(engine,from,requireNotNull(t.heading),physicalRoutes,
                resume?.let { MissionResume.of(it,overlap = skipTo == null) } ?: rangeStart,returnLanes,
                endInField = cutting && SpotPickup.endsInField(engine.preview)) else null).let { plan ->
                plan to (plan?.edges ?: RobotRoute.actionEdges(engine,from,requireNotNull(t.heading),intent,physicalRoutes,returnLanes)) }
            var startBackOffPhysical = physicalRoutes
            val (missionPlan, edges) = try { planFrom(routeStart) } catch (failure: IllegalArgumentException) {
                // No room to turn where it stands, nose towards the edge, or the chassis over the edge ([edgeEscape]):
                // planned from straight behind.
                val escape = if (fromDock || intent != RouteIntent.FOLLOW || startBackOff != null) null
                    else edgeEscape(engine,physicalRoutes,routeStart,requireNotNull(t.heading))
                if (escape == null) throw failure
                startBackOff = escape.first; startBackOffPhysical = escape.second
                planFrom(escape.first)
            }
            // Resume during a second pass, for example: the first remaining mowing edge gives the starting height.
            if (cutting) edges.firstNotNullOfOrNull { it.heightMm }?.let { heightMm = it }
            state.value.cutHeights.requireHeight(heightMm)
            engine.routes.baseSafety?.let { (station, approach, radius) ->
                event("robot_route_base_zone", tr("Base safety zone applied to the route", "Zone de sécurité de la base appliquée au trajet"), mapOf("baseX" to station.x, "baseY" to station.y,
                    "approachX" to approach.x, "approachY" to approach.y, "radiusM" to radius,
                    "minDistanceM" to edges.filterNot { it.escape || (it.a == station || it.b == station) }.minOfOrNull { Geometry.distance(station,it.a,it.b) }))
            } ?: event("robot_route_base_zone", tr("No safety zone: station or docking axis unknown", "Aucune zone de sécurité : station ou axe d'accostage inconnu"))
            // Manoeuvres of the route (rolling U-turns, loops, curves) with their planned duration: the field log compares
            // directly with the execution bench ([RouteManoeuvres], turn tracking plan step C5).
            // Sweep: what was given up rather than pivoting ([SweepJoins]).
            engine.sweepJoins?.let { j -> event("route_sweep_joins", tr("Sweep without pivots: %.1f m of pass ends and %.1f m of passes left unmowed, %d reversed, %d pivot links left"
                .format(Locale.ROOT, j.shortenedM, j.skippedM, j.reversed, j.pivotLinks), "Balayage sans pivot : %.1f m de bouts de passe et %.1f m de passes non tondus, %d inversées, %d liaisons à pivot restantes"
                .format(Locale.ROOT, j.shortenedM, j.skippedM, j.reversed, j.pivotLinks)),
                mapOf("shortenedM" to j.shortenedM, "skippedM" to j.skippedM, "reversed" to j.reversed, "pivotLinks" to j.pivotLinks)) }
            RouteManoeuvres.find(edges).takeIf { it.isNotEmpty() }?.let { manoeuvres ->
                event("route_manoeuvres", tr("Route manoeuvres: ${manoeuvres.count { it.turning }} U-turns or loops, ${manoeuvres.count { !it.turning }} curves",
                    "Manœuvres du trajet : ${manoeuvres.count { it.turning }} demi-tours ou boucles, ${manoeuvres.count { !it.turning }} courbes"),
                    mapOf("uTurns" to manoeuvres.count { it.kind == RouteManoeuvres.Kind.U_TURN }, "loops" to manoeuvres.count { it.kind == RouteManoeuvres.Kind.LOOP },
                        "curves" to manoeuvres.count { it.kind == RouteManoeuvres.Kind.CURVE },
                        "list" to RouteManoeuvres.describe(edges, manoeuvres, PathFollower.linearFor(state.value.trajectorySpeedPercent) * DeadReckoning.DEFAULT_METERS_PER_UNIT)))
            }
            edges.firstOrNull { it.escape }?.let { escape -> event("robot_route_escape", tr("Start inside an obstacle's reserve: straight-line clearance", "Départ dans la réserve d'un obstacle : dégagement en ligne droite"),
                mapOf("fromX" to escape.a.x, "fromY" to escape.a.y, "toX" to escape.b.x, "toY" to escape.b.y, "meters" to escape.meters)) }
            signalSurveys.beginRoute(if (intent == RouteIntent.FOLLOW && engine.preview.mode.isSurvey) engine.preview.borders + engine.preview.runs else emptyList()) {
                SignalSurvey(requireNotNull(state.value.selected).address,SignalCoverage.mapKey(engine.map),engine.preview.zoneIds,
                    sessionId=UUID.randomUUID().toString(),startedAt=Clock.now(),mode=engine.preview.mode,mapSnapshot=engine.map)
            }
            bladeHeightRequest = heightMm
            bladeOffWrittenAt = 0L; bladeStopVerified = false
            // Resume: the trail of the interrupted mowing is kept (in memory if it is still there, otherwise on disk).
            val initialTrail = resume?.let { r -> state.value.robotRoute.trail.takeIf { routeTrailMission == r.startedAt && it.isNotEmpty() }
                ?: trailStore.read(robotId, r.startedAt) }.orEmpty()
            routeTrailMission = null
            if (resume != null) event("mission_trail_restored", tr("Trail of the interrupted mowing kept", "Trace de la tonte interrompue conservée"), mapOf("points" to initialTrail.size))
            routeStartedAt = Clock.now()
            update { it.copy(robotRoute=RobotRouteUi(trail=initialTrail,running=true,started=true,phase=RoutePhase.FOLLOWING,heightMm=heightMm,cutHeights=if (cutting) engine.preview.cutHeights else emptyList(),returnPercent=recharge.low,resumePercent=recharge.high,count=edges.size,planned=listOf(Point(requireNotNull(t.x),requireNotNull(t.y)))+edges.map { edge -> edge.b },status=tr("DumbyLuba BLE control", "Pilotage DumbyLuba BLE"))) }
            event("robot_route_start",tr("Simulated route applied through manual commands", "Trajet simulé appliqué par commandes manuelles"),mapOf("cutting" to cutting,"intent" to intent.name,"linearSpeedRaw" to PathFollower.linearFor(state.value.trajectorySpeedPercent),"returnPercent" to recharge.low,"resumePercent" to recharge.high,"heightMm" to heightMm,"edges" to edges.map { edge -> mapOf("fromX" to edge.a.x,"fromY" to edge.a.y,"toX" to edge.b.x,"toY" to edge.b.y,"cutting" to edge.cutting) }))
            // Gateway phone's mount not set: its tilt gives no slope until a few passes have taught it, and that is
            // relearnt after each restart of the gateway; noted in the log and on the route status, no notification.
            if (intent == RouteIntent.FOLLOW && cutting && tiltMount() == null) {
                event("slope_tilt_unset", tr("Gateway phone mount not set (terrain settings): the tilt is only used once a few passes have taught it", "Fixation du téléphone passerelle non réglée (réglages du terrain) : l'inclinaison ne sert qu'après quelques passes d'apprentissage"))
                host.status(tr("Gateway phone mount not set (terrain settings): slopes are learnt from the first passes", "Fixation du téléphone passerelle non réglée (réglages du terrain) : pentes apprises sur les premières passes"))
            }
            // Progress saved for every coverage task (mowing, blades stopped, survey, border, painted zone):
            // resume after STOP, BLE loss, closing or restarting the app, at the point reached.
            routeCheckpoint = null; routePlan = null
            if (missionPlan != null) {
                // New coverage task: an interrupted move to a point no longer needs to be resumed.
                state.value.pointResume?.let { navigation.setPointResume(it.robotId, null) }
                val now = Clock.now()
                // Presumed obstacles and avoided areas of the plan: those of the start, kept from one resume to the next.
                val checkpoint = resume?.copy(interruption = null, updatedAt = now, resumes = resume.resumes + 1, heightMm = heightMm,
                    returnPercent = recharge.low, resumePercent = recharge.high,
                    avoidance = MissionAvoidance.forResume(resume, state.value.difficulties, state.value.obstacles))
                    ?: freshCheckpoint(engine, robotId, cutting, heightMm, planningAvoidance, now, engineFingerprint, recharge, range)
                range?.let { r -> event("mission_range", tr("Part of the route: ${Math.round(r.startPercent)} % to ${Math.round(r.stopPercent)} %",
                    "Partie du trajet : ${Math.round(r.startPercent)} % à ${Math.round(r.stopPercent)} %"),
                    mapOf("startPercent" to r.startPercent, "stopPercent" to r.stopPercent, "edge" to checkpoint.edge,
                        "endEdge" to checkpoint.activeEnd?.edge, "skippedMeters" to checkpoint.skippedMeters, "totalMeters" to checkpoint.totalMeters)) }
                if (cutting) update { it.copy(robotRoute = it.robotRoute.copy(outside = MissionOutside.of(engine.edges, SmartResume.spans(checkpoint)))) }
                routeCheckpoint = checkpoint; routePlan = missionPlan; routeEngineEdges = engine.edges
                stripesFinished = false
                checkpointEngine = engine
                routeTrailMission = checkpoint.startedAt
                persistCheckpoint(checkpoint, force = true)
                taskHistory.historyBegin(engine, checkpoint, resume != null, t.battery, when {
                    engine.preview.mode.isSurvey -> TaskKind.SURVEY
                    cutting -> TaskKind.MOW
                    else -> TaskKind.FOLLOW
                }, heightMm)
                event(if (resume != null) "mission_resume" else "mission_checkpoint_start",
                    if (resume != null) tr("Resuming the interrupted task", "Reprise de la tâche interrompue") else tr("Progress saved for resume", "Avancement sauvegardé pour reprise"),
                    mapOf("task" to checkpoint.task.name, "edge" to checkpoint.edge, "progress" to checkpoint.progress, "resumes" to checkpoint.resumes,
                        "fingerprint" to engineFingerprint, "skippedMeters" to skippedNow, "skippedTotalMeters" to checkpoint.skippedMeters))
            }
            // Seek weeds ([WeedSeek]): a new scout starts an empty weed map, visit rounds and resumes keep it; the gateway reports what it sees.
            val seek = intent == RouteIntent.FOLLOW && WeedSeek.isSeek(engine.preview)
            if (seek && (weeds == null || WeedSeek.round(engine.preview) == 0 && saved == null)) weeds = WeedSeek.WeedMap(
                engine.map.shapes.filter { it.kind == ShapeKind.ZONE && it.id in engine.preview.zoneIds }.map { it.points },
                engine.map.shapes.filter { it.kind == ShapeKind.NO_GO }.map { it.points }, heightMm / 1000.0)
            (gatt as? GatewayLink)?.visionSeekWeeds = seek
            host.send(host.reportsCommand(false,periodMs=200),"ROUTE_REPORTS")
            routeIntent = intent
            workWindowEnding = false
            routeJob = host.viewModelScope.launch {
                try {
                    startBackOff?.let { target ->
                        val from = Point(requireNotNull(t.x), requireNotNull(t.y))
                        event("route_start_back_off", tr("Robot partly outside the safe surface: back-off before starting", "Robot en partie hors de la surface sûre : recul avant le départ"),
                            mapOf("x" to from.x, "y" to from.y, "toX" to target.x, "toY" to target.y, "meters" to from.distance(target)))
                        val text = tr("Back-off of %.0f cm into the safe surface before starting · blades OFF",
                            "Recul de %.0f cm vers la surface sûre avant le départ · lames OFF").format(from.distance(target) * 100)
                        update { it.copy(robotRoute = it.robotRoute.copy(status = text)) }
                        try { safetyTests.reverseStraight(from, target, requireNotNull(t.heading), startBackOffPhysical, heightMm, "ROUTE", recovering = true) }
                        catch (spin: BackOffBlocked) {
                            // Wheels spinning in reverse: forward, turning into the area; the resume then plans from there.
                            PointPlanner.wellInside(state.value.robotMap, from)?.let { inside ->
                                update { it.copy(robotRoute = it.robotRoute.copy(status = tr("Back-off spinning: forward escape into the area · blades OFF", "Recul patinant : dégagement en avant vers la zone · lames OFF"))) }
                                safetyTests.forwardEscape(inside, startBackOffPhysical, heightMm, "ROUTE")
                            }
                            throw spin
                        }
                    }
                    RouteMission(engine, cutting, intent, saved, heightMm, recharge, lowWatch, returnReserve, returnDetour, reserveWatch,
                        reserveWatchAt, t, initiallyDocked, physicalRoutes, resume, ::dockFitted, edges, offContactExit).run()
                    seekNext?.let { next -> seekNext = null; startSeekVisits(next, cutting, heightMm) }
                    pickupNext?.let { next -> pickupNext = null; startPickup(next, cutting, heightMm) }
                } catch (cancel: CancellationException) { throw cancel }
                catch (end: WorkWindowEnded) {
                    val reason=alerts.stopReason()
                    event("work_window_docked",reason)
                    host.requestStop(false,reason,intentional=true); alerts.rain.docked(engine)
                }
                catch (error: Exception) {
                    // Gateway link failing during the recharge: automatic resume, robot charging ([DockResume]).
                    val resumeEngine=checkpointEngine
                    val dockResume=(state.value.viaGateway || dockResumeAnyLink) && DockResume.wanted(rechargeCycle,state.value.robotRoute.running,routeCheckpoint!=null) &&
                        DockResume.linkCause(error.message,gatewayOutageSince!=0L)
                    host.requestStop(false,tr("Route interrupted: ${error.message}", "Trajet interrompu : ${error.message}"))
                    if (dockResume && resumeEngine!=null) planDockResume(resumeEngine,error.message ?: tr("gateway link", "liaison passerelle"))
                }
            }
            return true
        } catch (error: Exception) {
            startRefusal = error
            update { it.copy(robotRoute=it.robotRoute.copy(status=tr("Start refused: ${error.message}", "Départ refusé : ${error.message}"))) }
            event("robot_route_refused",error.message ?: tr("Start refused", "Départ refusé"))
            host.status(tr("Mowing refused: ${error.message}", "Tonte refusée : ${error.message}"))
            return false
        }
    }

    /**
     * One route mission started by [startRoute], run inside its coroutine: tracking, recharge, obstacles and recoveries
     * share the mission state as fields. The constructor takes what [startRoute] validated and prepared; built inside
     * the coroutine, it reads the robot state at the same moment as the steps that follow.
     */
    private inner class RouteMission(
        private val engine: MowingSimulation,
        private val cutting: Boolean,
        private val intent: RouteIntent,
        private val saved: MissionCheckpoint?,
        /** Height of the pass in progress ([SimEdge.heightMm]), reused by the runs, keep-alives, back-offs and blade stop. */
        private var heightMm: Int,
        private val recharge: RouteRecharge,
        /** Watched return threshold: the low threshold, or the [FinishPolicy] floor while finishing below it. */
        private var lowWatch: Int,
        private val returnReserve: Int,
        private var returnDetour: Double,
        private var reserveWatch: Int,
        private var reserveWatchAt: Long,
        /** Telemetry read when the mission was validated. */
        private val t: Telemetry,
        private val initiallyDocked: Boolean,
        private val physicalRoutes: TrajectoryPlanner,
        private val resume: MissionCheckpoint?,
        private val dockFitted: (List<LocalObstacle>) -> List<LocalObstacle>,
        private val edges: List<SimEdge>,
        /** On the dock without charging contact: straight exit to the link point before the route, no recharge wait. */
        private val offContactExit: Boolean = false,
    ) {
        // Height: in the READY state the driver setpoint alone is ignored (firmware 1.30); it is carried
        // by mow_ctrl_by_hand on every range and awaited with the blades running and the robot stopped.
        // Calibration kept from one range to the next for the whole route. Pose predicted at the moment
        // the command takes effect (≈ 0.6 s measured during the debug mowing of 10-10): without this
        // compensation, tracking zigzagged by ±10–20 cm on the stripes and pivoted mid-stripe.
        // Gains already calibrated on this robot (previous mission): more accurate first curves.
        fun newRouteReckoning() = DeadReckoning(commandDelayMs = DeadReckoning.ROUTE_COMMAND_DELAY_MS, calibration = calibration.saved(),
            publishedBehindM = DeadReckoning.PUBLISHED_POINT_BEHIND_M).also { it.slide = difficulties.slideVelocity() }
        var routeReckoning = newRouteReckoning()
        val routeSlideMeter = PivotSlideMeter()
        // Main route, repaired after a discovered obstacle: edges, the original edge of each one
        // (-1: bypass), navigation for the rest (discovered exclusions included).
        /** Zones being mowed and the base safety circle: transit inside them keeps the blades running ([BladeContinuity.links]). */
        private val bladeZones = engine.map.shapes.filter { it.kind==ShapeKind.ZONE && it.id in engine.preview.zoneIds }.map { it.points }
        private val bladeBase = engine.bladeBase
        private fun withTransitBlades(path: List<SimEdge>) = if (!cutting || engine.preview.mode.isSurvey) path else BladeContinuity.links(path,bladeZones,bladeBase)
        var routeEdges = withTransitBlades(edges)
            set(value) { field = withTransitBlades(value) }
        var routeOrigins: List<Int>? = null
        var missionRoutes = engine.routes
        val discovered = mutableListOf<LocalObstacle>()
        // Presumed obstacles at launch (repeated or recent contacts): checked like the recorded obstacles.
        // Already avoided by the prepared route, they count as planned; otherwise (resume of a mowing
        // prepared before the contact), they trigger a bypass.
        val presumedObstacles = dockFitted(if (state.value.difficulties.avoidPresumed) state.value.difficulties.presumed else emptyList())
        val plannedObstacles = (state.value.obstacles.map { it.id } + presumedObstacles.filter { o ->
            FollowObstacleGuard.keptOut(o, edges.filterNot { it.escape }.map { it.a to it.b })
        }.map { it.id }).toMutableSet()
        var bypassCount = 0
        // Base safety zone: drift tolerated on the return only if it is known.
        val routeBaseZone = engine.routes.baseSafety?.let { (station,_,radius) -> ReturnDrift.BaseZone(station,radius) }
        // Pivot slip on slopes, tracked from one range to the next (same rule as the gateway).
        val routeSlide = PivotSlide()
        /** Next ranges start their rotation gently ([LegSpec.gentleStart]): after a turn refused by the robot, until a run ends normally. */
        var gentleStartNext = t.x != null && t.y != null && Point(t.x, t.y).let { here ->
            val now = SystemClock.elapsedRealtime()
            turnRefusals.any { (at, instant) -> now - instant <= TURN_REFUSAL_MEMORY_MS && at.distance(here) < TurnStart.SAME_SPOT_M } }
        /**
         * Turn refused by the robot ([RouteTurnRefused]): a second refusal at the same place stops the mission saying the
         * robot looks stuck; otherwise straight back-off, then the same resume as after a trajectory exit, rotation gentle.
         */
        suspend fun recoverTurnRefusal(refused: RouteTurnRefused): Int {
            bladesOff()
            val live=freshState()
            val position=Point(requireNotNull(live.x),requireNotNull(live.y))
            val heading=routeReckoning.heading(requireNotNull(live.heading))
            val now=SystemClock.elapsedRealtime()
            turnRefusals.removeAll { now-it.second>TURN_REFUSAL_MEMORY_MS }
            val aheadPoint=TurnStart.obstacleAhead(position,heading,dockFitted(state.value.obstacles+presumedObstacles+discovered).map { Point(it.x,it.y) })
            val refusal=TurnStart.refusal(turnRefusals.map { it.first },position,aheadPoint?.distance(position))
            turnRefusals.add(position to now)
            event("route_turn_refused",tr("Robot refused to turn (error ${TurnStart.CODE})", "Le robot a refusé de tourner (erreur ${TurnStart.CODE})"),
                mapOf("edge" to refused.index,"x" to position.x,"y" to position.y,"heading" to heading,"count" to turnRefusals.size,
                    "reason" to refused.message,"stopped" to (refusal!=null)))
            refusal?.let { error(it) }
            gentleStartNext=true
            // Straight back-off of the set length ([TurnBackOffSetting]), shortened to what the map allows behind the robot.
            val physical=routePhysicalRoutes ?: missionRoutes
            val wanted=TurnBackOffSetting.meters
            val rad=Math.toRadians(heading)
            val behind=listOf(Point(position.x-(wanted+0.2)*cos(rad),position.y-(wanted+0.2)*sin(rad)),position)
            val target=ObstacleBypass.backOffCandidates(physical,position,heading,behind,wanted).lastOrNull()
            val ahead=aheadPoint
            event("route_turn_refused_back_off",tr("Back-off after the refused turn", "Recul après le refus de tourner"),
                mapOf("wantedM" to wanted,"possibleM" to target?.distance(position),"obstacleAheadM" to ahead?.distance(position)))
            routeStatus(RoutePhase.FOLLOWING,TurnStart.recovering(target?.distance(position) ?: 0.0,ahead?.distance(position)))
            if (target!=null) try {
                safetyTests.reverseStraight(position,target,heading,physical,heightMm,"ROUTE",recovering=true,degreesPerUnit=routeReckoning.degreesPerUnit)
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (failed: Exception) {
                // Back-off interrupted (slip, protection): the gentle turn is still tried from where the robot is.
                event("route_turn_refused_back_off",tr("Back-off after the refused turn not finished: ${failed.message}", "Recul après le refus de tourner non terminé : ${failed.message}"))
            }
            return recoverDrift(RouteDrift(refused.index,tr("Turn refused by the robot (error ${TurnStart.CODE})", "Rotation refusée par le robot (erreur ${TurnStart.CODE})")),protection=true)
        }
        val speedCaps = PathSpeedCaps { missionRoutes.speedZones }
        /** Follows path[from until to) with a single blade state, without STOP at aligned vertices.
         * Returns the index reached: `to` if the range is finished, otherwise the edge interrupted by the battery. */
        /**
         * Return cost as a function of the position ([ReturnCost], [FinishPolicy]): runtime from the mowing, duration factor
         * of a drive back ([ReturnReserve.RETURN_TIME_FACTOR]); null without a mowing measurement or outside a mowing.
         */
        fun returnCost(): ReturnCost? {
            if (intent!=RouteIntent.FOLLOW || lowWatch!=recharge.low) return null
            val record=state.value.mowingRecord ?: return null
            val (autonomy,_)=MowingCalibration.finishModel(record)
            return ReturnCost.of(recharge.low,recharge.high,returnReserve,autonomy,record.speedMps,returnDetour,engine.base.distance(engine.baseApproach))
        }
        /** Battery points needed to return from the robot's position; null without a mowing measurement. */
        fun returnNeed(): Double? {
            val cost=returnCost() ?: return null
            val t=state.value.telemetry
            return cost.needPercent(Point(t.x ?: return null, t.y ?: return null).distance(engine.baseApproach))
        }
        /** Threshold watched now: the low threshold raised by the return reserve (refreshed every 5 s), or the finish floor. */
        fun batteryWatch(): Int {
            if (lowWatch!=recharge.low) return lowWatch
            val now=SystemClock.elapsedRealtime()
            if (now-reserveWatchAt>=5_000) {
                reserveWatchAt=now
                val previous=reserveWatch
                reserveWatch=returnNeed()?.let { ReturnReserve.threshold(recharge.low,recharge.high,it,returnReserve) } ?: recharge.low
                if (reserveWatch!=previous) update { it.copy(robotRoute=it.robotRoute.copy(lowWatch=reserveWatch.takeIf { w -> w>recharge.low })) }
            }
            return maxOf(lowWatch,reserveWatch)
        }
        /** Detour of the real return path from here (off the control loop, at the start of each range). */
        suspend fun calibrateReturn() {
            if (intent!=RouteIntent.FOLLOW || lowWatch!=recharge.low) return
            val t=state.value.telemetry
            val here=Point(t.x ?: return, t.y ?: return); val heading=t.heading ?: return
            val straight=here.distance(engine.baseApproach)
            if (straight<2.0) return
            val routes=missionRoutes
            val path=withContext(Dispatchers.Default) {
                runCatching { routes.between(here,engine.baseApproach,heading,(engine.dockEntryHeading+180.0)%360.0) }.getOrNull() } ?: return
            returnDetour=ReturnReserve.detour(path.zipWithNext().sumOf { (a,b) -> a.distance(b) },straight)
            reserveWatchAt=0L
        }
        suspend fun followPath(path: List<SimEdge>, from: Int, to: Int, shown: Boolean, watchBattery: Boolean = false, departure: Boolean = false,
                               finalArrivalM: Double = if (path[to-1].b==engine.baseApproach) 0.05 else RangeArrival.TARGET_M): Int {
            if (watchBattery) {
                calibrateReturn()
                val live=state.value.telemetry
                NavSafety.tickFailure(SystemClock.elapsedRealtime()-devicePrevious,live.battery,host.guardSensors(live.sensorStatus),true,RouteRecharge.RESERVE_PERCENT)?.let { error(it) }
                if (requireNotNull(live.battery) <= batteryWatch() || workWindowEnding) return from
            }
            val blades = cutting && path[from].bladesOn
            check((from until to).all { (cutting && path[it].bladesOn) == blades }) { tr("Inconsistent blade range", "Plage de lames incohérente") }
            fun showIndex(index: Int) { if (shown) update { it.copy(robotRoute=it.robotRoute.copy(index=index+1,status="${if (blades) tr("Cutting", "Coupe") else tr("Transit blades OFF", "Transit lames OFF")} · ${index+1}/${routeEdges.size}")) } }
            showIndex(from)
            // Manual mode (state 20) also with blades OFF: the firmware only publishes the bumper contact
            // (-1014) that way (obstacle test of 10-08). Except when leaving the station.
            val bumperWatch = !departure
            if ((blades || bumperWatch) && state.value.telemetry.robotState != 20) {
                if (blades) bladeMayBeOn = true
                host.send(commands.manualMow(1,0,heightMm),"ROUTE_MANUAL_MODE")
                val modeDeadline = SystemClock.elapsedRealtime()+3000
                while (state.value.telemetry.robotState != 20) {
                    check(state.value.ready && !closing && log.healthy && SystemClock.elapsedRealtime()<modeDeadline) {
                        if (blades) tr("Manual mowing mode not confirmed", "Mode tonte manuelle non confirmé") else tr("Bumper detection inactive: manual mode with blades OFF not confirmed", "Détection bumper inactive : mode manuel lames OFF non confirmé") }
                    delay(200.milliseconds)
                }
            }
            // Stop only when the blade state changes; OFF confirmed before any link.
            host.send(commands.stop(),"ROUTE_WAYPOINT_STOP")
            routeReckoning.sent(SystemClock.elapsedRealtime(),0,0)
            val bladeGate = RouteBladeGate.unique("ROUTE_BLADES_${from}_${if (blades) "ON" else "OFF"}",blades)
            routeBladeGate = bladeGate
            bladeMayBeOn = bladeMayBeOn || blades
            host.send(if (blades || !bumperWatch) commands.manualBlades(blades,heightMm) else commands.manualMow(1,0,heightMm),bladeGate.label)
            val begin = SystemClock.elapsedRealtime()
            val meters = (from until to).sumOf { path[it].meters }
            // Long range (full border): proportional budget, at least 5 cm/s on average.
            val budgetMs = 120_000L + (meters/0.05*1000).toLong()
            val motionProgress=MotionProgressGuard()
            // Slip map re-read on every range: pivots already measured during the mission are used right away.
            // Mowing ranges turn by strokes rather than pivots in place ([PathFollower.rocking]); the transits to and from the
            // station keep their pivots (strokes drifted into the base safety zone; 1.48.9, withdrawn: out of the transit corridor).
            val follower=PathFollower(path,from,to,finalArrivalM).also { it.slide = difficulties.slideVelocity(); it.slope = difficulties.slopeMemory; routeReckoning.slide = it.slide; it.rocking = blades && PathFollower.ROCKING_ENABLED }
            // First motion command of the range: rotation started progressively from standstill ([TurnStart]).
            var motionStart=-1L
            val pivotStall=PivotStall()
            val escapeLatch=FollowObstacleGuard.EscapeLatch()
            val gentle=gentleStartNext
            val manoeuvreStats = ManoeuvreStats(path)
            val returnFrom=ReturnDrift.returnFrom(path,engine.baseApproach)
            // End of range confirmed by a position measured after the stop (except the base approach,
            // followed by docking): the next range starts at the real corner.
            val arrival = if (path[to-1].b==engine.baseApproach) null else RangeArrival(DeadReckoning.ROUTE_COMMAND_DELAY_MS)
            var fixAt=0L
            var progressAt = begin; var best = Double.POSITIVE_INFINITY; var bestIndex = from
            var bladeObserved = !blades; var keepalive = 0L; var queryAt = 0L
            var bladeObservedAt: Long? = null
            val heightSince = Clock.now()
            val heightBudgetMs = HeightSequence.timeoutMs(state.value.telemetry.bladeHeightMm, heightMm)
            var heightReady = !blades || ModelSupport.fixedCutHeight(state.value.selected?.name)
            /** Protection raised while waiting for the contact code: time and stop reason if no contact follows. */
            var latch: Pair<Long,String>? = null
            // Bumper contact on the main edges: bypass rather than stopping the mission.
            routeBypassArmed = shown
            try { while (true) {
                val now = SystemClock.elapsedRealtime()
                routeContact?.let { contact -> throw ObstacleEncounter(follower.index, contact, emptyList(), tr("Bumper contact (${contact.code})", "Contact bumper (${contact.code})")) }
                check(state.value.ready && !closing && log.healthy && queue.size <= 4) { tr("BLE interrupted or queue saturated", "BLE interrompu ou file saturée") }
                val live = state.value.telemetry
                NavSafety.automaticPositionFailure(now-positionPrevious,live.x,live.y)?.let { error(it) }
                NavSafety.tickFailure(now-devicePrevious,live.battery,host.guardSensors(live.sensorStatus),true,RouteRecharge.RESERVE_PERCENT)?.let { error(it) }
                // Beyond the robot's own map (area drawn on the phone only): 25 without contact, bumper and lift clear, is
                // the robot saying "outside the task area", not a collision: tracking carries on ([PointPlanner.beyondRobotMap]).
                val ownMapLatch = OffMapLatch.ignored(live.selfCheck,host.guardSensors(live.sensorStatus),
                    PointPlanner.beyondRobotMap(state.value.robotMap,live.x?.let { x -> live.y?.let { y -> Point(x,y) } }))
                val protectionUp = live.robotState !in (if (departure) listOf(11,15,20,39) else listOf(11,20)) || !(SelfCheck.nominal(live.selfCheck) || ownMapLatch)
                // Protection the robot can clear by itself: the mission waits then resumes ([ProtectionPause]).
                fun protectionStop(reason: String): Nothing = if (ProtectionPause.pausable(reason)) throw RouteProtection(follower.index,reason) else error(reason)
                // Protection waiting for the contact code: cleared, or delay elapsed without contact → stop on the protection.
                latch?.let { (since, reason) -> if (!protectionUp || now-since >= CollisionLatch.CONTACT_GRACE_MS) protectionStop(reason) }
                // Positioning loss (weak satellite signal) with the robot still driving: ridden through for a few seconds.
                val riding = protectionUp && latch == null &&
                    routePositioningGrace.rides(now,live.robotState,live.selfCheck,live.x?.let { x -> live.y?.let { y -> Point(x,y) } })
                if (!protectionUp) routePositioningGrace.reset()
                if (riding && !routeRidingPositioning) event(PositioningGrace.EVENT,
                    tr("Positioning lost (self-check ${live.selfCheck}): route continued for a few seconds", "Positionnement perdu (self-check ${live.selfCheck}) : trajet poursuivi quelques secondes"),
                    mapOf("selfCheck" to live.selfCheck,"edge" to follower.index,"x" to live.x,"y" to live.y,"maxMs" to PositioningGrace.MAX_MS,"maxM" to PositioningGrace.MAX_M))
                if (!riding && routeRidingPositioning && protectionUp) event(PositioningGrace.EVENT+"_spent",
                    tr("Positioning still lost after the grace: robot stopped", "Positionnement toujours perdu après le délai de grâce : robot arrêté"),
                    mapOf("selfCheck" to live.selfCheck,"elapsedMs" to routePositioningGrace.elapsedMs(now),"edge" to follower.index))
                routeRidingPositioning = riding
                if (protectionUp && !riding) {
                    val reason = ProtectionPause.reason(live.robotState,live.selfCheck)
                    // Collision lock (25) published before the contact code (10-15, 11:00:06): immediate stop, then the
                    // contact read from the error history gives the back-off and the bypass ([CollisionLatch]).
                    if (latch == null) {
                        if (!CollisionLatch.mayAnnounceContact(live.robotState,live.selfCheck)) protectionStop(reason)
                        latch = now to reason
                        host.purgeQueuedCommands(); host.send(commands.movement(0,0),"ROUTE_LATCH_STOP"); routeReckoning.sent(now,0,0)
                        event("route_latch_wait",tr("Robot protection: stop, contact code awaited", "Protection du robot : arrêt, code de contact attendu"),mapOf("selfCheck" to live.selfCheck,
                            "robotState" to live.robotState,"edge" to follower.index,"graceMs" to CollisionLatch.CONTACT_GRACE_MS))
                        keepalive = 0L; queryAt = 0L
                    }
                    // Blades stopped, manual mode kept alive (the robot only publishes the contact that way), errors polled.
                    if ((blades || bumperWatch) && now>=keepalive) { host.send(commands.manualMow(1,0,heightMm),"ROUTE_LATCH_BUMPER_OFF",periodic=true); keepalive=now+500 }
                    if (now>=queryAt) { host.send(commands.errorQuery(),"ROUTE_LATCH_ERRORS",periodic=true); queryAt=now+500 }
                    delay(100.milliseconds); continue
                }
                val published = Point(requireNotNull(live.x),requireNotNull(live.y))
                val reportedHeading = requireNotNull(live.heading).also { check(it.isFinite()) }
                val bladeBits = (requireNotNull(live.sensorStatus) shr 9) and 7
                if (blades && bladeGate.confirmed(devicePrevious,bladeBits)) bladeObserved = true
                if (!blades && bladeGate.confirmed(devicePrevious,bladeBits)) bladeMayBeOn = false
                if (!blades && !(bladeGate.confirmed(devicePrevious,bladeBits))) {
                    check(now-begin < 3000) { tr("Blade stop not confirmed", "Arrêt lames non confirmé") }
                    delay(200.milliseconds); continue
                }
                if (!heightReady) {
                    if (HeightSequence.reached(live, heightMm, heightSince)) {
                        heightReady = true
                        event("route_height", tr("Height $heightMm mm reported before cutting", "Hauteur $heightMm mm rapportée avant la coupe"), mapOf("waitMs" to now-begin))
                    } else {
                        check(now-begin < heightBudgetMs) { tr("Height $heightMm mm not reported (${live.bladeHeightMm ?: "—"} mm)", "Hauteur $heightMm mm non rapportée (${live.bladeHeightMm ?: "—"} mm)") }
                        if (blades && bladeObserved) check(bladeBits == 1) { tr("Blade rotation interrupted", "Rotation des lames interrompue") }
                        if (shown) update { it.copy(robotRoute=it.robotRoute.copy(status=tr("Setting height $heightMm mm · ${live.bladeHeightMm ?: "—"} mm reported", "Réglage hauteur $heightMm mm · ${live.bladeHeightMm ?: "—"} mm rapportés"))) }
                        progressAt = now
                        delay(200.milliseconds); continue
                    }
                }
                // Blades up to speed before moving ([BladeSpinUp]).
                if (blades && bladeObserved && bladeObservedAt == null) bladeObservedAt = now
                if (BladeSpinUp.holding(blades, bladeObservedAt, now)) {
                    check(bladeObserved || now-begin < 5000) { tr("Blade rotation not confirmed", "Rotation lames non confirmée") }
                    if (bladeObserved) check(bladeBits == 1) { tr("Blade rotation interrupted", "Rotation des lames interrompue") }
                    if (shown) update { it.copy(robotRoute=it.robotRoute.copy(status=tr("Blades spinning up", "Lancement des lames"))) }
                    // Blade command renewed as while moving: without it the robot pips, then drops the start (1.28.3).
                    if (now>=keepalive) { host.send(commands.manualBlades(true,heightMm),"ROUTE_BLADES_KEEPALIVE",periodic=true); keepalive=now+600 }
                    if (now>=queryAt) { host.send(commands.errorQuery(),"ROUTE_ERRORS",periodic=true); queryAt=now+500 }
                    host.send(commands.movement(0,0),"ROUTE_WAIT_BLADES"); routeReckoning.sent(now,0,0)
                    motionProgress.reset(); progressAt = now
                    delay(200.milliseconds); continue
                }
                if (watchBattery && requireNotNull(live.battery) <= batteryWatch()) {
                    host.purgeQueuedCommands(); host.send(commands.stop(), "ROUTE_LOW_BATTERY_STOP")
                    return follower.index
                }
                // End of the working hours: same stop as the low threshold, then return to base.
                if (watchBattery && workWindowEnding) {
                    host.purgeQueuedCommands(); host.send(commands.stop(), "ROUTE_WORK_WINDOW_STOP")
                    return follower.index
                }
                if (blades && bladeObserved) check(bladeBits == 1) { tr("Blade rotation interrupted", "Rotation des lames interrompue") }
                if (blades) check(bladeObserved || now-begin < 5000) { tr("Blade rotation not confirmed", "Rotation lames non confirmée") }
                // Positions at 1 Hz: command on the predicted pose, checks on the measured pose.
                // Published heading realigned on the direction travelled (the LUBA 2 may publish a wrong heading when stopped).
                val fixed = positionPrevious != fixAt
                if (fixed) { fixAt = positionPrevious; routeReckoning.fix(published,reportedHeading,fixAt); calibration.save(routeReckoning) }
                val heading = routeReckoning.heading(reportedHeading)
                // Rotation centre: the published point is 8 cm behind it ([DeadReckoning.PUBLISHED_POINT_BEHIND_M]).
                val position = routeReckoning.measured ?: routeReckoning.center(published,heading)
                if (fixed) routeSlideMeter.update(position,Clock.now(),routeReckoning.rotationSlide)?.let { difficulties.learnSlide(it,"local") }
                val headingTrusted = routeReckoning.headingConfirmed
                confirmedHeading = heading.takeIf { headingTrusted }
                val predicted = routeReckoning.predict(now) ?: RobotPose(position,heading)
                val previousIndex = follower.index
                val speedPercent = state.value.trajectorySpeedPercent
                // Heading not confirmed, or pivot not measured yet: slow advance until the next position.
                val setLinear = AdaptiveSpeed.setLinear(speedPercent,speedCaps.of(path),path,follower.index,predicted.position,live,Clock.now())
                val linearLimit = if (!headingTrusted) minOf(setLinear, DeadReckoning.UNCONFIRMED_LINEAR) else routeReckoning.postPivotLinear(setLinear)
                val command = follower.command(predicted.position,predicted.headingDegrees,linearLimit,
                    PathFollower.angularLimit(speedPercent),routeReckoning.degreesPerUnit,routeReckoning.metersPerUnit,
                    RangeArrival.APPROACH_MIN_LINEAR,follower.deviation(position),routeReckoning.rotationCalibrated)
                if (follower.index != previousIndex) showIndex(follower.index)
                manoeuvreStats.update(Clock.now(), follower.index, position)?.let { host.logManoeuvre(it, "local") }
                if (shown) (routeOrigins?.get(follower.index) ?: follower.index).let { origin -> if (origin >= 0) recordMissionProgress(origin, position) }
                val edge = path[follower.index]
                // Return to base: drift tolerated up to 1 m, chassis within the safe surface and outside the base zone.
                val sliding = routeSlide.update(follower.pivoting,position,follower.deviation(position))
                ReturnDrift.failure(follower.deviation(position),follower.index,follower.index>=returnFrom,position,routeBaseZone,sliding) { p ->
                    missionRoutes.guardBodySafe(p) }?.let { if (DriftRecovery.recoverable(it)) throw RouteDrift(follower.index,it) else error(it) }
                if (signalSurveys.surveyContours.isNotEmpty() && shown && edge.cutting && state.value.robotRoute.phase == RoutePhase.FOLLOWING) {
                    Clock.now().let { now -> SignalCoverage.sample(live,now,signalSurveys.surveyContours,RobotTilt.current(now)) }
                        ?.let(signalSurveys::recordSurveySample)
                }
                update { it.copy(robotRoute=it.robotRoute.driven(position,bladesSpinning(live))) }
                if (command.done) {
                    // Very short range: wait for blade confirmation while stopped rather than failing.
                    if (blades && !bladeObserved) { host.send(commands.movement(0,0),"ROUTE_WAIT_BLADES"); routeReckoning.sent(now,0,0); delay(200.milliseconds); continue }
                    when (RangeArrival.settle(arrival,now,fixAt,position,follower,path[to-1].b)) {
                        null -> {
                            // Commanded stop: normal immobility, blades and bumper detection kept alive.
                            motionProgress.reset(); progressAt = now
                            if (blades && now>=keepalive) { host.send(commands.manualBlades(true,heightMm),"ROUTE_BLADES_KEEPALIVE",periodic=true); keepalive=now+600 }
                            if (!blades && bumperWatch && now>=keepalive) { host.send(commands.manualMow(1,0,heightMm),"ROUTE_BUMPER_KEEPALIVE_OFF",periodic=true); keepalive=now+500 }
                            if (now>=queryAt) { host.send(commands.errorQuery(),"ROUTE_ERRORS",periodic=true); queryAt=now+500 }
                            host.send(commands.movement(0,0),"ROUTE_SETTLE $to"); routeReckoning.sent(now,0,0); delay(200.milliseconds); continue
                        }
                        false -> {
                            event("route_settle",tr("Stopped before the end-of-range point: approach resumed", "Arrêt avant le point de fin de plage : approche reprise"),mapOf("edge" to to,"approach" to arrival?.approaches,
                                "distanceM" to arrival?.distanceM,"remainingM" to arrival?.remainingM,"x" to position.x,"y" to position.y))
                            continue
                        }
                        true -> break
                    }
                }
                val distance = position.distance(edge.b)
                if (follower.index > bestIndex || distance < best-0.03) { bestIndex=follower.index; best=distance; progressAt=now }
                val linear = command.linear
                if (motionStart<0 && (linear!=0 || command.angular!=0)) motionStart=now
                val angular = TurnStart.limit(command.angular,now-motionStart,gentle)
                when (pivotStall.update(now,linear,angular,reportedHeading)) {
                    PivotStall.Verdict.BLOCKED -> throw RouteTurnRefused(follower.index,TurnStart.blocked(follower.index+1))
                    PivotStall.Verdict.RETRY -> {
                        // Spin ignored for 3 s: stopped, then asked again from standstill (ramp restarted).
                        event("route_turn_retry",tr("No rotation for ${TurnStart.STALL_MS/1000} s: spin asked again (${pivotStall.retried}/${TurnStart.STALL_RETRIES})",
                            "Aucune rotation depuis ${TurnStart.STALL_MS/1000} s : pivot redemandé (${pivotStall.retried}/${TurnStart.STALL_RETRIES})"),
                            mapOf("edge" to follower.index+1,"x" to position.x,"y" to position.y,"heading" to reportedHeading))
                        host.send(commands.movement(0,0),"ROUTE_TURN_RETRY"); routeReckoning.sent(now,0,0); delay(TurnStart.STALL_PAUSE_MS.milliseconds)
                        motionStart=-1L; progressAt=SystemClock.elapsedRealtime(); continue
                    }
                    PivotStall.Verdict.TURNING -> {}
                }
                if (linear == 0 || follower.rockingNow) progressAt=now
                if (now-progressAt >= 15000) throw RouteBlocked(follower.index,tr("No progress for 15 s (edge ${follower.index+1})", "Absence de progression depuis 15 s (arête ${follower.index+1})"))
                check(now-begin < budgetMs) { tr("Range too long: %.0f m not covered in %d s", "Plage trop longue : %.0f m non parcourus en %d s").format(meters,budgetMs/1000) }
                // Multi-point turn ([PathFollower.rocking]): back and forth on purpose, watched like a pivot.
                if (motionProgress.blocked(position,positionPrevious,now,if (follower.rockingNow) 0 else linear)) throw RouteBlocked(follower.index,tr("Presumed blockage: no translation for 3 s, bumper contact not confirmed", "Blocage présumé : aucune translation depuis 3 s, contact bumper non confirmé"))
                val rad = Math.toRadians(heading)
                // Projection ahead of the robot: distance covered before the next position (1 Hz)
                // and the reaction, bounded by the next stop (corner or end of range).
                // Backwards stroke of a multi-point turn: the projection is behind the robot.
                val reach = if (linear < 0) -0.25 else minOf(maxOf(0.25,linear*routeReckoning.metersPerUnit*1.5),command.stopDistanceM)
                val next = if (linear == 0) RobotPose(position,heading+if (angular>0) 6.0 else -6.0)
                    else RobotPose(Point(position.x+reach*cos(rad),position.y+reach*sin(rad)),heading)
                // Clearance out of an obstacle's reserve: same checks, obstacles at their physical radius.
                // Recorded obstacles and those discovered during the mission (contacts) checked together.
                val escapeEdge = follower.escaping(position)
                val guarded = dockFitted(state.value.obstacles + presumedObstacles + discovered)
                fun hits(escaping: Boolean) = guarded.filter { obstacle ->
                    FollowObstacleGuard.intrudes(Point(obstacle.x,obstacle.y),position,next.position,
                        obstacle.radiusM,obstacle.exclusionRadiusM,obstacle.id in plannedObstacles,escaping)
                }
                val intruding = hits(escapeLatch.update(escapeEdge) { hits(false).isNotEmpty() })
                // Stroke of a multi-point turn without room (obstacle, edge of the zone): this turn pivots in place, as before.
                if (follower.rockingNow && (intruding.isNotEmpty() || routeBaseZone?.tooCloseToTurn(position)==true ||
                        (headingTrusted && missionRoutes.guardCollision(RobotPose(position,heading),next)!=null))) {
                    follower.noRoom(); continue }
                // Obstacle added during the mission (absent from the prepared route): bypass.
                val added = intruding.filter { it.id !in plannedObstacles }
                if (shown && added.isNotEmpty()) throw ObstacleEncounter(follower.index, null, added, tr("Obstacle added on the route", "Obstacle ajouté sur le trajet"))
                // Obstacle already bypassed by the route, robot entered its reserve (slip, pivot): back-off and link.
                if (intruding.isNotEmpty() && added.isEmpty()) throw RouteDrift(follower.index,DriftRecovery.OBSTACLE_RESERVE)
                check(intruding.isEmpty()) { tr("Local obstacle added inside the robot envelope", "Obstacle local ajouté dans l'enveloppe robot") }
                val envelopeRoutes = if (escapeEdge) routePhysicalRoutes ?: missionRoutes else missionRoutes
                // Oriented envelope only with a confirmed heading; otherwise slow advance, centre and deviation checked.
                // Escape in a straight line of a chassis already overlapping an edge: allowed while it only moves away.
                val leaving = escapeEdge && next.position != position && envelopeRoutes.guardLeavesStraight(position,next.position,heading)
                if (headingTrusted && !leaving && envelopeRoutes.guardCollision(RobotPose(position,heading),next)!=null)
                    throw RouteDrift(follower.index,tr("Robot envelope outside the safe corridor", "Enveloppe robot hors du couloir sûr"))
                if (blades && now>=keepalive) { host.send(commands.manualBlades(true,heightMm),"ROUTE_BLADES_KEEPALIVE"); keepalive=now+600 }
                if (!blades && bumperWatch && now>=keepalive) { host.send(commands.manualMow(1,0,heightMm),"ROUTE_BUMPER_KEEPALIVE_OFF"); keepalive=now+500 }
                // Bumper contact read from the error history: polled twice per second.
                if (now>=queryAt) { host.send(commands.errorQuery(),"ROUTE_ERRORS"); queryAt=now+500 }
                host.send(commands.movement(linear,angular),"ROUTE_MOVE ${follower.index} $linear $angular")
                routeReckoning.sent(now,linear,angular)
                casterDrift.update(now,linear,angular,reportedHeading)?.let { host.casterDrift(it, "pilot") }
                delay(200.milliseconds)
            } } finally { routeBypassArmed = false }
            host.purgeQueuedCommands(); host.send(commands.stop(), "ROUTE_SEGMENT_STOP")
            routeReckoning.sent(SystemClock.elapsedRealtime(),0,0)
            calibration.save(routeReckoning, force = true)
            return to
        }
        /** Successive ranges with the same blade state; returns the edge interrupted by the battery, or path.size. */
        suspend fun followAllLocal(path: List<SimEdge>, from: Int = 0, shown: Boolean = false, watchBattery: Boolean = false,
                              departure: Boolean = false, lastArrivalM: Double? = null): Int {
            var index = from
            while (index < path.size) {
                // Blades running continuously within a zone: stop only when the zone changes and for the base.
                val blades = cutting && path[index].bladesOn
                var to = index + 1
                while (to < path.size && (cutting && path[to].bladesOn) == blades) to++
                val reached = if (lastArrivalM != null && to == path.size) followPath(path,index,to,shown,watchBattery,departure,lastArrivalM)
                    else followPath(path,index,to,shown,watchBattery,departure)
                if (reached < to) return reached
                index = to
            }
            return path.size
        }
        /**
         * Same contract as [followAllLocal], but tracking is run by the gateway (phone mounted on the robot): the
         * route and envelope surfaces are sent to it once, it follows without depending on Wi-Fi and returns the
         * outcome (end, low battery, contact, added obstacle, safety stop). Good Wi-Fi: live progress, surveys and
         * telemetry; Wi-Fi down: the robot carries on, the link is re-established and the state replayed.
         */
        /** Parts of [path] from edge [from] beyond the robot's own map, where its 25 is no contact ([LegSpec.offMapSections]). */
        fun robotMapSections(path: List<SimEdge>, from: Int): List<List<Point>> {
            val tail = path.drop(from)
            if (tail.isEmpty()) return emptyList()
            return LegSpec.boundedSections(PointPlanner.beyondRobotMapSections(state.value.robotMap, listOf(tail.first().a) + tail.map { it.b }))
        }
        suspend fun followAllRemote(path: List<SimEdge>, from: Int = 0, shown: Boolean = false, watchBattery: Boolean = false,
                                    departure: Boolean = false, lastArrivalM: Double? = null): Int {
            val link = gatt as? GatewayLink ?: error(tr("Autonomous tracking: no gateway link", "Suivi autonome : liaison passerelle absente"))
            fun knownObstacles() = dockFitted(state.value.obstacles + presumedObstacles + discovered).map { o ->
                LegObstacle(o.id, o.x, o.y, o.radiusM, o.exclusionRadiusM, o.id in plannedObstacles) }
            var attempt = 0
            while (true) {
                attempt++
                try {
                    val routeId = legs.ensureRoute(path)
                    val guardId = legs.ensureGuard(missionRoutes.guardSurface)
                    val physicalId = (routePhysicalRoutes ?: missionRoutes).let { if (it === missionRoutes) guardId else legs.ensureGuard(it.guardSurface) }
                    val spec = LegSpec(legs.nextLegId(), routeId, from, cutting, shown, watchBattery, departure, lastArrivalM,
                        heightMm, state.value.trajectorySpeedPercent.coerceIn(10, 100), if (watchBattery) { calibrateReturn(); batteryWatch() } else lowWatch, engine.baseApproach, guardId, physicalId,
                        calibration.saved(), knownObstacles(), sampling = shown && signalSurveys.surveyContours.isNotEmpty(), baseZone = routeBaseZone,
                        slideField = difficulties.slideFor(path), speedCaps = speedCaps.of(path).take(LegSpec.MAX_SPEED_CAPS),
                        fixedHeight = ModelSupport.fixedCutHeight(state.value.selected?.name), gentleStart = gentleStartNext,
                        returnCost = if (watchBattery) returnCost() else null, rocking = PathFollower.ROCKING_ENABLED, tiltMount = tiltMount(),
                        offMapSections = robotMapSections(path, from)).fitted {
                        event("gateway_speed_caps_dropped", tr("Speed limits too large for the gateway: set speed everywhere", "Limites de vitesse trop volumineuses pour la passerelle : vitesse réglée partout")) }
                    // Obstacle list too long for one frame: tracked from here rather than a send that would cut the link.
                    if (spec.encode().size > LegFrames.MAX_PAYLOAD) {
                        event("gateway_leg_fallback", tr("Tracking too large for the gateway (${spec.obstacles.size} obstacles): tracked from here", "Suivi trop volumineux pour la passerelle (${spec.obstacles.size} obstacles) : suivi d'ici"))
                        return followAllLocal(path, from, shown, watchBattery, departure, lastArrivalM)
                    }
                    return runRemoteLeg(link, spec, path, obstacles = { dockFitted(state.value.obstacles + discovered) },
                        planned = { plannedObstacles }, originOf = { index -> routeOrigins?.get(index) ?: index })
                } catch (cut: RemoteLegs.UploadCut) {
                    // Wi-Fi cut during the upload: sent again on the new connection.
                    if (attempt >= 4) throw cut
                    event("gateway_upload_resend", tr("Gateway link cut during the upload: route sent again", "Liaison passerelle coupée pendant l'envoi : trajet renvoyé"))
                } catch (refused: RemoteLegs.RefusedLeg) {
                    // Route forgotten by the gateway (restarted): a single new send.
                    if (attempt >= 2) throw refused
                    event("gateway_leg_resend", tr("Tracking refused (${refused.message}): route sent again", "Suivi refusé (${refused.message}) : trajet renvoyé"))
                }
            }
        }
        /** Side whose gate was opened last ([GateCrossing.next] skips it while the robot is still there). */
        var gateReleased: GateSide? = null
        /**
         * [followHeights] stopping in front of the gate on a route going through it ([GateCrossing]): the route is followed
         * up to the hold (its edge cut there, indices unchanged), blades OFF, the mission waits for the gate to be opened
         * ([RobotBle.awaitGateOpen]), then goes on along the same edge.
         */
        suspend fun followAll(path: List<SimEdge>, from: Int = 0, shown: Boolean = false, watchBattery: Boolean = false,
                              departure: Boolean = false, lastArrivalM: Double? = null): Int {
            var index = from
            var leaving = departure
            while (true) {
                val live = state.value
                val robot = live.telemetry.x?.let { x -> live.telemetry.y?.let { y -> Point(x, y) } }
                val hold = GateCrossing.next(path, index, robot, live.gateInside, live.gateOutside, gateReleased)
                    ?: return followHeights(path, index, shown, watchBattery, leaving, lastArrivalM)
                val cut = path[hold.edge].copy(b = hold.at)
                val segment = path.subList(0, hold.edge) + if (cut.meters >= GateCrossing.SAME_POINT_M) listOf(cut) else emptyList()
                event("route_gate_ahead", tr("Gate ahead: the robot stops ${if (hold.side == GateSide.INSIDE) "inside the gate" else "outside the gate"}", "Portail en vue : le robot s'arrête ${hold.side.label.lowercase()}"),
                    mapOf("side" to hold.side.key, "edge" to hold.edge, "x" to hold.at.x, "y" to hold.at.y))
                if (index < segment.size) {
                    val reached = followHeights(segment, index, shown, watchBattery, leaving)
                    if (reached < segment.size) return reached
                }
                leaving = false
                bladesOff()
                routeStatus(RoutePhase.FOLLOWING, if (hold.side == GateSide.INSIDE) tr("At the front gate: open it, then tap Gate open", "Au portail : l'ouvrir, puis appuyer sur Portail ouvert")
                    else tr("Outside the gate: open it, then tap Gate open", "Devant le portail : l'ouvrir, puis appuyer sur Portail ouvert"))
                host.awaitGateOpen(hold.side)
                gateReleased = hold.side
                index = hold.resumeIndex(path)
                if (index >= path.size) return path.size
            }
        }
        /** Height passes: tracking split at every height change ([SimEdge.heightMm]); the next range stops,
         * sets the new height and waits for it before cutting ([HeightSequence]).
         * Edge without a height (transit, bypass): height of the previous range. */
        suspend fun followHeights(path: List<SimEdge>, from: Int = 0, shown: Boolean = false, watchBattery: Boolean = false,
                              departure: Boolean = false, lastArrivalM: Double? = null): Int {
            var index = from
            while (index < path.size) {
                val (end, height) = RobotRoute.heightRange(path, index, heightMm, cutting)
                if (height != heightMm) {
                    event("route_pass_height", tr("Next pass: height $heightMm → $height mm", "Passe suivante : hauteur $heightMm → $height mm"),
                        mapOf("fromMm" to heightMm, "toMm" to height, "edge" to index, "pass" to engine.preview.cutHeights.indexOf(height) + 1,
                            "passes" to engine.preview.cutHeights.size))
                    heightMm = height; bladeHeightRequest = height
                    if (shown) update { it.copy(robotRoute = it.robotRoute.copy(heightMm = height)) }
                    routeCheckpoint = routeCheckpoint?.copy(heightMm = height)
                }
                val (segment, arrival) = if (end == path.size) path to lastArrivalM else path.subList(0, end) to null
                val reached = if (host.autonomousLegsAvailable()) followAllRemote(segment, index, shown, watchBattery, departure, arrival)
                    else followAllLocal(segment, index, shown, watchBattery, departure, arrival)
                if (reached < end) return reached
                index = end
            }
            return path.size
        }
        fun routeStatus(phase: RoutePhase, message: String) {
            update { it.copy(robotRoute=it.robotRoute.copy(phase=phase,status=message)) }
            event("robot_route_phase",message,mapOf("phase" to phase.name))
        }
        /** Fresh robot state; [contactLatch]: right after a contact, the collision lock (25) is accepted ([CollisionLatch]). */
        fun freshState(requirePosition: Boolean = true, charging: Boolean = false, contactLatch: Boolean = false): Telemetry {
            val now = SystemClock.elapsedRealtime()
            check(state.value.ready && !closing && log.healthy && queue.size <= 4) { tr("BLE interrupted or queue saturated", "BLE interrompu ou file saturée") }
            val live = state.value.telemetry
            NavSafety.tickFailure(now-devicePrevious,live.battery,host.guardSensors(live.sensorStatus),false,
                if (charging) -1 else RouteRecharge.RESERVE_PERCENT)?.let { error(it) }
            check(SelfCheck.nominal(live.selfCheck) || (contactLatch && CollisionLatch.latched(live.selfCheck))) { tr("Robot protection active", "Protection robot active") }
            check(live.robotState in listOf(11,15,20,39)) { tr("Robot state incompatible with the station (state ${live.robotState})", "État robot incompatible avec la station (état ${live.robotState})") }
            if (requirePosition) NavSafety.automaticPositionFailure(now-positionPrevious,live.x,live.y)?.let { error(it) }
            return live
        }
        /** [freshState] with the robot already stopped: a short gap in its reports is waited out ([StoppedDataGap]). */
        suspend fun stoppedState(requirePosition: Boolean = true, charging: Boolean = false, contactLatch: Boolean = false): Telemetry {
            val began=SystemClock.elapsedRealtime()
            var announced=false
            while (true) {
                val attempt=runCatching { freshState(requirePosition,charging,contactLatch) }
                attempt.getOrNull()?.let { return it }
                val now=SystemClock.elapsedRealtime()
                if (!StoppedDataGap.keepWaiting(now-devicePrevious,if (requirePosition) now-positionPrevious else null,now-began)) throw attempt.exceptionOrNull()!!
                if (!announced) { announced=true
                    event("route_data_gap_wait",tr("Robot reports missing, robot stopped: waiting for them to come back", "Rapports du robot absents, robot arrêté : attente de leur retour"),
                        mapOf("stateAgeMs" to now-devicePrevious,"positionAgeMs" to now-positionPrevious,"maxMs" to StoppedDataGap.MAX_WAIT_MS)) }
                delay(200.milliseconds)
            }
        }
        /** [contactLatch]: right after a contact, the collision lock (25) is accepted ([CollisionLatch]); it only
         * clears once the robot has moved away from the object, through the back-off that follows this stop. */
        suspend fun bladesOff(contactLatch: Boolean = false) {
            host.purgeQueuedCommands(); host.send(commands.stop(), "ROUTE_RECHARGE_STOP")
            val stopAt = SystemClock.elapsedRealtime()
            val gate = RouteBladeGate.unique("ROUTE_RECHARGE_OFF",false)
            routeBladeGate = gate
            host.send(commands.manualBlades(false,heightMm),gate.label)
            val deadline = SystemClock.elapsedRealtime()+5000
            while (true) {
                val live = state.value.telemetry
                check(state.value.ready && !closing && log.healthy && SystemClock.elapsedRealtime()<deadline) { tr("Blade stop not confirmed", "Arrêt des lames non confirmé") }
                check(SystemClock.elapsedRealtime()-devicePrevious in 0..2000) { tr("Robot state stale", "État robot périmé") }
                if (gate.confirmed(devicePrevious,((live.sensorStatus ?: -1) shr 9) and 7)) break
                delay(200.milliseconds)
            }
            bladeMayBeOn=false
            // Two positions published after the STOP takes effect (1 Hz, delay ≈ 0.6 s), stationary,
            // before storing the resume point.
            if (state.value.telemetry.chargeState !in setOf(1,2)) {
                val stopped = StopConfirmation(stopAt)
                while (true) {
                    val live = stoppedState(contactLatch=contactLatch)
                    val result = stopped.observe(SystemClock.elapsedRealtime(),positionPrevious,Point(requireNotNull(live.x),requireNotNull(live.y)))
                    if (result == true) break
                    check(result == null) { tr("Physical stop not confirmed (%.0f cm between two positions after the STOP)", "Arrêt physique non confirmé (%.0f cm entre deux positions après le STOP)").format(stopped.lastMoveM*100) }
                    delay(100.milliseconds)
                }
                event("route_stop_confirmed",tr("Physical stop confirmed by two positions", "Arrêt physique confirmé par deux positions"),mapOf("waitMs" to SystemClock.elapsedRealtime()-stopAt))
            }
        }
        /**
         * Docking: robot stopped at the approach point in front of the base, blades OFF and manual mode left, then
         * the official Mammotion return, which only handles docking from the front of the base. Alignment and
         * back-off driven from here (test of 10-13: rotation of 20 had no effect, back-off at ~1 cm/s) were dropped.
         * End: charging contact reported after the request. STOP here: Mammotion return cancelled ([requestStop]).
         */
        suspend fun dockHeld() {
            // Reports at 1 Hz through the gateway: a late report (2.1 s on 10-13) does not fail docking;
            // a held Wi-Fi outage is waited out (1 min at most), the robot being stopped or in Mammotion return.
            suspend fun settledState(): Telemetry {
                val began=SystemClock.elapsedRealtime()
                while (true) {
                    val attempt=runCatching { freshState() }
                    attempt.getOrNull()?.let { return it }
                    val now=SystemClock.elapsedRealtime(); val waited=now-began
                    check(waited<4000 || StoppedDataGap.keepWaiting(now-devicePrevious,now-positionPrevious,waited) ||
                        (gatewayOutageSince!=0L && waited<60_000)) { attempt.exceptionOrNull()?.message ?: tr("Robot state stale", "État robot périmé") }
                    delay(200.milliseconds)
                }
            }
            // Docking already requested by the gateway while the pilot was away (OrphanDock, tests of 10-14):
            // write nothing (blades OFF or STOP would interrupt the official return), watch until the charging contact.
            val before=settledState()
            val alreadyDocking=NativeDocking.inProgress(before.robotState,before.chargeState)
            if (!alreadyDocking) bladesOff()
            val live=if (alreadyDocking) before else settledState()
            val position=Point(requireNotNull(live.x),requireNotNull(live.y))
            if (alreadyDocking) event("native_return_already",tr("Mammotion docking already in progress (requested by the gateway): monitoring only", "Accostage Mammotion déjà en cours (demandé par la passerelle) : surveillance seule"),
                mapOf("robotState" to live.robotState,"chargeState" to live.chargeState,"x" to position.x,"y" to position.y))
            else check(position.distance(engine.baseApproach)<=RobotBle.NATIVE_HANDOFF_APPROACH_M) {
                tr("Point in front of the base not reached (%.0f cm): Mammotion docking not triggered", "Point devant la base non atteint (%.0f cm) : accostage Mammotion non déclenché").format(position.distance(engine.baseApproach)*100) }
            routeStatus(RoutePhase.DOCKING,tr("In front of the base · docking through the official Mammotion return", "Devant la base · accostage par le retour officiel Mammotion"))
            if (!alreadyDocking) {
                // The official return is ignored in manual mode: state 20 left (blades OFF written by bladesOff).
                val modeDeadline=SystemClock.elapsedRealtime()+4000
                while (state.value.telemetry.robotState==20) {
                    check(SystemClock.elapsedRealtime()<modeDeadline) { tr("Manual mode not left: Mammotion docking not triggered", "Mode manuel non quitté : accostage Mammotion non déclenché") }
                    delay(200.milliseconds)
                }
                settledState()
                host.purgeQueuedCommands()
                host.send(commands.stop(),"ROUTE_DOCK_ZERO")
                host.send(commands.returnToDock(),"ROUTE_NATIVE_DOCK",nativeReturn=true)
            }
            var attempt=1
            var requestedAt=SystemClock.elapsedRealtime()
            update { it.copy(nativeReturnStatus=tr("Docking through the Mammotion return requested", "Accostage par le retour Mammotion demandé")) }
            if (!alreadyDocking) event("native_return_request",tr("Docking through the official Mammotion return from the approach point", "Accostage par le retour officiel Mammotion depuis le point d'approche"),
                mapOf("robotState" to live.robotState,"battery" to live.battery,"x" to position.x,"y" to position.y,
                    "approachDistanceM" to position.distance(engine.baseApproach)))
            // Already in progress: NativeDocking requires a later report, so the request is dated just before.
            var watch=NativeDocking(if (alreadyDocking) requestedAt-1 else requestedAt)
            while (true) {
                check(state.value.ready && !closing && log.healthy) { tr("Link lost during Mammotion docking: check the robot", "Liaison perdue pendant l'accostage Mammotion : vérifier le robot") }
                val now=SystemClock.elapsedRealtime()
                val current=state.value.telemetry
                current.x?.let { x -> current.y?.let { y -> Point(x,y) } }?.let { here ->
                    update { it.copy(robotRoute=it.robotRoute.driven(here,bladesSpinning(current))) }
                }
                when (val step=watch.observe(now,devicePrevious,current.robotState,current.chargeState)) {
                    NativeDocking.Step.Docked -> break
                    NativeDocking.Step.Returning -> update { it.copy(nativeReturnStatus=tr("Mammotion docking in progress", "Accostage Mammotion en cours")) }
                    NativeDocking.Step.Waiting -> Unit
                    is NativeDocking.Step.Failed -> {
                        val away=current.x?.let { x -> current.y?.let { y -> Point(x,y).distance(engine.baseApproach) } }
                        event("native_return_failed",step.reason,mapOf("robotState" to current.robotState,"chargeState" to current.chargeState,
                            "attempt" to attempt,"approachDistanceM" to away))
                        if (!NativeDocking.retry(step,attempt,away)) error(step.reason)
                        // The robot gave up (-1203 on 2026-12-01) but is still in front of the base: ask again.
                        attempt++
                        routeStatus(RoutePhase.DOCKING,tr("Docking failed · trying again ($attempt/${NativeDocking.MAX_ATTEMPTS})", "Accostage échoué · nouvel essai ($attempt/${NativeDocking.MAX_ATTEMPTS})"))
                        delay(NativeDocking.RETRY_PAUSE_MS.milliseconds)
                        check(state.value.ready && !closing && log.healthy) { tr("Link lost during Mammotion docking: check the robot", "Liaison perdue pendant l'accostage Mammotion : vérifier le robot") }
                        host.purgeQueuedCommands()
                        host.send(commands.stop(),"ROUTE_DOCK_ZERO")
                        host.send(commands.returnToDock(),"ROUTE_NATIVE_DOCK",nativeReturn=true)
                        requestedAt=SystemClock.elapsedRealtime()
                        watch=NativeDocking(requestedAt)
                        event("native_return_retry",tr("Docking through the official Mammotion return asked again", "Accostage par le retour officiel Mammotion redemandé"),
                            mapOf("attempt" to attempt,"approachDistanceM" to away))
                    }
                }
                delay(300.milliseconds)
            }
            // Charging contact reported while the robot is still returning (state 14 for 1 s on 10-15):
            // recharging requires a station state (11, 15, 39). Wait for it to leave the return rather than
            // interrupting the mowing ("Robot state incompatible with the station" while it was charging).
            val settleDeadline=SystemClock.elapsedRealtime()+NativeDocking.SETTLE_TIMEOUT_MS
            while (!NativeDocking.settled(state.value.telemetry.robotState)) {
                check(state.value.ready && !closing && log.healthy) { tr("Link lost during Mammotion docking: check the robot", "Liaison perdue pendant l'accostage Mammotion : vérifier le robot") }
                check(SystemClock.elapsedRealtime()<settleDeadline) {
                    tr("Robot still in Mammotion return (state ${state.value.telemetry.robotState}) despite the charging contact", "Robot toujours en retour Mammotion (état ${state.value.telemetry.robotState}) malgré le contact de charge") }
                delay(300.milliseconds)
            }
            val docked=state.value.telemetry
            update { it.copy(nativeReturnStatus=tr("Mammotion docking finished: charging contact confirmed", "Accostage Mammotion terminé : contact de charge confirmé")) }
            event("native_return_docked",tr("Charging contact after Mammotion docking", "Contact de charge après l'accostage Mammotion"),mapOf("waitMs" to SystemClock.elapsedRealtime()-requestedAt,
                "x" to docked.x,"y" to docked.y,"baseDistanceM" to docked.x?.let { x -> docked.y?.let { y -> Point(x,y).distance(engine.base) } }))
        }
        suspend fun dock() {
            // Docking (official Mammotion return): gateway link held as during charging. On 10-16 at 16:28:54,
            // 2 s of Wi-Fi silence during docking closed the link and abandoned the mowing ([DockResume]).
            val link=gatt as? GatewayLink
            if (link!=null) link.holdUntil=Long.MAX_VALUE
            try { dockHeld() }
            finally { if (link!=null) link.holdUntil=if (gatewayOutageSince!=0L) Clock.now()+RobotBle.ABORT_HOLD_MS else 0L }
        }
        /** High threshold reached: slow straight forward drive to the link point, without pivoting. */
        suspend fun leaveDockStraight() {
            routeStatus(RoutePhase.RESUMING,tr("Leaving the base in a straight line, slowly · blades OFF", "Sortie de base en ligne droite, lentement · lames OFF"))
            val began=SystemClock.elapsedRealtime()
            val exit=host.dockExit.straightDockExit(engine.base, engine.baseApproach, engine.routes, heightMm, recharge.low,
                obstacles = { dockFitted(state.value.obstacles) }, live = { freshState(charging=true) },
                onPosition = { position -> update { it.copy(robotRoute=it.robotRoute.driven(position,bladesSpinning(state.value.telemetry))) } },
                onGateway = { routeStatus(RoutePhase.RESUMING,tr("Leaving the base in a straight line, slowly · blades OFF · run by the gateway", "Sortie de base en ligne droite, lentement · lames OFF · exécutée par la passerelle")) },
                stopLabel = "ROUTE_DOCK_EXIT", map = engine.map)
            if (exit.viaGateway) event("route_dock_exit",tr("Slow straight exit to the link point (gateway)", "Sortie rectiligne lente jusqu'au point de liaison (passerelle)"),mapOf("durationMs" to SystemClock.elapsedRealtime()-began))
            else event("route_dock_exit",tr("Slow straight exit to the link point", "Sortie rectiligne lente jusqu'au point de liaison"),mapOf("durationMs" to SystemClock.elapsedRealtime()-began,
                "headingJumpDeg" to exit.headingJump))
        }
        /** Recharge incident according to [ChargeWatch]: logged, tolerated while it does not last, then the mission stops. */
        fun chargeIncident(step: ChargeWatch.Step, phase: String) {
            when (step) {
                is ChargeWatch.Step.Started -> {
                    event("route_charge_incident",tr("$phase: incident tolerated for at most ${ChargeWatch.GRACE_MS/1000} s", "$phase : incident toléré pendant ${ChargeWatch.GRACE_MS/1000} s au plus"),mapOf("reason" to step.reason))
                    routeStatus(RoutePhase.CHARGING,tr("$phase · ${step.reason} · retrying, the robot stays on the base", "$phase · ${step.reason} · nouvel essai, le robot reste sur la base"))
                }
                is ChargeWatch.Step.Cleared -> {
                    event("route_charge_incident_cleared",tr("$phase: incident over", "$phase : incident terminé"),mapOf("reason" to step.reason,"durationMs" to step.ms))
                    if (phase=="Recharge") routeStatus(RoutePhase.CHARGING,state.value.robotRoute.chargeTarget?.let { t ->
                        tr("Actual recharge · departure at $t % (short remainder) instead of ${recharge.high} %", "Recharge réelle · départ à $t % (reste court) au lieu de ${recharge.high} %") } ?: tr("Actual recharge · resume at ${recharge.high} %", "Recharge réelle · reprise à ${recharge.high} %"))
                }
                is ChargeWatch.Step.Failed -> error(tr("${step.reason} for ${step.ms/1000} s: resume refused", "${step.reason} depuis ${step.ms/1000} s : reprise refusée"))
                else -> Unit
            }
        }
        /**
         * Battery points needed to finish from edge [from] ([FinishPolicy]): [extraMeters] (base exit, link) then
         * the remaining edges, final return included, at the estimate's speed and with the most cautious duration
         * factor. Null without a mowing measurement (survey, debug mowing): the robot returns and recharges as before.
         */
        fun restNeed(from: Int, extraMeters: Double): Double? {
            if (intent!=RouteIntent.FOLLOW) return null
            val record=state.value.mowingRecord ?: return null
            val (autonomy,factor)=MowingCalibration.finishModel(record)
            val meters=extraMeters+routeEdges.drop(from).sumOf { it.meters }
            return runCatching { FinishPolicy.neededPercent(FinishPolicy.restSeconds(meters,record.speedMps,factor),autonomy) }.getOrNull()
        }
        /**
         * [restNeed]: battery points needed to finish from the base ([FinishPolicy], margin included); the robot
         * leaves before the high threshold as soon as the battery covers that remainder above the low threshold.
         */
        suspend fun chargeAndDepart(waitForCharge: Boolean = true, restNeed: Double? = null) {
            val target=restNeed?.let { FinishPolicy.chargeTarget(it,recharge.low.toDouble(),recharge.high.toDouble()) }?.let { ceil(it).toInt() }
            update { it.copy(robotRoute=it.robotRoute.copy(chargeTarget=target?.takeIf { t -> t < recharge.high && waitForCharge })) }
            val chargeStatus=if (target!=null && target<recharge.high) tr("Actual recharge · departure at $target % (short remainder) instead of ${recharge.high} %", "Recharge réelle · départ à $target % (reste court) au lieu de ${recharge.high} %")
                else tr("Actual recharge · resume at ${recharge.high} %", "Recharge réelle · reprise à ${recharge.high} %")
            if (waitForCharge) routeStatus(RoutePhase.CHARGING,chargeStatus)
            val began=SystemClock.elapsedRealtime()
            val afterStop=devicePrevious
            val link=gatt as? GatewayLink
            // Recharge through the gateway (30 to 60 min): a Wi-Fi outage is recovered without stopping the mission,
            // the robot stays still on the base ([ChargeWatch]).
            if (waitForCharge && link!=null) link.holdUntil=Long.MAX_VALUE
            try {
                val watch=ChargeWatch()
                while (waitForCharge) {
                    // End of the working hours during the recharge: the robot stays on the base, the mission stops.
                    if (workWindowEnding) throw WorkWindowEnded()
                    val now=SystemClock.elapsedRealtime()
                    check(now-began<6*60*60*1000L) { tr("Recharge timed out", "Recharge expirée") }
                    val attempt=runCatching { freshState(requirePosition=false,charging=true) }
                    val live=attempt.getOrNull()
                    val issue=when {
                        gatewayOutageSince!=0L -> tr("Gateway Wi-Fi down", "Wi-Fi de la passerelle coupé")
                        live==null -> attempt.exceptionOrNull()?.message ?: tr("Robot state unavailable", "État du robot indisponible")
                        live.chargeState !in setOf(1,2) -> tr("Charging contact lost", "Contact de charge perdu")
                        else -> null
                    }
                    chargeIncident(watch.observe(now,issue),"Recharge")
                    if(issue==null && live!=null && devicePrevious>afterStop &&
                        recharge.resumeAllowed(requireNotNull(live.battery),live.chargeState,SystemClock.elapsedRealtime()-devicePrevious)) break
                    // Short remainder: leave as soon as the battery covers it above the low threshold ([FinishPolicy]).
                    val level=live?.battery
                    if(issue==null && level!=null && devicePrevious>afterStop && restNeed!=null &&
                        FinishPolicy.earlyDeparture(level.toDouble(),restNeed,recharge.low.toDouble())) {
                        event("route_early_departure",tr("Battery sufficient to finish the mowing: leaving before the high threshold", "Batterie suffisante pour finir la tonte : départ avant le seuil haut"),
                            mapOf("battery" to level,"neededPercent" to restNeed,"returnPercent" to recharge.low,"resumePercent" to recharge.high))
                        break
                    }
                    delay(500.milliseconds)
                }
                // High threshold reached (or direct departure): fresh and nominal state required, a late report is waited for.
                val watch2=ChargeWatch()
                while (true) {
                    val now=SystemClock.elapsedRealtime()
                    val attempt=runCatching { freshState() }
                    val live=attempt.getOrNull()
                    val issue=if (gatewayOutageSince!=0L) tr("Gateway Wi-Fi down", "Wi-Fi de la passerelle coupé") else attempt.exceptionOrNull()?.let { it.message ?: tr("Robot state unavailable", "État du robot indisponible") }
                    chargeIncident(watch2.observe(now,issue),tr("Leaving the base", "Départ de la base"))
                    if (issue==null && live!=null) {
                        val position=Point(requireNotNull(live.x),requireNotNull(live.y))
                        check(position.distance(engine.base)<=0.25) { tr("Base position lost", "Position de base perdue") }
                        break
                    }
                    delay(500.milliseconds)
                }
            } finally {
                update { it.copy(robotRoute=it.robotRoute.copy(chargeTarget=null)) }
                // Outage in progress: held a little longer so that a stop order can arrive; otherwise released.
                if (waitForCharge && link!=null) link.holdUntil=if (gatewayOutageSince!=0L) Clock.now()+RobotBle.ABORT_HOLD_MS else 0L
            }
            if (workWindowEnding) throw WorkWindowEnded()
            // Leaving the base: the robot leaves the charging contact, a resume from the base alone no longer applies.
            rechargeCycle=false
            leaveDockStraight()
        }
        /**
         * Obstacle discovered during tracking: STOP and blades OFF confirmed, obstacle estimated at the contact
         * (or added), straight back-off along the trail after a contact, then the remaining route repaired by the
         * mission's navigation (borders, no-go, obstacles, base zone). Returns the resume edge.
         */
        /** Station route in progress ([followStation]): the mission route is not the one being followed. */
        var stationActive=false
        /**
         * Mission route rebuilt from [start] (heading [heading]) for the reordered progress [next] ([SmartResume]):
         * prepared edges of the remaining portions, blades-OFF links between them, return in front of the base, then
         * the same repair around the obstacles discovered during the mission. False if no safe route exists (the
         * caller keeps its usual behaviour).
         */
        suspend fun replanMission(next: MissionCheckpoint, start: Point, heading: Double): Boolean {
            if (routePlan == null) return false
            val obstaclesNow=dockFitted(discovered.toList())
            val zones=engine.map.shapes.filter { it.kind==ShapeKind.ZONE && it.id in engine.preview.zoneIds }.map { it.points }
            val escape=routePhysicalRoutes ?: physicalRoutes
            val built=withContext(Dispatchers.Default) { runCatching {
                val mission=RobotRoute.missionEdges(engine,start,heading,escape,MissionResume.of(next),returnLanes,
                    endInField=cutting && SpotPickup.endsInField(engine.preview))
                mission to if (obstaclesNow.isEmpty()) null else ObstacleBypass.repair(engine.routes,physicalRoutes,mission.edges,null,0,start,heading,obstaclesNow,zones,false,rolling=engine.preview.rollingLinks)
            } }.getOrElse { error ->
                event("route_replan_failed",tr("Reordered remainder impossible to follow: usual resume kept", "Reste réordonné impossible à suivre : reprise habituelle conservée"),mapOf("reason" to error.message))
                return false
            }
            val (mission,repair)=built
            routeEdges=repair?.edges ?: mission.edges; routeOrigins=repair?.origins
            repair?.let { missionRoutes=it.routes; routePhysicalRoutes=it.physical }
            routePlan=mission
            routeCheckpoint=next.copy(updatedAt=Clock.now()).also { persistCheckpoint(it,force=true) }
            update { it.copy(robotRoute=it.robotRoute.withPlan(routeEdges)) }
            return true
        }
        /**
         * End of a seek round ([WeedSeek]): weeds driven over are marked cut; if some are left (and rounds remain), the next
         * visit round is prepared from here and started once this route ends (true). Otherwise the robot is driven back
         * in front of the base (false: docking follows).
         */
        suspend fun seekRoundEnd(): Boolean {
            // Blades OFF and robot stopped first: the state checks refuse running blades outside a cutting leg.
            bladesOff()
            val live=freshState()
            val here=Point(requireNotNull(live.x),requireNotNull(live.y)); val heading=requireNotNull(live.heading)
            val found=weeds
            found?.markCut(state.value.robotRoute.trail,ModelSupport.cutWidthM(state.value.selected?.name)/2)
            val round=WeedSeek.round(engine.preview)+1
            val pending=found?.pending().orEmpty()
            val routesNow=missionRoutes
            val next=if (round>WeedSeek.MAX_ROUNDS || pending.isEmpty()) null else withContext(Dispatchers.Default) { runCatching {
                val cuts=WeedSeek.order(pending,here,heading) { a,b -> routesNow.safe(a,b) }
                if (cuts.isEmpty()) null else MowingSimulation(engine.routes,engine.base,WeedSeek.visitPreview(cuts,engine.preview,round),engine.map,engine.config)
            }.onFailure { error -> event("weed_seek_plan_failed",tr("Seek weeds: visits impossible to prepare", "Chasse aux mauvaises herbes : visites impossibles à préparer"),mapOf("reason" to error.message)) }.getOrNull() }
            event("weed_seek_round_end",tr("Seek weeds: ${found?.all?.size ?: 0} weed(s) seen, ${pending.size} not cut yet", "Chasse aux mauvaises herbes : ${found?.all?.size ?: 0} herbe(s) vue(s), ${pending.size} pas encore coupée(s)"),
                mapOf("round" to round-1,"seen" to (found?.all?.size ?: 0),"pending" to pending.size,"visits" to (next?.preview?.runs?.size ?: 0),
                    "spots" to found?.all?.map { s -> mapOf("x" to s.at.x,"y" to s.at.y,"heightM" to s.heightM,"sightings" to s.sightings,"cut" to s.cut) }))
            if (next!=null) {
                finishCheckpoint(tr("Seek round finished", "Tour de chasse terminé"))
                taskHistory.historyEnd(tr("Seek round finished · ${next.preview.runs.size} weed(s) to visit", "Tour de chasse terminé · ${next.preview.runs.size} herbe(s) à visiter"), completed = true)
                seekNext=next
                return true
            }
            val status=tr("Seek weeds finished · return to base · blades OFF", "Chasse aux mauvaises herbes terminée · retour à la base · lames OFF")
            routeStatus(RoutePhase.RETURNING,status)
            val home=withContext(Dispatchers.Default) { runCatching { RobotRoute.homeEdges(engine,routesNow,here,heading,returnLanes) }.getOrNull() }
            if (!home.isNullOrEmpty()) followStation(home,RoutePhase.RETURNING,status)
            return false
        }
        /**
         * End of a mowing that ended in the field ([SpotPickup.endsInField]): the missed spots worth the battery are
         * prepared as a pickup route started once this one has ended ([pickupNext]); none, the robot goes home.
         */
        suspend fun pickupRoundEnd() {
            bladesOff()
            val live=freshState()
            val here=Point(requireNotNull(live.x),requireNotNull(live.y)); val heading=requireNotNull(live.heading)
            val routesNow=missionRoutes
            val record=state.value.mowingRecord
            // Part of the mowing only was tracked (or planned): the rest would count as missed.
            val whole=record!=null && !record.excluded
            val coverage=if (cutting && whole && SmartFeatures.spotPickup) host.taskHistory.liveCoverage() else null
            val perMeter=record?.let { r -> runCatching { val (autonomy,factor)=MowingCalibration.finishModel(r)
                (FinishPolicy.neededPercent(FinishPolicy.restSeconds(100.0,r.speedMps,factor),autonomy)-
                    FinishPolicy.neededPercent(FinishPolicy.restSeconds(0.0,r.speedMps,factor),autonomy))/100.0 }.getOrNull() }
            val battery=live.battery
            val budget=SpotPickup.budgetM(battery,returnNeed(),returnReserve,recharge.low,perMeter)
            val cutWidth=ModelSupport.cutWidthM(state.value.selected?.name)
            val gaps=coverage?.let { c -> withContext(Dispatchers.Default) { runCatching { c.gaps() }.getOrNull() } }.orEmpty()
            val plan=if (gaps.isEmpty() || budget<=0.0) null else withContext(Dispatchers.Default) { runCatching {
                SpotPickup.plan(gaps,here,heading,budget,cutWidth*SpotPickup.SPACING_SHARE,cutWidth) { a,b -> routesNow.safe(a,b) }
            }.onFailure { error -> event("spot_pickup_failed",tr("Missed spots: pickup impossible to plan", "Oublis : reprise impossible à planifier"),mapOf("reason" to error.message)) }.getOrNull() }
            val ready=plan?.takeIf { it.cuts.isNotEmpty() }?.let { p -> withContext(Dispatchers.Default) { runCatching {
                val home=if (engine.preview.rollingLinks) RobotRoute.homeEdges(engine,routesNow,here,heading,returnLanes) else emptyList()
                SpotPickup.prepared(p.cuts) { cuts -> MowingSimulation(engine.routes,engine.base,SpotPickup.preview(cuts,engine.preview),engine.map,engine.config).also { next ->
                    if (engine.preview.rollingLinks) SpotPickup.requireRolling(RobotRoute.missionEdges(next,here,heading,routePhysicalRoutes ?: physicalRoutes,lanes=returnLanes),heading,home) } }
            }.onFailure { error -> event("spot_pickup_failed",tr("Missed spots: pickup route impossible to prepare", "Oublis : trajet de reprise impossible à préparer"),mapOf("reason" to error.message)) }.getOrNull() } }
            val next=ready?.second
            val chosen=ready?.let { plan?.only(it.first) }
            event("spot_pickup_plan",if (chosen!=null) tr("Missed spots: %d pass(es) over %d of %d gap(s), %.1f of %.1f m², %.0f m driven".format(Locale.ROOT,chosen.cuts.size,chosen.gaps,chosen.gapsFound,chosen.areaM2,chosen.gapsM2,chosen.driveM),
                    "Oublis : %d passe(s) sur %d de %d trou(s), %.1f sur %.1f m², %.0f m parcourus".format(Locale.ROOT,chosen.cuts.size,chosen.gaps,chosen.gapsFound,chosen.areaM2,chosen.gapsM2,chosen.driveM))
                else tr("Missed spots: none worth the battery, going home", "Oublis : aucun ne vaut la batterie, retour à la base"),
                mapOf("gaps" to gaps.size,"gapsM2" to gaps.sumOf { it.areaM2 },"budgetM" to budget,"battery" to battery,"passes" to plan?.cuts?.size,"reachable" to (ready?.first?.size ?: 0),
                    "areaM2" to plan?.areaM2,"driveM" to plan?.driveM,"enabled" to SmartFeatures.spotPickup,"cutting" to cutting,"measured" to (coverage!=null),"whole" to whole))
            if (next!=null) {
                finishCheckpoint(tr("Mowing finished: all edges covered", "Tonte terminée : toutes les arêtes parcourues"))
                taskHistory.historyEnd(tr("Mowing finished · ${next.preview.runs.size} missed spot pass(es) to mow", "Tonte terminée · ${next.preview.runs.size} passe(s) d'oublis à tondre"), completed = true)
                pickupNext=next
                return
            }
            val status=tr("Mowing finished · return to base · blades OFF", "Tonte terminée · retour à la base · lames OFF")
            // Stripes done: 100 % on the bar and in the record for the way home (the checkpoint stays for a resume).
            stripesFinished=true
            taskHistory.historyMowingDone()
            update { it.copy(robotRoute=it.robotRoute.copy(cutProgress=it.robotRoute.cutProgress?.let { 1.0 })) }
            routeStatus(RoutePhase.RETURNING,status)
            val home=withContext(Dispatchers.Default) { runCatching { RobotRoute.homeEdges(engine,routesNow,here,heading,returnLanes) }.getOrNull() }
            if (!home.isNullOrEmpty()) followStation(home,RoutePhase.RETURNING,status)
        }
        /** Return from [start] to the approach point once nothing is left to mow ([next]): the stripes are finished on the first progress. */
        suspend fun homeRoute(next: MissionCheckpoint, start: Point, heading: Double): Boolean {
            val plan=routePlan ?: return false
            val routesNow=missionRoutes; val escape=routePhysicalRoutes ?: physicalRoutes
            val path=withContext(Dispatchers.Default) { runCatching { RobotRoute.returning(engine,routesNow,start,heading,returnLanes) { s,h,t,th -> RobotRoute.departure(routesNow,escape,s,h,t,th) } }.getOrNull() }
            if (path.isNullOrEmpty()) return false
            routeEdges=path; routeOrigins=path.map { plan.mowingTo }
            routeCheckpoint=next.copy(updatedAt=Clock.now()).also { persistCheckpoint(it,force=true) }
            update { it.copy(robotRoute=it.robotRoute.withPlan(routeEdges)) }
            return true
        }
        var blockages=0
        /**
         * Blockage while mowing (wheels turning without moving, bypass impossible, repeated exits at the same place):
         * position memorised (difficulty and deferred portion), short straight back-off along the trail, then the
         * segment is deferred to the end of the mowing and the mowing goes on [SmartResume.CLEARANCE_M] further
         * ([SmartResume.deferBlocked]); blocked again during that retry, the segment is given up. Otherwise (station
         * route, no progress saved, too many blockages, no remainder far enough), the stop [reason] is kept.
         * Returns the resume edge.
         */
        suspend fun deferBlockage(reason: String, contact: Boolean = false, keep: (suspend (Point, Double) -> Int)? = null): Int {
            val checkpoint=routeCheckpoint
            if (stationActive || intent!=RouteIntent.FOLLOW || checkpoint==null || blockages>=SmartResume.MAX_BLOCKAGES) error(reason)
            routeStatus(RoutePhase.FOLLOWING,tr("$reason · stop, blades OFF", "$reason · arrêt, lames OFF"))
            bladesOff(contactLatch=contact)
            val live=freshState(contactLatch=contact)
            val position=Point(requireNotNull(live.x),requireNotNull(live.y))
            val heading=routeReckoning.heading(requireNotNull(live.heading))
            val deferral=SmartResume.deferBlocked(engine.edges,checkpoint,position) ?: error(reason)
            blockages++
            difficulties.recordDifficulty(DifficultyKind.BLOCKED,reason,position,null,heading)
            val physical=routePhysicalRoutes ?: missionRoutes
            val starts=DriftRecovery.starts(physical,position,heading,state.value.robotRoute.trail.takeLast(400)).filterNotNull()
            val backOff=starts.firstOrNull { it.distance(position)>=SmartResume.BACK_OFF_M } ?: starts.lastOrNull()
            if (contact && backOff==null) error(tr("$reason: back-off impossible", "$reason : recul impossible"))
            backOff?.let { target ->
                routeStatus(RoutePhase.FOLLOWING,tr("Blockage: straight back-off of %.0f cm · blades OFF", "Blocage : recul de %.0f cm en ligne droite · lames OFF").format(target.distance(position)*100))
                try { safetyTests.reverseStraight(position,target,heading,physical,heightMm,"ROUTE",recovering=!contact,afterContact=contact,degreesPerUnit=routeReckoning.degreesPerUnit) }
                catch (deviation: BackOffDeviation) { event("route_blockage_back_off",deviation.message ?: tr("Back-off deviation", "Écart au recul")) }
                catch (failure: IllegalStateException) {
                    // Beyond the task area during the back-off: deferral kept, the automatic resume drives it back inside.
                    if (contact || offMapTarget()==null) throw failure
                    routeCheckpoint=deferral.checkpoint.copy(updatedAt=Clock.now()).also { persistCheckpoint(it,force=true) }
                    error(tr("$reason: ${TransientResume.OUTSIDE_AREA}", "$reason : ${TransientResume.OUTSIDE_AREA_FR}"))
                }
            }
            if (contact) safetyTests.awaitCollisionLatchCleared("ROUTE",heightMm)
            val after=freshState()
            val start=Point(requireNotNull(after.x),requireNotNull(after.y))
            val startHeading=routeReckoning.heading(requireNotNull(after.heading))
            // Nothing left to mow (last retried segment given up): straight back to the base.
            suspend fun follow(checkpoint: MissionCheckpoint) = if (SmartResume.mowingDone(engine.edges,checkpoint)) homeRoute(checkpoint,start,startHeading)
                else replanMission(checkpoint,start,startHeading)
            var next=deferral.checkpoint; var abandoned=deferral.abandonedM
            if (!follow(next)) {
                // Deferred segment impossible to route around the obstacles found there: given up.
                val (fallback,dropped)=SmartResume.abandonNear(engine.edges,next,position)
                if (dropped<=0.0 || !follow(fallback)) {
                    // Deferral asked by the detour budget ([ObstacleBypass.detourRefusal]): never worse than before, the repair is kept.
                    keep?.let { return it(start,startHeading) }
                    error(reason)
                }
                next=fallback; abandoned+=dropped
            }
            event("route_blockage_deferred",tr("Blockage: segment deferred to the end of the mowing", "Blocage : segment reporté en fin de tonte"),mapOf("reason" to reason,
                "x" to position.x,"y" to position.y,"heading" to heading,"contact" to contact,"count" to blockages,"deferredM" to deferral.deferredM,
                "abandonedM" to abandoned,"targetX" to deferral.target.x,"targetY" to deferral.target.y,"backOffM" to backOff?.distance(position),
                "portions" to 1+next.deferred.size))
            routeStatus(RoutePhase.FOLLOWING,if (abandoned>0.0) tr("Blocked again at the same place: %.1f m given up, mowing goes on", "Bloqué de nouveau au même endroit : %.1f m abandonnés, la tonte continue").format(abandoned)
                else tr("Blockage: %.1f m deferred to the end of the mowing, mowing goes on", "Blocage : %.1f m reportés en fin de tonte, la tonte continue").format(deferral.deferredM))
            return 0
        }
        /**
         * Wheels turning without moving (soft ground, root, hidden object without bumper code): the place is
         * memorised as an estimated obstacle in front of the robot and bypassed like after a contact (back-off, tight
         * detour, blockage on the map); a bypass impossible defers the segment ([deferBlockage]).
         */
        fun stallEncounter(blocked: RouteBlocked): ObstacleEncounter {
            val live=state.value.telemetry
            val x=live.x ?: throw blocked; val y=live.y ?: throw blocked; val h=live.heading ?: throw blocked
            return ObstacleEncounter(blocked.index,RouteContact(0,x,y,routeReckoning.heading(h),Clock.now()),emptyList(),
                blocked.message ?: tr("Presumed blockage", "Blocage présumé"),blockage=true)
        }
        /**
         * Contact at the limit of the task area ([fr.luba.poc.simulation.EdgeContactKind.LIMIT]): the robot drifted
         * onto the border, nothing to avoid. No estimated obstacle, no bypass (the 8-bypass budget is untouched), no
         * photo, no teach proposal: straight back-off of at least 30 cm along the trail (collision lock accepted),
         * wait for the lock to clear, then the blades-OFF link of a trajectory exit back onto the same route
         * ([DriftRecovery.plan]). Returns the resume edge, or null when no back-off is possible or the resume link
         * exceeds [fr.luba.poc.simulation.EdgeContact.MAX_LINK_M] (obstacle path then, not counted).
         */
        suspend fun limitContact(encounter: ObstacleEncounter, contact: RouteContact, edge: EdgeContactClass,
                                 position: Point, heading: Double): Int? {
            EdgeContact.refusal(routeEdgeLimits.size)?.let { error(tr("${encounter.message}: $it", "${encounter.message} : $it")) }
            val physical=routePhysicalRoutes ?: missionRoutes
            val trail=state.value.robotRoute.trail.takeLast(400)
            val pathNow=routeEdges; val originsNow=routeOrigins; val routesNow=missionRoutes
            val plan=try { withContext(Dispatchers.Default) {
                DriftRecovery.plan(routesNow,physical,pathNow,originsNow,encounter.index.coerceIn(pathNow.indices),position,heading,trail,afterContact=true,
                    rolling=engine.preview.rollingLinks) } }
                catch (error: IllegalArgumentException) {
                    event("route_edge_contact_fallback",tr("Border contact: no back-off along the trail, handled as an obstacle", "Contact en bordure : pas de recul le long de la trace, traité comme un obstacle"),
                        mapOf("reason" to error.message,"x" to position.x,"y" to position.y,"heading" to heading))
                    return null
                }
            // Resume link too long (it would go around an obstacle or far along the route): obstacle path instead.
            EdgeContact.longLink(plan.rejoinMeters)?.let { reason ->
                event("route_edge_contact_fallback",tr("Border contact: $reason", "Contact en bordure : $reason"),
                    mapOf("reason" to reason,"rejoinM" to plan.rejoinMeters,"x" to position.x,"y" to position.y,"heading" to heading))
                return null
            }
            routeEdgeLimits += edge.bumper
            val coded = contact.code != CollisionLatch.VALUE.toInt()
            val contactAt = state.value.obstaclePhoto.request?.contactAt ?: contact.atMs
            // Nothing to photograph or to teach: the pending photo and the proposal of this contact are dropped.
            update { it.copy(obstaclePhoto=it.obstaclePhoto.copy(request=null,status=tr("Border contact: no photo", "Contact en bordure : pas de photo")),
                teach=it.teach.proposal?.takeIf { p -> p.estimated.distance(edge.bumper) < 2.0 }
                    ?.let { _ -> it.teach.copy(proposal=null,status=tr("Border contact: no obstacle proposal", "Contact en bordure : pas de proposition d'obstacle")) } ?: it.teach) }
            val note=if (coded) tr("Border contact (${contact.code})", "Contact en bordure (${contact.code})") else tr("Border contact (collision lock)", "Contact en bordure (verrou de collision)")
            difficulties.recordDifficulty(DifficultyKind.EDGE,note,position,contact.code.takeIf { coded },heading,edge.bumper,contactAt)
            taskHistory.taskEvent(TaskEventType.CONTACT,note,mapOf("kind" to edge.kind.code,"cause" to edge.cause))
            event("route_edge_contact",tr("Border contact: back-off, then the route resumes", "Contact en bordure de zone : recul puis reprise du trajet"),mapOf(
                "kind" to edge.kind.code,"code" to contact.code.takeIf { coded },"selfCheck" to state.value.telemetry.selfCheck,"sensors" to state.value.telemetry.sensorStatus,
                "x" to position.x,"y" to position.y,"heading" to heading,"borderDistM" to edge.borderDistM,"centerBorderDistM" to edge.centerBorderDistM,
                "driftM" to edge.driftM,"approachDeg" to edge.approachDegrees,"cause" to edge.cause,"backOffM" to plan.backOff?.distance(position),
                "rejoinM" to plan.rejoinMeters,"skippedCuttingM" to plan.skippedCuttingMeters,"count" to routeEdgeLimits.size,"sameSpot" to edge.sameSpot))
            routeStatus(RoutePhase.FOLLOWING,tr("Border contact: back-off, then the route resumes", "Contact en bordure de zone : recul puis reprise du trajet"))
            plan.backOff?.let { target ->
                try {
                    safetyTests.reverseStraight(position,target,heading,physical,heightMm,"ROUTE",recovering=true,afterContact=true,degreesPerUnit=routeReckoning.degreesPerUnit)
                } catch (deviation: BackOffDeviation) {
                    // Robot yawed while reversing (slip): brought back like after a trajectory exit.
                    safetyTests.awaitCollisionLatchCleared("ROUTE",heightMm)
                    throw RouteDrift(encounter.index.coerceIn(pathNow.indices),deviation.message ?: tr("Back-off deviation", "Écart au recul"))
                }
            }
            routeStatus(RoutePhase.FOLLOWING,tr("Border contact: waiting for the robot's protection to clear · blades OFF", "Contact en bordure : attente de la levée de la protection du robot · lames OFF"))
            safetyTests.awaitCollisionLatchCleared("ROUTE",heightMm)
            routeEdges=plan.edges; routeOrigins=plan.origins
            update { it.copy(robotRoute=it.robotRoute.withPlan(plan.edges)) }
            routeStatus(RoutePhase.FOLLOWING,tr("Resuming after the border contact · %.1f m link with blades OFF", "Reprise après le contact en bordure · raccord de %.1f m lames OFF").format(plan.rejoinMeters))
            return 0
        }
        suspend fun avoidObstacle(encounter: ObstacleEncounter): Int {
            val contact = encounter.contact
            routeContact = null
            routeStatus(RoutePhase.FOLLOWING,tr("${encounter.message} · stop, blades OFF", "${encounter.message} · arrêt, lames OFF"))
            // Collision lock published with the contact (10-15): without this tolerance, the stop confirmation
            // failed with "Protection robot active" before the back-off, which alone clears the lock.
            bladesOff(contactLatch=contact!=null)
            val live=freshState(contactLatch=contact!=null)
            val position=Point(requireNotNull(live.x),requireNotNull(live.y))
            val heading=contact?.heading ?: routeReckoning.heading(requireNotNull(live.heading))
            // Contact at the border ([EdgeContact]), from the stopped pose: limit (back-off and resume), object at the
            // edge (tighter estimate) or object. A lock without a code arrives here with the code 25.
            val edge = contact?.takeIf { !encounter.blockage }?.let { c ->
                val coded = c.code != CollisionLatch.VALUE.toInt()
                EdgeContact.classify(coded,if (coded) live.selfCheck else CollisionLatch.VALUE,live.sensorStatus,position,heading,
                    routeEdgeBorder,routeEdges,encounter.index,state.value.robotRoute.trail.takeLast(400),routeEdgeLimits.toList(),discovered.toList())
            }
            if (contact != null && edge?.kind == EdgeContactKind.LIMIT) limitContact(encounter,contact,edge,position,heading)?.let { return it }
            check(bypassCount < ObstacleBypass.MAX_BYPASSES) { tr("${encounter.message}: ${ObstacleBypass.MAX_BYPASSES} bypasses already done, stop maintained", "${encounter.message} : ${ObstacleBypass.MAX_BYPASSES} contournements déjà effectués, arrêt maintenu") }
            bypassCount++
            taskHistory.historyObstacle(encounter.message ?: "")
            var touched: LocalObstacle? = null
            if (contact != null) {
                // Stopped position (two stationary positions): more accurate than the contact report (1 Hz). Object at the
                // border: tighter planning margin ([ObstacleBypass.CONTACT_EDGE_MARGIN_M]).
                val obstacle=ObstacleBypass.contactObstacle("mission-${UUID.randomUUID()}",position,heading,Clock.now(),
                    marginM=edge?.let { EdgeContact.marginM(it.kind) } ?: ObstacleBypass.CONTACT_MARGIN_M)
                    .let { if (encounter.blockage) it.copy(label=tr("Blockage during the mission", "Blocage pendant la mission")) else it }
                touched = obstacle
                ObstacleBypass.contactFailure(discovered,obstacle,bypassCount-1)?.let { failure ->
                    // Object too large to bypass: avoided by the links, its segment deferred to the end of the mowing.
                    discovered += obstacle; plannedObstacles += obstacle.id
                    return deferBlockage(tr("${encounter.message}: $failure", "${encounter.message} : $failure"),contact=true)
                }
                discovered += obstacle; plannedObstacles += obstacle.id
                if (!encounter.blockage) update { it.copy(teach=it.teach.copy(proposal=TeachSafety.proposal(TeachContact(position.x,position.y,heading,contact.atMs),ObstacleKind.OTHER.defaultRadiusM))) }
            } else encounter.added.forEach { obstacle -> discovered += obstacle; plannedObstacles += obstacle.id }
            val zones=engine.map.shapes.filter { it.kind==ShapeKind.ZONE && it.id in engine.preview.zoneIds }.map { it.points }
            val trail=state.value.robotRoute.trail.takeLast(400)
            val pathNow=routeEdges; val originsNow=routeOrigins; val obstaclesNow=dockFitted(discovered.toList())
            val hardship=difficulties.difficultyCost()
            val repair=try { withContext(Dispatchers.Default) {
                ObstacleBypass.repair(engine.routes,physicalRoutes,pathNow,originsNow,encounter.index,position,heading,
                    obstaclesNow,zones,contact!=null,trail,hardship,engine.preview.rollingLinks) } }
                catch (error: IllegalArgumentException) {
                    touched?.let { difficulties.recordDifficulty(if (encounter.blockage) DifficultyKind.BLOCKED else DifficultyKind.CONTACT, tr("${encounter.message}: bypass impossible", "${encounter.message} : contournement impossible"), position,
                        contact?.code, heading, Point(it.x,it.y), state.value.obstaclePhoto.request?.contactAt ?: contact?.atMs) }
                    // Bypass impossible: the segment is deferred to the end of the mowing rather than stopping it.
                    return deferBlockage(tr("${encounter.message}: ${error.message}", "${encounter.message} : ${error.message}"),contact=contact!=null)
                }
            // Detour budget ([ObstacleBypass.detourRefusal]): a repair costing far more transit than the cutting it skips,
            // on a cutting edge, defers the segment to the end of the mowing instead; a transit contact keeps its repair
            // (deferring cannot shorten the way to its destination), and so does a station route or a mission without saved progress.
            val refusal=if (pathNow[encounter.index.coerceIn(pathNow.indices)].cutting) ObstacleBypass.detourRefusal(repair) else null
            if (refusal != null) {
                val checkpoint=routeCheckpoint
                val deferrable=!stationActive && intent==RouteIntent.FOLLOW && checkpoint!=null && blockages<SmartResume.MAX_BLOCKAGES &&
                    SmartResume.deferBlocked(engine.edges,checkpoint,position)!=null
                event("route_detour_refused",refusal,mapOf("bypassM" to repair.bypassMeters,"skippedCuttingM" to repair.skippedCuttingMeters,
                    "budgetM" to ObstacleBypass.detourBudgetM(repair.skippedCuttingMeters),"links" to repair.bypasses,"deferred" to deferrable,
                    "edgeKind" to edge?.kind?.code,"x" to position.x,"y" to position.y))
                if (deferrable) {
                    touched?.let { difficulties.recordDifficulty(if (encounter.blockage) DifficultyKind.BLOCKED else DifficultyKind.CONTACT, tr("${encounter.message}: $refusal", "${encounter.message} : $refusal"), position,
                        contact?.code, heading, Point(it.x,it.y), state.value.obstaclePhoto.request?.contactAt ?: contact?.atMs) }
                    return deferBlockage(tr("${encounter.message}: $refusal", "${encounter.message} : $refusal"),contact=contact!=null) { start, startHeading ->
                        // Deferral impossible after the back-off: the repair is computed again from here and kept.
                        val again=withContext(Dispatchers.Default) {
                            ObstacleBypass.repair(engine.routes,physicalRoutes,pathNow,originsNow,encounter.index,start,startHeading,obstaclesNow,zones,false,
                                state.value.robotRoute.trail.takeLast(400),hardship,engine.preview.rollingLinks) }
                        missionRoutes=again.routes; routePhysicalRoutes=again.physical
                        routeEdges=again.edges; routeOrigins=again.origins
                        update { it.copy(robotRoute=it.robotRoute.withPlan(again.edges)) }
                        event("route_detour_kept",tr("Deferral impossible: the long bypass is kept", "Report impossible : le long contournement est conservé"),mapOf("bypassM" to again.bypassMeters))
                        0
                    }
                }
            }
            // Object only the camera saw, and the repair gives up most of the mowing ([ObstacleBypass.abandonRefusal]):
            // stop with the progress kept rather than drive the leftover route (2026-12-11: back to the dock).
            if (contact == null && !encounter.blockage) ObstacleBypass.abandonRefusal(repair)?.let { refusal ->
                event("route_bypass_abandon_refused",refusal,mapOf("bypassM" to repair.bypassMeters,"skippedCuttingM" to repair.skippedCuttingMeters,
                    "x" to position.x,"y" to position.y))
                error("${encounter.message}: $refusal")
            }
            // Obstacle encountered: on the map (Encountered obstacles layer), linked to its photo by the contact time.
            touched?.let { difficulties.recordDifficulty(if (encounter.blockage) DifficultyKind.BLOCKED else DifficultyKind.CONTACT, encounter.message ?: tr("Bumper contact", "Contact pare-chocs"), position, contact?.code, heading,
                Point(it.x,it.y), state.value.obstaclePhoto.request?.contactAt ?: contact?.atMs,
                repair.detours.firstOrNull { d -> d.center.distance(Point(it.x,it.y)) < 1e-6 }) }
            missionRoutes=repair.routes; routePhysicalRoutes=repair.physical
            event("route_obstacle_bypass",tr("Remaining route repaired around the obstacle", "Trajet restant réparé autour de l'obstacle"),mapOf("reason" to encounter.message,
                "x" to position.x,"y" to position.y,"heading" to heading,"obstacles" to obstaclesNow.map { mapOf("x" to it.x,"y" to it.y,"radiusM" to it.radiusM,"marginM" to it.marginM) },
                "backOffM" to repair.backOff?.distance(position),"bypasses" to repair.bypasses,"bypassM" to repair.bypassMeters,
                "skippedCuttingM" to repair.skippedCuttingMeters,"edges" to repair.edges.size,"count" to bypassCount,
                "edgeKind" to edge?.kind?.code,"borderDistM" to edge?.borderDistM,"driftM" to edge?.driftM,"edgeCause" to edge?.cause,
                "detours" to repair.detours.map { d -> mapOf("x" to d.center.x,"y" to d.center.y,"side" to d.side,"radiusM" to d.radiusM,
                    "meters" to d.meters,"borderClearanceM" to d.borderClearanceM,"bladesOn" to d.bladesOn,"inner" to d.inner) }))
            repair.backOff?.let { target ->
                routeStatus(RoutePhase.FOLLOWING,tr("Straight back-off of %.0f cm · blades OFF", "Recul de %.0f cm en ligne droite · lames OFF").format(target.distance(position)*100))
                try {
                    safetyTests.reverseStraight(position,target,heading,requireNotNull(repair.physical),heightMm,"ROUTE",afterContact=contact!=null,
                        degreesPerUnit=routeReckoning.degreesPerUnit)
                } catch (deviation: BackOffDeviation) {
                    // Robot yawed while reversing (slip): the repaired route is kept and the robot is brought back
                    // like after a trajectory exit (back-off along its trail into the safe surface, then link).
                    routeEdges=repair.edges; routeOrigins=repair.origins
                    update { it.copy(robotRoute=it.robotRoute.withPlan(repair.edges)) }
                    if (contact != null) safetyTests.awaitCollisionLatchCleared("ROUTE",heightMm)
                    throw RouteDrift(0,deviation.message ?: tr("Back-off deviation", "Écart au recul"))
                }
                if (contact != null && !encounter.blockage) {
                    routeStatus(RoutePhase.FOLLOWING,tr("Obstacle photo · robot still, blades OFF", "Photo de l'obstacle · robot immobile, lames OFF"))
                    obstaclePhotos.holdForObstaclePhoto("ROUTE",heightMm)
                }
            }
            // Collision lock cleared by the robot once it has moved away from the object, before resuming the route.
            if (contact != null) {
                routeStatus(RoutePhase.FOLLOWING,tr("Contact: waiting for the robot's protection to clear · blades OFF", "Contact : attente de la levée de la protection du robot · lames OFF"))
                safetyTests.awaitCollisionLatchCleared("ROUTE",heightMm)
            }
            routeEdges=repair.edges; routeOrigins=repair.origins
            update { it.copy(robotRoute=it.robotRoute.withPlan(repair.edges)) }
            routeStatus(RoutePhase.FOLLOWING,tr("Obstacle bypassed${ObstacleBypass.sideLabel(repair.detours.firstOrNull())} · %d link(s), %.1f m of cutting left around it", "Obstacle contourné${ObstacleBypass.sideLabel(repair.detours.firstOrNull())} · %d raccord(s), %.1f m de coupe laissés autour").format(repair.bypasses,repair.skippedCuttingMeters))
            return 0
        }
        /**
         * Robot beyond its task area after a trajectory exit, sensors clear ([offMapTarget]): the route stops with a passing
         * fault ([TransientResume.OUTSIDE_AREA]), which the automatic resume drives back inside and resumes. An exit there
         * already in this mowing ([ExitMemory]) defers the stretch first ([SmartResume.deferBlocked]), so the resume does
         * not drive down the same pass over the edge again. Without a way back inside, [cause] (or a protection failure).
         */
        fun leftArea(reason: String?,index: Int,live: Telemetry,cause: Throwable?=null): Nothing {
            val target=offMapTarget() ?: throw (cause ?: IllegalStateException(tr("Robot protection active", "Protection robot active")))
            event("route_exit_outside_area",tr("Robot outside its task area after a trajectory exit: driven back inside, then the mowing resumes", "Robot hors de sa zone de travail après une sortie de trajectoire : ramené à l'intérieur, puis reprise de la tonte"),
                mapOf("reason" to reason,"edge" to index,"x" to live.x,"y" to live.y,"heading" to live.heading,"targetX" to target.x,"targetY" to target.y,"cause" to cause?.message))
            val checkpoint=routeCheckpoint
            val spot=live.x?.let { x -> live.y?.let { y -> Point(x,y) } }
            if (checkpoint!=null && spot!=null && !stationActive && intent==RouteIntent.FOLLOW && exitMemory.record(checkpoint.startedAt,spot)) {
                runCatching { SmartResume.deferBlocked(engine.edges,checkpoint,spot) }.getOrNull()?.let { deferral ->
                    routeCheckpoint=deferral.checkpoint.copy(updatedAt=Clock.now()).also { persistCheckpoint(it,force=true) }
                    difficulties.recordDifficulty(DifficultyKind.BLOCKED,reason ?: TransientResume.OUTSIDE_AREA,spot,null,live.heading)
                    event("route_exit_deferred",tr("Left the area again at the same place: stretch deferred to the end of the mowing", "Sortie de zone de nouveau au même endroit : tronçon reporté en fin de tonte"),
                        mapOf("x" to spot.x,"y" to spot.y,"deferredM" to deferral.deferredM,"abandonedM" to deferral.abandonedM,
                            "targetX" to deferral.target.x,"targetY" to deferral.target.y))
                }
            }
            error(tr("$reason: ${TransientResume.OUTSIDE_AREA}", "$reason : ${TransientResume.OUTSIDE_AREA_FR}"))
        }
        var driftRecoveries=0
        var lastDrift: Point?=null
        var driftStreak=0
        /**
         * Leaving the trajectory (route deviation, footprint outside the safe corridor): STOP and blades OFF confirmed,
         * straight back-off along the trail until the chassis is back within the safe surface, then a blades-OFF link
         * to the route ([DriftRecovery]). Returns the resume edge.
         */
        suspend fun recoverDrift(drift: RouteDrift, protection: Boolean = false, onLine: Boolean = false): Int {
            routeStatus(RoutePhase.FOLLOWING,tr("${drift.message} · stop, blades OFF", "${drift.message} · arrêt, lames OFF"))
            // 2026-12-10, 20:30 and 20:33: the gateway stopped a leg with the chassis over the edge, and a second later
            // the robot raised 25 (outside the task area); the stop confirmation failed with "Robot protection active"
            // and the mowing ended, though Resume then drove the robot back inside at once ([driveBackInside]). User:
            // why can't that happen before there is a hard failure? The lock is accepted through the stop; standing
            // beyond the task area ([offMapTarget]), the route stops with a passing fault ([TransientResume.OUTSIDE_AREA]),
            // which the automatic resume drives back inside and resumes like Resume.
            bladesOff(contactLatch=true)
            val live=freshState(contactLatch=true)
            if (CollisionLatch.latched(live.selfCheck)) leftArea(drift.message,drift.index,live)
            val position=Point(requireNotNull(live.x),requireNotNull(live.y))
            val heading=routeReckoning.heading(requireNotNull(live.heading))
            // An earlier exit of this mowing left the area here (before an automatic resume): the same pass again
            // would only drive it over the edge again; the stretch is deferred to the end of the mowing.
            if (!protection && !stationActive && routeCheckpoint?.let { exitMemory.repeated(it.startedAt,position) } == true) {
                event("route_exit_repeated",tr("Trajectory exit where an earlier one left the area: stretch deferred", "Sortie de trajectoire là où une précédente a quitté la zone : tronçon reporté"),
                    mapOf("reason" to drift.message,"edge" to drift.index,"x" to position.x,"y" to position.y))
                return deferBlockage(tr("${drift.message}: exit again where the robot left its area", "${drift.message} : nouvelle sortie là où le robot a quitté sa zone"))
            }
            // Pause on protection: no trajectory exit at the same spot, no skipped cutting.
            if (!protection) {
                driftStreak=if (lastDrift?.let { it.distance(position) < DriftRecovery.SAME_SPOT_M } == true) driftStreak+1 else 0
                lastDrift=position
                DriftRecovery.refusal(driftRecoveries,driftStreak)?.let { refusal ->
                    // Same tricky passage again and again: deferred to the end of the mowing ([SmartResume]).
                    if (driftStreak>=DriftRecovery.MAX_SAME_SPOT && !stationActive && routeCheckpoint!=null) {
                        driftStreak=0; lastDrift=null
                        return deferBlockage(tr("${drift.message}: $refusal", "${drift.message} : $refusal"))
                    }
                    error(tr("${drift.message}: $refusal", "${drift.message} : $refusal"))
                }
                driftRecoveries++
            }
            val physical=routePhysicalRoutes ?: missionRoutes
            val trail=state.value.robotRoute.trail.takeLast(400)
            val pathNow=routeEdges; val originsNow=routeOrigins; val routesNow=missionRoutes
            val plan=try { withContext(Dispatchers.Default) {
                DriftRecovery.plan(routesNow,physical,pathNow,originsNow,drift.index.coerceIn(pathNow.indices),position,heading,trail,
                    skipM=if (protection) 0.0 else driftStreak*DriftRecovery.SAME_SPOT_M,
                    obstacles=dockFitted(state.value.obstacles+presumedObstacles+discovered).map { Point(it.x,it.y) },
                    rolling=engine.preview.rollingLinks,backOffFirst=!onLine && RobotEnvelope.active==RobotEnvelope.YUKA_MINI) } }
                catch (error: IllegalArgumentException) {
                    // No room to turn where it stands, nose towards the edge: straight back first, then the same recovery.
                    val (escape, escapePhysical) = edgeEscape(engine,physical,position,heading,routesNow)
                        ?: throw IllegalStateException(tr("${drift.message}: ${error.message}", "${drift.message} : ${error.message}"))
                    event("route_reverse_escape",tr("No room to turn: straight back-off before rejoining the route", "Pas de place pour tourner : recul en ligne droite avant de rejoindre le trajet"),
                        mapOf("reason" to error.message,"x" to position.x,"y" to position.y,"heading" to heading,"toX" to escape.x,"toY" to escape.y,"meters" to escape.distance(position)))
                    routeStatus(RoutePhase.FOLLOWING,tr("No room to turn: back-off of %.0f cm · blades OFF", "Pas de place pour tourner : recul de %.0f cm · lames OFF").format(escape.distance(position)*100))
                    safetyTests.reverseStraight(position,escape,heading,escapePhysical,heightMm,"ROUTE",recovering=true,degreesPerUnit=routeReckoning.degreesPerUnit)
                    try { withContext(Dispatchers.Default) {
                        DriftRecovery.plan(routesNow,physical,pathNow,originsNow,drift.index.coerceIn(pathNow.indices),escape,heading,trail,
                            skipM=if (protection) 0.0 else driftStreak*DriftRecovery.SAME_SPOT_M,
                            obstacles=dockFitted(state.value.obstacles+presumedObstacles+discovered).map { Point(it.x,it.y) },
                            rolling=engine.preview.rollingLinks,backOffFirst=!onLine && RobotEnvelope.active==RobotEnvelope.YUKA_MINI) } }
                    catch (again: IllegalArgumentException) { throw IllegalStateException(tr("${drift.message}: ${again.message}", "${drift.message} : ${again.message}")) }
                }
            event("route_drift_recovery",tr("Trajectory exit recovered: back-off then link to the route", "Sortie de trajectoire rattrapée : recul puis raccord au trajet"),mapOf("reason" to drift.message,
                "edge" to drift.index,"x" to position.x,"y" to position.y,"heading" to heading,"count" to driftRecoveries,"streak" to driftStreak,
                "backOffM" to plan.backOff?.distance(position),"rejoinM" to plan.rejoinMeters,"skippedCuttingM" to plan.skippedCuttingMeters,
                "edges" to plan.edges.size))
            plan.backOff?.let { target ->
                routeStatus(RoutePhase.FOLLOWING,tr("Back-off of %.0f cm towards the safe surface · blades OFF", "Recul de %.0f cm vers la surface sûre · lames OFF").format(target.distance(position)*100))
                try { safetyTests.reverseStraight(position,target,heading,physical,heightMm,"ROUTE",recovering=true,degreesPerUnit=routeReckoning.degreesPerUnit) }
                catch (spin: BackOffBlocked) {
                    // Wheels spinning in reverse (sand): forward, turning into the area, then the recovery planned again
                    // from where the robot ends up, without counting it as one more trajectory exit. Never with another
                    // back-off first (onLine): reversing has just failed on this ground. Chassis already on the safe
                    // surface (2027-01-01, slid off its line down a slope): straight on to the link.
                    val stood=freshState(contactLatch=true)
                    if (physical.footprintSafe(RobotPose(Point(requireNotNull(stood.x),requireNotNull(stood.y)),routeReckoning.heading(requireNotNull(stood.heading))))) {
                        event("route_back_off_given_up",tr("Back-off getting no further: going forward to the route", "Recul sans progression : rejoint le trajet en avant"),
                            mapOf("reason" to spin.message,"x" to stood.x,"y" to stood.y,"heading" to stood.heading))
                        return recoverDrift(drift,protection=true,onLine=true)
                    }
                    val inside=PointPlanner.wellInside(state.value.robotMap,position) ?: throw spin
                    routeStatus(RoutePhase.FOLLOWING,tr("Back-off spinning: forward escape into the area · blades OFF", "Recul patinant : dégagement en avant vers la zone · lames OFF"))
                    if (!safetyTests.forwardEscape(inside,physical,heightMm,"ROUTE",routeReckoning.degreesPerUnit)) throw spin
                    return recoverDrift(drift,protection=true,onLine=true)
                }
                catch (failure: IllegalStateException) {
                    // 2026-12-12: the robot raised 25 (outside its task area) during the back-off, after the stop; the
                    // mowing ended with a critical alert. Beyond the area with sensors clear: same passing fault as above.
                    leftArea(drift.message,drift.index,runCatching { freshState(contactLatch=true) }.getOrElse { throw failure },failure)
                }
            }
            routeEdges=plan.edges; routeOrigins=plan.origins
            update { it.copy(robotRoute=it.robotRoute.withPlan(plan.edges)) }
            routeStatus(RoutePhase.FOLLOWING,if (routeEdges.takeWhile { it.escape || !it.cutting }.any { it.bladesOn && cutting })
                tr("Resuming after trajectory exit · %.1f m link, mowing inside the zone", "Reprise après sortie de trajectoire · raccord de %.1f m, tonte dans la zone").format(plan.rejoinMeters)
                else tr("Resuming after trajectory exit · %.1f m link with blades OFF", "Reprise après sortie de trajectoire · raccord de %.1f m lames OFF").format(plan.rejoinMeters))
            return 0
        }
        var protectionPauses=0
        /**
         * Transient protection cleared by the robot ([ProtectionPause]): STOP and blades OFF, wait for the protection
         * to clear (stable for [ProtectionPause.STABLE_MS], at most [ProtectionPause.WAIT_MS]), then the same resume
         * as after a trajectory exit, without skipped cutting. Returns the resume edge.
         */
        suspend fun pauseForProtection(pause: RouteProtection): Int {
            // Collision lock (25) without a contact code: the robot is against an object and will not clear its
            // protection by itself (10-15, 17:36: 30 s wait then mowing stopped). Same handling as a contact: back-off,
            // wait for the lock to clear, estimated obstacle and bypass. At the limit of the task area (beyond the zones
            // or less than 35 cm inside, sensors clear), a border contact instead: back-off and resume ([EdgeContact]).
            val latched=state.value.telemetry
            // 25 without a contact code at a no-go zone (2026-10-25, 15:33: rear of the chassis inside it after a
            // pivot): the robot left its task area, nothing was hit. No estimated obstacle, no back-off into the
            // no-go: stop, the joystick takes it out ([edgeLatchIgnored]), then resume. Elsewhere, unchanged.
            if (OffMapLatch.ignored(latched.selfCheck,host.guardSensors(latched.sensorStatus),
                    PointPlanner.atExclusion(state.value.robotMap,latched.x?.let { x -> latched.y?.let { y -> Point(x,y) } }))) {
                event("route_exclusion_latch",tr("Self-check 25 at a no-go zone without a contact code: stop without an obstacle", "Self-check 25 contre une zone interdite sans code de contact : arrêt sans obstacle"),
                    mapOf("edge" to pause.index,"x" to latched.x,"y" to latched.y,"heading" to latched.heading))
                error(tr("Robot outside its task area (self-check 25) against a no-go zone: take it out with the joystick, blades stopped, then resume",
                    "Robot hors de sa zone de travail (self-check 25) contre une zone interdite : le sortir au joystick, lames arrêtées, puis reprendre"))
            }
            // 25 without a contact code, bumper and lift clear: the robot left its task area, nothing was hit. Recovered as
            // a trajectory exit (back inside, then back onto the route), never as a contact.
            // 2026-12-20: taken for a border contact, then "handled as an obstacle" when the way back was over 2 m: an
            // obstacle presumed there and the rest of the route repaired round it, skipping parts of the areas.
            // 2026-12-24: twice on a transit to the front, inside the mapped zones but at their edge (17:37:40, 17:38:18),
            // the robot reported 25 "outside the task area" with the sensors clear and no contact code within the grace:
            // each was handled as a contact, so a contact and a blockage were recorded where nothing was. The mapped
            // zones' outline is not the robot's task area, so where it stands no longer decides it.
            if (CollisionLatch.latched(latched.selfCheck) && latched.x!=null && latched.y!=null &&
                    OffMapLatch.offPath(latched.selfCheck,host.guardSensors(latched.sensorStatus))) {
                event("route_offmap_drift",tr("Self-check 25 without a contact, sensors clear: off the path, recovered without an obstacle",
                    "Self-check 25 sans contact, capteurs libres : hors du trajet, reprise sans obstacle"),
                    mapOf("edge" to pause.index,"x" to latched.x,"y" to latched.y,"heading" to latched.heading,
                        "beyondMapped" to PointPlanner.beyondMapped(state.value.robotMap,Point(requireNotNull(latched.x),requireNotNull(latched.y)))))
                return recoverDrift(RouteDrift(pause.index,tr("Robot off its path beyond the mapped zones (self-check 25)", "Robot hors de son trajet au-delà des zones cartographiées (self-check 25)")),protection=true)
            }
            if (CollisionLatch.latched(latched.selfCheck) && latched.x!=null && latched.y!=null && latched.heading!=null) {
                val heading=routeReckoning.heading(requireNotNull(latched.heading))
                // At the limit of the task area, [avoidObstacle] classifies it as a border contact ([EdgeContact]):
                // back-off and resume, logged as route_edge_contact.
                if (!OffMapLatch.ignored(latched.selfCheck,latched.sensorStatus,
                        PointPlanner.beyondMapped(state.value.robotMap,Point(requireNotNull(latched.x),requireNotNull(latched.y)))))
                    event("route_latch_contact",tr("Collision lock without a contact code: handled as a contact", "Verrou de collision sans code de contact : traité comme un contact"),
                        mapOf("edge" to pause.index,"x" to latched.x,"y" to latched.y,"heading" to heading))
                return try { avoidObstacle(ObstacleEncounter(pause.index,RouteContact(CollisionLatch.VALUE.toInt(),requireNotNull(latched.x),
                    requireNotNull(latched.y),heading,Clock.now()),emptyList(),tr("Contact (collision lock)", "Contact (verrou de collision)"))) }
                    catch (drift: RouteDrift) { recoverDrift(drift) }
            }
            ProtectionPause.refusal(protectionPauses)?.let { error(tr("${pause.message}: $it", "${pause.message} : $it")) }
            protectionPauses++
            host.purgeQueuedCommands(); host.send(commands.stop(),"ROUTE_PROTECTION_STOP")
            routeStatus(RoutePhase.FOLLOWING,tr("${pause.message} · paused, blades OFF, resuming as soon as the robot clears its protection", "${pause.message} · pause, lames OFF, reprise dès que le robot lève sa protection"))
            val began=SystemClock.elapsedRealtime()
            event("route_protection_pause",tr("Robot protection during mowing: waiting for it to clear", "Protection du robot pendant la tonte : attente de sa levée"),mapOf("reason" to pause.message,
                "edge" to pause.index,"count" to protectionPauses,"waitMs" to ProtectionPause.waitMs(state.value.telemetry.selfCheck),
                "selfCheckName" to SelfCheck.name(state.value.telemetry.selfCheck)))
            val wait=ProtectionPause.Wait(began)
            try {
                while (true) {
                    check(state.value.ready && !closing && log.healthy) { tr("BLE interrupted during the pause", "BLE interrompu pendant la pause") }
                    val now=SystemClock.elapsedRealtime()
                    check(now-devicePrevious in 0..2000) { tr("Robot state stale during the pause", "État robot périmé pendant la pause") }
                    val live=state.value.telemetry
                    if (wait.update(now,live.robotState,live.selfCheck)) break
                    delay(200.milliseconds)
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: IllegalStateException) { throw IllegalStateException(tr("${pause.message}: ${error.message}", "${pause.message} : ${error.message}")) }
            event("route_protection_cleared",tr("Protection cleared by the robot: mowing resumes", "Protection levée par le robot : reprise de la tonte"),mapOf("reason" to pause.message,
                "waitedMs" to SystemClock.elapsedRealtime()-began,"count" to protectionPauses))
            return recoverDrift(RouteDrift(pause.index,pause.message ?: tr("Protection cleared", "Protection levée")),protection=true)
        }
        /** Robot stopped and the mowing waiting before it resumes ([routeSettling]). */
        suspend fun settle(wait: suspend () -> Unit) { routeSettling=true; try { wait() } finally { routeSettling=false } }
        val lostLegRecoveries=RecoveryStreak(MAX_LOST_LEG_RECOVERIES)
        val linkStallRecoveries=RecoveryStreak(LinkStall.MAX_RESUMES)
        var cameraPauses=0
        /** Lost-image pauses in a row without [CameraStop.STALE_PROGRESS_M] of driving between them, and where the last was. */
        var staleStreak=0
        var staleAt: Point?=null
        /**
         * Tracking lost by the gateway ([RouteLegLost]): start order lost in a Wi-Fi outage (return at the low
         * threshold on 10-15, 16:15:10) or gateway restarted; robot stopped by it. Same resume as after a trajectory
         * exit, from the real pose and without skipped cutting. Returns the resume edge.
         */
        suspend fun recoverLostLeg(lost: RouteLegLost): Int {
            val here = state.value.telemetry.let { t -> t.x?.let { x -> t.y?.let { y -> Point(x, y) } } }
            if (lost.camera) {
                // Lost image ([CameraStop.staleWaitMs]): its own budget, longer waits while it stays lost, given up only after
                // [CameraStop.MAX_STALE_STREAK] in a row without progress. User 2026-12-07: wait longer or retry more
                // on a lost image before failing.
                val settleMs = if (lost.stale) {
                    staleStreak = if (here != null && staleAt?.let { here.distance(it) >= CameraStop.STALE_PROGRESS_M } != false) 1 else staleStreak + 1
                    staleAt = here
                    check(staleStreak <= CameraStop.MAX_STALE_STREAK) { tr("${lost.message}: no camera image after ${CameraStop.MAX_STALE_STREAK} waits in a row", "${lost.message} : pas d'image caméra après ${CameraStop.MAX_STALE_STREAK} attentes de suite") }
                    CameraStop.staleWaitMs(staleStreak)
                } else {
                    check(cameraPauses < CameraStop.MAX_PAUSES) { tr("${lost.message}: ${CameraStop.MAX_PAUSES} camera pauses already done", "${lost.message} : ${CameraStop.MAX_PAUSES} pauses caméra déjà faites") }
                    cameraPauses++
                    lost.settleMs
                }
                event("route_camera_pause",tr("Stopped by the gateway camera: resuming from the robot's real position", "Arrêt par la caméra de la passerelle : reprise depuis la position réelle du robot"),
                    mapOf("edge" to lost.index,"count" to cameraPauses,"staleStreak" to staleStreak,"stale" to lost.stale,"reason" to lost.message,"settleMs" to settleMs))
                routeStatus(RoutePhase.FOLLOWING,if (lost.stale) tr("Camera image lost: paused, resuming in ${settleMs / 1000} s", "Image caméra perdue : en pause, reprise dans ${settleMs / 1000} s")
                    else tr("${lost.message} · resuming in ${settleMs / 1000} s", "${lost.message} · reprise dans ${settleMs / 1000} s"))
                settle { delay(settleMs.milliseconds) }
            } else if (lost.stall) {
                check(linkStallRecoveries.next(here)) { tr("${lost.message}: ${LinkStall.MAX_RESUMES} resumes in a row without progress, link too unstable", "${lost.message} : ${LinkStall.MAX_RESUMES} reprises de suite sans progresser, liaison trop instable") }
                event("route_link_stall_recovery",tr("Gateway Bluetooth congested, robot stopped: resuming from the robot's real position", "Bluetooth de la passerelle saturé, robot arrêté : reprise depuis la position réelle du robot"),
                    mapOf("edge" to lost.index,"count" to linkStallRecoveries.count,"reason" to lost.message,"settleMs" to LinkStall.SETTLE_MS))
                routeStatus(RoutePhase.FOLLOWING,tr("${lost.message} · robot stopped, resuming in ${LinkStall.SETTLE_MS / 1000} s", "${lost.message} · robot arrêté, reprise dans ${LinkStall.SETTLE_MS / 1000} s"))
                // The gateway's write queue drains first: resuming at once would hit the same congestion.
                settle { delay(LinkStall.SETTLE_MS.milliseconds) }
            } else {
                check(lostLegRecoveries.next(here)) { tr("${lost.message}: $MAX_LOST_LEG_RECOVERIES resumes in a row without progress, link too unstable", "${lost.message} : $MAX_LOST_LEG_RECOVERIES reprises de suite sans progresser, liaison trop instable") }
                event("route_lost_leg_recovery",tr("Tracking lost by the gateway: resuming from the robot's real position", "Suivi perdu par la passerelle : reprise depuis la position réelle du robot"),
                    mapOf("edge" to lost.index,"count" to lostLegRecoveries.count))
            }
            // Robot reports resumed after reconnection: waited for (10 s at most) before the confirmed stop and the link.
            val deadline=SystemClock.elapsedRealtime()+10_000
            settle {
                while (gatewayOutageSince!=0L || runCatching { freshState() }.isFailure) {
                    if (SystemClock.elapsedRealtime()>=deadline) break
                    delay(300.milliseconds)
                }
            }
            // Camera pause (lost image or object ahead): the robot stopped on its line, so no caster back-off before the link
            // (2026-12-11: a 30 cm back-off after every lost image).
            return recoverDrift(RouteDrift(lost.index,lost.message ?: tr("Tracking lost by the gateway", "Suivi perdu par la passerelle")),protection=true,onLine=lost.camera)
        }
        /**
         * Station route (return to base at the low threshold, resume towards the interrupted point after the high
         * threshold) followed with the same recoveries as mowing: bypass after a contact, recovery from a trajectory exit,
         * pause on protection, tracking lost by the gateway. Before, the slightest incident stopped the mission far from
         * the base. The mowing route, its progress and its drawing are restored afterwards.
         */
        suspend fun followStation(path: List<SimEdge>, phase: RoutePhase, status: String, lastArrivalM: Double? = null) {
            val missionEdges=routeEdges; val missionOrigins=routeOrigins
            val shownPlan=state.value.robotRoute.let { it.count to it.planned }
            routeEdges=path; routeOrigins=null
            val stationBefore=stationActive
            stationActive=true
            try {
                var at=0
                while (at<routeEdges.size) {
                    routeStatus(phase,status)
                    at=try { followAll(routeEdges,at,lastArrivalM=lastArrivalM) }
                        catch (encounter: ObstacleEncounter) { try { avoidObstacle(encounter) } catch (drift: RouteDrift) { recoverDrift(drift) } }
                        catch (drift: RouteDrift) { recoverDrift(drift) }
                        catch (pause: RouteProtection) { pauseForProtection(pause) }
                        catch (lost: RouteLegLost) { recoverLostLeg(lost) }
                        catch (refused: RouteTurnRefused) { recoverTurnRefusal(refused) }
                        catch (blocked: RouteBlocked) { try { avoidObstacle(stallEncounter(blocked)) } catch (drift: RouteDrift) { recoverDrift(drift) } }
                }
            } finally {
                stationActive=stationBefore
                routeEdges=missionEdges; routeOrigins=missionOrigins
                update { it.copy(robotRoute=it.robotRoute.copy(count=shownPlan.first,planned=shownPlan.second)) }
            }
        }
        suspend fun run() {
            // Contacts at the limit of the task area ([EdgeContact]): drawn border, count and bumper points of the mission.
            routeEdgeBorder = EdgeContact.border(engine.map)
            routeEdgeLimits.clear()
            routeContact = null
            if (initiallyDocked) {
                // Nothing to send ahead for "Leave the station" (no edges): heightSegment requires one (2026-12-03 22:14,
                // the exit through the gateway failed at once with "Failed requirement.").
                if (host.autonomousLegsAvailable() && routeEdges.isNotEmpty()) legs.prefetch(host.viewModelScope, listOf(RobotRoute.heightSegment(routeEdges, 0, heightMm, cutting)), listOf(missionRoutes.guardSurface, (routePhysicalRoutes ?: missionRoutes).guardSurface))
                bladesOff()
                // Leave the base for any route started while charging (mowing, survey, painted-zone or border debug mowing):
                // immediately if the battery is enough, after recharging otherwise.
                val battery=state.value.telemetry.battery
                val waitForCharge=intent==RouteIntent.FOLLOW && !recharge.departureAllowed(battery)
                event("route_dock_departure",if (waitForCharge) tr("Battery insufficient: recharge before leaving the base", "Batterie insuffisante : recharge avant la sortie de base") else tr("Leaving the base without waiting for the recharge", "Sortie de base sans attendre la recharge"),
                    mapOf("battery" to battery,"returnPercent" to recharge.low,"resumePercent" to recharge.high,"intent" to intent.name))
                rechargeCycle=intent==RouteIntent.FOLLOW
                chargeAndDepart(waitForCharge=waitForCharge,restNeed=if (waitForCharge) restNeed(0,engine.base.distance(engine.baseApproach)) else null)
                rechargeCycle=false
            }
            if (offContactExit) {
                bladesOff()
                event("route_dock_departure",tr("On the base without charging contact: straight exit before the route", "Sur la base sans contact de charge : sortie rectiligne avant le trajet"),
                    mapOf("battery" to state.value.telemetry.battery,"intent" to intent.name,"chargeState" to state.value.telemetry.chargeState))
                leaveDockStraight()
            }
            if(intent==RouteIntent.LEAVE_BASE) {
                routeStatus(RoutePhase.COMPLETE,tr("Base exit confirmed · blades OFF", "Sortie de base confirmée · lames OFF"))
                host.requestStop(false,tr("Base exit finished", "Sortie de base terminée"),intentional=true)
                return
            }
            var index=0
            while(index<routeEdges.size) {
                routeStatus(RoutePhase.FOLLOWING,tr("BLE tracking · ${index+1}/${routeEdges.size}", "Suivi BLE · ${index+1}/${routeEdges.size}"))
                val reached=try { followAll(routeEdges,index,shown=true,watchBattery=intent==RouteIntent.FOLLOW) }
                    catch (encounter: ObstacleEncounter) { index=try { avoidObstacle(encounter) } catch (drift: RouteDrift) { recoverDrift(drift) }; continue }
                    catch (drift: RouteDrift) { index=recoverDrift(drift); continue }
                    catch (pause: RouteProtection) { index=pauseForProtection(pause); continue }
                    catch (lost: RouteLegLost) { index=recoverLostLeg(lost); continue }
                    catch (refused: RouteTurnRefused) { index=recoverTurnRefusal(refused); continue }
                    catch (blocked: RouteBlocked) { index=try { avoidObstacle(stallEncounter(blocked)) } catch (drift: RouteDrift) { recoverDrift(drift) }; continue }
                gentleStartNext=false
                if (reached>=routeEdges.size) {
                    index=reached
                } else {
                    index=reached
                    if (workWindowEnding) {
                        // End of the working hours: return with blades OFF along the same route as for recharging, docking, end of
                        // mission (progress kept: the mowing resumes from the interrupted point).
                        bladesOff()
                        val live=freshState()
                        val saved=Point(requireNotNull(live.x),requireNotNull(live.y))
                        val windowStatus=alerts.stopReturnStatus()
                        routeStatus(RoutePhase.RETURNING,windowStatus)
                        val paths=withContext(Dispatchers.Default) { RobotRoute.rechargePaths(engine,saved,requireNotNull(live.heading),missionRoutes,returnLanes) }
                        if (paths.returning.isNotEmpty()) followStation(paths.returning,RoutePhase.RETURNING,windowStatus)
                        dock()
                        throw WorkWindowEnded()
                    }
                    // Low threshold: finish without recharging if the remainder allows it ([FinishPolicy]); cutting resumes at once at the same point.
                    val battery=state.value.telemetry.battery
                    // Return reserve: stopped above the low threshold because the return cost plus the reserve was reached.
                    val reserveReturn=lowWatch==recharge.low && battery!=null && battery>recharge.low
                    val trigger=if (reserveReturn) tr("Return reserve ($reserveWatch %)", "Réserve de retour ($reserveWatch %)") else tr("Low threshold ${recharge.low} %", "Seuil bas ${recharge.low} %")
                    if (reserveReturn) event("route_return_reserve",tr("Battery near the return cost plus the reserve: return decision above the low threshold", "Batterie proche du coût du retour plus la réserve : décision de retour au-dessus du seuil bas"),
                        mapOf("battery" to battery,"watchPercent" to reserveWatch,"reservePercent" to returnReserve,"lowPercent" to recharge.low,"detour" to returnDetour,"edge" to index))
                    val need=if (lowWatch==recharge.low) restNeed(index,0.0) else null
                    if (battery!=null && need!=null && FinishPolicy.finishWithoutRecharge(battery.toDouble(),need)) {
                        lowWatch=FinishPolicy.ARRIVAL_FLOOR_PERCENT
                        update { it.copy(robotRoute=it.robotRoute.copy(lowWatch=lowWatch)) }
                        event("route_finish_below_low",tr("Low threshold: battery sufficient to finish the mowing then return", "Seuil bas : batterie suffisante pour finir la tonte puis rentrer"),
                            mapOf("battery" to battery,"neededPercent" to need,"edge" to index,"floorPercent" to lowWatch))
                        routeStatus(RoutePhase.FOLLOWING,tr("Low threshold ${recharge.low} %%: battery sufficient to finish (≈ %.0f %% needed) · emergency return at %d %%", "Seuil bas ${recharge.low} %% : batterie suffisante pour finir (≈ %.0f %% nécessaires) · retour d'urgence à %d %%").format(need,lowWatch))
                        continue
                    }
                    if (need!=null) event("route_finish_refused",tr("Low threshold: battery insufficient to finish, returning to recharge", "Seuil bas : batterie insuffisante pour finir, retour en recharge"),
                        mapOf("battery" to battery,"neededPercent" to need,"edge" to index))
                    lowWatch=recharge.low
                    update { it.copy(robotRoute=it.robotRoute.copy(lowWatch=null)) }
                    bladesOff()
                    val live=freshState()
                    val saved=Point(requireNotNull(live.x),requireNotNull(live.y))
                    val savedHeading=requireNotNull(live.heading)
                    routeStatus(RoutePhase.RETURNING,tr("$trigger · BLE return · blades OFF", "$trigger · retour BLE · lames OFF"))
                    rechargeCycle=true
                    update { it.copy(robotRoute=it.robotRoute.copy(rechargeCycles=it.robotRoute.rechargeCycles+1)) }
                    routeCheckpoint?.let { checkpoint -> routeCheckpoint = checkpoint.copy(rechargeCycles = checkpoint.rechargeCycles + 1).also { persistCheckpoint(it, force = true) } }
                    val paths=withContext(Dispatchers.Default) { RobotRoute.rechargePaths(engine,saved,savedHeading,missionRoutes,returnLanes) }
                    if (paths.returning.isNotEmpty()) followStation(paths.returning,RoutePhase.RETURNING,tr("$trigger · BLE return · blades OFF", "$trigger · retour BLE · lames OFF"))
                    dock()
                    // Remainder from the base: exit, link to the interrupted point, remaining mowing and final return.
                    chargeAndDepart(restNeed=restNeed(index,paths.resuming.sumOf { it.meters }+engine.base.distance(engine.baseApproach)))
                    rechargeCycle=false
                    // Docking, charging and leaving the base happen outside tracking: the pose estimate from before the return
                    // (last position, setpoints, fused heading) no longer holds. When kept, it took the base → exit point route
                    // for a straight line under the old setpoint and "confirmed" a heading 150° off (end-to-end bench):
                    // pivot the wrong way and stop inside the base zone. Calibration kept.
                    routeReckoning = newRouteReckoning()
                    event("route_reckoning_reset",tr("Pose estimate reset after the recharge (calibration kept)", "Estimation de pose réinitialisée après la recharge (étalonnage conservé)"))
                    // Shortest resume from the real pose in front of the base, normal route speed;
                    // link prepared before the return if the recomputation fails.
                    val out=freshState()
                    val outPose=Point(requireNotNull(out.x),requireNotNull(out.y))
                    val outHeading=requireNotNull(out.heading)
                    // Smart resume: rather than going back to the interrupted point, the remainder may start with the block
                    // that minimises the total transit from here back to the base, the interrupted cell finished later ([SmartResume]).
                    val routesNow=missionRoutes
                    val smart=routeCheckpoint?.let { checkpoint -> withContext(Dispatchers.Default) {
                        runCatching { SmartResume.afterRecharge(engine.edges,checkpoint,outPose,outHeading,engine.baseApproach,(engine.dockEntryHeading+180.0)%360.0,
                            SmartResume.linkMeters(routesNow)) }.getOrNull() } }
                    if (smart!=null && replanMission(smart.checkpoint,outPose,outHeading)) {
                        event("route_smart_resume",tr("Resume after recharge reordered: shortest transit", "Reprise après recharge réordonnée : transit le plus court"),
                            mapOf("defaultTransitM" to smart.defaultTransitM,"transitM" to smart.transitM,"entryX" to smart.entry.x,"entryY" to smart.entry.y,
                                "interruptedX" to saved.x,"interruptedY" to saved.y,"portions" to 1+smart.checkpoint.deferred.size))
                        routeStatus(RoutePhase.RESUMING,tr("Smart resume after recharge: %.0f m of transit saved, interrupted point mowed later", "Reprise intelligente après recharge : %.0f m de transit économisés, point interrompu tondu plus tard").format(smart.savedM))
                        index=0
                        continue
                    }
                    val resuming=withContext(Dispatchers.Default) {
                        runCatching { RobotRoute.departure(missionRoutes,routePhysicalRoutes,outPose,outHeading,saved,savedHeading) }.getOrNull()
                    } ?: paths.resuming
                    event("route_resume_path",tr("Resume link towards the interrupted point", "Raccord de reprise vers le point interrompu"),mapOf("meters" to resuming.sumOf { it.meters },
                        "recomputed" to (resuming !== paths.resuming)))
                    if (resuming.isNotEmpty()) followStation(resuming,RoutePhase.RESUMING,tr("Shortest resume towards the interrupted point", "Reprise au plus court vers le point interrompu"),lastArrivalM=0.05)
                    val resumed=freshState()
                    index=RobotRoute.resumeIndex(routeEdges,index,Point(requireNotNull(resumed.x),requireNotNull(resumed.y)),engine.baseApproach)
                    routeStatus(RoutePhase.RESUMING,tr("Resuming at the interrupted point · segment ${minOf(index+1,routeEdges.size)}", "Reprise au point interrompu · segment ${minOf(index+1,routeEdges.size)}"))
                    // Keep the index and the remaining part of the segment, never redo the mowing from the start.
                }
            }
            // Seek weeds: the next visit round from here, or the way home ([WeedSeek]).
            if (intent==RouteIntent.FOLLOW && WeedSeek.isSeek(engine.preview) && seekRoundEnd()) return
            // Ended in the field ([SpotPickup]): missed spots picked up by a route of their own, or the way home.
            if (intent==RouteIntent.FOLLOW && !WeedSeek.isSeek(engine.preview) && routeEdges.lastOrNull()?.b?.let { it.distance(engine.baseApproach)>1.0 }==true) {
                pickupRoundEnd()
                if (pickupNext!=null) return
            }
            finishCheckpoint(tr("Mowing finished: all edges covered", "Tonte terminée : toutes les arêtes parcourues"))
            routeStatus(RoutePhase.RETURNING,tr("End of the route · final docking", "Fin du trajet · accostage final"))
            dock()
            taskHistory.historyEnd(tr("Mowing finished · charging contact confirmed", "Tonte terminée · contact de charge confirmé"), completed = true)
            routeStatus(RoutePhase.COMPLETE,if(intent==RouteIntent.RETURN_TO_BASE) tr("Return to base · charging contact confirmed", "Retour à la base · contact de charge confirmé") else tr("Mowing finished · charging contact confirmed", "Tonte terminée · contact de charge confirmé"))
            host.requestStop(false,tr("Route finished — on the base, charging contact confirmed", "Trajet terminé — sur la base, contact de charge confirmé"), intentional=true)
        }
    }
    /** Route of the current or interrupted mowing: resumed as is after a gateway update. */
    internal var checkpointEngine: MowingSimulation? = null
    /** Announcement of a gateway update ([fr.luba.poc.gateway.GatewayProtocol.OTA_BEGIN_EVENT]); 0 otherwise. */
    private var gatewayUpdateAt = 0L
    internal var gatewayUpdateResume: Job? = null

    /** Gateway update announced and not finished yet (resume pending or restart window). */
    internal fun gatewayUpdating() = gatewayUpdateAt != 0L && (gatewayUpdateResume?.isActive == true ||
        SystemClock.elapsedRealtime() - gatewayUpdateAt <= GatewayOta.RESUME_WINDOW_MS && !state.value.ready)

    internal fun gatewayUpdateRestart(link: RobotLink, code: Int) = link is GatewayLink &&
        GatewayLink.gatewayDisconnected(code) && gatewayUpdateAt != 0L &&
        SystemClock.elapsedRealtime() - gatewayUpdateAt <= GatewayOta.RESTART_WINDOW_MS

    /**
     * The ESP32 gateway is about to restart for an update: it stops the robot (blades then speed) and closes the session
     * within 3 s. Mowing in progress and the "Updates during mowing" setting on (otherwise the gateway would have refused it):
     * the mowing resumes by itself from its saved progress as soon as the gateway and the robot are back.
     */
    internal fun gatewayUpdateAnnounced(text: String) {
        gatewayUpdateAt = SystemClock.elapsedRealtime()
        val s = state.value
        val engine = checkpointEngine
        val mowing = s.robotRoute.running && routeCheckpoint != null && engine != null
        event("gateway_update_announced", text, mapOf("mowing" to mowing, "resumeAllowed" to GatewayOta.duringMowing))
        if (mowing && GatewayOta.duringMowing) planGatewayUpdateResume(engine)
        else host.status(tr("Gateway update: restarting, automatic reconnection when it is back", "Mise à jour de la passerelle : redémarrage, reconnexion automatique à son retour"))
    }

    /**
     * Mowing resume after the gateway restarts: the only automatic resume after a link loss, because the stop was
     * announced then written by the gateway. Bounded by [fr.luba.poc.gateway.GatewayOta.RESUME_WINDOW_MS] and 3 attempts;
     * a refusal (map, position, battery…) leaves the resume to the user and raises an alert.
     */
    private fun planGatewayUpdateResume(engine: MowingSimulation) {
        gatewayUpdateResume?.cancel()
        gatewayUpdateResume = host.viewModelScope.launch {
            val began = SystemClock.elapsedRealtime()
            val deadline = began + GatewayOta.RESUME_WINDOW_MS
            var attempts = 0
            var lastRefusal = tr("gateway or robot not back in time", "passerelle ou robot non revenus à temps")
            var lastRetry = 0L
            delay(5000.milliseconds)
            while (SystemClock.elapsedRealtime() < deadline) {
                delay(2000.milliseconds)
                val now = SystemClock.elapsedRealtime()
                val s = state.value
                if (userDisconnected) { event("gateway_update_resume_cancelled", tr("Resume canceled: disconnection requested", "Reprise annulée : déconnexion demandée")); return@launch }
                if (s.robotRoute.running) { event("gateway_update_resume_skipped", tr("Mowing already restarted", "Tonte déjà relancée")); return@launch }
                val checkpoint = s.missionCheckpoint
                if (checkpoint == null) { event("gateway_update_resume_skipped", tr("No mowing to resume", "Aucune tonte à reprendre")); return@launch }
                // Gateway back but link not reopened yet (reconnections exhausted during the write): restart the search.
                if (gatt == null && !closing && now - lastRetry >= 5000) { lastRetry = now; host.retryGatewayLink() }
                val settled = s.ready && gatt != null && !closing && readyAt > gatewayUpdateAt && now - readyAt >= 8000 &&
                    lastTelemetry != 0L && positionPrevious != 0L && now - positionPrevious <= 2000 && !s.mapLoading
                if (!settled) continue
                attempts++
                if (startRoute(engine, checkpoint.cutting, checkpoint.heightMm, RouteIntent.FOLLOW, checkpoint)) {
                    event("gateway_update_resumed", tr("Mowing resumed after the gateway update", "Tonte reprise après la mise à jour de la passerelle"),
                        mapOf("attempt" to attempts, "afterMs" to now - gatewayUpdateAt, "edge" to checkpoint.edge, "progress" to checkpoint.progress))
                    host.status(tr("Mowing resumed after the gateway update", "Tonte reprise après la mise à jour de la passerelle"))
                    return@launch
                }
                lastRefusal = state.value.robotRoute.status.removePrefix(tr("Start refused: ", "Départ refusé : "))
                if (attempts >= 3) break
                delay(8000.milliseconds)
            }
            event("gateway_update_resume_failed", tr("Automatic resume impossible after the gateway update", "Reprise automatique impossible après la mise à jour de la passerelle"),
                mapOf("attempts" to attempts, "reason" to lastRefusal))
            alerts.alert(AlertKind.RESUME_FAILED, Severity.WARNING, tr("Gateway update: automatic resume impossible ($lastRefusal). Resume manually.", "Mise à jour de la passerelle : reprise automatique impossible ($lastRefusal). Reprendre à la main."))
        }
    }

    /** Start of the current route (Unix ms): robot-dated lifts earlier than this are stale ([LiftResume.stale]). */
    @Volatile internal var routeStartedAt = 0L
    /** A gateway tracking is being waited for: a wheel stall can be handed to it ([wheelStall]). */
    @Volatile private var legWaiting = false
    /** Wheel stall reported by the robot during the gateway tracking, not yet taken over ([WheelStall]). */
    @Volatile private var wheelStallReason: String? = null

    /**
     * Wheel stall ([WheelStall]) during a gateway tracking: the tracking is stopped and recovered like a refused turn.
     * False when no tracking is waited for (the caller stops the route as before).
     */
    internal fun wheelStall(reason: String): Boolean {
        if (!legWaiting) return false
        wheelStallReason = reason
        return true
    }

    /** The stall handed to [wheelStall] has not been taken over by the tracking yet. */
    internal fun wheelStallPending(): Boolean = wheelStallReason != null
    private var liftResumeJob: Job? = null
    /** Spots of the lifts resumed automatically, for the mowing [liftResumeMission] ([LiftResume.decide]). */
    private val liftResumeSpots = mutableListOf<LiftResume.Spot>()
    private var liftResumeMission = 0L

    /** Automatic resume after a lift canceled: STOP by the user (app or robot button), disconnection. */
    internal fun cancelLiftResume(reason: String) {
        if (liftResumeJob?.isActive != true) return
        liftResumeJob?.cancel(); liftResumeJob = null
        host.taskHistory.releaseHeldReport()
        update { it.copy(autoResumeStatus = "") }
        event("lift_resume_cancelled", tr("Automatic resume after the lift canceled: $reason", "Reprise automatique après le soulèvement annulée : $reason"))
    }

    /**
     * Mowing stopped by the robot's lift or tilt sensor ([LiftResume], opt-in): once the robot is level, has not been
     * lifted again and has not moved for [LiftResume.SETTLE_MS], the lifted place is skipped like a blockage
     * ([SmartResume.deferBlocked]: segment deferred to the end of the mowing, given up if lifted again during that
     * retry) and the mowing resumes from there. At most [LiftResume.MAX_PER_MISSION] times per mowing; refused, or the
     * robot not settled within [LiftResume.WINDOW_MS], the resume is left to the user with an alert.
     */
    internal fun planLiftResume(reason: String, at: Point?, announce: () -> Unit = {}): Boolean {
        if (!SmartFeatures.liftResume || liftResumeJob?.isActive == true) return false
        val engine = checkpointEngine ?: return false
        val mission = routeCheckpoint?.startedAt ?: state.value.missionCheckpoint?.startedAt ?: return false
        if (mission != liftResumeMission) { liftResumeMission = mission; liftResumeSpots.clear() }
        // Lifted while retrying a segment deferred at that place: that segment will be given up.
        val retry = at != null && state.value.missionCheckpoint?.activeBlocked?.let { it.distance(at) < SmartResume.SAME_SPOT_M } == true
        val near = LiftResume.near(liftResumeSpots, state.value.missionCheckpoint?.doneMeters)
        when (val decision = LiftResume.decide(liftResumeSpots.map { it.at }, at, retry, near)) {
            is LiftResume.Decision.Refuse -> {
                event("lift_resume_refused", tr("No automatic resume after the lift: ${decision.reason}", "Pas de reprise automatique après le soulèvement : ${decision.reason}"),
                    mapOf("x" to at?.x, "y" to at?.y, "resumes" to liftResumeSpots.size))
                alerts.alert(AlertKind.RESUME_FAILED, Severity.WARNING, tr("Lift: no automatic resume (${decision.reason}). Check the robot and the ground, then resume manually.",
                    "Soulèvement : pas de reprise automatique (${decision.reason}). Vérifiez le robot et le sol, puis reprenez à la main."))
                // That one notification is enough: the robot is not locked and can be resumed from the app, so no mowing
                // report nor lift alerts (2026-12-01: three refused lifts each showed a report). Handled: true.
                host.taskHistory.dropHeldReport()
                return true
            }
            LiftResume.Decision.Resume -> Unit
        }
        val spot = requireNotNull(at)
        val since = SystemClock.elapsedRealtime()
        val waiting = tr("Automatic resume as soon as the robot is level, still and unlocked on its buttons", "Reprise automatique dès que le robot est à plat, immobile et déverrouillé sur ses boutons")
        event("lift_resume_planned", tr("Lift: mowing resumes by itself once the robot is level and still", "Soulèvement : tonte reprise seule une fois le robot à plat et immobile"),
            mapOf("reason" to reason, "x" to spot.x, "y" to spot.y, "resumes" to liftResumeSpots.size))
        update { it.copy(autoResumeStatus = waiting) }
        liftResumeJob = host.viewModelScope.launch {
            fun done(text: String) { update { it.copy(autoResumeStatus = "") }; host.status(text) }
            var stillSince = 0L
            var stillAt: Point? = null
            var lastRefusal = tr("robot not level and still in time", "robot pas à plat et immobile à temps")
            // Lifted for LOCKED_MS in a row: the robot has locked itself and waits for its buttons; report and alerts then.
            var liftedSince = 0L
            var announced = false
            while (SystemClock.elapsedRealtime() - since < LiftResume.WINDOW_MS) {
                delay(LiftResume.POLL_MS.milliseconds)
                val now = SystemClock.elapsedRealtime()
                val s = state.value
                if (userDisconnected) { event("lift_resume_cancelled", tr("Resume canceled: disconnection requested", "Reprise annulée : déconnexion demandée")); done(tr("Automatic resume canceled", "Reprise automatique annulée")); return@launch }
                if (s.robotRoute.running) { if (!announced) host.taskHistory.dropHeldReport(); update { it.copy(autoResumeStatus = "") }; return@launch }
                val checkpoint = s.missionCheckpoint
                if (checkpoint == null || checkpoint.startedAt != mission) { event("lift_resume_cancelled", tr("No mowing to resume (abandoned)", "Aucune tonte à reprendre (abandonnée)")); done(tr("Automatic resume canceled", "Reprise automatique annulée")); return@launch }
                val t = s.telemetry
                val fresh = s.ready && gatt != null && !closing && lastTelemetry != 0L && now - devicePrevious <= 3000
                val position = if (t.x != null && t.y != null) Point(t.x, t.y) else null
                if (fresh && !LiftResume.level(t.selfCheck)) {
                    if (liftedSince == 0L) liftedSince = now
                    if (!announced && now - liftedSince >= LiftResume.LOCKED_MS) {
                        announced = true
                        event("lift_locked", tr("Robot locked after the lift: waiting for it to be unlocked on its buttons", "Robot verrouillé après le soulèvement : attente du déverrouillage sur ses boutons"))
                        announce()
                    }
                } else liftedSince = 0L
                if (!fresh || position == null || !LiftResume.level(t.selfCheck) || now - host.lastLiftAt < LiftResume.SETTLE_MS) {
                    stillSince = 0L; stillAt = null
                    lastRefusal = if (!LiftResume.level(t.selfCheck)) tr("robot still reporting a lift", "robot signale encore un soulèvement") else tr("robot link or position not available", "liaison ou position du robot indisponible")
                    continue
                }
                // Stop of the lift still being written (blades OFF, back-off…): started now, the route would be refused and the
                // automatic resume given up.
                if (s.taskStopPending || s.backOffPending || s.unlockPending || bladeMayBeOn || bladeOffPending ||
                    preparationJob?.isActive == true || queue.size > 4) { lastRefusal = tr("robot stop still in progress", "arrêt du robot encore en cours"); continue }
                if (stillAt == null || stillAt.distance(position) > LiftResume.STILL_M) { stillAt = position; stillSince = now; continue }
                if (now - stillSince < LiftResume.SETTLE_MS) continue
                // Lifted place skipped like a blockage: deferred to the end of the mowing, or given up on its retry.
                val deferral = runCatching { SmartResume.deferBlocked(engine.edges, checkpoint, spot) }.getOrNull()
                if (deferral == null) { lastRefusal = tr("nothing left to mow away from the lift", "plus rien à tondre loin du soulèvement"); break }
                val next = deferral.checkpoint.copy(updatedAt = Clock.now())
                // Meters counted from the restart point, past the deferred segment ([LiftResume.AWAY_M]).
                liftResumeSpots += LiftResume.Spot(spot, next.doneMeters)
                persistCheckpoint(next, force = true)
                event("lift_segment_skipped", if (deferral.abandonedM > 0.0) tr("Lifted again at the same place: %.1f m given up", "Soulevé de nouveau au même endroit : %.1f m abandonnés").format(deferral.abandonedM)
                    else tr("Lift: %.1f m deferred to the end of the mowing", "Soulèvement : %.1f m reportés en fin de tonte").format(deferral.deferredM),
                    mapOf("x" to spot.x, "y" to spot.y, "deferredM" to deferral.deferredM, "abandonedM" to deferral.abandonedM,
                        "targetX" to deferral.target.x, "targetY" to deferral.target.y, "portions" to 1 + next.deferred.size))
                if (SmartResume.mowingDone(engine.edges, next)) {
                    event("lift_resume_done", tr("Nothing left to mow after the lifted place", "Plus rien à tondre après l'endroit soulevé"))
                    done(tr("Mowing finished: the lifted place was given up", "Tonte terminée : l'endroit soulevé a été abandonné"))
                    return@launch
                }
                if (startRoute(reprepared(engine), next.cutting, next.heightMm, RouteIntent.FOLLOW, next)) {
                    if (!announced) host.taskHistory.dropHeldReport()
                    alerts.resolve(AlertKind.LIFTED, AlertKind.RESUME_FAILED, AlertKind.UNEXPECTED_STOP)
                    event("lift_resume_resumed", tr("Mowing resumed on its own after a brief lift", "Tonte reprise seule après un bref soulèvement"),
                        mapOf("afterMs" to now - since, "edge" to next.edge, "progress" to next.progress, "resumes" to liftResumeSpots.size))
                    done(if (deferral.abandonedM > 0.0) tr("Mowing resumed: %.1f m given up where it was lifted again", "Tonte reprise : %.1f m abandonnés là où il a été soulevé de nouveau").format(deferral.abandonedM)
                        else tr("Mowing resumed: %.1f m around the lift deferred to the end", "Tonte reprise : %.1f m autour du soulèvement reportés en fin de tonte").format(deferral.deferredM))
                    return@launch
                }
                lastRefusal = state.value.robotRoute.status.removePrefix(tr("Start refused: ", "Départ refusé : "))
                break
            }
            if (!announced) announce()
            event("lift_resume_failed", tr("Automatic resume impossible after the lift", "Reprise automatique impossible après le soulèvement"), mapOf("reason" to lastRefusal))
            done(tr("Automatic resume impossible: $lastRefusal", "Reprise automatique impossible : $lastRefusal"))
            alerts.alert(AlertKind.RESUME_FAILED, Severity.WARNING, tr("Lift: automatic resume impossible ($lastRefusal). Resume manually.", "Soulèvement : reprise automatique impossible ($lastRefusal). Reprendre à la main."))
        }
        return true
    }

    /** Recharge cycle of a mowing in progress (return at the low threshold, docking, charging, until leaving the base) ([DockResume]). */
    @Volatile internal var rechargeCycle = false
    /** Test benches: simulated link treated as the gateway for [DockResume] (resume reserved for the gateway). */
    internal var dockResumeAnyLink = false
    private var dockResumeJob: Job? = null

    private companion object {
        const val SEEK_START_WINDOW_MS = 60_000L
        /** Longest wait for the gateway's outcome of a leg it ran alone before resuming without it ([RemoteLegs.reconcilingSince]). */
        const val RECONCILE_WAIT_MS = 15_000L
    }
    private var fieldResumeJob: Job? = null
    /** Automatic resumes in a row without progress ([TransientResume.streak]) of the mowing [fieldResumeMission]. */
    private var fieldResumeStreak = 0
    private var fieldResumeDoneM: Double? = null
    private var fieldResumeMission = 0L

    /** Automatic resume after a passing fault canceled: pause, STOP by the user (app or robot button), joystick. */
    /** Weeds of the current "Seek weeds" mowing ([WeedSeek]); kept from the scout to the visit rounds. */
    internal var weeds: WeedSeek.WeedMap? = null
    /** Visit round prepared at the end of a seek round, started once its route has ended ([startSeekVisits]). */
    private var seekNext: MowingSimulation? = null
    private var seekJob: Job? = null
    /** Missed-spot pickup prepared at the end of a mowing ([SpotPickup]), started once its route has ended ([startPickup]). */
    private var pickupNext: MowingSimulation? = null

    /** Weeds reported by the gateway's camera ([fr.luba.poc.gateway.GatewayProtocol.WEEDS_EVENT]). */
    internal fun weedsSeen(wire: String) {
        if (!state.value.robotRoute.running) return
        weeds?.add(WeedScan.decode(wire))
    }

    /** Next visit round from where the robot stands: the finished round's route is stopped, then [next] is started. */
    private fun startSeekVisits(next: MowingSimulation, cutting: Boolean, heightMm: Int) {
        val count = next.preview.runs.size
        host.requestStop(false, tr("Seek weeds: $count weed(s) to cut", "Chasse aux mauvaises herbes : $count à couper"), intentional = true)
        seekJob?.cancel()
        seekJob = host.viewModelScope.launch {
            val since = SystemClock.elapsedRealtime()
            var attempts = 0
            while (SystemClock.elapsedRealtime() - since < SEEK_START_WINDOW_MS) {
                delay(1000.milliseconds)
                val s = state.value
                if (userDisconnected || s.manualActive || s.robotRoute.running) return@launch
                if (!s.ready || s.taskStopPending || s.backOffPending || bladeOffPending || queue.size > 4) continue
                if (startRoute(next, cutting, heightMm, RouteIntent.FOLLOW)) {
                    event("weed_seek_visits", tr("Seek weeds: visiting $count weed(s)", "Chasse aux mauvaises herbes : visite de $count herbe(s)"),
                        mapOf("round" to WeedSeek.round(next.preview), "weeds" to count, "attempt" to attempts + 1))
                    return@launch
                }
                if (++attempts >= 3) break
                delay(3000.milliseconds)
            }
            val reason = state.value.robotRoute.status
            event("weed_seek_visits_failed", tr("Seek weeds: visits not started", "Chasse aux mauvaises herbes : visites non lancées"), mapOf("reason" to reason))
            alerts.alert(AlertKind.RESUME_FAILED, Severity.WARNING, tr("Seek weeds: the weed visits did not start ($reason). Start them again or send the robot home.",
                "Chasse aux mauvaises herbes : les visites n'ont pas démarré ($reason). Relancez-les ou renvoyez le robot à la base."))
        }
    }

    /** Missed-spot pickup from where the robot stands: the finished mowing's route is stopped, then [next] is started. */
    private fun startPickup(next: MowingSimulation, cutting: Boolean, heightMm: Int) {
        val count = next.preview.runs.size
        host.requestStop(false, tr("Missed spots: $count pass(es) to mow", "Oublis : $count passe(s) à tondre"), intentional = true)
        seekJob?.cancel()
        seekJob = host.viewModelScope.launch {
            val since = SystemClock.elapsedRealtime()
            var attempts = 0
            while (SystemClock.elapsedRealtime() - since < SEEK_START_WINDOW_MS) {
                delay(1000.milliseconds)
                val s = state.value
                if (userDisconnected || s.manualActive || s.robotRoute.running) return@launch
                if (!s.ready || s.taskStopPending || s.backOffPending || bladeOffPending || queue.size > 4) continue
                if (startRoute(next, cutting, heightMm, RouteIntent.FOLLOW)) {
                    event("spot_pickup_start", tr("Missed spots: mowing $count pass(es)", "Oublis : tonte de $count passe(s)"), mapOf("passes" to count, "attempt" to attempts + 1))
                    return@launch
                }
                if (++attempts >= 3) break
                delay(3000.milliseconds)
            }
            val reason = state.value.robotRoute.status
            event("spot_pickup_not_started", tr("Missed spots: pickup not started", "Oublis : reprise non lancée"), mapOf("reason" to reason))
            alerts.alert(AlertKind.RESUME_FAILED, Severity.WARNING, tr("The mowing is finished but the robot is still on the lawn: the missed-spot pickup did not start ($reason). Send it home.",
                "La tonte est finie mais le robot est encore sur la pelouse : la reprise des oublis n'a pas démarré ($reason). Renvoyez-le à la base."))
        }
    }

    internal fun cancelFieldResume(reason: String) {
        backInsideJob?.cancel(); backInsideJob = null
        seekJob?.cancel(); seekJob = null; seekNext = null; pickupNext = null
        if (fieldResumeJob?.isActive != true) return
        fieldResumeJob?.cancel(); fieldResumeJob = null
        host.taskHistory.releaseHeldReport()
        update { it.copy(autoResumeStatus = "") }
        event("field_resume_cancelled", tr("Automatic resume canceled: $reason", "Reprise automatique annulée : $reason"))
    }

    /**
     * Mowing interrupted in the field by a passing fault ([TransientResume]): once the link is back and settled, the robot
     * reporting and still, resume from the saved progress like "Resume". Bounded by [TransientResume.WINDOW_MS] and
     * [TransientResume.MAX_ATTEMPTS] refusals per interruption, and [TransientResume.MAX_WITHOUT_PROGRESS] resumes in a
     * row without progress; beyond that the resume is left to the user with an alert.
     */
    /** A stop for [reason] now would be resumed in the field by itself ([planFieldResume]): no report nor critical alert yet. */
    internal fun passingFault(reason: String): Boolean {
        if (!state.value.robotRoute.running || routeIntent != RouteIntent.FOLLOW || rechargeCycle || userDisconnected) return false
        if (routeCheckpoint == null || checkpointEngine == null || !resumable(reason)) return false
        if (fieldResumeJob?.isActive == true || dockResumeJob?.isActive == true || liftResumeJob?.isActive == true || gatewayUpdating()) return false
        val checkpoint = state.value.missionCheckpoint ?: return false
        val streak = if (checkpoint.startedAt != fieldResumeMission) 1 else TransientResume.streak(fieldResumeStreak, fieldResumeDoneM, checkpoint.doneMeters)
        return TransientResume.allowed(streak)
    }

    /** [reason] is resumed in the field: a passing fault, or a trajectory exit that left the robot over the edge ([overEdge]). */
    private fun resumable(reason: String): Boolean = TransientResume.transient(reason) || (TransientResume.exitStop(reason) && overEdge())

    /**
     * Robot standing with its chassis over the edge of its area (or beyond it), bumper and lift clear, away from the base:
     * the resume drives it back inside first ([startOrDriveIn]), as "Resume" does.
     */
    private fun overEdge(): Boolean {
        val t = state.value.telemetry
        val x = t.x ?: return false; val y = t.y ?: return false; val heading = t.heading ?: return false
        if (t.chargeState in setOf(1, 2)) return false
        val sensors = host.guardSensors(t.sensorStatus) ?: return false
        if (sensors and 7 != 0) return false
        val physical = runCatching { RoutePlanning.physical(state.value.robotMap, state.value.planningObstacles) }.getOrNull() ?: return false
        return !DriftRecovery.bodyInside(physical, Point(x, y), heading)
    }

    /**
     * Exit stop resumed in the field ([resumable]) at a place where this mowing already left its area ([exitMemory]):
     * the stretch is deferred to the end of the mowing ([SmartResume.deferBlocked]) so the resume does not drive down
     * the same pass over the edge again.
     */
    private fun deferRepeatedExit(engine: MowingSimulation, checkpoint: MissionCheckpoint) {
        val t = state.value.telemetry
        val spot = t.x?.let { x -> t.y?.let { y -> Point(x, y) } } ?: return
        if (!exitMemory.record(checkpoint.startedAt, spot)) return
        val saved = state.value.missionCheckpoint ?: return
        val deferral = runCatching { SmartResume.deferBlocked(engine.edges, saved, spot) }.getOrNull() ?: return
        persistCheckpoint(deferral.checkpoint.copy(updatedAt = Clock.now()), force = true)
        event("route_exit_deferred", tr("Left the area again at the same place: stretch deferred to the end of the mowing", "Sortie de zone de nouveau au même endroit : tronçon reporté en fin de tonte"),
            mapOf("x" to spot.x, "y" to spot.y, "deferredM" to deferral.deferredM, "abandonedM" to deferral.abandonedM))
    }

    private fun planFieldResume(engine: MowingSimulation, cause: String) {
        if (fieldResumeJob?.isActive == true || dockResumeJob?.isActive == true || liftResumeJob?.isActive == true || gatewayUpdating()) return
        if (userDisconnected) { host.taskHistory.releaseHeldReport(); return }
        val checkpoint = state.value.missionCheckpoint ?: run { host.taskHistory.releaseHeldReport(); return }
        if (checkpoint.startedAt != fieldResumeMission) { fieldResumeMission = checkpoint.startedAt; fieldResumeStreak = 0; fieldResumeDoneM = null }
        val streak = TransientResume.streak(fieldResumeStreak, fieldResumeDoneM, checkpoint.doneMeters)
        if (!TransientResume.allowed(streak)) {
            host.taskHistory.releaseHeldReport()
            event("field_resume_refused", tr("No automatic resume: ${TransientResume.MAX_WITHOUT_PROGRESS} resumes in a row without progress", "Pas de reprise automatique : ${TransientResume.MAX_WITHOUT_PROGRESS} reprises de suite sans avancer"),
                mapOf("cause" to cause, "doneMeters" to checkpoint.doneMeters))
            alerts.alert(AlertKind.RESUME_FAILED, Severity.WARNING, tr("$cause: the mowing keeps stopping at the same place. Check the robot and the gateway, then resume manually.",
                "$cause : la tonte s'arrête sans cesse au même endroit. Vérifiez le robot et la passerelle, puis reprenez à la main."))
            return
        }
        fieldResumeStreak = streak; fieldResumeDoneM = checkpoint.doneMeters
        val mission = checkpoint.startedAt
        val since = SystemClock.elapsedRealtime()
        val waiting = tr("$cause · automatic resume once the link is back and the robot is still", "$cause · reprise automatique dès le retour de la liaison, robot immobile")
        event("field_resume_planned", tr("Passing fault: mowing resumes by itself", "Incident passager : tonte reprise seule"),
            mapOf("cause" to cause, "streak" to streak, "edge" to checkpoint.edge, "progress" to checkpoint.progress))
        update { it.copy(autoResumeStatus = waiting) }
        fieldResumeJob = host.viewModelScope.launch {
            // Report held back by the stop ([passingFault]): shown once the resume is cancelled or fails, dropped when it resumes.
            fun done(text: String) { update { it.copy(autoResumeStatus = "") }; host.taskHistory.releaseHeldReport(); host.status(text) }
            var attempts = 0
            var lastRefusal = tr("link or robot not back in time", "liaison ou robot non revenus à temps")
            var lastRetry = 0L
            var stillAt: Point? = null
            var stillSince = 0L
            var stopSent = false
            delay(TransientResume.SETTLE_MS.milliseconds)
            while (SystemClock.elapsedRealtime() - since < TransientResume.WINDOW_MS) {
                delay(500.milliseconds)
                val now = SystemClock.elapsedRealtime()
                val s = state.value
                if (userDisconnected) { event("field_resume_cancelled", tr("Resume canceled: disconnection requested", "Reprise annulée : déconnexion demandée")); done(tr("Automatic resume canceled", "Reprise automatique annulée")); return@launch }
                if (s.robotRoute.running) { host.taskHistory.dropHeldReport(); update { it.copy(autoResumeStatus = "") }; return@launch }
                // The user took the joystick: the robot is theirs, the resume too.
                if (s.manualActive) { event("field_resume_cancelled", tr("Resume canceled: manual control", "Reprise annulée : commande manuelle")); done(tr("Automatic resume canceled", "Reprise automatique annulée")); return@launch }
                val current = s.missionCheckpoint
                if (current == null || current.startedAt != mission) { event("field_resume_cancelled", tr("No mowing to resume (abandoned)", "Aucune tonte à reprendre (abandonnée)")); done(tr("Automatic resume canceled", "Reprise automatique annulée")); return@launch }
                // Another automatic resume took over (gateway update, lift, dock).
                if (dockResumeJob?.isActive == true || liftResumeJob?.isActive == true || gatewayUpdating()) { host.taskHistory.releaseHeldReport(); update { it.copy(autoResumeStatus = "") }; return@launch }
                // Automatic reconnections exhausted: restart the gateway search.
                if (gatt == null && !closing && s.viaGateway && now - lastRetry >= 5000) { lastRetry = now; host.retryGatewayLink() }
                val t = s.telemetry
                val position = if (t.x != null && t.y != null) Point(t.x, t.y) else null
                val settled = s.ready && gatt != null && !closing && now - readyAt >= TransientResume.LINK_SETTLE_MS && lastTelemetry != 0L &&
                    now - devicePrevious <= TransientResume.FRESH_REPORT_MS && position != null && !s.mapLoading && current.robotId == s.selected?.address
                if (!settled) { stillAt = null; lastRefusal = tr("link or robot report not back", "liaison ou rapport du robot non revenus"); continue }
                if (s.taskStopPending || s.backOffPending || s.unlockPending || bladeOffPending || preparationJob?.isActive == true || queue.size > 4) {
                    lastRefusal = tr("robot stop still in progress", "arrêt du robot encore en cours"); continue
                }
                if (legs.reconcilingSince != 0L && System.nanoTime() / 1_000_000 - legs.reconcilingSince < RECONCILE_WAIT_MS) {
                    lastRefusal = tr("gateway progress still being fetched", "avancement de la passerelle encore en récupération"); continue
                }
                if (stillAt == null || stillAt.distance(position) > TransientResume.STILL_M) { stillAt = position; stillSince = now; continue }
                if (now - stillSince < TransientResume.STILL_MS) continue
                // Still held in manual mode (20) by the interrupted drive (link dropped before the gateway wrote its blades
                // OFF): the robot refuses to start from there; blades OFF leaves manual mode, as the gateway does.
                if (t.robotState == 20 && !stopSent) {
                    stopSent = true
                    host.purgeQueuedCommands(); host.send(commands.manualBlades(false, current.heightMm), "FIELD_RESUME_BLADES_OFF")
                    stillAt = null; continue
                }
                offMapTarget()?.let { target ->
                    driveBackInside(target)?.let { lastRefusal = it; attempts++; if (attempts >= TransientResume.MAX_ATTEMPTS) break }
                    stillAt = null; continue
                }
                attempts++
                update { it.copy(autoResumeStatus = "") }
                if (startRoute(reprepared(engine), current.cutting, current.heightMm, RouteIntent.FOLLOW, current)) {
                    host.taskHistory.dropHeldReport()
                    alerts.resolve(AlertKind.VISION_STOP, AlertKind.UNEXPECTED_STOP, AlertKind.RESUME_FAILED)
                    event("field_resume_resumed", tr("Mowing resumed on its own after a passing fault", "Tonte reprise seule après un incident passager"),
                        mapOf("cause" to cause, "attempt" to attempts, "afterMs" to now - since, "edge" to current.edge, "progress" to current.progress, "streak" to streak))
                    done(tr("Mowing resumed after: $cause", "Tonte reprise après : $cause"))
                    return@launch
                }
                lastRefusal = state.value.robotRoute.status.removePrefix(tr("Start refused: ", "Départ refusé : "))
                if (attempts >= TransientResume.MAX_ATTEMPTS) break
                update { it.copy(autoResumeStatus = waiting) }
                stillAt = null
                delay(TransientResume.RETRY_MS.milliseconds)
            }
            event("field_resume_failed", tr("Automatic resume impossible after a passing fault", "Reprise automatique impossible après un incident passager"),
                mapOf("cause" to cause, "attempts" to attempts, "reason" to lastRefusal))
            done(tr("Automatic resume impossible: $lastRefusal", "Reprise automatique impossible : $lastRefusal"))
            alerts.alert(AlertKind.RESUME_FAILED, Severity.WARNING, tr("$cause: automatic resume impossible ($lastRefusal). Resume manually.", "$cause : reprise automatique impossible ($lastRefusal). Reprendre à la main."))
        }
    }

    /**
     * Mowing resume after losing the gateway during the recharge ([DockResume]): link back and stable, robot charging on
     * the base (Mammotion docking finished), then resume from the saved progress, like "Resume" (charge up to the high
     * threshold if needed, leave the base, link). Bounded by [DockResume.WINDOW_MS] and [DockResume.MAX_ATTEMPTS]
     * attempts; a refusal leaves the resume to the user and raises an alert.
     */
    internal fun planDockResume(engine: MowingSimulation, cause: String) {
        if (dockResumeJob?.isActive == true) return
        val since = SystemClock.elapsedRealtime()
        event("dock_resume_planned", tr("Gateway lost during the recharge: mowing resumes by itself once the robot is charging and the link is back", "Passerelle perdue pendant la recharge : tonte reprise seule, robot en charge et liaison revenue"),
            mapOf("cause" to cause))
        val waiting = tr("Automatic resume as soon as the robot is charging on the base and the gateway is back", "Reprise automatique dès que le robot est en charge sur la base et la passerelle revenue")
        update { it.copy(autoResumeStatus = waiting) }
        dockResumeJob = host.viewModelScope.launch {
            fun done(text: String) { update { it.copy(autoResumeStatus = "") }; host.status(text) }
            val deadline = since + DockResume.WINDOW_MS
            var attempts = 0
            var lastRefusal = tr("gateway or robot not back in time", "passerelle ou robot non revenus à temps")
            var lastRetry = 0L
            delay(3000.milliseconds)
            while (SystemClock.elapsedRealtime() < deadline) {
                delay(2000.milliseconds)
                val now = SystemClock.elapsedRealtime()
                val s = state.value
                if (userDisconnected) { event("dock_resume_cancelled", tr("Resume canceled: disconnection requested", "Reprise annulée : déconnexion demandée")); done(tr("Automatic resume canceled", "Reprise automatique annulée")); return@launch }
                if (s.robotRoute.running) { event("dock_resume_skipped", tr("Mowing already restarted", "Tonte déjà relancée")); update { it.copy(autoResumeStatus = "") }; return@launch }
                val checkpoint = s.missionCheckpoint
                if (checkpoint == null) { event("dock_resume_skipped", tr("No mowing to resume (abandoned)", "Aucune tonte à reprendre (abandonnée)")); done(tr("Automatic resume canceled", "Reprise automatique annulée")); return@launch }
                // Automatic reconnections exhausted: restart the gateway search.
                if (gatt == null && !closing && now - lastRetry >= 5000) { lastRetry = now; host.retryGatewayLink() }
                val settled = s.ready && gatt != null && !closing && now - readyAt >= DockResume.SETTLE_MS && lastTelemetry != 0L &&
                    now - devicePrevious <= DockResume.FRESH_REPORT_MS && !s.mapLoading && checkpoint.robotId == s.selected?.address
                if (!settled) continue
                val t = s.telemetry
                if (!DockResume.docked(t.robotState, t.chargeState)) {
                    lastRefusal = tr("robot not charging on the base (state ${t.robotState ?: "?"}, charge ${t.chargeState ?: "?"})", "robot pas en charge sur la base (état ${t.robotState ?: "?"}, charge ${t.chargeState ?: "?"})")
                    update { it.copy(autoResumeStatus = tr("$waiting · robot not charging yet", "$waiting · robot pas encore en charge")) }
                    continue
                }
                attempts++
                if (startRoute(reprepared(engine), checkpoint.cutting, checkpoint.heightMm, RouteIntent.FOLLOW, checkpoint)) {
                    event("dock_resume_resumed", tr("Mowing resumed on its own after the gateway was lost during recharging", "Tonte reprise seule après la perte de la passerelle pendant la recharge"),
                        mapOf("attempt" to attempts, "afterMs" to now - since, "edge" to checkpoint.edge, "progress" to checkpoint.progress))
                    done(tr("Mowing resumed after the gateway was lost during recharging", "Tonte reprise après la perte de la passerelle pendant la recharge"))
                    return@launch
                }
                lastRefusal = state.value.robotRoute.status.removePrefix(tr("Start refused: ", "Départ refusé : "))
                if (attempts >= DockResume.MAX_ATTEMPTS) break
                delay(8000.milliseconds)
            }
            event("dock_resume_failed", tr("Automatic resume impossible after the gateway was lost during recharging", "Reprise automatique impossible après la perte de la passerelle pendant la recharge"),
                mapOf("attempts" to attempts, "reason" to lastRefusal))
            done(tr("Automatic resume impossible: $lastRefusal", "Reprise automatique impossible : $lastRefusal"))
            alerts.alert(AlertKind.RESUME_FAILED, Severity.WARNING, tr("Gateway lost during recharging: automatic resume impossible ($lastRefusal). Resume manually.", "Passerelle perdue pendant la recharge : reprise automatique impossible ($lastRefusal). Reprendre à la main."))
        }
    }
}

/** Robot state while under joystick control: the Mammotion return is ignored until it leaves it. */
private const val MANUAL_STATE = 20
/** Longest wait for the robot to leave joystick control before a return to base. */
private const val TAKE_OVER_WAIT_MS = 5_000L
/** Self-check value of a robot beyond its mapped zones. */
private const val OFF_MAP_SELF_CHECK = 25L
/** Longest blades-off move back onto a zone before a return to base. */
private const val RESCUE_MAX_MS = 180_000L
