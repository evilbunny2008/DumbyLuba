package fr.luba.poc.ble

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import androidx.lifecycle.viewModelScope
import fr.luba.poc.Clock
import fr.luba.poc.difficulty.DifficultyLog
import fr.luba.poc.difficulty.DifficultyStore
import fr.luba.poc.gateway.GatewayConfig
import fr.luba.poc.gateway.GatewayLink
import fr.luba.poc.gateway.GatewayMissionInputs
import fr.luba.poc.gateway.GatewayProtocol
import fr.luba.poc.gateway.GatewayRole
import fr.luba.poc.gateway.MissionControl
import fr.luba.poc.i18n.tr
import fr.luba.poc.quietly
import fr.luba.poc.vision.CameraCheck
import fr.luba.poc.vision.VisionPhotos
import fr.luba.poc.relay.RobotLinkService
import fr.luba.poc.simulation.MissionAvoidance
import fr.luba.poc.simulation.MissionCheckpointStore
import fr.luba.poc.simulation.MowingSimulation
import fr.luba.poc.simulation.RobotRoute
import fr.luba.poc.simulation.RobotRouteUi
import fr.luba.poc.simulation.RoutePhase
import fr.luba.poc.simulation.SmartFeatures
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Pilot side of a mowing run by the gateway (2026-12-19, user: once the pilot has planned the route, the gateway makes
 * the decisions, so that the pilot can go to the background, restart or lose the Wi-Fi without stopping the mowing).
 *
 * A new mowing is handed over rather than started here when the gateway can run one ([GatewayLink.supportsMission]):
 * its first checkpoint is saved without moving, the mowing inputs ([MissionBundle]) are sent, then
 * [MissionControl.HANDOVER] with the robot and the mowing settings ([MissionRequest]). The gateway prepares the plan
 * again and resumes it from that checkpoint; this phone then only watches ([watching]). When the gateway refuses, or
 * does not answer, the mowing is started here as before, from the same checkpoint.
 */
internal class MissionHandover(private val host: RobotBle) {
    private var job: Job? = null
    private var answer: CompletableDeferred<String?>? = null

    /** The gateway runs the mowing: this phone watches and writes nothing to the robot. */
    @Volatile var watching = false
        private set

    private fun link(): GatewayLink? = (host.gatt as? GatewayLink)?.takeIf { it.supportsMission && SmartFeatures.gatewayRunsMowing }

    private suspend fun send(reason: String) {
        val began = SystemClock.elapsedRealtime()
        val app = host.getApplication<Application>()
        val data = withContext(Dispatchers.IO) {
            MissionBundle.collect(app.filesDir, { name -> app.getSharedPreferences(name, Context.MODE_PRIVATE).all }, Clock.now())
        }
        host.legs.sendBundle(data)
        host.event("mission_bundle_sent", tr("Mowing inputs sent to the gateway", "Données de tonte envoyées à la passerelle"),
            mapOf("bytes" to data.size, "ms" to SystemClock.elapsedRealtime() - began, "reason" to reason))
    }

