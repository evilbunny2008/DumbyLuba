@file:Suppress("DEPRECATION")
package fr.luba.poc.ble

import fr.luba.poc.autonomy.WheelStall
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import fr.luba.poc.Clock
import fr.luba.poc.autonomy.TurnStart
import fr.luba.poc.alerts.*
import fr.luba.poc.autonomy.GatewayDetachment
import fr.luba.poc.camera.ObstaclePhotoRequest
import fr.luba.poc.diagnostics.*
import fr.luba.poc.difficulty.DifficultyClassifier
import fr.luba.poc.gateway.EMERGENCY_STOP_EVENT
import fr.luba.poc.gateway.GatewayHealthStore
import fr.luba.poc.gateway.GatewayHealthText
import fr.luba.poc.gateway.GatewayProtocol
import fr.luba.poc.gateway.GatewayStartReport
import fr.luba.poc.gateway.GatewayStopReport
import fr.luba.poc.gateway.GatewayWireText
import fr.luba.poc.vision.CameraCheck
import fr.luba.poc.vision.VisionStopWire
import fr.luba.poc.i18n.I18n
import fr.luba.poc.i18n.tr
import fr.luba.poc.maintenance.BladeMaintenanceSettings
import fr.luba.poc.maintenance.BladeWear
import fr.luba.poc.map.*
import fr.luba.poc.mowing.*
import fr.luba.poc.obstacles.*
import fr.luba.poc.planning.RoutePlanning
import fr.luba.poc.protocol.*
import fr.luba.poc.map.GateSide
import fr.luba.poc.simulation.*
import fr.luba.poc.weather.MowingRainCheck
import fr.luba.poc.weather.WeatherService
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalTime
import java.util.Date
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Local alerts: robot errors, work window, gateway battery and detachment, route and motion failures.
 *
 * Extracted from [RobotBle] by delegation: the host keeps the shared link and state, this class owns its own
 * state; the forwarders below list what it still reads from the host.
 */
@SuppressLint("MissingPermission")
internal class RobotAlertCenter(private val host: RobotBle) {
    // Host members used here (forwarders keep the moved code unchanged).
    private fun update(block: (RobotUi) -> RobotUi) = host.update(block)
    private fun event(kind: String, text: String, fields: Map<String, Any?> = emptyMap()) = host.event(kind, text, fields)
    private var alertCommunicationExpected
        get() = host.alertCommunicationExpected
        set(value) { host.alertCommunicationExpected = value }
    private var alertDeviceAt: Long?
        get() = host.alertDeviceAt
        set(value) { host.alertDeviceAt = value }
    private var alertLastTelemetryAt
        get() = host.alertLastTelemetryAt
        set(value) { host.alertLastTelemetryAt = value }
    private var alertLinkFault
        get() = host.alertLinkFault
        set(value) { host.alertLinkFault = value }
    private val alertMonitor get() = host.alertMonitor
    private var alertRtkAt: Long?
        get() = host.alertRtkAt
        set(value) { host.alertRtkAt = value }
    private var bladeMayBeOn
        get() = host.bladeMayBeOn
        set(value) { host.bladeMayBeOn = value }
    private var closing
        get() = host.closing
        set(value) { host.closing = value }
    private var devicePrevious
        get() = host.devicePrevious
        set(value) { host.devicePrevious = value }
    private val difficulties get() = host.difficulties
    private var gatt: RobotLink?
        get() = host.gatt
        set(value) { host.gatt = value }
    private val liftGuard get() = host.liftGuard
    private val notifications get() = host.notifications
    private var positionPrevious
        get() = host.positionPrevious
        set(value) { host.positionPrevious = value }
    private var preparationJob: Job?
        get() = host.preparationJob
        set(value) { host.preparationJob = value }
    private var routeIntent: RouteIntent?
        get() = host.routeIntent
        set(value) { host.routeIntent = value }
    private val state get() = host.state
    private var stopPending
        get() = host.stopPending
        set(value) { host.stopPending = value }
    private var workWindowEnding
        get() = host.workWindowEnding
        set(value) { host.workWindowEnding = value }

    /** Return to base on confirmed rain and resume after it ([fr.luba.poc.weather.RainReturn]). */
    internal val rain = RainReturnRunner(host)

    /** Reason of the mission stop requested through [workWindowEnding], robot on the base: rain or end of the working hours. */
    internal fun stopReason(): String = if (rain.stopping) tr("Rain confirmed: robot on the base, mowing resumes after the rain", "Pluie confirmée : robot sur la base, tonte reprise après la pluie")
        else tr("End of the working hours (${WorkWindowSetting.value.label}): robot on the base, mowing to be resumed", "Fin de la plage horaire de travail (${WorkWindowSetting.value.label}) : robot sur la base, tonte à reprendre")

    /** Status of the return of that stop. */
    internal fun stopReturnStatus(): String = if (rain.stopping) tr("Rain confirmed · BLE return · blades OFF", "Pluie confirmée · retour BLE · lames OFF")
        else tr("End of the working hours ${WorkWindowSetting.value.label} · BLE return · blades OFF", "Fin de la plage horaire ${WorkWindowSetting.value.label} · retour BLE · lames OFF")

