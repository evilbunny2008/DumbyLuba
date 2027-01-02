package fr.luba.poc.ble

import android.app.Application
import android.content.Context
import androidx.lifecycle.viewModelScope
import fr.luba.poc.Clock
import fr.luba.poc.gateway.GatewayConfig
import fr.luba.poc.gateway.GatewayLink
import fr.luba.poc.gateway.GatewayProtocol
import fr.luba.poc.gateway.MissionControl
import fr.luba.poc.i18n.tr
import fr.luba.poc.planning.RoutePlanning
import fr.luba.poc.quietly
import fr.luba.poc.simulation.BaseStore
import fr.luba.poc.simulation.MissionProgress
import fr.luba.poc.simulation.MowingSimulation
import fr.luba.poc.vision.CameraCheck
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Gateway side of a mowing run by the gateway (2026-12-19, user: all the mowing decisions on the gateway once the
 * pilot has planned). This phone's own [RobotBle] runs the mowing, headless, as the pilot would: it connects to this
 * phone's gateway service over loopback as the mowing controller ([GatewayProtocol.MISSION_HOST]), prepares the plan
 * again from the pilot's checkpoint and inputs ([MissionBundle], [MissionRequest]) and resumes it. Every recovery,
 * bypass, pause, return and automatic resume then happens here; the pilot phones watch.
 *
 * The plan must come out the same as the pilot's ([fr.luba.poc.simulation.MissionCheckpoint.planFingerprint]),
 * otherwise the mowing is refused and the pilot runs it itself. When the mowing is over (no route running, no automatic
 * resume due) the link is closed and the pilot phones get the robot back.
 */
internal class MissionHosting(private val host: RobotBle) {
    /** This phone runs a mowing for the pilot. */
    @Volatile var active = false
        private set
    private var job: Job? = null
    /** Plan of the mowing run here, for a resume asked by a watching pilot. */
    private var engine: MowingSimulation? = null
    private var started = false
    /** A watching pilot sent STOP: the mowing ends here as soon as its route has stopped ([watchUntilOver]). */
    @Volatile private var released = false
    /** EVENT to every pilot phone (set by the gateway service: [fr.luba.poc.gateway.GatewayRobot.announce]). */
    @Volatile var announce: (kind: String, text: String) -> Unit = { _, _ -> }
    /** Lets this phone's loopback connection in as the mowing controller ([fr.luba.poc.gateway.GatewayAdmission.expectHost]). */
    @Volatile var expectHost: (Boolean) -> Unit = {}

    /** Handover received from the pilot holding the robot ([MissionRequest] JSON); any thread. */
    fun start(json: String) { host.handler.post { begin(json) } }

    private fun refuse(reason: String) {
        host.event("mission_host_refused", tr("Mowing not run by the gateway: $reason", "Tonte non menée par la passerelle : $reason"))
        announce(GatewayProtocol.MISSION_REFUSED_EVENT, reason)
    }

