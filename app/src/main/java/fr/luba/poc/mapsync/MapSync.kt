package fr.luba.poc.mapsync

import kotlin.math.floor
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.AddedZone
import fr.luba.poc.map.CorrectedMap
import fr.luba.poc.map.MapCorrection
import fr.luba.poc.map.MapCorrections
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.MergedZones
import fr.luba.poc.map.Point
import fr.luba.poc.map.RecordedBoundary
import fr.luba.poc.map.RobotMap
import fr.luba.poc.map.ShapeKind
import fr.luba.poc.map.kind
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.RobotEnvelope
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry as JtsGeometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.Polygon
import org.locationtech.jts.operation.buffer.BufferOp
import org.locationtech.jts.operation.buffer.BufferParameters
import org.locationtech.jts.operation.overlayng.OverlayNG
import org.locationtech.jts.operation.overlayng.OverlayNGRobust
import org.locationtech.jts.simplify.DouglasPeuckerSimplifier
import org.locationtech.jts.simplify.TopologyPreservingSimplifier
import org.locationtech.jts.operation.distance.DistanceOp
import fr.luba.poc.map.Geometry
import java.util.PriorityQueue
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/*
 * Sync of the local corrections with the Mammotion map stored in the robot.
 *
 * The robot only stores what it records itself while it is driven (APK "start drawing" → drive → "end drawing"): there
 * is no command to upload a boundary. Each difference between the corrected map and the Mammotion map therefore
 * becomes an outline that the robot drives on its own, blades stopped, while it records:
 *  - a DumbyLuba zone, passage or no-go zone missing from the Mammotion map is **created**;
 *  - a Mammotion zone or no-go zone changed by local corrections is **replaced**: the corrected outline is recorded as
 *    a new element first, the old one is deleted only once the new one is found in the robot map (never the other way
 *    round: a failed recording must not lose the zone).
 * The corrections carried over to the robot are then removed from the phone: the robot map holds them.
 */

/** Kind of map element recorded in the robot: upstream [type] and robot state [drawState] while it records. */
enum class SyncKind(val type: Int, val drawState: Int, private val en: String, private val fr: String) {
    ZONE(0, 31, "Zone", "Zone"), NO_GO(1, 32, "No-go zone", "Zone interdite"), PASSAGE(2, 34, "Passage", "Passage");
    val label: String get() = tr(en, fr)
    val closed: Boolean get() = this != PASSAGE

    companion object {
        fun of(shape: MapShape): SyncKind? = when (shape.kind) {
            ShapeKind.ZONE -> ZONE
            ShapeKind.NO_GO -> NO_GO
            ShapeKind.PASSAGE -> PASSAGE
            else -> null
        }
    }
}

enum class SyncAction(private val en: String, private val fr: String) {
    CREATE("Create", "Créer"), REPLACE("Replace", "Remplacer");
    val label: String get() = tr(en, fr)
}

/**
 * One difference between the corrected map and the Mammotion map. [outline]: shape wanted in the robot (outer side of
 * the chassis for a zone, as the robot records it; axis for a passage). [previous]: Mammotion element replaced (deleted
 * once the new one is recorded). [correctionIds]: corrections removed from the phone once the robot holds the result.
 * [trace]: path of the robot centre while it records, empty when [refusal] says why it cannot be driven.
 */
data class SyncItem(
    val key: String,
    val action: SyncAction,
    val kind: SyncKind,
    val title: String,
    val detail: String,
    val outline: List<Point>,
    val previous: MapShape?,
    val correctionIds: List<Long>,
    val trace: List<Point>,
    val refusal: String? = null,
    val warnings: List<String> = emptyList(),
    /** Element the robot removed together with a replaced zone, recorded again from its former outline. */
    val recreated: Boolean = false,
    /**
     * Replaced zone whose whole new outline lies inside the current one, where the robot refuses to start recording
     * (-1122): the current zone is deleted first. Shown before the sync starts; never done without it.
     */
    val deletesFirst: Boolean = false,
    /** Corrected-map shape this item records (for the per-zone [exact] choice). */
    val shapeId: Long? = null,
    /** Zone whose points are where the mower stood: [trace] is the points themselves ([MapSyncPlanner.exactTrace]). */
    val exact: Boolean = false,
    /** Restored zone retraced on its edge ([fr.luba.poc.map.AddedZone.restored]): driven without the saved obstacles, like [exact]. */
    val drivenEdge: Boolean = false,
    /** Robot zones merged into this one ([fr.luba.poc.map.MergedZones]): deleted from the robot before it is recorded. */
    val absorbed: List<Long> = emptyList(),
    /** Zone: area the robot should save (m², [MapSyncPlanner.recordedArea]), or null when not estimated. */
    val recordedM2: Double? = null,
) {
    val possible: Boolean get() = refusal == null && trace.size >= 2
    /** Zone close to the smallest area the Mammotion map accepts ([MapSyncPlanner.WARN_ZONE_M2]): asked before starting. */
    val nearMinimumArea: Boolean get() = kind == SyncKind.ZONE && recordedM2 != null && recordedM2 < MapSyncPlanner.WARN_ZONE_M2
    val traceM: Double get() = trace.zipWithNext().sumOf { (a, b) -> a.distance(b) }
}

object MapSyncPlanner {
    /**
     * Smallest zone the Mammotion map accepts (m²), and the area under which a sync is only started after a warning.
     * 2026-12-14, user: the Mammotion API won't accept areas of about 5 m²; fail before trying under 5 m², warn under
     * 5.5 m² with "Go anyway" or "Cancel".
     */
    const val MIN_ZONE_M2 = 5.0
    const val WARN_ZONE_M2 = 5.5
    /** Area near those limits, to the hundredth (5.48 m² must not read 5.5 m²). */
    fun areaText(m2: Double): String = String.format(fr.luba.poc.i18n.I18n.locale, "%.2f m²", m2)

    /**
     * Area the robot should save for a zone (m²): its outline, or the outline it will drive ([trace], the mower's centre)
     * widened by half the chassis when that is smaller (the trace ends inside the outline by the safety margin).
     */
    fun recordedArea(outline: List<Point>, trace: List<Point>, halfWidthM: Double = fr.luba.poc.obstacles.RobotEnvelope.active.halfWidthM): Double {
        val drawn = MapCorrections.polygonArea(outline)
        val driven = trace.takeIf { it.size >= 3 }?.let { fr.luba.poc.map.PlacedOutlines.widened(it, halfWidthM) }?.let(MapCorrections::polygonArea)
        return if (driven != null && driven > 0) minOf(drawn, driven) else drawn
    }
    /** Extra gap between the chassis and the wanted outline: the robot centre keeps the safe surface of the moves. The
     * Mammotion zone ends up this much smaller (no-go zone: larger) than the corrected outline, never the other way. */
    const val TRACE_MARGIN_M = 0.15
    /**
     * Zone boundary gap of a robot with front casters ([fr.luba.poc.obstacles.RobotEnvelope.YUKA_MINI]); no smaller gap
     * is tried. 2026-12-07: with 0.15, then 0.25, the Yuka mini left the safe area twice while recording zones round the
     * front: the casters swung it 10° against its steering on a side, then at a corner pivot its front corners (0.46 m
     * from the pivot point) reached the edge with the robot on its line. User: at least 50 cm, the casters cannot track
     * as closely as the LUBA. No-go zones keep [TRACE_MARGIN_M].
     */
    const val CASTER_TRACE_MARGIN_M = 0.50

    /** Gap between the chassis side and the wanted outline for [kind] driven by [robot]. */
    fun traceMargin(kind: SyncKind, robot: RobotEnvelope): Double =
        if (kind == SyncKind.ZONE && robot == RobotEnvelope.YUKA_MINI) CASTER_TRACE_MARGIN_M else TRACE_MARGIN_M
    /** Minimum distance between the robot centre and the station while it drives an outline, when the base safety zone
     * is not known (otherwise the safety zone of the moves plus [STATION_MARGIN_M]). */
    const val STATION_CLEARANCE_M = 0.7
    const val STATION_MARGIN_M = 0.15
    /** Extra distance of an outline bent around the station (simplification), and the radius of its corners there. */
    private const val STATION_BEND_MARGIN_M = 0.03
    private const val STATION_BEND_ROUNDING_M = 0.3
    /**
     * Forward speed ceiling while an outline is recorded (≈ 0.3 m/s): closer tracking, evenly spaced points. Not lower
     * (2026-12-02): the Yuka mini publishes its position once a second, and the tracking measures the heading from the
     * way travelled between fixes; at 100 (≈ 0.1 m/s) the map sync sweep failed 41 draws in 100 against 19 at 180.
     */
    const val TRACE_LINEAR = 180
    /**
     * Rotation ceiling while an outline is recorded. The pilot's speed setting at 100 % gave the protocol maximum (450,
     * ≈ 50 °/s): at bends the chassis swung and its casters threw it off the line (2026-12-03, 20 cm off at a bend
     * of "Area B", footprint outside the zone; user: travel as slowly as possible along outlines).
     * [MapSyncSweepTest] at 100 % speed, forward 180, 100 draws: 450 → 18 failures, 210 → 11, 150 → 5, 100 → 4 (none
     * while recording), 70 → 10, 50 → 48 (bends no longer followed). Forward speed stays at [TRACE_LINEAR]: 100 or 130
     * gave 35-39 failures (heading measured from 1 Hz positions).
     */
    const val TRACE_ANGULAR = 100
    /** Change of a Mammotion outline below this area: computation noise, nothing to send. */
    const val MIN_CHANGE_M2 = 0.05
    /** A robot passage moved by less than this on the phone is not recorded again (m). */
    const val MIN_PASSAGE_MOVE_M = 0.02
    /**
     * Longest outline one recording can drive: its time limit grows with its length (1.43.5,
     * [fr.luba.poc.diagnostics.NavConfig.recordingDurationMs]) up to [fr.luba.poc.diagnostics.NavConfig.MAX_RECORDING_DURATION_MS]
     * at [fr.luba.poc.diagnostics.NavConfig.RECORDING_MIN_SPEED_MPS]. 2026-12-11: the sync page still warned past the old
     * fixed 540 s at route speed, so merged Area zones (user) were flagged although they fit.
     */
    val MAX_TRACE_M = fr.luba.poc.diagnostics.NavConfig.MAX_RECORDING_DURATION_MS / 1000.0 * fr.luba.poc.diagnostics.NavConfig.RECORDING_MIN_SPEED_MPS
    /** Share of the wanted outline that the recorded element must overlap to be recognised. */
    const val MIN_MATCH = 0.5
    /** Passage: mean distance of the recorded axis to the wanted one. */
    const val PASSAGE_MATCH_M = 1.0
    /**
     * Simplification of the outline: tight rounded corners become a few chords whose vertices turn more than the pivot
     * threshold of the tracking ([fr.luba.poc.simulation.PathFollower.CORNER_DEGREES]): the robot pivots there instead
     * of trying to follow a curve tighter than it can turn while driving (end-to-end bench: 0.4 m arcs cut by 13 cm).
     * The chords cut at most this much towards the boundary: the centre stays beyond the safe surface of the moves.
     */
    private const val SIMPLIFY_M = 0.06
    /** Simplification of an outline joined through a narrow part: below half the gap between its two sides there. */
    private const val NARROW_SIMPLIFY_M = 0.005
    /**
     * Gap kept between each side of the robot and the zone edge in a narrow part, checked again by the drive of the
     * outline ([fr.luba.poc.simulation.PointPlanner.tracePlan] edgeM; 5 cm for the moves). A zone edge recorded with the
     * Mammotion app is where the chassis side went, not an obstacle: "Area B" is 0.52 m wide where its
     * arms meet, two passes of the 0.413 m Yuka mini about 7 cm apart.
     */
    const val NARROW_CLEARANCE_M = 0.02
    /** Half-width of the strip, along the gap between two pieces of an outline, where the narrow part joining them is taken. */
    private const val BRIDGE_REACH_M = 0.15
    /** Radius of the curves joining a narrow part to the rest of an outline. */
    private const val JUNCTION_ROUNDING_M = 0.3
    /** Grid of the search for the way through a narrow part, and how far around the gap it looks. */
    private const val GAP_CELL_M = 0.02
    private const val GAP_SEARCH_M = 1.5
    private const val GAP_MAX_CELLS = 2_000_000L
    private val factory = GeometryFactory()