    /** Stop alerts held while the mowing may resume by itself ([holdDuringResume]). */
    private val heldAlerts = mutableMapOf<AlertKind, Job>()

    /**
     * A stop during a mowing that resumes by itself ([TransientResume], camera pauses) is not worth a critical
     * notification: held [STOP_ALERT_HOLD_MS], longer while an automatic resume is waiting, then dropped if the mowing
     * runs again, posted otherwise. User 2026-12-06: critical notifications for pauses that then resumed (23:21:30
     * camera feed lost 99.6 s, resumed on its own 9 s later).
     */
    /**
     * 2026-12-12, user: "the app shouldn't trigger any notifications until all retries have failed". Every alert raised
     * while the app is still retrying (mowing running and recovering, automatic resume waiting, link reconnecting) is held
     * [STOP_ALERT_HOLD_MS], then as long as a retry is still pending (at most [RETRY_HOLD_MAX_MS]); dropped if the
     * incident is over by then, posted otherwise. Alerts no retry can clear ([IMMEDIATE_ALERTS]) are posted at once.
     */
    private fun holdDuringResume(kind: AlertKind, severity: Severity, detail: String, photo: String?): Boolean {
        // A lost link is retried by the reconnection even when nothing else is running (2026-12-12: "Gateway
        // disconnected" posted for a gateway restart that was back 2 s later): held the same way.
        if (kind in IMMEDIATE_ALERTS || (!retrying() && kind !in OutageAlertSettings.LINK_KINDS)) return false
        val mowing = state.value.robotRoute.running || state.value.autoResumeStatus.isNotBlank()
        synchronized(heldAlerts) {
            heldAlerts.remove(kind)?.cancel()
            heldAlerts[kind] = host.viewModelScope.launch {
                delay(STOP_ALERT_HOLD_MS.milliseconds)
                val until = SystemClock.elapsedRealtime() + RETRY_HOLD_MAX_MS
                while ((retrying() || kind in OutageAlertSettings.LINK_KINDS) && !over(kind, mowing) && SystemClock.elapsedRealtime() < until) {
                    // A link not back after the first hold with no retry pending any more: the reconnection gave up.
                    if (kind in OutageAlertSettings.LINK_KINDS && !retrying()) break
                    delay(1_000.milliseconds)
                }
                synchronized(heldAlerts) { heldAlerts.remove(kind) }
                if (over(kind, mowing)) event("alert_dropped", tr("Alert not notified: recovered by itself (${kind.title})",
                    "Alerte non notifiée : rétablie seule (${kind.title})"), mapOf("kind" to kind.name, "detail" to detail))
                else post(kind, severity, detail, photo)
            }
        }
        return true
    }
    /** The app is still retrying by itself: mowing running (its own recoveries), automatic resume waiting, link coming back. */
    private fun retrying(): Boolean {
        val s = state.value
        return s.robotRoute.running || s.autoResumeStatus.isNotBlank() || host.linkRetryPending()
    }
    /** Incident of [kind] over: link back for a link alert, condition cleared for an outage, the mowing running again. */
    private fun over(kind: AlertKind, mowing: Boolean): Boolean {
        val s = state.value
        if (kind in OutageAlertSettings.LINK_KINDS) return s.ready
        if (kind in OutageAlertSettings.KINDS) return alertMonitor.severity(kind) == null && (!mowing || s.robotRoute.running)
        return mowing && s.robotRoute.running
    }

    internal fun alert(kind: AlertKind, severity: Severity, detail: String = kind.title, photo: String? = null) {
        if (holdDuringResume(kind, severity, detail, photo)) return
        post(kind, severity, detail, photo)
    }

    /**
     * Notification raised by the mowing the gateway runs ([GatewayProtocol.MISSION_ALERT_EVENT]: kind, severity, detail),
     * posted on this watching pilot: the gateway already held it while it retried.
     */
    internal fun mirrored(text: String) {
        if (host.hosting.active) return
        val parts = text.split('|', limit = 3)
        // Incident over on the gateway: its notifications go here too.
        if (parts[0] == RESOLVED) {
            val kinds = parts.getOrElse(1) { "" }.split(',').mapNotNull { runCatching { AlertKind.valueOf(it) }.getOrNull() }
            if (kinds.isNotEmpty()) notifications.resolve(alertRobotId(), kinds.toSet())
            if (kinds.any { it == AlertKind.GATE_OUT || it == AlertKind.GATE_IN }) update { it.copy(gateWaiting = null) }
            return
        }
        val kind = runCatching { AlertKind.valueOf(parts[0]) }.getOrNull() ?: return
        val severity = runCatching { Severity.valueOf(parts.getOrElse(1) { "" }) }.getOrNull() ?: return
        // The gateway waits at the gate: the "Gate open" dialog here too, its answer sent to the gateway
        // ([RobotBle.gateOpened]).
        if (kind == AlertKind.GATE_OUT || kind == AlertKind.GATE_IN)
            update { it.copy(gateWaiting = if (kind == AlertKind.GATE_OUT) GateSide.INSIDE else GateSide.OUTSIDE) }
        // The camera question with its frame, when it is already here ([CameraCheck.mirror]).
        post(kind, severity, parts.getOrElse(2) { kind.title }, if (kind == AlertKind.CAMERA_CHECK) CameraCheck.pending.value?.photo else null)
    }

