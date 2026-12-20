package fr.luba.poc.simulation

import fr.luba.poc.diagnostics.MapNavFollower
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.*
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** [RETURN_TO_BASE]: local route up to the approach point in front of the base, then docking handed over to the
 * official Mammotion return (the only use of native navigation, as for every docking of a route). */
enum class RouteIntent { FOLLOW, RETURN_TO_BASE, LEAVE_BASE;
    val returnsToBase: Boolean get() = this == RETURN_TO_BASE
}

enum class RoutePhase { FOLLOWING, RETURNING, ALIGNING, DOCKING, CHARGING, RESUMING, COMPLETE, STOPPED }

data class RobotRouteUi(
    val phase: RoutePhase = RoutePhase.STOPPED, val rechargeCycles: Int = 0,
    val heightMm: Int = 60, val returnPercent: Int = 20, val resumePercent: Int = 90,
    /** Return threshold in force if it differs from the low one: floor of a mowing end below the return threshold ([FinishPolicy]). */
    val lowWatch: Int? = null,
    /** While charging: departure level if below the resume threshold (short remainder, [FinishPolicy]). */
    val chargeTarget: Int? = null,
    val running: Boolean = false, val started: Boolean = false,
    val status: String = tr("BLE route not started", "Trajet BLE non démarré"), val index: Int = 0,
    val count: Int = 0, val planned: List<Point> = emptyList(), val trail: List<Point> = emptyList(),
    /** Cutting of the prepared route outside this run (part of the route, done before a resume), greyed ([MissionOutside]). */
    val outside: List<List<Point>> = emptyList(),
    /**
     * Mowing: share of the cutting metres already mowed over the whole mission (resumes included), 1 once the stripes
     * are finished. null for a route without cutting (recharge, survey, move): progress then follows the edges.
     */
    val cutProgress: Double? = null,
    /** Mowing passes of decreasing height ([fr.luba.poc.map.CutPasses]); empty for a single pass. */
    val cutHeights: List<Int> = emptyList(),
    /**
     * Parts of [trail] driven with the blades not turning (transits, dock exit and return, waits), read from the robot's
     * own blade report; pieces separated by [MissionTrail.BREAK]. Drawn in another colour than the mowing. Not kept
     * across an app restart (the trail is).
     */
    val transitTrail: List<Point> = emptyList(),
) {
    val showSupervision: Boolean get() = running || started || status.startsWith(tr("Start refused", "Départ refusé"))

    /** Route about to be followed. */
    fun withPlan(edges: List<SimEdge>): RobotRouteUi = copy(count = edges.size,
        planned = if (edges.isEmpty()) emptyList() else listOf(edges.first().a) + edges.map { it.b })

    /**
     * Position [p] driven, with the blades turning ([blades] true), stopped (false) or unknown (null: the trail only).
     * A blades-off piece starts from the last trail point, so that it joins the mowing line without a gap.
     */
    fun driven(p: Point, blades: Boolean?): RobotRouteUi {
        val last = trail.lastOrNull()?.takeUnless(MissionTrail::isBreak)
        val moved = MissionTrail.append(trail, p)
        val transit = when (blades) {
            false -> {
                val open = transitTrail.lastOrNull()?.takeUnless(MissionTrail::isBreak) != null
                MissionTrail.append(if (!open && last != null) MissionTrail.append(transitTrail, last) else transitTrail, p)
            }
            true -> if (transitTrail.lastOrNull()?.let(MissionTrail::isBreak) == false) transitTrail + MissionTrail.BREAK else transitTrail
            null -> transitTrail
        }
        return if (moved === trail && transit === transitTrail) this else copy(trail = moved, transitTrail = transit)
    }
}

/** Simulated time and battery are never used to command the robot. */
object RobotRoute {
    fun requireExecutable(preview: Preview) {
        require(!preview.localOnly) { tr("Experimental plan reserved for simulation", "Plan expérimental réservé à la simulation") }
    }
    fun cuttingAllowed(preview: Preview, requested: Boolean): Boolean = requested && !preview.mode.isSurvey
    /** [lanes]: history of the approach lanes of the returns ([ReturnLanes]); null: direct return. */
    fun actionEdges(engine: MowingSimulation, start: Point, heading: Double, intent: RouteIntent,
                    physical: TrajectoryPlanner? = null, lanes: ReturnLaneHistory? = null): List<SimEdge> = when(intent) {
        RouteIntent.FOLLOW -> edges(engine,start,heading,physical)
        RouteIntent.LEAVE_BASE -> emptyList()
        RouteIntent.RETURN_TO_BASE -> returning(engine,engine.routes,start,heading,lanes) { s,h,t,th -> departure(engine.routes,physical,s,h,t,th,engine.preview.rollingLinks) }
            .also { requireOutsideBaseZone(engine.routes, it) }
    }

