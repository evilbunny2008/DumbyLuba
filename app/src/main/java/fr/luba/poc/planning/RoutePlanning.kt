package fr.luba.poc.planning

import fr.luba.poc.difficulty.DifficultyUi
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.*
import fr.luba.poc.map.TurnStyle
import fr.luba.poc.obstacles.FollowObstacleGuard
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleDisc
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.simulation.MapBase
import fr.luba.poc.simulation.MissionAvoidance
import fr.luba.poc.simulation.MissionCheckpoint
import fr.luba.poc.simulation.MowingSimulation
import fr.luba.poc.simulation.ObstacleBypass
import fr.luba.poc.simulation.PointPlanner
import fr.luba.poc.simulation.SimConfig
import fr.luba.poc.simulation.SlideField
import fr.luba.poc.simulation.TrajectoryPlanner
import kotlin.math.cos
import kotlin.math.sin

data class CoveragePlan(val preview: Preview, val report: PlanningResult?)

/** Common entry point of local routes: preview, simulation, survey and BLE tracking.
 * Modes designate an objective; links always use TrajectoryPlanner.
 * The engine choice never constitutes an authorisation to run the robot.
 */
object RoutePlanning {
    /** Computation used in production and directly measurable by the benchmarks. */
    internal fun calculate(request: PlanningRequest,mode: CoverageMode = CoverageMode.LINES,
        checkpoint: () -> Unit = {}): PlanningResult = if(mode==CoverageMode.LINES)
        CoverageEngine.planAutomatic(request,checkpoint)
        else CoverageEngine.planPattern(request,mode,checkpoint)
    /** Single production policy: contiguous blocks and validated neighbouring links.
     * The whole coverage is still evaluated before the plan is published.
     */
    fun coverage(request: PlanningRequest, mode: CoverageMode = CoverageMode.LINES,
        checkpoint: () -> Unit = {}, progress: (Int,Int,String) -> Unit = { _,_,_ -> }): CoveragePlan {
        progress(0,1,tr("Computing passes and local links", "Calcul des passes et raccords locaux"))
        val request=withBorderStrategy(request)
        // Adjacent selected zones planned as one area ([ZoneMerge]); zone by zone if that plan is not validated.
        ZoneMerge.merge(request)?.let { merged ->
            val joined=runCatching { validated(merged.request,mode,checkpoint) }.getOrNull()
            if (joined!=null && !joined.preview.localOnly) {
                val restored=crossed(request,joined.copy(preview=ZoneMerge.restore(joined.preview,merged,request.zoneIds)))
                // Automatic direction: the zones also planned apart, each in its own direction, and kept that way when
                // the whole mission costs less (2026-12-12, user: long stretches rather than lots of turns; one
                // direction across joined zones of different shapes can mean many short passes).
                val apart=if (!mode.usesOrientation || request.config.orientation!=OrientationMode.AUTOMATIC) null
                    else try { validated(ZoneMerge.overlapped(request,ZoneMerge.seamOverlapM(request.robot)) ?: request,mode,checkpoint).takeIf { !it.preview.localOnly }?.let { crossed(request,it) } } catch (_: IllegalArgumentException) { null }
                progress(1,1,tr("Route computed", "Trajet calculé"))
                // Sweep: never apart when that leaves a strip between the areas, the passes across their join included
                // ([SeamPasses]); a sliver more does not cost each area its own direction.
                val strip=apart!=null && request.config.turnStyle==TurnStyle.SWEEP && runCatching {
                    SeamPasses.left(request,apart.preview).area>SeamPasses.left(request,restored.preview).area+ZoneMerge.SEAM_TOLERANCE_M2 }.getOrDefault(true)
                return if (apart!=null && !strip && CoverageEngine.cheaperApart(apart.report?.selected,joined.report?.selected,request.config)) apart else restored
            }
        }
        return crossed(request,validated(request,mode,checkpoint)).also { progress(1,1,tr("Route computed", "Trajet calculé")) }
    }