    private fun post(kind: AlertKind, severity: Severity, detail: String, photo: String?) {
        // Mowing run by this gateway phone: the watching pilots post it, not this phone on the robot.
        if (host.hosting.active) {
            host.hosting.announce(GatewayProtocol.MISSION_ALERT_EVENT, "${kind.name}|${severity.name}|$detail")
            event("alert_to_pilot", tr("Notification sent to the pilot: ${kind.title}", "Notification envoyée au pilote : ${kind.title}"), mapOf("kind" to kind.name))
            return
        }
        if (kind in OutageAlertSettings.KINDS && (!OutageAlertSettings.enabled(host.getApplication()) ||
                (kind == AlertKind.RTK_LOST && !OutageAlertSettings.rtkEnabled(host.getApplication())))) {
            event("alert_muted", tr("Outage alert not notified (turned off): ${kind.title}", "Alerte de coupure non notifiée (désactivée) : ${kind.title}"),
                mapOf("kind" to kind.name, "severity" to severity.name, "detail" to detail))
            return
        }
        event("alert_posted", tr("Notification posted: ${kind.title}", "Notification publiée : ${kind.title}"),
            mapOf("kind" to kind.name, "severity" to severity.name, "detail" to detail))
        val ui = state.value
        val known = ui.lastKnown?.takeIf { ui.selected == null || it.robotId == ui.selected.address }
        val point = known?.last
        val position = point?.let { tr("x=%.2f m, y=%.2f m · %s (last FIX)", "x=%.2f m, y=%.2f m · %s (dernier FIX)").format(I18n.locale, it.x, it.y,
            SimpleDateFormat("dd/MM HH:mm:ss", I18n.locale).format(Date(it.at))) }
        notifications.emit(RobotAlert(kind, severity, Clock.now(), AlertContext(
            alertRobotId(), ui.selected?.name ?: known?.robotName ?: "Robot",
            tr("${ui.connection.label} · state ${ui.telemetry.robotState ?: known?.robotState ?: "unknown"} · ${ui.robotRoute.phase}", "${ui.connection.label} · état ${ui.telemetry.robotState ?: known?.robotState ?: "inconnu"} · ${ui.robotRoute.phase}"),
            ui.telemetry.battery ?: known?.battery, position), detail, photo = photo))
    }
    /** Incident over (robot unlocked and mowing again): its notifications are removed ([LocalNotifications.resolve]). */
    internal fun resolve(vararg kinds: AlertKind) {
        synchronized(heldAlerts) { kinds.forEach { heldAlerts.remove(it)?.cancel() } }
        if (host.hosting.active && kinds.isNotEmpty()) host.hosting.announce(GatewayProtocol.MISSION_ALERT_EVENT, "$RESOLVED|${kinds.joinToString(",") { it.name }}")
        notifications.resolve(alertRobotId(), kinds.toSet())
    }
    /** Robot identifier of the alerts (notification tag), as in [alert]. */
    private fun alertRobotId(): String {
        val ui = state.value
        val known = ui.lastKnown?.takeIf { ui.selected == null || it.robotId == ui.selected.address }
        return ui.selected?.address ?: known?.robotId ?: tr("unknown", "inconnu")
    }
    /**
     * Telemetry back after a link outage: the Bluetooth, offline and gateway notifications are removed, no "Link restored"
     * notification (2026-11-30: one more notification per reconnection was tiresome).
     */
    internal fun linkRestored() {
        synchronized(heldAlerts) { OutageAlertSettings.LINK_KINDS.forEach { heldAlerts.remove(it)?.cancel() } }
        if (host.hosting.active) host.hosting.announce(GatewayProtocol.MISSION_ALERT_EVENT, "$RESOLVED|${OutageAlertSettings.LINK_KINDS.joinToString(",") { it.name }}")
        event("alert_resolved", tr("Link back: outage notifications removed", "Liaison revenue : notifications de coupure retirées"))
        notifications.resolve(alertRobotId(), OutageAlertSettings.LINK_KINDS)
    }
    /**
     * "Obstacle encountered" notification for a bumper contact followed by a back-off (local route, move to a point),
     * once the photo is taken or missed: obstacle photo attached in large format if it exists.
     */
    internal fun alertObstacle(request: ObstaclePhotoRequest, outcome: String, photo: File? = null) {
        val where = if (request.x != null && request.y != null)
            tr(" at x=%.2f m, y=%.2f m", " à x=%.2f m, y=%.2f m").format(I18n.locale, request.x, request.y) else ""
        alert(AlertKind.OBSTACLE, Severity.WARNING, tr("Bumper contact (${request.code})$where · $outcome", "Contact pare-chocs (${request.code})$where · $outcome"), photo?.absolutePath)
    }
    /** Activity that moves or may move the robot or spin the blades. */
    /**
     * Start (Unix ms) of the route or map navigation in progress when it is the only movement; 0 otherwise (manual
     * control, mowing or a test: every error stops them).
     */
    /** Robot error "out of a task area or inside a no-go zone". */
    private val OUT_OF_TASK_AREA_CODE = -1100
    /** Age past which a robot-history error no longer stops joystick driving. */
    private val MANUAL_STALE_MS = 60_000L