    /** Return from [start] to the approach point in front of the base, by the lane [lanes] chooses ([ReturnLanes]). */
    fun returning(engine: MowingSimulation, routes: TrajectoryPlanner, start: Point, heading: Double, lanes: ReturnLaneHistory?,
                  link: (Point, Double, Point, Double?) -> List<SimEdge>): List<SimEdge> =
        ReturnLanes.returning(routes, start, heading, engine.base, engine.baseApproach, (engine.dockEntryHeading + 180) % 360, lanes, link).edges

    /**
     * Link from the actual robot pose, computed at launch. If the robot stopped inside the reserve of an obstacle
     * (safety margin) where pivoting is forbidden, the plan first includes a straight-line escape to a point where a
     * full pivot is allowed: this segment is checked against the physical obstacles without margin ([physical]), all
     * the rest with the margins.
     */
    /** Explicit refusal if a segment (excluding the front corridor and the escape) enters the base zone. */
    fun requireOutsideBaseZone(routes: TrajectoryPlanner, edges: List<SimEdge>) {
        val path = edges.filterNot { it.escape }
        path.firstOrNull { e -> routes.baseZoneViolation(listOf(e.a,e.b)) != null }?.let { e ->
            throw IllegalArgumentException(tr("Route refused: passes through the base safety zone (%.2f m; %.2f m) → (%.2f m; %.2f m)",
                "Trajet refusé : passage dans la zone de sécurité de la base (%.2f m ; %.2f m) → (%.2f m ; %.2f m)")
                .format(e.a.x,e.a.y,e.b.x,e.b.y))
        }
    }

    /**
     * [rolling]: sweep pattern ([Preview.rollingLinks]), a rolling curve from the robot's heading first ([rollingJoin]),
     * pivots in place only when none fits.
     */
    fun departure(routes: TrajectoryPlanner, physical: TrajectoryPlanner?, start: Point, heading: Double,
                  target: Point, targetHeading: Double?, rolling: Boolean = false): List<SimEdge> {
        fun transit(points: List<Point>) = points.zipWithNext().filter { (a,b) -> a.distance(b)>1e-8 }.map { (a,b) -> SimEdge(a,b,false) }
        if (rolling && targetHeading != null) rollingJoin(routes, start, heading, target, targetHeading)?.let { return transit(it) }
        // Joining a pass near the outline: aligned with it rather than nose first ([TrajectoryPlanner.alignedArrival]).
        val failure = try {
            val path = routes.alignedArrival(routes.directJoin(routes.between(start,target,heading,targetHeading),heading,targetHeading),heading,targetHeading)
            routes.requirePath(path,heading,targetHeading)
            return transit(path)
        } catch (e: IllegalArgumentException) { e }
        val escape = physical?.let { escapePoint(routes,it,start,heading) } ?: throw failure
        val direction = Math.toDegrees(atan2(escape.y-start.y,escape.x-start.x))
        val rest = routes.alignedArrival(routes.between(escape,target,direction,targetHeading),direction,targetHeading)
        routes.requirePath(rest,direction,targetHeading)
        return listOf(SimEdge(start,escape,false,escape=true)) + transit(rest)
    }

    /**
     * Sweep pattern: link from [start] on [heading] to [target] on [targetHeading] driven as a rolling curve
     * ([RollingLink]), safe for the chassis and outside the base zone, or null. 2026-12-06, user: in sweep mode a
     * pivot should be the last resort.
     */
    fun rollingJoin(routes: TrajectoryPlanner, start: Point, heading: Double, target: Point, targetHeading: Double): List<Point>? {
        if (!heading.isFinite() || !targetHeading.isFinite() || start.distance(target) < 0.02) return null
        return RollingLink.between(start, heading, target, targetHeading) { p -> routes.pathSafe(p, heading, targetHeading) && routes.baseZoneViolation(p) == null && routes.wallClear(p) }
    }

    /**
     * Distances along the first edge of a portion where a rolling join may meet it instead of its exact start (sweep
     * pattern): "approximate start locations would be perfectly fine rather than pivots" (user, 2026-12-06).
     */
    val ROLLING_ENTRY_OFFSETS_M = listOf(0.0, 0.3, 0.6, 1.0, 1.5)