    /**
     * Differences between the Mammotion map [raw] and the corrected map [corrected] built from [corrections], in the
     * order they must be recorded: zones first (a passage or a no-go zone needs them), then passages, then no-go zones.
     * [station]: charging station kept at [STATION_CLEARANCE_M]; [check]: drivability of a trace on the corrected map
     * (null when it can be driven, otherwise the reason), [fr.luba.poc.simulation.PointPlanner.tracePlan] in the app.
     */
    fun differences(raw: RobotMap, corrected: CorrectedMap, corrections: List<MapCorrection>, robot: RobotEnvelope = RobotEnvelope.active,
                    station: Point? = null, check: (List<Point>) -> String? = { null }, stationClearanceM: Double = STATION_CLEARANCE_M,
                    obstacles: List<LocalObstacle> = emptyList(), exact: Set<Long> = emptySet(),
                    plants: Set<Long> = emptySet(), plantCheck: (List<Point>) -> String? = check,
                    exactCheck: (List<Point>) -> String? = check): List<SyncItem> {
        // Zones recorded through plants ([MapSyncPlants]): the camera's plant and furniture finds are not obstacles there.
        val plantFree = obstacles.filterNot(MapSyncPlants::cameraFixture)
        if (!raw.complete || raw.source.contains("DÉMONSTRATION", true)) return emptyList()
        val applied = corrections.filter { it.enabled && corrected.status[it.id]?.applied == true }
        val byShape = LinkedHashMap<Long, MutableList<Long>>()
        applied.forEach { c -> MapCorrections.shapeOf(c)?.let { byShape.getOrPut(it) { mutableListOf() }.add(c.id) } }
        val current = corrected.map.shapes.associateBy { it.id }
        val original = raw.shapes.associateBy { it.id }
        val items = byShape.mapNotNull { [id, ids] ->
            val shape = current[id] ?: return@mapNotNull null
            val kind = SyncKind.of(shape) ?: return@mapNotNull null
            val through = id in plants && kind == SyncKind.ZONE
            // Mower-placed edge: driven on its points, not bent round the saved obstacles ([exactTrace]), so not checked
            // against them either (2026-12-08: obstacles saved by a shrub beside the edge of a zone refused its sync with
            // "Route outside the safe surface", leaving the robot's older, smaller copy, which stopped every mowing at its
            // edge with "outside the task area"). The bumper and camera still stop the recording.
            // Zone to create whose outline is where the chassis side went (driven, or restored from a saved copy of the robot
            // map): like a mower-placed edge, not checked against nor bent round the saved obstacles (2026-12-08: a restored
            // zone refused with "Route outside the safe surface" beside saved obstacles). Bumper and camera still stop.
            val drivenZone = kind == SyncKind.ZONE && MapCorrections.isAdded(id) && applied.any { it is AddedZone && it.shapeId == id && it.driven }
            val restoredZone = drivenZone && applied.any { it is AddedZone && it.shapeId == id && it.restored }
            val zoneCheck = if ((id in exact || restoredZone) && kind == SyncKind.ZONE) exactCheck else if (through) plantCheck else check
            val zoneObstacles = if (restoredZone) emptyList() else if (through) plantFree else obstacles
            if (MapCorrections.isAdded(id)) item("create:$id", SyncAction.CREATE, kind, shape, null, ids, robot, station, zoneCheck, stationClearanceM,
                driven = drivenZone, obstacles = zoneObstacles, exact = id in exact).let { if (restoredZone && !it.exact) it.copy(drivenEdge = true) else it }
            else {
                val before = original[id] ?: return@mapNotNull null
                // A robot passage whose points were moved on the phone ([fr.luba.poc.map.EditedPassage]): recorded again.
                if (if (kind == SyncKind.PASSAGE) !passageMoved(before.points, shape.points) else changedArea(before.points, shape.points) < MIN_CHANGE_M2) null
                else item("replace:$id", SyncAction.REPLACE, kind, shape, before, ids, robot, station, zoneCheck, stationClearanceM, obstacles = zoneObstacles, exact = id in exact)
            }
        }
        // Merged zones ([MergedZones]): the zones joined into an item are deleted from the robot first (it keeps only the
        // part of a new outline outside its existing zones), and their own corrections go with the item's.
        val merges = applied.filterIsInstance<MergedZones>()
        val withMerges = items.map { item ->
            val mine = item.shapeId?.let { sid -> merges.filter { it.target == sid } }.orEmpty()
            if (mine.isEmpty()) return@map item
            val absorbed = mine.map { it.absorbed }
            val inRobot = absorbed.filter { a -> raw.shapes.any { it.id == a } }
            val extra = applied.filter { MapCorrections.shapeOf(it) in absorbed }.map { it.id }
            item.copy(absorbed = inRobot, correctionIds = (item.correctionIds + extra).distinct(), warnings = item.warnings + if (inRobot.isEmpty())
                tr("Merged with ${mine.joinToString { it.absorbedName }}: already gone from the robot, the joined outline is recorded",
                    "Fusionnée avec ${mine.joinToString { it.absorbedName }} : déjà absente du robot, le contour réuni est enregistré")
                else tr("Merged with ${mine.joinToString { it.absorbedName }}: deleted from the robot first (with the passages and no-go zones inside it, recorded again next), then the joined outline is recorded. Mammotion schedules of both are to be set again",
                    "Fusionnée avec ${mine.joinToString { it.absorbedName }} : supprimée d'abord du robot (avec les passages et zones interdites qu'elle contient, réenregistrés ensuite), puis le contour réuni est enregistré. Les plannings Mammotion des deux sont à refaire"))
        }
        return ordered(withMerges.map { item -> val raw = if (item.absorbed.isEmpty()) raw else raw.copy(shapes = raw.shapes.filterNot { it.id in item.absorbed })
            if (needsDeleteFirst(raw, item)) item.copy(deletesFirst = true, warnings = item.warnings + tr(
            "Its whole new outline lies inside the current zone, where the robot refuses to start recording: the current zone is deleted from the robot first, with the passages and no-go zones inside it, then recorded again. If the recording fails, the corrected outline stays on the phone as a zone to create.",
            "Tout son nouveau contour est à l'intérieur de la zone actuelle, où le robot refuse de démarrer un enregistrement : la zone actuelle est d'abord supprimée du robot, avec les passages et zones interdites qu'elle contient, puis enregistrée de nouveau. Si l'enregistrement échoue, le contour corrigé reste sur le téléphone comme zone à créer."))
            else if (item.action == SyncAction.REPLACE && item.kind == SyncKind.PASSAGE && item.previous != null)
                item.copy(deletesFirst = true, warnings = item.warnings + tr(
                    "The robot holds one passage between two areas: the current passage is deleted from the robot first, then the new line is recorded. If the recording fails, the new line stays on the phone as a passage to create.",
                    "Le robot n'a qu'un passage entre deux zones : le passage actuel est d'abord supprimé du robot, puis la nouvelle ligne est enregistrée. Si l'enregistrement échoue, la nouvelle ligne reste sur le téléphone comme passage à créer."))
            else if (item.action == SyncAction.REPLACE && item.kind == SyncKind.ZONE && item.previous != null && splitUnlessDeleted(raw, item.trace, item.previous.id))
                item.copy(deletesFirst = true, warnings = item.warnings + tr(
                    "The current zone would split the new outline into separate pieces, which the robot refuses to save: the current zone is deleted from the robot first, with the passages and no-go zones inside it, then recorded again. If the recording fails, the corrected outline stays on the phone as a zone to create.",
                    "La zone actuelle couperait le nouveau contour en plusieurs morceaux, ce que le robot refuse d'enregistrer : la zone actuelle est d'abord supprimée du robot, avec les passages et zones interdites qu'elle contient, puis enregistrée de nouveau. Si l'enregistrement échoue, le contour corrigé reste sur le téléphone comme zone à créer."))
            else if (item.action == SyncAction.REPLACE && item.kind == SyncKind.ZONE && item.previous != null && tooSmallUnlessDeleted(raw, item.trace, item.previous.id))
                item.copy(deletesFirst = true, warnings = item.warnings + tr(
                    "The robot keeps only the part of a new zone outside its current zones, here under ${MapCorrections.squareMeters(MIN_ZONE_M2)}, which it does not save: the current zone is deleted from the robot first, with the passages and no-go zones inside it, then recorded again. If the recording fails, the corrected outline stays on the phone as a zone to create.",
                    "Le robot ne garde que la partie d'une nouvelle zone hors de ses zones actuelles, ici moins de ${MapCorrections.squareMeters(MIN_ZONE_M2)}, qu'il n'enregistre pas : la zone actuelle est d'abord supprimée du robot, avec les passages et zones interdites qu'elle contient, puis enregistrée de nouveau. Si l'enregistrement échoue, le contour corrigé reste sur le téléphone comme zone à créer."))
            else item })
    }

    /**
     * The robot keeps only the part of a new zone outside its existing zones, and refuses it when that part falls into
     * several pieces (-1130 "the new perimeter is divided into multiple sections by other perimeters"; 2026-12-08: a
     * corrected zone recorded twice, never saved: outside its older copy and its neighbours, a 5.3 m² piece and a 0.06 m²
     * sliver between the older copy and a neighbour). True when [trace] is split that way by the robot's zones, but in one
     * piece once the zone [deleted] is gone: deleting it first lets the robot save the new one.
     */
    fun splitUnlessDeleted(map: RobotMap, trace: List<Point>, deleted: Long): Boolean =
        outsidePieces(map, trace, null) > 1 && outsidePieces(map, trace, deleted) == 1

    /**
     * True when the part of [trace] outside the robot's zones is under [MIN_ZONE_M2], which the robot drops, but not once
     * the zone [deleted] is gone. 2026-12-25: a corrected zone (+3.7 m² outside its current copy and its neighbours) was
     * driven in full, 44 m; the robot ended the recording without an error and saved nothing. Deleting the current copy
     * first leaves the whole new outline to save.
     */
    fun tooSmallUnlessDeleted(map: RobotMap, trace: List<Point>, deleted: Long): Boolean {
        val now = outsideArea(map, trace, null) ?: return false
        val after = outsideArea(map, trace, deleted) ?: return false
        return now < MIN_ZONE_M2 && after >= MIN_ZONE_M2
    }

    /**
     * Why the robot most likely did not save [item] recorded on [map] (the robot's map when the recording started), from
     * what the app knows of its rules: the robot ends such a recording without an error (2026-12-25, user: show the
     * mower's errors better, like the sync failure). Null when none of them explains it.
     */
    fun unsavedReason(map: RobotMap, item: SyncItem): String? = when (item.kind) {
        SyncKind.ZONE -> {
            val trace = item.trace
            val outside = outsideArea(map, trace, null)
            val pieces = outsidePieces(map, trace, null)
            when {
                outside != null && outside < MIN_ZONE_M2 -> tr(
                    "only ${MapCorrections.squareMeters(outside)} of it lies outside the zones the robot already holds (its current copy included); the robot keeps only that part and saves no zone under ${MapCorrections.squareMeters(MIN_ZONE_M2)}",
                    "seuls ${MapCorrections.squareMeters(outside)} sont hors des zones que le robot a déjà (sa copie actuelle comprise) ; le robot ne garde que cette partie et n'enregistre aucune zone de moins de ${MapCorrections.squareMeters(MIN_ZONE_M2)}")
                pieces > 1 -> tr("outside the zones the robot already holds it falls into $pieces separate pieces, which the robot refuses",
                    "hors des zones que le robot a déjà, elle tombe en $pieces morceaux séparés, ce que le robot refuse")
                else -> null
            }
        }
        SyncKind.PASSAGE -> if (item.trace.size >= 2 && listOf(item.trace.first(), item.trace.last()).any { zoneDepth(map, it) < 0.0 })
            tr("an end of the passage stopped outside every zone the robot holds", "une extrémité du passage s'est arrêtée hors de toutes les zones du robot") else null
        else -> null
    }

