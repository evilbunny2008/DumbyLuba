package fr.luba.poc.gateway

import android.content.Context
import androidx.core.content.edit
import fr.luba.poc.ble.MissionBundle

/**
 * Mowing inputs received from the pilot ([MissionBundle]), written into the gateway phone's own files and settings so
 * that a mowing run here reads exactly what the pilot planned with. The pilot's copy wins every time: each bundle
 * replaces what the previous one wrote.
 */
object GatewayMissionInputs {
    /** Last bundle written (null before any since the gateway started). */
    @Volatile var last: MissionBundle.Applied? = null
        private set

    /** Writes [data]; null once written, otherwise why not (a bundle that cannot be read changes nothing). */
    fun write(context: Context, data: ByteArray): String? = try {
        last = MissionBundle.apply(data, context.filesDir, writePrefs = prefsWriter(context))
        null
    } catch (error: Exception) {
        error.message ?: error.javaClass.simpleName
    }

    /** Replaces all of a preference file's values ([MissionBundle.apply]), on either phone. */
    fun prefsWriter(context: Context): (String, Map<String, Any>) -> Unit = { name, values ->
        context.getSharedPreferences(name, Context.MODE_PRIVATE).edit(commit = true) {
            clear()
            values.forEach { (key, value) ->
                when (value) {
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
        }
    }
}
