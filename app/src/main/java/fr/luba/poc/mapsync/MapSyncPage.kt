package fr.luba.poc.mapsync

import fr.luba.poc.map.drawLocalObstacles
import fr.luba.poc.ui.components.DialogSystemBars
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import fr.luba.poc.camera.LiveCameraView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.ble.RobotUi
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.MapCorrections
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.map.ShapeKind
import fr.luba.poc.map.drawLuba
import fr.luba.poc.map.kind
import fr.luba.poc.simulation.PathFollower
import fr.luba.poc.ui.components.LubaCard
import fr.luba.poc.ui.components.DangerPillButton
import fr.luba.poc.ui.components.LubaDialog
import fr.luba.poc.ui.components.NoteTone
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.components.SecondaryPillButton
import fr.luba.poc.ui.components.StatusNote
import kotlinx.coroutines.launch
import fr.luba.poc.ui.components.TextAction
import fr.luba.poc.ui.theme.LubaColors
import fr.luba.poc.ui.theme.MammotionColors
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import androidx.compose.runtime.rememberCoroutineScope
import fr.luba.poc.manual.CorrectionDrivePanel
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** Page state kept while the app runs: opened from the Map sheet, elements left out of the sync, element shown. */
object MapSyncScreen {
    var open by mutableStateOf(false)
    var excluded by mutableStateOf(emptySet<String>())
    var focused by mutableStateOf<String?>(null)
    /** Robot element picked in the "Delete from the robot" list, outlined on the map. */
    var focusedShape by mutableStateOf<Long?>(null)
}

/** Full-screen sync page, opened from the Map sheet (kept outside MapScreen, at its register limit). */
@Composable
fun MapSyncHost(robot: RobotBle, state: RobotUi) {
    if (!MapSyncScreen.open) return
    Dialog(onDismissRequest = { MapSyncScreen.open = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
            dismissOnBackPress = false, dismissOnClickOutside = false)) {
        DialogSystemBars()
        MapSyncPage(robot, state, onClose = { MapSyncScreen.open = false })
    }
}

/**
 * **Sync with the Mammotion app**: lists the differences between the corrected map (Mammotion map + local
 * corrections) and the Mammotion map held by the robot, lets the user leave some out, warns that the robot will drive
 * every outline on its own, then follows the sync live (map, phase, outline progress, element states, STOP).
 */
@Composable
fun MapSyncPage(robot: RobotBle, state: RobotUi, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val run by robot.mapSync.state.collectAsState()
    var items by remember { mutableStateOf<List<SyncItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val exact by robot.mapSyncInset.collectAsState()
    val plants by robot.mapSyncPlants.collectAsState()
    // Differences recomputed on every map or correction change, not during a sync (its own list is shown then); also
    // when a zone's "drive through plants" switch changes, which changes the obstacles it is checked against.
    LaunchedEffect(state.mammotionMap, state.mapCorrections, run.running, exact, plants) {
        if (run.running) return@LaunchedEffect
        error = null
        items = try { robot.mapSyncDifferences() } catch (e: Exception) { error = e.message ?: e.javaClass.simpleName; emptyList() }
    }
    val robotPoint = state.telemetry.x?.let { x -> state.telemetry.y?.let { y -> Point(x, y) } }?.takeIf { it.x.isFinite() && it.y.isFinite() }
    MapSyncContent(state.mammotionMap, items, error, run, robot.mapSyncRefusal(),
        minOf(PathFollower.linearFor(state.trajectorySpeedPercent), MapSyncPlanner.TRACE_LINEAR) * MM_PER_UNIT / 1000.0, robotPoint, state.telemetry.heading,
        state.navTest.trail.map { Point(it.x, it.y) }.takeIf { run.phase == SyncPhase.RECORDING }.orEmpty(),
        onClose, onStart = { robot.mapSync.start(it) }, onStop = { robot.mapSync.stop() }, onPause = { robot.mapSync.pause() }, onResume = { robot.mapSync.resume() }, onReset = { robot.mapSync.reset() },
        onDelete = { robot.mapSync.delete(it) }, onExact = { item, on -> item.shapeId?.let { robot.setMapSyncExact(it, on) } },
        onDiscard = { item -> robot.saveMapCorrections(MapSyncPlanner.discarded(state.mapCorrections, item)) }, obstacles = state.obstacles,
        retryCount = remember(run) { robot.mapSync.retryKeys().size }, onRetry = { robot.mapSync.retry() },
        plants = plants, onPlants = { item, on -> item.shapeId?.let { robot.setMapSyncPlants(it, on) } },
        driveControls = { CorrectionDrivePanel(robot, state) },
        restore = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!run.running) ShortZonesPanel(robot, state)
                RestorePanel(robot, onDelete = { robot.mapSync.delete(it) })
            }
        })
}

/**
 * Zones the robot saved smaller than their placed points (hatched on the map) and "Split off the missing part": the
 * parts become new zones in the list above, and the zone keeps what the robot holds (user, 2026-12-11).
 */