    /** [plan] with passes across the edges its areas share, in Sweep ([SeamPasses]); as it is if they cannot be added. */
    private fun crossed(request: PlanningRequest, plan: CoveragePlan): CoveragePlan = if (plan.preview.localOnly) plan else
        plan.copy(preview=try { SeamPasses.added(request,plan.preview) } catch (_: IllegalArgumentException) { plan.preview }
            catch (_: org.locationtech.jts.geom.TopologyException) { plan.preview })

    /** Plan of [request] (border strategy applied), published only if the whole mission is validated ([coverage]). */
    private fun validated(request: PlanningRequest, mode: CoverageMode, checkpoint: () -> Unit): CoveragePlan {
        val result=calculate(request,mode,checkpoint)
        val preview=requireNotNull(result.selected.preview) { result.selected.diagnostics.joinToString(" ; ") }
        // Only the production facade publishes a usable plan: the model must
        // have validated the whole mission. Research variants stay local.
        // The simulation preparation and the BLE controller still check the
        // segments, actual headings, fresh map, blades and battery reserve.
        // A plan short of the coverage asked is still published: what it leaves unmowed is reported, never a refusal.
        // 2026-12-14, user: a zone at a chosen angle was refused for its residual area; it should not refuse for that.
        // (Envelope and tool violations rank before coverage in [MissionEvaluator]: a partial plan has none.)
        val ready=(result.selected.valid || result.selected.status==PlanStatus.PARTIAL_COVERAGE) &&
            result.selected.metrics?.geometricViolations==0
        // Internal links already computed: the preparation revalidates them instead of searching again.
        // plannerLabel is persisted (MissionCheckpoint) and compared: kept untranslated.
        val mission=result.selected.mission
        val transits=mission.filter { !it.cutting }.map { it.path }
        val links=if(ready && transits.size==mission.count { it.cutting }+1 &&
            mission.filter { it.cutting }.map { it.path }==preview.cuttingPaths) transits.drop(1).dropLast(1) else null
        return CoveragePlan(preview.copy(localOnly=!ready,plannerLabel="Automatique",links=links),result)
    }

    /** Every border of the phone marked [type], even one no outline matches any more; none when the request brings its own. */
    private fun marked(request: PlanningRequest, type: BorderType): List<List<Point>> =
        if (request.borders==null) BorderTypeRepository.guardedLines(request.map,setOf(type)) else emptyList()

    /**
     * Border types of the request ([PlanningRequest.borders], or those annotated on the phone): DANGER portions kept
     * away from the links like the mission transits ([PlanningRequest.dangerLines]), and, for a recorded boundary,
     * outlines moved by the border strategy of each type ([BorderStrategy.effectiveMap]) for the passes and the border
     * laps, the transits keeping the recorded map ([PlanningRequest.navigationMap]).
     */
    internal fun withBorderStrategy(request: PlanningRequest): PlanningRequest {
        val portions=request.borders ?: BorderTypeRepository.portions(request.map)
        val danger=request.dangerLines ?: portions.filter { it.type==BorderType.DANGER && it.points.size>=2 }.map { it.points }
        val walls=request.wallLines ?: portions.filter { it.type==BorderType.WALL && it.points.size>=2 }.map { it.points }
        val shown=request.shownOutlines ?: PlacedOutlines.current
        // Along the walls of an area with placed points, [ShownInside] sets the margin from the line driven there.
        val strategy=portions.filterNot { it.type==BorderType.WALL && ShownInside.moves(request.config.outerOffsetM) && (shown[it.shapeId]?.size ?: 0)>=3 }
        val moved=if(request.config.boundary==BoundaryMeaning.RECORDED_TRACE)
            ShownInside.map(BorderStrategy.effectiveMap(request.map,strategy,request.config.outerOffsetM),
                shown,request.config.outerOffsetM,
                request.slides ?: SlideField.current,danger+marked(request,BorderType.DANGER),request.robot.halfWidthM,walls+marked(request,BorderType.WALL)) else request.map
        return request.copy(dangerLines=danger,wallLines=walls,borders=emptyList(),shownOutlines=emptyMap(),slides=SlideField(),map=moved,
            navigationMap=if(moved===request.map) request.navigationMap else request.navigationMap ?: request.map)
    }

