@file:Suppress("DEPRECATION")
package fr.luba.poc.ble

import fr.luba.poc.difficulty.DifficultyKind
import fr.luba.poc.manual.SupervisionLease
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import fr.luba.poc.alerts.*
import fr.luba.poc.diagnostics.*
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.*
import fr.luba.poc.mowing.*
import fr.luba.poc.obstacles.*
import fr.luba.poc.protocol.*
import fr.luba.poc.simulation.*
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import fr.luba.poc.Clock

/**
 * Manual driving with the joystick: gestures, latches ignored on request, contact handling and stop.
 *
 * Extracted from [RobotBle] by delegation: the host keeps the shared link and state, this class owns its own
 * state; the forwarders below list what it still reads from the host.
 */
@SuppressLint("MissingPermission")
internal class ManualDrive(private val host: RobotBle) {
    // Host members used here (forwarders keep the moved code unchanged).
    private fun update(block: (RobotUi) -> RobotUi) = host.update(block)
    private fun event(kind: String, text: String, fields: Map<String, Any?> = emptyMap()) = host.event(kind, text, fields)
    private var bladeMayBeOn
        get() = host.bladeMayBeOn
        set(value) { host.bladeMayBeOn = value }
    private var bladeOffPending
        get() = host.bladeOffPending
        set(value) { host.bladeOffPending = value }
    private var closing
        get() = host.closing
        set(value) { host.closing = value }
    private var commands
        get() = host.commands
        set(value) { host.commands = value }
    private var current: RobotBle.Operation?
        get() = host.current
        set(value) { host.current = value }
    private var devicePrevious
        get() = host.devicePrevious
        set(value) { host.devicePrevious = value }
    private val difficulties get() = host.difficulties
    private var heightTarget: Int?
        get() = host.heightTarget
        set(value) { host.heightTarget = value }
    private val log get() = host.log
    private var manualContactUntil
        get() = host.manualContactUntil
        set(value) { host.manualContactUntil = value }
    private var manualLastLinear
        get() = host.manualLastLinear
        set(value) { host.manualLastLinear = value }
    private var periodic: Job?
        get() = host.periodic
        set(value) { host.periodic = value }
    private val queue get() = host.queue
    private val state get() = host.state

    /**
     * Battery floor of the joystick (blades OFF). 30 % until 2026-12-01: at 30 % after a stop next to the clothes line
     * pole, the joystick refused to move the robot at all, so it could not even be driven back to the dock by hand. Only
     * a nearly empty battery (or an unknown level) refuses now.
     */
    internal companion object {
        const val JOYSTICK_BATTERY_FLOOR = 5
        /** GATT write latency from which the joystick spaces its background reads out. */
        const val SLOW_WRITE_MS = 300L
        /** Blades on while driving. 30 % (the blade test's floor, [BladeController]) until 2026-12-05 (user: 15 %). */
        const val BLADE_BATTERY_FLOOR = 15
        /** A temporary fault ([mowTransientFault]) lasting longer than this stops the blades of "Mow while driving". */
        const val MOW_TRANSIENT_GRACE_MS = 5_000L
    }

    private var manualJob: Job? = null
    private var manualCommand = 0 to 0
    private var manualInputAt = 0L
    /** Wall-clock start of the current joystick drive (0: none): lift errors dated before it are old ([fr.luba.poc.diagnostics.LiftResume.stale]). */
    internal var startedAt = 0L
    private var manualBlocked = true
    /** Joystick held straight back while recording by driving: the robot retraces the trace, which is erased ([DrivenRetrace]). */
    @Volatile internal var retracing = false
    private var retracePivoting = false

    /** Command sent for the joystick [command]: retracing the driven trace when held straight back during a recording. */
    private fun drivenCommand(command: Pair<Int, Int>, t: Telemetry): Pair<Int, Int> {
        val trace = state.value.driven
        val x = t.x; val y = t.y; val heading = t.heading
        val target = if (trace == null || trace.paused || x == null || y == null || heading == null ||
            !DrivenRetrace.straightBack(command.first, command.second, Commands.JOYSTICK_MAX_ANGULAR)) null
            else DrivenRetrace.target(trace.points, Point(x, y))
        if (target == null || heading == null || x == null || y == null) { retracing = false; retracePivoting = false; return command }
        if (!retracing) event("driven_retrace", tr("Joystick held back: retracing the recorded path, erasing it", "Joystick tenu en arrière : retour sur le tracé enregistré, qui s'efface"))
        retracing = true
        val next = DrivenRetrace.command(command.first, heading, Point(x, y), target, retracePivoting, DeadReckoning.DEFAULT_DEGREES_PER_UNIT)
        retracePivoting = next.first == 0
        return next
    }