    /**
     * Hands the mowing of [engine] over to the gateway: a new one ([cutting], [heightMm], [avoidance]) or, with [resume],
     * the interrupted one from its checkpoint. False when this gateway cannot run it: the caller starts it here as
     * usual. True once the handover is under way; should the gateway refuse it, the mowing is resumed here then.
     */
    fun handOver(engine: MowingSimulation, cutting: Boolean, heightMm: Int, avoidance: MissionAvoidance?, resume: Boolean): Boolean {
        val link = link() ?: return false
        val robot = host.state.value.selected ?: return false
        if (job?.isActive == true || host.state.value.robotRoute.running || watching) return false
        val checkpoint = if (resume) host.state.value.missionCheckpoint?.takeIf { it.robotId == robot.address } ?: return false
            else host.routes.freshCheckpoint(engine, robot.address, RobotRoute.cuttingAllowed(engine.preview, cutting), heightMm, avoidance)
        host.update { it.copy(missionCheckpoint = checkpoint, handingOver = true) }
        host.status(tr("Handing the mowing over to the gateway…", "Tonte confiée à la passerelle…"))
        val waiting = CompletableDeferred<String?>().also { answer = it }
        job = host.viewModelScope.launch {
            val refusal = try {
                val app = host.getApplication<Application>()
                withContext(Dispatchers.IO) { MissionCheckpointStore(app.filesDir).save(checkpoint) }
                send("handover")
                check(link.missionControl(MissionControl.HANDOVER, MissionRequest(robot.address, robot.name, engine.config).encode())) {
                    tr("gateway unreachable", "passerelle injoignable")
                }
                withTimeout(ANSWER_S.seconds) { waiting.await() }
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) { error.message ?: error.javaClass.simpleName }
            finally { answer = null }
            if (refusal == null) {
                // The plan is drawn as when this phone runs it: what is left of it from the checkpoint; the gateway's
                // state then brings the progress and the trail ([MissionMirror]).
                val left = engine.edges.drop(checkpoint.edge.coerceAtMost(engine.edges.size))
                host.update { it.copy(handingOver = false, robotRoute = RobotRouteUi(running = true, started = true, phase = RoutePhase.FOLLOWING, heightMm = checkpoint.heightMm,
                    returnPercent = checkpoint.returnPercent, resumePercent = checkpoint.resumePercent, count = left.size,
                    planned = if (left.isEmpty()) emptyList() else listOf(left.first().a) + left.map { e -> e.b },
                    status = tr("Mowing run by the gateway", "Tonte menée par la passerelle"))) }
                host.event("mission_handed_over", tr("Mowing run by the gateway: this phone watches", "Tonte menée par la passerelle : ce téléphone suit"))
                host.status(tr("Mowing run by the gateway", "Tonte menée par la passerelle"))
                return@launch
            }
            host.event("mission_handover_refused", tr("Mowing not handed over to the gateway ($refusal): started on this phone",
                "Tonte non confiée à la passerelle ($refusal) : démarrée sur ce téléphone"), mapOf("reason" to refusal))
            try { if (!watching) host.routes.resumeRobotRoute(engine) }
            finally { host.update { it.copy(handingOver = false) } }
        }
        return true
    }

    /**
     * Link ready: watching only if the gateway let this phone in as a watcher (it runs a mowing). Otherwise this phone
     * holds the robot again, even if it missed the end of the gateway's mowing (2026-12-20: the end came while it was
     * reconnecting; still watching, it wrote nothing more and lost the telemetry every 46 s for two hours).
     */
    fun linkReady(watcher: Boolean) {
        if (host.hosting.active) return
        if (watcher && !watching) { watching = true; watchingStarted() }
        else if (!watcher && watching) {
            watching = false; gateDialogGone()
            host.event("mission_watching_over", tr("The gateway no longer runs a mowing: this phone holds the robot again", "La passerelle ne mène plus de tonte : ce téléphone reprend le robot"))
        }
    }

    /**
     * Watching from now on: nothing of this phone keeps the mowing going, so the background link service and its
     * notification go (2026-12-19, user: why the foreground notification once the gateway runs the mowing).
     */
    private fun watchingStarted() {
        host.event("mission_watching", tr("Watching the mowing run by the gateway", "Suivi de la tonte menée par la passerelle"))
        RobotLinkService.stop(host.getApplication())
    }

    /** EVENT from the gateway ([GatewayLink.missionEvents]), on the main thread. */
    fun onGatewayEvent(kind: String, text: String) {
        // On the gateway phone running the mowing, only the watchers' commands concern it: everything else it sends
        // itself, and taking it back would echo it (2026-12-20: its own alert raised again some 9,000 times in 7 s).
        if (host.hosting.active) { if (kind == GatewayProtocol.MISSION_CONTROL_EVENT) host.hosting.control(text); return }
        when (kind) {
            GatewayProtocol.ROLE_EVENT -> {
                val now = text == GatewayProtocol.ROLE_WATCHER
                if (now && !watching) { watching = true; watchingStarted() } else { watching = now; if (!now) gateDialogGone() }
            }
            GatewayProtocol.MISSION_CONTROL_EVENT -> host.hosting.control(text)
            GatewayProtocol.MISSION_STATE_EVENT -> if (watching) quietly {
                val (route, question) = MissionMirror.apply(host.state.value.robotRoute, text)
                host.update { it.copy(robotRoute = route) }
                CameraCheck.mirror(question) { q -> VisionPhotos.store?.let { CameraCheck.frameOf(q, it.list()) } }?.let(host::cameraFrameShown)
                askPlan(text, route)
            }
            GatewayProtocol.MISSION_PLAN_EVENT -> if (watching) quietly {
                planPieces.add(text)?.let { whole -> host.update { it.copy(robotRoute = MissionMirror.applyPlan(it.robotRoute, whole)) } }
            }
            GatewayProtocol.MISSION_ALERT_EVENT -> if (watching) host.alerts.mirrored(text)
            GatewayProtocol.MISSION_RETURN_EVENT -> received(text)
            GatewayProtocol.MISSION_RESULTS_EVENT -> received(text, again = true)
            GatewayProtocol.MISSION_STARTED_EVENT -> answer?.complete(null)
            GatewayProtocol.MISSION_REFUSED_EVENT -> answer?.complete(text.ifBlank { tr("refused", "refusée") })
            GatewayProtocol.MISSION_ENDED_EVENT -> {
                watching = false; gateDialogGone()
                host.event("mission_gateway_ended", tr("Mowing run by the gateway ended: $text", "Fin de la tonte menée par la passerelle : $text"))
            }
        }
    }