    /**
     * Sweep pattern: rolling join from [start] on [heading] to the first edge of [portion], at its start or up to
     * [ROLLING_ENTRY_OFFSETS_M] along it; the link and the portion with its first edge shortened to the meeting point,
     * or null when no rolling join fits.
     */
    fun rollingEntry(routes: TrajectoryPlanner, start: Point, heading: Double, portion: List<SimEdge>): Pair<List<Point>, List<SimEdge>>? {
        val first = portion.firstOrNull() ?: return null
        val length = first.meters
        if (length < 1e-6) return null
        val h = Math.toDegrees(atan2(first.b.y-first.a.y,first.b.x-first.a.x))
        for (d in ROLLING_ENTRY_OFFSETS_M) {
            if (d > 0.0 && d > length - 0.1) break
            val p = if (d == 0.0) first.a else Point(first.a.x+(first.b.x-first.a.x)*d/length, first.a.y+(first.b.y-first.a.y)*d/length)
            val join = rollingJoin(routes, start, heading, p, h) ?: continue
            return join to (if (d == 0.0) portion else listOf(first.copy(a = p)) + portion.drop(1))
        }
        return null
    }

    /** Nearest escape point: full pivot allowed with the margins, straight line clear for the chassis with the
     * physical obstacles, full pivot physically possible at the start.
     * Robot too close to an edge to pivot in place (recorded outline = chassis side): first straight ahead along its
     * axis [heading], without pivot at the start, chassis checked during the translation. */
    fun escapePoint(routes: TrajectoryPlanner, physical: TrajectoryPlanner, start: Point, heading: Double? = null): Point? {
        if (heading != null && heading.isFinite()) {
            val rad = Math.toRadians(heading)
            for (distance in listOf(0.3,0.5,0.75,1.0,1.5,2.0)) {
                val p = Point(start.x+distance*cos(rad),start.y+distance*sin(rad))
                if (!routes.safe(p,p) || !routes.supportsPivot(p)) continue
                // The chassis may already overlap the edge: allowed if the translation only moves it away ([TrajectoryPlanner.leavesStraight]).
                if (!physical.leavesStraight(start,p,heading)) break
                return p
            }
        }
        // A full spin where it stands, or else (beside an edge, 2026-12-05 23:3x: robot 14 cm inside the tip of a zone
        // it had just recorded) only the turn towards the escape, which sweeps part of the circle.
        val spins = physical.supportsPivot(start)
        val known = heading != null && heading.isFinite()
        if (!spins && !known) return null
        for (distance in listOf(0.2,0.3,0.5,0.75,1.0,1.5,2.0)) for (step in 0 until 24) {
            val direction = step*15.0
            val rad = Math.toRadians(direction)
            val p = Point(start.x+distance*cos(rad),start.y+distance*sin(rad))
            if (!routes.safe(p,p) || !routes.supportsPivot(p)) continue
            // A centre closer to the edge than half a chassis fails the centre check whatever the move: the chassis
            // sweeps of the turn and of the translation decide alone.
            if (spins && !physical.safe(start,p)) continue
            // Without pivots the heading is known (returned above otherwise).
            if (!spins && heading != null && physical.motionCollision(RobotPose(start,heading),RobotPose(start,direction)) != null) continue
            if (physical.motionCollision(RobotPose(start,direction),RobotPose(p,direction)) != null) continue
            return p
        }
        return null
    }

    /**
     * Height passes: range [from, end) followed at the same height, and that height. An edge without height
     * (departure, transit, bypass) keeps [current]; without cutting, the whole route stays at [current].
     */
    fun heightRange(path: List<SimEdge>, from: Int, current: Int, cutting: Boolean): Pair<Int, Int> {
        require(from in path.indices)
        val height = if (cutting) path[from].heightMm ?: current else current
        var end = from + 1
        while (end < path.size && (!cutting || (path[end].heightMm ?: height) == height)) end++
        return end to height
    }

    /** Edges up to the end of the height range starting at [from] ([heightRange]): what one tracking follows. */
    fun heightSegment(path: List<SimEdge>, from: Int, current: Int, cutting: Boolean): List<SimEdge> =
        heightRange(path, from, current, cutting).first.let { end -> if (end == path.size) path else path.subList(0, end) }

    /** A return triggered at the end of a segment must not restart its blades. */
    fun resumeIndex(edges: List<SimEdge>, index: Int, position: Point, approach: Point): Int {
        require(index in edges.indices)
        val arrival = if (edges[index].b == approach) 0.05 else MapNavFollower.ARRIVAL_M
        return if (position.distance(edges[index].b) <= arrival) index + 1 else index
    }
    /** Return from [start] to the base approach, blades OFF; rolling joins first in the sweep pattern. */
    fun homeEdges(engine: MowingSimulation, routes: TrajectoryPlanner, start: Point, heading: Double, lanes: ReturnLaneHistory?): List<SimEdge> =
        returning(engine,routes,start,heading,lanes) { s,h,t,th ->
            ((if (engine.preview.rollingLinks && th != null) rollingJoin(routes,s,h,t,th) else null) ?: routes.between(s,t,h,th))
                .zipWithNext().filter { (a,b) -> a.distance(b)>1e-8 }.map { (a,b) -> SimEdge(a,b,false) } }