    /** Input refreshed by the finger; BLE sending at 5 Hz with independent guards. */
    fun beginManualGesture() { manualBlocked = false }

    /**
     * Self-check 25 ignored for a blade-OFF move to a point (sync with the Mammotion app included), bumper and lift clear,
     * wherever the robot stands ([fr.luba.poc.protocol.OffMapLatch.joystickIgnored]). 2026-12-02: the sync of a zone
     * recorded beyond the robot's zones stopped on 25 0.12 m outside Area E, before its planned section beyond the map.
     */
    internal fun offMapLatchIgnored(t: Telemetry): Boolean = OffMapLatch.joystickIgnored(t.selfCheck, host.guardSensors(t.sensorStatus))

    /**
     * Self-check 25 ignored for the joystick, bumper and lift clear, wherever the robot stands
     * ([fr.luba.poc.protocol.OffMapLatch.joystickIgnored]). 2026-10-25, 15:33: rear of the chassis inside a no-go zone
     * after a pivot, back-off impossible, joystick refused: the only way out was forward, by hand. 2026-12-02: the same
     * inside a zone, where the lawn turns to gravel.
     * The raw bumper bits must read clear too: on a robot whose bumper reads "alert" at rest ([fr.luba.poc.protocol.BumperRest],
     * masked by [RobotBle.guardSensors]) the bits cannot show a contact, so 25 may be the only sign of a collision and
     * still refuses the joystick (`RobotBleBumperRestTest`, broken from 1.32.5 to 1.43.23 on such robots only).
     */
    internal fun edgeLatchIgnored(t: Telemetry): Boolean =
        OffMapLatch.joystickIgnored(t.selfCheck, host.guardSensors(t.sensorStatus)) && OffMapLatch.joystickIgnored(t.selfCheck, t.sensorStatus)

    /**
     * Blades on while driving (2026-12-01, "Mow while driving"): same sequence as the blade test, manual mowing mode
     * first, discs only once state 20 is observed, renewed every 500 ms. Since 2026-12-06 (user: the blades should spin
     * up as soon as the box is ticked and stay on; tied to the joystick input they hardly ran at all) they belong to
     * the tick box ([mowSession]), not to the joystick gesture: releasing the joysticks only stops the wheels. Unticking,
     * STOP, any guard, leaving the page or the supervision lapsing (30 s without input while the blades turn) gives the
     * verified blade OFF.
     */
    private var manualBladesOn = false
    private var mowJob: Job? = null
    private val mowing get() = mowJob?.isActive == true
    /** Blades on by "Mow while driving": their running state (1) is expected, any other blade state still stops ([NavTest] mowing rule). */
    private fun expectedBlades(sensors: Int?): Int? =
        if (sensors != null && manualBladesOn && (sensors shr 9) and 7 == 1) sensors and (7 shl 9).inv() else sensors
    fun setManualMowing(on: Boolean) {
        if (on == state.value.manualMowing) return
        if (!on) { stopMowSession(tr("Mow while driving unticked", "Tondre en pilotant décoché")); return }
        // The tick counts as an input: the 30 s without input with the blades on start from here.
        SupervisionLease.shared.renew()
        update { it.copy(manualMowing = true) }
        event("manual_mowing", tr("Mow while driving: on", "Tondre en pilotant : activé"))
        try {
            mowGuard(state.value.telemetry, SystemClock.elapsedRealtime())
        } catch (error: Exception) {
            val text = tr("Blades refused: ${error.message}", "Lames refusées : ${error.message}")
            update { it.copy(manualMowing = false, manualStatus = text) }
            event("manual_mowing", text); manualFault(text); return
        }
        mowJob = host.viewModelScope.launch { mowSession() }
    }

