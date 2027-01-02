package fr.luba.poc.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.luba.poc.Clock
import fr.luba.poc.difficulty.DifficultyEvent
import fr.luba.poc.difficulty.DifficultyUi
import fr.luba.poc.difficulty.PresumedObstacles
import fr.luba.poc.i18n.I18n
import fr.luba.poc.i18n.tr
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleKind
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.simulation.ObstacleBypass
import fr.luba.poc.ui.Format
import fr.luba.poc.ui.components.ChipChoice
import fr.luba.poc.ui.components.KeyValueRow
import fr.luba.poc.ui.components.LubaDialog
import fr.luba.poc.ui.components.LubaTextField
import fr.luba.poc.ui.components.PrimaryPillButton
import fr.luba.poc.ui.components.SecondaryPillButton
import fr.luba.poc.ui.components.SliderRow
import fr.luba.poc.ui.theme.MammotionColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.UUID
import kotlin.math.roundToInt

/** Map item chosen with a tap: bumper contact (detail sheet), saved obstacle or presumed obstacle (exclusion size). */
sealed interface MapPick {
    data class Encounter(val event: DifficultyEvent) : MapPick
    data class Obstacle(val obstacle: LocalObstacle) : MapPick
    data class Presumed(val obstacle: LocalObstacle) : MapPick
}

/**
 * Selecting an obstacle on the map and sizing its exclusion zone (object radius + margin around it).
 *
 * Before 2026-10-15, only bumper contacts opened with a tap, and "Save the obstacle" kept the size of an estimated
 * contact (radius 0.2 m, margin 0.3 m): there was no way to ask for more clearance around a post the robot had just hit
 * without going through Service → Obstacles.
 */
object ObstacleSelection {
    /** Rounding of a saved size (1 cm). */
    const val STEP_M = 0.01

    /**
     * Item tapped at [p] (meters) at scale [scale] (pixels per meter): the nearest among the contacts if
     * [encountersVisible], the presumed obstacles if [presumedVisible] and the saved obstacles, obstacles being tapped
     * inside their exclusion zone or within finger reach.
     */
    fun pick(p: Point, scale: Double, encounters: List<DifficultyEvent>, presumed: List<LocalObstacle>,
             obstacles: List<LocalObstacle>, encountersVisible: Boolean, presumedVisible: Boolean = encountersVisible,
             difficulties: List<DifficultyEvent> = emptyList()): MapPick? {
        val reach = maxOf(0.6, 28.0 / scale.coerceAtLeast(1e-6))
        val candidates = mutableListOf<Pair<Double, MapPick>>()
        fun reached(o: LocalObstacle): Double? = Point(o.x, o.y).distance(p).takeIf { it <= maxOf(reach, o.exclusionRadiusM) }
        if (encountersVisible) encounters.forEach { e -> val d = e.point.distance(p); if (d <= reach) candidates += d to MapPick.Encounter(e) }
        if (presumedVisible) presumed.forEach { o -> reached(o)?.let { candidates += it to MapPick.Presumed(o) } }
        obstacles.forEach { o -> reached(o)?.let { candidates += it to MapPick.Obstacle(o) } }
        // Difficulties layer: its dots and the heat around them (1 m cells) open the difficulty they come from.
        if (candidates.isEmpty()) difficulties.forEach { e -> val d = e.point.distance(p); if (d <= maxOf(reach, 1.0)) candidates += d to MapPick.Encounter(e) }
        return candidates.minByOrNull { it.first }?.second
    }

    /**
     * Obstacle saved from a presumed obstacle: its center, with the type and size chosen in its sheet. Once saved, it
     * hides the presumed obstacle ([PresumedObstacles.covers]) and is edited like any saved obstacle.
     */
    fun fromPresumed(presumed: LocalObstacle, kind: ObstacleKind, radiusM: Double, marginM: Double, id: String, now: Long,
                     date: String): LocalObstacle =
        LocalObstacle(id, kind, presumed.x, presumed.y, clampRadius(radiusM), clampMargin(marginM),
            createdAtMs = now, updatedAtMs = now, label = tr("Obstacle encountered on $date", "Obstacle rencontré le $date"))

    /** Presumed obstacle grouping this contact (same place), if any. */
    fun presumedFor(event: DifficultyEvent, presumed: List<LocalObstacle>): LocalObstacle? =
        presumed.filter { Point(it.x, it.y).distance(event.point) <= PresumedObstacles.CLUSTER_M }
            .minByOrNull { Point(it.x, it.y).distance(event.point) }

