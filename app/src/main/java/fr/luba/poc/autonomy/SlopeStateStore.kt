package fr.luba.poc.autonomy

import fr.luba.poc.quietly
import fr.luba.poc.simulation.SlopeMemory
import fr.luba.poc.simulation.TiltSlip
import java.io.File
import org.json.JSONObject

/**
 * Slope knowledge of the gateway kept across its restarts: the slip remembered by place ([SlopeMemory]) and the phone
 * tilt model fitted to the slips ([TiltSlip]), with the mount it was fitted for. 2026-12-12: both lived only in the
 * gateway app; after three installs in an evening the mower reached the slope by the footpath knowing nothing about it
 * each time and drifted into the fence while relearning it.
 */
class SlopeStateStore(private val dir: File) {
    private val file get() = File(dir, FILE)

    /** Saved state, or null without a readable file. */
    fun read(): JSONObject? = runCatching { file.takeIf { it.exists() }?.readText()?.let(::JSONObject) }.getOrNull()

    /** Slope memory restored from [read]; unchanged without a saved state. */
    fun restore(memory: SlopeMemory, saved: JSONObject? = read()) {
        saved?.optJSONObject("slope")?.let { quietly { memory.restore(it) } }
    }

    /** Tilt model restored from [saved] when it was fitted for the same [mountKey]. */
    fun restore(tilt: TiltSlip, mountKey: String, saved: JSONObject? = read()) {
        val t = saved?.optJSONObject("tilt")?.takeIf { saved.optString("mount") == mountKey } ?: return
        quietly { tilt.restore(t) }
    }

    /** Both written atomically (temporary file then rename). */
    fun write(memory: SlopeMemory, tilt: TiltSlip?, mountKey: String?) {
        val json = JSONObject().put("version", 1).put("slope", memory.toJson())
        if (tilt != null && mountKey != null) json.put("tilt", tilt.toJson()).put("mount", mountKey)
        dir.mkdirs()
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    companion object {
        const val FILE = "gateway-slope.json"
        /** Key of the mount a tilt model was fitted for. */
        fun mountKey(spec: TiltMountSpec?): String = spec?.toString() ?: "none"
    }
}