    /** Scientific comparisons only, never called by the interface. */
    internal fun researchCoverage(request: PlanningRequest, mode: CoverageMode = CoverageMode.LINES,
        strategy: PlannerStrategy = PlannerStrategy.ADVANCED, checkpoint: () -> Unit = {},
        progress: (Int,Int,String) -> Unit = { _,_,_ -> }): CoveragePlan {
        val snapshot=request.snapshot()
        if(mode==CoverageMode.LINES && strategy!=PlannerStrategy.BASELINE) {
            val report=CoverageEngine.plan(snapshot,strategy,checkpoint)
            val preview=requireNotNull(report.selected.preview) { report.selected.diagnostics.joinToString(" ; ") }
            return CoveragePlan(preview.copy(plannerLabel=label(strategy)),report)
        }
        val config=snapshot.config
        val zones=snapshot.zoneIds.map { id -> requireNotNull(snapshot.map.shapes.singleOrNull {
            it.id==id && it.kind==ShapeKind.ZONE
        }) { tr("Missing zone: $id", "Zone absente : $id") } }
        val preview=MultiZonePlanner.plan(zones,
            snapshot.map.shapes.filter { it.excludes }.map { it.points },
            config.spacingM,config.marginM,mode,config.borders,config.borderPasses,config.noGoPasses,
            obstacles=snapshot.obstacles.map { ObstacleDisc(it.center.x,it.center.y,
                it.radiusM+snapshot.robot.turnClearanceM) },robot=snapshot.robot,
            recordedBoundary=config.boundary==BoundaryMeaning.RECORDED_TRACE,basePoint=snapshot.start,
            bordersFirst=config.bordersFirst,nearbyNoGo=config.nearbyNoGo,
            progress={ done,total,name -> checkpoint(); progress(done,total,name) },outerOffsetM=config.outerOffsetM,
            facingObstacleClearanceM=config.facingObstacleClearanceM,lawnCostTolerance=config.lawnCostTolerance)
        return CoveragePlan(preview.copy(plannerLabel=if(mode.isSurvey) "Relevé · ${mode.label}"
            else if(mode==CoverageMode.CHECKERBOARD) "Référence · damier" else label(PlannerStrategy.BASELINE)),null)
    }

    /** Planner label stored in [Preview.plannerLabel] (persisted): kept untranslated. */
    fun label(strategy: PlannerStrategy): String = when(strategy) {
        PlannerStrategy.BASELINE -> "Référence"
        PlannerStrategy.OPTIMIZED -> "Optimisé"
        PlannerStrategy.ADVANCED -> "Avancé"
        PlannerStrategy.EXPERIMENTAL_BCD -> "BCD"
        PlannerStrategy.EXPERIMENTAL_JOINT -> "Orientation et ordre"
        PlannerStrategy.EXPERIMENTAL_LNS -> "Recherche locale"
    }

    /** Move to a point; [offMap]: start or destination allowed beyond the mapped zones (supervised move only);
     * [base]/[charging]: exit from the station first ([fr.luba.poc.simulation.BaseDeparture]). */
    fun point(map: RobotMap,start: Point,target: Point,obstacles: List<LocalObstacle>,offMap: Boolean = false,
              base: MapBase? = null,charging: Boolean = false,accesses: List<List<Point>> = emptyList(),direct: Boolean = false) =
        TrajectoryPlanner.pointPlan(map,start,target,obstacles,offMap,base,charging,accesses,direct)

