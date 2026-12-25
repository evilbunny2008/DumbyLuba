package fr.luba.poc.mapsync

import fr.luba.poc.map.Geometry
import fr.luba.poc.Clock
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.AddedNoGo
import fr.luba.poc.map.AddedPassage
import fr.luba.poc.map.AddedZone
import fr.luba.poc.map.NoGoOrigin
import fr.luba.poc.map.MapCorrection
import fr.luba.poc.map.MapCorrections
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.vision.VisionStopWire
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import fr.luba.poc.diagnostics.LiftGuard

/**
 * What the sync needs from the robot link ([fr.luba.poc.ble.RobotBle] in the app, a fake in the tests). Every
 * suspending call returns null on success, otherwise the reason of the failure.
 */
interface MapSyncPort {
    /** Reason why the sync cannot start now (robot not connected, model not validated, robot busy…), null if it can. */
    fun refusal(): String?
    fun robotPosition(): Point?
    /** Robot heading (map convention, degrees), or null when unknown. */
    fun robotHeading(): Double? = null
    /** The robot's last error received at or after [sinceMs] (code and meaning), for a failure message; null if none. */
    fun robotErrorSince(sinceMs: Long): String? = null
    /** Current differences between the robot map and the corrected map, with their traces checked. */
    suspend fun differences(): List<SyncItem>
    /** Element removed by the robot with a replaced zone, as a sync item (traces checked on the current map). */
    fun recreate(shape: MapShape): SyncItem?
    /** Move, blades stopped, by the usual move to a point, to the first of [targets] that the move accepts. */
    /** [within]: the outline of the zone being synced, the robot inside it: the move stays inside it. */
    suspend fun driveTo(targets: List<Point>, unrecorded: Long? = null, within: List<Point>? = null): String?
    /**
     * Restarts the gateway's Bluetooth link to the robot and waits for the robot to be ready again: null when done,
     * otherwise why not (no gateway, older gateway, no reconnection).
     */
    suspend fun restartRobotLink(): String? = tr("no gateway", "pas de passerelle")
    /** Puts the robot in recording mode for [kind] (robot state [SyncKind.drawState] confirmed). */
    suspend fun startRecording(kind: SyncKind): String?
    /** Index of the first of [paths] that the moves accept (surface, footprint, pivots), null if none. */
    fun firstDrivable(paths: List<List<Point>>): Int?
    /** Drives [path] exactly, blades stopped, without recording (join onto the outline). */
    suspend fun driveExact(path: List<Point>): String?
    /** Drives [trace] exactly while the robot records; [progress] receives 0..1. */
    suspend fun driveTrace(trace: List<Point>, kind: SyncKind, progress: (Double) -> Unit): String?
    /** Ends the recording: the robot saves the element. */
    suspend fun endRecording(kind: SyncKind): String?
    /** Explicit save of the mapping (APK `saveTask`), only sent when the element is missing after [endRecording]. */
    suspend fun saveRecording(): String?
    /** Gateway camera: the zone [shapeId] is recorded through plants when the user chose so ([MapSyncPlants]); null: off. */
    fun recordThroughPlants(shapeId: Long?) {}
    /**
     * Edge placed with the mower being recorded ([SyncItem.exact]): driven on its points, the saved obstacles left out
     * of its plan and of its tracking, as of its drive check ([MapSyncPlanner.differences]); false: off.
     */
    fun recordExactly(on: Boolean) {}
    /** The zone [to], kept on the phone in place of [from], takes its trace choice (along the edge or inset). */
    fun inheritTrace(from: Long, to: Long) {}
    /** Abandons the recording in progress, nothing saved. Never throws. */
    fun cancelRecording()
    /** Robot still in a recording state left by an earlier attempt (cancel lost, app restarted). */
    fun recordingLeftOver(): Boolean = false
    /** Link failures so far (GATT timeout, link lost): an outline interrupted by one may be resumed. */
    fun linkFailures(): Long = 0
    /** Fixed objects saved so far from camera stops: an outline interrupted by one is planned again round it. */
    fun obstaclesLearnt(): Long = 0
    /** Waits up to [timeoutMs] for the link back with the robot still recording and its position known. */
    suspend fun awaitRecordingLink(timeoutMs: Long): Boolean = false
    /**
     * Waits up to [timeoutMs] for the robot back on its wheels after a lift: no longer reporting itself lifted, standing
     * still with its position known, and still in its recording state when [recording].
     */
    suspend fun awaitLevel(timeoutMs: Long, recording: Boolean): Boolean = false
    /**
     * Backs the robot straight to [target], on the outline already driven behind it, while it keeps recording; null once
     * there, otherwise why not (no back-off: the recording is abandoned as before).
     */
    suspend fun backTo(target: Point): String? = tr("back-off not available", "recul non disponible")
    /** The sync gave up ([reason]): the one alert of a sync, its drives' own stops being tried again first. */
    fun failed(reason: String) {}
    suspend fun deleteElement(kind: SyncKind, hash: Long): String?
    /** Reads the Mammotion map from the robot again; null if the reading failed. */
    suspend fun readMap(): RobotMap?
    fun corrections(): List<MapCorrection>
    fun saveCorrections(corrections: List<MapCorrection>): Boolean
    /**
     * Keeps on the phone the points [hash], a zone just recorded, was synced from, its former identifiers [replaced]
     * forgotten (PlacedOutlines, in the app).
     */
    fun keepOutline(hash: Long, points: List<Point>, replaced: Collection<Long>) {}
    /** A recorded passage's drawn points, kept on the phone like a zone's ([keepOutline]), without any area name. */
    fun keepPassage(hash: Long, points: List<Point>, replaced: Collection<Long>) {}
    /** A camera detection the user said to ignore ([fr.luba.poc.vision.CameraCheck]): its saved obstacle removed, the gateway told. */
    fun cameraIgnored(question: fr.luba.poc.vision.CameraCheck.Question) {}
    /** Objects known on the ground (saved obstacles, recent camera stops), checked against the outlines before any drive. */
    fun knownObjects(): List<SeenObject> = emptyList()
    /**
     * "Go round" (or no answer) for a camera stop on the drive to an outline's start: true when the object is known to the
     * planning from now on (saved, or kept for this sync), so the drive asked again goes round it.
     */
    fun cameraAvoid(question: fr.luba.poc.vision.CameraCheck.Question): Boolean = false
    /** A new sync: objects kept to go round by an earlier one are forgotten. */
    fun clearCameraAvoid() {}
    /** Immediate stop of any movement. Never throws. */
    fun stopMotion(reason: String)
    fun log(kind: String, text: String, fields: Map<String, Any?> = emptyMap())
}

enum class SyncPhase(private val en: String, private val fr: String) {
    IDLE("Ready", "Prêt"), READING("Reading the robot map", "Lecture de la carte du robot"),
    TRANSIT("Driving to the start of the outline", "Trajet vers le début du contour"),
    STARTING("Starting the recording in the robot", "Démarrage de l'enregistrement dans le robot"),
    RECORDING("Driving the outline, the robot records", "Parcours du contour, le robot enregistre"),
    SAVING("The robot saves the element", "Le robot enregistre l'élément"),
    VERIFYING("Checking the robot map", "Vérification de la carte du robot"),
    DELETING("Deleting the former element", "Suppression de l'ancien élément"),
    REMOVING("Deleting the element from the robot", "Suppression de l'élément dans le robot"),
    DONE("Finished", "Terminé"), STOPPED("Stopped", "Arrêté"), FAILED("Stopped on a failure", "Arrêté sur un échec");
    val label: String get() = tr(en, fr)
    val active: Boolean get() = this !in setOf(IDLE, DONE, STOPPED, FAILED)
}

enum class ItemStatus(private val en: String, private val fr: String) {
    PENDING("Waiting", "En attente"), ACTIVE("In progress", "En cours"), DONE("In the robot", "Dans le robot"),
    FAILED("Failed", "Échec"), SKIPPED("Not done", "Non fait");
    val label: String get() = tr(en, fr)
}

data class SyncRunItem(val item: SyncItem, val status: ItemStatus = ItemStatus.PENDING, val note: String? = null)

/** Live state of a sync, shown by the page. [progress]: share of the outline driven (recording phase only). */
data class MapSyncRun(
    val phase: SyncPhase = SyncPhase.IDLE,
    val items: List<SyncRunItem> = emptyList(),
    val currentKey: String? = null,
    val message: String = "",
    val progress: Double? = null,
    val startedAtMs: Long? = null,
    val finishedAtMs: Long? = null,
    /** Paused by the user ([MapSyncRunner.pause]): robot stopped, recording kept, waiting for [MapSyncRunner.resume]. */
    val paused: Boolean = false,
) {
    /** A pause can be asked now: moving to an outline or driving it. */
    val pausable: Boolean get() = phase == SyncPhase.TRANSIT || phase == SyncPhase.RECORDING
    val running: Boolean get() = phase.active
    val current: SyncRunItem? get() = items.firstOrNull { it.item.key == currentKey }
    val done: Int get() = items.count { it.status == ItemStatus.DONE }
}

/**
 * Runs a sync: fresh reading of the robot map, differences recomputed on it, then for each chosen element: move to the
 * start of its outline, recording started, outline driven, recording ended, element found in the robot map read again,
 * former element deleted (replacement), corrections removed from the phone. Stops at the first failure: the robot
 * stops, a recording in progress is abandoned, the elements already done stay in the robot.
 */
