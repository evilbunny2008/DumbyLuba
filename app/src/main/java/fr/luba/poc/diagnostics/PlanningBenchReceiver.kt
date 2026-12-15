package fr.luba.poc.diagnostics

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.map.CoverageMode
import fr.luba.poc.map.Geometry
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.OrientationMode
import fr.luba.poc.map.PlacedOutlines
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.map.TurnStyle
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleKind
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.planning.BoundaryMeaning
import fr.luba.poc.planning.DockClearance
import fr.luba.poc.planning.PlanningConfig
import fr.luba.poc.planning.PlanningNavigation
import fr.luba.poc.planning.PlanningRequest
import fr.luba.poc.planning.RoutePlanning
import fr.luba.poc.relay.RelayApplication
import fr.luba.poc.simulation.BaseStore
import fr.luba.poc.simulation.MapBase
import fr.luba.poc.simulation.MissionProgress
import fr.luba.poc.simulation.MowingSimulation
import fr.luba.poc.simulation.SimConfig
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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
 * - With `--es dump <file>` (a planning dump, [fr.luba.poc.map.PlanningDump], in this phone's `files/planning-dumps`)
 *   and optionally `--es robot <name>` (checked against the outline this phone plans with, never switched): the real
 *   mowing planned again from scratch,
 *   timed per stage: navigation, coverage plan, route preparation. The pilot's dumps can be copied to the gateway.
 *
 * `adb shell am broadcast -n fr.luba.poc/.diagnostics.PlanningBenchReceiver -a fr.luba.poc.PLAN_BENCH`
 * (the result line comes back as `data="…"`; a dump replay answers at once and logs its result under [TAG]).
 */
class PlanningBenchReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION = "fr.luba.poc.PLAN_BENCH"
        const val ROUNDS = 5
        const val TAG = "PlanningBench"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val app = context.applicationContext as? RelayApplication ?: return
        val robot = ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[RobotBle::class.java]
        val dump = intent.getStringExtra("dump")
        val envelope = intent.getStringExtra("robot")
        // A real replay can take over a minute: answered at once, its result goes to logcat (tag [TAG]), never holding
        // the broadcast (2026-12-15: held 70 s on the pilot, the system declared the app not responding and closed it).
        if (dump != null) {
            setResultData("started: adb logcat -s $TAG")
            scope.launch {
                val result = runCatching { withContext(Dispatchers.Default) {
                    replay(File(File(context.getExternalFilesDir(null), "planning-dumps"), File(dump).name), envelope) } }
                    .getOrElse { "failed: ${it.message ?: it.javaClass.simpleName}" }
                Log.i(TAG, result)
            }
            return
        }
        val pending = goAsync()
        scope.launch {
            val result = runCatching { withContext(Dispatchers.Default) { "demo ${demo()} · real ${real(context, robot)}" } }
                .getOrElse { "failed: ${it.message ?: it.javaClass.simpleName}" }
            pending.resultData = result
            pending.finish()
        }
    }

    /** Times (ms) of planning the dumped mowing again on this phone, with [envelope]'s robot if given. */
    private fun replay(file: File, envelope: String?): String {
        // The live outline is never switched here: the robot link sets it back meanwhile (2026-12-15, the pilot planned
        // part of a replay with another chassis), and a running mowing reads it.
        val active = RobotEnvelope.active
        val outline = String.format(Locale.ROOT, "%s, cut %.2f m", if (active == RobotEnvelope.YUKA_MINI) "Yuka mini" else "LUBA 2", Geometry.CUT_WIDTH_M)
        if (envelope != null && RobotEnvelope.of(envelope) != active) return "refused: this phone plans with the outline $outline, not $envelope's"
        run {
            val d = JSONObject(file.readText())
            fun pts(a: JSONArray) = (0 until a.length()).map { Point(a.getJSONArray(it).getDouble(0), a.getJSONArray(it).getDouble(1)) }
            val sh = d.getJSONArray("shapes")
            val shapes = (0 until sh.length()).map { i -> sh.getJSONObject(i).let { MapShape(it.getString("id").toLong(), it.getInt("type"), pts(it.getJSONArray("points")), it.getString("name")) } }
            val pl = d.optJSONArray("placed") ?: JSONArray()
            val kept = (0 until pl.length()).associate { i -> pl.getJSONObject(i).let { it.getString("id").toLong() to pts(it.getJSONArray("points")) } }
            val map = PlacedOutlines.planning(RobotMap(shapes, true, "BLE"), kept)
            val ob = d.getJSONArray("obstacles")
            val obstacles = (0 until ob.length()).map { i -> ob.getJSONObject(i).let { LocalObstacle(it.getString("id"), ObstacleKind.valueOf(it.getString("kind")),
                it.getDouble("x"), it.getDouble("y"), it.getDouble("radiusM"), it.getDouble("marginM")) } }
            val ac = d.optJSONArray("accesses") ?: JSONArray()
            val accesses = (0 until ac.length()).map { pts(ac.getJSONArray(it)) }
            val b = d.getJSONObject("base")
            val base = MapBase(Point(b.getDouble("x"), b.getDouble("y")), "bench", b.getDouble("influenceRadiusM"), b.getDouble("entryHeadingDegrees"), b.getDouble("approachDistanceM"))
            val st = d.getJSONObject("settings")
            val zoneIds = d.getJSONArray("zoneIds").let { a -> (0 until a.length()).map { a.getString(it).toLong() } }
            val sweep = st.optString("mode") == CoverageMode.SWEEP.name
            val config = PlanningConfig(spacingM = st.getDouble("spacingM"), marginM = st.getDouble("marginM"), cutWidthM = st.getDouble("cutWidthM"),
                minimumCoverage = st.getDouble("minimumCoverage"), speedMps = st.getDouble("speedMps"), borders = st.getBoolean("borders"),
                borderPasses = st.getInt("borderPasses"), noGoPasses = st.getInt("noGoPasses"), bordersFirst = st.getBoolean("bordersFirst"),
                nearbyNoGo = st.getBoolean("nearbyNoGo"), boundary = BoundaryMeaning.RECORDED_TRACE,
                turnStyle = if (sweep) TurnStyle.SWEEP else TurnStyle.valueOf(st.optString("turnStyle", TurnStyle.FAST.name)),
                orientation = OrientationMode.valueOf(st.getString("orientation")), manualAngleDeg = st.getInt("manualAngleDeg"))
            var at = System.nanoTime()
            fun lap(): Long { val now = System.nanoTime(); val ms = (now - at) / 1_000_000; at = now; return ms }
            val routes = RoutePlanning.mission(map, obstacles, accesses, base)
            val start = RoutePlanning.missionStart(routes, null, true, base.point) ?: base.point
            val navigationMs = lap()
            val planned = RoutePlanning.coverage(PlanningRequest(map, zoneIds, start, config = config, obstacles = DockClearance.planning(obstacles, base),
                navigation = PlanningNavigation(accesses, base), end = base.point.takeIf { it != start }),
                if (sweep) CoverageMode.LINES else CoverageMode.valueOf(st.optString("mode", CoverageMode.LINES.name)))
            val coverageMs = lap()
            val preview = if (sweep) planned.preview.copy(rollingLinks = true) else planned.preview
            val engine = MowingSimulation(routes, base.point, preview, map, SimConfig(baseEntryHeadingDegrees = base.entryHeadingDegrees, baseApproachMeters = base.approachDistanceM))
            val preparationMs = lap()
            return String.format(Locale.ROOT, "replay %s (%s) · navigation %d ms · coverage %d ms · preparation %d ms · %d edges, %.0f m",
                file.name, outline, navigationMs, coverageMs, preparationMs, engine.edges.size, preview.meters)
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
