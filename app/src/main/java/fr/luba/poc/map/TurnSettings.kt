package fr.luba.poc.map

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import fr.luba.poc.i18n.tr
import fr.luba.poc.ui.components.SliderRow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Distance setting in meters kept between two launches ([key] in the "planner" preferences), in steps of 10 cm within
 * [range]. [label] and [valueLabel] are evaluated at display time (interface language).
 */
open class DistanceSetting(val defaultM: Double, private val key: String, val range: ClosedFloatingPointRange<Double>,
                           private val label: () -> String, private val valueLabel: (Double) -> String) {
    private var prefs: SharedPreferences? = null
    private val state = MutableStateFlow(defaultM)
    val flow: StateFlow<Double> get() = state
    val meters: Double get() = state.value

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("planner", Context.MODE_PRIVATE).also {
            state.value = sanitize(it.getFloat(key, defaultM.toFloat()).toDouble())
        }
    }
    fun set(value: Double) {
        val clean = sanitize(value)
        state.value = clean
        prefs?.edit { putFloat(key, clean.toFloat()) }
    }
    fun sanitize(value: Double): Double =
        if (!value.isFinite()) defaultM else ((value * 10).roundToInt() / 10.0).coerceIn(range)

    @Composable
    fun Slider() {
        val value by state.collectAsState()
        SliderRow(label(), value.toFloat(), { set(it.toDouble()) }, range.start.toFloat()..range.endInclusive.toFloat(),
            valueLabel = valueLabel(value), steps = ((range.endInclusive - range.start) * 10).roundToInt() - 1)
    }
}

/**
 * Straight back-off after the robot refused to turn ([fr.luba.poc.autonomy.TurnStart]), before the gentle restart.
 * 2026-11-30: the refusals came within about 1 m of the clothes line pole, facing it; 20 cm left the robot at 0.79 m and
 * then 1.06 m, still refused. Shortened to what the map allows behind the robot.
 */
object TurnBackOffSetting : DistanceSetting(1.0, "turn_refusal_back_off_m", 0.2..2.0,
    { tr("Back-off after a refused turn", "Recul après un refus de tourner") },
    // Short value: a long one squeezes the label into a two-character column (2026-12-01).
    { "%.1f m".format(it) })

/**
 * Rows ending facing a mapped obstacle stop this far from it ([fr.luba.poc.map.CoveragePlanner], keep-out cones), so the
 * robot never turns on the spot facing it closer than that. 0: off. 2026-11-30: every refused turn was within 1.06 m of
 * the clothes line pole and within 25° of facing it; rows ended 0.50 m from it.
 */
/**
 * Lawn friendly ([TurnStyle.LAWN]): a cell takes its passes one in several, for rolling U-turns, up to this many times
 * the cost of its zigzag with pivots ([CoveragePlanner.LAWN_COST_TOLERANCE] by default). Higher: rolling U-turns in more
 * places, at the price of more transits between pieces; 1.0: only where they are no dearer (2026-12-01). Up to × 10,
 * the choice left to the user.
 */
object LawnTurnCostSetting : DistanceSetting(CoveragePlanner.LAWN_COST_TOLERANCE, "lawn_turn_cost_tolerance", 1.0..10.0,
    { tr("Rolling U-turns: maximum cost", "Demi-tours en roulant : coût maximal") },
    { "× %.1f".format(it) })

object FacingObstacleSetting : DistanceSetting(1.2, "facing_obstacle_clearance_m", 0.0..2.0,
    { tr("Turn clearance in front of obstacles", "Dégagement de rotation devant les obstacles") },
    { if (it <= 0.0) tr("off", "désactivé") else "%.1f m".format(it) })