class MapSyncRunner(private val port: MapSyncPort, private val scope: CoroutineScope, private val now: () -> Long = System::currentTimeMillis,
                    private val turnRetryWaitMs: Long = TURN_RETRY_WAIT_MS, private val cameraRetryWaitMs: Long = CAMERA_RETRY_WAIT_MS,
                    private val liftWaitMs: Long = LIFT_WAIT_MS, private val mapReadWaitMs: Long = MAP_READ_WAIT_MS,
                    private val savePollMs: Long = SAVE_POLL_MS) {
    private val mutable = MutableStateFlow(MapSyncRun())

    /**
     * A robot error dated [atMs] (robot clock) that came after the run ended: added to the failure it explains. The robot
     * puts its refusal of a recorded element (-1130, -1122) in its error history, read minutes later (2026-12-25).
     */
    fun robotErrorArrived(text: String, atMs: Long?) {
        val run = mutable.value
        val started = run.startedAtMs ?: return
        val finished = run.finishedAtMs ?: return
        if (run.phase != SyncPhase.FAILED || atMs == null || atMs < started - 5_000 || atMs > finished + 5_000) return
        if (run.message?.contains(text) == true) return
        port.log("map_sync_robot_error", tr("Robot error received for the failed sync: $text", "Erreur robot reçue pour la synchro en échec : $text"), mapOf("error" to text))
        mutable.value = run.copy(message = (run.message?.let { "$it · " } ?: "") + tr("robot error: $text", "erreur robot : $text"))
    }
    val state: StateFlow<MapSyncRun> = mutable.asStateFlow()
    private var job: Job? = null
    @Volatile private var recording = false
    /** Drives of the current element stopped by the camera's lost image and tried again ([cameraRetry]). */
    private var cameraRetries = 0
    /** Camera object stops answered on the drives of the current sync ([cameraApproach]). */
    private var cameraApproaches = 0
    /** Where the robot stood at the last lost camera image ([cameraRetry]). */
    private var lastCameraLoss: Point? = null
    /** Drives of the current element stopped by a brief lift and tried again ([liftRetry]). */
    private var liftRetries = 0
    /** The gateway's robot link was already restarted for the current element ([MapSyncPort.restartRobotLink]). */
    private var relinked = false
    /** Pauses asked so far: a drive that ends after one is waited on and resumed, not failed ([pausable]). */
    @Volatile private var pauses = 0L
    /** Item interrupted by an object the camera saved: planned again round it instead of failing ([interrupted]). */
    private var retryKey: String? = null

    /** Starts the sync of the elements whose key is in [keys]. Returns false (with a message) if it cannot start. */
    fun start(keys: Set<String>): Boolean {
        if (state.value.running) return false
        lastKeys = keys
        port.refusal()?.let { reason -> mutable.value = MapSyncRun(SyncPhase.FAILED, message = reason, finishedAtMs = now()); return false }
        if (keys.isEmpty()) { mutable.value = MapSyncRun(SyncPhase.FAILED, message = tr("Nothing selected", "Rien de sélectionné"), finishedAtMs = now()); return false }
        mutable.value = MapSyncRun(SyncPhase.READING, message = SyncPhase.READING.label, startedAtMs = now())
        // A new sync: detections ignored during an earlier task stop again ([CameraCheck]).
        fr.luba.poc.vision.CameraCheck.clearIgnored()
        port.clearCameraAvoid()
        cameraApproaches = 0
        port.log("map_sync_start", tr("Sync with the Mammotion map started", "Synchronisation avec la carte Mammotion démarrée"), mapOf("keys" to keys.toList()))
        job = scope.launch { run(keys) }
        return true
    }

    /**
     * User pause (2026-12-05, user: a pause/resume on the sync screen): the robot stops where it is, a recording in
     * progress is kept (the robot stays in its recording state, as through a link failure), and [resume] drives on from
     * there. Only while moving to an outline or driving it.
     */
    fun pause() {
        val run = state.value
        if (!run.running || run.paused || !run.pausable) return
        pauses++
        mutable.update { it.copy(paused = true, message = tr("Paused: robot stopped, press Resume to carry on", "En pause : robot arrêté, appuyez sur Reprendre pour continuer")) }
        port.log("map_sync_pause", tr("Sync paused by the user", "Synchronisation mise en pause par l'utilisateur"), mapOf("phase" to run.phase.name, "key" to run.currentKey))
        port.stopMotion(tr("Sync paused", "Synchronisation en pause"))
    }

    fun resume() {
        val run = state.value
        if (!run.paused) return
        port.log("map_sync_resume_user", tr("Sync resumed by the user", "Synchronisation reprise par l'utilisateur"), mapOf("phase" to run.phase.name, "key" to run.currentKey))
        mutable.update { it.copy(paused = false, message = it.phase.label) }
    }

    /**
     * [move] run again after each pause that ended it ([pause]), once resumed; its own failure otherwise. [move] reads
     * the robot position again on every run.
     */
    private suspend fun pausable(move: suspend () -> String?): String? {
        while (true) {
            val before = pauses
            val reason = move() ?: return null
            if (pauses == before) return reason
            state.first { !it.paused || !it.running }
        }
    }

    /** User stop: robot stopped, recording in progress abandoned. */
    fun stop(reason: String = tr("Stopped by the user", "Arrêtée par l'utilisateur")) {
        if (!state.value.running) return
        mutable.update { it.copy(paused = false) }
        job?.cancel(CancellationException(reason))
        halt(reason)
        finish(SyncPhase.STOPPED, reason)
    }

    /**
     * Deletes [shape] (zone, no-go zone or passage) from the map stored in the robot, without driving: fresh reading,
     * deletion by its hash, reading again to check it is gone, phone corrections made on it removed. Elements the robot
     * removed with it (those inside a zone) are reported, not recorded again. Returns false (with a message) if it
     * cannot start.
     */
    fun delete(shape: MapShape): Boolean {
        if (state.value.running) return false
        val kind = SyncKind.of(shape) ?: run {
            mutable.value = MapSyncRun(SyncPhase.FAILED, message = tr("Only zones, no-go zones and passages can be deleted", "Seules les zones, zones interdites et passages peuvent être supprimés"), finishedAtMs = now())
            return false
        }
        port.refusal()?.let { reason -> mutable.value = MapSyncRun(SyncPhase.FAILED, message = reason, finishedAtMs = now()); return false }
        mutable.value = MapSyncRun(SyncPhase.READING, message = SyncPhase.READING.label, startedAtMs = now())
        port.log("map_delete_start", tr("Deletion of a robot map element started", "Suppression d'un élément de la carte du robot démarrée"),
            mapOf("type" to kind.type, "hash" to shape.id, "name" to shape.name))
        job = scope.launch { remove(shape, kind) }
        return true
    }

    private suspend fun remove(shape: MapShape, kind: SyncKind) {
        val title = MapSyncPlanner.title(shape)
        try {
            val before = readMap() ?: run { fail(null, tr("The robot map could not be read", "La carte du robot n'a pas pu être lue")); return }
            if (before.shapes.none { it.id == shape.id }) return finish(SyncPhase.DONE, tr("$title is no longer in the robot map", "$title n'est plus dans la carte du robot"))
            phase(SyncPhase.REMOVING, null)
            port.deleteElement(kind, shape.id)?.let { reason -> fail(null, tr("$title not deleted: $reason", "$title non supprimé : $reason")); return }
            phase(SyncPhase.VERIFYING, null)
            val after = readMap() ?: run {
                fail(null, tr("The robot map could not be read after the deletion: check it in the Mammotion app",
                    "La carte du robot n'a pas pu être relue après la suppression : vérifiez-la dans l'app Mammotion")); return }
            if (after.shapes.any { it.id == shape.id }) {
                fail(null, tr("$title is still in the robot: the robot refused the deletion", "$title est toujours dans le robot : le robot a refusé la suppression")); return }
            val lost = MapSyncPlanner.lost(before, after, setOf(shape.id))
            val gone = lost.map { it.id }.toSet() + shape.id
            val corrections = port.corrections()
            val kept = corrections.filter { MapCorrections.target(it) !in gone }
            val savedNote = if (kept.size == corrections.size || port.saveCorrections(kept)) null
                else tr("its phone corrections could not be removed: delete them in Correct the map", "ses corrections du téléphone n'ont pas pu être retirées : supprimez-les dans Corriger la carte")
            port.log("map_delete_done", tr("Element deleted from the robot map", "Élément supprimé de la carte du robot"),
                mapOf("hash" to shape.id, "lost" to lost.map { it.id }, "corrections" to corrections.size - kept.size))
            finish(SyncPhase.DONE, listOfNotNull(tr("$title deleted from the robot", "$title supprimé du robot"),
                lost.takeIf { it.isNotEmpty() }?.let { l -> tr("also removed by the robot: ", "aussi supprimé(s) par le robot : ") + l.joinToString(", ") { MapSyncPlanner.title(it) } },
                (corrections.size - kept.size).takeIf { it > 0 }?.let { tr("$it phone correction(s) on it removed", "$it correction(s) du téléphone sur lui retirée(s)") },
                savedNote).joinToString(" · "))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(null, tr("Unexpected error: ${e.message ?: e.javaClass.simpleName}", "Erreur inattendue : ${e.message ?: e.javaClass.simpleName}"))
        }
    }

    /** Clears a finished sync (back to the list). */
    fun reset() { if (!state.value.running) mutable.value = MapSyncRun() }

    /**
     * Zones deleted first from the robot and kept on the phone as a zone to create under a new id ([deleteFirst]), by the
     * key of the item that deleted them. 2026-12-25: the recording failed after the delete, and the retry only asked for
     * the old key and shape: the kept zone was left out, the passage ending in it was tried alone and refused.
     */
    private val keptAs = mutableMapOf<String, Long>()

    /** Elements chosen at the last [start], for [retry] when that start was refused before any element was listed. */
    private var lastKeys: Set<String> = emptySet()

    /** Elements [retry] starts again: those of the failed or stopped sync not yet in the robot. Empty when none. */
    fun retryKeys(): Set<String> {
        val run = state.value
        if (run.running || (run.phase != SyncPhase.FAILED && run.phase != SyncPhase.STOPPED)) return emptySet()
        if (run.items.isEmpty()) return lastKeys
        // With each element its phone shape: a replaced zone deleted first comes back as a zone to create, under another
        // key (2026-12-20: the retry then found nothing and said the robot already held it, the zone gone from the robot).
        return run.items.filter { it.status != ItemStatus.DONE }
            .flatMap { listOfNotNull(it.item.key, it.item.shapeId?.let(::shapeKey), keptAs[it.item.key]?.let(::shapeKey)) }.toSet()
    }

    /** Pseudo-key choosing whatever difference records the phone shape [id] ([retryKeys]). */
    private fun shapeKey(id: Long) = "$SHAPE_KEY$id"

    /**
     * Starts again, after a failure or a stop, the elements not yet in the robot (2026-12-18, user request: a retry button
     * on the sync screen). Like [start], the robot map is read afresh and the differences recomputed on it.
     */
    fun retry(): Boolean {
        val keys = retryKeys().takeIf { it.isNotEmpty() } ?: return false
        port.log("map_sync_retry", tr("Sync tried again", "Synchronisation relancée"), mapOf("keys" to keys.toList()))
        return start(keys)
    }

    private fun halt(reason: String) {
        port.stopMotion(reason)
        if (recording) { recording = false; port.cancelRecording() }
    }

    private suspend fun run(keys: Set<String>) {
        try {
            // A recording left open by an earlier attempt would record the drive to the outline: abandoned first
            // (2026-12-02: robot still in state 31 after "Outline interrupted", its cancel lost).
            if (port.recordingLeftOver()) {
                port.log("map_sync_leftover_recording", tr("Robot still recording from an earlier attempt: recording abandoned", "Robot encore en enregistrement d'une tentative précédente : enregistrement abandonné"))
                port.cancelRecording()
                delay(LEFTOVER_CANCEL_WAIT_MS.milliseconds)
            }
            var before = readMap() ?: run { fail(null, tr("The robot map could not be read", "La carte du robot n'a pas pu être lue")); return }
            val all = port.differences()
            val chosen = all.filter { it.key in keys || it.shapeId?.let { id -> shapeKey(id) in keys } == true }
            val missing = (keys.filterNot { it.startsWith(SHAPE_KEY) }.toSet() - all.map { it.key }.toSet())
                .filterNot { key -> chosen.any { c -> c.shapeId != null && shapeKey(c.shapeId) in keys } }.toSet()
            val queue = ArrayDeque(chosen.filter { it.possible })
            val items = chosen.map { if (it.possible) SyncRunItem(it) else SyncRunItem(it, ItemStatus.SKIPPED, it.refusal) }
            mutable.update { it.copy(items = items, message = if (missing.isEmpty()) "" else
                tr("${missing.size} element(s) no longer differ from the robot map", "${missing.size} élément(s) ne diffèrent plus de la carte du robot")) }
            if (queue.isEmpty()) return finish(SyncPhase.DONE, if (missing.isEmpty()) tr("Nothing to send to the robot", "Rien à envoyer au robot")
                else tr("The robot map already holds the chosen elements", "La carte du robot contient déjà les éléments choisis"))
            if (objectsInTheWay(queue)) return
            var retries = 0
            while (queue.isNotEmpty()) {
                val item = queue.removeFirst()
                retryKey = null
                val after = sync(item, before)
                if (after == null) {
                    if (retryKey != item.key) return
                    val again = if (retries < MAX_OBSTACLE_RETRIES) port.differences().firstOrNull { it.key == item.key } else null
                    when {
                        again == null -> fail(item.key, tr("Obstacle on the outline seen again by the camera: move it or change the zone on the phone",
                            "Obstacle sur le contour revu par la caméra : déplacez-le ou modifiez la zone sur le téléphone"))
                        !again.possible -> fail(item.key, tr("Outline bent round the obstacle seen by the camera, but: ${again.refusal}",
                            "Contour contourné autour de l'obstacle vu par la caméra, mais : ${again.refusal}"))
                        else -> {
                            retries++
                            port.log("map_sync_obstacle_replanned", item.title, mapOf("key" to item.key, "retry" to retries, "traceM" to again.traceM))
                            mutable.update { run -> run.copy(items = run.items.map { if (it.item.key == item.key) SyncRunItem(again, note = it.note) else it }) }
                            queue.addFirst(again)
                            continue
                        }
                    }
                    return
                }
                before = after.map
                // Only what the robot can record: it also lists single-point "passages", and their trace crashed the sync
                // ("List is empty", 2026-12-08) after the zone itself was recorded.
                after.lost.filter { MapRestore.recordable(it) }.mapNotNull { shape -> port.recreate(shape)?.let { extra -> after.kept[shape.id]?.let { extra.copy(correctionIds = listOf(it)) } ?: extra } }.forEach { extra ->
                    queue.addLast(extra)
                    mutable.update { it.copy(items = it.items + SyncRunItem(extra, if (extra.possible) ItemStatus.PENDING else ItemStatus.SKIPPED, extra.refusal)) }
                }
            }
            val skipped = state.value.items.count { it.status == ItemStatus.SKIPPED }
            finish(SyncPhase.DONE, tr("${state.value.done} element(s) now in the Mammotion map", "${state.value.done} élément(s) désormais dans la carte Mammotion") +
                if (skipped > 0) tr(" · $skipped not possible", " · $skipped impossible(s)") else "")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            withContext(NonCancellable) { halt(e.message ?: e.javaClass.simpleName) }
            fail(state.value.currentKey, tr("Unexpected error: ${e.message ?: e.javaClass.simpleName}", "Erreur inattendue : ${e.message ?: e.javaClass.simpleName}"))
        }
    }

    /** [kept]: phone correction keeping each of the [lost] elements until it is recorded again, by element id. */
    private class Synced(val map: RobotMap, val lost: List<MapShape>, val kept: Map<Long, Long> = emptyMap())

    /** Zone replaced by deleting the old one first: map after the deletion, elements it took, phone zone kept meanwhile. */
    private class DeletedFirst(val map: RobotMap, val lost: List<MapShape>, val keptZone: Long?, val kept: Map<Long, Long>)

    /**
     * Elements the robot removed with a deleted zone, kept on the phone at once as corrections (zone drawn there, no-go
     * zone, passage), each removed when it is recorded again: 2026-12-02 16:54-16:57, seven passages went with three
     * zones deleted before recordings that then failed, and the phone kept nothing of them. Elements of a single point
     * cannot be driven again: logged. Returns the correction id by element id.
     */
    private fun keepLost(key: String, lost: List<MapShape>): Map<Long, Long> {
        if (lost.isEmpty()) return emptyMap()
        val corrections = port.corrections().toMutableList()
        val kept = LinkedHashMap<Long, Long>()
        val now = Clock.now()
        for (shape in lost) {
            val id = MapCorrections.nextId(corrections)
            val name = MapCorrections.shapeName(shape)
            val label = tr("$name removed by the robot with a replaced zone", "$name supprimé par le robot avec une zone remplacée")
            val correction: MapCorrection = when {
                shape.type == 0 && shape.points.size >= 3 -> AddedZone(id, now, label, name, shape.points, driven = false)
                shape.type == 1 && shape.points.size >= 3 -> AddedNoGo(id, now, label, shape.points, NoGoOrigin.SHAPE)
                shape.type == 2 && shape.points.size >= 2 -> AddedPassage(id, now, label, shape.points)
                else -> null
            } ?: continue
            corrections += correction; kept[shape.id] = id
        }
        val unkept = lost.filter { it.id !in kept }
        if (kept.isNotEmpty() && !port.saveCorrections(corrections)) kept.clear()
        port.log("map_sync_lost_kept", tr("Elements removed with the zone kept on the phone", "Éléments supprimés avec la zone gardés sur le téléphone"),
            mapOf("key" to key, "kept" to kept.keys.toList(), "notKept" to unkept.map { it.id }, "notKeptPoints" to unkept.map { it.points.size }))
        return kept
    }

    /**
     * Deletes the zones merged into [item] ([SyncItem.absorbed]) from the robot, each checked gone from a fresh read of its
     * map. The merge keeps their outlines on the phone, so a recording that fails afterwards leaves the joined zone to be
     * recorded by the next sync. Null after a failure (reported).
     */
    private suspend fun deleteAbsorbed(item: SyncItem, initial: RobotMap): DeletedFirst? {
        var map = initial
        val lost = mutableListOf<MapShape>()
        for (id in item.absorbed) {
            val shape = map.shapes.firstOrNull { it.id == id } ?: continue
            port.log("map_sync_merge_delete", tr("Zone merged into another deleted from the robot first", "Zone fusionnée dans une autre d'abord supprimée du robot"),
                mapOf("key" to item.key, "absorbed" to id, "name" to shape.name))
            phase(SyncPhase.DELETING, item.key)
            port.deleteElement(SyncKind.ZONE, id)?.let { reason ->
                fail(item.key, tr("The merged zone ${MapCorrections.shapeName(shape)} was not deleted ($reason): nothing recorded, the merge stays on the phone",
                    "La zone fusionnée ${MapCorrections.shapeName(shape)} n'a pas été supprimée ($reason) : rien d'enregistré, la fusion reste sur le téléphone"))
                return null
            }
            val cleaned = readMap()
            if (cleaned == null || cleaned.shapes.any { it.id == id }) {
                fail(item.key, tr("The deletion of the merged zone ${MapCorrections.shapeName(shape)} could not be checked: check it in the Mammotion app",
                    "La suppression de la zone fusionnée ${MapCorrections.shapeName(shape)} n'a pas pu être vérifiée : vérifiez-la dans l'app Mammotion"))
                return null
            }
            MapSyncPlanner.lost(map, cleaned, setOf(id)).takeIf { it.isNotEmpty() }?.let { gone ->
                port.log("map_sync_lost", tr("Elements removed by the robot with the merged zone", "Éléments supprimés par le robot avec la zone fusionnée"),
                    mapOf("key" to item.key, "lost" to gone.map { it.id }))
                lost += gone
            }
            map = cleaned
        }
        return DeletedFirst(map, lost, null, keepLost(item.key, lost))
    }

    /**
     * Deletes the zone [previous] before its corrected outline is recorded, the outline first saved on the phone as a
     * zone drawn there ([AddedZone], not driven): a recording that fails afterwards leaves it to be created by the next
     * sync, instead of corrections to a zone the robot no longer has. Null after a failure (reported).
     */
    private suspend fun deleteFirst(item: SyncItem, previous: MapShape, before: RobotMap): DeletedFirst? {
        val corrections = port.corrections()
        // A zone to create already lives on the phone as its own correction: nothing to keep in its place.
        val creating = item.action == SyncAction.CREATE
        val id = if (creating) null else MapCorrections.nextId(corrections)
        val name = MapCorrections.shapeName(previous)
        val zone = id?.let { if (item.kind == SyncKind.PASSAGE)
            AddedPassage(it, Clock.now(), tr("DumbyLuba passage $name (being replaced in the robot)", "Passage DumbyLuba $name (en cours de remplacement dans le robot)"), item.outline)
            else AddedZone(it, Clock.now(), tr("DumbyLuba zone $name (being replaced in the robot)", "Zone DumbyLuba $name (en cours de remplacement dans le robot)"),
            name, item.outline, driven = false) }
        if (!creating && !port.saveCorrections(MapSyncPlanner.remaining(corrections, item) + listOfNotNull(zone))) {
            fail(item.key, tr("The corrected outline could not be kept on the phone: the former zone was not deleted", "Le contour corrigé n'a pas pu être gardé sur le téléphone : l'ancienne zone n'a pas été supprimée"))
            return null
        }
        port.log("map_sync_delete_first", tr("Former zone deleted before recording: the robot refuses a start inside it", "Ancienne zone supprimée avant l'enregistrement : le robot refuse un départ à l'intérieur"),
            mapOf("key" to item.key, "previous" to previous.id, "keptZone" to id))
        id?.let { keptAs[item.key] = MapCorrections.shapeId(it); port.inheritTrace(previous.id, MapCorrections.shapeId(it)) }
        phase(SyncPhase.DELETING, item.key)
        port.deleteElement(item.kind, previous.id)?.let { reason ->
            fail(item.key, tr("The former zone was not deleted ($reason): its corrected outline is kept on the phone as a zone to create", "L'ancienne zone n'a pas été supprimée ($reason) : son contour corrigé est gardé sur le téléphone comme zone à créer"))
            return null
        }
        val cleaned = readMap()
        if (cleaned == null || cleaned.shapes.any { it.id == previous.id }) {
            fail(item.key, tr("The deletion of the former zone could not be checked: check it in the Mammotion app", "La suppression de l'ancienne zone n'a pas pu être vérifiée : vérifiez-la dans l'app Mammotion"))
            return null
        }
        val lost = MapSyncPlanner.lost(before, cleaned, setOf(previous.id))
        if (lost.isNotEmpty()) port.log("map_sync_lost", tr("Elements removed by the robot with the former one", "Éléments supprimés par le robot avec l'ancien"),
            mapOf("key" to item.key, "lost" to lost.map { it.id }))
        return DeletedFirst(cleaned, lost, id, keepLost(item.key, lost))
    }

    /**
     * Outline of the zone being synced when the robot stands inside it: the move to its start stays inside it instead
     * of a shortcut outside (2026-12-05 18:35, user: across the raised pavers along "Area C"). Null otherwise.
     */
    private fun within(item: SyncItem): List<Point>? {
        if (item.kind != SyncKind.ZONE || item.outline.size < 3) return null
        val here = port.robotPosition() ?: return null
        return item.outline.takeIf { Geometry.inside(here, it) }
    }

    /**
     * New local zone (no former outline in the robot): not in the robot yet, left out of the move to its start. A
     * corrected zone recorded again keeps its surface: it stands for the robot's own zone, the robot may be inside it.
     */
    private fun unrecorded(item: SyncItem): Long? =
        if (item.action == SyncAction.CREATE && item.previous == null) item.key.removePrefix("create:").toLongOrNull() else null

    /**
     * [move] again, up to [TURN_RETRIES] times after a pause, while the robot answers -2804 to it. 2026-12-05: the robot
     * refused 10 of 12 turns on the spot that started the move to the outline (-2804, "robot control is delayed due to poor
     * Bluetooth connection"), whatever the link (writes confirmed in 31-74 ms), sometimes 50 ms after the first command,
     * while the same gentle turn from the gateway went through at 12:26 and 12:34 a few centimetres away.
     */
    private suspend fun retryRefusedTurn(move: suspend () -> String?): String? {
        var result = move()
        var attempt = 0
        var stalls = 0
        while (result != null) {
            if (TURN_REFUSED in result && attempt < TURN_RETRIES) {
                attempt++
                port.log("map_sync_turn_retry", tr("Turn refused by the robot (-2804): tried again ($attempt/$TURN_RETRIES)",
                    "Virage refusé par le robot (-2804) : nouvel essai ($attempt/$TURN_RETRIES)"), mapOf("attempt" to attempt))
                delay(turnRetryWaitMs.milliseconds)
            } else if (NO_TRANSLATION.any { it in result } && stalls < STALL_RETRIES) {
                // 2026-12-05 16:15, user: the move to "Area C" failed after 3 s. The robot was asked to drive forward
                // (not a turn) and did not move a millimetre, twice, with no bumper contact; it is stopped and the
                // move asked again from standstill, like a refused turn.
                stalls++
                port.log("map_sync_stall_retry", tr("Robot did not move for 3 s: tried again ($stalls/$STALL_RETRIES)",
                    "Robot immobile depuis 3 s : nouvel essai ($stalls/$STALL_RETRIES)"), mapOf("attempt" to stalls, "reason" to result))
                mutable.update { it.copy(message = tr("Robot did not move: trying again in ${turnRetryWaitMs / 1000} s ($stalls/$STALL_RETRIES)",
                    "Robot immobile : nouvel essai dans ${turnRetryWaitMs / 1000} s ($stalls/$STALL_RETRIES)")) }
                delay(turnRetryWaitMs.milliseconds)
                mutable.update { it.copy(message = it.phase.label) }
            } else if (!cameraApproach(result) && !cameraRetry(result) && !liftRetry(result, false)) break
            result = move()
        }
        return result
    }

    /**
     * Camera stop on an object during the drive to an outline's start: the answer is awaited, as on the outline itself
     * (2026-12-17, user: the sync gave up in the second the question was posted, bins beside the way). "Ignore": the drive
     * is asked again, the gateway ignoring that object there. "Go round", or no answer within [CameraCheck.WAIT_MS]: asked
     * again with the object in the planning, so it goes round. False when no question explains [reason], after
     * [CAMERA_APPROACH_RETRIES] such stops, or when the object could not be placed.
     */
    private suspend fun cameraApproach(reason: String?): Boolean {
        if (fr.luba.poc.vision.CameraCheck.fresh() == null || cameraApproaches >= CAMERA_APPROACH_RETRIES) return false
        val question = fr.luba.poc.vision.CameraCheck.fresh() ?: return false
        cameraApproaches++
        port.log("map_sync_camera_question", tr("Camera stop on the way to the start: waiting for the user to say whether to ignore it",
            "Arrêt caméra en rejoignant le départ : attente de l'avis de l'utilisateur"), mapOf("label" to question.label, "score" to question.score, "reason" to reason))
        mutable.update { it.copy(message = tr("Stopped by the camera (${question.label}): ignore it or go round? (notification)",
            "Arrêt par la caméra (${question.label}) : l'ignorer ou contourner ? (notification)")) }
        val answer = fr.luba.poc.vision.CameraCheck.await(question)
        mutable.update { it.copy(message = it.phase.label) }
        val ignored = answer == fr.luba.poc.vision.CameraCheck.Answer.IGNORE
        if (ignored) port.cameraIgnored(question)
        val goes = ignored || port.cameraAvoid(question)
        port.log("map_sync_camera_answer", tr("Camera stop answered: ${answer?.name ?: "no answer, going round"}", "Arrêt caméra : réponse ${answer?.name ?: "aucune, contournement"}"),
            mapOf("label" to question.label, "answer" to answer?.name, "driveAgain" to goes))
        return goes
    }

    /**
     * True when the user, asked with the frame ([CameraCheck]) after a camera stop on an object, says to ignore it: the
     * outline then goes on from where the robot stands. False when they keep it stopped or do not answer within
     * [CameraCheck.WAIT_MS] (the stop then fails the outline as before) or when no question explains [reason].
     */
    private suspend fun cameraAnswer(reason: String?): Boolean {
        val question = fr.luba.poc.vision.CameraCheck.fresh() ?: return false
        port.log("map_sync_camera_question", tr("Camera stop: waiting for the user to say whether to ignore it", "Arrêt caméra : attente de l'avis de l'utilisateur"),
            mapOf("label" to question.label, "score" to question.score, "reason" to reason))
        mutable.update { it.copy(message = tr("Stopped by the camera (${question.label}): ignore it or go round? (notification)",
            "Arrêt par la caméra (${question.label}) : l'ignorer ou contourner ? (notification)")) }
        val answer = fr.luba.poc.vision.CameraCheck.await(question)
        port.log("map_sync_camera_answer", tr("Camera stop answered: ${answer?.name ?: "no answer"}", "Arrêt caméra : réponse ${answer?.name ?: "aucune"}"),
            mapOf("label" to question.label, "answer" to answer?.name))
        mutable.update { it.copy(message = it.phase.label) }
        if (answer != fr.luba.poc.vision.CameraCheck.Answer.IGNORE) return false
        port.cameraIgnored(question)
        return true
    }

    /**
     * True after a wait when [reason] is the gateway camera's lost image and the element has retries left
     * ([CAMERA_RETRIES]): the drive is then tried again. 2026-12-05 14:41, user: the move to "Zone" failed on "no image
     * for 2.7 s" right after leaving the dock; it should wait and retry 3 times before failing. The robot stood still
     * (the gateway stopped it), and the stream usually comes back within seconds.
     */
    private suspend fun cameraRetry(reason: String?): Boolean {
        if (!VisionStopWire.staleStop(reason)) return false
        // Image back and the robot drove on since the last loss: a new loss starts the count again (2026-12-08, user:
        // once the camera feed is regained the retry counter should reset to 0).
        val here = port.robotPosition()
        if (cameraRetries > 0 && here != null && lastCameraLoss?.let { it.distance(here) >= CAMERA_PROGRESS_M } == true) cameraRetries = 0
        lastCameraLoss = here
        if (cameraRetries >= CAMERA_RETRIES) return false
        cameraRetries++
        port.log("map_sync_camera_retry", tr("Camera image lost: waiting, then tried again ($cameraRetries/$CAMERA_RETRIES)",
            "Image de la caméra perdue : attente, puis nouvel essai ($cameraRetries/$CAMERA_RETRIES)"), mapOf("attempt" to cameraRetries, "reason" to reason))
        mutable.update { it.copy(message = tr("Camera image lost: trying again in ${cameraRetryWaitMs / 1000} s ($cameraRetries/$CAMERA_RETRIES)",
            "Image de la caméra perdue : nouvel essai dans ${cameraRetryWaitMs / 1000} s ($cameraRetries/$CAMERA_RETRIES)")) }
        delay(cameraRetryWaitMs.milliseconds)
        mutable.update { it.copy(message = it.phase.label) }
        return true
    }

    /**
     * True once the robot is back on its wheels when [reason] is a lift it reported and the element has retries left
     * ([LIFT_RETRIES]): the drive is then tried again. 2026-12-08, user: a brief lift (-2801) failed the outline at
     * once, while the robot reported itself level again a second later and was still recording; a retry would have
     * succeeded. A robot that stays lifted or leaves its recording state within [liftWaitMs] still fails the element.
     */
    private suspend fun liftRetry(reason: String?, recording: Boolean): Boolean {
        if (reason == null || !lifted(reason) || liftRetries >= LIFT_RETRIES) return false
        liftRetries++
        port.log("map_sync_lift_retry", tr("Brief lift: waiting for the robot back on its wheels, then tried again ($liftRetries/$LIFT_RETRIES)",
            "Soulèvement bref : attente du robot de nouveau sur ses roues, puis nouvel essai ($liftRetries/$LIFT_RETRIES)"), mapOf("attempt" to liftRetries, "reason" to reason))
        mutable.update { it.copy(message = tr("Robot lifted: trying again once it is level ($liftRetries/$LIFT_RETRIES)",
            "Robot soulevé : nouvel essai une fois de niveau ($liftRetries/$LIFT_RETRIES)")) }
        val level = port.awaitLevel(liftWaitMs, recording)
        mutable.update { it.copy(message = it.phase.label) }
        if (!level) port.log("map_sync_lift_wait_over", tr("Robot not back on its wheels within ${liftWaitMs / 1000} s", "Robot pas de nouveau sur ses roues en ${liftWaitMs / 1000} s"))
        return level
    }

    /**
     * The robot map, read up to [MAP_READ_TRIES] times [MAP_READ_WAIT_MS] apart, the gateway's robot link reopened after
     * the first failure; null if every read failed. 2026-12-08:
     * after a restart the robot refused its element list ("result 1") and the sync failed on its
     * first read ("The robot map could not be read").
     */
    /**
     * The robot map read again every [savePollMs], [SAVE_POLLS] times at most, until the element recorded for [item]
     * shows in it: that map and the element, or null.
     */
    private suspend fun awaitCreated(before: RobotMap, item: SyncItem): Pair<RobotMap, MapShape>? {
        repeat(SAVE_POLLS) { poll ->
            mutable.update { it.copy(message = tr("Waiting for the robot to save the outline (${(poll + 1) * savePollMs / 1000} s)",
                "Attente de l'enregistrement du contour par le robot (${(poll + 1) * savePollMs / 1000} s)")) }
            delay(savePollMs.milliseconds)
            val map = port.readMap() ?: return@repeat
            MapSyncPlanner.created(before, map, item.kind, item.outline)?.let { found ->
                port.log("map_sync_saved_late", tr("Element shown by the robot ${(poll + 1) * savePollMs / 1000} s after the end", "Élément montré par le robot ${(poll + 1) * savePollMs / 1000} s après la fin"),
                    mapOf("key" to item.key, "waitMs" to (poll + 1) * savePollMs))
                mutable.update { it.copy(message = it.phase.label) }
                return map to found
            }
        }
        mutable.update { it.copy(message = it.phase.label) }
        return null
    }

    private suspend fun readMap(): RobotMap? {
        for (attempt in 1..MAP_READ_TRIES) {
            port.readMap()?.let { return it }
            if (attempt == MAP_READ_TRIES) break
            // 2026-12-08: after a robot restart the refusals went on for minutes and stopped once the gateway's robot
            // link was reopened (gateway app restarted by the user). First retry: the gateway reopens its link.
            if (attempt == 1) port.restartRobotLink()?.let { port.log("map_sync_read_relink_failed", tr("Gateway link not restarted: $it", "Liaison de la passerelle non relancée : $it")) }
            port.log("map_sync_read_retry", tr("Robot map not read: tried again ($attempt/${MAP_READ_TRIES - 1})", "Carte du robot non lue : nouvel essai ($attempt/${MAP_READ_TRIES - 1})"), mapOf("attempt" to attempt))
            mutable.update { it.copy(message = tr("Robot map not read: trying again in ${mapReadWaitMs / 1000} s", "Carte du robot non lue : nouvel essai dans ${mapReadWaitMs / 1000} s")) }
            delay(mapReadWaitMs.milliseconds)
            mutable.update { it.copy(message = it.phase.label) }
        }
        return null
    }

    /** One element; null after a failure (already reported). */
    private suspend fun sync(item: SyncItem, initial: RobotMap): Synced? {
        mark(item.key, ItemStatus.ACTIVE)
        // A passage ending outside the robot's zones is never saved: refused before driving it ([MapSyncPlanner.passageEndsOutside]).
        if (item.kind == SyncKind.PASSAGE) MapSyncPlanner.passageEndsOutside(initial, item.trace)?.let { fail(item.key, it); return null }
        cameraRetries = 0
        lastCameraLoss = null
        liftRetries = 0
        relinked = false
        val learnt = port.obstaclesLearnt()
        var before = initial
        // Zones merged into this one: deleted from the robot first, the joined outline then recorded ([MergedZones]).
        var absorbedLost = emptyList<MapShape>()
        var absorbedKept = emptyMap<Long, Long>()
        if (item.absorbed.isNotEmpty()) {
            val gone = deleteAbsorbed(item, before) ?: return null
            before = gone.map; absorbedLost = gone.lost; absorbedKept = gone.kept
        }
        var inside = MapSyncPlanner.insideTaskArea(before, item.kind, item.previous?.id)
        var trace = MapSyncPlanner.startNear(item.trace, item.kind.closed, port.robotPosition(), inside)
        // New zone whose whole outline lies inside an older version of it in the robot (2026-12-08: a month-old backup
        // restored brought back the robot's former copy of a zone the phone held as a zone to create, and the sync stopped
        // on "no point outside the robot's existing zones"). User: delete the existing area first. That older version is
        // deleted first, like a replaced zone ([deleteFirst]).
        // Also when the older version would split the new outline into pieces the robot refuses to save (-1130,
        // [MapSyncPlanner.splitUnlessDeleted]).
        val older = if (item.action == SyncAction.CREATE && item.previous == null && item.kind == SyncKind.ZONE)
            MapSyncPlanner.olderVersion(before, item.outline)?.takeIf { MapSyncPlanner.tooSmallUnlessDeleted(before, item.trace, it.id) || inside(trace.first()) || MapSyncPlanner.splitUnlessDeleted(before, item.trace, it.id) }
        else null
        var deletedFirst: DeletedFirst? = null
        if (older != null) {
            port.log("map_sync_delete_older", tr("Older version of the zone in the robot deleted first: the robot refuses a start inside it",
                "Ancienne version de la zone dans le robot supprimée d'abord : le robot refuse un départ à l'intérieur"),
                mapOf("key" to item.key, "older" to older.id, "olderName" to older.name))
            deletedFirst = deleteFirst(item, older, before) ?: return null
            before = deletedFirst.map
            inside = MapSyncPlanner.insideTaskArea(before, item.kind)
            trace = MapSyncPlanner.startNear(item.trace, item.kind.closed, port.robotPosition(), inside)
        }
        if (inside(trace.first())) {
            fail(item.key, tr("The outline has no point outside the robot's existing zones to start from: the robot refuses a new zone started inside them. Extend it beyond them, or record it with the Mammotion app",
                "Le contour n'a aucun point hors des zones existantes du robot pour démarrer : le robot refuse une nouvelle zone commencée à l'intérieur. Prolongez-le au-delà, ou enregistrez-la avec l'app Mammotion"))
            return null
        }
        // The firmware also refuses a start inside the zone being replaced (-1122, 2026-12-02 16:44: "Area B" made
        // smaller, its whole new outline inside the old one). Started outside it when the outline leaves
        // it, otherwise the old zone is deleted first, its corrected outline kept on the phone as a zone until recorded.
        val previous = item.previous
        if (previous != null && item.kind == SyncKind.ZONE) {
            val insideAll = MapSyncPlanner.insideTaskArea(before, item.kind)
            // 2026-12-08: a corrected zone driven in full twice, never saved (-1130): outside its current copy and its
            // neighbours, the new outline fell into two pieces. The current copy is deleted first.
            if (MapSyncPlanner.splitUnlessDeleted(before, item.trace, previous.id)) {
                port.log("map_sync_delete_first_split", tr("The current zone would split the new outline: deleted first", "La zone actuelle couperait le nouveau contour : supprimée d'abord"),
                    mapOf("key" to item.key, "previous" to previous.id))
                deletedFirst = deleteFirst(item, previous, before) ?: return null
            } else if (MapSyncPlanner.tooSmallUnlessDeleted(before, item.trace, previous.id)) {
                // 2026-12-25: the part outside the current copy and its neighbours was under the robot's smallest zone;
                // driven in full, the zone was not saved. The current copy is deleted first.
                port.log("map_sync_delete_first_small", tr("Outside the current zone the new outline is too small for the robot: current zone deleted first",
                    "Hors de la zone actuelle le nouveau contour est trop petit pour le robot : zone actuelle supprimée d'abord"),
                    mapOf("key" to item.key, "previous" to previous.id))
                deletedFirst = deleteFirst(item, previous, before) ?: return null
            } else if (insideAll(trace.first())) {
                val here = port.robotPosition()
                val outside = MapSyncPlanner.startNear(item.trace, item.kind.closed, here, insideAll)
                // 2026-12-08, user: rather the zone deleted first than a failed sync or a drive right across the zone to
                // the only start outside the old one (11 m away, while the outline passed 25 cm from the robot). The
                // start outside it is kept only when it is not much further than the nearest start.
                val detourM = here?.let { outside.first().distance(it) - trace.first().distance(it) } ?: 0.0
                if (!insideAll(outside.first()) && detourM <= FAR_START_M) trace = outside
                else {
                    port.log("map_sync_delete_first_chosen", item.title, mapOf("key" to item.key, "detourM" to detourM, "outsideStart" to !insideAll(outside.first())))
                    deletedFirst = deleteFirst(item, previous, before) ?: return null
                }
            }
        }
        // 2026-12-25: a moved passage recorded in full was not saved, -1114 "the channel already exists": the robot holds
        // one passage between two areas, and its current copy still linked them. The current copy is deleted first,
        // the new line kept on the phone as a passage to create until recorded.
        if (previous != null && item.kind == SyncKind.PASSAGE && deletedFirst == null) {
            port.log("map_sync_delete_first_passage", tr("Current passage deleted first: the robot refuses a second passage between the same areas",
                "Passage actuel supprimé d'abord : le robot refuse un second passage entre les mêmes zones"), mapOf("key" to item.key, "previous" to previous.id))
            deletedFirst = deleteFirst(item, previous, before) ?: return null
        }
        deletedFirst?.let { before = it.map }
        port.log("map_sync_item", item.title, mapOf("key" to item.key, "action" to item.action.name, "kind" to item.kind.name,
            "traceM" to item.traceM, "previous" to item.previous?.id, "corrections" to item.correctionIds))
        val here = port.robotPosition()
        if (here == null || here.distance(trace.first()) > ARRIVED_M) {
            phase(SyncPhase.TRANSIT, item.key)
            var reason = pausable { retryRefusedTurn { port.driveTo(MapSyncPlanner.approaches(trace, item.kind, item.outline), unrecorded(item), within(item)) } }
            // The robot would not turn or move towards that start (or no path to it): another start on the outline,
            // needing the least turning from where the robot faces, up to [OTHER_STARTS] times.
            // Robot ignoring the gateway's drive commands (no rotation, no translation, -2804): the gateway's link to it is
            // restarted once and the same start tried again before others (2026-12-05, cured by restarting the gateway).
            if (reason != null && !relinked && IGNORED.any { it in reason }) {
                relinked = true
                mutable.update { it.copy(message = tr("Robot ignoring drive commands: restarting the gateway's link to it", "Robot sourd aux ordres de déplacement : relance de la liaison de la passerelle")) }
                val failed = port.restartRobotLink()
                port.log("map_sync_relink_result", failed?.let { tr("Robot link not restarted: $it", "Liaison robot non relancée : $it") }
                    ?: tr("Robot link restarted: start tried again", "Liaison robot relancée : nouvel essai du départ"), mapOf("reason" to reason, "failed" to failed))
                mutable.update { it.copy(message = it.phase.label) }
                if (failed == null) reason = pausable { retryRefusedTurn { port.driveTo(MapSyncPlanner.approaches(trace, item.kind, item.outline), unrecorded(item), within(item)) } }
            }
            val tried = mutableListOf(trace.first())
            val startOk = if (item.previous != null && item.kind == SyncKind.ZONE) MapSyncPlanner.insideTaskArea(before, item.kind) else inside
            // Refused by the planning before any movement: cheap to try, more starts (2026-12-08: the start chosen lay in
            // a narrow tip of the outline where no approach point left room for the chassis; every move refused).
            fun budget(r: String) = if (PLAN_REFUSED.any { it in r }) PLANNED_STARTS else OTHER_STARTS
            while (reason != null && tried.size <= budget(reason) && (STUCK + PLAN_REFUSED).any { it in reason }) {
                val other = MapSyncPlanner.otherStart(item.trace, item.kind.closed, port.robotPosition(), port.robotHeading(), startOk, tried) ?: break
                port.log("map_sync_other_start", tr("Start moved along the outline after: $reason", "Départ déplacé le long du contour après : $reason"),
                    mapOf("x" to other.first().x, "y" to other.first().y, "attempt" to tried.size, "reason" to reason))
                mutable.update { it.copy(message = tr("Trying another start on the outline (${tried.size}/${budget(reason)})", "Essai d'un autre départ sur le contour (${tried.size}/${budget(
                    reason
                )})")) }
                tried += other.first(); trace = other
                reason = pausable { retryRefusedTurn { port.driveTo(MapSyncPlanner.approaches(trace, item.kind, item.outline), unrecorded(item), within(item)) } }
            }
            // 2026-12-08: the only part of a corrected zone outside its robot copy, where the recording had to start, lay
            // past a garden bed; the mower drove into the bed and stalled, twice. The robot cannot reach a start outside
            // its copy: the copy is deleted first (outline kept on the phone, as for an outline inside it) and the
            // recording started on the outline near the robot.
            val stuckPrevious = previous
            if (reason != null && deletedFirst == null && stuckPrevious != null && item.kind == SyncKind.ZONE && STALLED.any { it in reason }) {
                port.log("map_sync_start_unreachable", tr("Start outside the former zone unreachable: former zone deleted first", "Départ hors de l'ancienne zone inaccessible : ancienne zone d'abord supprimée"),
                    mapOf("key" to item.key, "x" to trace.first().x, "y" to trace.first().y, "reason" to reason))
                val deleted = deleteFirst(item, stuckPrevious, before) ?: return null
                deletedFirst = deleted
                before = deleted.map
                val free = MapSyncPlanner.insideTaskArea(before, item.kind)
                trace = MapSyncPlanner.startNear(item.trace, item.kind.closed, port.robotPosition(), free)
                if (free(trace.first())) {
                    fail(item.key, tr("The outline has no point outside the robot's other zones to start from: its corrected outline is kept on the phone as a zone to create",
                        "Le contour n'a aucun point hors des autres zones du robot pour démarrer : son contour corrigé est gardé sur le téléphone comme zone à créer"))
                    return null
                }
                reason = if (port.robotPosition()?.let { it.distance(trace.first()) <= ARRIVED_M } == true) null
                    else pausable { retryRefusedTurn { port.driveTo(MapSyncPlanner.approaches(trace, item.kind, item.outline), unrecorded(item), within(item)) } }
            }
            reason?.let { interrupted(item, learnt, tr("Move to the start refused or interrupted: $it", "Trajet vers le début refusé ou interrompu : $it")); return null }
        }
        // Join onto the outline before recording, in a straight line at a shallow angle (never facing the boundary).
        val from = port.robotPosition()
        // Driven to the start and stopped just short of it (arrival tolerance): recorded from there, or joined at that
        // start first. 2026-12-08, user: the robot drove past the start, turned round, drove back, turned round again
        // and only then recorded. It had stopped 11 cm from the start, facing along the outline; the join chose the
        // start again, and with the points ahead too near the old zone and the near ones needing a turn, took one
        // 0.6 m behind it.
        val atStart = from != null && from.distance(trace.first()) <= AT_START_M && !inside(trace.first())
        if (from != null && from.distance(trace.first()) > MapSyncPlanner.JOINED_M && !(atStart && !inside(from))) {
            val options = MapSyncPlanner.joins(trace, item.kind.closed, from, inside, port.robotHeading()).filter { !inside(it.first()) }
                .let { all -> if (atStart) listOf(trace) + all.filter { it.first() != trace.first() } else all }
            var chosen = port.firstDrivable(options.map { listOf(from) + it.take(2) })?.let { options[it] }
            // No straight join from here: driven to the start the usual way, then the join looked for again, before giving
            // up (2026-12-20: refused once, then joined from almost the same place on the next try).
            if (chosen == null) {
                port.log("map_sync_join_moved", tr("No straight join from here: moving to the start of the outline first", "Aucun raccord droit depuis ici : déplacement au début du contour d'abord"),
                    mapOf("key" to item.key, "x" to from.x, "y" to from.y))
                val moved = pausable { retryRefusedTurn { port.driveTo(MapSyncPlanner.approaches(trace, item.kind, item.outline), unrecorded(item), within(item)) } }
                val there = port.robotPosition()
                if (moved == null && there != null) {
                    val again = MapSyncPlanner.joins(trace, item.kind.closed, there, inside, port.robotHeading()).filter { !inside(it.first()) }
                    chosen = if (there.distance(trace.first()) <= MapSyncPlanner.JOINED_M) trace
                        else port.firstDrivable(again.map { listOf(there) + it.take(2) })?.let { again[it] }
                }
            }
            if (chosen == null) {
                fail(item.key, tr("No safe way to join the outline from here: record it with the Mammotion app",
                    "Aucun raccord sûr vers le contour depuis ici : enregistrez-le avec l'app Mammotion")); return null
            }
            // Mower-placed edge: the join onto it leaves the saved obstacles out too, as its recording does (2026-12-08: the
            // join to an edge beside a shrub stopped 2 s in, "Local obstacle inside the robot envelope"). Bumper and camera
            // still stop the robot.
            port.recordExactly(item.exact || item.drivenEdge)
            val picked: List<Point> = chosen
            val joined = try { pausable { retryRefusedTurn { port.driveExact(listOf(port.robotPosition() ?: from, picked.first())) } } }
                finally { port.recordExactly(false) }
            joined?.let { interrupted(item, learnt, tr("Join onto the outline interrupted: $it", "Raccord au contour interrompu : $it")); return null }
            trace = picked
        }
        phase(SyncPhase.STARTING, item.key)
        recording = true
        port.startRecording(item.kind)?.let { reason ->
            // [fail] stops then cancels the recording (the STOP purges the queue: a cancel sent before it is lost).
            // The robot refuses without an error: say the likely reason when the app can tell (2026-12-25, user).
            val likely = MapSyncPlanner.unstartedReason(before, item.kind, port.robotPosition())
            val robotError = port.robotErrorSince(state.value.startedAtMs ?: 0L)
            port.log("map_sync_unstarted", tr("Recording not started by the robot", "Enregistrement non démarré par le robot"),
                mapOf("key" to item.key, "reason" to reason, "likely" to likely, "robotError" to robotError))
            fail(item.key, tr("The robot did not start recording: $reason", "Le robot n'a pas démarré l'enregistrement : $reason") +
                (robotError?.let { tr(" · robot error: $it", " · erreur robot : $it") } ?: "") +
                (likely?.let { tr(" · likely because $it", " · probablement parce que $it") } ?: "")); return null
        }
        phase(SyncPhase.RECORDING, item.key)
        mutable.update { it.copy(progress = 0.0) }
        traceRecorded(item, trace)?.let { reason ->
            // Where it gave up: how far round, and where the robot stands (2026-12-17, user: more actual details).
            val totalM = MapSyncPlanner.length(trace)
            val doneM = (state.value.progress ?: 0.0) * totalM
            val at = port.robotPosition()?.let { tr(", robot at (%.1f, %.1f)", ", robot en (%.1f ; %.1f)").format(fr.luba.poc.i18n.I18n.locale, it.x, it.y) }.orEmpty()
            val where = tr("after %.0f of %.0f m", "après %.0f m sur %.0f").format(fr.luba.poc.i18n.I18n.locale, doneM, totalM) + at
            interrupted(item, learnt, tr("Outline interrupted $where, recording abandoned: $reason", "Contour interrompu $where, enregistrement abandonné : $reason")); return null
        }
        phase(SyncPhase.SAVING, item.key)
        val ended = port.endRecording(item.kind)
        recording = false
        phase(SyncPhase.VERIFYING, item.key)
        val after = readMap() ?: run {
            fail(item.key, tr("The robot map could not be read again: check it in the Mammotion app", "La carte du robot n'a pas pu être relue : vérifiez-la dans l'app Mammotion"))
            return null
        }
        var read = after
        var created = MapSyncPlanner.created(before, read, item.kind, item.outline)
        // The robot adds the element to its list 10-20 s after the end of the recording (2026-12-17: 13 and 19 s). Read
        // whole, the map took that long by itself; read from the list alone (1.49.17) it came back after 3 s, saw nothing
        // and failed an 82 m outline the robot was still saving. Asked again until it shows, before the explicit save.
        created = created ?: awaitCreated(before, item)?.also { read = it.first }?.second
        if (created == null) {
            // Not saved by the end of the recording alone: explicit save of the mapping (BLE), then read again once.
            port.log("map_sync_save", tr("Element missing after the end of the recording: explicit save", "Élément absent après la fin de l'enregistrement : sauvegarde explicite"),
                mapOf("key" to item.key, "elements" to read.shapes.size))
            port.saveRecording()
            read = readMap() ?: read
            created = MapSyncPlanner.created(before, read, item.kind, item.outline) ?: awaitCreated(before, item)?.also { read = it.first }?.second
        }
        if (created == null) {
            // Say why when the app can tell (2026-12-25, user): the robot's own error if one came, otherwise the rule of
            // the robot's that the recording broke; the robot ends such a recording silently.
            val robotError = port.robotErrorSince(state.value.startedAtMs ?: 0L)
            val reason = MapSyncPlanner.unsavedReason(before, item) ?: MapSyncPlanner.unstartedReason(before, item.kind, port.robotPosition())
                ?.takeIf { item.kind == SyncKind.PASSAGE }?.let { tr("at the end $it", "à la fin, $it") }
            port.log("map_sync_unsaved", tr("Recorded element not saved by the robot", "Élément enregistré non sauvegardé par le robot"),
                mapOf("key" to item.key, "robotError" to robotError, "reason" to reason))
            val why = when {
                robotError != null -> tr("robot error: $robotError", "erreur robot : $robotError") + (reason?.let { tr("; likely because $it", " ; probablement parce que $it") } ?: "")
                reason != null -> tr("the robot gave no error; likely because $reason", "le robot n'a donné aucune erreur ; probablement parce que $reason")
                else -> tr("the robot gave no error or reason", "le robot n'a donné ni erreur ni raison")
            }
            fail(item.key, (ended?.let { "$it · " } ?: "") + tr("the robot did not save the new element ($why): nothing was changed on the phone",
                "le robot n'a pas enregistré le nouvel élément ($why) : rien n'a été modifié sur le téléphone"))
            return null
        }
        port.log("map_sync_recorded", tr("Element recorded by the robot", "Élément enregistré par le robot"), mapOf("key" to item.key, "hash" to created.id, "points" to created.points.size))
        // User: zones are made of placed points, more exact than the path the robot records round them. Those points
        // stay the zone's outline on the phone, the base of every later edit and sync.
        // Zone saved short (the robot closed it early, [MapSyncPlanner.pinches]): the phone shows what the robot really has,
        // not the placed points, so the missing part can be seen and added back.
        val short = if (item.kind == SyncKind.ZONE) MapSyncPlanner.recordedShort(item.outline, created.points) else null
        if (short != null) port.log("map_sync_recorded_short", tr("The robot saved the zone short: %.1f m² of the placed points missing".format(short),
            "Le robot a enregistré la zone incomplète : %.1f m² des points placés manquent".format(short)), mapOf("key" to item.key, "hash" to created.id, "missingM2" to short))
        // Placed points kept even when short: the missing part shows hatched, and the sync page offers to split it off
        // as a new zone ([MapSyncPlanner.shortZones]).
        if (item.kind == SyncKind.ZONE) port.keepOutline(created.id, item.outline, listOfNotNull(previous?.id, older?.id) + item.absorbed)
        // The passage too: the robot's copy ends on the edge of the areas; the drawn ends, deeper inside, stay the base.
        if (item.kind == SyncKind.PASSAGE) port.keepPassage(created.id, item.outline, listOfNotNull(previous?.id, older?.id))
        val shortNote = short?.let { tr("the robot closed the zone early: about %.0f m² of it is missing from its map (hatched); split it off at the top of this page and sync it".format(it),
            "le robot a fermé la zone trop tôt : environ %.0f m² manquent dans sa carte (hachurés) ; séparez-les en haut de cette page et synchronisez-les".format(it)) }
        if (shortNote != null) port.failed(shortNote)
        var map = read
        var lost = (deletedFirst?.lost ?: emptyList()) + absorbedLost
        var keptLost = (deletedFirst?.kept ?: emptyMap()) + absorbedKept
        if (previous != null && deletedFirst == null) {
            phase(SyncPhase.DELETING, item.key)
            port.deleteElement(item.kind, previous.id)?.let { reason ->
                fail(item.key, tr("New element recorded but the former one was not deleted ($reason): delete it in the Mammotion app",
                    "Nouvel élément enregistré mais l'ancien n'a pas été supprimé ($reason) : supprimez-le dans l'app Mammotion"))
                return null
            }
            val cleaned = readMap() ?: run {
                fail(item.key, tr("The robot map could not be read after the deletion: check it in the Mammotion app",
                    "La carte du robot n'a pas pu être relue après la suppression : vérifiez-la dans l'app Mammotion"))
                return null
            }
            if (cleaned.shapes.any { it.id == previous.id }) {
                fail(item.key, tr("New element recorded but the former one is still in the robot: delete it in the Mammotion app",
                    "Nouvel élément enregistré mais l'ancien est toujours dans le robot : supprimez-le dans l'app Mammotion"))
                return null
            }
            lost = MapSyncPlanner.lost(read, cleaned, setOf(previous.id))
            if (lost.isNotEmpty()) port.log("map_sync_lost", tr("Elements removed by the robot with the former one", "Éléments supprimés par le robot avec l'ancien"),
                mapOf("key" to item.key, "lost" to lost.map { it.id }))
            keptLost = keepLost(item.key, lost)
            map = cleaned
        }
        val kept = MapSyncPlanner.remaining(port.corrections(), item).filter { it.id != deletedFirst?.keptZone }
        val savedNote = if (item.correctionIds.isEmpty() || port.saveCorrections(kept)) null
            else tr("the corrections it replaces could not be removed from the phone: disable them", "les corrections qu'il remplace n'ont pas pu être retirées du téléphone : désactivez-les")
        mark(item.key, ItemStatus.DONE, listOfNotNull(tr("Mammotion element ${created.id}", "Élément Mammotion ${created.id}"), savedNote, shortNote,
            if (lost.isNotEmpty()) tr("${lost.size} element(s) removed with it, recorded again next", "${lost.size} élément(s) supprimé(s) avec lui, réenregistré(s) ensuite") else null).joinToString(" · "))
        mutable.update { it.copy(progress = null) }
        return Synced(map, lost, keptLost)
    }

    /**
     * Drives [trace] while the robot records; null once driven. A link failure (GATT write not confirmed, link lost) is
     * resumed: the robot keeps its recording state, the link comes back within seconds, and the rest of the outline is
     * driven from where the robot stopped (2026-12-02 11:01, 11:15, 11:18: three outlines lost to a 1.5 s Bluetooth
     * stall, on 2.4 GHz and on 5 GHz alike). Any other stop (corridor, bumper, user) is not resumed.
     */
    private suspend fun traceRecorded(item: SyncItem, trace: List<Point>): String? {
        port.recordThroughPlants(item.shapeId.takeIf { item.kind == SyncKind.ZONE })
        port.recordExactly(item.exact || item.drivenEdge)
        try { return traceRecordedOnce(item, trace) } finally { port.recordThroughPlants(null); port.recordExactly(false) }
    }

    private suspend fun traceRecordedOnce(item: SyncItem, trace: List<Point>): String? {
        val total = MapSyncPlanner.length(trace)
        var rest = trace; var doneM = 0.0; var resumes = 0; var backs = 0; var strayM = 0.0
        while (true) {
            val restM = MapSyncPlanner.length(rest)
            var reached = 0.0
            val failures = port.linkFailures()
            val paused = pauses
            val reason = port.driveTrace(rest, item.kind) { p ->
                reached = p.coerceIn(0.0, 1.0)
                mutable.update { it.copy(progress = if (total > 0) ((doneM + reached * restM) / total).coerceIn(0.0, 1.0) else reached) }
            } ?: return null
            // Paused by the user, stopped by the camera's lost image or by a brief lift (tried again after a wait): the robot kept
            // recording where it stopped; the rest is driven from there.
            val userPause = pauses != paused
            // Stopped by the camera for an object: the user is asked, with the frame, whether to ignore it ([CameraCheck]).
            val checked = !userPause && cameraAnswer(reason)
            if (userPause || checked || cameraRetry(reason) || liftRetry(reason, true)) {
                if (userPause) state.first { !it.paused || !it.running }
                val here = port.robotPosition() ?: return reason
                val left = MapSyncPlanner.remaining(rest, here, reached * restM) ?: return tr("Robot ${"%.1f".format(MapSyncPlanner.offLine(rest, here))} m off the outline after the pause, not resumed",
                    "Robot à ${"%.1f".format(MapSyncPlanner.offLine(rest, here))} m du contour après la pause, non repris")
                doneM = total - MapSyncPlanner.length(left)
                rest = left
                port.log("map_sync_resume", tr("Outline resumed after the stop", "Contour repris après l'arrêt"),
                    mapOf("x" to here.x, "y" to here.y, "leftM" to MapSyncPlanner.length(left)))
                continue
            }
            // Left the safe area beside the outline: backed straight along the outline already driven, still recording,
            // then driven on from there. 2026-12-08, user: the robot strayed 17 cm off a mower-placed edge and the whole
            // outline was abandoned; it should retrace back to where it should be and carry on.
            // Driven well past the last stray since: that one was recovered, a new stray gets every try again
            // (user, 2026-12-17: the counter is for one spot, not the whole outline).
            if (backs > 0 && doneM + reached * restM > strayM + BACK_RECOVERED_M) backs = 0
            if (OUTSIDE.any { it in reason } && backs < MAX_BACKS) {
                // Measured along the whole outline: a second back-off goes further back than the first one's resume
                // point. 2026-12-17: the second one, measured on the rest only, aimed at that point again, the robot
                // ended 0.6 m behind it, was not found on the rest and the outline was abandoned with a try left.
                val drivenM = doneM + reached * restM
                if (backs == 0) strayM = drivenM
                val target = MapSyncPlanner.behind(trace, drivenM, BACK_ALONG_M) ?: return reason
                backs++
                port.log("map_sync_back_along", tr("Outline left the safe area: backing along it ($backs/$MAX_BACKS)", "Contour sorti de la surface sûre : recul le long du contour ($backs/$MAX_BACKS)"),
                    mapOf("reason" to reason, "attempt" to backs, "x" to target.x, "y" to target.y))
                mutable.update { it.copy(message = tr("Off the outline: backing along it ($backs/$MAX_BACKS)", "Hors du contour : recul le long de celui-ci ($backs/$MAX_BACKS)")) }
                port.backTo(target)?.let { return "$reason; ${tr("back-off", "recul")}: $it" }
                mutable.update { it.copy(message = it.phase.label) }
                val here = port.robotPosition() ?: return reason
                val left = MapSyncPlanner.remaining(trace, here, (drivenM - BACK_ALONG_M).coerceAtLeast(0.0))
                    ?: return tr("$reason; robot ${"%.2f".format(MapSyncPlanner.offLine(trace, here))} m off the outline after backing along it, at (${"%.1f".format(here.x)}, ${"%.1f".format(here.y)})",
                        "$reason ; robot à ${"%.2f".format(MapSyncPlanner.offLine(trace, here))} m du contour après le recul, en (${"%.1f".format(here.x)}, ${"%.1f".format(here.y)})")
                doneM = total - MapSyncPlanner.length(left)
                rest = left
                port.log("map_sync_resume", tr("Outline resumed after backing along it", "Contour repris après le recul"),
                    mapOf("x" to here.x, "y" to here.y, "leftM" to MapSyncPlanner.length(left)))
                continue
            }
            if (port.linkFailures() == failures || resumes >= MAX_RESUMES) return reason
            port.log("map_sync_link_wait", tr("Outline paused by a link failure: waiting for the link", "Contour suspendu par une panne de liaison : attente de la liaison"),
                mapOf("reason" to reason, "resume" to resumes + 1))
            if (!port.awaitRecordingLink(RESUME_WAIT_MS)) return reason
            val here = port.robotPosition() ?: return reason
            val left = MapSyncPlanner.remaining(rest, here, reached * restM) ?: return tr("$reason (robot ${"%.1f".format(MapSyncPlanner.offLine(rest, here))} m off the outline, not resumed)",
                "$reason (robot à ${"%.1f".format(MapSyncPlanner.offLine(rest, here))} m du contour, non repris)")
            doneM = total - MapSyncPlanner.length(left)
            rest = left; resumes++
            port.log("map_sync_resume", tr("Link back, robot still recording: outline resumed", "Liaison revenue, robot toujours en enregistrement : contour repris"),
                mapOf("resume" to resumes, "x" to here.x, "y" to here.y, "leftM" to MapSyncPlanner.length(left)))
        }
    }

    /** Objects already reported ([objectsInTheWay]) and when: started again within [OBJECTS_ACK_MS], the sync goes on. */
    private val objectsReported = mutableMapOf<String, Long>()

    /**
     * True (sync failed, nothing deleted or driven) when a known object lies within [OBJECT_CLEAR_M] of the chassis side
     * along a zone or passage to record: the robot drives the outline with its centre on it, half the chassis beyond.
     * Reported once: started again within [OBJECTS_ACK_MS], the same objects no longer stop it.
     * 2026-12-17: the outline ran 10 cm from the wheelie bins; the robot glanced off them 3 m before closing it and the
     * 81 m recording was abandoned. The camera had stopped for them hours before ("suitcase").
     */
    private fun objectsInTheWay(items: Collection<SyncItem>): Boolean {
        val objects = port.knownObjects()
        if (objects.isEmpty()) return false
        val half = fr.luba.poc.obstacles.RobotEnvelope.active.halfWidthM
        val close = items.filter { it.kind == SyncKind.ZONE || it.kind == SyncKind.PASSAGE }.flatMap { item ->
            objects.mapNotNull { o ->
                val clear = MapSyncPlanner.offLine(item.trace, o.point) - o.radiusM - half
                if (clear < OBJECT_CLEAR_M) Triple(item, o, clear) else null
            }
        }.sortedBy { it.third }
        if (close.isEmpty()) return false
        val now = now()
        objectsReported.entries.removeAll { now - it.value > OBJECTS_ACK_MS }
        val fresh = close.filter { it.second.id !in objectsReported }
        port.log(if (fresh.isEmpty()) "map_sync_objects_accepted" else "map_sync_objects_close",
            tr("Known objects close to an outline", "Objets connus près d'un contour"),
            mapOf("objects" to close.map { (item, o, clear) -> mapOf("key" to item.key, "id" to o.id, "label" to o.label, "x" to o.point.x, "y" to o.point.y, "clearM" to clear) }))
        if (fresh.isEmpty()) return false
        close.forEach { objectsReported[it.second.id] = now }
        val list = fresh.take(3).joinToString("; ") { (item, o, clear) ->
            val where = "(%.1f, %.1f)".format(java.util.Locale.ROOT, o.point.x, o.point.y)
            val gap = if (clear < 0) tr("under the mower", "sous le robot") else tr("${(clear * 100).toInt()} cm from the mower", "à ${(clear * 100).toInt()} cm du robot")
            tr("${item.title}: ${o.label} at $where, $gap", "${item.title} : ${o.label} en $where, $gap")
        } + if (fresh.size > 3) tr(" and ${fresh.size - 3} more", " et ${fresh.size - 3} de plus") else ""
        fail(null, tr("An outline passes beside a known object: $list. The mower's middle follows the outline, half of it beyond: move the object, or the outline ${"%.1f".format(java.util.Locale.ROOT, half + OBJECT_CLEAR_M)} m away from it. Start again within 30 min to sync anyway.",
            "Un contour passe à côté d'un objet connu : $list. Le milieu du robot suit le contour, une moitié au-delà : déplacez l'objet, ou le contour à ${"%.1f".format(java.util.Locale.ROOT, half + OBJECT_CLEAR_M)} m de lui. Relancez dans les 30 min pour synchroniser quand même."))
        return true
    }

    private fun phase(phase: SyncPhase, key: String?) = mutable.update { it.copy(phase = phase, currentKey = key, message = phase.label) }

    private fun mark(key: String, status: ItemStatus, note: String? = null) = mutable.update { run ->
        run.copy(currentKey = key, items = run.items.map { if (it.item.key == key) it.copy(status = status, note = note ?: it.note) else it })
    }

    /**
     * A drive of [item] stopped: when the camera saved a fixed object meanwhile (more than [learnt]), the robot stops,
     * the recording is abandoned and the item waits to be planned again round it ([run]); otherwise [fail].
     */
    private fun interrupted(item: SyncItem, learnt: Long, reason: String) {
        if (port.obstaclesLearnt() <= learnt) return fail(item.key, reason)
        halt(reason)
        retryKey = item.key
        mark(item.key, ItemStatus.PENDING, tr("Obstacle seen by the camera: outline planned again round it", "Obstacle vu par la caméra : contour replanifié autour"))
        port.log("map_sync_obstacle_retry", reason, mapOf("key" to item.key))
    }

    private fun fail(key: String?, reason: String) {
        // STOP first, then the cancel, as in [halt]: the STOP purges the BLE queue, which dropped a cancel queued before
        // it (2026-12-02 10:41:18, robot left in its recording state 31 after "Outline interrupted").
        port.stopMotion(reason)
        // Also a recording the robot kept open after its end was asked (2026-12-25: a passage end it ignored left it in
        // state 34 after the failure, until the app was restarted).
        if (recording || port.recordingLeftOver()) { recording = false; port.cancelRecording() }
        if (key != null) mark(key, ItemStatus.FAILED, reason)
        finish(SyncPhase.FAILED, reason)
    }

    private fun finish(phase: SyncPhase, message: String) {
        mutable.update { run ->
            run.copy(phase = phase, message = message, progress = null, finishedAtMs = now(),
                items = run.items.map { if (it.status == ItemStatus.PENDING || it.status == ItemStatus.ACTIVE) it.copy(status = ItemStatus.SKIPPED) else it })
        }
        port.log("map_sync_end", message, mapOf("phase" to phase.name, "done" to state.value.done, "items" to state.value.items.map { "${it.item.key}:${it.status.name}" }))
        if (phase == SyncPhase.FAILED) port.failed(message)
    }

    companion object {
        /** Robot already at the start of the outline: no move before the recording. */
        const val ARRIVED_M = 0.3
        /** Prefix of the pseudo-keys choosing an element by its phone shape ([MapSyncRunner.retryKeys]). */
        private const val SHAPE_KEY = "shape:"
        /** Outlines planned again round obstacles the camera saw, per sync. */
        const val MAX_OBSTACLE_RETRIES = 2
        /**
         * Robot this close to the start it was driven to: recorded from where it stopped, no other join. Below the
         * nearest approach point ([MapSyncPlanner.APPROACH_M]), whose join onto the outline is kept.
         */
        const val AT_START_M = 0.2
        /**
         * Start outside the zone being replaced further than this beyond the nearest start of its outline (from the
         * robot): the zone is deleted first and the outline started near the robot instead.
         */
        const val FAR_START_M = 3.0
    }
}