    private fun motionStartedAt(): Long {
        val s = state.value
        if (s.manualActive || s.mowing.running || s.teach.running || s.silenceTest.running || s.bladeTestActive || s.heightSequence.running) return 0L
        return listOfNotNull(host.routes.routeStartedAt.takeIf { s.robotRoute.running }, host.navStartedAtMs.takeIf { s.navTest.running })
            .filter { it > 0L }.minOrNull() ?: 0L
    }
    internal fun motionActive(): Boolean {
        val s = state.value
        return s.robotRoute.running || s.navTest.running || s.manualActive || s.teach.running || s.silenceTest.running ||
            s.bladeTestActive || s.heightSequence.running || s.mowing.running || bladeMayBeOn ||
            preparationJob?.isActive == true || liftGuard.moving(SystemClock.elapsedRealtime())
    }
    /**
     * Triage of each robot error code according to [RobotErrorCatalog]: label, log, alert and stop.
     * Returns true for lift / bumper codes, which keep their dedicated safety handling.
     */
    /**
     * Error from the robot's history dated before this link, read with its first history ([RobotErrorMonitor.takeEarlier]):
     * shown and logged, never acted on (no stop, no lift handling: it is over).
     */
    internal fun earlierRobotError(error: RobotError) {
        val info = RobotErrorCatalog.describe(error.code)
        update { it.copy(lastRobotError = RobotErrorReport(info, error.source, error.timestamp, Clock.now(), earlier = true)) }
        event("robot_error_earlier", tr("Earlier robot error ${info.summary}", "Erreur robot antérieure ${info.summary}"), mapOf("code" to error.code,
            "source" to error.source, "robotErrorTime" to error.timestamp, "category" to info.category.name, "known" to info.known))
        host.robotErrorShown(info.summary, error.timestamp)
    }

