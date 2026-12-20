package fr.luba.poc.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.vision.CameraGeometry
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Joystick drive seen from the front camera, like a car's reversing guides (2026-12-17, user): the curvature the
 * joystick commands now (1/m, left positive), null when not driving forward. Set by [fr.luba.poc.manual.ManualDrive].
 */
object JoystickPath {
    var curvature by mutableStateOf<Double?>(null)
}

/**
 * Where the chassis sides will pass on an arc of constant [curvature], as frame points (0..1 of the 4:3 picture, y down)
 * through [CameraGeometry]. Pure: tested without a screen.
 */
object WheelPath {
    /** Ground point on one side line: [aheadM] in front of the bumper, its frame position [x], [y]. */
    data class Mark(val aheadM: Double, val x: Double, val y: Double)

    const val REACH_M = 3.0
    private const val STEP_M = 0.05
    /** Nearest ground shown: the bumper itself is below the picture. */
    private const val NEAREST_M = 0.05
    /** Distance marks across the path, metres in front of the bumper. */
    val TICKS_M = listOf(0.5, 1.0, 2.0)

    /** Left and right side lines, nearest point first; a line ends where the arc turns back towards the robot. */
    fun sides(curvature: Double, geometry: CameraGeometry, robot: RobotEnvelope = RobotEnvelope.active): List<List<Mark>> =
        listOf(robot.halfWidthM, -robot.halfWidthM).map { side -> line(curvature, side, geometry, robot) }

    private fun line(curvature: Double, left: Double, geometry: CameraGeometry, robot: RobotEnvelope): List<Mark> {
        val out = mutableListOf<Mark>()
        var s = 0.0
        var last = Double.NEGATIVE_INFINITY
        // Arc length of the centre line: a full half turn at most.
        val limit = if (abs(curvature) < 1e-6) REACH_M + robot.frontM else minOf(REACH_M + robot.frontM, Math.PI / abs(curvature))
        while (s <= limit) {
            val k = curvature
            // Centre on the arc (robot frame: x forward, y left), then the side point along the arc's normal.
            val cx = if (abs(k) < 1e-6) s else sin(k * s) / k
            val cy = if (abs(k) < 1e-6) 0.0 else (1 - cos(k * s)) / k
            val px = cx - sin(k * s) * left
            val py = cy + cos(k * s) * left
            val ahead = px - robot.frontM
            if (ahead < last) break
            last = ahead
            if (ahead >= NEAREST_M) {
                if (ahead > REACH_M) break
                val d = ahead + geometry.behindM
                out += Mark(ahead, geometry.centerX + (-py) * geometry.fx / d, geometry.horizon + geometry.heightFy / d)
            }
            s += STEP_M
        }
        return out
    }
}

/**
 * The two side lines over the live picture while the joystick drives forward ([JoystickPath]): green within 0.5 m of the
 * bumper, amber to 1 m, red beyond (2026-12-20, user: green in front of the mower, then yellow, then red), with marks
 * across at 0.5, 1 and 2 m. The stream is 4:3, centred in the box.
 */
@Composable
fun BoxScope.WheelPathOverlay(shown: Boolean) {
    val curvature = JoystickPath.curvature
    if (!shown) return
    // Straight ahead while the joystick is idle (2026-12-18, user: always shown, not only while driving).
    val sides = WheelPath.sides(curvature ?: 0.0, CameraGeometry.current)
    Canvas(Modifier.matchParentSize()) {
        val picture = minOf(size.width, size.height * 4f / 3f); val left = (size.width - picture) / 2f
        fun at(m: WheelPath.Mark) = Offset(left + m.x.toFloat() * picture, m.y.toFloat() * size.height)
        val width = 3.dp.toPx()
        sides.forEach { line -> line.zipWithNext().forEach { (a, b) -> segment(at(a), at(b), colour(a.aheadM), width) } }
        WheelPath.TICKS_M.forEach { tick ->
            val ends = sides.mapNotNull { line -> line.firstOrNull { it.aheadM >= tick } }
            if (ends.size == 2) segment(at(ends[0]), at(ends[1]), colour(tick - 0.01), width * 0.7f)
        }
    }
}

private fun colour(aheadM: Double) = when {
    aheadM < 0.5 -> Color(0xFF43A047)
    aheadM < 1.0 -> Color(0xFFFFC107)
    else -> Color(0xFFE53935)
}

private fun DrawScope.segment(a: Offset, b: Offset, colour: Color, width: Float) {
    val path = Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y) }
    drawPath(path, Color.Black.copy(alpha = 0.55f), style = Stroke(width + 2.dp.toPx(), cap = StrokeCap.Round))
    drawPath(path, colour.copy(alpha = 0.9f), style = Stroke(width, cap = StrokeCap.Round))
}