    /** Same navigation and same envelope validation for all local missions.
     * Reserves stay explicit: the supervised move keeps its 0.95 m margin,
     * surveys and mowing keep their existing reserves.
     */
    fun navigation(map: RobotMap,margin: Double,holes: List<List<Point>>,
        accesses: List<List<Point>> = emptyList(),base: MapBase? = null,
        robot: RobotEnvelope = RobotEnvelope.active,recordedBoundary: Boolean = false,
        limitCenter: Point? = null,limitRadius: Double? = null,curveSegments: Int = 8,
        avoidAreas: List<List<Point>> = emptyList(),dangerLines: List<List<Point>> = emptyList(),
        wallLines: List<List<Point>> = emptyList(),guardHoles: Map<List<Point>,List<Point>> = emptyMap()): TrajectoryPlanner {
        if(base!=null) {
            require(limitCenter==null && limitRadius==null && curveSegments==8)
            return TrajectoryPlanner.withDock(map,margin,holes,accesses,base.point,
                base.entryHeadingDegrees,base.approachDistanceM,robot,recordedBoundary,avoidAreas,dangerLines,wallLines,guardHoles)
        }
        return TrajectoryPlanner(map,margin,holes,accesses,robot,recordedBoundary,
            limitCenter,limitRadius,curveSegments,avoidAreas=avoidAreas,dangerLines=dangerLines,wallLines=wallLines,guardHoles=guardHoles)
    }

    /**
     * Station route (leave the base, come back): checked link between the base approach point and the robot, or
     * failing that a mapped zone. The wrapping simulation provides the departure and the return through the docking
     * corridor. A charging robot (or one inside the base safety zone) is not a valid end: the link to it would use
     * the docking corridor, then refused as a route; a zone is used as the reference instead.
     */
    fun station(routes: TrajectoryPlanner, map: RobotMap, base: MapBase, robot: Point, config: SimConfig): MowingSimulation {
        val axis=Math.toRadians(requireNotNull(base.entryHeadingDegrees) { tr("Unknown base axis: observe the robot while charging", "Axe de base inconnu : observer le robot en charge") })
        val approach=Point(base.point.x-cos(axis)*base.approachDistanceM,base.point.y-sin(axis)*base.approachDistanceM)
        val factory=org.locationtech.jts.geom.GeometryFactory()
        val candidates=listOf(robot)+map.shapes.filter { it.kind==ShapeKind.ZONE && it.points.size>=3 }.map { zone ->
            val poly=factory.createPolygon((zone.points+zone.points.first()).map { org.locationtech.jts.geom.Coordinate(it.x,it.y) }.toTypedArray())
            val p=poly.interiorPoint; Point(p.x,p.y)
        }
        val path=candidates.asSequence().filter { it.distance(approach)>0.2 && routes.safe(it,it) }.mapNotNull { candidate ->
            runCatching { routes.between(approach,candidate) }.getOrNull()
        }.firstOrNull() ?: error(tr("No safe access to the base: check its position and axis", "Aucun accès sûr à la base : vérifier sa position et son axe"))
        return MowingSimulation(routes,base.point,Preview(listOf(path),path.zipWithNext().sumOf { (a,b)->a.distance(b) },0,0),map,config)
    }