    /**
     * Obstacle to save from a contact: center and radius of the presumed obstacle grouping it (several contacts at the
     * same place), otherwise the estimated contact position; type, radius and margin chosen in the sheet.
     */
    fun fromEncounter(event: DifficultyEvent, presumed: List<LocalObstacle>, kind: ObstacleKind, radiusM: Double,
                      marginM: Double, id: String, now: Long, date: String): LocalObstacle {
        val center = presumedFor(event, presumed)?.let { Point(it.x, it.y) } ?: event.point
        return LocalObstacle(id, kind, center.x, center.y, clampRadius(radiusM), clampMargin(marginM),
            createdAtMs = now, updatedAtMs = now, label = tr("Obstacle encountered on $date", "Obstacle rencontré le $date"))
    }

    /** Radius offered for a contact: that of the presumed obstacle, otherwise the radius of an estimated contact. */
    fun defaultRadius(event: DifficultyEvent, presumed: List<LocalObstacle>): Double =
        clampRadius(presumedFor(event, presumed)?.radiusM ?: ObstacleBypass.CONTACT_RADIUS_M)

    /** Radii offered by the slider: every cm up to 20 cm (posts, pipes), then every 5 cm up to 1 m, then every 10 cm. */
    val RADIUS_STOPS_M: List<Double> = ((2..20) + (25..100 step 5) + (110..200 step 10)).map { it / 100.0 }

    /** Place of [radiusM] on the radius slider, in stops; between two of them for a radius saved otherwise. */
    fun radiusToSlider(radiusM: Double): Float {
        val r = radiusM.coerceIn(RADIUS_STOPS_M.first(), RADIUS_STOPS_M.last())
        val next = RADIUS_STOPS_M.indexOfFirst { it >= r - 1e-6 }.coerceAtLeast(1)
        val (a, b) = RADIUS_STOPS_M[next - 1] to RADIUS_STOPS_M[next]
        return (next - 1 + (r - a) / (b - a)).toFloat()
    }

    fun sliderToRadius(place: Float): Double = RADIUS_STOPS_M[place.roundToInt().coerceIn(RADIUS_STOPS_M.indices)]

    fun clampRadius(r: Double): Double = snap(r.coerceIn(LocalObstacle.MIN_RADIUS_M, LocalObstacle.MAX_RADIUS_M))
    fun clampMargin(m: Double): Double = snap(m.coerceIn(0.0, LocalObstacle.MAX_MARGIN_M))
    private fun snap(v: Double): Double = (v / STEP_M).roundToInt() * STEP_M

    /** Radius of the excluded zone (object + margin) and minimum distance between the obstacle center and the robot center. */
    fun exclusionLabel(radiusM: Double, marginM: Double, robot: RobotEnvelope = RobotEnvelope.active): String = gapLabel(radiusM, marginM, robot)

    /**
     * Gaps the routes really keep: the chassis side beyond the planning margin when driving past, the robot centre
     * from the obstacle centre where it may pivot. 2026-12-10, user: the drawn and shown 0.56 m for a 10 cm pole was
     * the pivot reserve, far more than a pass keeps.
     */
    fun gapLabel(radiusM: Double, marginM: Double, robot: RobotEnvelope = RobotEnvelope.active): String {
        val side = LocalObstacle.planningMarginM(marginM) + LocalObstacle.STRAIGHT_SIDE_GAP_M
        val centre = LocalObstacle.passCentreM(radiusM, marginM, robot)
        val pivot = LocalObstacle.pivotCentreM(radiusM, marginM, robot)
        return tr("Driving past: mower side ${Format.num(side, 2)} m from the object (centre ${Format.num(centre, 2)} m) · pivots: centre ${Format.num(pivot, 2)} m away",
            "En passant : côté de la tondeuse à ${Format.num(side, 2)} m de l'objet (centre à ${Format.num(centre, 2)} m) · pivots : centre à ${Format.num(pivot, 2)} m")
    }
}