    /** Conditions for the blades to turn, checked at the tick (all at once, [mowMajorGuard] and [mowTransientFault]). */
    private fun mowGuard(t: Telemetry, now: Long) {
        mowMajorGuard(t)
        mowTransientFault(t, now)?.let { error(it) }
    }

    /**
     * Major problems: the blades stop at once (2026-12-18, user: blades keep spinning unless there is a major problem).
     * Supervision, another run, battery floor, blades in an unexpected state, a collision or positioning lock, bumper.
     */
    private fun mowMajorGuard(t: Telemetry) {
        val robotName = state.value.selected?.name
        check(ModelSupport.motionValidated(robotName)) { tr("Mowing while driving needs a validated model", "Tondre en pilotant demande un modèle validé") }
        check(SupervisionLease.shared.active) { tr("Tick \"I am supervising the robot\" first (it lapses after 5 minutes without input)",
            "Cochez d'abord « Je supervise le robot » (expire après 5 minutes sans action)") }
        check(!state.value.taskStopPending && !state.value.robotRoute.running && !state.value.mowing.active && !state.value.navTest.running &&
            !state.value.teach.running && !state.value.borderFrontal.running && !state.value.campaign.running && !state.value.bladeTestActive &&
            !state.value.mapLoading && heightTarget == null && (!bladeMayBeOn || manualBladesOn) && !bladeOffPending) {
            tr("Finish the mission or test in progress", "Terminer la mission ou l'essai en cours") }
        check((t.battery ?: 100) > BLADE_BATTERY_FLOOR) { tr("Battery ≤$BLADE_BATTERY_FLOOR %", "Batterie ≤$BLADE_BATTERY_FLOOR %") }
        val sensors = expectedBlades(t.sensorStatus)
        check(sensors == null || sensors and (7 shl 9) == 0) { tr("Unexpected active blades", "Lames actives inattendues") }
        check(SelfCheck.joystickAllowed(t.selfCheck) || edgeLatchIgnored(t)) { SelfCheck.refusal(t.selfCheck) }
        check(!TeachSafety.bumperHealthAlert(host.guardSensors(t.sensorStatus))) {
            BumperRest.refusal(host.guardSensors(t.sensorStatus), ModelSupport.motionValidated(robotName)) }
    }

    /**
     * Temporary problems (link stall, late robot state, write queue backed up, robot briefly out of manual mode): the
     * wheels stop, the blades keep turning, and only a fault lasting [MOW_TRANSIENT_GRACE_MS] stops them. Null when none.
     */
    private fun mowTransientFault(t: Telemetry, now: Long): String? = when {
        !state.value.ready || closing || !log.healthy -> tr("Link unavailable", "Liaison indisponible")
        devicePrevious == 0L || now - devicePrevious !in 0..2000 -> tr("Robot state missing or stale", "État robot absent ou périmé")
        t.battery == null -> tr("Battery unknown", "Batterie inconnue")
        t.sensorStatus == null -> tr("Sensors missing", "Capteurs absents")
        queue.size > 4 -> tr("BLE queue saturated", "File BLE saturée")
        t.robotState !in listOf(11, 20) -> tr("Robot not ready (state ${t.robotState})", "Robot non prêt (état ${t.robotState})")
        else -> null
    }

