package fr.luba.poc.mapsync

import fr.luba.poc.i18n.tr
import fr.luba.poc.map.AddedZone
import fr.luba.poc.map.MapCorrection
import fr.luba.poc.map.MapCorrections
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.map.ShapeOffset
import fr.luba.poc.map.ShapePatch
import fr.luba.poc.map.CorrectionTool
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleKind
import fr.luba.poc.vision.CameraCheck
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sync run against a simulated robot: order of the robot operations, element found after the reading, former element
 * deleted after the new one only, corrections removed, stop on the first failure with the recording abandoned.
 */
class MapSyncRunnerTest {
    private fun rect(x: Double, y: Double, w: Double, h: Double) = listOf(Point(x, y), Point(x + w, y), Point(x + w, y + h), Point(x, y + h))
    private val lawn = MapShape(101L, 0, rect(0.0, 0.0, 20.0, 12.0), "Lawn")
    // New zones overlap the lawn's edge and reach beyond it: the robot refuses one started inside its task area.
    private val bed = MapShape(201L, 1, rect(14.0, 4.0, 2.0, 2.0), "Bed")

    /** Robot that records what it is asked to and keeps a log of the operations. */
    private class FakeRobot(var map: RobotMap, var corrections: List<MapCorrection>) : MapSyncPort {
        val calls = mutableListOf<String>()
        var failTrace: String? = null
        var refuse: String? = null
        var recordedOutline: List<Point>? = null
        var nextId = 900L
        /** Elements the robot removes together with a deleted one (parent zone). */
        var dropWith: Map<Long, List<Long>> = emptyMap()
        private var recordingType: Int? = null
        var position = Point(10.0, 6.0)