    /** A gate dialog mirrored from the gateway's mowing ([RobotAlertCenter.mirrored]) goes with it. */
    private fun gateDialogGone() { if (host.state.value.gateWaiting != null) host.update { it.copy(gateWaiting = null) } }

    private val planPieces = MissionChunks.Assembler()
    private val planShown = MissionMirror.PlanId()
    private var planAskedAt = 0L

    /** The gateway follows another route than the one drawn here (restart, reconnection, bypass): it is asked for it. */
    private fun askPlan(state: String, shown: RobotRouteUi) {
        val now = SystemClock.elapsedRealtime()
        if (now - planAskedAt < PLAN_ASK_MS || !MissionMirror.planDiffers(state, planShown.of(shown))) return
        planAskedAt = now
        control(MissionControl.PLAN)
    }

    private val pieces = MissionChunks.Assembler()

    /**
     * A piece of what the gateway's mowing sends back ([MissionBundle.Kind.RETURN]); applied here once whole. [again]: the
     * final results, sent again as no pilot had confirmed them ([MissionResults]).
     */
    private fun received(text: String, again: Boolean = false) {
        val app = host.getApplication<Application>()
        if (GatewayConfig.read(app).role == GatewayRole.GATEWAY) return
        val whole = try { pieces.add(text) } catch (error: Exception) { null } ?: return
        val address = host.state.value.selected?.address
        val id = MissionResults.idOf(text) ?: return
        val had = app.getSharedPreferences(RESULTS_PREFS, Context.MODE_PRIVATE)
        if (again && !MissionResults.wanted(id, had.getLong(RESULTS_ID, 0L), host.state.value.robotRoute.running, host.state.value.missionCheckpoint?.updatedAt)) {
            confirm(id); return
        }
        host.viewModelScope.launch {
            try {
                val applied = withContext(Dispatchers.IO) {
                    // Difficulties dismissed here while the gateway mowed: its log does not bring them back.
                    val store = DifficultyStore(app.filesDir); val here = store.load()
                    MissionBundle.apply(whole, app.filesDir, MissionBundle.Kind.RETURN, GatewayMissionInputs.prefsWriter(app))
                        .also { store.load().let { back -> if (back.isNotEmpty()) store.save(DifficultyLog.keepDismissed(here, back)) } }
                }
                had.edit { putLong(RESULTS_ID, id) }
                address?.let(host::reloadMowingInputs)
                confirm(id)
                host.event("mission_return_applied", tr("Mowing results received from the gateway", "Résultats de la tonte reçus de la passerelle"),
                    mapOf("files" to applied.files, "bytes" to applied.bytes, "again" to again))
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) {
                host.event("mission_return_failed", tr("Mowing results from the gateway not written: ${error.message}", "Résultats de la tonte de la passerelle non écrits : ${error.message}"))
            }
        }
    }

    private fun confirm(id: Long) { (host.gatt as? GatewayLink)?.missionControl(MissionControl.RESULTS_WRITTEN, id.toString()) }

    /** STOP pressed while watching: the gateway stops the robot itself first, then its mowing ([MissionControl.STOP]). */
    fun stop(): Boolean = control(MissionControl.STOP)

    /** A mowing command pressed while watching ([MissionControl]); false when not watching or the gateway is unreachable. */
    fun control(action: Int, argument: String = ""): Boolean {
        if (!watching) return false
        val sent = (host.gatt as? GatewayLink)?.missionControl(action, argument) == true
        host.event("mission_control_sent", tr("Mowing command sent to the gateway", "Commande de tonte envoyée à la passerelle"), mapOf("action" to action, "sent" to sent))
        return sent
    }

    companion object {
        /** Last results written here ([MissionResults]): this phone only, never in a bundle. */
        private const val RESULTS_PREFS = "mission_results"
        private const val RESULTS_ID = "id"
        /** Bundle, plan prepared again on the gateway (about a minute for a large lawn), robot link and start. */
        const val ANSWER_S = 180
        /** Between two requests for the planned route. */
        const val PLAN_ASK_MS = 5_000L
    }
}