    private fun begin(json: String) {
        val request = try { MissionRequest.decode(json) } catch (error: Exception) { refuse(tr("invalid request (${error.message})", "demande invalide (${error.message})")); return }
        if (active) { refuse(tr("a mowing is already run here", "une tonte est déjà menée ici")); return }
        released = false
        if (host.gatt != null) { refuse(tr("this phone already has a robot link", "ce téléphone a déjà une liaison robot")); return }
        quietly { results().clear() }
        host.reloadMowingInputs(request.address)
        val checkpoint = host.state.value.missionCheckpoint?.takeIf { it.robotId == request.address }
            ?: run { refuse(tr("no mowing to run in the inputs received", "aucune tonte à mener dans les données reçues")); return }
        val config = GatewayConfig.read(host.getApplication())
        active = true
        host.event("mission_host_start", tr("Mowing handed over by the pilot: connecting as the mowing controller", "Tonte confiée par le pilote : connexion comme meneur de la tonte"),
            mapOf("edge" to checkpoint.edge, "doneMeters" to checkpoint.doneMeters))
        expectHost(true)
        host.linkFactory = { device, listener -> GatewayLink.open(LOOPBACK, config.port, config.code, device.address, listener, device.name, missionHost = true) }
        host.connect(SeenRobot(request.name, request.address, null))
        job = host.viewModelScope.launch {
            try {
                withTimeout(CONNECT_S.seconds) {
                    host.state.first { it.connection == ConnectionState.Receiving && it.telemetry.x != null && it.telemetry.y != null }
                }
                val map = host.state.value.robotMap
                val store = BaseStore(host.getApplication<Application>(), map)
                val base = store.resolve(map) ?: error(tr("no base on the map", "pas de base sur la carte"))
                val engine = withContext(Dispatchers.Default) {
                    RoutePlanning.resume(checkpoint, map, base, store.accesses(), host.state.value.obstacles, host.state.value.difficulties,
                        request.config, recordedBoundary = !map.source.contains("DÉMONSTRATION", true))
                }
                check(MissionProgress.fingerprint(engine.edges) == checkpoint.planFingerprint) {
                    tr("the plan prepared here differs from the pilot's", "le plan préparé ici diffère de celui du pilote")
                }
                check(host.routes.resumeRobotRoute(engine)) { host.state.value.robotRoute.status.ifBlank { tr("start refused", "départ refusé") } }
                this@MissionHosting.engine = engine; started = true
                announce(GatewayProtocol.MISSION_STARTED_EVENT, request.address)
                host.event("mission_host_started", tr("Mowing run by the gateway", "Tonte menée par la passerelle"))
                watchUntilOver()
                finish(tr("mowing over", "tonte terminée"))
            } catch (timeout: TimeoutCancellationException) {
                refuse(tr("robot not reached through this phone's gateway within $CONNECT_S s", "robot non joint par la passerelle de ce téléphone en $CONNECT_S s"))
                finish(timeout.message ?: "timeout")
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) {
                refuse(error.message ?: error.javaClass.simpleName)
                finish(error.message ?: error.javaClass.simpleName)
            }
        }
    }

    /**
     * Over once no route runs and no automatic resume is due, [QUIET_MS] in a row (a resume starts within that).
     * Meanwhile the watching pilots are sent the mowing's state ([MissionMirror]).
     */
    private suspend fun watchUntilOver() {
        var quietSince = 0L
        var sentBackAt = Clock.now()
        val mirror = MissionMirror.Publisher()
        var restBack = false
        while (true) {
            delay(POLL_MS.milliseconds)
            // Link down: over only once it is not coming back by itself and no automatic resume waits for it
            // (2026-12-28 11:24: a radio stall closed this phone's loopback link and the mowing ended at once).
            if (host.gatt == null && !host.linkRetryPending() && !host.routes.resumePending()) return
            // Progress, trail and history to the pilots now and then too: should this phone or its app stop, a pilot
            // resumes from close to where the mowing got to, not from the handover.
            if (Clock.now() - sentBackAt >= RETURN_PERIOD_MS) { sentBackAt = Clock.now(); quietly { sendBack() } }
            quietly { mirror.next(host.state.value.robotRoute, CameraCheck.pending.value, Clock.now())?.let { announce(GatewayProtocol.MISSION_STATE_EVENT, it) } }
            val busy = host.state.value.robotRoute.running || host.routes.resumePending() || host.alerts.rain.waiting
            // STOP from a watching pilot: the robot goes back to the pilots as soon as the route has stopped.
            if (released && !host.state.value.robotRoute.running) return
            val now = Clock.now()
            // At rest (finished, paused): sent back at once, a poll later for the progress file to be written. Without it the
            // pilot showed a finished mowing as interrupted, at the last periodic send, until [QUIET_MS] had passed.
            if (busy) restBack = false else if (quietSince != 0L && !restBack) { restBack = true; sentBackAt = now; quietly { sendBack() } }
            if (busy) quietSince = 0L else if (quietSince == 0L) quietSince = now else if (now - quietSince >= QUIET_MS) return
        }
    }