    /**
     * Why the robot most likely refused to start recording a [kind] where it stands ([at]), on [map] (its own outlines
     * count): a passage starts inside one of its zones, [PASSAGE_END_DEPTH_M] deep; a zone outside all of them.
     */
    fun unstartedReason(map: RobotMap, kind: SyncKind, at: Point?): String? {
        if (at == null) return null
        val depth = zoneDepth(map, at)
        return when (kind) {
            SyncKind.PASSAGE -> when {
                depth < 0.0 -> tr("the mower stood outside every area the robot holds", "le robot était hors de toutes les zones qu'il a")
                depth < PASSAGE_END_DEPTH_M -> tr("the mower stood only ${Math.round(depth * 100)} cm inside the robot's own outline of the area",
                    "le robot n'était qu'à ${Math.round(depth * 100)} cm à l'intérieur de son propre contour de la zone")
                else -> null
            }
            SyncKind.ZONE -> if (insideTaskArea(map, kind)(at)) tr("the mower stood inside or next to an area the robot holds, where it refuses to start a new one",
                "le robot était dans ou contre une zone qu'il a, où il refuse d'en démarrer une nouvelle") else null
            else -> null
        }
    }

    /** Area of the [trace] outline outside the robot's zones, [left] out; null if it cannot be worked out. */
    internal fun outsideArea(map: RobotMap, trace: List<Point>, left: Long?): Double? = runCatching {
        if (trace.size < 3) return null
        val wanted = valid(polygon(trace))
        val zones = map.originalShapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 && it.id != left }.map { valid(polygon(it.points)) }
        if (zones.isEmpty()) wanted.area else OverlayNGRobust.overlay(wanted, OverlayNGRobust.union(factory.buildGeometry(zones)), OverlayNG.DIFFERENCE).area
    }.getOrNull()

    /** Pieces of [SPLIT_PIECE_M2] or more of the [trace] outline outside the robot's zones, [left] out. */
    internal fun outsidePieces(map: RobotMap, trace: List<Point>, left: Long?): Int = runCatching {
        if (trace.size < 3) return 0
        val wanted = valid(polygon(trace))
        val zones = map.originalShapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 && it.id != left }.map { valid(polygon(it.points)) }
        val rest = if (zones.isEmpty()) wanted else OverlayNGRobust.overlay(wanted, OverlayNGRobust.union(factory.buildGeometry(zones)), OverlayNG.DIFFERENCE)
        (0 until rest.numGeometries).count { rest.getGeometryN(it).area >= SPLIT_PIECE_M2 }
    }.getOrDefault(0)

    /**
     * Why a passage along [trace] would not be saved by the robot: an end outside every zone the robot holds ([map], the
     * robot's own map, phone-only zones not in it). 2026-12-18: a passage driven in full, its north end in an area drawn on
     * the phone but never synced: the robot ignored the end of recording (no error, stayed in state 34) and saved nothing.
     */
    /**
     * Depth of [p] inside the robot's zones of [map] (the deepest), -1 when outside all of them. 2026-12-18: a passage
     * drawn 10 cm inside a zone ended, as driven, 5 cm outside it, and the robot ignored the end of the recording.
     */
    fun zoneDepth(map: RobotMap, p: Point): Double {
        val at = GeometryFactory().createPoint(Coordinate(p.x, p.y))
        // The robot's own outlines (not the placed points kept on the phone, [PlacedOutlines]): it judges by them.
        // 2026-12-25: a passage end 30 cm inside the placed outline was 8 cm inside the robot's; the robot ignored the
        // start of the recording (no error) and the sync failed after driving there.
        return map.originalShapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 }
            .mapNotNull { z -> runCatching { valid(polygon(z.points)) }.getOrNull() }
            .filter { it.covers(at) }.maxOfOrNull { it.boundary.distance(at) } ?: -1.0
    }

    /**
     * Points of a passage being drawn where its sync would likely fail, shown red on the correction screen (2026-12-18,
     * user request): an end less than [PASSAGE_END_DEPTH_M] inside a zone the robot holds ([passageEndsOutside]), and
     * both points of a segment whose chassis would pass over a saved obstacle (the sync check refuses it).
     */
    fun riskyPassagePoints(map: RobotMap, points: List<Point>, obstacles: List<LocalObstacle>,
                           robot: RobotEnvelope = RobotEnvelope.active): Set<Int> {
        if (points.size < 2) return emptySet()
        val risky = mutableSetOf<Int>()
        if (map.complete) listOf(0, points.lastIndex).filter { !endDeepEnough(map, points, atStart = it == 0) }.forEach { risky += it }
        points.zipWithNext().forEachIndexed { i, (a, b) ->
            if (obstacles.any { o -> offLine(listOf(a, b), Point(o.x, o.y)) < robot.halfWidthM + o.radiusM + o.marginM }) { risky += i; risky += i + 1 }
        }
        return risky
    }

    fun passageEndsOutside(map: RobotMap, trace: List<Point>): String? {
        if (trace.size < 2) return null
        val shallow = listOf(true, false).filter { !endDeepEnough(map, trace, it) }.map { if (it) trace.first() else trace.last() }
        if (shallow.isEmpty()) return null
        val at = shallow.joinToString(tr(" and ", " et ")) { "(${"%.1f".format(java.util.Locale.ROOT, it.x)}, ${"%.1f".format(java.util.Locale.ROOT, it.y)})" }
        val cm = Math.round(PASSAGE_END_DEPTH_M * 100); val side = Math.round(PASSAGE_SIDE_M * 100)
        return tr("The passage end at $at does not reach $cm cm into an area the robot holds along the passage, or is less than $side cm from its side (an area only drawn on the phone does not count): the robot then ignores the start or the end of the recording. Move the end further into a synced area, or sync the area it ends in first (in the same run is fine).",
            "L'extrémité du passage en $at n'entre pas de $cm cm dans une zone du robot le long du passage, ou est à moins de $side cm de son bord (une zone seulement tracée sur le téléphone ne compte pas) : le robot ignore alors le début ou la fin de l'enregistrement. Déplacez l'extrémité plus loin dans une zone synchronisée, ou synchronisez d'abord la zone où elle se termine (dans la même synchronisation, c'est possible).")
    }

    /**
     * The first ([atStart]) or last end of [line] reaches far enough into a robot zone (its own outline): at least
     * [PASSAGE_END_DEPTH_M] of the line inside that zone up to the end, and the end at least [PASSAGE_SIDE_M] from the
     * zone's edge. 2026-12-25: the robot ignored a passage start 13 cm and an end 22 cm into an area along the passage
     * (both in areas 3.5 m wide there) and took one 47 cm in. User: measured along the passage, so that an end in a
     * narrow lobe of an area, closer than 40 cm to its sides, still syncs.
     */
    fun endDeepEnough(map: RobotMap, line: List<Point>, atStart: Boolean): Boolean = alongDepth(map, line, atStart) >= PASSAGE_END_DEPTH_M &&
        zoneDepth(map, if (atStart) line.first() else line.last()) >= PASSAGE_SIDE_M

    /** Length of [line] inside the robot zone holding its first ([atStart]) or last point, up to it; 0 outside every zone. */
    fun alongDepth(map: RobotMap, line: List<Point>, atStart: Boolean): Double = runCatching {
        if (line.size < 2) return 0.0
        val pts = if (atStart) line.reversed() else line
        val end = factory.createPoint(Coordinate(pts.last().x, pts.last().y))
        val path = factory.createLineString(pts.map { Coordinate(it.x, it.y) }.toTypedArray())
        map.originalShapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 }
            .mapNotNull { z -> runCatching { valid(polygon(z.points)) }.getOrNull() }
            .filter { it.covers(end) }
            .maxOfOrNull { zone ->
                val inside = path.intersection(zone)
                (0 until inside.numGeometries).map { inside.getGeometryN(it) }.filter { it.distance(end) < 1e-6 }.sumOf { it.length }
            } ?: 0.0
    }.getOrDefault(0.0)

    /**
     * Smallest length of a passage inside a robot zone up to its end ([endDeepEnough]). 2026-12-25: 40 cm lowered to
     * 25 cm (user), then back to 40 cm measured along the passage: the robot ignored ends 13 and 22 cm in.
     */
    const val PASSAGE_END_DEPTH_M = 0.4
    /** Smallest distance from a passage end to the side of its zone (RTK and steering error). */
    const val PASSAGE_SIDE_M = 0.15

    /** Smallest piece of a new zone outside the others counted as a separate section ([outsidePieces]). */
    const val SPLIT_PIECE_M2 = 0.01

    /**
     * Robot zone that is an older version of the new zone [outline]: overlapping at least [OLDER_OVERLAP] of the smaller of
     * the two, the largest overlap first. Null when none.
     */
    fun olderVersion(raw: RobotMap, outline: List<Point>): MapShape? {
        if (outline.size < 3) return null
        val wanted = runCatching { valid(polygon(outline)) }.getOrNull() ?: return null
        return raw.shapes.filter { SyncKind.of(it) == SyncKind.ZONE && it.points.size >= 3 }.mapNotNull { z ->
            runCatching {
                val p = valid(polygon(z.points))
                val shared = p.intersection(wanted).area
                z to shared.takeIf { minOf(p.area, wanted.area).let { m -> m > 0 && it >= OLDER_OVERLAP * m } }
            }.getOrNull()?.let { (z, s) -> s?.let { z to it } }
        }.maxByOrNull { it.second }?.first
    }

    /** Share of the smaller outline a robot zone must share with a new zone to be its older version ([olderVersion]). */
    const val OLDER_OVERLAP = 0.5

    /** Replaced zone with no point of its outline outside the robot's zones, its own included ([SyncItem.deletesFirst]). */
    fun needsDeleteFirst(raw: RobotMap, item: SyncItem): Boolean {
        if (item.action != SyncAction.REPLACE || item.kind != SyncKind.ZONE || item.previous == null || item.trace.size < 2) return false
        val inside = insideTaskArea(raw, item.kind)
        return densify(item.trace).all(inside)
    }

    /** Zones, then passages, then no-go zones; stable inside each kind. */
    fun ordered(items: List<SyncItem>): List<SyncItem> = items.sortedBy { listOf(SyncKind.ZONE, SyncKind.PASSAGE, SyncKind.NO_GO).indexOf(it.kind) }

    /** Element removed by the robot with a replaced zone ([lost]): recorded again from its former outline. */
    fun recreate(shape: MapShape, robot: RobotEnvelope = RobotEnvelope.active, station: Point? = null,
                 check: (List<Point>) -> String? = { null }, stationClearanceM: Double = STATION_CLEARANCE_M,
                 obstacles: List<LocalObstacle> = emptyList()): SyncItem? {
        val kind = SyncKind.of(shape) ?: return null
        val item = item("recreate:${shape.id}", SyncAction.CREATE, kind, shape, null, emptyList(), robot, station, check, stationClearanceM, obstacles = obstacles)
        return item.copy(recreated = true, title = tr("${item.title} (removed with its zone)", "${item.title} (supprimée avec sa zone)"))
    }

    private fun item(key: String, action: SyncAction, kind: SyncKind, shape: MapShape, previous: MapShape?, ids: List<Long>,
                     robot: RobotEnvelope, station: Point?, check: (List<Point>) -> String?, clearanceM: Double, driven: Boolean = false,
                     obstacles: List<LocalObstacle> = emptyList(), exact: Boolean = false): SyncItem {
        val exactZone = exact && kind == SyncKind.ZONE
        val name = MapCorrections.shapeName(shape)
        val title = when (kind) {
            SyncKind.ZONE -> if (shape.name.isBlank()) kind.label else "${kind.label} · $name"
            SyncKind.NO_GO -> if (shape.name.isBlank()) kind.label else "${kind.label} · $name"
            SyncKind.PASSAGE -> kind.label
        }
        val size = if (kind.closed) MapCorrections.squareMeters(MapCorrections.polygonArea(shape.points)) else "${MapCorrections.meters(length(shape.points))} m"
        val detail = when (action) {
            SyncAction.CREATE -> tr("Missing from the Mammotion map · $size", "Absente de la carte Mammotion · $size")
            SyncAction.REPLACE -> if (kind == SyncKind.PASSAGE) tr("Points moved on the phone · now $size", "Points déplacés sur le téléphone · désormais $size") else {
                // A replacement always carries the Mammotion element it replaces ([previous]).
                val (added, removed) = previous?.let { balance(it.points, shape.points) } ?: (0.0 to 0.0)
                tr("Corrected on the phone · +${MapCorrections.squareMeters(added)} / −${MapCorrections.squareMeters(removed)} · now $size",
                    "Corrigée sur le téléphone · +${MapCorrections.squareMeters(added)} / −${MapCorrections.squareMeters(removed)} · désormais $size")
            }
        }
        val warnings = buildList {
            if (action == SyncAction.REPLACE && kind == SyncKind.ZONE) add(tr("Recorded again in full: the robot gives it a new identifier, Mammotion schedules of this zone must be set again",
                "Réenregistrée en entier : le robot lui donne un nouvel identifiant, les plannings Mammotion de cette zone sont à refaire"))
            if (exactZone) add(tr("Edge placed with the mower: driven exactly along its points, no inset, width not checked",
                "Bord placé avec le robot : parcouru exactement sur ses points, sans retrait, largeur non vérifiée"))
            else if (kind == SyncKind.ZONE && driven) add(tr("Driven again where it was recorded by driving",
                "Parcourue à nouveau là où elle a été enregistrée en pilotant"))
        }
        val margin = traceMargin(kind, robot)
        var trace = try { if (exactZone) exactTrace(shape.points, station, clearanceM) else trace(kind, shape.points, robot, station, clearanceM, driven, obstacles, margin) }
            catch (e: IllegalArgumentException) {
                return SyncItem(key, action, kind, title, detail, shape.points, previous, ids, emptyList(), e.message, warnings, shapeId = shape.id, exact = exactZone)
            }
        var problem = check(trace)
        val marginNote = if (kind == SyncKind.ZONE && !exactZone && !driven) listOf(tr("Ends ${Math.round(margin * 100)} cm inside the corrected outline (safety margin of the moves), corners rounded like the border laps",
            "Finit ${Math.round(margin * 100)} cm en retrait du contour corrigé (marge de sécurité des déplacements), angles arrondis comme les tours de bordure")) else emptyList()
        // Mower-placed edge: its points kept, except a corner the robot cannot turn on, curved inside where the check
        // refuses it (2026-12-05, user: not all corners should be smoothed).
        var bends = 0
        while (exactZone && problem != null && bends < MAX_BENDS) {
            val at = refusedAt(problem) ?: break
            val next = filleted(trace, robot.turnClearanceM, at)
            if (next == trace) break
            trace = next; bends++; problem = check(trace)
        }
        val shown = if (bends > 0) warnings + marginNote + tr("$bends corner(s) curved inside: the robot cannot turn on the point there",
            "$bends angle(s) arrondi(s) vers l'intérieur : le robot ne peut pas tourner sur le point à cet endroit") else warnings + marginNote
        val refusal = station?.takeIf { s -> distanceTo(trace, s) < clearanceM }?.let {
            tr("The outline passes less than ${MapCorrections.meters(clearanceM)} m from the charging station: record it with the Mammotion app",
                "Le contour passe à moins de ${MapCorrections.meters(clearanceM)} m de la station de charge : enregistrez-le avec l'app Mammotion")
        } ?: problem?.let { tr("The robot cannot drive this outline: $it", "Le robot ne peut pas parcourir ce contour : $it") }
        val recorded = if (kind == SyncKind.ZONE) recordedArea(shape.points, trace) else null
        val tooSmall = recorded?.takeIf { it < MIN_ZONE_M2 }?.let {
            tr("About ${areaText(it)} once recorded: the Mammotion map refuses zones under ${MapCorrections.squareMeters(MIN_ZONE_M2)}. Enlarge it or merge it with a neighbouring zone.",
                "Environ ${areaText(it)} une fois enregistrée : la carte Mammotion refuse les zones de moins de ${MapCorrections.squareMeters(MIN_ZONE_M2)}. Agrandissez-la ou fusionnez-la avec une zone voisine.")
        }
        val refused = refusal ?: tooSmall
        return SyncItem(key, action, kind, title, detail, shape.points, previous, ids, if (refused == null) trace else emptyList(), refused, shown,
            shapeId = shape.id, exact = exactZone, recordedM2 = recorded)
    }

    /**
     * Trace of a zone whose points were placed where the mower stood (2026-12-05, user: the edge was set by driving the
     * mower and dropping each point on it): the robot centre drives the points themselves, closed on the first one.
     * [trace] would put the centre another half width plus a margin inside, and a channel the mower fits through came
     * out 0.36-0.40 m wide, "narrower than the robot".
     */
    fun exactTrace(points: List<Point>, station: Point? = null, stationClearanceM: Double = STATION_CLEARANCE_M): List<Point> {
        fun closed(ring: List<Point>): List<Point> {
            val open = ring.fold(mutableListOf<Point>()) { acc, p -> if (acc.isEmpty() || acc.last().distance(p) > 0.01) acc.add(p); acc }
                .let { if (it.size > 1 && it.first().distance(it.last()) <= 0.01) it.dropLast(1) else it }
            require(open.size >= 3) { tr("Outline incomplete", "Contour incomplet") }
            return open + open.first()
        }
        val ring = closed(points)
        // Still bent round the charging station like any outline (2026-12-05: area B's east end is 0.65 m from it), the
        // rest kept on the points: an arc of its disc replaces the part inside it, no rounding that would close a channel
        // only as wide as the mower. Not round the saved obstacles any more (13:30, user: area B was mapped with a wide
        // buffer away from all obstacles, the mower should trace it exactly and only learn they are there): the 0.92 m disc
        // of a camera detection by the retaining blocks cut its channel, and area B was about to be recorded as its
        // north arm alone. The camera does not stop for saved furniture ([fr.luba.poc.vision.KnownDiscs]); the bumper stays.
        val near = station?.takeIf { distanceTo(ring, it) < stationClearanceM } ?: return ring
        val disc = factory.createPoint(Coordinate(near.x, near.y)).buffer(stationClearanceM + STATION_BEND_MARGIN_M, 16)
        val rest = OverlayNGRobust.overlay(valid(polygon(ring)), disc, OverlayNG.DIFFERENCE)
        val pieces = (0 until rest.numGeometries).map { rest.getGeometryN(it) }.filterIsInstance<Polygon>().filter { it.area > MIN_PIECE_M2 }
        require(pieces.isNotEmpty()) {
            tr("The outline lies around the charging station: record it with the Mammotion app", "Le contour entoure la station de charge : enregistrez-le avec l'app Mammotion")
        }
        // Never part of the zone only, without a word.
        require(pieces.size == 1) {
            tr("The charging station's clearance cuts the outline in ${pieces.size}: move its edge away from the station, or record it with the Mammotion app",
                "Le dégagement de la station de charge coupe le contour en ${pieces.size} : éloignez son bord de la station, ou enregistrez-le avec l'app Mammotion")
        }
        return closed(pieces.single().exteriorRing.coordinates.map { Point(it.x, it.y) })
    }

    /**
     * Closed [ring] with the convex corners within [BEND_REACH_M] of [near] (a spot the drive check refused) turning more
     * than [FILLET_MIN_DEGREES] replaced by an arc of [radiusM] inside it (smaller where the neighbouring sides are short),
     * in chords turning at most [FILLET_STEP_DEGREES]: below the tracking's pivot threshold, so the robot drives round the
     * corner instead of pivoting on it. Every other corner keeps its point (2026-12-05, user: not all corners need
     * smoothing, it would cost mowing in the corners). Concave corners kept.
     */
    fun filleted(ring: List<Point>, radiusM: Double, near: Point): List<Point> {
        val pts = if (ring.size > 1 && ring.first().distance(ring.last()) <= 0.01) ring.dropLast(1) else ring
        if (pts.size < 3) return ring
        val area2 = (pts + pts.first()).zipWithNext().sumOf { (a, b) -> a.x * b.y - b.x * a.y }
        val out = mutableListOf<Point>()
        for (i in pts.indices) {
            val a = pts[(i - 1 + pts.size) % pts.size]; val b = pts[i]; val c = pts[(i + 1) % pts.size]
            val ab = a.distance(b); val bc = b.distance(c)
            if (ab < 1e-6 || bc < 1e-6) { out.add(b); continue }
            val u = Point((b.x - a.x) / ab, (b.y - a.y) / ab); val v = Point((c.x - b.x) / bc, (c.y - b.y) / bc)
            val cross = u.x * v.y - u.y * v.x
            val turn = Math.toDegrees(atan2(cross, u.x * v.x + u.y * v.y))
            // Convex: turning the same way as the ring winds.
            if (b.distance(near) > BEND_REACH_M || abs(turn) < FILLET_MIN_DEGREES || cross * area2 <= 0) { out.add(b); continue }
            val half = Math.toRadians(abs(turn)) / 2
            val t = minOf(radiusM * tan(half), 0.45 * minOf(ab, bc))
            val radius = t / tan(half)
            val start = Point(b.x - u.x * t, b.y - u.y * t)
            val sign = if (cross > 0) 1.0 else -1.0
            val centre = Point(start.x - sign * u.y * radius, start.y + sign * u.x * radius)
            val from = atan2(start.y - centre.y, start.x - centre.x)
            val sweep = Math.toRadians(turn)
            val steps = ceil(abs(turn) / FILLET_STEP_DEGREES).toInt().coerceAtLeast(1)
            for (k in 0..steps) {
                val ang = from + sweep * k / steps
                out.add(Point(centre.x + radius * cos(ang), centre.y + radius * sin(ang)))
            }
        }
        val cleaned = out.fold(mutableListOf<Point>()) { acc, p -> if (acc.isEmpty() || acc.last().distance(p) > 0.01) acc.add(p); acc }
        return cleaned + cleaned.first()
    }

    /** Pieces of an outline smaller than this, cut off by the station's clearance, are left out (slivers). */
    private const val MIN_PIECE_M2 = 0.5

    /** Corners turning less than this are kept. Low: a corner placed as several points a few cm apart turns 20-45° at each. */
    private const val FILLET_MIN_DEGREES = 10.0
    /** Corners curved round a refused spot. */
    private const val BEND_REACH_M = 0.5
    /** Refused spots bent before the outline is refused. */
    private const val MAX_BENDS = 8

    /** Position "(x m, y m)" at the end of a drive check refusal ([fr.luba.poc.map.EnvelopeCollision.description]). */
    fun refusedAt(message: String): Point? = Regex("""\((-?\d+(?:[.,]\d+)?) m, (-?\d+(?:[.,]\d+)?) m\)""").findAll(message).lastOrNull()?.let {
        val [x, y] = it.destructured
        Point(x.replace(',', '.').toDouble(), y.replace(',', '.').toDouble())
    }

    /** Largest turn between two chords of a curved corner (the tracking pivots above 30°). */
    private const val FILLET_STEP_DEGREES = 12.0

    /**
     * Ground a mower-placed zone ([exactTrace]) really covers, plus the edge gap of the drive check; used instead of the
     * points by the drive checks. Its points are the robot centre: the chassis reached half a width either side of the
     * edge, and at each point it stood facing the way it came and the way it left (2026-12-05 12:13, user: the route is
     * where the mower already drove; the front overhang at an inward corner of "Area C" was refused). Not the whole
     * turning circle: that hid a pivot on the edge which put the mower up the retaining blocks (11:42); a corner the robot
     * cannot turn on is curved inside instead ([filleted]).
     */
    fun exactGround(points: List<Point>, robot: RobotEnvelope = RobotEnvelope.active): List<Point> {
        val gap = NARROW_CLEARANCE_M + NARROW_SIMPLIFY_M + EXACT_TOLERANCE_M
        val edge = BufferOp.bufferOp(valid(polygon(points)), robot.halfWidthM + gap,
            BufferParameters(8, BufferParameters.CAP_ROUND, BufferParameters.JOIN_ROUND, 3.0))
        val ring = points.fold(mutableListOf<Point>()) { acc, p -> if (acc.isEmpty() || acc.last().distance(p) > 0.01) acc.add(p); acc }
            .let { if (it.size > 1 && it.first().distance(it.last()) <= 0.01) it.dropLast(1) else it }
        fun chassis(at: Point, from: Point, to: Point): JtsGeometry? {
            val len = from.distance(to).takeIf { it > 1e-6 } ?: return null
            val dx = (to.x - from.x) / len; val dy = (to.y - from.y) / len
            val corners = listOf(robot.frontM to robot.halfWidthM, robot.frontM to -robot.halfWidthM, -robot.rearM to -robot.halfWidthM, -robot.rearM to robot.halfWidthM)
                .map { (f, s) -> Coordinate(at.x + dx * f - dy * s, at.y + dy * f + dx * s) }
            return factory.createPolygon((corners + corners.first()).toTypedArray()).buffer(gap, 2)
        }
        val stands = if (ring.size < 3) emptyList() else ring.indices.flatMap { i ->
            val a = ring[(i - 1 + ring.size) % ring.size]; val b = ring[i]; val c = ring[(i + 1) % ring.size]
            listOfNotNull(chassis(b, a, b), chassis(b, b, c))
        }
        val grown = if (stands.isEmpty()) edge else OverlayNGRobust.union(listOf(edge) + stands)
        val outer = (0 until grown.numGeometries).map { grown.getGeometryN(it) }.filterIsInstance<Polygon>().maxByOrNull { it.area }
            ?: return points
        return outer.exteriorRing.coordinates.dropLast(1).map { Point(it.x, it.y) }
    }

    /**
     * Ground under the robot where it stands ([at], facing [headingDegrees], map angle), grown by the edge gap of the drive
     * checks, so that a join can start from there (2026-12-05 12:28: the robot stood 13 cm outside the mower-placed edge
     * of "Area B" where the move to the start left it, and every join was "outside the safe surface").
     */
    fun standingGround(at: Point, headingDegrees: Double, robot: RobotEnvelope = RobotEnvelope.active): List<Point> {
        val h = Math.toRadians(headingDegrees)
        val dx = cos(h); val dy = sin(h)
        val corners = listOf(robot.frontM to robot.halfWidthM, robot.frontM to -robot.halfWidthM, -robot.rearM to -robot.halfWidthM, -robot.rearM to robot.halfWidthM)
            .map { (f, side) -> Coordinate(at.x + dx * f - dy * side, at.y + dy * f + dx * side) }
        val grown = factory.createPolygon((corners + corners.first()).toTypedArray()).buffer(NARROW_CLEARANCE_M + NARROW_SIMPLIFY_M, 2) as Polygon
        return grown.exteriorRing.coordinates.dropLast(1).map { Point(it.x, it.y) }
    }

    /**
     * Slack round the ground of a mower-placed zone ([exactGround]) for positioning and tracking: 2026-12-05 12:34, the
     * recording of "Area B" stopped after 1 s, "Robot outside the navigable area", the robot 5 cm beside
     * the first edge (user: the buffer should be wider than half a width). Far below the 0.25 m more a pivot on the edge
     * sweeps (the turning circle hid the pivot onto the retaining blocks, 11:42).
     */
    const val EXACT_TOLERANCE_M = 0.10

    /** Shape id of [standingGround] added to a planning map. */
    const val STANDING_ID = -999_001L

    /** First shape id of the corrected zones added by [withCorrectedGround] (downwards). */
    const val CORRECTED_GROUND_ID = -998_000L

    /**
     * [map] plus, as extra zones, every zone corrected on the phone as [corrected] shows it (widened like [withExactGround]
     * when in [exact]): an outline being synced is ground the user wants the robot on. 2026-12-11, user: a zone extended
     * with mower-placed points was refused with "Route outside the safe surface" ("of course it's outside, it's a new
     * area"): the drive check plans on the robot's own recorded outlines with the corrections applied to them, while the
     * outline to record follows the mower-placed points shown on screen, so the new edge fell outside that ground.
     */
    fun withCorrectedGround(map: RobotMap, corrected: CorrectedMap, exact: Set<Long>, robot: RobotEnvelope = RobotEnvelope.active): RobotMap {
        val zones = corrected.edited.keys.mapNotNull { id -> corrected.map.shapes.firstOrNull { it.id == id && SyncKind.of(it) == SyncKind.ZONE && it.points.size >= 3 } }
        if (zones.isEmpty()) return map
        return map.copy(shapes = map.shapes + zones.mapIndexed { i, s ->
            MapShape(CORRECTED_GROUND_ID - i, 0, if (s.id in exact) exactGround(s.points, robot) else s.points, s.name) })
    }

    /** [map] with each zone of [exact] widened to the ground its mower-placed points cover ([exactGround]). */
    fun withExactGround(map: RobotMap, exact: Set<Long>, robot: RobotEnvelope = RobotEnvelope.active): RobotMap =
        if (exact.isEmpty()) map else map.copy(shapes = map.shapes.map { s ->
            if (s.id in exact && SyncKind.of(s) == SyncKind.ZONE) s.copy(points = exactGround(s.points, robot)) else s
        })

    /**
     * Path of the robot centre that makes the robot record [outline]: a zone boundary is the outer side of the chassis
     * (centre half a width plus [TRACE_MARGIN_M] inside), a no-go zone is driven around (centre as much outside), a
     * passage along its axis. Closed outlines end on their first point. Throws when the robot cannot follow it.
     */
    /**
     * [station]: a zone outline is bent around it, [stationClearanceM] from it (corners rounded), instead of refused.
     * [driven]: zone recorded by driving the robot ([fr.luba.poc.map.AddedZone], outline = outer side of the chassis):
     * retraced where it was driven, [NARROW_CLEARANCE_M] inside and corners rounded to [MIN_ROUNDING_M], not
     * [TRACE_MARGIN_M] inside with the pivot radius (2026-12-02 "Area C": the robot went inside where it was driven).
     * [obstacles]: a zone outline is bent round each of them like round the station, [obstacleClearanceM] from its centre
     * (2026-12-03: an outdoor chair on the edge of "Area B", seen by the camera).
     */
    fun trace(kind: SyncKind, outline: List<Point>, robot: RobotEnvelope = RobotEnvelope.active, station: Point? = null,
              stationClearanceM: Double = STATION_CLEARANCE_M, driven: Boolean = false, obstacles: List<LocalObstacle> = emptyList(),
              margin: Double = traceMargin(kind, robot)): List<Point> {
        if (kind == SyncKind.PASSAGE) {
            val axis = outline.fold(mutableListOf<Point>()) { acc, p -> if (acc.isEmpty() || acc.last().distance(p) > 0.01) acc.add(p); acc }
            require(axis.size >= 2 && length(axis) >= 1.0) { tr("Passage too short", "Passage trop court") }
            return axis
        }
        require(outline.size >= 3) { tr("Outline incomplete", "Contour incomplet") }
        val zoneDriven = driven && kind == SyncKind.ZONE
        val offset = robot.halfWidthM + if (zoneDriven) NARROW_CLEARANCE_M + NARROW_SIMPLIFY_M else margin
        val area = valid(polygon(outline))
        val params = BufferParameters(8, BufferParameters.CAP_ROUND, BufferParameters.JOIN_ROUND, 3.0)
        // Corners rounded to the chassis pivot radius, like the mowing border loops ([RecordedBoundary.ringRoundingM]):
        // the robot turns while it drives instead of pivoting in a corner, where its envelope would leave the safe surface.
        // For a zone the rounding also cuts every part narrower than twice (offset + radius): 1.67 m with the pivot
        // radius, which dropped the whole 1.7 m wide northern strip of "DL zone 1" (2026-12-02, 2.4 m of it). The radius
        // is tightened, down to [MIN_ROUNDING_M], only when a wider one would lose more than [ROUNDING_LOSS_M2] of the zone.
        fun rounded(r: Double) = if (kind == SyncKind.ZONE)
            BufferOp.bufferOp(BufferOp.bufferOp(area, -(offset + r), params), r, params)
            else BufferOp.bufferOp(BufferOp.bufferOp(BufferOp.bufferOp(area, offset, params), r, params), -r, params)
        val pivot = if (zoneDriven) MIN_ROUNDING_M else RecordedBoundary.ringRoundingM(robot)
        val moved = if (kind != SyncKind.ZONE || pivot <= MIN_ROUNDING_M) rounded(pivot) else {
            val tightest = rounded(MIN_ROUNDING_M)
            ROUNDINGS.filter { it in MIN_ROUNDING_M..pivot }.let { listOf(pivot) + it }.distinct().sortedDescending()
                .asSequence().map(::rounded).firstOrNull { it.area >= tightest.area - ROUNDING_LOSS_M2 } ?: tightest
        }
        // Kept off the charging station: 2026-12-02 "Area B" reaches 0.7 m in front of it, its outline
        // passed 1.0 m from it and was refused. The bite is rounded (opening) so the robot curves round it.
        fun disc(at: Point, r: Double) = factory.createPoint(Coordinate(at.x, at.y)).buffer(r, 16)
        // Only obstacles that reach the outline: the rounding of the bite would otherwise reshape it everywhere.
        val discs = if (kind != SyncKind.ZONE) emptyList() else listOfNotNull(station?.let { disc(it, stationClearanceM + STATION_BEND_MARGIN_M) }) +
            obstacles.map { disc(Point(it.x, it.y), obstacleClearanceM(it, robot)) }.filter { it.intersects(moved) }
        val keepOut = discs.takeIf { it.isNotEmpty() }?.let { OverlayNGRobust.union(it) }
        val clear = keepOut?.let { disc ->
            BufferOp.bufferOp(BufferOp.bufferOp(OverlayNGRobust.overlay(moved, disc, OverlayNG.DIFFERENCE), -STATION_BEND_ROUNDING_M, params),
                STATION_BEND_ROUNDING_M, params)
        } ?: moved
        val pieces = (0 until clear.numGeometries).map { clear.getGeometryN(it) }.filterIsInstance<Polygon>().filter { it.area > 0.01 }
        // A narrow part splits the outline: joined through it, in along one side and back along the other, as a recording
        // driven by hand in the Mammotion app does.
        val joined = if (kind == SyncKind.ZONE && pieces.size > 1) bridged(keepOut?.let { OverlayNGRobust.overlay(area, it, OverlayNG.DIFFERENCE) } ?: area, pieces, robot) else null
        val parts = joined?.let { listOf(it) } ?: pieces
        val main = parts.maxByOrNull { it.area }
        require(main != null && main.exteriorRing.length >= 2.0) {
            tr("Too narrow for the robot to drive inside its outline", "Trop étroite pour que le robot en parcoure le contour")
        }
        require(kind != SyncKind.ZONE || parts.size == 1) {
            tr("A part narrower than the robot plus ${(2 * (NARROW_CLEARANCE_M + NARROW_SIMPLIFY_M) * 100).toInt()} cm splits the outline driven by the robot into ${parts.size} pieces: widen it or record it with the Mammotion app",
                "Un passage plus étroit que le robot plus ${(2 * (NARROW_CLEARANCE_M + NARROW_SIMPLIFY_M) * 100).toInt()} cm coupe le contour parcouru par le robot en ${parts.size} morceaux : élargissez-le ou enregistrez-la avec l'app Mammotion")
        }
        // Simplified without letting the two sides of a narrow passage (a few centimetres apart) cross.
        val fine = joined != null || zoneDriven
        val simplified = if (fine) TopologyPreservingSimplifier.simplify(main, NARROW_SIMPLIFY_M) as Polygon else main
        val ring = (if (fine) simplified.exteriorRing else DouglasPeuckerSimplifier.simplify(main.exteriorRing, SIMPLIFY_M))
            .coordinates.map { Point(it.x, it.y) }
        val open = ring.dropLast(1).fold(mutableListOf<Point>()) { acc, p -> if (acc.isEmpty() || acc.last().distance(p) > 0.01) acc.add(p); acc }
        require(open.size >= 3) { tr("Outline incomplete", "Contour incomplet") }
        return open + open.first()
    }

    /**
     * Distance kept between the robot centre and a local obstacle's centre on an outline: the obstacle as the moves see it
     * (exclusion radius: its own margin is the gap left beside it), the chassis turning reach (where the outline curves
     * round it the front corners swing out: 2026-12-03, half the width only was refused as a chassis collision by
     * [fr.luba.poc.simulation.PointPlanner.tracePlan]; again 2026-12-04 with half the width plus 5 cm, "segment 75" just
     * before the bend round the pot of "Area B"), the edge gap, plus what bending and simplifying may cut.
     */
    fun obstacleClearanceM(obstacle: LocalObstacle, robot: RobotEnvelope = RobotEnvelope.active): Double =
        obstacle.exclusionRadiusM + robot.turnClearanceM + NARROW_CLEARANCE_M + STATION_BEND_MARGIN_M + SIMPLIFY_M

    /**
     * [pieces] of an outline split by narrow parts, joined into one through them: each join is the part of the zone where
     * the robot centre keeps [NARROW_CLEARANCE_M] between its sides and the edge, within [BRIDGE_REACH_M] of the shortest
     * way through it between two pieces ([gapPath]). The outline then goes through the narrow part along one side and back along the other, a few
     * centimetres apart. 2026-12-02: "Area B", recorded with the Mammotion app, is 0.61 m wide where its
     * north arm meets its east arm; the Yuka mini is 0.413 m wide. Null when a piece cannot be reached.
     */
    private fun bridged(area: JtsGeometry, pieces: List<Polygon>, robot: RobotEnvelope): Polygon? {
        val params = BufferParameters(8, BufferParameters.CAP_ROUND, BufferParameters.JOIN_ROUND, 3.0)
        // Simplification moves the outline up to NARROW_SIMPLIFY_M: kept out of the margin of the moves.
        val tight = BufferOp.bufferOp(area, -(robot.halfWidthM + NARROW_CLEARANCE_M + NARROW_SIMPLIFY_M), params)
        val rest = pieces.sortedByDescending { it.area }.toMutableList()
        var joined: JtsGeometry = rest.removeAt(0)
        while (rest.isNotEmpty()) {
            val next = rest.minBy { joined.distance(it) }
            rest.remove(next)
            val [a, b] = DistanceOp.nearestPoints(joined, next)
            val path = gapPath(tight, joined, next, a, b) ?: return null
            val bridge = OverlayNGRobust.overlay(tight, factory.createLineString(path.toTypedArray()).buffer(BRIDGE_REACH_M), OverlayNG.INTERSECTION)
            // Junctions rounded (closing by JUNCTION_ROUNDING_M, kept inside tight): the robot curves into and out of the
            // narrow part instead of turning on the spot beside its edge.
            val union = OverlayNGRobust.overlay(BufferOp.bufferOp(BufferOp.bufferOp(OverlayNGRobust.union(listOf(joined, bridge, next)),
                JUNCTION_ROUNDING_M, params), -JUNCTION_ROUNDING_M, params), OverlayNGRobust.union(listOf(tight, joined, next)), OverlayNG.INTERSECTION)
            val inside = joined.interiorPoint
            val piece = (0 until union.numGeometries).map { union.getGeometryN(it) }.filterIsInstance<Polygon>().firstOrNull { it.covers(inside) } ?: return null
            if (!piece.covers(next.interiorPoint)) return null
            joined = piece
        }
        return joined as? Polygon
    }

    /**
     * Shortest way for the robot centre through [tight] from [from] to [to] (grid of [GAP_CELL_M] around their nearest
     * points [a] and [b]): it follows the narrow part, bends included. Null when there is none.
     */
    private fun gapPath(tight: JtsGeometry, from: JtsGeometry, to: JtsGeometry, a: Coordinate, b: Coordinate): List<Coordinate>? {
        val inside = org.locationtech.jts.algorithm.locate.IndexedPointInAreaLocator(tight)
        val inFrom = org.locationtech.jts.algorithm.locate.IndexedPointInAreaLocator(from)
        val inTo = org.locationtech.jts.algorithm.locate.IndexedPointInAreaLocator(to)
        val reach = a.distance(b) + GAP_SEARCH_M
        val x0 = minOf(a.x, b.x) - reach; val y0 = minOf(a.y, b.y) - reach
        val nx = ((abs(a.x - b.x) + 2 * reach) / GAP_CELL_M).toInt() + 1; val ny = ((abs(a.y - b.y) + 2 * reach) / GAP_CELL_M).toInt() + 1
        if (nx.toLong() * ny > GAP_MAX_CELLS) return null
        fun at(i: Int, j: Int) = Coordinate(x0 + i * GAP_CELL_M, y0 + j * GAP_CELL_M)
        fun located(locator: org.locationtech.jts.algorithm.locate.IndexedPointInAreaLocator, c: Coordinate) =
            locator.locate(c) != org.locationtech.jts.geom.Location.EXTERIOR
        val free = BooleanArray(nx * ny) { located(inside, at(it % nx, it / nx)) }
        val cost = DoubleArray(nx * ny) { Double.POSITIVE_INFINITY }
        val previous = IntArray(nx * ny) { -1 }
        val queue = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        for (k in free.indices) if (free[k] && located(inFrom, at(k % nx, k / nx))) { cost[k] = 0.0; queue.add(0.0 to k) }
        var end = -1
        while (queue.isNotEmpty()) {
            val (c, k) = queue.remove()
            if (c > cost[k]) continue
            val i = k % nx; val j = k / nx
            if (located(inTo, at(i, j))) { end = k; break }
            for (di in -1..1) for (dj in -1..1) {
                if (di == 0 && dj == 0) continue
                val ii = i + di; val jj = j + dj
                if (ii !in 0 until nx || jj !in 0 until ny) continue
                val n = jj * nx + ii
                if (!free[n]) continue
                val step = c + GAP_CELL_M * hypot(di.toDouble(), dj.toDouble())
                if (step < cost[n]) { cost[n] = step; previous[n] = k; queue.add(step to n) }
            }
        }
        if (end < 0) return null
        val cells = generateSequence(end) { previous[it].takeIf { p -> p >= 0 } }.map { at(it % nx, it / nx) }.toList().reversed()
        return if (cells.size >= 2) cells else listOf(a, b)
    }

    /** Distances tried, from the start of a closed outline, for the point the robot drives to before recording. */
    val APPROACH_M = listOf(0.4, 0.25)

    /**
     * Points the robot drives to before recording [trace] (first that a move accepts): slightly inside a zone, outside a
     * no-go zone, away from [outline] along the line from it to the start of the trace; then the start itself.
     */
    fun approaches(trace: List<Point>, kind: SyncKind, outline: List<Point>): List<Point> {
        val start = trace.firstOrNull() ?: return emptyList()
        if (!kind.closed || outline.size < 3) return listOf(start)
        val ring = factory.createLinearRing((if (outline.first() == outline.last()) outline else outline + outline.first())
            .map { Coordinate(it.x, it.y) }.toTypedArray())
        val nearest = DistanceOp.nearestPoints(ring, factory.createPoint(Coordinate(start.x, start.y)))[0]
        val dx = start.x - nearest.x; val dy = start.y - nearest.y
        val d = hypot(dx, dy)
        if (d >= 1e-6) return APPROACH_M.map { m -> Point(start.x + dx / d * m, start.y + dy / d * m) } + start
        // Start on the outline itself (edge placed with the mower, driven exactly): approached from inside a zone,
        // outside a no-go zone, square to the outline there. 2026-12-08: the only target was the start, on the edge of a
        // zone deleted first, never safe ground for the planner; its move was refused.
        val normal = normalAt(outline, start) ?: return listOf(start)
        val polygon = factory.createPolygon(ring.coordinates)
        val probe = Point(start.x + normal.x * 0.05, start.y + normal.y * 0.05)
        val inward = polygon.contains(factory.createPoint(Coordinate(probe.x, probe.y)))
        val sign = if (inward == (kind == SyncKind.ZONE)) 1.0 else -1.0
        return APPROACH_M.map { m -> Point(start.x + sign * normal.x * m, start.y + sign * normal.y * m) } + start
    }

    /**
     * Unit normal (left of the direction of travel) of closed [outline] at [at]: of its nearest edge, or the mean of
     * both edges at a vertex (bisector); null if degenerate.
     */
    private fun normalAt(outline: List<Point>, at: Point): Point? {
        val loop = if (outline.first() == outline.last()) outline else outline + outline.first()
        val edges = loop.zipWithNext().filter { (a, b) -> a.distance(b) > 1e-9 }
        val best = edges.minOfOrNull { (a, b) -> Geometry.distance(at, a, b) } ?: return null
        val sum = edges.filter { (a, b) -> Geometry.distance(at, a, b) <= best + 1e-6 }
            .fold(Point(0.0, 0.0)) { n, (a, b) -> val len = a.distance(b); Point(n.x - (b.y - a.y) / len, n.y + (b.x - a.x) / len) }
        val len = hypot(sum.x, sum.y)
        return if (len < 1e-9) null else Point(sum.x / len, sum.y / len)
    }

    /** Spacing of the candidate join points along a closed outline. */
    const val JOIN_STEP_M = 0.25
    /** Candidate join points tried, nearest first. */
    const val MAX_JOINS = 60
    /** Robot this close to the start of the outline: no join needed. */
    const val JOINED_M = 0.05

    /**
     * Ways to join [trace] from [from] before recording it: the same outline started at one of its points (every
     * [JOIN_STEP_M], nearest first), so that the robot reaches it in a straight line at a shallow angle instead of facing
     * the boundary. A passage is only joined at its start.
     */
    fun joins(trace: List<Point>, closed: Boolean, from: Point, inside: (Point) -> Boolean = { false }, heading: Double? = null): List<List<Point>> {
        if (!closed || trace.size < 3) return listOf(trace)
        val loop = densify(if (trace.first() == trace.last()) trace.dropLast(1) else trace)
        // Outside the existing zones first ([insideTaskArea]), then straight stretches, nearest first; corners last
        // ([straightStart], 2026-12-02 10:54). With the robot's [heading]: least turning first ([joinCost]).
        val cost: (Int) -> Double = if (heading == null) { i -> loop[i].distance(from) } else { i -> joinCost(loop, i, from, heading) }
        val pinch = pinches(loop)
        return loop.indices.sortedWith(compareBy({ inside(loop[it]) }, { pinch[it] }, { !straightStart(loop, it) }, cost))
            .take(MAX_JOINS).map { i ->
            val turned = loop.drop(i) + loop.take(i)
            turned + turned.first()
        }
    }

    /** Joins closer than this are only taken without a turn: the bearing of a near point swings as the robot slides. */
    const val JOIN_SHORT_M = 0.4
    /** Pivot to face a join point beyond which a join nearer than [JOIN_SHORT_M] is put after the others, degrees. */
    const val JOIN_SHORT_TURN = 20.0

    /**
     * Cost of joining [loop] at [i] from [from] facing [heading]: the distance, nearest first as before, except a point
     * nearer than [JOIN_SHORT_M] that needs a pivot of more than [JOIN_SHORT_TURN] to face, put after the others.
     * 2026-12-02 20:05, "Area B" on the sloping gravel: the nearest point, 27 cm away at 90° from the
     * robot's heading, took 7 pivots that each slid it about 10 cm downhill, chasing the point until the 60 cm
     * pivot-slide limit stopped the sync. (1.32.37 ranked every point by its turns, which on the bench chose a join that
     * left the safe corridor.)
     */
    internal fun joinCost(loop: List<Point>, i: Int, from: Point, heading: Double): Double {
        // Wrapped whatever the sign: headings can arrive unwrapped (-928° on the bench).
        fun turn(a: Double, b: Double) = abs(((a - b) % 360.0 + 540.0) % 360.0 - 180.0)
        val p = loop[i]
        val d = p.distance(from)
        val bearing = Math.toDegrees(atan2(p.y - from.y, p.x - from.x))
        return if (d < JOIN_SHORT_M && turn(bearing, heading) > JOIN_SHORT_TURN) d + 1_000.0 else d
    }

    /** Another part of the outline nearer than this to the start: the robot may take it for the end of the loop. */
    const val PINCH_M = 1.0
    /** Parts of the outline this far along it from the start, either way, count as another part ([pinches]). */
    const val PINCH_ALONG_M = 3.0

    /**
     * For each point of [loop] (open ring): true when the outline passes again within [PINCH_M] of it, more than
     * [PINCH_ALONG_M] along the outline either way. The robot closes a recorded zone by itself when it comes back near the
     * start of the recording, so a start there ends the zone early.
     *
     * 2026-12-11 16:06, merged zone of three back areas: the camera stopped the sync and the outline was recorded again
     * from where the robot stood, where the merged outline touches itself. The robot passed that spot again 17 minutes
     * later and saved the zone there: the last 28 m (the arm out to the base) were driven but not recorded, and no
     * route could leave the base afterwards ("No complete reachable order").
     */
    internal fun pinches(loop: List<Point>): BooleanArray {
        val n = loop.size
        val along = DoubleArray(n + 1)
        for (k in 1..n) along[k] = along[k - 1] + loop[k - 1].distance(loop[k % n])
        val total = along[n]
        if (total <= 2 * PINCH_ALONG_M) return BooleanArray(n)
        return BooleanArray(n) { i ->
            (0 until n).any { j ->
                val d = abs(along[j] - along[i])
                minOf(d, total - d) > PINCH_ALONG_M && loop[i].distance(loop[j]) < PINCH_M
            }
        }
    }

    /** Area of [placed] that the zone the robot recorded ([recorded]) misses, m². */
    fun missing(placed: List<Point>, recorded: List<Point>): Double {
        if (placed.size < 3 || recorded.size < 3) return 0.0
        return runCatching { OverlayNGRobust.overlay(valid(polygon(placed)), valid(polygon(recorded)), org.locationtech.jts.operation.overlayng.OverlayNG.DIFFERENCE).area }
            .getOrDefault(0.0)
    }

    /** Placed area missing from the recorded zone beyond which it was saved short ([missing]): this, or [SHORT_SHARE] of it. */
    const val SHORT_M2 = 1.0
    const val SHORT_SHARE = 0.05

    fun recordedShort(placed: List<Point>, recorded: List<Point>): Double? {
        val lost = missing(placed, recorded)
        val area = runCatching { valid(polygon(placed)).area }.getOrDefault(0.0)
        return lost.takeIf { it > max(SHORT_M2, SHORT_SHARE * area) }
    }

    /**
     * A zone the robot saved smaller than its placed points ([shortZones]): its [id], and how to split it along the user's
     * own points ([waypointSplit]): [kept] for the zone, [parts] as new zones. No [parts]: it cannot be split along them.
     */
    data class ShortZone(val id: Long, val name: String, val missingM2: Double, val kept: List<Point>?, val parts: List<List<Point>>)

    /** A placed point further than this outside the robot's zone is missing from it. */
    const val MISSING_POINT_M = 0.3

    /**
     * Zones of [map] whose points kept on the phone ([PlacedOutlines]) cover noticeably more than the zone the robot holds
     * ([recordedShort]), with the split along those points ([waypointSplit]).
     *
     * 2026-12-11, user: add an option to split an area that did not actually sync (the robot saved a merged back area
     * without its arm out to the base, shown hatched on the map, while the sync reported it done).
     */
    fun shortZones(map: RobotMap, kept: Map<Long, List<Point>>): List<ShortZone> {
        val own = map.mammotionShapes ?: return emptyList()
        return own.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 }.mapNotNull { zone ->
            val placed = kept[zone.id]?.takeIf { it.size >= 3 } ?: return@mapNotNull null
            val missing = recordedShort(placed, zone.points) ?: return@mapNotNull null
            val split = waypointSplit(placed, zone.points)
            ShortZone(zone.id, zone.name, missing, split?.first, split?.second.orEmpty())
        }
    }

    /**
     * Split of [placed] where [recorded] lacks it, made only of the user's points (2026-12-11, user: the split must use the
     * waypoints, not the robot's trace). Each run of placed points lying more than [MISSING_POINT_M] outside [recorded]
     * becomes a part: those points and the covered point on each side, closed by the straight line between the two.
     * The zone keeps its other points and the same lines, so the two share that edge exactly. Null when a line would leave
     * the placed outline or a shape would not be valid.
     */
    fun waypointSplit(placed: List<Point>, recorded: List<Point>): Pair<List<Point>, List<List<Point>>>? = runCatching {
        val ring = if (placed.size > 3 && placed.first() == placed.last()) placed.dropLast(1) else placed
        val n = ring.size
        val factory = GeometryFactory()
        val robot = valid(polygon(recorded)).buffer(MISSING_POINT_M)
        val whole = valid(polygon(ring)).buffer(0.01)
        val out = BooleanArray(n) { !robot.covers(factory.createPoint(Coordinate(ring[it].x, ring[it].y))) }
        if (out.all { it } || out.none { it }) return@runCatching null
        // Runs of missing points, walked from a covered point so that none wraps round the start.
        val first = out.indices.first { !out[it] }
        val runs = mutableListOf<List<Int>>()
        var run = mutableListOf<Int>()
        for (k in 1..n) {
            val i = (first + k) % n
            if (out[i]) run.add(i) else if (run.isNotEmpty()) { runs.add(run); run = mutableListOf() }
        }
        fun line(a: Point, b: Point) = factory.createLineString(arrayOf(Coordinate(a.x, a.y), Coordinate(b.x, b.y)))
        val parts = mutableListOf<List<Point>>()
        val dropped = HashSet<Int>()
        for (r in runs) {
            val before = (r.first() - 1 + n) % n; val after = (r.last() + 1) % n
            val part = listOf(ring[before]) + r.map { ring[it] } + ring[after]
            if (!whole.covers(line(ring[after], ring[before]))) return@runCatching null
            val shape = polygon(part)
            if (!shape.isValid) return@runCatching null
            if (shape.area < SHORT_M2) continue
            parts.add(part); dropped.addAll(r)
        }
        if (parts.isEmpty()) return@runCatching null
        val keptRing = ring.indices.filter { it !in dropped }.map { ring[it] }
        if (keptRing.size < 3 || !polygon(keptRing).isValid) return@runCatching null
        keptRing to parts.toList()
    }.getOrNull()

    /** [loop] (open ring) with intermediate points so that no edge is longer than [JOIN_STEP_M]. */
    private fun densify(loop: List<Point>): List<Point> = (loop + loop.first()).zipWithNext().flatMap { (a, b) ->
        val n = max(1, ceil(a.distance(b) / JOIN_STEP_M).toInt())
        (0 until n).map { k -> Point(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n) }
    }

    /**
     * Same [trace], started where the robot is: a closed loop begins at its vertex nearest to [from] (and still ends on
     * it) among those on a straight stretch ([straightStart]), a passage at its end nearest to [from].
     *
     * 2026-12-02 10:54: the robot stood at the sharp south corner of "DL zone 1" where the previous attempt stopped; the
     * loop began on that corner, the robot turned hard before its heading was settled, swung 0.18 m outwards and the
     * outline was interrupted after 7 s. Starting on a straight stretch leaves the corner for later, with the robot
     * already rolling along the outline.
     */
    fun startNear(trace: List<Point>, closed: Boolean, from: Point?, inside: (Point) -> Boolean = { false }): List<Point> {
        if (from == null || trace.size < 2) return trace
        if (!closed) return if (trace.last().distance(from) < trace.first().distance(from)) trace.reversed() else trace
        val loop = densify(if (trace.first() == trace.last()) trace.dropLast(1) else trace)
        // Outside the existing zones first: the robot refuses a new zone started inside its task area (error -1122).
        val pinch = pinches(loop)
        val i = loop.indices.minWithOrNull(compareBy({ inside(loop[it]) }, { pinch[it] }, { !straightStart(loop, it) }, { loop[it].distance(from) })) ?: 0
        val turned = loop.drop(i) + loop.take(i)
        return turned + turned.first()
    }

    /** Distance kept from the starts already tried by [otherStart]. */
    const val OTHER_START_M = 1.5
    /** Turn needed to face a start, counted in steps of this many degrees ([otherStart]): least turning first. */
    private const val OTHER_START_TURN_STEP = 30.0

    /**
     * Same closed [trace] started elsewhere, after the move to its start failed from [from] (heading [headingDeg]):
     * at least [OTHER_START_M] from every start in [tried], outside the existing zones ([inside]), on a straight stretch
     * when there is one; the start needing the least turning from the robot's heading first, then the nearest. Null for
     * a passage or when no other start remains.
     *
     * 2026-12-05 17:24, user: the move to "Area C" failed again (the robot would not spin to face the start); if it
     * fails, the start should be moved somewhere else to see whether it goes.
     */
    fun otherStart(trace: List<Point>, closed: Boolean, from: Point?, headingDeg: Double?, inside: (Point) -> Boolean, tried: List<Point>): List<Point>? {
        if (!closed || from == null || trace.size < 3) return null
        val loop = densify(if (trace.first() == trace.last()) trace.dropLast(1) else trace)
        val free = loop.indices.filter { i -> !inside(loop[i]) && tried.all { it.distance(loop[i]) >= OTHER_START_M } }
        if (free.isEmpty()) return null
        fun turn(p: Point): Double {
            if (headingDeg == null) return 0.0
            val bearing = Math.toDegrees(atan2(p.y - from.y, p.x - from.x))
            return floor(abs((bearing - headingDeg + 540.0) % 360.0 - 180.0) / OTHER_START_TURN_STEP)
        }
        val pinch = pinches(loop)
        val i = free.minWithOrNull(compareBy({ pinch[it] }, { !straightStart(loop, it) }, { turn(loop[it]) }, { loop[it].distance(from) })) ?: return null
        val turned = loop.drop(i) + loop.take(i)
        return turned + turned.first()
    }

    /**
     * For a zone: true for a point where the robot may not start recording it, inside the robot's existing zones or
     * less than [START_OUTSIDE_M] from them. The firmware refuses a new perimeter started inside the task area (error
     * -1122, 2026-12-02 11:46: "DL zone 1", recorded overlapping its neighbours, started inside "Area E"); a zone may
     * overlap the others when its recording starts outside them. [replaced]: the element a corrected zone replaces (deleted
     * once the new one is recorded), not counted. Other kinds: never.
     */
    fun insideTaskArea(map: RobotMap, kind: SyncKind, replaced: Long? = null): (Point) -> Boolean {
        if (kind != SyncKind.ZONE) return { false }
        val zones = map.originalShapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 && it.id != replaced }.map { valid(polygon(it.points)) }
        if (zones.isEmpty()) return { false }
        val factory = GeometryFactory()
        val area = OverlayNGRobust.union(factory.buildGeometry(zones)).buffer(START_OUTSIDE_M)
        return { p -> area.covers(factory.createPoint(Coordinate(p.x, p.y))) }
    }

    /** Tightest corner rounding of a zone outline, used only where the pivot radius would cut part of the zone off. */
    const val MIN_ROUNDING_M = 0.2
    /** Intermediate roundings tried between the pivot radius and [MIN_ROUNDING_M]. */
    private val ROUNDINGS = listOf(0.35, 0.3, 0.25)
    /** Zone area a wider rounding may lose compared with [MIN_ROUNDING_M] (corners only, no narrow part). */
    const val ROUNDING_LOSS_M2 = 0.5

    /** Clearance between the robot centre at the start of a new zone and the existing zones (half a chassis and more). */
    const val START_OUTSIDE_M = 0.35

    /** Loop vertex [i] with less than [START_TURN_DEGREES] of turn over [START_STRAIGHT_M] on each side. */
    internal fun straightStart(loop: List<Point>, i: Int): Boolean {
        fun heading(a: Point, b: Point) = Math.toDegrees(atan2(b.y - a.y, b.x - a.x))
        fun turn(step: Int): Double {
            var total = 0.0; var length = 0.0; var k = i; var last: Double? = null
            while (length < START_STRAIGHT_M) {
                val a = loop[k]; val b = loop[(k + step + loop.size) % loop.size]
                if (a.distance(b) > 1e-6) {
                    val h = heading(a, b)
                    last?.let { total += abs((h - it + 540.0) % 360.0 - 180.0) }
                    last = h; length += a.distance(b)
                }
                k = (k + step + loop.size) % loop.size
                if (k == i) break
            }
            return total
        }
        return turn(1) + turn(-1) < START_TURN_DEGREES
    }

    /** Straight ground wanted on each side of the start of a recorded loop. */
    const val START_STRAIGHT_M = 1.0
    /** Total turn allowed over [START_STRAIGHT_M] on both sides of that start. */
    const val START_TURN_DEGREES = 20.0

    /**
     * Element recorded by the robot for [kind] and [outline]: a new identifier of [after] (absent from [before]) of the
     * same type, overlapping the wanted outline by at least [MIN_MATCH] (passage: axis within [PASSAGE_MATCH_M]).
     */
    fun created(before: RobotMap, after: RobotMap, kind: SyncKind, outline: List<Point>): MapShape? {
        val known = before.shapes.map { it.id }.toSet()
        val fresh = after.shapes.filter { it.id !in known && it.type == kind.type && it.points.size >= 2 }
        return fresh.map { it to match(kind, outline, it.points) }.filter { it.second >= 0.0 }.maxByOrNull { it.second }?.first
    }

    /** Zones, no-go zones and passages of [before] that [after] no longer holds, except [ignored]. */
    /**
     * [corrections] without the phone changes behind [item]: its own corrections, and every other one on the same element
     * (a phone-only element then disappears; a changed robot element goes back to the robot's version).
     */
    fun discarded(corrections: List<MapCorrection>, item: SyncItem): List<MapCorrection> {
        val ids = item.correctionIds.toSet()
        val shapes = corrections.filter { it.id in ids }.mapNotNull { MapCorrections.shapeOf(it) }.toSet()
        return corrections.filter { it.id !in ids && MapCorrections.shapeOf(it) !in shapes }
    }

    /** Name shown for a robot element: its name, or its kind and hash. */
    fun title(shape: MapShape): String = shape.name.trim().ifBlank { "${SyncKind.of(shape)?.label ?: tr("Element", "Élément")} ${shape.id}" }

    /** Robot elements that can be deleted from the app (zones, no-go zones, passages), zones first, then by name. */
    fun deletable(map: RobotMap): List<MapShape> =
        map.shapes.filter { SyncKind.of(it) != null && it.id > 0 && it.points.size >= 2 }.sortedWith(compareBy({ SyncKind.of(it)?.ordinal ?: Int.MAX_VALUE }, { title(it) }))

    /** Other elements lying inside [zone] (no-go zones, passages): the robot may remove them with it (seen with a replaced zone). */
    fun inside(map: RobotMap, zone: MapShape): List<MapShape> {
        if (SyncKind.of(zone) != SyncKind.ZONE || zone.points.size < 3) return emptyList()
        val factory = org.locationtech.jts.geom.GeometryFactory()
        val area = runCatching { factory.createPolygon((zone.points + zone.points.first()).map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }.toTypedArray()) }
            .getOrNull()?.takeIf { it.isValid } ?: return emptyList()
        return map.shapes.filter { s -> s.id != zone.id && SyncKind.of(s).let { it == SyncKind.NO_GO || it == SyncKind.PASSAGE } &&
            s.points.isNotEmpty() && s.points.all { area.covers(factory.createPoint(org.locationtech.jts.geom.Coordinate(it.x, it.y))) } }
    }

    fun lost(before: RobotMap, after: RobotMap, ignored: Set<Long>): List<MapShape> {
        val kept = after.shapes.map { it.id }.toSet()
        return before.shapes.filter { it.type in setOf(0, 1, 2) && it.id !in kept && it.id !in ignored }
    }

    /** Corrections left on the phone once [item] is held by the robot. */
    fun remaining(corrections: List<MapCorrection>, item: SyncItem): List<MapCorrection> {
        val ids = item.correctionIds.toSet()
        return corrections.filter { it.id !in ids }
    }

    /** Estimated drive of [item] at [speedMps], in seconds. */
    fun durationS(item: SyncItem, speedMps: Double): Double = if (speedMps <= 0) Double.POSITIVE_INFINITY else item.traceM / speedMps

    // ---------------------------------------------------------------- internal

    /** Match score (≥ 0) or -1 if [candidate] is not the wanted element. */
    private fun match(kind: SyncKind, wanted: List<Point>, candidate: List<Point>): Double = try {
        if (kind == SyncKind.PASSAGE) {
            val axis = line(wanted)
            val mean = candidate.map { factory.createPoint(Coordinate(it.x, it.y)).distance(axis) }.average()
            if (mean <= PASSAGE_MATCH_M) PASSAGE_MATCH_M - mean else -1.0
        } else {
            val a = valid(polygon(wanted)); val b = valid(polygon(candidate))
            val inter = OverlayNGRobust.overlay(a, b, OverlayNG.INTERSECTION).area
            val union = OverlayNGRobust.overlay(a, b, OverlayNG.UNION).area
            val score = if (union <= 0) 0.0 else inter / union
            if (score >= MIN_MATCH) score else -1.0
        }
    } catch (_: RuntimeException) { -1.0 }

    /** Area added and area removed from [before] to [after]. */
    fun balance(before: List<Point>, after: List<Point>): Pair<Double, Double> = try {
        val a = valid(polygon(before)); val b = valid(polygon(after))
        OverlayNGRobust.overlay(b, a, OverlayNG.DIFFERENCE).area to OverlayNGRobust.overlay(a, b, OverlayNG.DIFFERENCE).area
    } catch (_: RuntimeException) { 0.0 to 0.0 }

    /** True if a passage line moved by more than [MIN_PASSAGE_MOVE_M] anywhere, or changed its number of points. */
    internal fun passageMoved(before: List<Point>, after: List<Point>): Boolean =
        before.size != after.size || before.zip(after).any { (a, b) -> a.distance(b) > MIN_PASSAGE_MOVE_M }

    private fun changedArea(before: List<Point>, after: List<Point>): Double =
        if (before.size < 3 || after.size < 3) Double.MAX_VALUE else balance(before, after).let { it.first + it.second }

    private fun distanceTo(path: List<Point>, p: Point): Double = line(path).distance(factory.createPoint(Coordinate(p.x, p.y)))

    fun length(points: List<Point>) = points.zipWithNext().sumOf { (a, b) -> a.distance(b) }

    /**
     * What is left of [trace] for a robot at [here] that has driven about [doneM] of it: its projection on the nearest
     * segment not far behind [doneM] (a closed loop ends where it starts), then the following points. Null when the
     * robot is more than [RESUME_OFF_LINE_M] from that segment.
     */
    /** Point [backM] behind [doneM] along [trace] (its start at most); null for a trace of fewer than 2 points. */
    fun behind(trace: List<Point>, doneM: Double, backM: Double): Point? {
        if (trace.size < 2) return null
        val at = (doneM - backM).coerceAtLeast(0.0)
        var start = 0.0
        for ((a, b) in trace.zipWithNext()) {
            val len = a.distance(b)
            if (start + len >= at && len > 1e-9) { val f = (at - start) / len; return Point(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f) }
            start += len
        }
        return trace.last()
    }

    fun remaining(trace: List<Point>, here: Point, doneM: Double): List<Point>? {
        if (trace.size < 2) return null
        var start = 0.0
        var best: Triple<Int, Point, Double>? = null
        for (i in 0 until trace.size - 1) {
            val a = trace[i]; val b = trace[i + 1]; val end = start + a.distance(b)
            if (end >= doneM - RESUME_BEHIND_M) {
                val p = project(a, b, here); val d = p.distance(here)
                if (best == null || d < best.third) best = Triple(i, p, d)
            }
            start = end
        }
        val (i, p, d) = best ?: return null
        if (d > RESUME_OFF_LINE_M) return null
        return listOf(p) + trace.drop(i + 1)
    }

    /** Distance from [here] to [trace]. */
    /**
     * Share of [path] driven with the robot at [here] and heading for point [index] (the follower's current target):
     * its projection on the legs around that point, by distance. 2026-12-18: counted in points passed, a straight passage
     * (one leg) showed 100 % from its first metre.
     */
    fun drivenShare(path: List<Point>, index: Int, here: Point): Double {
        if (path.size < 2) return 0.0
        val total = length(path).takeIf { it > 0 } ?: return 0.0
        val legs = (maxOf(1, index - 1)..minOf(path.lastIndex, index + 1)).filter { it in 1..path.lastIndex }
        val (leg, at) = legs.map { i -> i to project(path[i - 1], path[i], here) }.minByOrNull { (_, q) -> q.distance(here) } ?: return 0.0
        val before = path.subList(0, leg).zipWithNext { a, b -> a.distance(b) }.sum()
        return ((before + path[leg - 1].distance(at)) / total).coerceIn(0.0, 1.0)
    }

    fun offLine(trace: List<Point>, here: Point): Double =
        trace.zipWithNext().minOfOrNull { (a, b) -> project(a, b, here).distance(here) } ?: Double.POSITIVE_INFINITY

    private fun project(a: Point, b: Point, p: Point): Point {
        val dx = b.x - a.x; val dy = b.y - a.y; val l2 = dx * dx + dy * dy
        if (l2 < 1e-12) return a
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0.0, 1.0)
        return Point(a.x + t * dx, a.y + t * dy)
    }

    /** How far behind the driven distance the robot may be found when an outline is resumed. */
    const val RESUME_BEHIND_M = 2.0
    /** Farthest the robot may stand from the outline to resume it. */
    const val RESUME_OFF_LINE_M = 0.5

    private fun valid(g: JtsGeometry): JtsGeometry = if (g.isValid) g else g.buffer(0.0)

    private fun polygon(points: List<Point>): Polygon {
        val ring = if (points.first() == points.last()) points else points + points.first()
        return factory.createPolygon(ring.map { Coordinate(it.x, it.y) }.toTypedArray())
    }

    private fun line(points: List<Point>) = factory.createLineString(points.map { Coordinate(it.x, it.y) }.toTypedArray())
}
