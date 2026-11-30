package fr.luba.poc.protocol

import fr.luba.poc.proto.LubaMsgProto.LubaMsg
import fr.luba.poc.proto.LubaMulProto.SocMul

/**
 * Accessory commands the pilot may hand to the gateway while it drives a route alone ([fr.luba.poc.autonomy.LegFrames.LEG_ACCESSORY]).
 * During gateway tracking the pilot writes nothing to the robot (a pilot write takes control back and stops the
 * tracking), so until 2026-11-30 the headlamp button did nothing while mowing. Only the headlamp's manual switch and
 * its state read pass: multimedia module, no movement or blade command, so the gateway writes them between its own
 * setpoints without disturbing the route.
 */
object GatewayAccessory {
    fun allows(payload: ByteArray): Boolean {
        val message = try { LubaMsg.parseFrom(payload) } catch (_: Exception) { return false }
        if (message.lubaSubMsgCase != LubaMsg.LubaSubMsgCase.MUL) return false
        return when (message.mul.subMulCase) {
            SocMul.SubMulCase.GET_LAMP -> message.mul.getLamp.getIds == Commands.HEADLAMP_READ_IDS
            SocMul.SubMulCase.SET_LAMP -> message.mul.setLamp.let { it.lampPowerCtrl == 2 && !it.ctrlLampBright &&
                it.setIds in setOf(Commands.HEADLAMP_ON_IDS, Commands.HEADLAMP_OFF_IDS) }
            else -> false
        }
    }
}
