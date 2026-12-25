package fr.luba.poc.map

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import fr.luba.poc.ui.components.LubaTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import fr.luba.poc.Clock
import fr.luba.poc.i18n.tr
import fr.luba.poc.obstacles.ObstacleKind
import fr.luba.poc.ui.components.LubaDialog
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.components.SecondaryPillButton
import fr.luba.poc.ui.theme.Dimens
import fr.luba.poc.ui.theme.LubaColors
import fr.luba.poc.ui.theme.MammotionColors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Edit tool of the selected shape. */
internal enum class EditTool(private val en: String, private val fr: String) {
    POINTS("Points", "Points"), EDGE("Edge", "Bord"), SHAPE("Shape", "Forme"), OFFSET("Offset", "Décalage"),
    /** Zones only: join a neighbouring zone into this one ([MergedZones]). */
    MERGE("Merge", "Fusion"),
    /** Zones only: cut along a drawn line into two zones, this one keeping the larger part ([EdgeRedraw.split]). */
    SPLIT("Split", "Couper");
    val label: String get() = tr(en, fr)
}

/**
 * Addition in progress: drawn no-go zone, simple-shape no-go zone, round obstacle, mowing path, drawn zone, drawn passage.
 * [ZONE] and [PASSAGE]: placed point by point on the map like a drawn no-go (2026-12-17, user: add an area or a no-go by
 * touching the correction map, not only by driving).
 */
internal enum class Creating { TRACE, SHAPE, OBSTACLE, PATH, ZONE, PASSAGE;
    /** Placed point by point by tapping the map. */
    val drawn: Boolean get() = this == TRACE || this == ZONE || this == PASSAGE
    /** An open line (no side from the last point back to the first). */
    val open: Boolean get() = this == PATH || this == PASSAGE
}

/** Handle grabbed at the start of a drag. */
private sealed interface Grab {
    data class Vertex(val index: Int) : Grab
    data class Insert(val after: Int) : Grab
    data class Center(val dx: Double, val dy: Double) : Grab
    data object Resize : Grab
    data object Rotate : Grab
}

/** Preview computed off the UI thread: candidate correction, resulting map, added / removed areas. */
internal class EditorPreview(
    val candidate: MapCorrection?,
    val result: CorrectedMap,
    val added: List<List<Point>>,
    val removed: List<List<Point>>,
    val beforeArea: Double?,
    val afterArea: Double?,
    val outsideM2: Double,
    /** Refused draft (self-crossing, too small): reason displayed, nothing to validate. */
    val refusal: String? = null,
    /** Editor state that produced this preview: a preview of an earlier state cannot be validated. */
    val key: List<Any?> = emptyList(),
)

/** Screen distance under which a dragged boundary point snaps onto the mower. */
private val SNAP_TO_ROBOT = 28.dp
/** Screen distances under which a dragged point snaps onto a point, else a line, of the map. */
private val SNAP_TO_POINT = 20.dp
private val SNAP_TO_LINE = 14.dp

/** Gesture functions of the last composition (the gesture block, started once, reads them again on each event). */
private class GestureHandlers(
    val view: EditorView,
    val hit: (Offset) -> Grab?,
    val dragStart: (Grab) -> Grab,
    val drag: (Grab, Point) -> Unit,
    val dragEnd: () -> Unit,
    val tap: (Offset) -> Unit,
)

/** Map (m) ↔ screen (px) mapping of the editor: framing of the Mammotion map then camera (zoom, rotation, panning). */
private class EditorView(val projection: MapProjection, val camera: MapCamera, val center: Point) {
    val pxPerMeter: Double get() = projection.scale * camera.zoom
    fun screen(p: Point): Offset {
        val l = projection.screen(p)
        val a = Math.toRadians(camera.rotation)
        val dx = (l.x - center.x) * camera.zoom
        val dy = (l.y - center.y) * camera.zoom
        return Offset((center.x + camera.offset.x + dx * cos(a) - dy * sin(a)).toFloat(),
            (center.y + camera.offset.y + dx * sin(a) + dy * cos(a)).toFloat())
    }
    fun map(o: Offset): Point {
        val l = camera.inverse(Point(o.x.toDouble(), o.y.toDouble()), center)
        return projection.map(Offset(l.x.toFloat(), l.y.toFloat()))
    }
}

/**
 * Full-screen editor of the map's **local corrections**: edit of a zone or a no-go zone (points, redrawn edge, shape
 * added or removed, offset), new no-go zones (drawing, shape, obstacle) and list of corrections (disable, show, edit,
 * delete, restore all). The Mammotion map [raw] is never modified: [onSave] receives the full list of corrections and
 * returns false if it could not be saved.
 */
