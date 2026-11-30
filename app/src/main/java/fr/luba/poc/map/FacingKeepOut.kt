package fr.luba.poc.map

import fr.luba.poc.obstacles.ObstacleDisc
import kotlin.math.cos
import kotlin.math.sin
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry as JtsGeometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.TopologyException
import org.locationtech.jts.geom.util.AffineTransformation
import org.locationtech.jts.operation.union.UnaryUnionOp

/** Keep-out cones in front of obstacles for [CoveragePlanner.plan] (setting [FacingObstacleSetting]). */
object FacingKeepOut {
    private val factory = GeometryFactory()

    /** Half-angle of the keep-out cones of [apply]: refused turns came with the obstacle within 25° of the nose. */
    const val FACING_HALF_ANGLE_DEG = 30.0

    /**
     * Rows ending facing a local obstacle: the Yuka mini refuses to turn on the spot facing an obstacle close ahead (error
     * -2804 or no rotation at all, [fr.luba.poc.autonomy.TurnStart]); on 2026-11-30 every refusal was within 1.06 m of
     * the clothes line pole and within 25° of facing it, at the ends of rows that stopped 0.50 m from it. Two cones per
     * obstacle, apex at its centre, radius [clearanceM], half-angle [FACING_HALF_ANGLE_DEG], along the rows ([rotated]
     * is the coverage turned so the rows run along x): a row end inside one would face the obstacle closer than
     * [clearanceM]. Rows passing beside it are untouched; the grass in the cones stays unmowed.
     */
    fun apply(rotated: JtsGeometry, radians: Double, obstacles: List<ObstacleDisc>, clearanceM: Double): JtsGeometry {
        if (clearanceM <= 0.0 || obstacles.isEmpty() || rotated.isEmpty) return rotated
        val turn = AffineTransformation.rotationInstance(-radians)
        val half = Math.toRadians(FACING_HALF_ANGLE_DEG)
        val cones = obstacles.flatMap { disc ->
            val centre = Coordinate(disc.x, disc.y).also { turn.transform(it, it) }
            listOf(0.0, Math.PI).map { axis ->
                val arc = (0..16).map { k -> val a = axis - half + 2 * half * k / 16
                    Coordinate(centre.x + clearanceM * cos(a), centre.y + clearanceM * sin(a)) }
                factory.createPolygon((listOf(Coordinate(centre)) + arc + Coordinate(centre)).toTypedArray())
            }
        }
        return try { rotated.difference(UnaryUnionOp.union(cones)) }
            catch (e: TopologyException) { rotated }
    }
}