    /** Blades kept turning while the box stays ticked: manual mowing mode, then the discs once state 20 is seen, every 500 ms. */
    private suspend fun mowSession() {
        var modeAt = 0L
        var troubleSince = 0L
        try {
            update { it.copy(manualStatus = tr("Blades starting — untick \"Mow while driving\" to stop them", "Démarrage des lames — décochez « Tondre en pilotant » pour les arrêter")) }
            while (state.value.manualMowing) {
                val now = SystemClock.elapsedRealtime(); val t = state.value.telemetry
                mowMajorGuard(t)
                // A temporary fault stops the wheels (the joystick's own checks) but not the blades, unless it lasts.
                val trouble = mowTransientFault(t, now)
                if (trouble == null) { if (troubleSince != 0L) event("manual_blades_glitch_end", tr("Temporary fault over, blades kept on", "Défaut temporaire terminé, lames maintenues"),
                    mapOf("ms" to now - troubleSince)); troubleSince = 0L }
                else {
                    if (troubleSince == 0L) { troubleSince = now; event("manual_blades_glitch", tr("Temporary fault, blades kept on: $trouble", "Défaut temporaire, lames maintenues : $trouble")) }
                    check(now - troubleSince <= MOW_TRANSIENT_GRACE_MS) { trouble }
                }
                // Blades turning: the supervision lasts 30 s after the last input instead of 5 minutes.
                val lease = SupervisionLease.shared
                // The robot being driven by a joystick right now counts as input, whatever path the setpoints take: the
                // 30 s run from the last joystick input, never from the blade start (2026-12-17, user: the blades stopped
                // after 30 s while being driven).
                if (state.value.manualActive && now - manualInputAt <= 1000) lease.renew()
                val idle = lease.idleMs() ?: 0L
                if (idle > SupervisionLease.BLADES_DURATION_MS) {
                    event("manual_blades_idle", tr("Blades on without joystick input", "Lames en marche sans action joystick"),
                        mapOf("idleMs" to idle, "sinceInputMs" to (now - manualInputAt), "manualActive" to state.value.manualActive))
                    lease.set(false)
                    error(tr("no joystick input for 30 s with the blades on, supervision unticked", "aucune action joystick pendant 30 s lames en marche, supervision décochée"))
                }
                if (trouble == null && now >= modeAt) {
                    val discs = t.robotState == 20
                    if (discs && !manualBladesOn) { manualBladesOn = true; bladeMayBeOn = true
                        update { it.copy(manualStatus = tr("Blades on — untick \"Mow while driving\" to stop them", "Lames en marche — décochez « Tondre en pilotant » pour les arrêter")) }
                        event("manual_blades_on", tr("Mow while driving: blades on", "Tondre en pilotant : lames en marche"), mapOf("heightMm" to host.holdHeightMm())) }
                    host.send(commands.manualMow(1, if (discs) 1 else 0, host.holdHeightMm()), if (discs) "MANUAL_MOW_KEEPALIVE" else "MANUAL_MOW_MODE", periodic = true)
                    modeAt = now + 500
                }
                delay(200.milliseconds)
            }
        } catch (cancel: CancellationException) { throw cancel }
        catch (error: Exception) {
            val reason = tr("Blades stopped: ${error.message}", "Lames arrêtées : ${error.message}")
            mowJob = null
            // Blades only ever turn under supervision: their stop pops up even after the 30 s idle unticked it.
            if (state.value.manualActive) manualInterrupted(reason) else { stopMowSession(reason); manualFault(reason, always = true) }
        }
    }

    /** Ends "Mow while driving": the verified blade OFF (or the mode left if the discs never started), box unticked. */
    private fun stopMowSession(reason: String, sendOff: Boolean = true) {
        val job = mowJob; mowJob = null
        val ticked = state.value.manualMowing
        if (job == null && !ticked && !manualBladesOn) return
        job?.cancel()
        update { it.copy(manualMowing = false) }
        val ready = sendOff && state.value.ready && !closing
        if (manualBladesOn) {
            manualBladesOn = false
            if (ready) { host.purgeQueuedCommands(); host.blades.stopManualBlades(tr("$reason — blades OFF", "$reason — lames OFF"), host.holdHeightMm()) }
        } else if (job != null && ready && !state.value.manualActive) host.send(commands.manualBlades(false, host.holdHeightMm()), "MANUAL_MOW_EXIT_MODE")
        event("manual_mowing", tr("Mow while driving: off ($reason)", "Tondre en pilotant : désactivé ($reason)"))
    }

    /**
     * Curvature (1/m, left positive) of a forward joystick command, with this robot's motion gains when calibrated:
     * positive angular turns counterclockwise. Null when not driving forward (pivot or reverse: the camera faces forward).
     */
    private fun curvature(linear: Int, angular: Int): Double? {
        if (linear <= 0) return null
        // Read without logging: called on every joystick move (it logged "calibration reused" ~10 times a second).
        val gains = host.calibration.saved(log = false) ?: fr.luba.poc.simulation.DeadReckoning.Calibration(
            fr.luba.poc.simulation.DeadReckoning.DEFAULT_METERS_PER_UNIT, fr.luba.poc.simulation.DeadReckoning.DEFAULT_DEGREES_PER_UNIT)
        val k = ARC_YAW_RATIO * Math.toRadians(angular * gains.degreesPerUnit) / (linear * gains.metersPerUnit)
        return k.coerceIn(-MAX_ARC_CURVATURE, MAX_ARC_CURVATURE)
    }