@Composable
fun MapCorrectionEditor(
    raw: RobotMap,
    corrections: List<MapCorrection>,
    onSave: (List<MapCorrection>) -> Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    robot: RobotPose? = null,
    driveControls: (@Composable () -> Unit)? = null,
    // Saved obstacles, drawn as on the main map (2026-12-18, user: a pot refusing a passage did not show here).
    obstacles: List<fr.luba.poc.obstacles.LocalObstacle> = emptyList(),
    // 2026-12-25, user: a selected zone, passage or no-go offers Delete here. A robot element is deleted from the robot
    // (sync runner, after a confirmation); null when there is no robot link.
    onDeleteFromRobot: ((MapShape) -> Boolean)? = null,
) {
    val colors = MammotionColors
    val density = LocalDensity.current
    val corrected = remember(raw, corrections) { MapCorrections.apply(raw, corrections) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var tool by remember { mutableStateOf(EditTool.POINTS) }
    var creating by remember { mutableStateOf<Creating?>(null) }
    var editingId by remember { mutableStateOf<Long?>(null) }
    // Boundary being edited (Points, Edge, no-go drawing), its starting point and the history for ↶.
    var draft by remember { mutableStateOf<List<Point>?>(null) }
    var draftBase by remember { mutableStateOf<List<Point>?>(null) }
    var history by remember { mutableStateOf(listOf<List<Point>>()) }
    var usedPoints by remember { mutableStateOf(false) }
    var usedEdge by remember { mutableStateOf(false) }
    var edgeLine by remember { mutableStateOf(listOf<Point>()) }
    var otherSide by remember { mutableStateOf(false) }
    var selectedVertex by remember { mutableStateOf<Int?>(null) }
    var deletingShape by remember { mutableStateOf<MapShape?>(null) }
    var nudgeTarget by remember { mutableStateOf(NudgeTarget.POINT) }
    var primitive by remember { mutableStateOf<PrimitiveShape?>(null) }
    var removing by remember { mutableStateOf(false) }
    var offset by remember { mutableFloatStateOf(0f) }
    var mergeWith by remember { mutableStateOf<Long?>(null) }
    var obstacleKind by remember { mutableStateOf(ObstacleKind.TREE) }
    var listOpen by remember { mutableStateOf(false) }
    // Passage of the robot map whose points are being moved ([EditedPassage]); null for a passage drawn on the phone.
    var passageTarget by remember { mutableStateOf<Long?>(null) }
    var showOriginal by remember { mutableStateOf(false) }
    var undoList by remember { mutableStateOf<List<MapCorrection>?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<AddedZone?>(null) }
    var newName by remember { mutableStateOf("") }
    var camera by remember { mutableStateOf(MapCamera()) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var driveOpen by remember { mutableStateOf(false) }
    val snapPx = with(density) { SNAP_TO_ROBOT.toPx() }
    val snapPointPx = with(density) { SNAP_TO_POINT.toPx() }
    val snapLinePx = with(density) { SNAP_TO_LINE.toPx() }

    val target: MapShape? = selectedId?.let { id -> corrected.map.shapes.firstOrNull { it.id == id } }
    val editing: MapCorrection? = editingId?.let { id -> corrections.firstOrNull { it.id == id } }
    val bounds = remember(raw) { MapBounds.of(raw.shapes.flatMap { it.points }) }
    val view = run {
        val w = size.width.toFloat().coerceAtLeast(1f)
        val h = size.height.toFloat().coerceAtLeast(1f)
        val top = with(density) { 96.dp.toPx() }
        val proj = mapScreenProjection(bounds, Size(w, h), top, h * 0.40f)
        EditorView(proj, camera, Point(w / 2.0, h / 2.0))
    }

    fun resetEdit() {
        selectedId = null; tool = EditTool.POINTS; creating = null; editingId = null
        draft = null; draftBase = null; history = emptyList(); usedPoints = false; usedEdge = false
        edgeLine = emptyList(); otherSide = false; selectedVertex = null; primitive = null; removing = false; offset = 0f
        mergeWith = null; passageTarget = null
    }

    fun commit(list: List<MapCorrection>, message: String, undoable: Boolean = false) {
        val before = corrections
        if (onSave(list)) {
            undoList = if (undoable) before else null
            notice = message
            resetEdit()
        } else notice = tr("Could not save", "Enregistrement impossible")
    }

    /** Primitive placed at the center of the screen, at a readable size. */
    fun newPrimitive(kind: PrimitiveKind, sizeM: Double): PrimitiveShape {
        val c = view.map(Offset(view.center.x.toFloat(), (size.height * 0.30f)))
        return PrimitiveShape(kind, c, sizeM, sizeM)
    }

    fun startTool(t: EditTool, shape: MapShape? = target) {
        if (shape == null) return
        val pointTools = setOf(EditTool.POINTS, EditTool.EDGE, EditTool.SPLIT)
        if (t !in pointTools && tool in pointTools && draft != null && draft != draftBase) {
            notice = tr("Validate or discard the current edit before changing tools", "Validez ou abandonnez la retouche en cours avant de changer d'outil"); return
        }
        if (t != EditTool.SHAPE) primitive = null
        if (t != EditTool.OFFSET) offset = 0f
        if (t != EditTool.MERGE) mergeWith = null
        if (t !in pointTools) { draft = null; draftBase = null; history = emptyList() }
        tool = t; selectedVertex = null; edgeLine = emptyList()
        if (t in pointTools && draft == null) { draft = shape.points; draftBase = shape.points }
        if (t == EditTool.SHAPE && primitive == null) primitive = newPrimitive(PrimitiveKind.SQUARE, 1.0)
    }

    fun pushHistory() { draft?.let { history = history + listOf(it) } }

    fun reopen(c: MapCorrection) {
        resetEdit(); listOpen = false; editingId = c.id
        when (c) {
            is ShapeOffset -> { selectedId = c.target; tool = EditTool.OFFSET; offset = c.distanceM.toFloat() }
            is ShapePatch -> { selectedId = c.target; tool = EditTool.SHAPE; primitive = c.primitive; removing = c.removing }
            is MergedZones -> { selectedId = c.target; tool = EditTool.MERGE; mergeWith = c.absorbed }
            is AddedNoGo -> when (c.origin) {
                NoGoOrigin.TRACE -> { creating = Creating.TRACE; draft = c.points }
                NoGoOrigin.SHAPE -> { creating = Creating.SHAPE; primitive = c.primitive }
                NoGoOrigin.OBSTACLE -> {
                    creating = Creating.OBSTACLE; primitive = c.primitive
                    obstacleKind = ObstacleKind.entries.firstOrNull { it.matches(c.label) } ?: ObstacleKind.OTHER
                }
            }
            // DumbyLuba zone or passage: not reopened (its outline is edited by tapping it on the map, as a new correction).
            // Exact mowing path: an open line of waypoints, dragged, added ("+") or deleted one by one.
            is AddedMowPath -> { creating = Creating.PATH; draft = c.points; draftBase = c.points }
            // Drawn passage not yet in the robot: its points dragged, added ("+") or removed like when it was drawn
            // (2026-12-17, user: a passage drawn on the correction screen could not be changed by touching it).
            is AddedPassage -> { creating = Creating.PASSAGE; draft = c.points; draftBase = c.points }
            is EditedPassage -> { creating = Creating.PASSAGE; passageTarget = c.target; draft = c.points; draftBase = c.points }
            is AddedZone -> Unit
        }
    }

    // Candidate correction and resulting map, recomputed after a short pause (smooth dragging).
    // Zone chosen to merge into the selected one: as it stands now, or as it was merged when the merge is reopened.
    val mergePartner: MapShape? = mergeWith?.let { id -> corrected.map.shapes.firstOrNull { it.id == id }
        ?: (editing as? MergedZones)?.takeIf { it.absorbed == id }?.let { MapShape(id, 0, it.absorbedPoints, it.absorbedName) } }
    val previewKey = listOf<Any?>(corrections, raw, selectedId, tool, creating, editingId, draft, draftBase, primitive, removing, offset, obstacleKind, mergeWith,
        edgeLine.takeIf { tool == EditTool.SPLIT }, passageTarget)
    val preview by produceState<EditorPreview?>(null, corrections, raw, selectedId, tool, creating, editingId, draft, draftBase,
        primitive, removing, offset, obstacleKind, dragging, mergeWith, edgeLine, passageTarget) {
        if (dragging) return@produceState
        val key = previewKey
        delay(40.milliseconds)
        value = withContext(Dispatchers.Default) {
            runCatching {
                val draftKind = when (creating) { Creating.TRACE -> ShapeKind.NO_GO; Creating.ZONE -> ShapeKind.ZONE; else -> target?.kind ?: ShapeKind.ZONE }
                val drafted = creating == Creating.TRACE || creating == Creating.ZONE || (creating == null && target != null && (tool == EditTool.POINTS || tool == EditTool.EDGE))
                val refusal = if (creating?.open == true) draft?.takeIf { creating == Creating.PATH || it.size >= 2 }?.let { (MapCorrections.checkPath(it) as? ShapeResult.Refused)?.reason }
                    else draft?.takeIf { drafted && it.size >= 3 }?.let { (MapCorrections.check(it, draftKind) as? ShapeResult.Refused)?.reason }
                val candidate = if (refusal != null) null else candidate(corrections, raw, target, editing, editingId, tool, creating, draft, draftBase,
                    usedPoints, usedEdge, primitive, removing, offset.toDouble(), obstacleKind, mergePartner,
                    if (tool == EditTool.MERGE) BorderTypeRepository.wallLines(corrected.map) + BorderTypeRepository.dangerLines(corrected.map) else emptyList(),
                    edgeLine, passageTarget)
                val list = when {
                    candidate == null -> corrections
                    editingId != null -> corrections.map { if (it.id == candidate.id) candidate else it }
                    else -> corrections + candidate
                }
                val result = if (candidate == null) corrected else MapCorrections.apply(raw, list)
                val shapeId = candidate?.let(MapCorrections::shapeOf)
                val after = shapeId?.let { id -> result.map.shapes.firstOrNull { it.id == id } }
                val original = shapeId?.let { id -> raw.shapes.firstOrNull { it.id == id } }
                val before = shapeId?.let { id -> corrected.map.shapes.firstOrNull { it.id == id } }
                // Areas gained and lost: closed outlines only. 2026-12-25: a robot passage cut down to its two ends threw
                // here (a line is no polygon), the whole preview came out empty ("no change") and Validate stayed grey.
                val closed = after != null && after.kind != ShapeKind.PASSAGE
                val (add, cut) = if (closed && original != null) runCatching { MapCorrections.diff(original.points, requireNotNull(after).points) }
                    .getOrDefault("" to "") else "" to ""
                EditorPreview(candidate, result, MapCorrections.rings(add), MapCorrections.rings(cut),
                    before?.points?.takeIf { closed }?.let(MapCorrections::polygonArea), after?.points?.takeIf { closed }?.let(MapCorrections::polygonArea),
                    if (after != null && original != null && after.kind == ShapeKind.ZONE) MapCorrections.outside(after.points, original.points) else 0.0,
                    refusal, key)
            }.getOrNull()
        }
    }

    val freshPreview = preview?.takeIf { it.key == previewKey }
    val drafting = creating?.drawn == true || creating == Creating.PATH || (target != null && (tool == EditTool.POINTS || tool == EditTool.EDGE || tool == EditTool.SPLIT))
    val draftedId = when {
        creating == Creating.TRACE -> editingId?.let(MapCorrections::shapeId)
        drafting -> selectedId
        else -> null
    }
    val shownMap = when {
        showOriginal -> raw
        drafting -> corrected.map.copy(shapes = corrected.map.shapes.filter { it.id != draftedId },
            mowPaths = corrected.map.mowPaths.filter { creating != Creating.PATH || it.id != editingId })
        else -> preview?.result?.map ?: corrected.map
    }
    val primitiveShown = primitive != null && (creating == Creating.SHAPE || creating == Creating.OBSTACLE || (target != null && tool == EditTool.SHAPE))
    val handlePx = with(density) { 22.dp.toPx() }
    val spacingPx = with(density) { 26.dp.toPx() }
    val rotateExtraPx = with(density) { 36.dp.toPx() }

    fun vertexHandles(points: List<Point>): List<Int> =
        PointEditing.handles(points, spacingPx.toDouble()) { p -> view.screen(p).let { Point(it.x.toDouble(), it.y.toDouble()) } }

    // Handles of the line being edited: every point of a no-go drawing; on a dense line those far enough apart on screen,
    // and both ends of a mowing path.
    fun editHandles(points: List<Point>): List<Int> = when (creating) {
        Creating.TRACE, Creating.ZONE, Creating.PASSAGE -> points.indices.toList()
        Creating.PATH -> (vertexHandles(points) + points.lastIndex).distinct()
        else -> vertexHandles(points)
    }

    // Points the arrow buttons move ([NudgePad]): the chosen point or the side before / after it, while points are edited:
    // every kind of line, drawn areas, no-go zones and passages included (2026-12-18, user request).
    val nudging = selectedVertex != null && (creating == Creating.PATH || creating?.drawn == true ||
        (creating == null && target != null && tool == EditTool.POINTS))
    fun nudged(points: List<Point>): List<Int>? = selectedVertex?.takeIf { nudging && it in points.indices }
        ?.let { Nudge.indices(points, it, editHandles(points), nudgeTarget, creating?.open != true) }
    fun nudge(sx: Int, sy: Int) {
        val d = draft ?: return
        val moved = nudged(d) ?: return
        val c = Offset(size.width / 2f, size.height / 2f)
        val a = view.map(c); val b = view.map(c + Offset(sx * 100f, sy * 100f))
        val len = a.distance(b).takeIf { it > 0 } ?: return
        pushHistory(); usedPoints = true
        draft = Nudge.shift(d, moved, (b.x - a.x) / len * Nudge.STEP_M, (b.y - a.y) / len * Nudge.STEP_M)
    }

    // Passage points where the sync would likely fail ([fr.luba.poc.mapsync.MapSyncPlanner.riskyPassagePoints]).
    val riskyPoints = remember(draft, creating, raw, obstacles) {
        draft?.takeIf { creating == Creating.PASSAGE }?.let { fr.luba.poc.mapsync.MapSyncPlanner.riskyPassagePoints(raw, it, obstacles) }.orEmpty()
    }

    fun insertMarks(points: List<Point>, handles: List<Int>): List<Pair<Int, Point>> {
        val n = points.size
        if (n < (if (creating?.open == true) 2 else 3)) return emptyList()
        // A mowing path or a passage is open: no "+" between its last point and its first.
        return handles.filter { creating?.open != true || it < n - 1 }.mapNotNull { i ->
            val j = (i + 1) % n
            if (j !in handles) return@mapNotNull null
            val a = view.screen(points[i]); val b = view.screen(points[j])
            if ((a - b).getDistance() < spacingPx * 2.2f) null else i to Point((points[i].x + points[j].x) / 2, (points[i].y + points[j].y) / 2)
        }
    }

    fun rotateHandle(p: PrimitiveShape): Point = p.toMap(Point(0.0, p.heightM / 2 + rotateExtraPx / view.pxPerMeter))
    fun resizeHandle(p: PrimitiveShape): Point = if (p.kind == PrimitiveKind.CIRCLE) p.toMap(Point(p.widthM / 2, 0.0)) else p.corner()

    fun hit(o: Offset): Grab? {
        val reach = handlePx * 1.2f
        primitive?.takeIf { primitiveShown }?.let { p ->
            if (p.kind != PrimitiveKind.CIRCLE && (view.screen(rotateHandle(p)) - o).getDistance() <= reach) return Grab.Rotate
            if ((view.screen(resizeHandle(p)) - o).getDistance() <= reach) return Grab.Resize
            val m = view.map(o)
            if (Geometry.inside(m, p.polygon()) || (view.screen(p.center) - o).getDistance() <= reach) return Grab.Center(m.x - p.center.x, m.y - p.center.y)
        }
        val points = draft
        if (points != null && (creating?.drawn == true || creating == Creating.PATH || (target != null && tool == EditTool.POINTS))) {
            val handles = editHandles(points)
            handles.filter { (view.screen(points[it]) - o).getDistance() <= reach }
                .minByOrNull { (view.screen(points[it]) - o).getDistance() }?.let { return Grab.Vertex(it) }
            insertMarks(points, handles).firstOrNull { (view.screen(it.second) - o).getDistance() <= reach }
                ?.let { return Grab.Insert(it.first) }
        }
        return null
    }

    fun dragStart(g: Grab): Grab {
        dragging = true
        return when (g) {
            is Grab.Insert -> { pushHistory(); draft = PointEditing.insertAfter(requireNotNull(draft), g.after); usedPoints = true; Grab.Vertex(g.after + 1) }
            is Grab.Vertex -> { pushHistory(); usedPoints = true; selectedVertex = g.index; g }
            else -> g
        }
    }

    fun drag(g: Grab, m: Point) {
        val p = primitive
        when (g) {
            // A point dragged near the mower lands exactly on it: a fingertip can't place it that precisely (2026-12-05);
            // else on a nearby point, else on a nearby line of the map ([DragSnap]).
            is Grab.Vertex -> draft = draft?.let { d ->
                val snapped = robot?.position?.takeIf { (view.screen(it) - view.screen(m)).getDistance() <= snapPx }
                    ?: DragSnap.onMap(shownMap, d, g.index, creating?.open != true && creating != Creating.TRACE, m,
                        snapPointPx / view.pxPerMeter, snapLinePx / view.pxPerMeter)
                PointEditing.move(d, g.index, snapped)
            }
            is Grab.Center -> if (p != null) primitive = p.copy(center = Point(m.x - g.dx, m.y - g.dy))
            Grab.Resize -> if (p != null) {
                val local = p.toLocal(m)
                val minS = PrimitiveShape.MIN_SIZE_M
                val maxS = PrimitiveShape.MAX_SIZE_M
                primitive = if (p.kind == PrimitiveKind.CIRCLE) {
                    val d = (2 * m.distance(p.center)).coerceIn(minS, maxS)
                    p.copy(widthM = d, heightM = d)
                } else p.copy(widthM = (2 * abs(local.x)).coerceIn(minS, maxS), heightM = (2 * abs(local.y)).coerceIn(minS, maxS))
            }
            Grab.Rotate -> if (p != null) {
                val deg = Math.toDegrees(atan2(m.y - p.center.y, m.x - p.center.x)) - 90.0
                primitive = p.copy(rotationDeg = MapCamera.signedDegrees(deg))
            }
            is Grab.Insert -> Unit
        }
    }

    fun tap(o: Offset) {
        val m = view.map(o)
        notice = null
        when {
            // A tap on a point already placed chooses it for the arrow buttons; elsewhere it adds the next point.
            creating?.drawn == true && !(creating == Creating.PASSAGE && (editingId != null || passageTarget != null)) -> {
                val g = hit(o)
                if (g is Grab.Vertex) selectedVertex = g.index
                else { pushHistory(); draft = (draft ?: emptyList()) + m; selectedVertex = null }
            }
            creating == Creating.SHAPE || creating == Creating.OBSTACLE -> primitive = primitive?.copy(center = m)
            target != null && (tool == EditTool.EDGE || tool == EditTool.SPLIT) -> edgeLine = edgeLine + m
            target != null && tool == EditTool.SHAPE -> primitive = primitive?.copy(center = m)
            creating == Creating.PATH || (creating == Creating.PASSAGE && (editingId != null || passageTarget != null)) || target != null && tool == EditTool.POINTS -> {
                val g = hit(o)
                selectedVertex = when (g) {
                    is Grab.Vertex -> g.index
                    is Grab.Insert -> { pushHistory(); draft = PointEditing.insertAfter(requireNotNull(draft), g.after); usedPoints = true; g.after + 1 }
                    else -> null
                }
            }
            target != null -> Unit
            else -> {
                // An exact mowing path under the finger opens for waypoint editing, before the zones it runs through.
                val reachM = handlePx * 1.2 / view.pxPerMeter
                corrected.map.mowPaths.map { mp -> mp to mp.points.zipWithNext().minOfOrNull { (a, b) -> Geometry.distance(m, a, b) } }
                    .filter { (_, d) -> d != null && d <= reachM }.minByOrNull { it.second ?: Double.MAX_VALUE }?.first
                    ?.let { mp -> reopen(mp); return }
                // A passage drawn on this phone (not yet in the robot) under the finger opens for editing the same way.
                corrections.filterIsInstance<AddedPassage>().filter { it.enabled && it.points.size >= 2 }
                    .map { p -> p to p.points.zipWithNext().minOf { (a, b) -> Geometry.distance(m, a, b) } }
                    .filter { (_, d) -> d <= reachM }.minByOrNull { it.second }?.first
                    ?.let { p -> reopen(p); return }
                // A passage of the robot map under the finger: its points moved the same way, kept as an [EditedPassage]
                // (reopened if it has one) that the sync records in place of the robot's copy.
                corrected.map.shapes.filter { it.kind == ShapeKind.PASSAGE && it.points.size >= 2 && !MapCorrections.isAdded(it.id) }
                    .map { p -> p to p.points.zipWithNext().minOf { (a, b) -> Geometry.distance(m, a, b) } }
                    .filter { (_, d) -> d <= reachM }.minByOrNull { it.second }?.first
                    ?.let { p ->
                        corrections.filterIsInstance<EditedPassage>().lastOrNull { it.enabled && it.target == p.id }?.let { e -> reopen(e); return }
                        resetEdit(); listOpen = false
                        creating = Creating.PASSAGE; passageTarget = p.id; draft = p.points; draftBase = p.points; history = emptyList()
                        return
                    }
                // Selection: a (smaller) no-go zone before the zone containing it.
                val shapes = corrected.map.shapes
                val pick = shapes.filter { it.kind == ShapeKind.NO_GO && it.points.size >= 3 && Geometry.inside(m, it.points) }
                    .minByOrNull { MapCorrections.polygonArea(it.points) }
                    ?: shapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 && Geometry.inside(m, it.points) }
                        .minByOrNull { MapCorrections.polygonArea(it.points) }
                if (pick != null) { selectedId = pick.id; listOpen = false; tool = EditTool.POINTS; startTool(EditTool.POINTS, pick) }
            }
        }
    }

    fun focus(points: List<Point>) {
        if (points.isEmpty() || size.width == 0) return
        val c = Point((points.minOf { it.x } + points.maxOf { it.x }) / 2, (points.minOf { it.y } + points.maxOf { it.y }) / 2)
        val extent = max(points.maxOf { it.x } - points.minOf { it.x }, points.maxOf { it.y } - points.minOf { it.y }).coerceAtLeast(1.0)
        val zoom = (size.width * 0.6 / (extent * view.projection.scale)).coerceIn(0.5, 20.0)
        val layer = view.projection.screen(c)
        val screenTarget = Point(view.center.x, size.height * 0.30)
        camera = MapCamera(zoom, camera.rotation).following(Point(layer.x.toDouble(), layer.y.toDouble()), view.center, screenTarget)
    }

    val handlers by rememberUpdatedState(GestureHandlers(view, ::hit, ::dragStart, ::drag, { dragging = false }, ::tap))

    BackHandler {
        when {
            listOpen -> listOpen = false
            target != null || creating != null -> resetEdit()
            else -> onClose()
        }
    }

    Box(modifier.fillMaxSize().background(colors.MapBackground)) {
        Canvas(Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val grabbed = handlers.hit(down.position)
                var active: Grab? = null
                var moved = false
                var multi = false
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.count { it.pressed } > 1) {
                        multi = true
                        val centroid = event.calculateCentroid(useCurrent = false)
                        if (centroid != Offset.Unspecified) {
                            val pan = event.calculatePan()
                            camera = camera.transform(Point(centroid.x.toDouble(), centroid.y.toDouble()), handlers.view.center,
                                Point(pan.x.toDouble(), pan.y.toDouble()), event.calculateZoom().toDouble(), event.calculateRotation().toDouble(), EDITOR_MAX_ZOOM)
                        }
                    } else if (!multi) {
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change != null && change.pressed) {
                            if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                moved = true
                                if (grabbed != null) active = handlers.dragStart(grabbed)
                            }
                            if (moved) {
                                val a = active
                                if (a != null) handlers.drag(a, handlers.view.map(change.position))
                                else camera = camera.copy(offset = Point(camera.offset.x + change.positionChange().x, camera.offset.y + change.positionChange().y))
                            }
                        }
                    }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                if (active != null) handlers.dragEnd()
                if (!moved && !multi) handlers.tap(down.position)
            }
        }) {
            val unit = 1.dp.toPx()
            fun path(points: List<Point>, closed: Boolean) = Path().apply {
                points.forEachIndexed { i, p -> val s = view.screen(p); if (i == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y) }
                if (closed) close()
            }
            drawLawn(shownMap, { it.id == selectedId }, ::path, unit, colors)
            if (!showOriginal) drawCorrectionMarks(raw, corrected, selectedId, ::path, unit, colors)
            preview?.takeIf { !showOriginal && !drafting }?.let { drawAreas(it.added, it.removed, ::path, unit, colors) }
            raw.station?.let { s -> drawCircle(colors.Ink, 6 * unit, view.screen(s.point)); drawCircle(Color.White, 3 * unit, view.screen(s.point)) }
            drawLocalObstacles(obstacles, view::screen, view.pxPerMeter, colors, unit = unit)
            // Live mower position and heading, to place boundary points where it actually stands (2026-12-04, user request).
            robot?.let { r ->
                val s = view.screen(r.position)
                val a = Math.toRadians(r.headingDegrees)
                val nose = view.screen(Point(r.position.x + 0.45 * cos(a), r.position.y + 0.45 * sin(a)))
                drawLine(colors.RobotMarker, s, nose, 3f * unit)
                drawCircle(Color.White, 8 * unit, s)
                drawCircle(colors.RobotMarker, 6 * unit, s)
            }
            if (showOriginal) return@Canvas
            // Boundary being edited: filled according to its kind, green edging, handles.
            val points = draft
            if (drafting && points != null) {
                val noGo = creating == Creating.TRACE || target?.kind == ShapeKind.NO_GO
                val open = creating?.open == true
                if (points.size >= 3 && !open) drawPath(path(points, true), (if (noGo) colors.NoGoFill else colors.ZoneFillSelected).copy(alpha = 0.85f))
                if (points.size >= 2) drawPath(path(points, points.size >= 3 && !open), colors.Green, style = Stroke(2.5f * unit))
                if (tool == EditTool.EDGE && creating == null) drawEdgeLine(points, edgeLine, otherSide, ::path, view::screen, unit, colors)
                else if (tool == EditTool.SPLIT && creating == null) drawSplitLine(points, edgeLine, ::path, view::screen, unit, colors)
                else {
                    val handles = editHandles(points)
                    insertMarks(points, handles).forEach { (_, p) ->
                        drawCircle(Color.White.copy(alpha = 0.9f), 8 * unit, view.screen(p))
                        drawCircle(colors.Green, 8 * unit, view.screen(p), style = Stroke(1.5f * unit))
                        val s = view.screen(p)
                        drawLine(colors.Green, s - Offset(4 * unit, 0f), s + Offset(4 * unit, 0f), 1.5f * unit)
                        drawLine(colors.Green, s - Offset(0f, 4 * unit), s + Offset(0f, 4 * unit), 1.5f * unit)
                    }
                    nudged(points)?.takeIf { it.size >= 2 }?.let { side -> drawPath(path(side.map { points[it] }, false), colors.Warning, style = Stroke(5f * unit)) }
                    // Points where the sync would likely fail drawn red (2026-12-18, user request).
                    val risky = if (creating == Creating.PASSAGE) riskyPoints else emptySet()
                    handles.forEach { i ->
                        val s = view.screen(points[i])
                        val chosen = i == selectedVertex
                        val bad = i in risky
                        drawCircle(if (bad) colors.Danger else Color.White, (if (chosen) 11f else 8f) * unit, s)
                        drawCircle(if (chosen) colors.Warning else if (bad) colors.Danger else colors.Green, (if (chosen) 11f else 8f) * unit, s, style = Stroke(2.5f * unit))
                    }
                }
            }
            primitive?.takeIf { primitiveShown }?.let { p ->
                val tone = if (removing && creating == null) colors.Danger else colors.Green
                drawPath(path(p.polygon(), true), tone.copy(alpha = 0.18f))
                drawPath(path(p.polygon(), true), tone, style = Stroke(2.5f * unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8 * unit, 5 * unit))))
                drawCircle(Color.White, 9 * unit, view.screen(p.center)); drawCircle(tone, 9 * unit, view.screen(p.center), style = Stroke(2.5f * unit))
                val r = view.screen(resizeHandle(p))
                drawRect(Color.White, r - Offset(8 * unit, 8 * unit), Size(16 * unit, 16 * unit))
                drawRect(tone, r - Offset(8 * unit, 8 * unit), Size(16 * unit, 16 * unit), style = Stroke(2.5f * unit))
                if (p.kind != PrimitiveKind.CIRCLE) {
                    val top = view.screen(p.toMap(Point(0.0, p.heightM / 2)))
                    val rot = view.screen(rotateHandle(p))
                    drawLine(tone, top, rot, 1.5f * unit)
                    drawCircle(Color.White, 9 * unit, rot); drawCircle(tone, 9 * unit, rot, style = Stroke(2.5f * unit))
                    drawArc(tone, -150f, 120f, false, rot - Offset(5 * unit, 5 * unit), Size(10 * unit, 10 * unit), style = Stroke(1.5f * unit))
                }
            }
        }

        EditorHeader(corrections.count { it.enabled }, onBack = { if (target != null || creating != null) resetEdit() else onClose() },
            onOriginal = { showOriginal = it }, onList = { listOpen = !listOpen; if (listOpen) resetEdit() },
            modifier = Modifier.align(Alignment.TopCenter))

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(Dimens.Md),
            verticalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
            notice?.let { text ->
                NoticeBar(text, undoList?.let { previous -> { if (onSave(previous)) { notice = tr("Correction restored", "Correction rétablie"); undoList = null } } },
                    onDismiss = { notice = null; undoList = null })
            }
            if (driveControls != null) {
                SecondaryPillButton(if (driveOpen) tr("Hide the drive controls", "Masquer les commandes")
                    else tr("Drive the mower", "Piloter le robot"), { driveOpen = !driveOpen }, Modifier.fillMaxWidth())
                // Not in EditorPanel: its vertical scroll would fight the forward / reverse joystick.
                if (driveOpen) Surface(shape = MaterialTheme.shapes.large, color = colors.Surface, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = Dimens.Lg, vertical = Dimens.Md)) { driveControls() }
                }
            }
            if (nudging && draft != null) NudgePad(nudgeTarget, sides = true, onTarget = { nudgeTarget = it }, onStep = ::nudge)
            EditorPanel {
                val pendingCreation = creating
                when {
                    listOpen -> CorrectionList(corrections, corrected, onToggle = { c, on ->
                        commit(corrections.map { if (it.id == c.id) it.withEnabled(on) else it }, if (on) tr("Correction enabled again", "Correction réactivée") else tr("Correction disabled", "Correction désactivée"))
                        listOpen = true
                    }, onShow = { c ->
                        if (c is AddedMowPath) { focus(c.points); return@CorrectionList }
                        val id = MapCorrections.shapeOf(c)
                        corrected.map.shapes.firstOrNull { it.id == id }?.let { focus(it.points) }
                    }, onEdit = { reopen(it) }, onDelete = { c ->
                        val n = MapCorrections.dependents(corrections, c.id)
                        commit(MapCorrections.remove(corrections, c.id), if (n > 1) tr("Correction and ${n - 1} linked edit(s) deleted", "Correction et ${n - 1} retouche(s) liée(s) supprimées") else tr("Correction deleted", "Correction supprimée"), undoable = true)
                        listOpen = true
                    }, onResetAll = { confirmReset = true }, onRename = { z -> renaming = z; newName = z.name })
                    pendingCreation != null -> CreatePanel(pendingCreation, editing != null || passageTarget != null, draft, primitive, obstacleKind, freshPreview, selectedVertex,
                        onKind = { k -> primitive = primitive?.let { PrimitiveShape(k, it.center, it.widthM, it.heightM, it.rotationDeg) } },
                        onObstacle = { k -> obstacleKind = k; primitive = primitive?.let { it.copy(widthM = k.defaultRadiusM * 2 + 0.2, heightM = k.defaultRadiusM * 2 + 0.2) } },
                        onRadius = { r -> primitive = primitive?.copy(widthM = r * 2, heightM = r * 2) },
                        onUndo = { selectedVertex = null; history.lastOrNull()?.let { draft = it; history = history.dropLast(1) }
                            ?: run { if (pendingCreation != Creating.PATH && editingId == null && passageTarget == null) draft = draft?.dropLast(1) } },
                        onDeleteVertex = { i -> draft?.takeIf { it.size > 2 }?.let { pushHistory(); draft = it.filterIndexed { j, _ -> j != i }; selectedVertex = null } },
                        canUndo = history.isNotEmpty(),
                        onCancel = { resetEdit() },
                        onDelete = run {
                            // A reopened drawn zone, passage or no-go: its correction goes. A robot passage (edited or
                            // not): deleted from the robot after the confirmation.
                            val drawn = editing?.takeIf { MapCorrections.added(it) != null }
                            val robotPassage = (passageTarget ?: (editing as? EditedPassage)?.target)?.let { id -> corrected.map.shapes.firstOrNull { it.id == id } }
                            when {
                                drawn != null -> { { resetEdit(); commit(MapCorrections.remove(corrections, drawn.id), tr("${drawn.label} deleted", "${drawn.label} supprimé"), undoable = true) } }
                                robotPassage != null -> deleteAction(robotPassage, corrections, raw, onDeleteFromRobot, onPhone = {}, onRobot = { deletingShape = it })
                                else -> null
                            }
                        },
                        onValidate = { c -> commit(if (editingId != null) corrections.map { if (it.id == c.id) c else it } else corrections + c,
                            tr("Correction saved: ${c.label}", "Correction enregistrée : ${c.label}") + stationWarning(raw, c)) },
                        robotPassage = passageTarget != null)
                    target != null -> ShapePanel(target, tool, editing != null, draft, draftBase, edgeLine, otherSide, selectedVertex, primitive,
                        removing, offset, freshPreview, history.isNotEmpty(),
                        mergeable = if (target.kind == ShapeKind.ZONE) MapCorrections.mergeable(corrected.map, target) else emptyList(),
                        mergeWith = mergeWith, mergeName = mergePartner?.let(MapCorrections::shapeName), onMerge = { mergeWith = it },
                        onTool = { startTool(it) },
                        onEdgeApply = {
                            val replaced = draft?.let { EdgeRedraw.replace(it, edgeLine, otherSide) }
                            if (replaced != null) { pushHistory(); draft = replaced; usedEdge = true; edgeLine = emptyList(); otherSide = false }
                            else notice = tr("Edge not possible: ends too close", "Bord impossible : extrémités trop proches")
                        },
                        onEdgeUndo = { edgeLine = edgeLine.dropLast(1) },
                        onOtherSide = { otherSide = !otherSide },
                        onDeleteVertex = { i -> draft?.let { PointEditing.remove(it, i) }?.let { pushHistory(); draft = it; usedPoints = true; selectedVertex = null } },
                        onUndo = { history.lastOrNull()?.let { draft = it; history = history.dropLast(1); selectedVertex = null } },
                        onKind = { k -> primitive = primitive?.let { PrimitiveShape(k, it.center, it.widthM, it.heightM, it.rotationDeg) } },
                        onRemoving = { removing = it },
                        onOffset = { offset = it },
                        onCancel = { resetEdit() },
                            onDelete = deleteAction(target, corrections, raw, onDeleteFromRobot,
                            onPhone = { c -> resetEdit(); commit(MapCorrections.remove(corrections, c.id),
                                tr("${MapCorrections.shapeName(target)} deleted", "${MapCorrections.shapeName(target)} supprimé"), undoable = true) },
                            onRobot = { deletingShape = it }),
                        onValidate = { c ->
                            // Split: the larger part stays this zone (the patch), the other one becomes a new zone.
                            val part = if (tool == EditTool.SPLIT) draftBase?.let { splitPart(corrections + c, target, it, edgeLine) } else null
                            if (tool == EditTool.SPLIT && part == null) notice = tr("Split not possible along this line", "Découpe impossible le long de cette ligne")
                            else commit(if (editingId != null) corrections.map { if (it.id == c.id) c else it } else corrections + listOfNotNull(c, part),
                                if (part != null) tr("Zone split: ${part.name} added", "Zone coupée : ${part.name} ajoutée")
                                else tr("Correction saved: ${c.label}", "Correction enregistrée : ${c.label}") + stationWarning(raw, c), undoable = part != null)
                        })
                    else -> BrowsePanel(corrections.size,
                        onNoGo = { creating = Creating.TRACE; draft = emptyList(); history = emptyList() },
                        onZone = { creating = Creating.ZONE; draft = emptyList(); history = emptyList() },
                        onPassage = { creating = Creating.PASSAGE; draft = emptyList(); history = emptyList() },
                        onShape = { creating = Creating.SHAPE; primitive = newPrimitive(PrimitiveKind.SQUARE, 1.0) },
                        onObstacle = { creating = Creating.OBSTACLE; obstacleKind = ObstacleKind.TREE
                            primitive = newPrimitive(PrimitiveKind.CIRCLE, ObstacleKind.TREE.defaultRadiusM * 2 + 0.2) },
                        onList = { listOpen = true })
                }
            }
        }
    }

    deletingShape?.let { shape ->
        val title = fr.luba.poc.mapsync.MapSyncPlanner.title(shape)
        val inside = if (shape.kind == ShapeKind.ZONE) fr.luba.poc.mapsync.MapSyncPlanner.inside(raw, shape) else emptyList()
        LubaDialog(onDismissRequest = { deletingShape = null }, title = tr("Delete $title from the robot?", "Supprimer $title du robot ?"), content = {
            Text(tr("It is removed from the map stored in the robot. The robot does not move.",
                "L'élément est retiré de la carte enregistrée dans le robot. Le robot ne bouge pas."), style = MaterialTheme.typography.bodyMedium)
            if (inside.isNotEmpty()) Text(tr("Inside it, which the robot may delete with it: ", "À l'intérieur, que le robot peut supprimer avec : ") +
                inside.joinToString(", ") { fr.luba.poc.mapsync.MapSyncPlanner.title(it) }, style = MaterialTheme.typography.bodyMedium, color = colors.Danger)
            Text(tr("This cannot be undone from here: back up the map in the Mammotion app first. Mammotion schedules using it stop working, and the phone corrections made on it are removed.",
                "Impossible à annuler d'ici : sauvegardez d'abord la carte dans l'app Mammotion. Les plannings Mammotion qui l'utilisent ne fonctionnent plus, et les corrections du téléphone faites dessus sont retirées."),
                style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary)
        }, footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Keep", "Garder"), { deletingShape = null }, Modifier.weight(1f))
                fr.luba.poc.ui.components.DangerPillButton(tr("Delete", "Supprimer"), {
                    deletingShape = null; resetEdit()
                    val started = onDeleteFromRobot?.invoke(shape) == true
                    notice = if (started) tr("Deleting $title from the robot: the map updates once the robot confirms (progress on the sync page)",
                        "Suppression de $title du robot : la carte se met à jour quand le robot confirme (avancement sur la page de synchro)")
                    else tr("$title not deleted: the robot is busy (route or sync running) or not connected", "$title non supprimé : le robot est occupé (trajet ou synchro en cours) ou non connecté")
                }, Modifier.weight(1f))
            }
        })
    }

    if (confirmReset) LubaDialog(onDismissRequest = { confirmReset = false }, title = tr("Restore everything?", "Tout rétablir ?"), content = {
        Text(tr("The ${corrections.size} local corrections are deleted: the map becomes the Mammotion one again. " +
            "\"Undo\" in the next message restores them.",
            "Les ${corrections.size} corrections locales sont supprimées : la carte redevient celle de Mammotion. " +
            "« Annuler » dans le message suivant les rétablit."), style = MaterialTheme.typography.bodyMedium)
    }, footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
            SecondaryPillButton(tr("Keep", "Garder"), { confirmReset = false }, Modifier.weight(1f))
            PrimaryPillButton(tr("Restore everything", "Tout rétablir"), { confirmReset = false; commit(emptyList(), tr("Mammotion map restored", "Carte Mammotion rétablie"), undoable = true); listOpen = true }, Modifier.weight(1f))
        }
    })

    renaming?.let { zone ->
        val updated = MapCorrections.renamed(zone, newName)
        val save = { updated?.let { z ->
            commit(corrections.map { if (it.id == z.id) z else it }, tr("Zone renamed: ${z.name}", "Zone renommée : ${z.name}"))
            listOpen = true }
            renaming = null }
        LubaDialog(onDismissRequest = { renaming = null }, title = tr("Rename the zone", "Renommer la zone"), content = {
            LubaTextField(newName, { newName = it.take(MapCorrections.MAX_NAME_LENGTH) }, tr("Zone name", "Nom de la zone"))
            Text(tr("Used on this phone's map, and on the robot when the zone is synced.",
                "Utilisé sur la carte de ce téléphone, et sur le robot quand la zone est synchronisée."), style = MaterialTheme.typography.bodySmall)
        }, footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.Sm)) {
                SecondaryPillButton(tr("Cancel", "Annuler"), { renaming = null }, Modifier.weight(1f))
                PrimaryPillButton(tr("Rename", "Renommer"), { save() }, Modifier.weight(1f), enabled = updated != null)
            }
        })
    }

    LaunchedEffect(notice) { if (notice != null && undoList == null) { delay(4000.milliseconds); notice = null } }
}

