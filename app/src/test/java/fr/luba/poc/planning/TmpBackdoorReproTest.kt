package fr.luba.poc.planning

import fr.luba.poc.map.*
import org.json.JSONObject
import org.junit.Test
import java.io.File

class TmpBackdoorReproTest {
    @Test(timeout = 900000) fun backdoor() {
        val json = JSONObject(File("/tmp/claude-1000/-home-duane-AndroidStudioProjects-DumbyLuba/74a8bb52-fb9b-4bdd-b57d-bdd8b7ed2c8f/scratchpad/diag/map-b5f790fedf17cfb4e6770d720d9c6de7d47a10f3ebae96821d6b7af0f31c806a.json").readText())
        val a = json.getJSONArray("shapes")
        val shapes = (0 until a.length()).map { i -> val s = a.getJSONObject(i); val p = s.getJSONArray("points")
            MapShape(s.getString("id").toLong(), s.getInt("type"), (0 until p.length()).map { j -> Point(p.getJSONArray(j).getDouble(0), p.getJSONArray(j).getDouble(1)) }, s.optString("name")) }
        val corr = MapCorrectionStore(File("/tmp/claude-1000/-home-duane-AndroidStudioProjects-DumbyLuba/74a8bb52-fb9b-4bdd-b57d-bdd8b7ed2c8f/scratchpad/diag")).load()
        val map = MapCorrections.apply(RobotMap(shapes, true, "phone"), corr).map
        val zone = map.shapes.first { it.name == "Backdoor" }
        val seed = Geometry.plan(zone.points, map.shapes.filter { it.kind == ShapeKind.NO_GO }.map { it.points }, spacing = 0.15, recordedBoundary = true)
        val pole = PlanningObstacle(Point(-3.801077878706704, -3.264916642475829), 0.05 + 0.1)
        for (orientation in listOf(OrientationMode.AUTOMATIC)) for (obs in listOf(emptyList(), listOf(pole))) {
            val r = RoutePlanning.calculate(PlanningRequest(map, listOf(zone.id), seed.cuttingPaths.first().first(), obstacles = obs,
                config = PlanningConfig(spacingM = 0.15, minimumCoverage = 0.95, boundary = BoundaryMeaning.RECORDED_TRACE, borders = true, borderPasses = 0, noGoPasses = 0,
                    orientation = orientation, candidateBudget = 4, localSearchBudget = 8))).selected
            println("REPRO pole=${obs.isNotEmpty()} valid=${r.valid} cov=${r.metrics?.coverage} target=${r.metrics?.targetAreaM2} residual=${r.metrics?.uncoveredAreaM2} ${r.diagnostics}")
        }
    }
}
