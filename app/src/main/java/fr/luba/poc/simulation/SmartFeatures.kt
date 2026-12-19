package fr.luba.poc.simulation

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Switches of the optional route features, kept between launches ([SmartFeatures]). */
data class SmartFeatureFlags(
    /** [AdaptiveSpeed]: slower in narrow passages, near Danger borders, in incident areas and with a degraded RTK. */
    val adaptiveSpeed: Boolean = true,
    /** [ReturnLanes]: returns to the base alternated between approach lanes. */
    val returnLanes: Boolean = true,
    /** [fr.luba.poc.diagnostics.LiftResume]: mowing resumed on its own after a brief lift, robot level and still. Off by default. */
    val liftResume: Boolean = false,
    /** [SpotPickup]: at the end of a mowing, the missed spots worth the battery mowed before going home. */
    val spotPickup: Boolean = true,
    /** [fr.luba.poc.ble.MissionHandover]: a gateway able to run the mowing runs it; the pilot watches. */
    val gatewayRunsMowing: Boolean = true,
)

/**
 * Switches of the adaptive speed and of the return lanes (Map → Mow → Task settings → Smart features), read by the
 * pilot when it prepares and tracks a route. The gateway does not read its own: the pilot sends the adaptive speed
 * switch with each leg ([fr.luba.poc.autonomy.LegSpec.adaptiveSpeed]). The rain return has its own switch in the
 * weather settings ([fr.luba.poc.weather.WeatherState.rainReturn]). Adaptive speed and return lanes are on until switched
 * off; the resume after a brief lift stays off until switched on (it overrides a safety stop).
 */
object SmartFeatures {
    private var prefs: SharedPreferences? = null
    private val state = MutableStateFlow(SmartFeatureFlags())
    val flow: StateFlow<SmartFeatureFlags> get() = state
    val adaptiveSpeed: Boolean get() = state.value.adaptiveSpeed
    val returnLanes: Boolean get() = state.value.returnLanes
    val liftResume: Boolean get() = state.value.liftResume
    val spotPickup: Boolean get() = state.value.spotPickup
    val gatewayRunsMowing: Boolean get() = state.value.gatewayRunsMowing

    /** [force]: read again (mowing run by the gateway: the pilot's settings were just written here, [fr.luba.poc.ble.MissionBundle]). */
    fun init(context: Context, force: Boolean = false) {
        if (prefs != null && !force) return
        prefs = context.applicationContext.getSharedPreferences("smart_features", Context.MODE_PRIVATE).also {
            state.value = SmartFeatureFlags(it.getBoolean(ADAPTIVE_SPEED, true), it.getBoolean(RETURN_LANES, true), it.getBoolean(LIFT_RESUME, false),
                it.getBoolean(SPOT_PICKUP, true), it.getBoolean(GATEWAY_RUNS, true))
        }
    }

    fun set(flags: SmartFeatureFlags) {
        state.value = flags
        prefs?.edit { putBoolean(ADAPTIVE_SPEED, flags.adaptiveSpeed); putBoolean(RETURN_LANES, flags.returnLanes); putBoolean(LIFT_RESUME, flags.liftResume)
            putBoolean(SPOT_PICKUP, flags.spotPickup); putBoolean(GATEWAY_RUNS, flags.gatewayRunsMowing) }
    }

    private const val ADAPTIVE_SPEED = "adaptive_speed"
    private const val RETURN_LANES = "return_lanes"
    private const val LIFT_RESUME = "lift_resume"
    private const val SPOT_PICKUP = "spot_pickup"
    private const val GATEWAY_RUNS = "gateway_runs_mowing"
}
