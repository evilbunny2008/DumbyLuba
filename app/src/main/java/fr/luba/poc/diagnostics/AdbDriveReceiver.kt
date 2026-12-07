package fr.luba.poc.diagnostics

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModelProvider
import fr.luba.poc.Clock
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.camera.CameraController
import fr.luba.poc.manual.Joystick
import fr.luba.poc.relay.RelayApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

/**
 * Drive and photograph from a computer over adb (2026-12-06: gathering pictures of the garden cart from every side to
 * teach the camera to drive round it). Declared with the `DUMP` permission: only the adb shell (and the system) can send
 * it, never another app on the phone.
 *
 * - `DRIVE` (`forward`, `turn` −1..1, `speed` %, `ms` ≤ [MAX_PULSE_MS]): one joystick pulse through
 *   [RobotBle.manualInput], with every guard of the on-screen joystick (blades OFF, no mission, robot ready…), then STOP.
 *   The input is refreshed every [TICK_MS]; a lost broadcast cannot leave the robot moving (input stale after 500 ms).
 * - `SNAP` (`name`): the current frame of the camera shown on this phone (camera view open) saved as
 *   `files/captures/<name>.jpg`, with the robot pose in `captures/index.csv`.
 * - `STATUS`: robot pose and state.
 * The result line comes back in the `am broadcast` output (`data="…"`).
 *
 * `adb shell am broadcast -n fr.luba.poc/.diagnostics.AdbDriveReceiver -a fr.luba.poc.DRIVE --ef forward 0.5 --ei ms 800`
 */
class AdbDriveReceiver : BroadcastReceiver() {
    companion object {
        const val DRIVE = "fr.luba.poc.DRIVE"
        const val SNAP = "fr.luba.poc.SNAP"
        const val STATUS = "fr.luba.poc.STATUS"
        const val MAX_PULSE_MS = 1500
        const val TICK_MS = 150L
        const val DEFAULT_SPEED = 20
        const val MAX_SPEED = 40
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? RelayApplication ?: return
        val robot = ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[RobotBle::class.java]
        val pending = goAsync()
        scope.launch {
            val result = runCatching {
                when (intent.action) {
                    DRIVE -> drive(robot, intent)
                    SNAP -> snap(context, robot, intent.getStringExtra("name") ?: Clock.now().toString())
                    STATUS -> pose(robot)
                    else -> "unknown action ${intent.action}"
                }
            }.getOrElse { "error ${it.message ?: it.javaClass.simpleName}" }
            pending.resultData = result
            pending.finish()
        }
    }

    private suspend fun drive(robot: RobotBle, intent: Intent): String {
        val forward = intent.getFloatExtra("forward", 0f).coerceIn(-1f, 1f)
        val turn = intent.getFloatExtra("turn", 0f).coerceIn(-1f, 1f)
        val speed = intent.getIntExtra("speed", DEFAULT_SPEED).coerceIn(10, MAX_SPEED)
        val ms = intent.getIntExtra("ms", 500).coerceIn(0, MAX_PULSE_MS)
        // Screen axes: pushing the stick up is negative; here positive [forward] drives forward, positive [turn] turns left.
        val (linear, angular) = Joystick.dualCommand(-forward, -turn, speed)
        robot.beginManualGesture()
        val end = Clock.elapsed() + ms
        var accepted = true
        try {
            while (Clock.elapsed() < end) {
                if (!robot.manualInput(linear, angular)) { accepted = false; break }
                delay(TICK_MS.milliseconds)
            }
        } finally { robot.stopManual("adb") }
        delay(300.milliseconds)
        return (if (accepted) "ok " else "refused: ${robot.state.value.manualStatus} ") + pose(robot)
    }

    private suspend fun snap(context: Context, robot: RobotBle, name: String): String {
        val safe = name.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        val shot = CameraController.snapshot() ?: return "no frame: open the camera view on this phone"
        if (shot.jpeg.isEmpty()) return "empty frame"
        val pose = pose(robot)
        withContext(Dispatchers.IO) {
            val dir = File(context.getExternalFilesDir(null), "captures").apply { mkdirs() }
            File(dir, "$safe.jpg").writeBytes(shot.jpeg)
            File(dir, "index.csv").appendText("$safe,${Clock.now()},$pose\n")
        }
        return "saved $safe.jpg ${shot.jpeg.size} B $pose"
    }

    private fun pose(robot: RobotBle): String {
        val t = robot.state.value.telemetry
        return String.format(Locale.ROOT, "x=%s y=%s heading=%s state=%s battery=%s",
            t.x?.let { "%.2f".format(Locale.ROOT, it) }, t.y?.let { "%.2f".format(Locale.ROOT, it) },
            t.heading?.let { "%.0f".format(Locale.ROOT, it) }, t.robotState, t.battery)
    }
}