    /** Navigation of a mowing mission or station route: no-go zones and learnt obstacles
     * (exclusion radius) as holes, local accesses and oriented base. Shared by the map and
     * debug mowing so that simulation and actual execution prepare the same route.
     * Obstacles near the docking corridor: margin adjusted by [DockClearance] (pivot at the approach point).
     * DANGER boundary portions annotated on the phone ([BorderTypeRepository.dangerLines]) are kept away from the transits.
     */
    fun mission(map: RobotMap,obstacles: List<LocalObstacle>,accesses: List<List<Point>>,base: MapBase,
        recordedBoundary: Boolean = true,avoidAreas: List<List<Point>> = emptyList(),
        dangerLines: List<List<Point>> = BorderTypeRepository.dangerLines(map),
        wallLines: List<List<Point>> = BorderTypeRepository.wallLines(map)): TrajectoryPlanner {
        DockClearance.requireReachable(obstacles,base)
        fun disc(obstacle: LocalObstacle,radiusM: Double)=(0 until 64).map { i ->
            val a=i*Math.PI*2/64
            val radius=radiusM/cos(Math.PI/64)
            Point(obstacle.x+radius*cos(a),obstacle.y+radius*sin(a))
        }
        val fitted=DockClearance.fit(obstacles,base)
        val obstacleHoles=fitted.map { disc(it,it.exclusionRadiusM) }
        // Buffer: planned round in full, left to the tracking as room to drift ([FollowObstacleGuard.trackedRadiusM]).
        val guardHoles=fitted.zip(obstacleHoles).mapNotNull { (obstacle,hole) ->
            val tracked=FollowObstacleGuard.trackedRadiusM(obstacle.radiusM,obstacle.exclusionRadiusM)
            if(tracked<obstacle.exclusionRadiusM) hole to disc(obstacle,tracked) else null
        }.toMap()
        return navigation(map,RobotEnvelope.active.halfWidthM+0.05,
            map.shapes.filter { it.excludes }.map { it.points }+obstacleHoles,
            accesses,base=base,recordedBoundary=recordedBoundary,avoidAreas=avoidAreas,dangerLines=dangerLines,wallLines=wallLines,guardHoles=guardHoles)
    }

    /** Physical navigation for escapes and back-offs: no-go zones and learnt obstacles at their physical radius
     * (without safety margin), chassis margin. */
    /**
     * Re-preparation of an interrupted task ([checkpoint]) from its preview, on the current map, base, accesses and
     * obstacles: [mission] navigation with the presumed obstacles and avoided areas of the start
     * ([fr.luba.poc.simulation.MissionAvoidance.forResume]), saved continuous blade zones. Same plan as the start for
     * the map, the supervised tests (border, painted zone) and the surveys; the fingerprint checks it afterwards.
     * Base of the start if [base] is the same station ([fr.luba.poc.simulation.MissionCheckpoint.planningBase]): the
     * station observed when docking again no longer changes the resumed plan.
     */
    fun resume(checkpoint: MissionCheckpoint, map: RobotMap, base: MapBase, accesses: List<List<Point>>,
        registered: List<LocalObstacle>, difficulties: DifficultyUi, config: SimConfig,
        recordedBoundary: Boolean = true, progress: (String) -> Unit = {}): MowingSimulation {
        val avoidance = MissionAvoidance.forResume(checkpoint, difficulties, registered)
        val planningBase = checkpoint.planningBase(base)
        val routes = mission(map, avoidance.planningObstacles(registered), accesses, planningBase, recordedBoundary, avoidance.avoidAreas)
        return try {
            MowingSimulation(routes, planningBase.point, checkpoint.preview, map, config.copy(returnPercent = checkpoint.returnPercent.toDouble(),
                resumePercent = checkpoint.resumePercent.toDouble(), baseEntryHeadingDegrees = planningBase.entryHeadingDegrees,
                baseApproachMeters = planningBase.approachDistanceM), bladeZones = checkpoint.bladeZones, onPreparationProgress = progress)
        } catch (e: IllegalArgumentException) {
            // The resume replays the stripes planned at the start: an obstacle added or changed since then can cross them
            // (2026-11-29: clothes line pole saved after the interruption, "Route outside the safe surface").
            val changed = changedSince(registered, checkpoint.startedAt)
            if (changed.isEmpty()) throw IllegalArgumentException(stalePlan(checkpoint, e.message), e)
            throw IllegalArgumentException(tr("${changed.joinToString { it.label.ifBlank { it.kind.label.lowercase() } }}: obstacle added or changed since this mowing started, and its planned stripes cross it. Start a new mowing (its plan goes around the obstacle), or remove the obstacle to resume.",
                "${changed.joinToString { it.label.ifBlank { it.kind.label.lowercase() } }} : obstacle ajouté ou modifié depuis le début de cette tonte, et ses bandes prévues le traversent. Lancez une nouvelle tonte (son plan le contourne), ou supprimez l'obstacle pour reprendre."), e)
        }
    }

