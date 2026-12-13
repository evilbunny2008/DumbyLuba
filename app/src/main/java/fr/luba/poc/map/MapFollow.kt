package fr.luba.poc.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize

/**
 * "Follow the robot" map mode: the view stays centered on the robot (position glided between two readings), with the
 * zoom and rotation chosen by the user. The forced offset is only read by the drawing layers and the gestures:
 * following the robot frame by frame does not recompose the map screen.
 */
@Stable
class RobotFollow(enabled: Boolean = false) {
    var enabled by mutableStateOf(enabled)
        private set
    /** View offset that centers the robot; null: no position, user view. */
    var offset by mutableStateOf<Point?>(null)
        internal set

    /** Displayed view: the user's, recentered on the robot while following. */
    fun view(camera: MapCamera): MapCamera = offset?.takeIf { enabled }?.let { camera.copy(offset = it) } ?: camera
    fun start() { enabled = true }
    fun stop() { enabled = false; offset = null }

    companion object {
        val saver: Saver<RobotFollow, Boolean> = Saver(save = { it.enabled }, restore = { RobotFollow(it) })
    }
}

@Composable
fun rememberRobotFollow(): RobotFollow = rememberSaveable(saver = RobotFollow.saver) { RobotFollow() }

/** "Follow the mower while mowing" ([MapDisplay.followMowing]): view zoomed to about [VIEW_M] around the robot. */
object MowingFollow {
    const val VIEW_M = 12.0
    /** Zoom (1 = whole map) showing about [VIEW_M] of a map spanning [bounds]; never zooms out of a closer view. */
    fun zoom(bounds: MapBounds, current: Double): Double =
        maxOf(current, (maxOf(bounds.width, bounds.height) / VIEW_M).coerceIn(1.0, 20.0))
}

/**
 * Mowing started (or the map opened during one) with [MapDisplay.followMowing]: zoomed in on the robot and following it.
 * Once per mowing: a drag that stops the following is kept.
 */
@Composable
fun FollowMowingOnStart(follow: RobotFollow, running: Boolean, bounds: MapBounds, camera: () -> MapCamera, onCamera: (MapCamera) -> Unit) {
    LaunchedEffect(running) {
        if (!running || !MapDisplaySettings.current.followMowing) return@LaunchedEffect
        onCamera(camera().let { it.copy(zoom = MowingFollow.zoom(bounds, it.zoom)) })
        follow.start()
    }
}

/**
 * Overlays covering the map while it follows the robot, measured as they are laid out (map pixels; null: none shown):
 * the live camera thumbnail at the top and the stack of bottom panels. Plain fields, read on each glide frame.
 */
class FollowInsets {
    /** Top of the map box in root coordinates, to bring the camera thumbnail's root bounds into map pixels. */
    var mapTop = 0f
    /** Bottom edge of the camera thumbnail, map pixels. */
    var cameraBottom: Float? = null
    /** Top edge of the highest bottom panel, map pixels. */
    var panelsTop: Float? = null

    /**
     * Top of the visible band: under the camera thumbnail when it sits in the upper half, else [header]. 2026-12-13,
     * user: the followed robot should sit midway between the video and the mowing panel.
     */
    fun top(header: Float, height: Int): Float =
        maxOf(header, cameraBottom?.takeIf { it < height / 2f } ?: 0f)

    /** Height covered at the bottom: from the highest panel down, else [fallback]. */
    fun bottom(fallback: Float, height: Int): Float =
        panelsTop?.takeIf { it > height / 2f }?.let { height - it } ?: fallback
}

/**
 * Follow driver: recomputes the offset on each frame of the robot glide, at the current zoom and rotation.
 * Target: center of the visible part of the map, between the top overlays ([top]) and the bottom panels ([bottom]).
 */
@Composable
fun RobotFollowDriver(follow: RobotFollow, camera: MapCamera, robot: DisplayPose?, size: IntSize, top: () -> Float, bottom: () -> Float,
                      projection: (Size) -> MapProjection) {
    if (!follow.enabled) return
    val pose = rememberSmoothedPose(robot)
    SideEffect {
        if (pose == null || size.width <= 0 || size.height <= 0) { follow.offset = null; return@SideEffect }
        val w = size.width.toDouble(); val h = size.height.toDouble()
        val at = projection(Size(size.width.toFloat(), size.height.toFloat())).screen(pose.point)
        val visibleTop = top().toDouble().coerceIn(0.0, h); val visibleBottom = (h - bottom()).coerceIn(visibleTop, h)
        follow.offset = camera.following(Point(at.x.toDouble(), at.y.toDouble()), Point(w / 2, h / 2),
            Point(w / 2, (visibleTop + visibleBottom) / 2)).offset
    }
}
