package fr.luba.poc.ble

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything a mowing reads on the phone that runs it, sent from the pilot to the gateway before the gateway runs the
 * mowing itself (2026-12-19, mowing run by the gateway, phase 2). The gateway runs the same mowing code, so it is given
 * the same files and settings rather than a summary of them: whatever the planner, the recoveries and the automatic
 * resumes read, they read it there too, and the same plan comes out on both phones.
 *
 * Contents: the map state files ([FILES]), the robot map cache, the mowing checkpoint and trail ([PREFIXED]) and the
 * mowing settings ([PREFS]). Never an account, relay, pairing or update file: the gateway keeps its own.
 * Encoded as gzipped JSON; each send replaces the gateway's copy of everything it holds.
 */
object MissionBundle {
    const val VERSION = 1
    /**
     * Map state files, top level of the app's files folder, and the mowing history (the gateway adds this mowing to it
     * and sends it back, [Kind.RETURN]).
     */
    val FILES = setOf("placed-outlines.json", "map-corrections.json", "area-names.json", "obstacles.json", "difficulties.json",
        "border-types.json", "zone-orientations.json", "slide-field.json", "mowing-history.json")
    /** Per-robot files named after a hash of the robot's id: map cache, checkpoint, trail. */
    private val PREFIXED = Regex("""(map|mission-checkpoint|mission-trail)-[0-9a-f]{64}\.(json|bin)""")
    /** Preference files the mowing reads. Not identity, relay, gateway pairing, theme, updates or local alert history. */
    val PREFS = setOf("border-validations", "caster_drift", "difficulties", "dock_exit", "gate-spots", "last_position_robot", "mammotion_map_selection",
        "map-bases", "map_layers", "motion_calibration", "mowing_task", "mowing_task_areas", "obstacle_photo", "planner", "relief",
        "return-lanes", "robot_product_type", "smart_features", "trajectory_speed", "wash-spots", "weather", "work_window", "zone-starts")

    /**
     * What a mowing run by the gateway learnt and did, sent back to the pilot when it ends: checkpoint, trail, history,
     * difficulties, slides, zone orientations, the robot's calibration and the dock's exit line (2026-12-26 to 2027-01-01:
     * each handover put the pilot's old line back, so every exit was averaged with the same two older ones). Never what the user edits on the pilot
     * (outlines, corrections, names, border marks, settings), which may have changed meanwhile.
     */
    val RETURN_FILES = setOf("difficulties.json", "slide-field.json", "zone-orientations.json", "mowing-history.json")
    private val RETURN_PREFIXED = Regex("""(mission-checkpoint|mission-trail)-[0-9a-f]{64}\.(json|bin)""")
    val RETURN_PREFS = setOf("motion_calibration", "caster_drift", "last_position_robot", "dock_exit")

    /** Kind of bundle: the pilot's inputs ([collect]) or what the gateway's mowing sends back ([Kind.RETURN]). */
    enum class Kind(val files: (String) -> Boolean, val prefs: Set<String>) {
        INPUTS({ name -> wanted(name) }, PREFS),
        RETURN({ name -> name in RETURN_FILES || RETURN_PREFIXED.matches(name) }, RETURN_PREFS),
    }

    /** What [apply] wrote. */
    data class Applied(val files: Int, val prefs: Int, val bytes: Int, val sentAt: Long)

    fun wanted(name: String) = name in FILES || PREFIXED.matches(name)

    /**
     * The bundle of [filesDir] and of the preference files read by [prefs] (name → its values, as
     * `SharedPreferences.getAll` gives them); [sentAt] dates it.
     */
    fun collect(filesDir: File, prefs: (String) -> Map<String, *>, sentAt: Long, kind: Kind = Kind.INPUTS): ByteArray {
        val files = JSONObject()
        filesDir.listFiles { f -> f.isFile && kind.files(f.name) }?.sortedBy { it.name }?.forEach { f ->
            files.put(f.name, Base64.getEncoder().encodeToString(f.readBytes()))
        }
        val settings = JSONObject()
        for (name in kind.prefs.sorted()) {
            val values = JSONObject()
            prefs(name).toSortedMap().forEach { (key, value) -> typed(value)?.let { values.put(key, it) } }
            settings.put(name, values)
        }
        val json = JSONObject().put("version", VERSION).put("kind", kind.name).put("sentAt", sentAt).put("files", files).put("prefs", settings)
        return ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(json.toString().toByteArray(Charsets.UTF_8)) } }.toByteArray()
    }

    /**
     * Writes [bundle] into [filesDir] and the preference files through [writePrefs] (name, values: it replaces all of
     * that file's values). Files the bundle names but no longer holds are removed, so a cleared obstacle list or a
     * finished mowing does not linger on the gateway. Throws on a bundle it cannot read, before writing anything.
     */
    fun apply(bundle: ByteArray, filesDir: File, kind: Kind = Kind.INPUTS, writePrefs: (String, Map<String, Any>) -> Unit): Applied {
        val json = JSONObject(String(GZIPInputStream(ByteArrayInputStream(bundle)).use { it.readBytes() }, Charsets.UTF_8))
        val version = json.getInt("version")
        require(version == VERSION) { "Mowing bundle version $version, expected $VERSION" }
        require(json.optString("kind", Kind.INPUTS.name) == kind.name) { "Mowing bundle of kind ${json.optString("kind")}, expected ${kind.name}" }
        val files = json.getJSONObject("files")
        val decoded = files.keys().asSequence().associateWith { name ->
            require(kind.files(name)) { "File not allowed in a mowing bundle: $name" }
            Base64.getDecoder().decode(files.getString(name))
        }
        val prefs = json.getJSONObject("prefs")
        val settings = prefs.keys().asSequence().associateWith { name ->
            require(name in kind.prefs) { "Settings not allowed in a mowing bundle: $name" }
            val values = prefs.getJSONObject(name)
            values.keys().asSequence().associateWith { key -> untyped(values.getJSONObject(key)) }
        }
        filesDir.mkdirs()
        filesDir.listFiles { f -> f.isFile && kind.files(f.name) && f.name !in decoded }?.forEach { it.delete() }
        decoded.forEach { (name, bytes) ->
            val target = File(filesDir, name); val tmp = File(filesDir, "$name.tmp")
            tmp.writeBytes(bytes)
            check(tmp.renameTo(target)) { "Could not write $name" }
        }
        settings.forEach { (name, values) -> writePrefs(name, values) }
        return Applied(decoded.size, settings.size, bundle.size, json.optLong("sentAt"))
    }

    private fun typed(value: Any?): JSONObject? = when (value) {
        is String -> JSONObject().put("t", "s").put("v", value)
        is Boolean -> JSONObject().put("t", "b").put("v", value)
        is Int -> JSONObject().put("t", "i").put("v", value)
        is Long -> JSONObject().put("t", "l").put("v", value)
        is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
        is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(value.filterIsInstance<String>().sorted()))
        else -> null
    }

    private fun untyped(o: JSONObject): Any = when (val t = o.getString("t")) {
        "s" -> o.getString("v")
        "b" -> o.getBoolean("v")
        "i" -> o.getInt("v")
        "l" -> o.getLong("v")
        "f" -> o.getDouble("v").toFloat()
        "ss" -> o.getJSONArray("v").let { a -> (0 until a.length()).map(a::getString).toSet() }
        else -> error("Unknown setting type $t")
    }
}