/** Warning if a correction brings a no-go zone close to the station (docking hindered). */
private fun stationWarning(raw: RobotMap, c: MapCorrection): String {
    val station = raw.station?.point ?: return ""
    val map = MapCorrections.apply(raw, listOf(c)).map
    val shapeId = MapCorrections.shapeOf(c) ?: return ""
    val shape = map.shapes.firstOrNull { it.id == shapeId && it.kind == ShapeKind.NO_GO } ?: return ""
    val near = Geometry.inside(station, shape.points) ||
        shape.points.indices.any { i -> Geometry.distance(station, shape.points[i], shape.points[(i + 1) % shape.points.size]) < 1.0 }
    return if (near) tr(" · warning: no-go zone less than 1 m from the station", " · attention : no-go à moins de 1 m de la station") else ""
}

/**
 * The part cut off by a split ([EditTool.SPLIT]), as a new zone added on this phone after [corrections] (the patch that
 * keeps the larger part included): named after the zone, "part 2" (or the next free number).
 */
private fun splitPart(corrections: List<MapCorrection>, shape: MapShape, base: List<Point>, line: List<Point>): AddedZone? {
    val (_, other) = EdgeRedraw.split(base, line) ?: return null
    val name = MapCorrections.shapeName(shape)
    val used = corrections.filterIsInstance<AddedZone>().map { it.name }.toSet()
    val partName = generateSequence(2) { it + 1 }.map { tr("$name part $it", "$name partie $it") }.first { it !in used }
    val area = MapCorrections.squareMeters(MapCorrections.polygonArea(other))
    return AddedZone(MapCorrections.nextId(corrections), Clock.now(), tr("DumbyLuba zone $partName · $area", "Zone DumbyLuba $partName · $area"),
        partName, other, true, driven = false)
}

