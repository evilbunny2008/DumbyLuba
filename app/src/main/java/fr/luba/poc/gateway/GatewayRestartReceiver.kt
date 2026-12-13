package fr.luba.poc.gateway

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Announces a restart of the gateway app from a computer, just before an update is installed over adb: the pilot is
 * told ([GatewayService.announceRestart]) and waits for the gateway instead of notifying it as lost (2026-12-13, user:
 * no pointless notification when the gateway restarts). Declared with the `DUMP` permission: only the adb shell (and
 * the system) can send it.
 *
 * `adb shell am broadcast -n fr.luba.poc/.gateway.GatewayRestartReceiver -a fr.luba.poc.GATEWAY_RESTARTING`
 *
 * The result (`data="…"`) says whether a pilot was told.
 */
class GatewayRestartReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION = "fr.luba.poc.GATEWAY_RESTARTING"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        resultData = if (GatewayService.announceRestart(GatewayProtocol.RESTART_UPDATE)) "pilot told" else "no pilot connected"
    }
}