    /** Registered obstacles created or edited after [startedAt] (Unix ms): unknown to the plan of a mowing started then. */
    fun changedSince(registered: List<LocalObstacle>, startedAt: Long): List<LocalObstacle> =
        registered.filter { maxOf(it.createdAtMs, it.updatedAtMs) > startedAt }

    fun physical(map: RobotMap,obstacles: List<LocalObstacle>,recordedBoundary: Boolean = true): TrajectoryPlanner =
        navigation(map,RobotEnvelope.active.halfWidthM+0.05,
            map.shapes.filter { it.excludes }.map { it.points } +
                obstacles.map { ObstacleBypass.circle(Point(it.x,it.y),it.radiusM) },
            recordedBoundary=recordedBoundary)

    /**
     * [physical] for a straight back-off along [trail]: when the robot stands beyond the mapped zones, the corridor of the
     * trace it has just driven there is added ([fr.luba.poc.simulation.PointPlanner.trailCorridors]); otherwise unchanged.
     * Without it, the unlock under the collision lock (25) and the back-off after a contact were always refused off the map.
     */
    fun backOffPhysical(map: RobotMap,obstacles: List<LocalObstacle>,robot: Point,trail: List<Point>,recordedBoundary: Boolean = true): TrajectoryPlanner {
        val corridors = PointPlanner.trailCorridors(map,robot,trail)
        return physical(if(corridors.isEmpty()) map else map.copy(shapes=map.shapes+corridors),obstacles,recordedBoundary)
    }

    /** How far a chassis may stick out of its zones during an edge escape ([edgeTolerant]). */
    const val EDGE_ESCAPE_TOLERANCE_M = 0.3

    /**
     * [physical] with every zone grown by [toleranceM] (no-go zones and obstacles unchanged): the straight back-off of a
     * robot that slid or drifted over the edge of its zone ([fr.luba.poc.simulation.DriftRecovery.reverseEscape]), through
     * the strip it has just driven. 2026-12-07 08:55–08:58, area A at (14.5, 17.4): chassis over the edge, every
     * recovery refused ("chassis outside the zone along the whole trail", "Link unreachable") until the user moved it.
     */
    fun edgeTolerant(map: RobotMap,obstacles: List<LocalObstacle>,toleranceM: Double = EDGE_ESCAPE_TOLERANCE_M): TrajectoryPlanner {
        val factory = org.locationtech.jts.geom.GeometryFactory()
        fun grown(points: List<Point>): List<Point>? = runCatching {
            val ring = (points + points.first()).map { org.locationtech.jts.geom.Coordinate(it.x,it.y) }.toTypedArray()
            val area = factory.createPolygon(ring).let { if (it.isValid) it else it.buffer(0.0) }.buffer(toleranceM,4)
            (area as? org.locationtech.jts.geom.Polygon)?.exteriorRing?.coordinates?.dropLast(1)?.map { Point(it.x,it.y) }
        }.getOrNull()
        val shapes = map.shapes.map { shape ->
            if (shape.kind == ShapeKind.ZONE && shape.points.size >= 3) grown(shape.points)?.let { shape.copy(points=it) } ?: shape else shape }
        return physical(map.copy(shapes=shapes),obstacles)
    }

