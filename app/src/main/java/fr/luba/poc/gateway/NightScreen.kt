package fr.luba.poc.gateway

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import fr.luba.poc.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * Black screen on the gateway phone (mounted on the robot): its lit screen stands out in the garden at night
 * (2026-12-02, user's request). After [IDLE_MS] without a touch, the whole app is covered in black, system bars hidden
 * and backlight at its minimum (the moto g37's LCD still glows through black pixels); a touch brings the screen back.
 * The camera watch keeps working: its video view stays composed under the black layer.
 */
object NightScreen {
    const val IDLE_MS = 60_000L
    /** Touch timestamps written at most this often (every move event would recompose). */
    private const val TOUCH_GRANULARITY_MS = 500L
    private const val PREFS = "gateway_night_screen"
    private const val KEY_ENABLED = "enabled"

    var lastTouch by mutableLongStateOf(Clock.now()); private set
    var enabled by mutableStateOf(true); private set

    fun load(context: Context) { enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true) }

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_ENABLED, value) }
        enabled = value; touched()
    }

    /** Any touch on the app (MainActivity.dispatchTouchEvent). Main thread. */
    fun touched(now: Long = Clock.now()) { if (now - lastTouch >= TOUCH_GRANULARITY_MS) lastTouch = now }

    fun black(enabled: Boolean, lastTouch: Long, now: Long): Boolean = enabled && now - lastTouch >= IDLE_MS
}

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Black layer over the whole app on the gateway phone ([NightScreen]). */
@Composable
fun BoxScope.GatewayNightScreen() {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(Clock.now()) }
    LaunchedEffect(Unit) {
        NightScreen.load(context)
        while (true) { now = Clock.now(); delay(1_000.milliseconds) }
    }
    val black = NightScreen.black(NightScreen.enabled, NightScreen.lastTouch, now)
    DisposableEffect(black) {
        val window = context.activity()?.window
        if (window != null) {
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            val attrs = window.attributes
            if (black) {
                attrs.screenBrightness = 0.01f
                bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                bars.show(WindowInsetsCompat.Type.systemBars())
            }
            window.attributes = attrs
        }
        onDispose {
            if (window != null && black) {
                window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
                WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    // The touch that wakes the screen ends here: it never reaches the button under the black layer.
    if (black) Box(Modifier.matchParentSize().background(Color.Black).pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
    })
}
