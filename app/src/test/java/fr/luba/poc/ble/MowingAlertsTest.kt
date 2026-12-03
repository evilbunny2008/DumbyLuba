package fr.luba.poc.ble

import fr.luba.poc.mowing.MowPhase
import fr.luba.poc.mowing.MowUi
import fr.luba.poc.simulation.RobotRouteUi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phone notifications only while a mowing is attempted or under way (user, 2026-12-03). */
class MowingAlertsTest {
    @Test fun onlyAMowingCountsNotADriveARechargeOrAnIdleRobot() {
        assertFalse(RobotBle.mowingUnderWay(RobotUi()))
        // Drive, survey or recharge: a route without cutting.
        assertFalse(RobotBle.mowingUnderWay(RobotUi(robotRoute = RobotRouteUi(running = true))))
        assertTrue(RobotBle.mowingUnderWay(RobotUi(robotRoute = RobotRouteUi(running = true, cutProgress = 0.0))))
        assertTrue(RobotBle.mowingUnderWay(RobotUi(mowing = MowUi(phase = MowPhase.STARTING))))
    }
}
