package fr.luba.poc.gateway

import fr.luba.poc.ble.RobotLink
import fr.luba.poc.proto.LubaMsgProto.LubaMsg
import fr.luba.poc.protocol.Blufi
import fr.luba.poc.protocol.Commands
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mowing run by the gateway: one controller (the gateway's own pilot, loopback) and watchers ([GatewayProtocol.CAP_MISSION]). */
class GatewayMissionTest {
    private val code = "042137"

    private class FakeLink(val listener: RobotLink.Listener) : RobotLink {
        val writes = CopyOnWriteArrayList<ByteArray>()
        @Volatile var closed = false
        override val description = "fake"
        override fun write(frame: ByteArray): Boolean {
            writes += frame.copyOf()
            Thread { Thread.sleep(5); listener.onWritten(this, 0) }.start()
            return true
        }
        override fun readRssi(): Boolean = true
        override fun close() { closed = true }
    }

    private val links = LinkedBlockingQueue<FakeLink>()
    private val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
    private val reports = CopyOnWriteArrayList<String>()
    private val admission = GatewayAdmission({ reports += it }, 2000)
    private val robot = GatewayRobot({ _, listener ->
        FakeLink(listener).also { link ->
            links.offer(link)
            Thread { Thread.sleep(20); listener.onDiscovering(link); listener.onReady(link, 247) }.start()
        }
    }, { reports += it }, keepaliveMs = 60_000)

    init {
        val limiter = AttemptLimiter()
        Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                val session = GatewaySession(socket, code, limiter, robot, { _, _ -> }, { reports += it }, silenceMs = 3000,
                    promote = admission::promote)
                Thread { if (admission.admit(session, socket)) try { session.run() } finally { admission.release(session) } }.start()
            }
        }.apply { isDaemon = true }.start()
    }

    @After fun close() { server.close(); robot.shutdown() }

    private fun open() = GatewayChannel.open("127.0.0.1", server.localPort, code, silenceMs = 3000)

    private fun waitFor(timeoutMs: Long = 10_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        return condition()
    }

    /** Next frame of [type] (PINGs and others skipped), or null within [ms]. */
    private fun GatewayChannel.next(type: Int, ms: Long = 5000, match: (GatewayProtocol.Frame) -> Boolean = { true }): GatewayProtocol.Frame? {
        val deadline = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < deadline) {
            val frame = runCatching { read() }.getOrNull() ?: return null
            if (frame.type == type && match(frame)) return frame
        }
        return null
    }

    private fun GatewayChannel.event(kind: String, ms: Long = 5000) =
        next(GatewayProtocol.EVENT, ms) { it.text().substringBefore('\n') == kind }?.text()?.substringAfter('\n', "")

    /** A pilot that opened the robot link (READY received). */
    private fun pilotWithRobot(): Pair<GatewayChannel, FakeLink> {
        val pilot = open()
        pilot.send(GatewayProtocol.OPEN, "AA:BB:CC:DD:EE:FF".toByteArray())
        pilot.next(GatewayProtocol.READY) ?: error("no READY")
        return pilot to (links.poll(5, TimeUnit.SECONDS) ?: error("no link"))
    }

    /** The gateway's own pilot takes the place from [pilot]: returns the controller's channel. */
    private fun hostTakesOver(): GatewayChannel {
        admission.expectHost()
        val host = open()
        assertEquals(GatewayProtocol.ROLE_WATCHER, host.role)
        host.send(GatewayProtocol.MISSION_HOST)
        assertEquals(GatewayProtocol.ROLE_CONTROLLER, host.event(GatewayProtocol.ROLE_EVENT))
        return host
    }

    @Test fun welcomeAnnouncesTheMissionCapability() {
        val pilot = open()
        assertTrue(GatewayProtocol.CAP_MISSION in pilot.capabilities)
        assertNull("the usual pilot has no role", pilot.role)
        pilot.close()
    }

    @Test fun withoutAnExpectedHostASecondPhoneIsStillRefused() {
        val (pilot, _) = pilotWithRobot()
        val second = runCatching { open() }
        assertTrue(second.exceptionOrNull() is GatewayDenied)
        assertEquals(GatewayAdmission.BUSY, (second.exceptionOrNull() as GatewayDenied).wire)
        pilot.close()
    }

    @Test fun hostTakesThePlaceAndThePilotWatchesWithoutASafetyStop() {
        val (pilot, link) = pilotWithRobot()
        val before = link.writes.size
        val host = hostTakesOver()
        assertEquals(GatewayProtocol.ROLE_WATCHER, pilot.event(GatewayProtocol.ROLE_EVENT))
        // The mowing goes on: no stop written, the Bluetooth link kept.
        Thread.sleep(300)
        assertEquals(before, link.writes.size)
        assertFalse(link.closed)
        // The controller opens the robot link held by the gateway, and drives.
        host.send(GatewayProtocol.OPEN, "AA:BB:CC:DD:EE:FF".toByteArray())
        host.next(GatewayProtocol.READY) ?: error("controller: no READY")
        // The watcher's writes are refused, answered so it does not wait.
        Blufi().encode(Commands().movement(400, 0), 247).forEach { pilot.send(GatewayProtocol.WRITE, it) }
        val written = pilot.next(GatewayProtocol.WRITTEN) ?: error("no WRITTEN")
        assertEquals(-1, written.int(0))
        // Other robot commands: refused by an event, the watcher's link stays open.
        pilot.send(GatewayProtocol.RELINK)
        assertEquals(MissionControl.WATCH_ONLY, pilot.event(GatewayProtocol.REFUSED_EVENT))
        host.close(); pilot.close()
    }

    /** 2026-12-23: a pilot restarted during the mowing searches before connecting; it must find the robot the gateway holds. */
    @Test fun aWatchersSearchReportsTheRobotTheGatewayHolds() {
        val (pilot, _) = pilotWithRobot()
        val host = hostTakesOver()
        host.send(GatewayProtocol.OPEN, "AA:BB:CC:DD:EE:FF".toByteArray())
        host.next(GatewayProtocol.READY) ?: error("controller: no READY")
        pilot.close()
        val watcher = open()
        assertEquals(GatewayProtocol.ROLE_WATCHER, watcher.role)
        watcher.send(GatewayProtocol.SCAN)
        val found = watcher.next(GatewayProtocol.SCAN_RESULT) ?: error("no SCAN_RESULT")
        assertEquals("AA:BB:CC:DD:EE:FF", GatewayProtocol.parseScanResult(found).second)
        assertTrue(watcher.next(GatewayProtocol.SCAN_END) != null)
        watcher.close(); host.close()
    }

    @Test fun anotherPhoneWatchesWhileTheControllerRunsTheMowingAndGetsTheRobotMessages() {
        val (pilot, link) = pilotWithRobot()
        val host = hostTakesOver()
        pilot.close()
        val watcher = open()
        assertEquals(GatewayProtocol.ROLE_WATCHER, watcher.role)
        assertTrue(waitFor { robot.watcherCount() == 1 })
        link.listener.onNotification(link, byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), watcher.next(GatewayProtocol.NOTIFY)?.payload)
        link.listener.onEvent(link, "robot_note", "hello", emptyMap())
        assertEquals("hello", watcher.event("robot_note"))
        watcher.close(); host.close()
    }

    @Test fun aWatchersStopIsWrittenByTheGatewayThenPassedToTheController() {
        val (pilot, link) = pilotWithRobot()
        val host = hostTakesOver()
        host.send(GatewayProtocol.OPEN, "AA:BB:CC:DD:EE:FF".toByteArray())
        host.next(GatewayProtocol.READY) ?: error("controller: no READY")
        Blufi().encode(Commands().movement(400, 0), 247).forEach { host.send(GatewayProtocol.WRITE, it) }
        host.next(GatewayProtocol.WRITTEN) ?: error("controller: no WRITTEN")
        val before = link.writes.size
        assertEquals(1, before)
        pilot.send(GatewayProtocol.MISSION_CONTROL, MissionControl.frame(MissionControl.STOP))
        assertEquals("${MissionControl.STOP}\n", host.event(GatewayProtocol.MISSION_CONTROL_EVENT))
        assertTrue(waitFor { link.writes.size > before })
        val stop = LubaMsg.parseFrom(requireNotNull(Blufi().also { it.receive(byteArrayOf(0x4d, 0, 0, 1, 0x08)) /* after frame 0 */ }.receive(link.writes[before])))
        assertEquals(0, stop.driver.todevDevmotionCtrl.setLinearSpeed)
        // Other actions are only passed on.
        pilot.send(GatewayProtocol.MISSION_CONTROL, MissionControl.frame(MissionControl.CAMERA_ANSWER, "ignore"))
        assertEquals("${MissionControl.CAMERA_ANSWER}\nignore", host.event(GatewayProtocol.MISSION_CONTROL_EVENT))
        host.close(); pilot.close()
    }

    @Test fun onlyTheExpectedLoopbackHostCanTakeThePlace() {
        val (pilot, _) = pilotWithRobot()
        // A pilot asking for control without the host being expected: refused, it keeps its place.
        pilot.send(GatewayProtocol.MISSION_HOST)
        assertEquals(MissionControl.WATCH_ONLY, pilot.event(GatewayProtocol.REFUSED_EVENT))
        assertTrue(admission.current?.controller == false)
        pilot.close()
    }

    @Test fun whenTheControllerLeavesItsWatchersAreClosedToReconnectAsPilots() {
        val (pilot, _) = pilotWithRobot()
        val host = hostTakesOver()
        host.send(GatewayProtocol.CLOSE); host.close()
        assertTrue(waitFor { runCatching { pilot.read(); false }.getOrDefault(true) })
        // The place is free again.
        assertTrue(waitFor { admission.current == null })
        pilot.close()
    }

    /** 2027-01-01: the controller's link closed and came back on the free place; the pilot phone was "busy" for two minutes. */
    @Test fun theControllerBackAfterItsLinkClosedStillLetsThePilotWatch() {
        val (pilot, _) = pilotWithRobot()
        val host = hostTakesOver()
        pilot.close(); host.close()
        assertTrue("place freed", waitFor { admission.current == null && admission.watching().isEmpty() })
        val back = open()
        assertNull("the place was free", back.role)
        // The phone comes back before the controller has said who it is.
        val early = open()
        assertEquals(GatewayProtocol.ROLE_WATCHER, early.role)
        back.send(GatewayProtocol.MISSION_HOST)
        assertEquals(GatewayProtocol.ROLE_CONTROLLER, back.event(GatewayProtocol.ROLE_EVENT))
        val watcher = open()
        assertEquals(GatewayProtocol.ROLE_WATCHER, watcher.role)
        watcher.close(); early.close(); back.close()
    }

    @Test fun theMowingOverAPilotCannotTakeTheControllersPlace() {
        val host = open().also { admission.expectHost(); it.send(GatewayProtocol.MISSION_HOST) }
        assertEquals(GatewayProtocol.ROLE_CONTROLLER, host.event(GatewayProtocol.ROLE_EVENT))
        admission.expectHost(false)
        host.close()
        assertTrue(waitFor { admission.current == null })
        val pilot = open()
        pilot.send(GatewayProtocol.MISSION_HOST)
        assertEquals(MissionControl.WATCH_ONLY, pilot.event(GatewayProtocol.REFUSED_EVENT))
        assertTrue(runCatching { open() }.exceptionOrNull() is GatewayDenied)
        pilot.close()
    }

    /** 2027-01-02: the results of a finished mowing never reached the pilot, whose screen stayed at 99 %. */
    @Test fun resultsNoPilotConfirmedAreSentAgainWhenTheRobotLinkOpens() {
        val confirmed = CopyOnWriteArrayList<Long>()
        robot.pendingResults = { if (confirmed.isEmpty()) listOf("5 0 1 AAAA") else emptyList() }
        robot.resultsWritten = { confirmed += it }
        val pilot = open()
        pilot.send(GatewayProtocol.OPEN, "AA:BB:CC:DD:EE:FF".toByteArray())
        assertEquals("5 0 1 AAAA", pilot.event(GatewayProtocol.MISSION_RESULTS_EVENT))
        pilot.send(GatewayProtocol.MISSION_CONTROL, MissionControl.frame(MissionControl.RESULTS_WRITTEN, "5"))
        assertTrue(waitFor { confirmed.toList() == listOf(5L) })
        pilot.close()
    }

    /** The last frames reach a watcher whose own frames were still unread when the mowing ended. */
    @Test fun lastEventsReachTheWatcherWhenTheMowingEnds() {
        val (pilot, _) = pilotWithRobot()
        val host = hostTakesOver()
        assertEquals(GatewayProtocol.ROLE_WATCHER, pilot.event(GatewayProtocol.ROLE_EVENT))
        repeat(7) { robot.announce(GatewayProtocol.MISSION_RETURN_EVENT, "1 $it 7 " + "A".repeat(13_000)) }
        robot.announce(GatewayProtocol.MISSION_ENDED_EVENT, "mowing over")
        admission.expectHost(false)
        host.close()
        repeat(20) { runCatching { pilot.send(GatewayProtocol.PING) } }
        assertEquals("mowing over", pilot.event(GatewayProtocol.MISSION_ENDED_EVENT))
        pilot.close()
    }
}