    /**
     * Start of the computation of a mowing, a survey or a debug mowing: as close as possible to where the robot is.
     * Base if the robot is charging, if its position is unknown or if it is inside the base safety zone (it leaves it
     * through the docking corridor). Robot stopped inside a reserve (border, no-go zone, obstacle): nearest free point
     * where it can pivot; the actual escape is recomputed at launch from its exact pose.
     */
    fun missionStart(routes: TrajectoryPlanner, robot: Point?, docked: Boolean, base: Point?): Point? {
        if(robot==null || !robot.x.isFinite() || !robot.y.isFinite() || docked) return base
        if(base!=null) routes.baseSafety?.let { (station,_,radius) -> if(robot.distance(station)<=radius+0.05) return base }
        return nearestUsable(routes,robot) ?: base ?: robot
    }

    /**
     * Nearest free point to [p] (2 m at most) where the robot can stand and pivot; null if none. Used for a robot
     * stopped inside a reserve and for the start point chosen or saved per zone.
     */
    fun nearestUsable(routes: TrajectoryPlanner, p: Point): Point? {
        if(!p.x.isFinite() || !p.y.isFinite()) return null
        fun usable(q: Point) = routes.safe(q,q) && routes.supportsPivot(q)
        if(usable(p)) return p
        for(distance in listOf(0.1,0.2,0.3,0.45,0.6,0.8,1.0,1.5,2.0)) {
            (0 until 36).map { step -> val a=Math.toRadians(step*10.0)
                Point(p.x+distance*cos(a),p.y+distance*sin(a)) }
                .firstOrNull(::usable)?.let { return it }
        }
        return null
    }

    /** Single assembly of passes and oriented links. The mission boundaries
     * (station or current position) are explicit; no optimisation on read.
     * A missing link invalidates the whole mission, without a fallback direct segment.
     */
    /**
     * Resume refused by a check on today's map (2026-12-06: "Chassis collision during the turn at segment 1", the same on
     * every try, after a map correction saved since the mowing started). User: suggested that wording — the way out (a
     * new mowing of the part left) instead of the check alone.
     */
    internal fun stalePlan(checkpoint: MissionCheckpoint, detail: String?): String {
        val from = (checkpoint.progress * 100).toInt().coerceIn(0, 99)
        return tr("The route planned when this mowing started no longer fits the current map${detail?.let { " ($it)" } ?: ""}, so resuming fails every time. " +
            "Start a new mowing of the same zones with \"Part of the route\" set to $from % to 100 %: it is planned again on the current map.",
            "Le trajet prévu au début de cette tonte ne passe plus sur la carte actuelle${detail?.let { " ($it)" } ?: ""}, la reprise échoue donc à chaque fois. " +
            "Lancez une nouvelle tonte des mêmes zones avec « Partie du trajet » de $from % à 100 % : elle est planifiée à nouveau sur la carte actuelle.")
    }

    fun assemble(paths: List<List<Point>>,
        between: (Point,Point,Double?,Double?) -> List<Point>?,
        start: Point? = null, startHeading: Double? = null,
        end: Point? = null, endHeading: Double? = null,
        progress: (Int,Int) -> Unit = { _,_ -> }): List<MissionLeg>? {
        if(paths.isEmpty() || paths.any { it.size<2 || length(it)<=1e-8 }) return null
        var position=start
        var incoming=startHeading
        val result=mutableListOf<MissionLeg>()
        paths.forEachIndexed { index,path ->
            progress(index+1,paths.size)
            val outgoing=path.zipWithNext().first { (a,b) -> a.distance(b)>1e-9 }.let { heading(it.first,it.second) }
            position?.let { result.add(MissionLeg(between(it,path.first(),incoming,outgoing) ?: return null,false)) }
            result.add(MissionLeg(path,true))
            position=path.last()
            incoming=path.zipWithNext().last { (a,b) -> a.distance(b)>1e-9 }.let { heading(it.first,it.second) }
        }
        // After the loop the robot stands at the end of the last path (paths checked non-empty above).
        end?.let { result.add(MissionLeg(between(paths.last().last(),it,incoming,endHeading) ?: return null,false)) }
        return result
    }
}