/** Radius of an obstacle, finer for the small ones ([ObstacleSelection.RADIUS_STOPS_M]). */
@Composable
fun ObstacleRadiusRow(label: String, radius: Float, onRadius: (Float) -> Unit) {
    val stops = ObstacleSelection.RADIUS_STOPS_M
    SliderRow(label, ObstacleSelection.radiusToSlider(radius.toDouble()), { onRadius(ObstacleSelection.sliderToRadius(it).toFloat()) },
        0f..stops.lastIndex.toFloat(), valueLabel = "${Format.num(radius.toDouble(), 2)} m", steps = stops.size - 2)
}

/**
 * Type, object radius and margin around it: size of an obstacle's exclusion zone. The type offers its usual radius
 * (post 0.10 m, tree 0.30 m…), adjustable afterwards.
 */
@Composable
fun ColumnScope.ObstacleSizeEditor(kind: ObstacleKind, onKind: (ObstacleKind) -> Unit, radius: Float, onRadius: (Float) -> Unit,
                                   margin: Float, onMargin: (Float) -> Unit) {
    ChipChoice(ObstacleKind.entries.map { it to it.label }, kind, { onKind(it); onRadius(it.defaultRadiusM.toFloat()) })
    ObstacleRadiusRow(tr("Object radius", "Rayon de l'objet"), radius, onRadius)
    SliderRow(tr("Margin around the object", "Marge autour de l'objet"), margin, onMargin, 0f..LocalObstacle.MAX_MARGIN_M.toFloat(),
        valueLabel = "${Format.num(margin.toDouble(), 2)} m", steps = 39)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0.3f, 0.5f, 1.0f).forEach { preset ->
            SecondaryPillButton(tr("Margin ${Format.num(preset.toDouble(), 1)} m", "Marge ${Format.num(preset.toDouble(), 1)} m"), { onMargin(preset) }, Modifier.weight(1f))
        }
    }
    KeyValueRow(tr("Excluded zone", "Zone exclue"), ObstacleSelection.exclusionLabel(radius.toDouble(), margin.toDouble()))
}

