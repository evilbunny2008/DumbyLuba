package fr.luba.poc.diagnostics

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModelProvider
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.simulation.BaseStore
import fr.luba.poc.map.Geometry
import fr.luba.poc.simulation.MapBase
import fr.luba.poc.map.Point
import fr.luba.poc.planning.RoutePlanning
import fr.luba.poc.relay.RelayApplication
import fr.luba.poc.simulation.MissionProgress
import fr.luba.poc.simulation.SimConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Planning speed of this phone, from a computer over adb: can the gateway phone plan a mowing again on its own?
 * (2026-12-13, mowing to be run by the gateway once the pilot has planned it.) Declared with the `DUMP` permission:
 * only the adb shell can send it. Read only: nothing is saved, no robot command.
 *
 * - The built-in demonstration map's mission navigation, [ROUNDS] times: the same work on every phone, so the ratio
 *   between two phones.
 * - On a phone holding an interrupted or running mowing (the pilot): [RoutePlanning.resume] of its checkpoint on the
 *   current map, base and obstacles, and whether the plan's fingerprint matches the checkpoint's.
 *
 * `adb shell am broadcast -n fr.luba.poc/.diagnostics.PlanningBenchReceiver -a fr.luba.poc.PLAN_BENCH`
 * (the result line comes back as `data="…"`).
 */
class PlanningBenchReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION = "fr.luba.poc.PLAN_BENCH"
        const val ROUNDS = 5
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val app = context.applicationContext as? RelayApplication ?: return
        val robot = ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[RobotBle::class.java]
        val pending = goAsync()
        scope.launch {
            val result = runCatching { withContext(Dispatchers.Default) { "demo ${demo()} · real ${real(context, robot)}" } }
                .getOrElse { "failed: ${it.message ?: it.javaClass.simpleName}" }
            pending.resultData = result
            pending.finish()
        }
    }

    /** Median time (ms) of the demonstration map's mission navigation. */
    private fun demo(): String {
        val map = Geometry.demo()
        val base = MapBase(Point(1.0, 1.0), "bench")
        val times = (0 until ROUNDS).map {
            val start = System.nanoTime()
            RoutePlanning.mission(map, emptyList(), emptyList(), base, recordedBoundary = false)
            (System.nanoTime() - start) / 1_000_000
        }.sorted()
        return "median ${times[times.size / 2]} ms (${times.joinToString("/")})"
    }

    /** Time (ms) of re-preparing the saved mowing, or why there is none here. */
    private fun real(context: Context, robot: RobotBle): String {
        val state = robot.state.value
        val checkpoint = state.missionCheckpoint ?: return "no checkpoint"
        val map = state.robotMap
        if (!map.complete) return "no complete map"
        val store = BaseStore(context.applicationContext as android.app.Application, map)
        val base = store.resolve(map) ?: return "no base"
        val start = System.nanoTime()
        val engine = RoutePlanning.resume(checkpoint, map, base, store.accesses(), state.obstacles, state.difficulties,
            SimConfig(baseEntryHeadingDegrees = base.entryHeadingDegrees, baseApproachMeters = base.approachDistanceM),
            recordedBoundary = !map.source.contains("DÉMONSTRATION", true))
        val ms = (System.nanoTime() - start) / 1_000_000
        val same = MissionProgress.fingerprint(engine.edges) == checkpoint.planFingerprint
        return String.format(Locale.ROOT, "%d ms, %d edges, fingerprint %s", ms, engine.edges.size, if (same) "same" else "DIFFERENT")
    }
}
