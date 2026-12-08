package fr.luba.poc.protocol

import fr.luba.poc.proto.DevNetProto.DevNet
import fr.luba.poc.proto.DevNetProto.DrvListUpload
import fr.luba.poc.proto.DevNetProto.WifiConfType
import fr.luba.poc.proto.DevNetProto.WifiIotStatusReport
import fr.luba.poc.proto.LubaMsgProto.LubaMsg
import org.junit.Assert.assertEquals
import org.junit.Test

/** Robot's own Wi-Fi: status and saved networks read from its reports, and the reconnect command (2026-12-08). */
class RobotWifiStatusTest {
    private fun net(n: DevNet.Builder) = LubaMsg.newBuilder().setNet(n).build()

    @Test fun wifiStatusAndSavedNetworksAreRead() {
        val r = TelemetryReducer()
        r.accept(net(DevNet.newBuilder().setToappWifiIotStatus(WifiIotStatusReport.newBuilder().setWifiConnected(false))), 1000L, 0L)
        assertEquals(false, r.value.wifiConnected); assertEquals(false, r.value.iotConnected); assertEquals(1000L, r.value.lastWifiStatusAt)
        r.accept(net(DevNet.newBuilder().setToappListUpload(DrvListUpload.newBuilder().setSum(2).setCurrent(1).setMemssid("A"))), 2000L, 0L)
        r.accept(net(DevNet.newBuilder().setToappListUpload(DrvListUpload.newBuilder().setSum(2).setCurrent(2).setMemssid("B"))), 2100L, 0L)
        assertEquals(listOf("A", "B"), r.value.savedWifi)
        r.accept(net(DevNet.newBuilder().setToappListUpload(DrvListUpload.newBuilder().setSum(1).setCurrent(1).setMemssid("C"))), 3000L, 0L)
        assertEquals(listOf("C"), r.value.savedWifi)
    }

    @Test fun reconnectNeverDisconnectsOrForgets() {
        val m = LubaMsg.parseFrom(Commands().reconnectWifi(0L))
        assertEquals(WifiConfType.ReconnectWifi, m.net.todevConfType)
    }
}