/** Wait after abandoning a leftover recording, for the robot to leave its recording state. */
private const val LEFTOVER_CANCEL_WAIT_MS = 2_000L
/** Robot error of a turn on the spot it refuses ([MapSyncRunner.retryRefusedTurn]). */
private const val TURN_REFUSED = "-2804"
private const val TURN_RETRIES = 2
private const val TURN_RETRY_WAIT_MS = 3_000L
/** Gateway/pilot stop when the robot does not translate for 3 s ([fr.luba.poc.diagnostics.MotionProgressGuard]), both languages. */
private val NO_TRANSLATION = listOf("no translation for", "aucune translation depuis")
/** The robot ignored the drive (no rotation, no translation, refused as delayed): worth restarting the gateway's link. */
private val IGNORED = listOf(TURN_REFUSED, "Turn blocked", "Rotation bloquée", "no translation for", "aucune translation depuis")
/** Other starts on the outline tried after the move to the start failed for one of [STUCK]. */
private const val OTHER_STARTS = 2
/** Move to the start refused by the planning before any movement (both languages), and the other starts tried then. */
private val PLAN_REFUSED = listOf("Navigation refused", "Navigation refusée")
private const val PLANNED_STARTS = 8
/** Failures of the move to the start worth another start: refused or blocked turn, no translation, no path (both languages). */
private val STUCK = listOf(TURN_REFUSED, "Turn blocked", "Rotation bloquée", "no translation for", "aucune translation depuis",
    "No safe path to this point", "Aucun chemin sûr jusqu")