@Composable
private fun ShortZonesPanel(robot: RobotBle, state: RobotUi) {
    val shorts = remember(state.mammotionMap, state.mapCorrections) { runCatching { robot.mapShortZones() }.getOrDefault(emptyList()) }
    var note by remember { mutableStateOf<Pair<String, NoteTone>?>(null) }
    if (shorts.isEmpty() && note == null) return
    Surface(shape = MaterialTheme.shapes.large, color = MammotionColors.Surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Zones the robot saved short", "Zones enregistrées incomplètes"), style = MaterialTheme.typography.titleSmall)
            Text(tr("The robot holds less than the points placed on the phone (hatched on the map): routes only use what the robot holds. Splitting makes the missing part a new zone to sync; the zone keeps what the robot really saved.",
                "Le robot a moins que les points placés sur le téléphone (hachuré sur la carte) : les trajets n'utilisent que ce que le robot a. Séparer fait de la partie manquante une nouvelle zone à synchroniser ; la zone garde ce que le robot a vraiment enregistré."),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
            shorts.forEach { s ->
                val name = s.name.ifBlank { tr("Zone ${s.id}", "Zone ${s.id}") }
                Text(tr("$name: about %.0f m² missing, %d part(s)".format(s.missingM2, s.parts.size), "$name : environ %.0f m² manquants, %d partie(s)".format(s.missingM2, s.parts.size)),
                    style = MaterialTheme.typography.bodyMedium)
                if (s.parts.isEmpty()) StatusNote(tr("It cannot be split along its points (a straight line between them would leave the zone): move a point so the missing part has its own, or sync the whole zone again.",
                    "Elle ne peut pas être séparée le long de ses points (une ligne droite entre eux sortirait de la zone) : déplacez un point pour que la partie manquante ait les siens, ou resynchronisez toute la zone."), tone = NoteTone.WARNING)
                else PrimaryPillButton(tr("Split off the missing part", "Séparer la partie manquante"), {
                    note = if (robot.splitShortZone(s)) tr("Split: the missing part is now in the list above, ready to sync.", "Séparé : la partie manquante est dans la liste ci-dessus, prête à synchroniser.") to NoteTone.INFO
                        else tr("Not saved on the phone", "Pas enregistré sur le téléphone") to NoteTone.DANGER
                }, Modifier.fillMaxWidth())
            }
            note?.let { (text, tone) -> StatusNote(text, tone = tone) }
        }
    }
}

/**
 * Restore from a saved copy of the robot map ([MapRestore]): the elements the robot lacks become phone corrections, which
 * this page then records by driving. Older versions of changed elements are offered for deletion first.
 */
@Composable
private fun RestorePanel(robot: RobotBle, onDelete: (MapShape) -> Unit) {
    val copies = remember { robot.mapRestoreCopies() }
    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<MapRestore.Plan?>(null) }
    var note by remember { mutableStateOf<Pair<String, NoteTone>?>(null) }
    var deleting by remember { mutableStateOf<MapShape?>(null) }
    val scope = rememberCoroutineScope()
    if (copies.isEmpty()) return
    val format = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()) }
    Surface(shape = MaterialTheme.shapes.large, color = MammotionColors.Surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Restore from a saved copy", "Restaurer depuis une copie"), style = MaterialTheme.typography.titleSmall)
            Text(tr("Elements of a saved copy of the robot map that the robot no longer holds are recorded again by driving them.",
                "Les éléments d'une copie de la carte du robot qu'il n'a plus sont enregistrés de nouveau en les parcourant."),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
            if (!open) SecondaryPillButton(tr("Choose a saved copy", "Choisir une copie"), { open = true }, Modifier.fillMaxWidth())
            else copies.take(12).forEach { (name, savedAt, map) ->
                val counts = SyncKind.entries.mapNotNull { k -> map.shapes.count { SyncKind.of(it) == k }.takeIf { it > 0 }?.let { "$it ${k.label.lowercase()}" } }
                SecondaryPillButton("${format.format(java.time.Instant.ofEpochMilli(savedAt))} · ${counts.joinToString(", ")}", {
                    busy = true; plan = null; note = null
                    scope.launch {
                        val (p, why) = robot.mapRestorePlan(map)
                        plan = p; busy = false
                        if (why != null) note = tr("Not compared: $why", "Pas comparé : $why") to NoteTone.WARNING
                    }
                }, Modifier.fillMaxWidth().testTag("restore-$name"), enabled = !busy)
            }
            if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(tr("Reading the robot map…", "Lecture de la carte du robot…"), style = MaterialTheme.typography.bodyMedium)
            }
            plan?.let { p ->
                StatusNote(tr("${p.added.size} to record again · ${p.present} already in the robot · ${p.extra.size} in the robot but not in the copy",
                    "${p.added.size} à réenregistrer · ${p.present} déjà dans le robot · ${p.extra.size} dans le robot mais pas dans la copie"), tone = NoteTone.INFO)
                if (p.added.isNotEmpty()) PrimaryPillButton(tr("Add ${p.added.size} element(s) to the sync list", "Ajouter ${p.added.size} élément(s) à la liste"), {
                    val ok = robot.applyMapRestore(p)
                    note = if (ok) tr("Added: they now show in the list above, ready to sync.", "Ajoutés : ils apparaissent dans la liste ci-dessus, prêts à synchroniser.") to NoteTone.INFO
                        else tr("Not saved on the phone", "Pas enregistré sur le téléphone") to NoteTone.DANGER
                    plan = null; open = false
                }, Modifier.fillMaxWidth().testTag("restore-apply"))
                if (p.changed.isNotEmpty()) {
                    Text(tr("Older versions of changed elements. No need to delete them: the sync deletes each older zone just before recording its new version. Delete one here only if you want it gone now.",
                        "Anciennes versions d'éléments modifiés. Inutile de les supprimer : la synchronisation supprime chaque ancienne zone juste avant d'enregistrer sa nouvelle version. N'en supprimez une ici que pour la retirer tout de suite."),
                        style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
                    p.changed.forEach { shape ->
                        DangerPillButton(tr("Delete ${MapSyncPlanner.title(shape)}", "Supprimer ${MapSyncPlanner.title(shape)}"), { deleting = shape }, Modifier.fillMaxWidth())
                    }
                }
            }
            note?.let { (text, tone) -> StatusNote(text, tone = tone) }
        }
    }
    deleting?.let { shape ->
        LubaDialog(onDismissRequest = { deleting = null }, title = tr("Delete ${MapSyncPlanner.title(shape)} from the robot?", "Supprimer ${MapSyncPlanner.title(shape)} du robot ?"), content = {
            Text(tr("Its newer version from the copy is recorded again by the sync.", "Sa version plus récente de la copie est réenregistrée par la synchronisation."),
                style = MaterialTheme.typography.bodyMedium)
        }, footer = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryPillButton(tr("Cancel", "Annuler"), { deleting = null }, Modifier.weight(1f))
                DangerPillButton(tr("Delete", "Supprimer"), { deleting = null; onDelete(shape); plan = plan?.let { it.copy(changed = it.changed - shape) } }, Modifier.weight(1f))
            }
        })
    }
}