    /**
     * A watching pilot's command ([GatewayProtocol.MISSION_CONTROL_EVENT]: action, `\n`, argument). The gateway already
     * wrote the robot's stop for a STOP; here the mowing itself stops, pauses or resumes.
     */
    fun control(text: String) {
        if (!active) return
        val action = text.substringBefore('\n').toIntOrNull() ?: return
        val argument = text.substringAfter('\n', "")
        host.event("mission_host_control", tr("Mowing command from a watching pilot", "Commande de tonte d'un pilote qui suit"), mapOf("action" to action))
        when (action) {
            // STOP: the user takes over; the robot is handed back at once instead of after [QUIET_MS] (2026-12-20: the
            // pilot, still watching for two minutes, dropped every joystick command). Pause keeps the mowing here.
            MissionControl.STOP -> { released = true; host.halt() }
            MissionControl.PAUSE -> host.pause()
            MissionControl.RESUME -> engine?.let { e ->
                if (!host.state.value.robotRoute.running) host.viewModelScope.launch { host.routes.resumeRobotRoute(host.routes.reprepared(e)) }
            }
            MissionControl.RETURN -> engine?.let { e -> returnHome(e) }
            MissionControl.GATE_OPEN -> host.gateOpened()
            MissionControl.PLAN -> quietly {
                MissionChunks.split(Clock.now(), MissionMirror.encodePlan(host.state.value.robotRoute)).forEach { announce(GatewayProtocol.MISSION_PLAN_EVENT, it) }
            }
            MissionControl.CAMERA_ANSWER -> argument.split('|').let { parts ->
                runCatching { CameraCheck.Answer.valueOf(parts[0]) }.getOrNull()?.let { answer -> host.answerCameraCheck(answer, parts.getOrNull(1)?.toLongOrNull()) }
            }
        }
    }

    /**
     * Recharge asked by a watching pilot: the mowing is paused (its progress kept for a resume), then the robot goes
     * home as from the pilot's own Recharge (RouteOrchestrator.baseAction: Mammotion return, else the local route).
     */
    private fun returnHome(e: MowingSimulation) {
        host.viewModelScope.launch {
            if (host.state.value.robotRoute.running) {
                host.pause()
                val began = Clock.now()
                while (host.state.value.robotRoute.running && Clock.now() - began < RETURN_WAIT_MS) delay(200.milliseconds)
            }
            if (!host.routes.baseAction(e, leave = false))
                host.event("mission_host_return_refused", tr("Recharge asked by the pilot not started: ${host.state.value.nativeReturnStatus}",
                    "Recharge demandée par le pilote non lancée : ${host.state.value.nativeReturnStatus}"))
        }
    }

    /** What the mowing learnt and did, to every pilot ([MissionBundle.Kind.RETURN]), ahead of the end. */
    private fun sendBack(last: Boolean = false) {
        val app = host.getApplication<Application>()
        val id = Clock.now()
        val back = MissionBundle.collect(app.filesDir, { name -> app.getSharedPreferences(name, Context.MODE_PRIVATE).all }, id, MissionBundle.Kind.RETURN)
        if (last) quietly { results().keep(id, back) }
        MissionChunks.split(id, back).forEach { announce(GatewayProtocol.MISSION_RETURN_EVENT, it) }
        host.event("mission_host_return", tr("Mowing results sent to the pilot", "Résultats de la tonte envoyés au pilote"), mapOf("bytes" to back.size))
    }

    private fun results() = MissionResults(host.getApplication<Application>().filesDir)

    private fun finish(how: String) {
        if (!active) return
        active = false
        expectHost(false)
        host.linkFactory = null
        if (started) quietly { sendBack(last = true) }
        started = false; engine = null
        announce(GatewayProtocol.MISSION_ENDED_EVENT, how)
        host.event("mission_host_end", tr("Mowing run by the gateway ended: $how", "Fin de la tonte menée par la passerelle : $how"))
        host.disconnect(tr("Mowing run by the gateway ended", "Fin de la tonte menée par la passerelle"))
    }

    companion object {
        const val LOOPBACK = "127.0.0.1"
        /** Loopback connection, robot link and first position. */
        const val CONNECT_S = 60
        const val POLL_MS = 1000L
        const val QUIET_MS = 120_000L
        const val RETURN_PERIOD_MS = 5 * 60_000L
        /** Longest wait for the mowing to stop before the robot is sent home. */
        const val RETURN_WAIT_MS = 10_000L
    }
}
