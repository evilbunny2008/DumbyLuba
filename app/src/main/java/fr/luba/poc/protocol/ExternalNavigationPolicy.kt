package fr.luba.poc.protocol

import fr.luba.poc.proto.LubaMsgProto.LubaMsg

/** BLE is the transport; NAV missions would still hand the route over to the firmware.
 * Only exception: the native return to base (action 5, [nativeReturn]): "Recharge" from anywhere, or the docking at the
 * end of the local route. Native mowing and native base exit remain forbidden from the pilot. Sole exception, on the
 * gateway: the station exit falls back on the firmware's leave-dock when the robot, charging, ignores the exit commands
 * ([fr.luba.poc.autonomy.PileLeave], chosen by the user on 2026-12-04); it does not go through this policy. */
object ExternalNavigationPolicy {
    const val NATIVE_RETURN_ACTION = 5
    fun allows(payload: ByteArray, nativeReturn: Boolean = false): Boolean {
        val message = LubaMsg.parseFrom(payload)
        if (!message.hasNav()) return true
        val nav = message.nav
        val allowed = if (nativeReturn) setOf(2, 4, 12, NATIVE_RETURN_ACTION) else setOf(2, 4, 12)
        return !nav.hasBidireReqconverPath() && nav.todevOneTouchLeavePile == 0 &&
            (!nav.hasTodevTaskctrl() || nav.todevTaskctrl.action in allowed)
    }
}