/** Sheet of a saved obstacle tapped on the map: name, exclusion zone size, or deletion. */
@Composable
fun ObstacleEditSheet(obstacles: List<LocalObstacle>) {
    val openedId by MapExtraLayers.openedObstacle.collectAsState()
    val obstacle = obstacles.firstOrNull { it.id == openedId } ?: return
    var kind by remember(obstacle.id) { mutableStateOf(obstacle.kind) }
    var radius by remember(obstacle.id) { mutableFloatStateOf(obstacle.radiusM.toFloat()) }
    var margin by remember(obstacle.id) { mutableFloatStateOf(obstacle.marginM.toFloat()) }
    // Name (2026-12-20, user: obstacles must be renameable); blank shows the kind, as before.
    var name by remember(obstacle.id) { mutableStateOf(obstacle.label) }
    var confirmDelete by remember(obstacle.id) { mutableStateOf(false) }
    LubaDialog(onDismissRequest = { MapExtraLayers.close() }, title = obstacle.label.ifBlank { obstacle.kind.label }, content = {
        LubaTextField(name, { name = it.take(MAX_NAME_LENGTH) }, tr("Name", "Nom"), placeholder = kind.label)
        KeyValueRow("Position", "${Format.num(obstacle.x, 2)} / ${Format.num(obstacle.y, 2)} m")
        if (obstacle.incidents.isNotEmpty()) KeyValueRow("Incidents", "${obstacle.incidents.size}")
        if (confirmDelete) {
            val contacts = PresumedObstacles.hiddenContacts(MapExtraLayers.latest.events, obstacle, obstacles.filter { it.id != obstacle.id },
                Clock.now()).size
            if (contacts > 0) Text(tr("The $contacts bumper contacts recorded at this place will be dismissed too, so that it does not come back as a presumed obstacle.",
                "Les $contacts contacts pare-chocs consignés à cet endroit seront écartés aussi, pour qu'il ne revienne pas en obstacle présumé."),
                style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        }
        Text(tr("Size of the zone that routes avoid around this obstacle. Mowing and moves are recomputed.", "Taille de la zone que les trajets évitent autour de cet obstacle. La tonte et les déplacements sont recalculés."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        ObstacleSizeEditor(kind, { kind = it }, radius, { radius = it }, margin, { margin = it })
    }, footer = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryPillButton(if (confirmDelete) tr("Confirm deletion", "Confirmer la suppression") else tr("Delete", "Supprimer"), {
                if (!confirmDelete) confirmDelete = true
                else { MapExtraLayers.actions?.invoke(DifficultyAction.Delete(obstacle.id)); MapExtraLayers.close() }
            }, Modifier.weight(1f))
            PrimaryPillButton(tr("Save", "Enregistrer"), {
                MapExtraLayers.actions?.invoke(DifficultyAction.Register(obstacle.edited(
                    radiusM = ObstacleSelection.clampRadius(radius.toDouble()), marginM = ObstacleSelection.clampMargin(margin.toDouble()),
                    kind = kind, label = name.trim(), atMs = Clock.now())))
                MapExtraLayers.close()
            }, Modifier.weight(1f))
        }
    })
}

/**
 * Sheet of a presumed obstacle tapped on the map (repeated or recent bumper contacts, avoided by route preparation):
 * save it as an obstacle with the chosen exclusion size (then edited like any saved obstacle), or dismiss it with all
 * its contacts (object removed, false contacts).
 */
@Composable
fun PresumedObstacleSheet(ui: DifficultyUi) {
    val openedId by MapExtraLayers.openedPresumed.collectAsState()
    val presumed = ui.presumed.firstOrNull { it.id == openedId } ?: return
    var kind by remember(presumed.id) { mutableStateOf(presumed.kind) }
    var radius by remember(presumed.id) { mutableFloatStateOf(ObstacleSelection.clampRadius(presumed.radiusM).toFloat()) }
    var margin by remember(presumed.id) { mutableFloatStateOf(ObstacleSelection.clampMargin(presumed.marginM).toFloat()) }
    val contacts = PresumedObstacles.contactsOf(ui.events, presumed.id, Clock.now())
    val dateFormat = SimpleDateFormat(tr("yyyy-MM-dd HH:mm", "dd/MM/yyyy HH:mm"), I18n.locale)
    val lastContact = dateFormat.format(Date(presumed.updatedAtMs))
    LubaDialog(onDismissRequest = { MapExtraLayers.close() }, title = presumed.label.ifBlank { tr("Presumed obstacle", "Obstacle présumé") }, content = {
        KeyValueRow("Position", "${Format.num(presumed.x, 2)} / ${Format.num(presumed.y, 2)} m")
        KeyValueRow(tr("Contacts at this place", "Contacts à cet endroit"), "${contacts.size}")
        KeyValueRow(tr("Last contact", "Dernier contact"), lastContact)
        Text(if (ui.avoidPresumed) tr("Not saved: routes avoid it while its contacts are recent or repeated. Save it to keep it and set its size, or dismiss it if the object is gone.",
                "Non enregistré : les trajets l'évitent tant que ses contacts sont récents ou répétés. Enregistrez-le pour le garder et régler sa taille, ou écartez-le si l'objet n'est plus là.")
            else tr("Not saved, and presumed obstacles are not avoided (Service → Obstacles). Save it so that routes avoid it.",
                "Non enregistré, et les obstacles présumés ne sont pas évités (Service → Obstacles). Enregistrez-le pour que les trajets l'évitent."),
            style = MaterialTheme.typography.bodySmall, color = MammotionColors.TextSecondary)
        // The latest contact keeps its photo and details.
        contacts.maxByOrNull { it.atMs }?.let { latest ->
            SecondaryPillButton(tr("Open the latest contact", "Ouvrir le dernier contact"), { MapExtraLayers.open(latest) }, Modifier.fillMaxWidth())
        }
        ObstacleSizeEditor(kind, { kind = it }, radius, { radius = it }, margin, { margin = it })
    }, footer = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryPillButton(tr("Dismiss", "Écarter"), {
                MapExtraLayers.actions?.invoke(DifficultyAction.DismissPresumed(presumed.id)); MapExtraLayers.close()
            }, Modifier.weight(1f))
            PrimaryPillButton(tr("Save the obstacle", "Enregistrer l'obstacle"), {
                MapExtraLayers.actions?.invoke(DifficultyAction.Register(ObstacleSelection.fromPresumed(presumed, kind,
                    radius.toDouble(), margin.toDouble(), UUID.randomUUID().toString(), Clock.now(), lastContact)))
                MapExtraLayers.close()
            }, Modifier.weight(1f))
        }
    })
}

/** Longest obstacle name typed in its sheet: the limit [LocalObstacle] accepts. */
private const val MAX_NAME_LENGTH = 120
