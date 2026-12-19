package fr.luba.poc.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.ui.theme.LubaColors

/**
 * Local point obstacles on the maps: solid object circled in white, the margin the route planning keeps as a light fill
 * ([LocalObstacle.planningMarginM]), then dashed the edge the mower's side stays outside when it drives past
 * ([LocalObstacle.PASS_SIDE_GAP_M] beyond the margin). 2026-12-10, user: the dashed circle was the pivot reserve (1.1 m
 * across for a 10 cm pole), read as the space the pole takes; passes now bend round small obstacles much closer
 * ([ObstacleBend]). [unit] = 1 dp on screen in the current layer: strokes and dashes stay thin when zooming.
 */
fun DrawScope.drawLocalObstacles(
    obstacles: List<LocalObstacle>,
    screen: (Point) -> Offset,
    scale: Double,
    colors: LubaColors,
    robot: RobotEnvelope = RobotEnvelope.active,
    unit: Float = 1f,
) {
    obstacles.forEach { obstacle ->
        val center = screen(Point(obstacle.x, obstacle.y))
        val margin = obstacle.radiusM + LocalObstacle.planningMarginM(obstacle.marginM)
        if (obstacle.incidents.isNotEmpty()) drawCircle(colors.ObstacleLocalStroke.copy(alpha = (0.08f + obstacle.incidents.size * 0.04f).coerceAtMost(0.35f)),
            ((margin + LocalObstacle.STRAIGHT_SIDE_GAP_M + 0.2) * scale).toFloat(), center)
        val physical = (obstacle.radiusM * scale).toFloat().coerceAtLeast(4f * unit)
        val excluded = (margin * scale).toFloat().coerceAtLeast(physical)
        val keepOut = ((margin + LocalObstacle.STRAIGHT_SIDE_GAP_M) * scale).toFloat().coerceAtLeast(excluded)
        drawCircle(colors.ObstacleLocalStroke.copy(alpha = 0.10f), keepOut, center)
        drawCircle(colors.ObstacleKeepOut, keepOut, center,
            style = Stroke(1.5f * unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * unit, 4f * unit))))
        drawCircle(colors.ObstacleLocalStroke.copy(alpha = 0.18f), excluded, center)
        drawCircle(colors.ObstacleLocalStroke, excluded, center, style = Stroke(1.25f * unit))
        drawCircle(colors.ObstacleLocalStroke, physical, center)
        drawCircle(Color.White, physical, center, style = Stroke(1.5f * unit))
    }
}

/** Extent taken by the obstacles (center ± the robot centre's distance when driving past), to frame the map. */
fun List<LocalObstacle>.extentPoints(robot: RobotEnvelope = RobotEnvelope.active): List<Point> = flatMap { obstacle ->
    val radius = LocalObstacle.passCentreM(obstacle.radiusM, obstacle.marginM, robot)
    listOf(Point(obstacle.x - radius, obstacle.y - radius), Point(obstacle.x + radius, obstacle.y + radius))
}