/** Move to the start stopped with the wheels turning and the robot not moving ([fr.luba.poc.diagnostics.LiftGuard], both languages). */
private val STALLED = listOf("Wheels commanded without progress", "Roues commandées sans progression")
/** Moves to the outline tried again after that stop. */
private const val STALL_RETRIES = 2
/** Drives stopped by the gateway camera's lost image tried again, per element, and the wait before each. */
private const val CAMERA_RETRIES = 3
/** Camera object stops answered on the drives to the starts within one sync ([MapSyncRunner.cameraApproach]). */
private const val CAMERA_APPROACH_RETRIES = 5
private const val CAMERA_RETRY_WAIT_MS = 5_000L
/** Stop for a lift the robot reported ([fr.luba.poc.ble.RobotBle] lift errors), both languages. */
private val LIFTED = listOf("Lift reported by the robot", "Soulèvement signalé par le robot")
/**
 * A lift, also when the drive stopped on the bare robot error: 2026-12-08, "Robot error -2801" ended an outline
 * without the lift wording, and was not tried again.
 */
private fun lifted(reason: String): Boolean = LIFTED.any { it in reason } ||
    (("error" in reason.lowercase() || "erreur" in reason.lowercase()) &&
        LiftGuard.LIFT_CODES.any { code -> Regex("(?<![0-9])-?$code(?![0-9])").containsMatchIn(reason) })