/**
 * Content of the sync page, without the robot link (tests and screenshots): [items] null while the comparison runs,
 * [refusal] why the sync cannot start, [speedMps] speed of the moves for the estimates, [trail] positions recorded
 * live while an outline is driven.
 */
@Composable
fun MapSyncContent(map: RobotMap, items: List<SyncItem>?, error: String?, run: MapSyncRun, refusal: String?, speedMps: Double,
                   robotPoint: Point?, heading: Double?, trail: List<Point>, onClose: () -> Unit, onStart: (Set<String>) -> Unit,
                   onStop: () -> Unit, onReset: () -> Unit, onDelete: (MapShape) -> Unit = {}, onExact: (SyncItem, Boolean) -> Unit = { _, _ -> },
                   driveControls: (@Composable () -> Unit)? = null, onPause: () -> Unit = {}, onResume: () -> Unit = {},
                   plants: Set<Long> = emptySet(), onPlants: (SyncItem, Boolean) -> Unit = { _, _ -> },
                   restore: (@Composable () -> Unit)? = null,
                   /** Drops the phone changes behind a difference ([MapSyncPlanner.discarded]); false when not saved. */
                   onDiscard: (SyncItem) -> Boolean = { false },
                   obstacles: List<fr.luba.poc.obstacles.LocalObstacle> = emptyList(),
                   /** Elements a retry would start again after a failed or stopped sync ([MapSyncRunner.retryKeys]). */
                   retryCount: Int = 0, onRetry: () -> Unit = {}) {
    val colors = MammotionColors
    var confirm by remember { mutableStateOf(false) }
    // Zones close to the smallest area the Mammotion map accepts: asked before the usual confirmation.
    var smallWarning by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf<SyncItem?>(null) }
    var discardFailed by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<MapShape?>(null) }
    var driveOpen by remember { mutableStateOf(false) }
    val shown: List<SyncItem> = if (run.items.isNotEmpty()) run.items.map { it.item } else items.orEmpty()
    val chosen = items.orEmpty().filter { it.possible && it.key !in MapSyncScreen.excluded }

    Column(Modifier.fillMaxSize().background(colors.Background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Back", "Retour")) }
            Column(Modifier.weight(1f)) {
                Text(tr("Sync with the Mammotion app", "Synchroniser avec l'app Mammotion"), style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("Phone corrections → map stored in the robot", "Corrections du téléphone → carte enregistrée dans le robot"),
                    style = MaterialTheme.typography.labelSmall, color = colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        SyncMap(map, shown, run, MapSyncScreen.focused, robotPoint, heading, trail, Modifier.fillMaxWidth().height(260.dp).padding(horizontal = 12.dp), obstacles)
        // Move the robot and try again without leaving the page (2026-12-05, user: tiresome going in and out of screens).
        // Out of the scrolling column, whose scroll would fight the forward / reverse joystick; hidden while a sync drives,
        // shown again during a pause on the way to an outline (not while recording one: the robot would record the moves).
        if (driveControls != null && (!run.running || run.paused && run.phase == SyncPhase.TRANSIT)) Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryPillButton(if (driveOpen) tr("Hide the drive controls", "Masquer les commandes") else tr("Drive the mower", "Piloter le robot"),
                { driveOpen = !driveOpen }, Modifier.fillMaxWidth().testTag("sync-drive"))
            if (driveOpen) Surface(shape = MaterialTheme.shapes.large, color = colors.Surface, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { driveControls() }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp).widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (run.phase != SyncPhase.IDLE) RunPanel(run, onStop = onStop, onReset = onReset, onPause = onPause, onResume = onResume,
                retryCount = retryCount, onRetry = onRetry)
            else MoveWarning()
            // Live front camera, as on manual control: what the robot sees while it drives the outlines (2026-12-04, user request).
            LiveCameraView(Modifier.fillMaxWidth(), large = true)
            when {
                items == null && run.items.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(tr("Comparing the two maps…", "Comparaison des deux cartes…"), style = MaterialTheme.typography.bodyMedium)
                }
                error != null -> StatusNote(tr("Comparison impossible: $error", "Comparaison impossible : $error"), tone = NoteTone.DANGER)
                shown.isEmpty() -> StatusNote(if (map.complete) tr("No difference: the Mammotion map already holds your corrections.",
                    "Aucune différence : la carte Mammotion contient déjà vos corrections.")
                    else tr("Read the robot map first (Map sheet → Read the robot map).", "Lisez d'abord la carte du robot (feuille Carte → Lire la carte du robot)."), tone = NoteTone.INFO)
                else -> DifferenceList(shown, run, speedMps, onExact, plants, onPlants, onDiscard = { discarding = it; discardFailed = false })
            }
            if (run.phase == SyncPhase.IDLE && items.orEmpty().isNotEmpty()) {
                val meters = chosen.sumOf { it.traceM }
                val minutes = ceil(chosen.sumOf { MapSyncPlanner.durationS(it, speedMps) } / 60.0).toInt()
                refusal?.let { StatusNote(it, tone = NoteTone.WARNING) }
                chosen.firstOrNull { it.traceM > MapSyncPlanner.MAX_TRACE_M }?.let {
                    StatusNote(tr("${it.title}: outline of ${MapCorrections.meters(it.traceM)} m, longer than one recording allows (${MapCorrections.meters(MapSyncPlanner.MAX_TRACE_M)} m): split the zone",
                        "${it.title} : contour de ${MapCorrections.meters(it.traceM)} m, plus long qu'un enregistrement ne le permet (${MapCorrections.meters(MapSyncPlanner.MAX_TRACE_M)} m) : divisez la zone"), tone = NoteTone.WARNING)
                }
                PrimaryPillButton(if (chosen.isEmpty()) tr("Nothing selected", "Rien de sélectionné")
                    else tr("Start the sync · ${chosen.size} element(s) · ${MapCorrections.meters(meters)} m · ≈ $minutes min",
                        "Lancer la synchronisation · ${chosen.size} élément(s) · ${MapCorrections.meters(meters)} m · ≈ $minutes min"),
                    { if (chosen.any { it.nearMinimumArea }) smallWarning = true else confirm = true }, Modifier.fillMaxWidth().testTag("sync-start"), enabled = chosen.isNotEmpty() && refusal == null, icon = Icons.Rounded.Sync)
            }
            if (run.phase == SyncPhase.IDLE) restore?.invoke()
            if (run.phase == SyncPhase.IDLE && map.complete) RobotElementList(map, refusal) { deleting = it }
        }
    }

    discarding?.let { item ->
        LubaDialog(onDismissRequest = { discarding = null }, title = tr("Discard ${item.title}?", "Abandonner ${item.title} ?"), content = {
            Text(if (item.action == SyncAction.CREATE)
                tr("It exists only on this phone: it is removed from the phone and will not be recorded in the robot. The robot's map is not touched.",
                    "Il n'existe que sur ce téléphone : il est retiré du téléphone et ne sera pas enregistré dans le robot. La carte du robot n'est pas modifiée.")
                else tr("The phone's changes to it are removed: the robot's own version is kept as it is.",
                    "Les modifications du téléphone sont retirées : la version du robot est gardée telle quelle."),
                style = MaterialTheme.typography.bodyMedium)
            if (discardFailed) Text(tr("The change could not be saved on the phone.", "La modification n'a pas pu être enregistrée sur le téléphone."),
                style = MaterialTheme.typography.bodySmall, color = colors.Danger)
        }, footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryPillButton(tr("Keep", "Garder"), { discarding = null }, Modifier.weight(1f))
                DangerPillButton(tr("Discard", "Abandonner"), { if (onDiscard(item)) discarding = null else discardFailed = true }, Modifier.weight(1f))
            }
        })
    }

    deleting?.let { shape ->
        val inside = MapSyncPlanner.inside(map, shape)
        LubaDialog(onDismissRequest = { deleting = null }, title = tr("Delete ${MapSyncPlanner.title(shape)} from the robot?", "Supprimer ${MapSyncPlanner.title(shape)} du robot ?"), content = {
            Text(tr("The ${SyncKind.of(shape)?.label?.lowercase()} is removed from the map stored in the robot. The robot does not move.",
                "L'élément (${SyncKind.of(shape)?.label?.lowercase()}) est retiré de la carte enregistrée dans le robot. Le robot ne bouge pas."),
                style = MaterialTheme.typography.bodyMedium)
            if (inside.isNotEmpty()) Text(tr("Inside it, which the robot may delete with it: ", "À l'intérieur, que le robot peut supprimer avec : ") +
                inside.joinToString(", ") { MapSyncPlanner.title(it) }, style = MaterialTheme.typography.bodyMedium, color = colors.Danger)
            Text(tr("This cannot be undone from here: back up the map in the Mammotion app first. Mammotion schedules using it stop working, and the phone corrections made on it are removed.",
                "Impossible à annuler d'ici : sauvegardez d'abord la carte dans l'app Mammotion. Les plannings Mammotion qui l'utilisent ne fonctionnent plus, et les corrections du téléphone faites dessus sont retirées."),
                style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary)
        }, footer = {
            DangerPillButton(tr("Delete from the robot", "Supprimer du robot"), { deleting = null; MapSyncScreen.focusedShape = shape.id; onDelete(shape) },
                Modifier.fillMaxWidth().testTag("delete-confirm"))
            TextAction(tr("Cancel", "Annuler"), { deleting = null }, Modifier.fillMaxWidth())
        })
    }

    if (smallWarning) LubaDialog(onDismissRequest = { smallWarning = false }, title = tr("Small zone: the sync may fail", "Petite zone : la synchronisation peut échouer"), content = {
        Text(tr("The Mammotion map refuses zones under ${MapCorrections.squareMeters(MapSyncPlanner.MIN_ZONE_M2)}; these are close to it once recorded, and the robot may refuse to save them after driving them:",
            "La carte Mammotion refuse les zones de moins de ${MapCorrections.squareMeters(MapSyncPlanner.MIN_ZONE_M2)} ; celles-ci en sont proches une fois enregistrées, et le robot peut refuser de les enregistrer après les avoir parcourues :"),
            style = MaterialTheme.typography.bodyMedium)
        chosen.filter { it.nearMinimumArea }.forEach { item ->
            Text("${item.title} · ≈ ${MapSyncPlanner.areaText(item.recordedM2 ?: 0.0)}", style = MaterialTheme.typography.bodyMedium, color = colors.Warning)
        }
        Text(tr("Enlarging them a little or merging them with a neighbouring zone avoids it.", "Les agrandir un peu ou les fusionner avec une zone voisine l'évite."),
            style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary)
    }, footer = {
        PrimaryPillButton(tr("Go anyway", "Continuer quand même"), { smallWarning = false; confirm = true }, Modifier.fillMaxWidth().testTag("small-zone-go"))
        TextAction(tr("Cancel", "Annuler"), { smallWarning = false }, Modifier.fillMaxWidth())
    })

    if (confirm) LubaDialog(onDismissRequest = { confirm = false }, title = tr("The robot will move on its own", "Le robot va se déplacer seul"), content = {
        Text(tr("${chosen.size} outline(s), ${MapCorrections.meters(chosen.sumOf { it.traceM })} m driven blades stopped, plus the moves between them. Stay next to the robot with STOP within reach, nobody in the area.",
            "${chosen.size} contour(s), ${MapCorrections.meters(chosen.sumOf { it.traceM })} m parcourus lames arrêtées, plus les trajets entre eux. Restez près du robot, STOP à portée, personne dans la zone."),
            style = MaterialTheme.typography.bodyMedium)
        chosen.filter { it.deletesFirst }.forEach { item ->
            val inside = item.previous?.let { MapSyncPlanner.inside(map, it) }.orEmpty()
            Text(tr("${item.title}: deleted from the robot BEFORE it is recorded again (the robot refuses to start inside it)",
                "${item.title} : supprimée du robot AVANT d'être enregistrée de nouveau (le robot refuse de démarrer à l'intérieur)") +
                (if (inside.isEmpty()) "" else tr(", with what lies inside it: ", ", avec ce qu'elle contient : ") + inside.joinToString(", ") { MapSyncPlanner.title(it) }) +
                tr(". If the sync stops before it is recorded, the robot no longer has it: the corrected outline and what lay inside it stay on the phone, to sync again.",
                    ". Si la synchronisation s'arrête avant son enregistrement, le robot ne l'a plus : le contour corrigé et ce qu'elle contenait restent sur le téléphone, à synchroniser de nouveau."),
                style = MaterialTheme.typography.bodyMedium, color = colors.Danger)
        }
        chosen.filter { !it.deletesFirst && it.action == SyncAction.REPLACE && it.kind == SyncKind.ZONE }.forEach { item ->
            Text(tr("${item.title}: may be deleted from the robot BEFORE it is recorded again, when the only start outside it is more than ${MapSyncRunner.FAR_START_M.toInt()} m out of the robot's way. If the sync then stops, the corrected outline and what lay inside it stay on the phone, to sync again.",
                "${item.title} : peut être supprimée du robot AVANT d'être enregistrée de nouveau, quand le seul départ hors d'elle est à plus de ${MapSyncRunner.FAR_START_M.toInt()} m du chemin du robot. Si la synchronisation s'arrête alors, le contour corrigé et ce qu'elle contenait restent sur le téléphone, à synchroniser de nouveau."),
                style = MaterialTheme.typography.bodyMedium, color = colors.Warning)
        }
        Text(tr("Back up the map in the Mammotion app first: a replaced zone gets a new identifier (its Mammotion schedules must be set again) and nothing written to the robot can be undone from here.",
            "Sauvegardez d'abord la carte dans l'app Mammotion : une zone remplacée reçoit un nouvel identifiant (ses plannings Mammotion sont à refaire) et rien de ce qui est écrit dans le robot ne s'annule d'ici."),
            style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary)
    }, footer = {
        PrimaryPillButton(tr("Start", "Démarrer"), { confirm = false; onStart(chosen.map { it.key }.toSet()) }, Modifier.fillMaxWidth().testTag("sync-confirm"))
        TextAction(tr("Cancel", "Annuler"), { confirm = false }, Modifier.fillMaxWidth())
    })
}

