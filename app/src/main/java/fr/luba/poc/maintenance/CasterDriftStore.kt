package fr.luba.poc.maintenance

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** [CasterDrift] episodes and last warning per robot (Bluetooth address), on the pilot phone. */
object CasterDriftStore {
    data class Robot(val episodes: List<CasterDrift.Episode> = emptyList(), val warnedAt: Long? = null)

    private var prefs: SharedPreferences? = null
    private val state = MutableStateFlow<Map<String, Robot>>(emptyMap())
    val flow: StateFlow<Map<String, Robot>> get() = state

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("caster_drift", Context.MODE_PRIVATE).also { p ->
            state.value = p.all.keys.filter { it.startsWith(EPISODES) }.associate { key ->
                val id = key.removePrefix(EPISODES)
                id to Robot(decode(p.getString(key, "").orEmpty()), p.getLong(WARNED + id, 0L).takeIf { it > 0 })
            }
        }
    }

    fun robot(id: String?): Robot = id?.let { state.value[it] } ?: Robot()

    /** Episode recorded; returns the side to warn about when the warning is due now (and marks it given). */
    fun record(id: String, episode: CasterDrift.Episode): CasterDrift.Side? {
        val before = robot(id)
        val kept = (before.episodes + episode).filter { episode.at - it.at in 0..CasterDrift.WINDOW_MS }.takeLast(MAX)
        val side = CasterDrift.due(kept, episode.at, before.warnedAt)
        save(id, Robot(kept, if (side != null) episode.at else before.warnedAt))
        return side
    }

    /** Casters cleaned: episodes and the warning forgotten, the next drift counts from zero. */
    fun cleaned(id: String) = save(id, Robot())

    private fun save(id: String, robot: Robot) {
        state.value = state.value + (id to robot)
        prefs?.edit {
            putString(EPISODES + id, encode(robot.episodes))
            if (robot.warnedAt != null) putLong(WARNED + id, robot.warnedAt) else remove(WARNED + id)
        }
    }

    internal fun encode(episodes: List<CasterDrift.Episode>) =
        episodes.joinToString(";") { "${it.at},${it.side.name},${"%.1f".format(java.util.Locale.ROOT, it.againstDeg)},${it.durationMs},${it.angular}" }

    internal fun decode(text: String): List<CasterDrift.Episode> = text.split(';').mapNotNull { item ->
        val f = item.split(',')
        if (f.size != 5) return@mapNotNull null
        val side = CasterDrift.Side.entries.firstOrNull { it.name == f[1] } ?: return@mapNotNull null
        CasterDrift.Episode(f[0].toLongOrNull() ?: return@mapNotNull null, side, f[2].toDoubleOrNull() ?: return@mapNotNull null,
            f[3].toLongOrNull() ?: return@mapNotNull null, f[4].toIntOrNull() ?: return@mapNotNull null)
    }

    private const val EPISODES = "episodes_"
    private const val WARNED = "warned_"
    private const val MAX = 50
}