    internal fun triageRobotError(error: RobotError): Boolean {
        val info = RobotErrorCatalog.describe(error.code)
        host.robotErrorShown(info.summary, error.timestamp)
        update { it.copy(lastRobotError = RobotErrorReport(info, error.source, error.timestamp, Clock.now())) }
        DifficultyClassifier.fromErrorCode(error.code)?.let { difficulties.recordDifficulty(it, tr("Robot error ${info.summary}", "Erreur robot ${info.summary}"), code = error.code) }
        if (info.response == RobotErrorResponse.SAFETY) return true
        event("robot_error", tr("Robot error ${info.summary}", "Erreur robot ${info.summary}"), mapOf("code" to error.code, "source" to error.source,
            "robotErrorTime" to error.timestamp, "category" to info.category.name, "response" to info.response.name, "known" to info.known))
        when (info.response) {
            RobotErrorResponse.LOG, RobotErrorResponse.SAFETY -> Unit
            RobotErrorResponse.WARN -> {
                host.status(tr("Robot: ${info.summary}", "Robot : ${info.summary}"))
                alert(AlertKind.ROBOT_ERROR, Severity.WARNING, "${info.summary} — ${info.advice}")
            }
            RobotErrorResponse.STOP -> {
                // Turn refused during gateway tracking ([TurnStart]): the gateway has already stopped the robot and its
                // result drives the back-off and gentle restart. Stopping the mission here (until 2026-11-30, 23:47 at the
                // clothes line pole) cancelled the route before that result arrived.
                if (host.remoteLegActive && error.code == TurnStart.CODE) {
                    host.status(tr("Robot refused to turn (${info.summary}): the gateway stopped it, recovery follows",
                        "Le robot a refusé de tourner (${info.summary}) : la passerelle l'a arrêté, la reprise suit"))
                    return false
                }
                // Error dated before this route or navigation started, read late from the robot's history: it does not
                // concern this move. 2026-12-09: a -1100 from a refused return to base, read 59 s later as the map sync
                // started recording, stopped the outline although the robot had accepted the recording.
                val since = motionStartedAt()
                if (since > 0L && RobotErrorAge.predatesMotion(error, since)) {
                    event("robot_error_stale", tr("Robot error ${info.summary} dated before this move: not stopped", "Erreur robot ${info.summary} antérieure à ce déplacement : pas d'arrêt"),
                        mapOf("code" to error.code, "robotErrorTime" to error.timestamp, "motionStartedAt" to since))
                    return false
                }
                // Wheel pushing against something during a gateway tracking ([WheelStall]): handed to the tracking, which backs
                // off and restarts gently; if it has not taken it over within [WheelStall.TAKEOVER_MS], stopped as before.
                if (WheelStall.stall(error.code) && state.value.robotRoute.running && host.routes.wheelStall(WheelStall.reason(info.summary))) {
                    event("robot_error_wheel_stall", tr("Wheel stalled (${info.summary}): back-off and gentle restart", "Roue bloquée (${info.summary}) : recul et redémarrage doux"),
                        mapOf("code" to error.code))
                    host.handler.postDelayed({
                        if (host.routes.wheelStallPending()) host.requestStop(false, tr("Robot error ${info.summary}", "Erreur robot ${info.summary}"))
                    }, WheelStall.TAKEOVER_MS)
                    return false
                }
                // Joystick: an error read from the robot's history more than a minute after it happened is not about this
                // drive (2026-12-11 21:32: a -1300 of 21:14 stopped the joystick near the carport).
                if (state.value.manualActive && !state.value.robotRoute.running && !state.value.navTest.running &&
                    RobotErrorAge.predatesMotion(error, Clock.now() - MANUAL_STALE_MS)) {
                    event("robot_error_stale", tr("Robot error ${info.summary} dated before this joystick drive: not stopped", "Erreur robot ${info.summary} antérieure à cette conduite au joystick : pas d'arrêt"),
                        mapOf("code" to error.code, "robotErrorTime" to error.timestamp, "manual" to true))
                    return false
                }
                // Joystick only: a positioning error does not apply (the joystick needs no position); shown, not stopped.
                if (state.value.manualActive && !state.value.robotRoute.running && !state.value.navTest.running &&
                    fr.luba.poc.protocol.RobotErrorCatalog.positioningLoss(error.code)) {
                    event("robot_error_manual_kept", tr("Robot error ${info.summary} during joystick driving: not stopped", "Erreur robot ${info.summary} pendant la conduite au joystick : pas d'arrêt"),
                        mapOf("code" to error.code))
                    host.status(tr("Robot: ${info.summary} (joystick still active)", "Robot : ${info.summary} (joystick toujours actif)"))
                    return false
                }
                // Joystick beyond the mapped zones: "out of a task area" is what the robot says about the self-check 25 the
                // joystick already ignores there ([OffMapLatch.joystickIgnored]), not a contact. 2026-12-17: driving back
                // to an area whose outline the sync had just deleted, the joystick stopped at once on -1100.
                if (state.value.manualActive && !state.value.robotRoute.running && !state.value.navTest.running &&
                    error.code == OUT_OF_TASK_AREA_CODE &&
                    fr.luba.poc.protocol.OffMapLatch.joystickIgnored(state.value.telemetry.selfCheck, state.value.telemetry.sensorStatus)) {
                    event("robot_error_manual_kept", tr("Robot error ${info.summary} during joystick driving off the map: not stopped",
                        "Erreur robot ${info.summary} pendant la conduite au joystick hors carte : pas d'arrêt"), mapOf("code" to error.code))
                    host.status(tr("Robot outside its task area (joystick still active)", "Robot hors de sa zone de travail (joystick toujours actif)"))
                    return false
                }
                val active = motionActive()
                // Route, navigation and manual control already get the "Unexpected stop" alert from requestStop.
                val alerted = active && (state.value.robotRoute.running || state.value.navTest.running || state.value.manualActive)
                if (active) host.requestStop(false, tr("Robot error ${info.summary}", "Erreur robot ${info.summary}")) else host.status(tr("Robot: ${info.summary}", "Robot : ${info.summary}"))
                if (!alerted) alert(AlertKind.ROBOT_ERROR, if (active) Severity.CRITICAL else Severity.WARNING, "${info.summary} — ${info.advice}")
            }
        }
        return false
    }
    internal fun observeAlerts() {
        val ui = state.value
        val now = SystemClock.elapsedRealtime()
        val t = ui.telemetry
        val rtkLost = alertMonitor.severity(AlertKind.RTK_LOST) != null
        alertMonitor.tick(now, if(alertCommunicationExpected) alertLastTelemetryAt else now, t.battery,
            ui.ready && alertDeviceAt?.let { now-it in 0..5000 } == true,
            // RTK loss: watched only during movement (route, mowing, manual control, test), never with the robot idle at the base.
            RtkAlertPolicy.watched(ui.ready, motionActive(), alertLinkFault),
            RtkAlertPolicy.freshFix(t, alertRtkAt, now)) { kind, severity -> if (kind == AlertKind.RECOVERY) linkRestored() else alert(kind, severity) }
        // FIX back: the "Prolonged RTK loss" notification is removed rather than left in the shade.
        if (rtkLost && alertMonitor.severity(AlertKind.RTK_LOST) == null) notifications.resolve(alertRobotId(), setOf(AlertKind.RTK_LOST))
        // Rain observed or forecast within 30 min during a mowing: alert only, no command to the robot.
        val weather = WeatherService.flow.value
        val rain = if (weather.monitoring && weather.location != null && (ui.mowing.running || ui.robotRoute.running))
            MowingRainCheck.check(weather.assessment, weather.forecast, Clock.now(), 30).takeIf { it.warn } else null
        alertMonitor.condition(AlertKind.RAIN, rain?.let { Severity.WARNING }) { kind, severity -> alert(kind, severity, rain?.message ?: kind.title) }
        this.rain.observe(ui, weather)
        // Blades to replace: counter received over Bluetooth, interval and last change noted on the phone (no robot command).
        val blades = t.maintenance?.let { m -> ui.selected?.address?.let { id ->
            BladeWear.status(m, BladeMaintenanceSettings.change(id), BladeMaintenanceSettings.intervalHours) } }
        alertMonitor.condition(AlertKind.BLADE_WEAR, if (blades?.due == true) Severity.WARNING else null) { kind, severity -> alert(kind, severity, blades?.detail ?: kind.title) }
        // Robot's own Wi-Fi level, compared with the gateway's in the weak Wi-Fi advice.
        if (ui.viaGateway) t.wifiRssi?.let { GatewayHealthStore.robotWifi(it) }
        observeGatewayBattery(ui)
        observeGatewayTemperature(ui)
    }
    /**
     * Working hours ([fr.luba.poc.mowing.WorkWindowSetting]), checked every second. Outside them: a mowing in progress
     * stops at the next tracking check, then returns to base ([workWindowEnding], [startRoute] loop);
     * an idle robot left outside is brought back once per out-of-hours period ([workWindowReturn]).
     */
    internal fun observeWorkWindow() {
        val window = WorkWindowSetting.value
        if (window.allows(LocalTime.now())) { workWindowReturnTried = false; return }
        val ui = state.value
        if (ui.robotRoute.running) {
            if (routeIntent == RouteIntent.FOLLOW && !workWindowEnding) {
                workWindowEnding = true
                rain.windowEnding()
                event("work_window_end", tr("End of the working hours (${window.label}): mowing stopped and return to base", "Fin de la plage horaire de travail (${window.label}) : arrêt de la tonte et retour à la base"),
                    mapOf("window" to window.label))
                host.status(tr("End of the working hours (${window.label}): return to base", "Fin de la plage horaire de travail (${window.label}) : retour à la base"))
            }
            return
        }
        if (workWindowReturnTried) return
        val t = ui.telemetry
        val now = SystemClock.elapsedRealtime()
        val idle = ui.ready && gatt != null && !closing && !stopPending && !ui.manualActive && !ui.navTest.running && !ui.teach.running &&
            !ui.mowing.active && !ui.nativeReturnActive && !ui.silenceTest.running && !ui.unlockPending && !ui.backOffPending &&
            !ui.taskStopPending && !ui.campaign.running && !ui.bladeTestActive && preparationJob?.isActive != true
        // Robot charging, Mammotion task in progress (mowing, return, pause) or protection active: nothing to bring back.
        val x = t.x; val y = t.y
        if (!idle || now - devicePrevious !in 0..3000 || now - positionPrevious !in 0..3000 || x == null || y == null ||
            t.chargeState in setOf(1, 2) || t.robotState in setOf(13, 14, 19, 39) || !SelfCheck.nominal(t.selfCheck)) return
        val map = ui.robotMap
        if (!map.complete) return
        val store = BaseStore(host.getApplication(), map)
        val base = store.resolve(map) ?: return
        // More than one meter from the base: outside, even if the charge state of a docked robot is not published.
        if (Point(x, y).distance(base.point) <= RobotBle.WORK_WINDOW_OUTSIDE_M) return
        workWindowReturnTried = true
        workWindowReturn(window, store, base, map, Point(x, y))
    }

