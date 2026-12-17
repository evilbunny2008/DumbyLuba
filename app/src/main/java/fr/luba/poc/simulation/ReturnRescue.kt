package fr.luba.poc.simulation

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.map.RobotMap
import fr.luba.poc.map.ShapeKind
import fr.luba.poc.map.kind
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.operation.distance.DistanceOp

/**
 * Where to take a robot stranded outside the zones it holds before it can return to the dock (2026-12-18, user: when the
 * recharge request fails, move the mower to the nearest area in its memory that can go to the dock). The nearest point
 * inside such a zone, its chassis clear of the edge, within [MAX_DISTANCE_M]; [reaches] says whether the dock can be
 * reached from a point (the route planner's surface of the dock approach).
 */
object ReturnRescue {
    /** Gaps beyond half the chassis width tried, shallow first: the nearest point the planner accepts. */
    val INSETS_M = listOf(0.35, 0.6, 1.0)
    /** Longest blades-off drive across unmapped ground to get back onto the map. */
    const val MAX_DISTANCE_M = 12.0

    data class Target(val point: Point, val zone: MapShape, val distanceM: Double)

    fun target(map: RobotMap, here: Point, robot: RobotEnvelope = RobotEnvelope.active, reaches: (Point) -> Boolean): Target? {
        val factory = GeometryFactory()
        val at = factory.createPoint(Coordinate(here.x, here.y))
        return map.shapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 }.mapNotNull { zone ->
            val ring = (zone.points + zone.points.first()).map { Coordinate(it.x, it.y) }.toTypedArray()
            val polygon = runCatching { factory.createPolygon(ring).buffer(0.0) }.getOrNull() ?: return@mapNotNull null
            INSETS_M.firstNotNullOfOrNull { inset ->
                val inner = polygon.buffer(-(robot.halfWidthM + inset))
                if (inner.isEmpty) return@firstNotNullOfOrNull null
                val near = DistanceOp.nearestPoints(inner, at)[0]
                val point = Point(near.x, near.y)
                val distance = point.distance(here)
                if (distance <= MAX_DISTANCE_M && runCatching { reaches(point) }.getOrDefault(false)) Target(point, zone, distance) else null
            }
        }.minByOrNull { it.distanceM }
    }
}