/** Reads of the robot map before giving up, and the wait between them. */
private const val MAP_READ_TRIES = 3
private const val MAP_READ_WAIT_MS = 10_000L
/** Reads of the robot map waiting for a recorded element to show ([MapSyncRunner.awaitCreated]): 45 s at most. */
private const val SAVE_POLL_MS = 3_000L
private const val SAVE_POLLS = 15
/** Robot moved this far since the last lost camera image: the image came back, the count starts again. */
private const val CAMERA_PROGRESS_M = 0.5
/** Drives stopped by a lift tried again, per element, and the longest wait for the robot back on its wheels before each. */
private const val LIFT_RETRIES = 3
private const val LIFT_WAIT_MS = 60_000L
/** Stops for leaving the safe area beside the outline (pilot and gateway checks, both languages). */
private val OUTSIDE = listOf("Robot footprint outside the safe area", "Emprise du robot hors de la surface sûre",
    "Robot outside the navigable area", "Robot hors de la surface navigable",
    "Robot envelope outside the safe corridor", "Enveloppe robot hors du couloir sûr")
/** Back-offs along the outline per outline, and how far back along the outline each one goes. */
private const val MAX_BACKS = 3
private const val BACK_ALONG_M = 0.5
/** Gap wanted between the chassis side and a known object along an outline ([MapSyncRunner.objectsInTheWay]). */
private const val OBJECT_CLEAR_M = 0.10
/** Objects reported once are accepted when the sync is started again within this time. */
private const val OBJECTS_ACK_MS = 30 * 60_000L

/** Object known on the ground: [radiusM] its size around [point]; [id] stable across syncs. */
data class SeenObject(val id: String, val label: String, val point: Point, val radiusM: Double)
/** Driven this far past the point of the last stray: the back-off counter starts again. */
private const val BACK_RECOVERED_M = 2.0
/** Link failures resumed in one outline before it is abandoned. */
private const val MAX_RESUMES = 10
/** Wait for the link (automatic reconnection about 8 s in the field) with the robot still recording. */
private const val RESUME_WAIT_MS = 20_000L