    fun edges(engine: MowingSimulation, start: Point, heading: Double, physical: TrajectoryPlanner? = null): List<SimEdge> =
        missionEdges(engine,start,heading,physical).edges

    /**
     * Departure link, mowing edges (all of them, or the remaining ones from [resume]) then return in front of the base.
     * The resume truncates the interrupted edge with an overlap ([MissionProgress.OVERLAP_M]).
     */
    fun missionEdges(engine: MowingSimulation, start: Point, heading: Double, physical: TrajectoryPlanner? = null,
                     resume: MissionResume? = null, lanes: ReturnLaneHistory? = null,
                     /** Ends after the last pass, in the field: the missed spots are picked up from there ([SpotPickup]). */
                     endInField: Boolean = false): MissionEdges {
        requireExecutable(engine.preview)
        require(start.x.isFinite() && start.y.isFinite() && heading.isFinite())
        fun transit(points: List<Point>) = points.zipWithNext().filter { (a,b) -> a.distance(b)>1e-8 }
            .map { (a,b) -> SimEdge(a,b,false) }
        fun headingOf(edge: SimEdge) = Math.toDegrees(atan2(edge.b.y-edge.a.y,edge.b.x-edge.a.x))
        val dockHeading=(engine.dockEntryHeading+180)%360
        // Reordered remainder ([SmartResume]): portions in their order, joined by blades-OFF links on the navigation.
        val reordered = resume?.takeUnless { it.linear }?.let { r -> spanRoute(engine, r) }
        val planned = reordered?.first ?: if (resume == null) engine.edges else MissionProgress.remaining(engine.edges,resume.edge,resume.point,resume.overlap)
        require(planned.any { it.cutting } || resume == null) { tr("No mowing left: use return to base", "Aucune tonte restante : utiliser le retour à la base") }
        require(planned.isNotEmpty()) { tr("Empty route", "Trajet vide") }
        val engineFrom = if (resume == null) 0 else reordered?.second?.firstOrNull { it >= 0 } ?: (engine.edges.size - planned.size)
        val rolling = engine.preview.rollingLinks
        // Sweep pattern: a rolling join meeting the first pass at or a little after its start, before any pivot.
        val rollingStart = if (rolling) rollingEntry(engine.routes,start,heading,planned) else null
        val mowing = rollingStart?.second ?: planned
        val leaving = rollingStart?.first?.let(::transit) ?: departure(engine.routes,physical,start,heading,mowing.first().a,headingOf(mowing.first()),rolling)
        // Seek weeds ([WeedSeek]) and a mowing whose missed spots may be picked up ([SpotPickup]): ends in the field, where
        // the next round or the way home is decided ([homeEdges]).
        val seek = WeedSeek.isSeek(engine.preview) || endInField
        val back = if (seek) emptyList() else homeEdges(engine,engine.routes,mowing.last().b,headingOf(mowing.last()),lanes)
        val rest = mowing + back
        // Link already validated (optional escape included); the rest with the margins, from the end of the link.
        val joined = leaving.filterNot { it.escape }
        val from = joined.firstOrNull()?.a ?: rest.first().a
        val fromHeading = leaving.lastOrNull { it.escape }?.let(::headingOf) ?: heading
        engine.routes.requirePath(listOf(from)+(joined+rest).map { it.b },fromHeading,if (seek) null else dockHeading)
        requireOutsideBaseZone(engine.routes, leaving + rest)
        val nav = physical ?: engine.routes
        return MissionEdges(TransitJogs.smooth(leaving + rest) { a, b -> nav.safe(a, b) }, leaving.size, leaving.size + mowing.size, engineFrom, reordered?.second)
    }