    /** Return to base of a robot left outside out of hours: same station route as the "Recharge" button. */
    private fun workWindowReturn(window: WorkWindow, store: BaseStore,
                                 base: MapBase, map: RobotMap, start: Point) {
        event("work_window_return", tr("Outside the working hours (${window.label}): robot left outside brought back to base", "Hors plage horaire (${window.label}) : robot resté dehors ramené à la base"),
            mapOf("window" to window.label, "x" to start.x, "y" to start.y))
        host.status(tr("Outside the working hours (${window.label}): automatic return to base", "Hors plage horaire (${window.label}) : retour automatique à la base"))
        host.viewModelScope.launch {
            val failure = try {
                val task = MowingTaskStore(host.getApplication()).read()
                val config = SimConfig(returnPercent = task.chargeLow.toDouble(), resumePercent = task.chargeHigh.toDouble(),
                    baseEntryHeadingDegrees = base.entryHeadingDegrees, baseApproachMeters = base.approachDistanceM, instantCharging = true)
                val engine = withContext(Dispatchers.Default) {
                    val routes = RoutePlanning.mission(map, state.value.planningObstacles, store.accesses(), base,
                        recordedBoundary = !map.source.contains("DÉMONSTRATION", true), avoidAreas = state.value.difficulties.transitAvoidance)
                    RoutePlanning.station(routes, map, base, start, config)
                }
                if (host.baseAction(engine, leave = false)) null
                else state.value.robotRoute.status.removePrefix(tr("Start refused: ", "Départ refusé : ")).ifBlank { state.value.nativeReturnStatus }
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) { error.message ?: error.javaClass.simpleName }
            if (failure != null) {
                event("work_window_return_failed", tr("Automatic out-of-hours return failed: $failure", "Retour automatique hors plage impossible : $failure"), mapOf("window" to window.label))
                alert(AlertKind.RETURN_FAILED, Severity.WARNING, tr("Outside the working hours: automatic return to base failed ($failure)", "Hors plage horaire : retour automatique à la base impossible ($failure)"))
            }
        }
    }
    /** Gateway phone battery (fresh HEALTH frame); alert cleared with direct Bluetooth or once plugged in. */
    private fun observeGatewayBattery(ui: RobotUi) {
        if (!alertMonitor.armed) return
        if (!ui.viaGateway) { if (ui.ready) alertMonitor.condition(AlertKind.GATEWAY_BATTERY, null) { _, _ -> }; return }
        val health = GatewayHealthStore.latest.value?.takeIf { it.fresh() }?.health ?: return
        val level = GatewayAlertPolicy.battery(health.batteryPercent, health.charging, alertMonitor.severity(AlertKind.GATEWAY_BATTERY))
        alertMonitor.condition(AlertKind.GATEWAY_BATTERY, level) { kind, severity ->
            alert(kind, severity, tr("Gateway at ${health.batteryPercent} % on battery", "Passerelle à ${health.batteryPercent} % sur batterie") +
                if (severity == Severity.CRITICAL) tr(": shutdown imminent, robot link at risk", " : extinction proche, liaison robot menacée") else "")
        }
    }
    /** Gateway phone too hot or too cold (fresh HEALTH frame, pilot through a gateway); cleared with direct Bluetooth. */
    private fun observeGatewayTemperature(ui: RobotUi) {
        if (!alertMonitor.armed) return
        if (!ui.viaGateway) { if (ui.ready) alertMonitor.condition(AlertKind.GATEWAY_TEMPERATURE, null) { _, _ -> }; return }
        val health = GatewayHealthStore.latest.value?.takeIf { it.fresh() }?.health ?: return
        val level = GatewayAlertPolicy.temperature(health.batteryTempDeciC, health.thermalStatus, alertMonitor.severity(AlertKind.GATEWAY_TEMPERATURE))
        alertMonitor.condition(AlertKind.GATEWAY_TEMPERATURE, level) { kind, severity ->
            val shown = GatewayHealthText.temperature(health)
            val cold = health.batteryTempDeciC != GatewayAlertPolicy.TEMPERATURE_UNKNOWN && health.batteryTempDeciC <= GatewayAlertPolicy.COLD_WARNING_DECI_C
            alert(kind, severity, (if (cold) tr("Gateway battery cold: $shown", "Batterie de la passerelle froide : $shown")
                else tr("Gateway battery hot: $shown", "Batterie de la passerelle chaude : $shown") +
                    if (health.thermalStatus >= 3) tr(" (heating ${GatewayHealthText.thermal(health)})", " (échauffement ${GatewayHealthText.thermal(health)})") else "") +
                if (severity == Severity.CRITICAL) tr(": the phone may switch off, robot link at risk", " : le téléphone peut s'éteindre, liaison robot menacée") else "")
        }
    }
    /**
     * Gateway phone fallen off the robot (event from the gateway, which has already stopped the robot): drop point on the
     * map, status and critical alert with where to pick it up.
     */
    internal fun gatewayDetached(text: String, fields: Map<String, Any?>) {
        // Text rebuilt in this phone's language from the fields; the gateway's own text otherwise.
        val verdict = GatewayDetachment.Verdict.fromFields(fields, Clock.now())
        val shown = verdict?.text ?: GatewayWireText.display(text)
        verdict?.let { v -> update { it.copy(gatewayDrop = GatewayDrop(v.point.x, v.point.y, Clock.now(), v.probable, shown)) } }
        host.status(tr("$shown · robot stopped: pick up the phone before restarting", "$shown · robot arrêté : récupérer le téléphone avant de relancer"))
        alert(AlertKind.GATEWAY_DETACHED, Severity.CRITICAL, shown + if (verdict != null) tr(" · marker on the map", " · repère sur la carte") else "")
    }
    /** The gateway phone no longer responds (Wi-Fi off, switched off, app closed): one alert until telemetry returns. */
    internal fun alertGatewayLost(detail: String) {
        if (!alertMonitor.armed) return
        val severity = GatewayAlertPolicy.lost(motionActive())
        alertMonitor.condition(AlertKind.GATEWAY_LOST, severity) { kind, level -> alert(kind, level, detail) }
    }
    /**
     * Safety stop written by the gateway during the outage, reported on reconnection: the loss had been reported as
     * "STOP not guaranteed". Confirmed by GATT only: the mechanical stop still has to be checked on site.
     */
    /** Events of the gateway that raise an alert: stop written while the pilot was away, restart of the ESP32 board. */
    internal fun gatewayEvent(kind: String, text: String) = when (kind) {
        "gateway_$EMERGENCY_STOP_EVENT" -> gatewayStopReported(text)
        "gateway_${GatewayStartReport.EVENT}" -> gatewayStarted(text)
        "gateway_${GatewayProtocol.VISION_STOP_EVENT}" -> alert(AlertKind.VISION_STOP, Severity.CRITICAL, VisionStopWire.display(text))
        else -> Unit
    }
    private val gatewayStarts = GatewayStartReport.Watch()
    private fun gatewayStarted(text: String) {
        if (gatewayStarts.unexpectedRestart(text) != null) alert(AlertKind.GATEWAY_RESTARTED, Severity.WARNING, text)
    }
    internal fun gatewayStopReported(text: String) {
        val confirmed = GatewayStopReport.confirmed(text)
        host.status(if (confirmed) tr("$text — confirmed by GATT, check the physical stop", "$text — confirmé par GATT, vérifier l'arrêt physique") else tr("$text — robot stop not guaranteed", "$text — arrêt du robot non garanti"))
        // Confirmed: status only, no notification (2026-12-02: one "Link restored" notification per Bluetooth stall).
        if (!confirmed) alert(AlertKind.UNEXPECTED_STOP, Severity.CRITICAL, tr("$text: check that the robot has physically stopped", "$text : vérifier l'arrêt physique du robot"))
    }
    /**
     * "Unexpected stop" for a stop caused by the link (GATT write not confirmed, link closing): raised only if the link
     * is not back within [LINK_GRACE_MS]. 2026-12-02 11:35: a 1.5 s Bluetooth stall while driving by joystick, the link
     * back 2 s later with the gateway's STOP confirmed by GATT, and a critical popup each time. A STOP the gateway could
     * not confirm still raises its own critical alert ([gatewayStopReported]); a lasting loss raises the outage alerts.
     */
    internal fun linkStop(reason: String) {
        linkStopCheck?.cancel()
        host.event("alert_link_stop_deferred", tr("Stop on a link failure: alert only if the link is not back in ${LINK_GRACE_MS / 1000} s",
            "Arrêt sur panne de liaison : alerte seulement si la liaison n'est pas revenue en ${LINK_GRACE_MS / 1000} s"), mapOf("reason" to reason))
        linkStopCheck = host.viewModelScope.launch {
            delay(LINK_GRACE_MS.milliseconds)
            // A mowing waiting for its automatic resume ([fr.luba.poc.simulation.TransientResume]) alerts only if that fails.
            if (!state.value.ready && state.value.autoResumeStatus.isBlank()) alert(AlertKind.UNEXPECTED_STOP, Severity.CRITICAL, reason)
        }
    }
    private var linkStopCheck: Job? = null
    /** Link failure behind a stop being reported: the link is closing or not ready. */
    /**
     * Stop caused by the link: closing or closed, or a write left unconfirmed ([reason] a GATT timeout), whose failure
     * closes the link just after. 2026-12-20: joystick and bumper-mode writes through the gateway on weak Wi-Fi, each
     * "Unexpected stop" notified at once though the link was back within seconds.
     */
    internal fun linkCaused(reason: String? = null): Boolean = host.closing || !state.value.ready ||
        reason?.let { it.contains("GATT timeout", ignoreCase = true) || it.contains("timeout GATT", ignoreCase = true) } == true