/** Name of a new drawn zone: "Drawn area N", the first number not used by another zone added on this phone. */
private fun drawnName(corrections: List<MapCorrection>): String {
    val used = corrections.filterIsInstance<AddedZone>().map { it.name }.toSet()
    val base = tr("Drawn area", "Zone tracée")
    return generateSequence(1) { it + 1 }.map { "$base $it" }.first { it !in used }
}

/** Builds the correction described by the editor state; null as long as nothing has changed. */
/**
 * Delete action of the selected [target]: a shape drawn on the phone removes its correction ([onPhone]); a zone, no-go
 * zone or passage of the robot asks to delete it from the robot ([onRobot], its robot copy); null when neither applies.
 */
internal fun deleteAction(target: MapShape, corrections: List<MapCorrection>, raw: RobotMap, onDeleteFromRobot: ((MapShape) -> Boolean)?,
                          onPhone: (MapCorrection) -> Unit, onRobot: (MapShape) -> Unit): (() -> Unit)? {
    corrections.firstOrNull { MapCorrections.added(it) == target.id }?.let { c -> return { onPhone(c) } }
    if (onDeleteFromRobot == null || MapCorrections.isAdded(target.id)) return null
    val own = raw.originalShapes.firstOrNull { it.id == target.id } ?: raw.shapes.firstOrNull { it.id == target.id } ?: return null
    if (fr.luba.poc.mapsync.SyncKind.of(own) == null) return null
    return { onRobot(own) }
}

