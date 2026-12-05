@file:Suppress("DEPRECATION")
package fr.luba.poc.ble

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
        /** Blades on while driving: same floor as the blade test ([BladeController]). */
        const val BLADE_BATTERY_FLOOR = 30
    }

    private var manualJob: Job? = null
    private var manualCommand = 0 to 0
    private var manualInputAt = 0L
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
     * recorded beyond the robot's zones stopped on 25 0.12 m outside Big shed, before its planned section beyond the map.
     */
    internal fun offMapLatchIgnored(t: Telemetry): Boolean = OffMapLatch.joystickIgnored(t.selfCheck, host.guardSensors(t.sensorStatus))

    /**
     * Self-check 25 ignored for the joystick, bumper and lift clear, wherever the robot stands
     * ([fr.luba.poc.protocol.OffMapLatch.joystickIgnored]). 2026-10-25, 15:33: rear of the chassis inside a no-go zone
     * after a pivot, back-off impossible, joystick refused: the only way out was forward, by hand. 2026-12-02: the same
     * inside a zone, where the lawn turns to gravel.
     */
    internal fun edgeLatchIgnored(t: Telemetry): Boolean = OffMapLatch.joystickIgnored(t.selfCheck, host.guardSensors(t.sensorStatus))

    /**
     * Blades on while driving (2026-12-01, "Mow while driving"): same sequence as the blade test, manual mowing mode
     * first, discs only once state 20 is observed, renewed every 500 ms; on release or any stop, the verified blade OFF.
     */
    private var manualBladesOn = false
    /** Blades on by "Mow while driving": their running state (1) is expected, any other blade state still stops ([NavTest] mowing rule). */
    private fun expectedBlades(sensors: Int?): Int? =
        if (sensors != null && manualBladesOn && (sensors shr 9) and 7 == 1) sensors and (7 shl 9).inv() else sensors
    fun setManualMowing(on: Boolean) {
        if (on == state.value.manualMowing || (on && state.value.manualActive)) return
        update { it.copy(manualMowing = on) }
        event("manual_mowing", if (on) tr("Mow while driving: on", "Tondre en pilotant : activé") else tr("Mow while driving: off", "Tondre en pilotant : désactivé"))
    }

    fun manualInput(linear: Int, angular: Int): Boolean {
        if (state.value.robotRoute.running) return false
        // Finger kept on the joystick after a stop: not a fault, no pop-up.
        val blocked = manualBlocked
        try {
            check(!manualBlocked) { tr("New joystick press required", "Nouvel appui joystick requis") }
            check(linear in -Commands.JOYSTICK_MAX_LINEAR..Commands.JOYSTICK_MAX_LINEAR &&
                angular in -Commands.JOYSTICK_MAX_ANGULAR..Commands.JOYSTICK_MAX_ANGULAR) { tr("Joystick out of bounds", "Joystick hors limites") }
            val t = state.value.telemetry
            check(!state.value.taskStopPending && state.value.ready && !closing && log.healthy && !state.value.mowing.active &&
                !state.value.navTest.running && !state.value.teach.running && !state.value.borderFrontal.running && !state.value.campaign.running &&
                !state.value.bladeTestActive && !state.value.mapLoading && heightTarget == null &&
                (!bladeMayBeOn || manualBladesOn) && !bladeOffPending) { tr("Finish the mission or test in progress", "Terminer la mission ou l'essai en cours") }
            if (state.value.manualMowing && !state.value.manualActive) {
                check(ModelSupport.motionValidated(state.value.selected?.name)) { tr("Mowing while driving needs a validated model", "Tondre en pilotant demande un modèle validé") }
                check((t.battery ?: 0) > BLADE_BATTERY_FLOOR) { tr("Battery ≤$BLADE_BATTERY_FLOOR %: mowing while driving refused", "Batterie ≤$BLADE_BATTERY_FLOOR % : tonte en pilotant refusée") }
            }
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
            if (manualJob == null) {
                val trial = !ModelSupport.motionValidated(robotName)
                update { it.copy(manualActive = true, manualStatus = if (trial) tr("Model trial: low-speed control — release to stop", "Essai du modèle : pilotage lent — relâchez pour arrêter")
                    else if (state.value.manualMowing) tr("Mowing while driving — release to stop the robot and the blades", "Tonte en pilotant — relâchez pour arrêter le robot et les lames")
                    else tr("Control active — release to stop", "Pilotage actif — relâchez pour arrêter")) }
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
                            if (current == null && queue.isEmpty()) {
                                val sent = drivenCommand(manualCommand, currentTelemetry)
                                host.send(commands.movement(sent.first, sent.second), "MANUAL_JOYSTICK")
                            }
                            if (manualBladesOn) check((currentTelemetry.battery ?: 0) > BLADE_BATTERY_FLOOR) { tr("Battery ≤$BLADE_BATTERY_FLOOR %: blades stopped", "Batterie ≤$BLADE_BATTERY_FLOOR % : lames arrêtées") }
                            if (now >= bumperModeAt && currentTelemetry.robotState in listOf(11, 20) && (!bladeMayBeOn || manualBladesOn)) {
                                // Mow while driving: discs once the manual mowing mode (20) is observed, never before.
                                val discs = state.value.manualMowing && currentTelemetry.robotState == 20
                                if (discs && !manualBladesOn) { manualBladesOn = true; bladeMayBeOn = true
                                    event("manual_blades_on", tr("Mow while driving: blades on", "Tondre en pilotant : lames en marche"), mapOf("heightMm" to host.holdHeightMm())) }
                                host.send(commands.manualMow(1, if (discs) 1 else 0, host.holdHeightMm()), if (discs) "MANUAL_MOW_KEEPALIVE" else "MANUAL_BUMPER_MODE", periodic = true)
                                bumperModeAt = now + 500 }
                            if (now >= errorsAt) { host.send(commands.errorQuery(), "MANUAL_ERRORS", periodic = true); errorsAt = now + 500 }
                            delay(200)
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
            stopManual(tr("Control refused: ${error.message}", "Pilotage refusé : ${error.message}"))
            val text = tr("Control refused: ${error.message}", "Pilotage refusé : ${error.message}")
            update { it.copy(manualStatus = text, manualError = if (blocked) it.manualError else it.manualError ?: text) }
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
            if (!contact && host.alerts.linkCaused()) host.alerts.linkStop(reason)
            else host.alerts.alert(AlertKind.UNEXPECTED_STOP, Severity.CRITICAL, reason)
        }
        stopManual(reason)
        // A contact opens the obstacle sheet instead.
        if (!contact) { manualFault(reason); return }
        manualContactUntil = SystemClock.elapsedRealtime() + ManualContact.GRACE_MS
        if (state.value.ready && !closing) host.send(commands.errorQuery(), "MANUAL_CONTACT_ERRORS")
        difficulties.recordManualContact(null)
    }

    /** Joystick stopped by a fault: pop-up over the joysticks, the status note below them being out of sight (2026-12-01). */
    fun manualFault(reason: String) = update { it.copy(manualError = it.manualError ?: reason) }
    fun acknowledgeManualError() = update { it.copy(manualError = null) }

    /** Joystick drove in manual mode with blades OFF (bumper detection): left on release. */
    private var manualBumperMode = false

    fun stopManual(reason: String = tr("Joystick released", "Joystick relâché"), sendStop: Boolean = true) {
        manualBlocked = true
        val active = state.value.manualActive
        manualJob?.cancel(); manualJob = null; manualCommand = 0 to 0; retracing = false; retracePivoting = false
        if (!active) return
        update { it.copy(manualActive = false, manualStatus = tr("$reason — stop requested", "$reason — arrêt demandé")) }
        if (manualBladesOn) {
            // Blades on: the verified OFF (OFF, zero speed, fresh OFF state awaited, STOP if not confirmed within 5 s). Without
            // sendStop the caller's STOP already writes the blade OFF ([RobotBle.requestStop], bladeMayBeOn).
            manualBladesOn = false; manualBumperMode = false
            if (sendStop && state.value.ready && !closing) { host.purgeQueuedCommands(); host.blades.stopManualBlades(tr("$reason — blades OFF", "$reason — lames OFF"), host.holdHeightMm()) }
            event("manual_stop", reason); return
        }
        if (sendStop && state.value.ready && !closing) {
            host.purgeQueuedCommands(); host.send(commands.stop(), "MANUAL_STOP")
            // Leaves the manual mode used for bumper detection (blades already OFF).
            if (manualBumperMode) host.send(commands.manualBlades(false, host.holdHeightMm()), "MANUAL_EXIT_MODE")
        }
        manualBumperMode = false
        event("manual_stop", reason)
    }
}