    internal fun intentionalAlertStop() { alertMonitor.disarm(); alertCommunicationExpected=false; alertLinkFault=false }
    internal fun alertRouteFailure(detail: String) {
        if(!state.value.robotRoute.running) return
        RouteAlertPolicy.failure(state.value.robotRoute.phase)?.let { alert(it, Severity.CRITICAL, detail) }
    }
    internal fun alertMotionFailure(detail: String) {
        val blocked = detail.contains(tr("block", "bloqu"), ignoreCase=true) || detail.contains(tr("progress", "progression"), ignoreCase=true)
        if(blocked) alert(AlertKind.BLOCKED, Severity.CRITICAL, detail)
    }
    /** Automatic return of a robot left outside already attempted for this out-of-hours period. */
    private var workWindowReturnTried = false
}

/** Time for the link to come back before a stop it caused raises the critical "unexpected stop" alert. */
private const val LINK_GRACE_MS = 10_000L

/**
 * Alerts no retry can clear, posted at once: phone fallen off, critical battery, failed return or resume, gateway battery
 * or temperature, questions and requests to the user (camera check, gate), reports and reminders. A move beyond the map
 * (OFF_MAP) is held like the others: 2026-12-12, the automatic drive back inside after a trajectory exit raised it
 * while the mowing was about to resume by itself.
 */
private val IMMEDIATE_ALERTS = setOf(AlertKind.GATEWAY_DETACHED, AlertKind.BATTERY, AlertKind.RETURN_FAILED, AlertKind.RESUME_FAILED,
    AlertKind.GATEWAY_BATTERY, AlertKind.GATEWAY_TEMPERATURE, AlertKind.CAMERA_CHECK, AlertKind.GATE_OUT,
    AlertKind.GATE_IN, AlertKind.MOWING_REPORT, AlertKind.RAIN, AlertKind.BLADE_WEAR, AlertKind.CASTERS, AlertKind.TEST)
/** Longest wait for the retries after the first hold before an alert is posted anyway (endless gateway retries). */
private const val RETRY_HOLD_MAX_MS = 180_000L
/** Hold of a stop alert before it is posted, long enough for an automatic resume to start (9 s on 2026-12-06). */
private const val STOP_ALERT_HOLD_MS = 20_000L
/** First field of a [GatewayProtocol.MISSION_ALERT_EVENT] that clears notifications (then their kinds, comma-separated). */
private const val RESOLVED = "RESOLVED"