private fun candidate(
    corrections: List<MapCorrection>, raw: RobotMap, target: MapShape?, editing: MapCorrection?, editingId: Long?,
    tool: EditTool, creating: Creating?, draft: List<Point>?, draftBase: List<Point>?, usedPoints: Boolean, usedEdge: Boolean,
    primitive: PrimitiveShape?, removing: Boolean, offset: Double, obstacleKind: ObstacleKind, mergePartner: MapShape? = null,
    walls: List<List<Point>> = emptyList(), splitLine: List<Point> = emptyList(), passageTarget: Long? = null,
): MapCorrection? {
    val id = editingId ?: MapCorrections.nextId(corrections)
    val created = editing?.createdAtMs ?: Clock.now()
    val enabled = editing?.enabled ?: true
    if (creating != null) return when (creating) {
        Creating.TRACE -> draft?.takeIf { it.size >= 3 }?.let {
            AddedNoGo(id, created, tr("Drawn no-go · ${MapCorrections.squareMeters(MapCorrections.polygonArea(it))}", "No-go tracée · ${MapCorrections.squareMeters(MapCorrections.polygonArea(it))}"), it, NoGoOrigin.TRACE, enabled = enabled)
        }
        Creating.ZONE -> draft?.takeIf { it.size >= 3 && MapCorrections.check(it, ShapeKind.ZONE) is ShapeResult.Ok }?.let {
            val name = (editing as? AddedZone)?.name ?: drawnName(corrections)
            AddedZone(id, created, tr("DumbyLuba zone $name · ${MapCorrections.squareMeters(MapCorrections.polygonArea(it))}",
                "Zone DumbyLuba $name · ${MapCorrections.squareMeters(MapCorrections.polygonArea(it))}"), name, it, enabled, driven = false)
        }
        Creating.PASSAGE -> draft?.takeIf { it.size >= 2 && it != draftBase && MapCorrections.checkPath(it) is ShapeResult.Ok }?.let {
            val length = MapCorrections.meters(it.zipWithNext().sumOf { (a, b) -> a.distance(b) })
            if (passageTarget != null) EditedPassage(id, created, tr("Passage · points moved · $length m", "Passage · points déplacés · $length m"), passageTarget,
                (editing as? EditedPassage)?.baseFingerprint ?: raw.shapes.firstOrNull { it.id == passageTarget }?.let(MapCorrections::fingerprint), it, enabled)
            else AddedPassage(id, created, tr("Drawn passage · $length m", "Passage tracé · $length m"), it, enabled)
        }
        Creating.SHAPE -> primitive?.let { AddedNoGo(id, created, tr("${it.kind.label} no-go · ${it.sizeText()}", "No-go ${it.kind.label.lowercase()} · ${it.sizeText()}"), it.polygon(), NoGoOrigin.SHAPE, it, enabled) }
        Creating.OBSTACLE -> primitive?.let { AddedNoGo(id, created, "${obstacleKind.label} · ${it.sizeText()}", it.polygon(), NoGoOrigin.OBSTACLE, it, enabled) }
        Creating.PATH -> (editing as? AddedMowPath)?.let { e ->
            draft?.takeIf { it != draftBase && MapCorrections.checkPath(it) is ShapeResult.Ok }?.let { points ->
                val length = MapCorrections.meters(points.zipWithNext().sumOf { (a, b) -> a.distance(b) })
                e.copy(label = tr("Mowing path ${e.name} · $length m", "Chemin de tonte ${e.name} · $length m"), points = points)
            }
        }
    }
    val shape = target ?: return null
    val name = MapCorrections.shapeName(shape)
    val fingerprint = raw.shapes.firstOrNull { it.id == shape.id }?.let(MapCorrections::fingerprint)
    return when (tool) {
        EditTool.SHAPE -> primitive?.let { p ->
            val wkt = MapCorrections.primitiveWkt(p)
            ShapePatch(id, created, if (removing) tr("$name · ${p.kind.label.lowercase()} removed ${p.sizeText()}", "$name · ${p.kind.label.lowercase()} retiré ${p.sizeText()}")
                else tr("$name · ${p.kind.label.lowercase()} added ${p.sizeText()}", "$name · ${p.kind.label.lowercase()} ajouté ${p.sizeText()}"), shape.id, fingerprint,
                if (removing) "" else wkt, if (removing) wkt else "", CorrectionTool.SHAPE, p, removing, enabled)
        }
        EditTool.MERGE -> mergePartner?.let { other ->
            val otherName = MapCorrections.shapeName(other)
            MergedZones(id, created, tr("$name + $otherName merged", "$name + $otherName fusionnées"), shape.id, other.id, otherName, other.points, enabled,
                MapCorrections.wallsBetween(shape.points, other.points, walls))
        }
        EditTool.SPLIT -> {
            val base = draftBase ?: return null
            val (kept, _) = EdgeRedraw.split(base, splitLine) ?: return null
            val (add, cut) = MapCorrections.diff(base, kept)
            if (add.isEmpty() && cut.isEmpty()) return null
            ShapePatch(id, created, tr("$name · split (${MapCorrections.balance(add, cut)})", "$name · coupée (${MapCorrections.balance(add, cut)})"), shape.id, fingerprint,
                add, cut, CorrectionTool.EDGE, enabled = enabled)
        }
        EditTool.OFFSET -> offset.takeIf { abs(it) >= 0.01 }?.let {
            ShapeOffset(id, created, tr("$name · offset ${MapCorrections.centimeters(it)}", "$name · décalage ${MapCorrections.centimeters(it)}"), shape.id, fingerprint, it, enabled)
        }
        EditTool.POINTS, EditTool.EDGE -> {
            val before = draftBase ?: return null
            val after = draft ?: return null
            if (after == before) return null
            // Self-crossing boundary: refusal shown by the preview, no correction offered.
            if (MapCorrections.check(after, shape.kind) is ShapeResult.Refused) return null
            val (add, cut) = MapCorrections.diff(before, after)
            if (add.isEmpty() && cut.isEmpty()) return null
            val what = when {
                usedEdge && usedPoints -> tr("boundary edited", "contour retouché")
                usedEdge -> tr("edge redrawn", "bord redessiné")
                else -> tr("points moved", "points modifiés")
            }
            ShapePatch(id, created, "$name · $what (${MapCorrections.balance(add, cut)})", shape.id, fingerprint, add, cut,
                if (usedEdge && !usedPoints) CorrectionTool.EDGE else CorrectionTool.POINTS, enabled = enabled)
        }
    }
}

