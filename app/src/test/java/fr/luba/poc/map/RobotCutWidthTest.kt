package fr.luba.poc.map

import fr.luba.poc.protocol.ModelSupport
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** Cutting width and pass spacing follow the connected model (2026-12-01: 19 cm Yuka mini planned as a 40 cm LUBA). */
class RobotCutWidthTest {
    @After fun reset() = Geometry.useRobot(null)

    @Test fun `Yuka mini cuts 19 cm, LUBA 2 and unknown robots 40 cm`() {
        assertEquals(0.40, Geometry.CUT_WIDTH_M, 1e-9)
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        assertEquals(0.19, Geometry.CUT_WIDTH_M, 1e-9)
        assertEquals(0.095, CoveragePlanner.ZIGZAG_LOOP_INSET_M, 1e-9)
        Geometry.useRobot("Luba-VS1234")
        assertEquals(0.40, Geometry.CUT_WIDTH_M, 1e-9)
    }

    @Test fun `LUBA spacing too wide for a Yuka mini deck brought back to 12 cm, a chosen 10 cm kept`() {
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        val wide = MowingTaskForm(MowingTaskSettings(spacingM = 0.25f)).apply { fitRobot("Yuka-MNLKJ5Z6") }
        assertEquals(0.12f, wide.spacing, 1e-6f)
        assertEquals(0.19f, wide.cutWidth, 1e-6f)
        val chosen = MowingTaskForm(MowingTaskSettings(spacingM = 0.10f)).apply { fitRobot("Yuka-MNLKJ5Z6") }
        assertEquals(0.10f, chosen.spacing, 1e-6f)
        // LUBA: nothing forced.
        Geometry.useRobot("Luba-VS1234")
        val luba = MowingTaskForm(MowingTaskSettings(spacingM = 0.30f)).apply { fitRobot("Luba-VS1234") }
        assertEquals(0.30f, luba.spacing, 1e-6f)
        assertEquals(ModelSupport.LUBA_CUT_WIDTH_M.toFloat(), luba.cutWidth, 1e-6f)
    }
}