    fun manualInput(linear: Int, angular: Int): Boolean {
        if (state.value.robotRoute.running) return false
        // Finger kept on the joystick after a stop: not a fault, no pop-up.
        val blocked = manualBlocked
        try {
            check(!manualBlocked) { tr("New joystick press required", "Nouvel appui joystick requis") }
            // Watching a mowing run by the gateway: this phone writes nothing to the robot, the joystick did nothing and said
            // nothing (2026-12-20, after a STOP). The gateway is asked to stop and hand the robot back.
            if (host.handover.watching) {
                host.handover.control(fr.luba.poc.gateway.MissionControl.STOP)
                error(tr("Mowing run by the gateway: it is being stopped so this phone can drive the robot, try again in a few seconds",
                    "Tonte menée par la passerelle : arrêt en cours pour que ce téléphone pilote le robot, réessayer dans quelques secondes"))
            }
            check(linear in -Commands.JOYSTICK_MAX_LINEAR..Commands.JOYSTICK_MAX_LINEAR &&
                angular in -Commands.JOYSTICK_MAX_ANGULAR..Commands.JOYSTICK_MAX_ANGULAR) { tr("Joystick out of bounds", "Joystick hors limites") }
            val t = state.value.telemetry
            check(!state.value.taskStopPending && state.value.ready && !closing && log.healthy && !state.value.mowing.active &&
                !state.value.navTest.running && !state.value.teach.running && !state.value.borderFrontal.running && !state.value.campaign.running &&
                !state.value.bladeTestActive && !state.value.mapLoading && heightTarget == null &&
                // A back-off ("Unblock", collision lock) drives the robot itself: the joystick would interleave its setpoints.
                !state.value.backOffPending && !state.value.unlockPending &&
                (!bladeMayBeOn || manualBladesOn) && !bladeOffPending) { tr("Finish the mission or test in progress", "Terminer la mission ou l'essai en cours") }
            val robotName = state.value.selected?.name
            check(ModelTrial.testAllowed(robotName, SystemClock.elapsedRealtime())) { tr("LUBA 2 required (or model trial armed)", "LUBA 2 requis (ou essai du modèle armé)") }
            // 20: manual mode kept by the previous gesture for bumper detection (released a moment ago).
            if (t.robotState in NavConfig.DRAW_STATES) host.cancelOrphanRecording()
            check(t.robotState !in NavConfig.DRAW_STATES) { tr("Robot still recording an outline (state ${t.robotState}): recording being abandoned, try again in a few seconds",
                "Robot encore en enregistrement de contour (état ${t.robotState}) : abandon en cours, réessayer dans quelques secondes") }
            check(t.robotState in listOf(11,20)) { tr("Robot not ready (state ${t.robotState})", "Robot non prêt (état ${t.robotState})") }
            val failure = TeachSafety.tickFailure(if (devicePrevious == 0L) null else SystemClock.elapsedRealtime()-devicePrevious,
                t.battery,expectedBlades(t.sensorStatus),JOYSTICK_BATTERY_FLOOR)
            check(failure == null) { failure ?: tr("State unavailable", "État indisponible") }
            // Beyond the mapped zones or at a no-go zone, 25 does not prevent driving freely ([edgeLatchIgnored]); nor does a
            // positioning condition (41 weak satellite signal, 2026-10-22): the joystick does not need RTK and brings the robot under open sky.
            check(SelfCheck.joystickAllowed(t.selfCheck) || edgeLatchIgnored(t)) { SelfCheck.refusal(t.selfCheck) }
            check(!TeachSafety.bumperHealthAlert(host.guardSensors(t.sensorStatus))) {
                BumperRest.refusal(host.guardSensors(t.sensorStatus), ModelSupport.motionValidated(robotName)) }
            // Model trial: joystick bounded to the trial ceilings (low speed).
            manualCommand = ModelTrial.joystick(robotName, linear, angular); manualInputAt = SystemClock.elapsedRealtime()
            if (manualCommand.first != 0) manualLastLinear = manualCommand.first
            fr.luba.poc.camera.JoystickPath.curvature = curvature(manualCommand.first, manualCommand.second)
            if (manualJob == null) {
                val trial = !ModelSupport.motionValidated(robotName)
                update { it.copy(manualActive = true, manualStatus = if (trial) tr("Model trial: low-speed control — release to stop", "Essai du modèle : pilotage lent — relâchez pour arrêter")
                    else if (mowing) tr("Mowing while driving — release to stop the robot; untick \"Mow while driving\" to stop the blades", "Tonte en pilotant — relâchez pour arrêter le robot ; décochez « Tondre en pilotant » pour arrêter les lames")
                    else tr("Control active — release to stop", "Pilotage actif — relâchez pour arrêter")) }
                startedAt = Clock.now()
                event("manual_start", tr("Joystick control, blades OFF", "Pilotage joystick, lames OFF"), if (trial) mapOf("modelTrial" to true, "robotName" to robotName,
                    "maxLinear" to ModelTrial.MAX_LINEAR, "maxAngular" to ModelTrial.MAX_ANGULAR) else emptyMap())
                manualJob = host.viewModelScope.launch {
                    // Bumper contact: the LUBA 2 only gives code 1014 on a read of its error history (CollisionLatch). Read
                    // every 500 ms while driving, like routes do; before 2026-10-22 nothing read it during the joystick, so a
                    // contact was never seen (or ended as "Wheels commanded without progress").
                    var errorsAt = 0L
                    // The LUBA 2 only publishes the bumper contact (-1014) in manual mowing mode (state 20), never while
                    // driven in ready mode (11): Fold log of 2026-10-22 16:48-16:49, joystick and approach against the
                    // bumper in state 11, error history unchanged. Manual mode with blades OFF, renewed every 500 ms.
                    var bumperModeAt = 0L
                    manualBumperMode = true
                    try {
                        while (state.value.manualActive) {
                            val now = SystemClock.elapsedRealtime(); val currentTelemetry = state.value.telemetry
                            check(now-manualInputAt <= 500) { tr("Joystick input stale", "Entrée joystick périmée") }
                            check(ModelTrial.testAllowed(state.value.selected?.name, now)) { tr("Model trial ended", "Essai du modèle terminé") }
                            val guard = TeachSafety.tickFailure(if (devicePrevious == 0L) null else now-devicePrevious,
                                currentTelemetry.battery,expectedBlades(currentTelemetry.sensorStatus),JOYSTICK_BATTERY_FLOOR)
                            // Precise reason in the log: on 10-14, "Protection / incompatible robot state" did not say that
                            // the robot had just published self-check 25.
                            check(guard == null) { guard ?: "" }
                            check(SelfCheck.joystickAllowed(currentTelemetry.selfCheck) || edgeLatchIgnored(currentTelemetry)) {
                                SelfCheck.refusal(currentTelemetry.selfCheck) }
                            check(!TeachSafety.bumperHealthAlert(host.guardSensors(currentTelemetry.sensorStatus))) {
                                BumperRest.refusal(host.guardSensors(currentTelemetry.sensorStatus), ModelSupport.motionValidated(state.value.selected?.name)) +
                                    tr(" (sensors ${currentTelemetry.sensorStatus})", " (capteurs ${currentTelemetry.sensorStatus})") }
                            check(currentTelemetry.robotState in listOf(11,20)) { tr("Incompatible robot state (${currentTelemetry.robotState})", "État robot incompatible (${currentTelemetry.robotState})") }
                            check(state.value.ready && !closing && log.healthy) { tr("Link unavailable", "Liaison indisponible") }
                            check(queue.size <= 4) { tr("BLE queue saturated", "File BLE saturée") }
                            // 2026-12-09: sent only on an empty queue, the joystick waited behind the bumper-mode and
                            // error reads whenever the gateway wrote slowly (300-1200 ms): no setpoint for up to 4 s,
                            // the robot stopped, then surged on the next one. Now one joystick setpoint is always pending,
                            // and the reads only go out when nothing else waits, so they never queue ahead of it.
                            if (!MotionSetpoints.periodicPending(queue, current, "MANUAL_JOYSTICK") { (it as? RobotBle.Operation.Write)?.label }) {
                                val sent = drivenCommand(manualCommand, currentTelemetry)
                                host.send(commands.movement(sent.first, sent.second), "MANUAL_JOYSTICK")
                            }
                            // Slow link (gateway writes of 400-550 ms, 2026-12-09 14:13): the reads every 1.5 s, not 0.5 s,
                            // so the joystick gets most of the write slots.
                            val readGap = if (host.lastWriteLatencyMs >= SLOW_WRITE_MS) 1500L else 500L
                            val idle = queue.none { (it as? RobotBle.Operation.Write)?.label != "MANUAL_JOYSTICK" }
                            // Mow while driving: the blade session sends the manual mowing mode itself ([mowSession]).
                            if (idle && !mowing && now >= bumperModeAt && currentTelemetry.robotState in listOf(11, 20) && !bladeMayBeOn) {
                                host.send(commands.manualMow(1, 0, host.holdHeightMm()), "MANUAL_BUMPER_MODE", periodic = true)
                                bumperModeAt = now + readGap }
                            else if (idle && now >= errorsAt) { host.send(commands.errorQuery(), "MANUAL_ERRORS", periodic = true); errorsAt = now + readGap }
                            delay(200.milliseconds)
                        }
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (error: Exception) { manualInterrupted(error.message ?: tr("Control interrupted", "Pilotage interrompu")) }
                }
            }
            return true
        } catch (error: Exception) {
            // Refused while driving (finger still on the joystick): a collision protection is handled like in the loop.
            if (state.value.manualActive && ManualContact.suspected(state.value.telemetry.selfCheck, host.guardSensors(state.value.telemetry.sensorStatus))) {
                manualInterrupted(error.message ?: tr("Control interrupted", "Pilotage interrompu"))
                return false
            }
            // The wheels stop; the blades are the blade session's to stop ([mowSession]): a refused joystick input
            // (finger still down after a release, a late robot state) is no reason to stop them (2026-12-18, user).
            stopManual(tr("Control refused: ${error.message}", "Pilotage refusé : ${error.message}"), keepBlades = true)
            val text = tr("Control refused: ${error.message}", "Pilotage refusé : ${error.message}")
            update { it.copy(manualStatus = text, manualError = if (blocked || !supervised()) it.manualError else it.manualError ?: text) }
            return false
        }
    }

    /**
     * Joystick stopped by a guard while driving. Collision lock (25) or bumper alert: probably an object touched, the
     * obstacle sheet opens; the lock alone replaces the critical alert, bumper / lift bits keep it (lift possible).
     */
    private fun manualInterrupted(reason: String) {
        val live = state.value.telemetry
        val sensors = host.guardSensors(live.sensorStatus)
        val contact = ManualContact.suspected(live.selfCheck, sensors)
        if (!contact || TeachSafety.bumperHealthAlert(sensors)) {
            if (!contact && host.alerts.linkCaused(reason)) host.alerts.linkStop(reason)
            else host.alerts.alert(AlertKind.UNEXPECTED_STOP, Severity.CRITICAL, reason)
        }
        // Wheels stopped; the blades only with a probable contact or bumper alert, otherwise their session decides
        // (major problems at once, temporary ones only if they last: 2026-12-18, user).
        stopManual(reason, keepBlades = !contact && !TeachSafety.bumperHealthAlert(sensors))
        // A contact opens the obstacle sheet instead.
        if (!contact) { manualFault(reason); return }
        manualContactUntil = SystemClock.elapsedRealtime() + ManualContact.GRACE_MS
        if (state.value.ready && !closing) host.send(commands.errorQuery(), "MANUAL_CONTACT_ERRORS")
        difficulties.recordManualContact(null)
    }

    /** Status shown before the wheels started slipping, put back once they grip. */
    private var statusBeforeSlip: String? = null

    /**
     * Wheels turning without moving the robot forward while it is driven by hand ([reason], null: not the case): said in
     * the status line, never a stop. 2027-01-01: on long grass the wheels slipped, and each time the joystick ended with
     * a critical "lifted or stuck" alert. The robot's own lift sensors, the bumper and the collision lock still stop it.
     */
    fun slipping(reason: String?, progress: Double?) {
        val before = statusBeforeSlip
        if (reason == null) {
            // No measure (joystick just pressed or reversed): nothing to say either way.
            if (before != null && progress != null) { statusBeforeSlip = null; update { it.copy(manualStatus = before) } }
            return
        }
        if (before != null) return
        statusBeforeSlip = state.value.manualStatus
        update { it.copy(manualStatus = tr("Wheels slipping: the robot hardly moves", "Roues qui patinent : le robot n'avance presque pas")) }
        event("manual_slipping", reason, mapOf("x" to state.value.telemetry.x, "y" to state.value.telemetry.y))
        difficulties.recordDifficulty(DifficultyKind.SLIP, reason)
    }

    /** Joystick stopped by a fault: pop-up over the joysticks, the status note below them being out of sight (2026-12-01). */
    fun manualFault(reason: String, always: Boolean = false) { if (always || supervised()) update { it.copy(manualError = it.manualError ?: reason) } }

    /**
     * Someone is at the joysticks ("I am supervising the robot" ticked, [SupervisionLease]). Otherwise a refusal or a stop
     * is no pop-up, only the status line and the log (2026-12-06, user: the pop-ups "don't matter unless the mower is
     * actively being moved about"; the robot was driven over adb, [fr.luba.poc.diagnostics.AdbDriveReceiver]).
     */
    private fun supervised(): Boolean = SupervisionLease.shared.active
    fun acknowledgeManualError() = update { it.copy(manualError = null) }

    /** Joystick drove in manual mode with blades OFF (bumper detection): left on release. */
    private var manualBumperMode = false

    /**
     * Stops the joystick. [keepBlades]: a plain release of the joysticks, the wheels stop and "Mow while driving" keeps
     * the blades turning; every other stop (STOP button, guard, leaving the page, link) ends the blades too.
     */
    fun stopManual(reason: String = tr("Joystick released", "Joystick relâché"), sendStop: Boolean = true, keepBlades: Boolean = false) {
        manualBlocked = true
        val active = state.value.manualActive
        statusBeforeSlip = null
        manualJob?.cancel(); manualJob = null; manualCommand = 0 to 0; fr.luba.poc.camera.JoystickPath.curvature = null; retracing = false; retracePivoting = false
        // Blades on: the verified OFF (OFF, zero speed, fresh OFF state awaited, STOP if not confirmed within 5 s). Without
        // sendStop the caller's STOP already writes the blade OFF ([RobotBle.requestStop], bladeMayBeOn).
        val bladesKept = keepBlades && mowing
        if (!bladesKept) stopMowSession(reason, sendStop)
        if (!active) return
        update { it.copy(manualActive = false, manualStatus = if (bladesKept) tr("$reason — robot stopped, blades still on", "$reason — robot arrêté, lames toujours en marche")
            else tr("$reason — stop requested", "$reason — arrêt demandé")) }
        if (bladesKept) {
            // The manual mowing mode stays (the blade session renews it): zero speed only, no STOP that would end it.
            if (sendStop && state.value.ready && !closing) { host.purgeQueuedCommands(); host.send(commands.movement(0, 0), "MANUAL_RELEASE_BLADES_ON") }
            manualBumperMode = false
            event("manual_stop", reason, mapOf("bladesOn" to true)); return
        }
        if (bladeMayBeOn && bladeOffPending) { manualBumperMode = false; event("manual_stop", reason); return }
        if (sendStop && state.value.ready && !closing) {
            host.purgeQueuedCommands(); host.send(commands.stop(), "MANUAL_STOP")
            // Leaves the manual mode used for bumper detection (blades already OFF).
            if (manualBumperMode) host.send(commands.manualBlades(false, host.holdHeightMm()), "MANUAL_EXIT_MODE")
        }
        manualBumperMode = false
        event("manual_stop", reason)
    }
}

/**
 * Turn rate while driving forward against the pivot rate the gains are learnt from: 2026-12-20, full forward with full
 * left/right (300, 135) drove a curve of about 0.6 /m (1.7 m radius) where the gains gave 0.98 /m, so the wheel-path
 * overlay bent much more than the robot ([fr.luba.poc.camera.WheelPathOverlay]).
 */
private const val ARC_YAW_RATIO = 0.6
/** Tightest curve drawn (1/m): almost a pivot, the side lines would only hook back over the picture. */
private const val MAX_ARC_CURVATURE = 1.0 / 0.35