// ------------------------------------------------------------------------------------------------ drawing

private fun DrawScope.drawCorrectionMarks(raw: RobotMap, corrected: CorrectedMap, selectedId: Long?, path: (List<Point>, Boolean) -> Path, unit: Float,
                                          colors: LubaColors) {
    // Original Mammotion boundary as grey dashes under each corrected shape.
    corrected.edited.keys.forEach { id ->
        raw.shapes.firstOrNull { it.id == id }?.let { original ->
            drawPath(path(original.points, true), colors.TextSecondary, style = Stroke(1.5f * unit,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * unit, 4 * unit))))
        }
    }
    selectedId?.let { id -> corrected.map.shapes.firstOrNull { it.id == id } }?.let { shape ->
        drawPath(path(shape.points, true), colors.Green, style = Stroke(3f * unit))
    }
}

private fun DrawScope.drawAreas(added: List<List<Point>>, removed: List<List<Point>>, path: (List<Point>, Boolean) -> Path, unit: Float,
                                colors: LubaColors) {
    fun fill(rings: List<List<Point>>, tone: Color) {
        if (rings.isEmpty()) return
        val p = Path().apply { fillType = PathFillType.EvenOdd; rings.filter { it.size >= 3 }.forEach { addPath(path(it, true)) } }
        drawPath(p, tone.copy(alpha = 0.30f))
        drawPath(p, tone, style = Stroke(1.5f * unit))
    }
    fill(added, colors.Green)
    fill(removed, colors.Danger)
}

