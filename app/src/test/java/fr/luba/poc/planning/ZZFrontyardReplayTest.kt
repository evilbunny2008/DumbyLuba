package fr.luba.poc.planning

import fr.luba.poc.map.*
import fr.luba.poc.simulation.MapBase
import org.json.JSONObject
import org.junit.Test

/** TEMPORARY replay of the user's Frontyard planning failure (2026-11-29); not to be committed. */
class ZZFrontyardReplayTest {
    @Test fun replay() {
        val json = JSONObject(java.io.File("/tmp/claude-1000/-home-duane-AndroidStudioProjects-DumbyLuba/74a8bb52-fb9b-4bdd-b57d-bdd8b7ed2c8f/scratchpad/diag/map.json").readText())
        val array = json.getJSONArray("shapes")
        val shapes = (0 until array.length()).map { i ->
            val s = array.getJSONObject(i); val p = s.getJSONArray("points")
            MapShape(s.getString("id").toLong(), s.getInt("type"), (0 until p.length()).map { k ->
                Point(p.getJSONArray(k).getDouble(0), p.getJSONArray(k).getDouble(1)) }, s.getString("name"))
        }
        val st = json.getJSONObject("station")
        val base = MapBase(Point(st.getDouble("x"), st.getDouble("y")), "station", entryHeadingDegrees = st.getDouble("heading"))
        val map = RobotMap(shapes, true, "user-map")
        val zone = shapes.first { it.name == "Frontyard" }
        for (mode in listOf(CoverageMode.LINES, CoverageMode.CHECKERBOARD, CoverageMode.ZAMBONI, CoverageMode.SPIRAL, CoverageMode.OPTIMIZED)) {
            val request = PlanningRequest(map, listOf(zone.id), base.point,
                config = PlanningConfig(spacingM = 0.25, minimumCoverage = 0.95, boundary = BoundaryMeaning.RECORDED_TRACE,
                    outerOffsetM = OuterOffsetSetting.DEFAULT_M),
                navigation = PlanningNavigation(emptyList(), base))
            val r = RoutePlanning.calculate(request, mode)
            val s = r.selected
            println("REPLAY $mode selected=${s.name} ${s.status} angles=${s.preview?.zoneAngles} " +
                "target=%.3f covered=%.3f uncovered=%.3f diag=${s.diagnostics}".format(s.metrics?.targetAreaM2 ?: -1.0, s.metrics?.coveredAreaM2 ?: -1.0, s.metrics?.uncoveredAreaM2 ?: -1.0))
            r.candidates.forEach { c -> println("REPLAY   cand ${c.name} ${c.status} cov=%.4f covered=%.3f ${c.diagnostics}".format(c.metrics?.coverage ?: -1.0, c.metrics?.coveredAreaM2 ?: -1.0)) }
        }
    }
}
