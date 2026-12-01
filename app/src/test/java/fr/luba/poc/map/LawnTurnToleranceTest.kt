package fr.luba.poc.map

import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lawn friendly U-turns with the Yuka mini (19 cm cut, 12 cm spacing), on the outlines of two real zones (2026-12-01,
 * rounded to the centimetre). The open zone pivoted everywhere because the rolling order cost 1.27 times the zigzag
 * ([CoveragePlanner.LAWN_COST_TOLERANCE]); the narrow, ragged one refused every U at its staggered pass ends until
 * oblique U-turns were allowed with Lawn friendly.
 */
class LawnTurnToleranceTest {
    @After fun reset() = Geometry.useRobot(null)

    private fun plan(outline: DoubleArray, tolerance: Double = CoveragePlanner.LAWN_COST_TOLERANCE) = CoveragePlanner.plan(outline.toList().chunked(2) { Point(it[0], it[1]) }, emptyList(),
        0.12, 0.6, CoverageMode.LINES, false, borderPasses = 0, noGoPasses = 0, sweepOptions = SweepOptions(listOf(60)),
        continuous = true, turnStyle = TurnStyle.LAWN, cutWidthM = 0.19, lawnCostTolerance = tolerance)

    @Test fun `open zone gets rolling U-turns with a 19 cm cut`() {
        Geometry.useRobot("Yuka-MNTEST")
        val p = plan(BIG_SHED)
        assertTrue("${p.lawnCells} of ${p.lawnCandidateCells}", p.lawnCandidateCells > 0 && p.lawnCells == p.lawnCandidateCells)
    }

    /** Pass ends staggered along a ragged border: oblique U-turns, and the transits between pieces accepted. */
    @Test fun `narrow ragged zone gets rolling U-turns too`() {
        Geometry.useRobot("Yuka-MNTEST")
        val p = plan(BACK_YARD)
        assertTrue("${p.lawnCells} of ${p.lawnCandidateCells}", p.lawnCandidateCells > 0 && p.lawnCells == p.lawnCandidateCells)
    }

    internal companion object {
        val BIG_SHED = doubleArrayOf(
            -13.03, -2.98, -13.00, -2.33, -12.89, -2.17, -12.62, -2.02, -12.59, -2.01, -12.40, -1.94, -12.39,
            -1.94, -11.82, -1.76, -10.66, 0.21, -10.65, 0.22, -10.62, 0.27, -10.32, 0.50, -10.10, 0.52, -9.34,
            0.11, -9.31, 0.09, -8.36, -0.70, -7.13, -1.37, -7.02, -1.52, -7.02, -1.60, -7.08, -1.77, -7.52,
            -2.15, -8.03, -2.81, -8.02, -2.88, -8.05, -3.01, -8.16, -3.09, -8.39, -3.17, -8.93, -3.68, -10.14,
            -5.45, -10.18, -5.49, -10.56, -5.80, -10.61, -5.82, -10.99, -5.98, -10.99, -5.99, -11.37, -6.13,
            -11.50, -6.13, -12.91, -5.66, -12.96, -5.64, -13.44, -5.34, -13.54, -5.18, -13.56, -4.56, -13.55,
            -4.49, -13.03, -2.98)
        val BACK_YARD = doubleArrayOf(
            -22.03, -22.05, -22.01, -22.15, -22.09, -22.28, -22.23, -22.37, -22.46, -22.72, -22.56, -22.80,
            -23.14, -23.01, -23.33, -22.97, -23.48, -22.84, -23.75, -22.88, -24.07, -23.16, -24.14, -23.20,
            -24.58, -23.34, -24.66, -23.34, -24.93, -23.30, -24.98, -23.28, -25.56, -23.00, -25.60, -22.98,
            -26.04, -22.63, -26.10, -22.56, -26.45, -21.86, -26.47, -21.80, -26.52, -21.47, -26.88, -20.97,
            -27.74, -20.59, -27.83, -20.52, -28.19, -19.93, -28.21, -19.88, -28.34, -19.40, -28.41, -19.25,
            -28.40, -19.06, -28.00, -18.45, -27.96, -18.41, -27.37, -17.90, -27.33, -17.87, -27.09, -17.76,
            -27.09, -17.73, -26.22, -16.26, -26.23, -16.14, -26.05, -15.80, -25.84, -15.70, -25.26, -15.79,
            -24.95, -15.53, -24.89, -15.36, -24.83, -14.31, -24.76, -14.18, -24.62, -14.13, -24.60, -14.13,
            -24.57, -14.07, -24.61, -13.67, -24.59, -13.58, -24.33, -12.99, -24.26, -12.91, -24.03, -12.76,
            -23.37, -11.17, -23.36, -11.15, -22.91, -10.34, -22.88, -10.30, -22.67, -10.09, -22.60, -10.05,
            -22.11, -9.87, -22.25, -9.05, -22.22, -8.91, -21.83, -8.34, -21.78, -8.29, -21.23, -7.87, -21.12,
            -7.83, -20.69, -7.81, -19.67, -7.17, -19.32, -6.78, -19.26, -6.58, -19.21, -6.50, -18.87, -6.16,
            -18.76, -6.11, -18.26, -6.04, -18.10, -5.95, -18.02, -5.79, -18.06, -5.74, -18.09, -5.61, -18.03,
            -5.49, -17.67, -5.15, -17.61, -4.20, -17.52, -4.04, -17.14, -3.80, -16.92, -3.81, -16.03, -4.46,
            -16.00, -4.49, -15.78, -4.73, -15.74, -4.83, -15.61, -5.62, -15.63, -5.75, -16.62, -7.58, -16.64,
            -7.60, -18.04, -9.57, -18.71, -10.72, -18.71, -10.88, -18.60, -11.07, -18.35, -11.25, -17.50,
            -11.26, -17.35, -11.32, -17.08, -11.63, -16.93, -11.70, -16.64, -11.62, -16.50, -11.64, -16.06,
            -11.89, -16.03, -11.91, -15.65, -12.24, -15.58, -12.38, -15.63, -12.52, -15.65, -12.55, -16.14,
            -13.89, -16.16, -13.93, -17.32, -15.76, -18.28, -17.66, -18.32, -17.71, -19.51, -18.95, -20.16,
            -20.05, -20.22, -20.11, -20.77, -20.49, -21.25, -20.94, -22.03, -22.05)
    }
}