        override fun refusal() = refuse
        override fun robotPosition() = position
        override suspend fun differences(): List<SyncItem> =
            MapSyncPlanner.differences(map, MapCorrections.apply(map, corrections), corrections, obstacles = obstacles, exact = exact)
        /** Zones whose edge was placed with the mower; [exactCalls]: what the runner said around each recording. */
        var exact: Set<Long> = emptySet()
        val exactCalls = mutableListOf<Boolean>()
        override fun recordExactly(on: Boolean) { exactCalls += on; if (exact.isNotEmpty()) calls += "exact:$on" }
        /** Local obstacles; [cameraStops] joins stopped by the camera, each saving [cameraSees]. */
        var obstacles: List<LocalObstacle> = emptyList()
        var cameraStops = 0
        var cameraSees: LocalObstacle? = null
        private var learnt = 0L
        override fun obstaclesLearnt(): Long = learnt
        override fun recreate(shape: MapShape) = MapSyncPlanner.recreate(shape)
        /** Moves to the start refused by the robot (-2804) before one goes through. */
        var turnRefusals = 0
        /** Moves to the start stopped by the camera's lost image before one goes through. */
        var blindMoves = 0
        /** Moves to the start where the robot does not translate before one goes through. */
        var stalledMoves = 0
        /** Moves to the start stopped by the camera on an object, answered with [objectAnswer] (null: never answered). */
        var objectMoves = 0
        var objectAnswer: CameraCheck.Answer? = null
        /** Objects known on the ground ([MapSyncPort.knownObjects]). */
        var objects: List<SeenObject> = emptyList()
        override fun knownObjects(): List<SeenObject> = objects
        /** Questions answered "go round" handed to the port; [placeable]: the object could be placed. */
        val avoided = mutableListOf<String>()
        var placeable = true
        override fun cameraAvoid(question: CameraCheck.Question): Boolean { avoided += question.label; return placeable }
        /** Moves to the start where the wheels turn without the robot moving (into a garden bed) before one goes through. */
        var wheelStalls = 0
        /** Moves to the start where the robot will not spin, before one goes through; first target of each move. */
        var blockedTurns = 0
        val driveTargets = mutableListOf<Point>()
        /** Link restarts asked; [relinkCures]: the robot obeys again after one. */
        var relinks = 0
        var relinkCures = false
        override suspend fun restartRobotLink(): String? { relinks++; refusedReads = false; if (relinkCures) { blockedTurns = 0; stalledMoves = 0 }; return null }
        /** Zone left out of the last move's planning. */
        var lastUnrecorded: Long? = null
        /** Outline the last move had to stay inside. */
        var lastWithin: List<Point>? = null
        /** Shape ids passed to [recordThroughPlants], in order (null: off). */
        val plantCalls = mutableListOf<Long?>()
        override fun recordThroughPlants(shapeId: Long?) { plantCalls += shapeId }
        override suspend fun driveTo(targets: List<Point>, unrecorded: Long?, within: List<Point>?): String? {
            lastUnrecorded = unrecorded; lastWithin = within
            driveTargets += targets.last()
            if (planRefusals > 0) { planRefusals--; calls += "drive"; return "Navigation refused: The section beyond the map passes too close to a no-go zone or an obstacle" }
            if (blockedTurns > 0) { blockedTurns--; calls += "drive"; return "Turn blocked: no rotation in 3 tries of 3 s spinning on the spot (edge 1)" }
            if (wheelStalls > 0) { wheelStalls--; calls += "drive"; return "Lift or blockage detected: Wheels commanded without progress: 0 cm traveled for 25 cm expected in 3.0 s — robot lifted or stuck" }
            if (stalledMoves > 0) { stalledMoves--; calls += "drive"; return "Presumed blockage: no translation for 3 s, bumper contact not confirmed" }
            if (blindMoves > 0) { blindMoves--; calls += "drive"; return "Gateway camera: no image for 2.7 s while driving, robot stopped" }
            if (objectMoves > 0) {
                // The camera sees an object on the way: the question is asked, the user answers a moment later.
                objectMoves--; calls += "drive"
                val q = CameraCheck.ask("suitcase", 54, position, null)
                objectAnswer?.let { a -> Thread { Thread.sleep(30); CameraCheck.answer(a, q.id) }.start() }
                return "Gateway camera: Suitcase ahead (54 %), robot stopped"
            }
            calls += "drive"
            if (turnRefusals > 0) { turnRefusals--; return "Robot error -2804 · The robot control is delayed due to poor Bluetooth connection" }
            position = arrive?.invoke(targets) ?: targets.first(); return null
        }
        /** Moves to the start refused by the planning, before any movement, before one is accepted. */
        var planRefusals = 0
        /** Where a move stops, from its targets (default: the first one, reached exactly). */
        var arrive: ((List<Point>) -> Point)? = null
        override fun firstDrivable(paths: List<List<Point>>): Int? = if (paths.isEmpty()) null else 0
        override suspend fun driveExact(path: List<Point>): String? {
            calls += "join"
            if (cameraStops > 0) { cameraStops--; cameraSees?.let { obstacles = listOf(it) }; learnt++; return "Gateway camera: Furniture ahead (46 %), robot stopped" }
            position = path.last(); return null
        }
        override suspend fun startRecording(kind: SyncKind): String? { calls += "start:${kind.type}"; recordingType = kind.type; lastTrace = emptyList(); return null }
        private var lastTrace: List<Point> = emptyList()
        override suspend fun driveTrace(trace: List<Point>, kind: SyncKind, progress: (Double) -> Unit): String? {
            calls += "trace"
            if (fullTrace.isEmpty()) fullTrace = trace
            if (instantStrays > 0) {
                // Refused as it starts again: the robot is still beside the outline, nothing driven.
                instantStrays--; return "Robot outside the navigable area (map limit or no-go zone)"
            }
            progress(0.5)
            failTrace?.let { return it }
            pauseOnTrace?.let { pause ->
                // The user pauses half-way: the robot stops on the outline, still recording.
                pauseOnTrace = null; pause(); val half = trace.take(trace.size / 2 + 1)
                lastTrace = lastTrace + half; position = half.last(); return "Sync paused"
            }
            if (strays > 0) {
                // Off the safe area half-way: the robot stops beside the outline, still recording.
                strays--; val half = trace.take(trace.size / 2 + 1)
                lastTrace = lastTrace + half; position = Point(half.last().x + 0.17, half.last().y)
                return "Robot footprint outside the safe area (map limit or no-go zone)"
            }
            if (lifts > 0) {
                // Brief lift half-way: the robot stops on the outline, still recording.
                lifts--; val half = trace.take(trace.size / 2 + 1)
                lastTrace = lastTrace + half; position = half.last(); return liftText
            }
            if (blindTraces > 0) {
                // Camera image lost half-way on: the robot stops on the outline, still recording.
                blindTraces--; val part = trace.take(trace.size / 2 + 1)
                lastTrace = lastTrace + part; position = part.last(); return "Gateway camera: no image for 4.0 s while driving, robot stopped"
            }
            if (stalls > 0) {
                // Link failure half-way: the robot stops on the outline, still recording.
                stalls--; links++; val half = trace.take(trace.size / 2 + 1)
                lastTrace = lastTrace + half; position = half.last(); return "GATT timeout"
            }
            lastTrace = lastTrace + trace
            position = trace.last()
            return null
        }
        /** Called once half-way through a trace drive (the user's pause), which then stops there. */
        var pauseOnTrace: (() -> Unit)? = null
        /** Trace drives stopped half-way beside the outline (safe area left); [backRefusal]: why backing along it fails. */
        var strays = 0
        var backRefusal: String? = null
        /** [instantStrays]: drives refused at once, robot still off; [backOvershootM]: later back-offs end that far behind their target. */
        var instantStrays = 0
        var backOvershootM = 0.0
        private var fullTrace: List<Point> = emptyList()
        private var backs = 0
        override suspend fun backTo(target: Point): String? {
            calls += "back"; backRefusal?.let { return it }
            position = if (backs++ > 0 && backOvershootM > 0) MapSyncPlanner.behind(fullTrace, along(fullTrace, target), backOvershootM)!!
                else Point(target.x, target.y + if (instantStrays > 0) 0.2 else 0.0)
            return null
        }
        private fun along(trace: List<Point>, p: Point): Double {
            var start = 0.0; var best = Double.MAX_VALUE; var at = 0.0
            for ((a, b) in trace.zipWithNext()) {
                val len = a.distance(b); val t = if (len < 1e-9) 0.0 else (((p.x - a.x) * (b.x - a.x) + (p.y - a.y) * (b.y - a.y)) / (len * len)).coerceIn(0.0, 1.0)
                val d = Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t).distance(p)
                if (d < best) { best = d; at = start + t * len }
                start += len
            }
            return at
        }
        /** Trace drives stopped half-way by a brief lift; [level]: the robot is back on its wheels afterwards. */
        var lifts = 0
        var liftText = "Lift reported by the robot: lift sensor triggered (-2801)"
        /** Trace drives stopped by a lost camera image half-way along the rest. */
        var blindTraces = 0
        var level = true
        override suspend fun awaitLevel(timeoutMs: Long, recording: Boolean): Boolean { calls += "wait-level:$recording"; return level }
        /** Trace drives stopped half-way by a link failure. */
        var stalls = 0
        var links = 0L
        var linkBack = true
        override fun linkFailures(): Long = links
        override suspend fun awaitRecordingLink(timeoutMs: Long): Boolean { calls += "wait-link"; return linkBack }
        /** What the firmware stores for a driven centre trace: outer side of the chassis (zone), inner side (no-go). */
        private fun stored(trace: List<Point>, kind: SyncKind): List<Point> {
            if (kind == SyncKind.PASSAGE) return trace
            val factory = org.locationtech.jts.geom.GeometryFactory()
            val ring = (if (trace.first() == trace.last()) trace else trace + trace.first()).map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }
            val half = fr.luba.poc.obstacles.RobotEnvelope.LUBA2.halfWidthM
            val area = factory.createPolygon(ring.toTypedArray()).buffer(if (kind == SyncKind.ZONE) half else -half)
            return (area as org.locationtech.jts.geom.Polygon).exteriorRing.coordinates.dropLast(1).map { Point(it.x, it.y) }
        }
        override suspend fun endRecording(kind: SyncKind): String? {
            calls += "end:${kind.type}"
            val outline = recordedOutline ?: stored(lastTrace, kind)
            val element = MapShape(nextId++, kind.type, outline)
            if (neverSaves) { if (stuckAfterEnd) leftOver = true } else if (saveNeeded) unsaved = element else if (readsBeforeShown > 0) late = element else map = map.copy(shapes = map.shapes + element)
            recordingType = null
            return null
        }
        override fun cancelRecording() { calls += "cancel"; recordingType = null }
        var leftOver = false
        override fun recordingLeftOver(): Boolean = leftOver.also { leftOver = false }
        /** Element kept by the robot only after the explicit save (firmware that needs it). */
        var saveNeeded = false
        /** The robot ends the recording without an error and saves nothing; [robotError]: an error it sent meanwhile. */
        var neverSaves = false
        /** With [neverSaves]: the robot stays in its recording state after the end ([recordingLeftOver]). */
        var stuckAfterEnd = false
        var robotError: String? = null
        override fun robotErrorSince(sinceMs: Long): String? = robotError
        private var unsaved: MapShape? = null
        override suspend fun saveRecording(): String? { calls += "save-map"; unsaved?.let { map = map.copy(shapes = map.shapes + it) }; unsaved = null; return null }
        override suspend fun deleteElement(kind: SyncKind, hash: Long): String? {
            calls += "delete:$hash"
            val gone = setOf(hash) + dropWith[hash].orEmpty()
            map = map.copy(shapes = map.shapes.filter { it.id !in gone })
            return null
        }
        /** Map reads refused until the gateway's robot link is reopened. */
        var refusedReads = false
        override suspend fun readMap(): RobotMap? {
            calls += "read"
            late?.let { element -> if (--readsBeforeShown <= 0) { map = map.copy(shapes = map.shapes + element); late = null } }
            return if (refusedReads) null else map
        }
        /** Reads of the map after the end of a recording before the robot shows the element ([late]). */
        var readsBeforeShown = 0
        private var late: MapShape? = null
        override fun corrections() = corrections
        override fun saveCorrections(corrections: List<MapCorrection>): Boolean { calls += "save:${corrections.size}"; this.corrections = corrections; return true }
        override fun stopMotion(reason: String) { calls += "stop" }
        /** Outlines kept on the phone ([MapSyncPort.keepOutline]): hash, points, replaced. */
        val keptOutlines = mutableListOf<Triple<Long, List<Point>, Collection<Long>>>()
        override fun keepOutline(hash: Long, points: List<Point>, replaced: Collection<Long>) { keptOutlines += Triple(hash, points, replaced) }
        /** Alerts of a sync that gave up ([MapSyncPort.failed]). */
        val alerts = mutableListOf<String>()
        override fun failed(reason: String) { alerts += reason }
        val logged = mutableListOf<String>()
        override fun log(kind: String, text: String, fields: Map<String, Any?>) { logged += kind }
    }

    private fun runToEnd(robot: FakeRobot, keys: Set<String>? = null): MapSyncRun = runBlocking {
        val runner = MapSyncRunner(robot, this, turnRetryWaitMs = 10, cameraRetryWaitMs = 10, mapReadWaitMs = 10, savePollMs = 1)
        val chosen = keys ?: robot.differences().map { it.key }.toSet()
        runner.start(chosen)
        withTimeout(5000) { while (runner.state.value.running) delay(5) }
        runner.state.value
    }

    /**
     * 2026-12-17: the outline ran 10 cm from wheelie bins the camera had seen; the robot glanced off them and the recording
     * was abandoned. A known object beside an outline stops the sync before anything is driven; started again, it goes.
     */
    @Test fun aKnownObjectBesideAnOutlineIsReportedOnceBeforeAnyDrive() = runBlocking {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        val edge = robot.differences().single().trace.let { Point((it[0].x + it[1].x) / 2, (it[0].y + it[1].y) / 2) }
        robot.objects = listOf(SeenObject("photo-1", "suitcase seen by the camera", Point(edge.x, edge.y), 0.3),
            SeenObject("photo-2", "far away", Point(edge.x + 40.0, edge.y), 0.3))
        val runner = MapSyncRunner(robot, this, turnRetryWaitMs = 10, cameraRetryWaitMs = 10, mapReadWaitMs = 10, savePollMs = 1)
        val keys = robot.differences().map { it.key }.toSet()
        runner.start(keys)
        withTimeout(5000) { while (runner.state.value.running) delay(5) }
        val first = runner.state.value
        assertEquals(SyncPhase.FAILED, first.phase)
        assertTrue(first.message, first.message.contains("suitcase") && !first.message.contains("far away"))
        assertFalse(robot.calls.any { it == "trace" || it.startsWith("start:") || it.startsWith("delete") })
        runner.start(keys)
        withTimeout(5000) { while (runner.state.value.running) delay(5) }
        assertEquals(runner.state.value.message, SyncPhase.DONE, runner.state.value.phase)
    }

    @Test fun aMissingZoneIsDrivenRecordedCheckedAndLeavesThePhone() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        val run = runToEnd(robot)
        assertEquals(SyncPhase.DONE, run.phase)
        assertEquals(ItemStatus.DONE, run.items.single().status)
        assertEquals(listOf("read", "drive", "join", "start:0", "trace", "end:0", "read", "save:0"), robot.calls)
        assertTrue(robot.map.shapes.any { it.id == 900L && it.type == 0 })
        assertTrue(robot.corrections.isEmpty())
    }

    /** 2026-12-18: Retry on the sync screen starts again the elements a failed sync left out of the robot. */
    @Test fun retryAfterAFailureStartsTheElementsNotYetInTheRobot() = runBlocking {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { failTrace = "Bumper" }
        val runner = MapSyncRunner(robot, this, turnRetryWaitMs = 10, cameraRetryWaitMs = 10, mapReadWaitMs = 10, savePollMs = 1)
        assertTrue(runner.retryKeys().isEmpty())
        val keys = robot.differences().map { it.key }.toSet()
        runner.start(keys)
        withTimeout(5000) { while (runner.state.value.running) delay(5) }
        assertEquals(SyncPhase.FAILED, runner.state.value.phase)
        // Each element with its phone shape (2026-12-20): a replaced zone deleted first comes back under another key.
        assertEquals(keys, runner.retryKeys().filterNot { it.startsWith("shape:") }.toSet())
        robot.failTrace = null
        assertTrue(runner.retry())
        withTimeout(5000) { while (runner.state.value.running) delay(5) }
        assertEquals(runner.state.value.message, SyncPhase.DONE, runner.state.value.phase)
        assertTrue(runner.retryKeys().isEmpty())
        assertFalse(runner.retry())
    }

    /**
     * 2026-12-25: a zone deleted first whose recording then failed is kept on the phone under a new id; the retry must
     * bring that kept zone, not only the old key (the passage ending in it was tried alone and refused).
     */
    @Test fun retryAfterADeleteFirstFailureRecordsTheKeptZone() = runBlocking {
        val shrunk = ShapeOffset(4, 0L, "Lawn -0.5 m", 101L, MapCorrections.fingerprint(lawn), -0.5)
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(shrunk)).apply { failTrace = "Bumper" }
        val runner = MapSyncRunner(robot, this, turnRetryWaitMs = 10, cameraRetryWaitMs = 10, mapReadWaitMs = 10, savePollMs = 1)
        runner.start(robot.differences().map { it.key }.toSet())
        withTimeout(5000) { while (runner.state.value.running) delay(5) }
        assertEquals(SyncPhase.FAILED, runner.state.value.phase)
        assertFalse("old zone deleted", robot.map.shapes.any { it.id == 101L })
        val kept = robot.corrections.filterIsInstance<AddedZone>().single()
        assertTrue(runner.retryKeys().toString(), "shape:${kept.shapeId}" in runner.retryKeys())
        robot.failTrace = null
        assertTrue(runner.retry())
        withTimeout(5000) { while (runner.state.value.running) delay(5) }
        assertEquals(runner.state.value.message, SyncPhase.DONE, runner.state.value.phase)
        assertTrue(robot.map.shapes.any { it.id == 900L })
    }

    /** 2026-12-05: Pause stops the robot mid-outline with the recording kept; Resume drives the rest, recorded once. */
    @Test fun aPausedOutlineResumesFromWhereTheRobotStopped() = runBlocking {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        val runner = MapSyncRunner(robot, this, turnRetryWaitMs = 10, savePollMs = 1)
        robot.pauseOnTrace = { runner.pause() }
        runner.start(robot.differences().map { it.key }.toSet())
        withTimeout(5000) { while (!runner.state.value.paused) delay(5) }
        assertTrue(runner.state.value.running)
        assertEquals(SyncPhase.RECORDING, runner.state.value.phase)
        delay(50)
        // Still waiting: no other drive while paused, the recording not cancelled.
        assertEquals(1, robot.calls.count { it == "trace" })
        assertFalse(robot.calls.contains("cancel"))
        runner.resume()
        withTimeout(5000) { while (runner.state.value.running) delay(5) }
        assertEquals(runner.state.value.message, SyncPhase.DONE, runner.state.value.phase)
        assertEquals(2, robot.calls.count { it == "trace" })
        assertEquals(1, robot.calls.count { it.startsWith("start:") })
    }

    /** 2026-12-05 14:41: a move stopped by the camera's lost image is tried again after a wait, 3 times at most. */
    @Test fun aLostCameraImageIsWaitedOutAndTriedAgain() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { blindMoves = 3 }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(4, robot.calls.count { it == "drive" })
        val blind = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { blindMoves = 4 }
        val failed = runToEnd(blind)
        assertEquals(SyncPhase.FAILED, failed.phase)
        assertTrue(failed.message, failed.message.contains("no image"))
    }

    /** 2026-12-17: the robot showed the new zone 13-19 s after the end; read from the list alone, the sync failed at 3 s. */
    @Test fun aRecordedElementShownLateIsWaitedFor() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { readsBeforeShown = 6 }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertFalse(robot.calls.contains("save-map"))
        assertTrue(robot.logged.contains("map_sync_saved_late"))
    }

    /** 2026-12-17: bins beside the way to the start stopped the camera; the sync gave up as the question was posted. */
    @Test fun aCameraStopOnTheWayToTheStartWaitsForTheAnswer() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        CameraCheck.reset()
        val round = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { objectMoves = 1; objectAnswer = CameraCheck.Answer.AVOID }
        assertEquals(SyncPhase.DONE, runToEnd(round).phase)
        assertEquals(listOf("suitcase"), round.avoided)
        assertEquals(2, round.calls.count { it == "drive" })
        CameraCheck.reset()
        val ignore = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { objectMoves = 1; objectAnswer = CameraCheck.Answer.IGNORE }
        assertEquals(SyncPhase.DONE, runToEnd(ignore).phase)
        assertTrue(ignore.avoided.isEmpty())
        // Gone round, but the object could not be placed: the stop ends the sync as before.
        CameraCheck.reset()
        val lost = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { objectMoves = 1; objectAnswer = CameraCheck.Answer.AVOID; placeable = false }
        val failed = runToEnd(lost)
        assertEquals(SyncPhase.FAILED, failed.phase)
        assertTrue(failed.message, failed.message.contains("Suitcase"))
        CameraCheck.reset()
    }

    /** 2026-12-08: off the safe area mid-outline: backed along the outline, still recording, then driven on; 3 times at most. */
    @Test fun anOutlineLeavingTheSafeAreaBacksAlongItAndCarriesOn() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { strays = 1 }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(listOf("trace", "back", "trace"), robot.calls.filter { it == "trace" || it == "back" })
        assertEquals(1, robot.calls.count { it.startsWith("start:") })
        assertFalse(robot.calls.contains("cancel"))
        val refused = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { strays = 1; backRefusal = "Back-off blocked for 3 s" }
        val failed = runToEnd(refused)
        assertEquals(SyncPhase.FAILED, failed.phase)
        assertTrue(failed.message, failed.message.contains("Back-off blocked"))
        // Strays metres apart: each one recovered gets every try again (2026-12-17).
        val again = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { strays = 4 }
        assertEquals(SyncPhase.DONE, runToEnd(again).phase)
        assertEquals(4, again.calls.count { it == "back" })
        // Off again at the same spot each time: 3 back-offs at most.
        val stuck = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { strays = 1; instantStrays = 5 }
        assertEquals(SyncPhase.FAILED, runToEnd(stuck).phase)
        assertEquals(3, stuck.calls.count { it == "back" })
    }

    /**
     * 2026-12-17: off the safe area at a corner, backed off but still 20 cm off, so the resumed drive was refused at once;
     * the second back-off ended 0.6 m behind the first one's resume point. Found on the whole outline, it carries on.
     */
    @Test fun aSecondBackOffEndingBehindTheFirstResumePointCarriesOn() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { strays = 1; instantStrays = 1; backOvershootM = 0.6 }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(listOf("trace", "back", "trace", "back", "trace"), robot.calls.filter { it == "trace" || it == "back" })
        assertFalse(robot.calls.contains("cancel"))
    }

    /** 2026-12-08: a brief lift (-2801) mid-outline is waited out and the rest driven, recorded once; still lifted: failed. */
    @Test fun aBriefLiftMidOutlineIsWaitedOutAndResumed() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { lifts = 1 }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(2, robot.calls.count { it == "trace" })
        assertEquals(1, robot.calls.count { it.startsWith("start:") })
        assertTrue(robot.calls.contains("wait-level:true"))
        assertFalse(robot.calls.contains("cancel"))
        assertTrue("a stop tried again raises no alert", robot.alerts.isEmpty())
        val stuck = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { lifts = 1; level = false }
        val failed = runToEnd(stuck)
        assertEquals(SyncPhase.FAILED, failed.phase)
        assertTrue(failed.message, failed.message.contains("-2801"))
        assertEquals("one alert when the sync gives up", 1, stuck.alerts.size)
        // 2026-12-08: the drive stopped on the bare robot error, without the lift wording.
        val bare = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { lifts = 1; liftText = "Robot error -2801" }
        assertEquals(SyncPhase.DONE, runToEnd(bare).phase)
        val again = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { lifts = 4 }
        assertEquals(SyncPhase.FAILED, runToEnd(again).phase)
        assertEquals(4, again.calls.count { it == "trace" })
    }

    /** 2026-12-08: moves refused by the planning cost nothing: up to 8 other starts, each 1.5 m from those tried. */
    @Test fun startsRefusedByThePlanningAreMovedAlongTheOutline() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { planRefusals = 5 }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(6, robot.calls.count { it == "drive" })
        val starts = robot.driveTargets.take(6)
        assertTrue("$starts", starts.indices.all { i -> (0 until i).all { j -> starts[i].distance(starts[j]) >= 1.4 } })
        val stubborn = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { planRefusals = 50 }
        assertEquals(SyncPhase.FAILED, runToEnd(stubborn).phase)
        assertEquals(9, stubborn.calls.count { it == "drive" })
    }

    /** 2026-12-08: map reads refused after a robot restart, until the gateway's robot link was reopened. */
    @Test fun aRefusedMapReadReopensTheGatewayLinkAndReadsAgain() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { refusedReads = true }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(1, robot.relinks)
    }

    /** 2026-12-08: the camera image came back and the robot drove on: a later loss starts the count again. */
    @Test fun theCameraRetryCountStartsAgainOnceTheRobotDroveOn() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { blindTraces = 5 }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(6, robot.calls.count { it == "trace" })
    }

    /** 2026-12-05: a turn on the spot the robot refuses (-2804) is tried again, twice at most. */
    @Test fun aRefusedTurnOnTheWayToTheStartIsTriedAgain() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { turnRefusals = 2 }
        val run = runToEnd(robot)
        assertEquals(SyncPhase.DONE, run.phase)
        assertEquals(3, robot.calls.count { it == "drive" })
        // Still refused after the retries: the gateway's robot link restarted, the same start tried again (1.34.24).
        val stubborn = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { turnRefusals = 3 }
        assertEquals(SyncPhase.DONE, runToEnd(stubborn).phase)
        assertEquals(4, stubborn.calls.count { it == "drive" })
        assertEquals(1, stubborn.relinks)
        // First start twice (before and after the link restart), then two other starts: three tries each.
        val never = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { turnRefusals = 12 }
        assertEquals(SyncPhase.FAILED, runToEnd(never).phase)
        assertEquals(12, never.calls.count { it == "drive" })
    }

    /** 2026-12-05 16:15: the robot did not move for 3 s on the way to "Area C": stopped and asked again, twice at most. */
    @Test fun aRobotThatDoesNotMoveOnTheWayToTheStartIsAskedAgain() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { stalledMoves = 2 }
        assertEquals(SyncPhase.DONE, runToEnd(robot).phase)
        assertEquals(3, robot.calls.count { it == "drive" })
        // 2026-12-05 17:02: the zone being created is not in the robot yet, its own outline left out of the approach.
        assertEquals(-1_000_001L, robot.lastUnrecorded)
        val stuck = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { stalledMoves = 12 }
        assertEquals(SyncPhase.FAILED, runToEnd(stuck).phase)
        assertEquals(12, stuck.calls.count { it == "drive" })
        assertEquals(2, stuck.logged.count { it == "map_sync_other_start" })
    }

    /** 2026-12-05 17:24: the robot would not spin to face the start; another start on the outline is tried, twice at most. */
    @Test fun aStartTheRobotWillNotTurnToIsMovedAlongTheOutline() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        // Blocked at the first start before and after the link restart, then at the second: the third start goes.
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { blockedTurns = 3 }
        assertEquals(SyncPhase.DONE, runToEnd(robot).phase)
        assertEquals(2, robot.logged.count { it == "map_sync_other_start" })
        val starts = robot.driveTargets.distinct()
        assertEquals(3, starts.size)
        assertTrue(starts.zipWithNext().all { (a, b) -> a.distance(b) >= MapSyncPlanner.OTHER_START_M })
        val stuck = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { blockedTurns = 4 }
        assertEquals(SyncPhase.FAILED, runToEnd(stuck).phase)
        assertEquals(4, stuck.calls.count { it == "drive" })
    }

    /** 2026-12-05 18:24: the robot ignored every gateway drive; restarting the gateway's link to it is tried once first. */
    @Test fun aRobotIgnoringDrivesGetsItsGatewayLinkRestartedOnceThenTheSameStart() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { stalledMoves = 99; relinkCures = true }
        assertEquals(SyncPhase.DONE, runToEnd(robot).phase)
        assertEquals(1, robot.relinks)
        assertEquals(0, robot.logged.count { it == "map_sync_other_start" })
        assertEquals(1, robot.driveTargets.distinct().size)
        // Not cured: one restart only, then the other starts as before.
        val deaf = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { blockedTurns = 99 }
        assertEquals(SyncPhase.FAILED, runToEnd(deaf).phase)
        assertEquals(1, deaf.relinks)
        assertEquals(2, deaf.logged.count { it == "map_sync_other_start" })
    }

    /** 2026-12-05 18:35: the robot inside the zone being synced stays inside it on the way to the start. */
    @Test fun aRobotInsideTheZoneBeingSyncedDrivesToTheStartInsideIt() {
        val outline = rect(18.0, 2.0, 8.0, 6.0)
        val zone = AddedZone(1, 0L, "DL zone", "Shed", outline)
        val inside = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { position = Point(22.0, 5.0) }
        assertEquals(SyncPhase.DONE, runToEnd(inside).phase)
        assertTrue(inside.lastWithin!!.all { p -> outline.any { it.distance(p) < 1e-9 } })
        val outside = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        assertEquals(SyncPhase.DONE, runToEnd(outside).phase)
        assertEquals(null, outside.lastWithin)
    }

    /** 2026-12-05, user: plants weeping onto a zone's edge; the camera is told which zone is recorded, then off again. */
    @Test fun theZoneBeingRecordedIsToldToTheCameraThenCleared() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        assertEquals(SyncPhase.DONE, runToEnd(robot).phase)
        assertEquals(2, robot.plantCalls.size)
        assertTrue(robot.plantCalls.first() != null)
        assertEquals(null, robot.plantCalls.last())
    }

    /** 2026-12-08: single-point "passages" removed with the former zone crashed the sync ("List is empty") once recreated. */
    @Test fun aLostElementTheRobotCannotRecordIsNotRecreated() {
        val grown = ShapeOffset(4, 0L, "Lawn +1 m", 101L, MapCorrections.fingerprint(lawn), 1.0)
        val dot = MapShape(301L, 2, listOf(Point(5.0, 5.0)), "")
        val robot = FakeRobot(RobotMap(listOf(lawn, bed, dot), true, "BLE"), listOf(grown))
        robot.dropWith = mapOf(101L to listOf(201L, 301L))
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(listOf(ItemStatus.DONE, ItemStatus.DONE), run.items.map { it.status })
        assertFalse(run.items.any { it.item.key == "recreate:301" })
    }

    @Test fun aCorrectedZoneIsRecordedFirstThenTheFormerOneIsDeleted() {
        // Grown by 1 m: its outline passes outside the old zone, where the recording starts (never inside it, -1122).
        val grown = ShapeOffset(4, 0L, "Lawn +1 m", 101L, MapCorrections.fingerprint(lawn), 1.0)
        val robot = FakeRobot(RobotMap(listOf(lawn, bed), true, "BLE"), listOf(grown))
        // The firmware also removes the no-go zone of the deleted zone: it is recorded again from its former outline.
        robot.dropWith = mapOf(101L to listOf(201L))
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        val calls = robot.calls
        assertTrue(calls.indexOf("end:0") < calls.indexOf("delete:101"))
        assertTrue(calls.contains("start:1"))
        assertEquals(listOf(ItemStatus.DONE, ItemStatus.DONE), run.items.map { it.status })
        assertTrue(run.items.last().item.recreated)
        assertFalse(robot.map.shapes.any { it.id == 101L })
        assertTrue(robot.map.shapes.any { it.type == 1 })
        assertTrue(robot.corrections.isEmpty())
    }

    /** 2026-12-08: a mower-placed edge is recorded with the saved obstacles left out, and only while it is recorded. */
    @Test fun aMowerPlacedEdgeIsRecordedWithoutTheSavedObstacles() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        robot.exact = setOf(runBlocking { robot.differences() }.single().shapeId!!)
        assertEquals(SyncPhase.DONE, runToEnd(robot).phase)
        val calls = robot.calls
        assertTrue(calls.indexOf("exact:true") < calls.indexOf("trace"))
        assertTrue(calls.indexOf("trace") < calls.lastIndexOf("exact:false"))
        // Join onto the edge, then its recording (1.42.3): both without the saved obstacles.
        assertEquals(listOf(true, false, true, false), robot.exactCalls)
        val plain = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        assertEquals(SyncPhase.DONE, runToEnd(plain).phase)
        assertFalse(plain.exactCalls.any { it })
    }

    /**
     * 2026-12-08: driven to the start of a mower-placed edge and stopped 11 cm short of it, the robot turned round to a
     * join 0.6 m behind and back again. Recorded from where it stopped instead; still joined when stopped further away.
     */
    @Test fun aRobotStoppedJustShortOfTheStartRecordsFromThere() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { arrive = { t -> Point(t.last().x - 0.08, t.last().y - 0.075) } }
        robot.exact = setOf(runBlocking { robot.differences() }.single().shapeId!!)
        assertEquals(SyncPhase.DONE, runToEnd(robot).phase)
        assertFalse(robot.calls.toString(), robot.calls.contains("join"))
        val far = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { arrive = { t -> Point(t.last().x - 0.3, t.last().y - 0.3) } }
        far.exact = setOf(runBlocking { far.differences() }.single().shapeId!!)
        assertEquals(SyncPhase.DONE, runToEnd(far).phase)
        assertTrue(far.calls.toString(), far.calls.contains("join"))
    }

    /**
     * 2026-12-08: the only start outside the robot's copy of a corrected zone lay past a garden bed, and the mower stalled
     * in the bed. The copy is deleted first and the recording started on the outline near the robot.
     */
    @Test fun aStartOutsideTheFormerZoneThatCannotBeReachedDeletesItFirst() {
        val grown = ShapeOffset(4, 0L, "Lawn +1 m", 101L, MapCorrections.fingerprint(lawn), 1.0)
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(grown)).apply { wheelStalls = 1 }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(1, robot.logged.count { it == "map_sync_start_unreachable" })
        val calls = robot.calls
        assertEquals(1, calls.count { it == "delete:101" })
        assertTrue(calls.indexOf("delete:101") < calls.indexOf("start:0"))
        assertFalse(robot.map.shapes.any { it.id == 101L })
        assertTrue(robot.corrections.isEmpty())
        // Any other failure deletes nothing.
        val other = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(grown)).apply { blindMoves = 10 }
        assertEquals(SyncPhase.FAILED, runToEnd(other).phase)
        assertFalse(other.calls.any { it.startsWith("delete") })
    }

    /**
     * 2026-12-02 16:44: a zone made smaller has its whole new outline inside the old one, where the robot refuses to start
     * recording (-1122). The old zone is deleted first, its corrected outline kept on the phone until it is recorded.
     */
    @Test fun aZoneMadeSmallerIsDeletedFirstAndKeptOnThePhoneUntilRecorded() {
        val shrunk = ShapeOffset(4, 0L, "Lawn -0.5 m", 101L, MapCorrections.fingerprint(lawn), -0.5)
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(shrunk))
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        val calls = robot.calls
        assertEquals(listOf("read", "save:1", "delete:101", "read"), calls.take(4))
        assertTrue(calls.indexOf("delete:101") < calls.indexOf("start:0"))
        assertEquals(1, calls.count { it == "delete:101" })
        assertFalse(robot.map.shapes.any { it.id == 101L })
        assertTrue(robot.map.shapes.any { it.id == 900L })
        assertTrue(robot.corrections.isEmpty())
    }

    /**
     * 2026-12-08, user: rather the zone deleted first than a drive right across it. Made smaller except for a bump at its
     * far corner: the only start outside the old zone lies 19 m from the robot, 1 m from the nearest start. The zone is
     * deleted first and the outline started near the robot; with the robot next to the bump, started there, nothing deleted.
     * 2026-12-25: the bump made larger (a new part under 5 m² outside the old zone now deletes it first anyway).
     */
    @Test fun aFarStartOutsideTheFormerZoneDeletesItFirst() {
        val patch = ShapePatch(5, 0L, "Lawn edited", 101L, MapCorrections.fingerprint(lawn),
            add = "POLYGON ((19 7, 23 7, 23 12, 19 12, 19 7))", cut = "POLYGON ((-1 -1, 1 -1, 1 13, -1 13, -1 -1))", tool = CorrectionTool.POINTS)
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(patch)).apply { position = Point(2.0, 6.0) }
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertTrue(robot.calls.toString(), robot.calls.indexOf("delete:101") in 0 until robot.calls.indexOf("start:0"))
        assertTrue("started near the robot: ${robot.driveTargets}", robot.driveTargets.first().distance(Point(2.0, 6.0)) < 3.0)
        val near = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(patch)).apply { position = Point(19.0, 9.0) }
        assertEquals(SyncPhase.DONE, runToEnd(near).phase)
        assertTrue(near.calls.toString(), near.calls.indexOf("delete:101") > near.calls.indexOf("start:0"))
    }

    /**
     * 2026-12-08: a restored backup brought back the robot's older copy of a zone the phone holds as a zone to create, whose
     * whole outline lies inside it: that older copy is deleted first, then the zone recorded.
     */
    @Test fun aNewZoneInsideItsOlderCopyInTheRobotDeletesThatCopyFirst() {
        val older = MapShape(201L, 0, listOf(Point(16.0, 0.0), Point(28.0, 0.0), Point(28.0, 10.0), Point(16.0, 10.0)), "Shed")
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn, older), true, "BLE"), listOf(zone))
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertTrue(robot.calls.toString(), robot.calls.indexOf("delete:201") in 0 until robot.calls.indexOf("start:0"))
        // Another robot zone barely touched by the new one is not an older copy: the sync still refuses it.
        val other = MapShape(202L, 0, listOf(Point(10.0, 0.0), Point(40.0, 0.0), Point(40.0, 40.0), Point(10.0, 40.0)), "Big")
        assertEquals(older, MapSyncPlanner.olderVersion(RobotMap(listOf(older), true, "BLE"), zone.points))
        assertEquals(null, MapSyncPlanner.olderVersion(RobotMap(listOf(lawn), true, "BLE"), zone.points))
        assertEquals(other, MapSyncPlanner.olderVersion(RobotMap(listOf(other), true, "BLE"), zone.points))
    }

    /**
     * 2026-12-08: a corrected zone driven in full twice was never saved (-1130, "divided into multiple sections"): outside
     * its current copy and its neighbours, the new outline fell into two pieces. The current copy is deleted first, and
     * the sync screen says so before the start. Without the neighbours splitting it, it is replaced as before.
     */
    @Test fun aFormerZoneThatWouldSplitTheNewOutlineIsDeletedFirst() {
        val grown = ShapeOffset(4, 0L, "Lawn +1 m", 101L, MapCorrections.fingerprint(lawn), 1.0)
        val west = MapShape(102L, 0, rect(-3.0, -3.0, 3.5, 18.0), "West")
        val east = MapShape(103L, 0, rect(19.5, -3.0, 3.5, 18.0), "East")
        val robot = FakeRobot(RobotMap(listOf(lawn, west, east), true, "BLE"), listOf(grown))
        val item = runBlocking { robot.differences() }.single { it.previous?.id == 101L }
        assertTrue(item.deletesFirst)
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertTrue(robot.logged.toString(), robot.logged.contains("map_sync_delete_first_split"))
        assertTrue(robot.calls.toString(), robot.calls.indexOf("delete:101") in 0 until robot.calls.indexOf("start:0"))
        assertFalse(robot.map.shapes.any { it.id == 101L })
        val trace = item.trace
        assertTrue(MapSyncPlanner.splitUnlessDeleted(RobotMap(listOf(lawn, west, east), true, "BLE"), trace, 101L))
        assertFalse(MapSyncPlanner.splitUnlessDeleted(RobotMap(listOf(lawn), true, "BLE"), trace, 101L))
        assertFalse(MapSyncPlanner.splitUnlessDeleted(RobotMap(listOf(lawn, west), true, "BLE"), trace, 101L))
    }

    /**
     * 2026-12-25: a corrected zone driven in full was not saved: outside its current copy and its neighbours only about
     * 3.7 m² was new, under the robot's smallest zone. The current copy is deleted first; with enough new area outside it,
     * it is replaced as before.
     */
    /**
     * 2026-12-25, user: the mower's errors shown better, like the sync failure. The robot ends an unsaved recording
     * without an error: the failure says which of its rules the outline broke, or the error it sent.
     */
    @Test fun anUnsavedElementSaysWhy() {
        val shed = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(shed)).apply { neverSaves = true }
        val run = runToEnd(robot)
        assertEquals(SyncPhase.FAILED, run.phase)
        assertTrue(run.message, run.message!!.contains(tr("gave no error or reason", "ni erreur ni raison")))
        assertTrue(robot.logged.contains("map_sync_unsaved"))
        // Left in its recording state after the end it ignored: the failure cancels the recording.
        val stuck = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(shed)).apply { neverSaves = true; stuckAfterEnd = true }
        assertEquals(SyncPhase.FAILED, runToEnd(stuck).phase)
        assertTrue(stuck.calls.toString(), stuck.calls.lastIndexOf("cancel") > stuck.calls.indexOf("end:0"))
        val withError = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(shed)).apply { neverSaves = true; robotError = "-1130 · divided into sections" }
        assertTrue(runToEnd(withError).message!!.contains("-1130 · divided into sections"))
        // The robot's refusal read later from its history, dated during the sync: added to the failure.
        val late = runBlocking {
            val r = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(shed)).apply { neverSaves = true }
            val runner = MapSyncRunner(r, this, turnRetryWaitMs = 10, cameraRetryWaitMs = 10, mapReadWaitMs = 10, savePollMs = 1)
            runner.start(r.differences().map { it.key }.toSet())
            withTimeout(5000) { while (runner.state.value.running) delay(5) }
            val finished = runner.state.value.finishedAtMs!!
            runner.robotErrorArrived("-1130 · split", finished - 1000)
            runner.robotErrorArrived("-1130 · split", finished - 1000)
            runner.robotErrorArrived("-2801 · lifted", finished + 3_600_000)
            runner.state.value.message!!
        }
        assertEquals(late, 1, Regex("-1130 · split").findAll(late).count())
        assertFalse(late, late.contains("-2801"))
        // Too little new area outside the robot's zones: said as the likely reason.
        val bump = ShapePatch(5, 0L, "Lawn bump", 101L, MapCorrections.fingerprint(lawn),
            add = "POLYGON ((8 11, 10 11, 10 14, 8 14, 8 11))", cut = "", tool = CorrectionTool.POINTS)
        val item = runBlocking { FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(bump)).differences() }.single()
        val reason = MapSyncPlanner.unsavedReason(RobotMap(listOf(lawn), true, "BLE"), item)
        assertTrue(reason, reason!!.contains(tr("saves no zone under", "aucune zone de moins de")))
        assertNull(MapSyncPlanner.unsavedReason(RobotMap(emptyList(), true, "BLE"), item))
    }

    @Test fun aFormerZoneLeavingTooLittleNewAreaIsDeletedFirst() {
        val bump = ShapePatch(5, 0L, "Lawn bump", 101L, MapCorrections.fingerprint(lawn),
            add = "POLYGON ((8 11, 10 11, 10 14, 8 14, 8 11))", cut = "", tool = CorrectionTool.POINTS)
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(bump))
        val item = runBlocking { robot.differences() }.single { it.previous?.id == 101L }
        assertTrue(item.warnings.toString(), item.deletesFirst)
        assertTrue(MapSyncPlanner.tooSmallUnlessDeleted(RobotMap(listOf(lawn), true, "BLE"), item.trace, 101L))
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertTrue(robot.calls.toString(), robot.calls.indexOf("delete:101") in 0 until robot.calls.indexOf("start:0"))
        val grown = ShapeOffset(4, 0L, "Lawn +1 m", 101L, MapCorrections.fingerprint(lawn), 1.0)
        val wide = runBlocking { FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(grown)).differences() }.single { it.previous?.id == 101L }
        assertFalse(MapSyncPlanner.tooSmallUnlessDeleted(RobotMap(listOf(lawn), true, "BLE"), wide.trace, 101L))
        assertFalse(wide.deletesFirst)
    }

    /**
     * User: zones are made of placed points, more exact than the path the robot records round them. Once recorded, the
     * points a zone was synced from are kept on the phone under the robot's new identifier, its former one forgotten.
     */
    @Test fun theSyncedPointsOfAZoneAreKeptUnderItsNewIdentifier() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val created = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        val synced = runBlocking { created.differences() }.single().outline
        assertEquals(zone.points.toSet(), synced.toSet())
        assertEquals(SyncPhase.DONE, runToEnd(created).phase)
        val (hash, points, replaced) = created.keptOutlines.single()
        assertTrue(created.map.shapes.any { it.id == hash && it.type == 0 })
        assertEquals(synced, points)
        assertTrue(replaced.isEmpty())
        val grown = ShapeOffset(4, 0L, "Lawn +1 m", 101L, MapCorrections.fingerprint(lawn), 1.0)
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(grown))
        val outline = runBlocking { robot.differences() }.single { it.kind == SyncKind.ZONE }.outline
        assertEquals(SyncPhase.DONE, runToEnd(robot).phase)
        val kept = robot.keptOutlines.single()
        assertEquals(outline, kept.second)
        assertEquals(listOf(101L), kept.third.toList())
        // A failed recording keeps nothing.
        val failed = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone)).apply { failTrace = "Bumper" }
        assertEquals(SyncPhase.FAILED, runToEnd(failed).phase)
        assertTrue(failed.keptOutlines.isEmpty())
    }

    /** Deleting first is listed before the start when the whole new outline lies inside the old zone. */
    @Test fun deletingFirstIsShownBeforeTheStartWhenTheWholeOutlineIsInside() {
        val shrunk = ShapeOffset(4, 0L, "Lawn -0.5 m", 101L, MapCorrections.fingerprint(lawn), -0.5)
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(shrunk))
        assertTrue(runBlocking { robot.differences() }.single().deletesFirst)
        val grown = ShapeOffset(4, 0L, "Lawn +1 m", 101L, MapCorrections.fingerprint(lawn), 1.0)
        assertFalse(MapSyncPlanner.differences(robot.map, MapCorrections.apply(robot.map, listOf(grown)), listOf(grown)).single().deletesFirst)
    }

    /** What the robot deletes with a zone deleted first is on the phone at once, and leaves it once recorded again. */
    @Test fun elementsRemovedWithAZoneDeletedFirstAreKeptOnThePhoneThenRecordedAgain() {
        val shrunk = ShapeOffset(4, 0L, "Lawn -0.5 m", 101L, MapCorrections.fingerprint(lawn), -0.5)
        val path = MapShape(301L, 2, listOf(Point(19.0, 6.0), Point(23.0, 6.0)), "")
        val dot = MapShape(302L, 2, listOf(Point(5.0, 5.0)), "")
        val robot = FakeRobot(RobotMap(listOf(lawn, bed, path, dot), true, "BLE"), listOf(shrunk))
        robot.dropWith = mapOf(101L to listOf(201L, 301L, 302L))
        robot.failTrace = "Robot error -2804"
        val run = runToEnd(robot)
        assertEquals(SyncPhase.FAILED, run.phase)
        // The zone, the no-go zone and the passage are on the phone; the single-point element cannot be.
        val kinds = robot.corrections.map { it.javaClass.simpleName }.sorted()
        assertEquals(listOf("AddedNoGo", "AddedPassage", "AddedZone"), kinds)
    }

    /** The recording fails after the old zone was deleted: its corrected outline stays on the phone, a zone to create. */
    @Test fun aFailureAfterTheDeletionKeepsTheCorrectedOutlineOnThePhone() {
        val shrunk = ShapeOffset(4, 0L, "Lawn -0.5 m", 101L, MapCorrections.fingerprint(lawn), -0.5)
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(shrunk))
        robot.failTrace = "Robot error -363"
        val run = runToEnd(robot)
        assertEquals(SyncPhase.FAILED, run.phase)
        val kept = robot.corrections.single() as AddedZone
        assertFalse(kept.driven)
        assertEquals("Lawn", kept.name)
        assertEquals(MapCorrections.isAdded(kept.shapeId), true)
        // Offered again as a zone to create, retraced 15 cm inside like a zone drawn on the phone.
        assertEquals(SyncAction.CREATE, runBlocking { robot.differences() }.single().action)
    }

    /** 2026-12-03 08:37: the camera stops the join in front of a chair on the edge; the outline is planned round it and driven. */
    @Test fun anOutlineStoppedByAChairTheCameraSawIsPlannedRoundItAndDriven() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        val chair = LocalObstacle("chair", ObstacleKind.OTHER, 26.0, 5.0, 0.3, 0.2)
        robot.cameraStops = 1; robot.cameraSees = chair
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(2, robot.calls.count { it == "join" })
        val trace = run.items.single().item.trace
        val keep = chair.exclusionRadiusM + fr.luba.poc.obstacles.RobotEnvelope.active.halfWidthM + MapSyncPlanner.NARROW_CLEARANCE_M
        val factory = org.locationtech.jts.geom.GeometryFactory()
        val line = factory.createLineString(trace.map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }.toTypedArray())
        assertTrue(line.distance(factory.createPoint(org.locationtech.jts.geom.Coordinate(chair.x, chair.y))) >= keep)
    }

    @Test fun aChairSeenAgainAfterTwoNewOutlinesStopsTheSync() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        robot.cameraStops = 5; robot.cameraSees = LocalObstacle("chair", ObstacleKind.OTHER, 26.0, 5.0, 0.3, 0.2)
        val run = runToEnd(robot)
        assertEquals(SyncPhase.FAILED, run.phase)
        assertEquals(1 + MapSyncRunner.MAX_OBSTACLE_RETRIES, robot.calls.count { it == "join" })
        assertEquals(ItemStatus.FAILED, run.items.single().status)
    }

    @Test fun aStopWithoutANewObstacleStillFailsAtOnce() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        robot.failTrace = "Gateway camera: Person ahead (80 %), robot stopped"
        val run = runToEnd(robot)
        assertEquals(SyncPhase.FAILED, run.phase)
        assertEquals(1, robot.calls.count { it == "trace" })
    }

    /** 2026-12-02: robot left in its recording state by an earlier attempt; abandoned before driving to the outline. */
    @Test fun aLeftoverRecordingIsAbandonedBeforeTheSyncDrives() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        robot.leftOver = true
        val run = runToEnd(robot)
        assertEquals(SyncPhase.DONE, run.phase)
        assertEquals(listOf("cancel", "read", "drive"), robot.calls.take(3))
    }

    /** 2026-12-02 11:01/11:15/11:18: a 1.5 s Bluetooth stall no longer loses the outline. */
    @Test fun anOutlineInterruptedByTheLinkIsResumedFromWhereTheRobotStopped() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        robot.stalls = 1
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        assertEquals(listOf("trace", "wait-link", "trace", "end:0"), robot.calls.filter { it in setOf("trace", "wait-link", "cancel") || it.startsWith("end") })
    }

    @Test fun anOutlineIsAbandonedWhenTheLinkDoesNotComeBackOrKeepsFailing() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val lost = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        lost.stalls = 1; lost.linkBack = false
        assertEquals(SyncPhase.FAILED, runToEnd(lost).phase)
        assertTrue(lost.calls.contains("cancel"))
        val flaky = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        flaky.stalls = 11
        assertEquals(SyncPhase.FAILED, runToEnd(flaky).phase)
        assertEquals(11, flaky.calls.count { it == "trace" })
    }

    @Test fun anInterruptedOutlineAbandonsTheRecordingAndChangesNothingOnThePhone() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        robot.failTrace = "Bumper contact"
        val run = runToEnd(robot)
        assertEquals(SyncPhase.FAILED, run.phase)
        assertEquals(ItemStatus.FAILED, run.items.single().status)
        assertTrue(run.message.contains("Bumper contact"))
        assertTrue(robot.calls.containsAll(listOf("cancel", "stop")))
        // The STOP purges the BLE queue: the cancel goes after it, or it is lost (robot left recording, 2026-12-02).
        assertTrue(robot.calls.toString(), robot.calls.lastIndexOf("stop") < robot.calls.lastIndexOf("cancel"))
        assertFalse(robot.calls.any { it.startsWith("end") || it.startsWith("save") || it.startsWith("delete") })
        assertEquals(listOf(zone), robot.corrections)
    }

    @Test fun anElementOnlyKeptAfterAnExplicitSaveIsSavedThenFound() {
        val zone = AddedZone(1, 0L, "DL zone", "Shed", rect(18.0, 2.0, 8.0, 6.0))
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(zone))
        robot.saveNeeded = true
        val run = runToEnd(robot)
        assertEquals(run.message, SyncPhase.DONE, run.phase)
        // Read again while waiting for the robot to show it (15 times), then saved explicitly and found.
        assertEquals(listOf("read", "drive", "join", "start:0", "trace", "end:0", "read") + List(15) { "read" } + listOf("save-map", "read", "save:0"), robot.calls)
    }

    @Test fun anElementMissingAfterTheRecordingDeletesNothing() {
        // Grown by 1 m: its outline passes outside the old zone, where the recording starts (never inside it, -1122).
        val grown = ShapeOffset(4, 0L, "Lawn +1 m", 101L, MapCorrections.fingerprint(lawn), 1.0)
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(grown))
        robot.recordedOutline = rect(60.0, 60.0, 3.0, 3.0)
        val run = runToEnd(robot)
        assertEquals(SyncPhase.FAILED, run.phase)
        // Explicit save tried once, then nothing deleted and the corrections kept.
        assertTrue(robot.calls.contains("save-map"))
        assertFalse(robot.calls.any { it.startsWith("delete") || it.startsWith("save:") })
        assertTrue(robot.map.shapes.any { it.id == 101L })
    }

    @Test fun aRefusedStartTouchesNothing() {
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), emptyList())
        robot.refuse = "Battery ≤ 40 %"
        runBlocking {
            val runner = MapSyncRunner(robot, this, savePollMs = 1)
            assertFalse(runner.start(setOf("create:1")))
            assertEquals(SyncPhase.FAILED, runner.state.value.phase)
            assertEquals("Battery ≤ 40 %", runner.state.value.message)
        }
        assertTrue(robot.calls.isEmpty())
    }

    private fun deleteToEnd(robot: FakeRobot, shape: MapShape): MapSyncRun = runBlocking {
        val runner = MapSyncRunner(robot, this, savePollMs = 1)
        runner.delete(shape)
        withTimeout(5000) { while (runner.state.value.running) delay(5) }
        runner.state.value
    }

    @Test fun deletingAZoneChecksItIsGoneAndRemovesItsPhoneCorrections() {
        val offset = ShapeOffset(5, 0L, "Lawn wider", lawn.id, null, 0.3)
        val robot = FakeRobot(RobotMap(listOf(lawn, bed), true, "BLE"), listOf(offset)).apply { dropWith = mapOf(lawn.id to listOf(bed.id)) }
        val run = deleteToEnd(robot, lawn)
        assertEquals(SyncPhase.DONE, run.phase)
        assertEquals(listOf("read", "delete:101", "read", "save:0"), robot.calls)
        assertTrue(robot.map.shapes.isEmpty())
        assertTrue("reports what the robot removed with it", run.message.contains("Bed"))
        assertTrue(robot.corrections.isEmpty())
    }

    @Test fun aDeletionTheRobotIgnoresFailsAndNothingIsRemovedFromThePhone() {
        val offset = ShapeOffset(5, 0L, "Lawn wider", lawn.id, null, 0.3)
        val robot = object : MapSyncPort by FakeRobot(RobotMap(listOf(lawn), true, "BLE"), listOf(offset)) {
            override suspend fun deleteElement(kind: SyncKind, hash: Long): String? = null
            override suspend fun readMap() = RobotMap(listOf(lawn), true, "BLE")
            override fun saveCorrections(corrections: List<MapCorrection>): Boolean = error("must not save")
        }
        val run = runBlocking {
            val runner = MapSyncRunner(robot, this, savePollMs = 1)
            runner.delete(lawn)
            withTimeout(5000) { while (runner.state.value.running) delay(5) }
            runner.state.value
        }
        assertEquals(SyncPhase.FAILED, run.phase)
        assertTrue(run.message, run.message.contains("Lawn"))
    }

    @Test fun refusedWhenTheRobotCannotWriteItsMap() {
        val robot = FakeRobot(RobotMap(listOf(lawn), true, "BLE"), emptyList()).apply { refuse = "Connect the robot" }
        val ok = runBlocking { MapSyncRunner(robot, this, savePollMs = 1).let { r -> r.delete(lawn).also { assertEquals(SyncPhase.FAILED, r.state.value.phase) } } }
        assertFalse(ok)
        assertTrue(robot.calls.isEmpty())
    }

    /** 2026-12-25: a moved passage was refused (-1114 "the channel already exists") while its current copy linked the same areas. */
    @Test fun aMovedPassageDeletesItsCurrentCopyFirst() {
        val far = MapShape(102L, 0, rect(26.0, 0.0, 12.0, 12.0), "Far")
        val path = MapShape(301L, 2, listOf(Point(18.0, 6.0), Point(28.0, 6.0)), "Path")
        val moved = fr.luba.poc.map.EditedPassage(1, 0L, "moved", 301L, null, listOf(Point(18.0, 8.0), Point(28.0, 8.0)))
        val robot = FakeRobot(RobotMap(listOf(lawn, far, path), true, "BLE"), listOf(moved))
        val run = runToEnd(robot)
        assertEquals(robot.calls.toString(), SyncPhase.DONE, run.phase)
        assertTrue(robot.calls.toString(), robot.calls.indexOf("delete:301") in 0 until robot.calls.indexOf("start:2"))
        assertTrue(robot.map.shapes.none { it.id == 301L })
        assertTrue(robot.map.shapes.any { it.kind == fr.luba.poc.map.ShapeKind.PASSAGE })
        assertTrue(robot.corrections.toString(), robot.corrections.none { it is AddedPassage || it is fr.luba.poc.map.EditedPassage })
    }

    @Test fun theConfirmationListsWhatLiesInsideAZone() {
        val path = MapShape(301L, 2, listOf(Point(1.0, 1.0), Point(5.0, 1.0)), "Path")
        val outside = MapShape(202L, 1, rect(30.0, 0.0, 2.0, 2.0), "Far bed")
        val map = RobotMap(listOf(lawn, bed, path, outside), true, "BLE")
        assertEquals(listOf(201L, 301L), MapSyncPlanner.inside(map, lawn).map { it.id }.sorted())
        assertEquals(listOf(101L, 201L, 202L, 301L).toSet(), MapSyncPlanner.deletable(map).map { it.id }.toSet())
        assertEquals(0L + 101, MapSyncPlanner.deletable(map).first().id)
    }
}