/** Elements stored in the robot (zones, no-go zones, passages), each with a Delete action; folded by default. */
@Composable
private fun RobotElementList(map: RobotMap, refusal: String?, onDelete: (MapShape) -> Unit) {
    val colors = MammotionColors
    val elements = MapSyncPlanner.deletable(map)
    var open by remember { mutableStateOf(false) }
    if (elements.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextAction(if (open) tr("Hide the robot's elements", "Masquer les éléments du robot")
            else tr("Delete from the robot · ${elements.size} element(s)", "Supprimer du robot · ${elements.size} élément(s)"),
            { open = !open; if (!open) MapSyncScreen.focusedShape = null }, Modifier.testTag("delete-list"))
        if (!open) return@Column
        refusal?.let { StatusNote(it, tone = NoteTone.WARNING) }
        elements.forEach { shape ->
            val kind = SyncKind.of(shape) ?: return@forEach
            val focused = MapSyncScreen.focusedShape == shape.id
            Surface(shape = RoundedCornerShape(14.dp), color = if (focused) colors.SurfaceMuted else colors.Surface,
                modifier = Modifier.fillMaxWidth().clickable { MapSyncScreen.focusedShape = if (focused) null else shape.id }.testTag("robot-element-${shape.id}")) {
                Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(kindIcon(kind), null, Modifier.size(16.dp), tint = kindColor(kind))
                    Column(Modifier.weight(1f)) {
                        Text(MapSyncPlanner.title(shape), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (kind.closed) "${kind.label} · ${MapCorrections.squareMeters(areaM2(shape.points))}"
                            else "${kind.label} · ${MapCorrections.meters(shape.points.zipWithNext().sumOf { (a, b) -> a.distance(b) })} m",
                            style = MaterialTheme.typography.labelSmall, color = colors.TextSecondary)
                    }
                    TextAction(tr("Delete", "Supprimer"), { MapSyncScreen.focusedShape = shape.id; onDelete(shape) }, enabled = refusal == null, danger = true)
                }
            }
        }
    }
}

