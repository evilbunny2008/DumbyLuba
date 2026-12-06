package fr.luba.poc.alerts

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModelProvider
import fr.luba.poc.ble.RobotBle
import fr.luba.poc.relay.RelayApplication

/**
 * "Gate open" button of the gate notifications ([AlertKind.GATE_OUT], [AlertKind.GATE_IN]): the mission waiting at the
 * gate goes on ([RobotBle.gateOpened]) and the notification is removed.
 */
class GateOpenReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION = "fr.luba.poc.GATE_OPEN"
        const val EXTRA_TAG = "tag"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? RelayApplication ?: return
        ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[RobotBle::class.java].gateOpened()
        intent.getStringExtra(EXTRA_TAG)?.let { tag -> context.getSystemService(NotificationManager::class.java)?.cancel(tag, 1) }
    }
}