    /**
     * Edges of a reordered remainder ([MissionResume.spans]) and, for each one, its prepared edge (-1: link between two
     * portions, blades OFF, computed on the mission navigation like the departure and return links).
     */
    fun spanRoute(engine: MowingSimulation, resume: MissionResume): Pair<List<SimEdge>, List<Int>> {
        fun headingOf(edge: SimEdge) = Math.toDegrees(atan2(edge.b.y-edge.a.y,edge.b.x-edge.a.x))
        val edges = mutableListOf<SimEdge>(); val index = mutableListOf<Int>()
        resume.spans(engine.edges.size).forEachIndexed { k, span ->
            var piece = SmartResume.spanEdges(engine.edges, span, overlap = resume.overlap || k > 0)
            if (piece.isEmpty()) return@forEachIndexed
            edges.lastOrNull()?.let { last ->
                // Sweep pattern: the deferred portion joined by a rolling curve, meeting it a little after its start if
                // needed, before any pivot.
                val entry = if (engine.preview.rollingLinks) rollingEntry(engine.routes, last.b, headingOf(last), piece.map { it.second }) else null
                val link = entry?.first ?: engine.routes.between(last.b, piece.first().second.a, headingOf(last), headingOf(piece.first().second))
                if (entry != null) piece = listOf(piece.first().first to entry.second.first()) + piece.drop(1)
                link.zipWithNext().filter { (a,b) -> a.distance(b)>1e-8 }.forEach { (a,b) -> edges += SimEdge(a,b,false); index += -1 }
            }
            piece.forEach { (i, e) -> edges += e; index += i }
        }
        return edges to index
    }
}

/** Telemetry older than the GATT write never confirms a transition. */
/**
 * Start of a cutting range held still until the blades turn: rotation confirmed by telemetry, then [SPIN_UP_MS] more.
 * Before 1.28.3 the robot drove off as soon as the blades were commanded (rotation only checked within 5 s), and the
 * Yuka mini started its first metre with the blades still spinning up (2026-12-01).
 */
object BladeSpinUp {
    const val SPIN_UP_MS = 2000L
    /** Robot to keep still: [blades] commanded and not confirmed yet ([observedAt] null) or confirmed under [SPIN_UP_MS] ago. */
    fun holding(blades: Boolean, observedAt: Long?, now: Long): Boolean = blades && (observedAt == null || now - observedAt < SPIN_UP_MS)
}

class RouteBladeGate(val label: String, private val enabled: Boolean) {
    companion object {
        /** Transits/resumes reuse indices; the label identifies a single write. */
        fun unique(prefix: String, enabled: Boolean) = RouteBladeGate("${prefix}_${java.util.UUID.randomUUID()}",enabled)
    }
    private var writtenAt: Long? = null
    fun written(completedLabel: String, at: Long) {
        if (completedLabel == label) writtenAt = at
    }
    fun confirmed(deviceAt: Long, bladeBits: Int): Boolean =
        writtenAt?.let { deviceAt > it && bladeBits == if (enabled) 1 else 0 } == true
}

/**
 * Short sideways steps in a blades-off stretch (2026-12-20, in the front gate: 0.22 m at -77° then +81°): two pivots
 * of about 90° on every crossing, and a resume next to it turned round to drive back to it. The step is folded into
 * the edge before it, when that straight line stays on the navigable surface. Edge count and order are kept (the
 * indices of progress and resume stay valid); cutting edges are never touched.
 */
object TransitJogs {
    /** Longest step folded away. */
    const val MAX_M = 0.35
    /** A step turns this much at least, in then back out the other way. */
    const val MIN_TURN_DEG = 60.0
    /** The edge before is this long at least (the fold barely changes its direction). */
    const val MIN_BEFORE_M = 0.5

    private fun direction(e: SimEdge) = Math.toDegrees(atan2(e.b.y - e.a.y, e.b.x - e.a.x))
    private fun turn(a: SimEdge, b: SimEdge) = ((direction(b) - direction(a) + 540.0) % 360.0) - 180.0

    fun smooth(edges: List<SimEdge>, safe: (Point, Point) -> Boolean): List<SimEdge> {
        if (edges.size < 3) return edges
        val out = edges.toMutableList()
        for (i in 1 until out.size - 1) {
            val before = out[i - 1]; val step = out[i]; val after = out[i + 1]
            if (listOf(before, step, after).any { it.cutting || it.bladesOn || it.escape }) continue
            if (step.meters < 1e-6 || step.meters > MAX_M || before.meters < MIN_BEFORE_M || after.meters < 1e-6) continue
            val into = turn(before, step); val out2 = turn(step, after)
            if (kotlin.math.abs(into) < MIN_TURN_DEG || kotlin.math.abs(out2) < MIN_TURN_DEG || (into > 0) == (out2 > 0)) continue
            if (!safe(before.a, step.b)) continue
            val f = before.meters / (before.meters + step.meters)
            val mid = Point(before.a.x + (step.b.x - before.a.x) * f, before.a.y + (step.b.y - before.a.y) * f)
            out[i - 1] = before.copy(b = mid); out[i] = step.copy(a = mid)
        }
        return out
    }
}
