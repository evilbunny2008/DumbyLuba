package fr.luba.poc.alerts

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModelProvider
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.relay.RelayApplication
import fr.luba.poc.vision.CameraCheck

/** "Ignore" / "Keep stopped" buttons of a camera stop question ([AlertKind.CAMERA_CHECK], [CameraCheck]). */
class CameraCheckReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION = "fr.luba.poc.CAMERA_CHECK"
        const val EXTRA_TAG = "tag"
        const val EXTRA_IGNORE = "ignore"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? RelayApplication ?: return
        val answer = if (intent.getBooleanExtra(EXTRA_IGNORE, false)) CameraCheck.Answer.IGNORE else CameraCheck.Answer.STOP
        ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[RobotBle::class.java].answerCameraCheck(answer)
        intent.getStringExtra(EXTRA_TAG)?.let { tag -> context.getSystemService(NotificationManager::class.java)?.cancel(tag, 1) }
    }
}