private fun areaM2(points: List<Point>): Double =
    abs((points + points.first()).zipWithNext().sumOf { (a, b) -> a.x * b.y - b.x * a.y }) / 2

/** What the sync does to the robot, shown before it starts. */
@Composable
private fun MoveWarning() {
    val colors = MammotionColors
    LubaCard(containerColor = colors.WarningSoft, border = false) {
        Text(tr("The robot has to move", "Le robot va devoir se déplacer"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(tr("The robot only stores what it records while it drives. For each element below, it drives on its own, blades stopped, to the outline, then along it while it records it, exactly like a recording made in the Mammotion app. A modified zone is recorded again in full, then the former one is deleted.",
            "Le robot n'enregistre que ce qu'il parcourt. Pour chaque élément ci-dessous, il se rend seul, lames arrêtées, jusqu'au contour puis le longe en l'enregistrant, comme un enregistrement fait dans l'app Mammotion. Une zone modifiée est réenregistrée en entier, puis l'ancienne est supprimée."),
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        Text(tr("Untick what must not be sent to the robot. Border types, real coverage and encountered obstacles have no place in the Mammotion map and stay on the phone.",
            "Décochez ce qui ne doit pas être envoyé au robot. Les types de bordure, la couverture réelle et les obstacles rencontrés n'ont pas d'équivalent dans la carte Mammotion et restent sur le téléphone."),
            style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Phase, message, outline progress and STOP while the sync runs; result and back to the list once it ends. */
@Composable
private fun RunPanel(run: MapSyncRun, onStop: () -> Unit, onReset: () -> Unit, onPause: () -> Unit = {}, onResume: () -> Unit = {},
                     retryCount: Int = 0, onRetry: () -> Unit = {}) {
    val colors = MammotionColors
    val tone = when (run.phase) {
        SyncPhase.DONE -> colors.GreenSoft
        SyncPhase.FAILED, SyncPhase.STOPPED -> colors.DangerSoft
        else -> colors.InfoSoft
    }
    LubaCard(containerColor = tone, border = false, modifier = Modifier.testTag("sync-run")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (run.running && !run.paused) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Column(Modifier.weight(1f)) {
                Text(if (run.paused) tr("Paused · ${run.phase.label}", "En pause · ${run.phase.label}") else run.phase.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                run.current?.takeIf { run.running }?.let { Text(it.item.title, style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary) }
            }
            Text("${run.done}/${run.items.count { it.status != ItemStatus.SKIPPED || it.note == null }.coerceAtLeast(run.done)}",
                style = MaterialTheme.typography.labelLarge, color = colors.TextSecondary)
        }
        if (run.message.isNotBlank() && run.message != run.phase.label) Text(run.message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        run.progress?.let { p ->
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(progress = { p.toFloat() }, modifier = Modifier.fillMaxWidth(), color = colors.Danger)
                Text(tr("Outline recorded ${(p * 100).toInt()} %", "Contour enregistré à ${(p * 100).toInt()} %"), style = MaterialTheme.typography.labelSmall, color = colors.TextSecondary)
            }
        }
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (run.paused) SecondaryPillButton(tr("Resume", "Reprendre"), onResume, Modifier.fillMaxWidth().testTag("sync-resume"), icon = Icons.Rounded.PlayArrow)
            else if (run.running && run.pausable) SecondaryPillButton(tr("Pause", "Pause"), onPause, Modifier.fillMaxWidth().testTag("sync-pause"), icon = Icons.Rounded.Pause)
            if (run.paused && run.phase == SyncPhase.RECORDING) Text(tr("Recording kept: leave the mower where it stopped, moving it would be recorded.",
                "Enregistrement conservé : laissez le robot où il s'est arrêté, le déplacer serait enregistré."), style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
            if (run.running) PrimaryPillButton(tr("STOP", "STOP"), onStop, Modifier.fillMaxWidth().testTag("sync-stop"), icon = Icons.Rounded.Stop)
            // Failed or stopped: the elements not yet in the robot started again in one press (2026-12-18, user request).
            if (!run.running && retryCount > 0 && (run.phase == SyncPhase.FAILED || run.phase == SyncPhase.STOPPED))
                PrimaryPillButton(tr("Retry · $retryCount element(s)", "Réessayer · $retryCount élément(s)"), onRetry,
                    Modifier.fillMaxWidth().testTag("sync-retry"), icon = Icons.Rounded.Sync)
            if (!run.running) SecondaryPillButton(tr("Back to the differences", "Revenir aux différences"), onReset, Modifier.fillMaxWidth())
        }
    }
}

/** Differences with their tick (before the sync) or their state (during and after it). */
@Composable
private fun DifferenceList(items: List<SyncItem>, run: MapSyncRun, speedMps: Double, onExact: (SyncItem, Boolean) -> Unit,
                           plants: Set<Long> = emptySet(), onPlants: (SyncItem, Boolean) -> Unit = { _, _ -> },
                           onDiscard: (SyncItem) -> Unit = {}) {
    val colors = MammotionColors
    val states = run.items.associateBy { it.item.key }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("${items.size} difference(s) with the Mammotion map", "${items.size} différence(s) avec la carte Mammotion"),
            style = MaterialTheme.typography.titleSmall)
        items.forEach { item ->
            val runItem = states[item.key]
            val focused = MapSyncScreen.focused == item.key
            Surface(shape = RoundedCornerShape(14.dp), color = if (focused) colors.SurfaceMuted else colors.Surface,
                modifier = Modifier.fillMaxWidth().clickable { MapSyncScreen.focused = if (focused) null else item.key }.testTag("sync-item-${item.key}")) {
                Row(Modifier.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    if (runItem == null) Checkbox(checked = item.possible && item.key !in MapSyncScreen.excluded, enabled = item.possible && !run.running,
                        onCheckedChange = { on -> MapSyncScreen.excluded = if (on) MapSyncScreen.excluded - item.key else MapSyncScreen.excluded + item.key })
                    else StatusIcon(runItem.status, Modifier.padding(12.dp))
                    Column(Modifier.weight(1f).padding(top = 6.dp, end = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(kindIcon(item.kind), null, Modifier.size(16.dp), tint = kindColor(item.kind))
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Chip(runItem?.status?.label ?: item.action.label, runItem?.status)
                        }
                        Text(item.detail, style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary)
                        if (item.possible) Text(tr("Driven: ${MapCorrections.meters(item.traceM)} m · ≈ ${ceil(MapSyncPlanner.durationS(item, speedMps) / 60.0).toInt()} min",
                            "Parcours : ${MapCorrections.meters(item.traceM)} m · ≈ ${ceil(MapSyncPlanner.durationS(item, speedMps) / 60.0).toInt()} min"),
                            style = MaterialTheme.typography.labelSmall, color = colors.TextSecondary)
                        (runItem?.note ?: item.refusal)?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                            color = if (runItem?.status == ItemStatus.DONE) colors.GreenDeep else colors.Danger) }
                        // Zone edge placed by dropping its points on the mower: drive the points themselves (2026-12-05).
                        if (item.kind == SyncKind.ZONE && item.shapeId != null && !run.running) Row(verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.testTag("sync-exact-${item.key}")) {
                            Text(tr("Edge placed with the mower: drive it exactly", "Bord placé avec le robot : le suivre exactement"),
                                style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            Switch(checked = item.exact, onCheckedChange = { onExact(item, it) }, enabled = !run.running)
                        }
                        // Plants weeping over the edge (2026-12-05): driven through, only people, animals and vehicles stop it.
                        if (item.kind == SyncKind.ZONE && item.shapeId != null && !run.running) Row(verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.testTag("sync-plants-${item.key}")) {
                            Text(tr("Plants over the edge: drive through them (camera stops only for people, animals, vehicles)",
                                "Plantes sur le bord : les traverser (la caméra n'arrête que pour personnes, animaux, véhicules)"),
                                style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            Switch(checked = item.shapeId in plants, onCheckedChange = { onPlants(item, it) }, enabled = !run.running)
                        }
                        if (focused) item.warnings.forEach { Text("• $it", style = MaterialTheme.typography.labelSmall, color = colors.TextSecondary) }
                        // 2026-12-10, user: a phone-only passage that will not sync and a no-go zone could not be removed from
                        // this list ("Delete from the robot" only lists the robot's elements).
                        if (!run.running && item.correctionIds.isNotEmpty()) TextAction(tr("Discard", "Abandonner"), { onDiscard(item) },
                            Modifier.testTag("sync-discard-${item.key}"), danger = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, status: ItemStatus?) {
    val colors = MammotionColors
    val (bg, fg) = when (status) {
        ItemStatus.DONE -> colors.GreenSoft to colors.GreenDeep
        ItemStatus.FAILED -> colors.DangerSoft to colors.Danger
        ItemStatus.ACTIVE -> colors.InfoSoft to colors.TextPrimary
        else -> colors.SurfaceMuted to colors.TextSecondary
    }
    Surface(shape = RoundedCornerShape(10.dp), color = bg) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = fg)
    }
}

@Composable
private fun StatusIcon(status: ItemStatus, modifier: Modifier) {
    val colors = MammotionColors
    when (status) {
        ItemStatus.ACTIVE -> CircularProgressIndicator(modifier.size(20.dp), strokeWidth = 2.dp)
        ItemStatus.DONE -> Icon(Icons.Rounded.CheckCircle, null, modifier.size(22.dp), tint = colors.Green)
        ItemStatus.FAILED -> Icon(Icons.Rounded.ErrorOutline, null, modifier.size(22.dp), tint = colors.Danger)
        else -> Box(modifier.size(22.dp))
    }
}

private fun kindIcon(kind: SyncKind): ImageVector = when (kind) {
    SyncKind.ZONE -> Icons.Rounded.CropSquare
    SyncKind.NO_GO -> Icons.Rounded.DoNotDisturbOn
    SyncKind.PASSAGE -> Icons.Rounded.Timeline
}

@Composable
private fun kindColor(kind: SyncKind): Color = when (kind) {
    SyncKind.ZONE -> MammotionColors.Green
    SyncKind.NO_GO -> MammotionColors.Danger
    SyncKind.PASSAGE -> MammotionColors.Info
}

/**
 * Map of the sync: Mammotion map as stored in the robot, wanted outlines (created in green, replaced in orange over the
 * former one dashed), trace of the element shown or in progress, trail recorded live, robot.
 */
@Composable
private fun SyncMap(map: RobotMap, items: List<SyncItem>, run: MapSyncRun, focused: String?, robot: Point?, heading: Double?,
                    trail: List<Point>, modifier: Modifier, obstacles: List<fr.luba.poc.obstacles.LocalObstacle> = emptyList()) {
    val colors = MammotionColors
    val excluded = MapSyncScreen.excluded
    // Pinch to zoom, drag to pan, double tap to reset, over the framing below (whole map, or the robot while it drives).
    var scale by remember(focused) { mutableFloatStateOf(1f) }
    var pan by remember(focused) { mutableStateOf(Offset.Zero) }
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = colors.MapBackground) {
        Canvas(Modifier.fillMaxSize().testTag("sync-map")
            .pointerInput(focused) {
                detectTransformGestures { centroid, drag, zoom, _ ->
                    val next = (scale * zoom).coerceIn(MIN_ZOOM, MAX_ZOOM)
                    val factor = next / scale
                    val around = centroid - Offset(size.width / 2f, size.height / 2f)
                    // The ground under the fingers stays under them.
                    pan = (pan - around) * factor + around + drag
                    scale = next
                }
            }
            .pointerInput(focused) { detectTapGestures(onDoubleTap = { scale = 1f; pan = Offset.Zero }) }) {
            // Element tapped in the list, while no sync drives: framed on it, highlighted (2026-12-08, user request).
            val picked = items.firstOrNull { it.key == focused }?.takeIf { run.currentKey == null && it.outline.isNotEmpty() }
            val all = picked?.outline?.let { o -> o + listOf(Point(o.minOf { it.x } - PICK_MARGIN_M, o.minOf { it.y } - PICK_MARGIN_M),
                Point(o.maxOf { it.x } + PICK_MARGIN_M, o.maxOf { it.y } + PICK_MARGIN_M)) }
                ?: (map.shapes.flatMap { it.points } + items.flatMap { it.outline } + listOfNotNull(robot))
            if (all.isEmpty()) return@Canvas
            val minX = all.minOf { it.x }; val maxX = all.maxOf { it.x }
            val minY = all.minOf { it.y }; val maxY = all.maxOf { it.y }
            // While the robot drives (to the outline, or along it while recording): framed on the robot, so its moves
            // and the trace are readable instead of a dot on the whole map (2026-12-02).
            val follow = robot?.takeIf { run.phase in FOLLOWED_PHASES }
            val unit = if (follow != null) (min(size.width, size.height) / FOLLOW_SPAN_M).toFloat()
                else min(size.width / max(maxX - minX, 1.0), size.height / max(maxY - minY, 1.0)).toFloat() * 0.9f
            val cx = follow?.x ?: ((minX + maxX) / 2); val cy = follow?.y ?: ((minY + maxY) / 2)
            val zoomed = unit * scale
            fun at(p: Point) = Offset(size.width / 2 + ((p.x - cx) * zoomed).toFloat() + pan.x, size.height / 2 - ((p.y - cy) * zoomed).toFloat() + pan.y)
            fun path(points: List<Point>, closed: Boolean) = Path().apply {
                points.forEachIndexed { i, p -> val o = at(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
                if (closed) close()
            }
            val thin = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            map.shapes.filter { it.points.size >= 2 }.sortedBy { it.type }.forEach { shape -> drawShape(shape, ::path, thin, colors) }
            // Saved obstacles, which can refuse an outline or a passage (2026-12-18).
            drawLocalObstacles(obstacles, ::at, zoomed.toDouble(), colors, unit = 1.dp.toPx())
            val active = run.currentKey ?: focused
            items.forEach { item ->
                val faded = (item.key in excluded && run.items.isEmpty()) || (picked != null && item.key != picked.key)
                val color = (if (item.action == SyncAction.CREATE) colors.Green else colors.Warning).copy(alpha = if (faded) 0.3f else 1f)
                item.previous?.let { drawPath(path(it.points, true), colors.TextSecondary, style = Stroke(1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))) }
                drawPath(path(item.outline, item.kind.closed), color, style = Stroke((if (item.key == active) 3.5 else 2.5).dp.toPx(),
                    cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (item.key == active && item.trace.size >= 2) drawPath(path(item.trace, false), colors.Info,
                    style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))))
            }
            picked?.let { item ->
                val outline = path(item.outline, item.kind.closed)
                if (item.kind.closed) drawPath(outline, colors.Info.copy(alpha = 0.25f))
                drawPath(outline, colors.Info, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (item.trace.size >= 2) drawPath(path(item.trace, false), colors.TextPrimary,
                    style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))))
            }
            MapSyncScreen.focusedShape?.let { id -> map.shapes.firstOrNull { it.id == id } }?.takeIf { it.points.size >= 2 }?.let { s ->
                drawPath(path(s.points, SyncKind.of(s)?.closed ?: true), colors.Danger, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (trail.size >= 2) drawPath(path(trail, false), colors.Danger, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            robot?.let { drawLuba(at(it), zoomed.toDouble(), heading ?: 90.0) }
        }
    }
}

private fun DrawScope.drawShape(shape: MapShape, path: (List<Point>, Boolean) -> Path, stroke: Stroke, colors: LubaColors) {
    when (shape.kind) {
        ShapeKind.ZONE -> { val p = path(shape.points, true); drawPath(p, colors.ZoneFill); drawPath(p, colors.ZoneStroke, style = stroke) }
        ShapeKind.NO_GO, ShapeKind.NO_GO_RECT, ShapeKind.NO_GO_VARIANT, ShapeKind.VISION_ZONE -> { val p = path(shape.points, shape.points.size >= 3); drawPath(p, colors.NoGoFill); drawPath(p, colors.NoGoStroke, style = stroke) }
        ShapeKind.PASSAGE -> drawPath(path(shape.points, false), colors.TextTertiary, style = stroke)
        ShapeKind.VIRTUAL_WALL -> drawPath(path(shape.points, false), colors.Danger, style = stroke)
        ShapeKind.NO_STOP_ZONE -> drawPath(path(shape.points, true), colors.Info, style = stroke)
        else -> drawPath(path(shape.points, false), colors.ObstacleStroke, style = stroke)
    }
}

/** Travel per speed unit of the moves: 500 ≈ 0.48 m/s measured on 2026-10-10. */
private const val MM_PER_UNIT = 0.96
/** Phases where the robot drives and the map is framed on it ([SyncMap]). */
private val FOLLOWED_PHASES = setOf(SyncPhase.TRANSIT, SyncPhase.STARTING, SyncPhase.RECORDING)
/** Width of ground shown around the robot while it drives (along the shorter side of the map). */
private const val FOLLOW_SPAN_M = 8.0
/** Ground shown around an element tapped in the list. */
private const val PICK_MARGIN_M = 1.5
private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 20f