/** Split line over the zone: the part that becomes a new zone tinted, the line and its points. */
private fun DrawScope.drawSplitLine(ring: List<Point>, line: List<Point>, path: (List<Point>, Boolean) -> Path,
                                    screen: (Point) -> Offset, unit: Float, colors: LubaColors) {
    if (line.isEmpty()) return
    val snapped = line.toMutableList()
    if (ring.size >= 3) {
        snapped[0] = EdgeRedraw.project(ring, line.first()).point
        if (line.size >= 2) snapped[snapped.lastIndex] = EdgeRedraw.project(ring, line.last()).point
    }
    if (line.size >= 2) EdgeRedraw.split(ring, line)?.let { (_, other) ->
        drawPath(path(other, true), colors.Warning.copy(alpha = 0.35f))
        drawPath(path(other, true), colors.Warning, style = Stroke(2f * unit))
    }
    drawPath(path(snapped, false), colors.Ink, style = Stroke(2.5f * unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8 * unit, 5 * unit))))
    snapped.forEach { drawCircle(Color.White, 7 * unit, screen(it)); drawCircle(colors.Ink, 7 * unit, screen(it), style = Stroke(2f * unit)) }
}

private fun DrawScope.drawEdgeLine(ring: List<Point>, line: List<Point>, otherSide: Boolean, path: (List<Point>, Boolean) -> Path,
                                   screen: (Point) -> Offset, unit: Float, colors: LubaColors) {
    if (line.isEmpty()) return
    val snapped = line.toMutableList()
    if (ring.size >= 3) {
        snapped[0] = EdgeRedraw.project(ring, line.first()).point
        if (line.size >= 2) snapped[snapped.lastIndex] = EdgeRedraw.project(ring, line.last()).point
    }
    if (line.size >= 2) EdgeRedraw.replace(ring, line, otherSide)?.let { result ->
        drawPath(path(result, true), colors.Warning, style = Stroke(2f * unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * unit, 4 * unit))))
    }
    drawPath(path(snapped, false), colors.Ink, style = Stroke(2.5f * unit))
    snapped.forEach { drawCircle(Color.White, 7 * unit, screen(it)); drawCircle(colors.Ink, 7 * unit, screen(it), style = Stroke(2f * unit)) }
}
