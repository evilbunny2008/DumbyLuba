package fr.luba.poc.simulation

import fr.luba.poc.i18n.tr
import fr.luba.poc.map.Geometry
import fr.luba.poc.map.Point
import fr.luba.poc.protocol.Commands
import kotlin.math.*

/**
 * Continuous tracking of a sequence of prepared edges (same blade state), without STOP at the vertices.
 *
 * Curved borders are cut into hundreds of edges a few centimetres long: stopping, re-sending the blades and pivoting
 * at each one made actual mowing very slow, and an edge shorter than the arrival radius could be "reached" before the
 * blades were confirmed.
 * Here the robot follows the line: reference heading of the route ahead of it, corrected by the lateral offset
 * (convergence damped over [CONVERGE_M]), on the pose predicted at the moment the command takes effect. In curves the
 * reference is the tangent under the robot and the rotation of the curve is commanded directly (feed-forward,
 * [CURVE_TANGENT_DEGREES]). It only pivots in place at sharp corners (> [CORNER_DEGREES]), at the actual vertex, brakes
 * at constant deceleration before each stop and slows down in tight curves ([curveSpeed]) and just after them.
 * The route deviation, chassis envelope and other checks remain the caller's.
 */
class PathFollower(private val edges: List<SimEdge>, private val start: Int, private val end: Int, private val finalArrivalM: Double) {
    companion object {
        const val CORNER_DEGREES = 30.0
        /**
         * Multi-point turn ([rocking]) instead of a pivot in place (2026-12-06, user: the Mammotion app turns in about
         * five points; no more than 25° on the spot): short
         * arcs of radius [ROCK_RADIUS_M], alternately backwards and forwards (backwards first: over ground just driven),
         * each turning at most [STROKE_DEGREES], the rotation always the same way. Never a rotation without travel.
         */
        /** Under 25°: the stroke ends on the heading measured after it began, the command lag adds a few degrees. */
        /**
         * Turns without pivoting in place, used by the route tracking. 2026-12-06 15:08, back-and-forth strokes on the
         * gravel area: they overshot their 22° (70–90° per stroke, heading known about once a second) and swung round the
         * target for 30 s; switched off. 15:55, pivots on the sloping lawn (raised grassed gutter) skidded: 60 cm slides,
         * 174° against the steering, then a minute stuck turning on the spot. User: driving forward while turning
         * worked better than turning on the spot. Now [ROCK_FORWARD_ONLY].
         * 19:00–19:23, legs stalled from the start (robot error -2804, no rotation, no translation), pivots as well as
         * arcs: the robot itself was stuck, a power cycle fixed it with the arc still on. Kept on.
         */
        const val ROCKING_ENABLED = true
        /**
         * The turn is one continuous forward arc of radius [ROLL_RADIUS_M] at [ROLL_LINEAR] (≈ 30°/s, 180° in about 6 s):
         * both wheels keep rolling forward, nothing reverses, so no swinging back and forth. No room ahead: pivot.
         */
        const val ROCK_FORWARD_ONLY = true
        const val ROLL_RADIUS_M = 0.2
        const val ROLL_LINEAR = 100
        /** A forward-arc segment that ends on [STROKE_COMMANDS] without turning counts this many strokes: stuck ≈ 20 s, then pivot. */
        const val ROLL_STALL_STROKES = 6
        const val STROKE_DEGREES = 22.0
        const val ROCK_RADIUS_M = 0.35
        /** A stroke also ends after this much travel (the robot turning less than expected). */
        const val STROKE_M = 0.25
        /**
         * …or after this many commands (≈ 5 s at 5 Hz): a robot stuck mid-stroke still uses up [MAX_STROKES], then pivots and
         * meets the usual blockage checks (relaxed during strokes, [rockingNow]).
         */
        const val STROKE_COMMANDS = 25
        /** Turn finished within this angle of the line; the steering takes the rest. */
        const val ROCK_EXIT_DEGREES = 10.0
        /** Strokes before falling back to a pivot in place (rotation refused or slipping): 180° takes about 9. */
        const val MAX_STROKES = 24
        /** Speed of the strokes, raw units. */
        const val ROCK_LINEAR = 60
        /**
         * Off the line by more than [PIVOT_ENTER_DEGREES] away from a corner (start of a leg, mid-pass), with [rocking]: the
         * robot steers back along an arc, even past where it meant to start, and turns by strokes only beyond this.
         */
        const val ROCK_MIDPASS_DEGREES = 60.0
        const val ARRIVAL_M = 0.15
        /**
         * Last edge within [NEAR_END_ACCEPT_M] of its end point: after this many turns there (each change of turning
         * direction counts, the first included), the robot has arrived. 2026-12-07 18:16, Yuka mini, move to the start of an outline at full turn speed (450): 0.2 m from the
         * point it pivoted back and forth (heading 45–120°) for a minute until the user stopped it; every turn overshot
         * by about 30° with the heading measured once a second, and the bearing of a point that close moved with each
         * pivot slide.
         */
        const val NEAR_END_MAX_TURNS = 3
        /**
         * Pivot hunting anywhere on the route: each reversal of a pivot halves its speed and widens its end by
         * [PIVOT_WIDEN_DEGREES]; after [PIVOT_MAX_REVERSALS] the robot drives forward while steering for
         * [PIVOT_HOLD_M] before it may pivot again. 2026-12-11 00:2x, user: the mower pivoted back and forth on the same
         * spot for about 20 s; logs: 35 s on the sloping lawn by the raised gutter, heading swinging 60–200° (60–90° past
         * the target each way, heading reported once a second, pivot ended within [PIVOT_EXIT_DEGREES]). User, 12-06:
         * there, driving forward while turning worked better than turning on the spot.
         */
        const val PIVOT_MAX_REVERSALS = 3
        const val PIVOT_WIDEN_DEGREES = 8.0
        const val PIVOT_HOLD_M = 0.3
        const val NEAR_END_ACCEPT_M = 0.4
        const val PIVOT_ENTER_DEGREES = 25.0
        const val PIVOT_EXIT_DEGREES = 6.0
        /** Survey of 2026-10-10: below ≈ 25 units the LUBA 2 pivot stalls or turns at 1–3 °/s. */
        const val MIN_PIVOT = 35
        const val MIN_LINEAR = 20
        /** Target pivot speed per degree of error (s⁻¹), applied to the predicted heading. */
        const val PIVOT_GAIN = 1.5
        /** Heading correction while moving forward in a curve (s⁻¹), with the curve's feed-forward. */
        const val STEER_GAIN = 1.5
        /**
         * Heading correction while moving forward on a straight line (s⁻¹), at most [STRAIGHT_MAX_RATE]. 1.5 s⁻¹ (the curve
         * gain) with the heading reported about once a second weaved: 2026-12-07 09:10 on area A, heading swinging
         * 112°–167° on a straight pass, turn reversing every 1.5–2 s, 44 % of the driving above 20°/s. User:
         * corrections back to the line too aggressive, worse on slopes (weaving).
         */
        const val STRAIGHT_STEER_GAIN = 0.9
        /** Turn rate bound on a straight line (°/s): a drift is taken back gently, the slope trim does the rest. */
        const val STRAIGHT_MAX_RATE = 15.0
        /** Convergence distance towards the line: target heading = reference − atan(offset / [CONVERGE_M]). */
        const val CONVERGE_M = 0.8
        /** Above 0.4 m/s, convergence over [CONVERGE_S] seconds of travel: constant damping. */
        const val CONVERGE_S = 2.0
        /** Straight line ([STRAIGHT_STEER_GAIN]): convergence over this distance, or these seconds of travel. */
        const val STRAIGHT_CONVERGE_M = 1.0
        const val STRAIGHT_CONVERGE_S = 2.5
        /**
         * The gentle steering of a straight line applies while the route turns less than this over [CURVE_WINDOW_M]
         * ahead and the robot is within [STRAIGHT_ALIGNED_DEGREES] of it: a bend, a start off the line or the way out of
         * a turn keep the full correction.
         */
        const val STRAIGHT_BEND_DEGREES = 5.0
        const val STRAIGHT_ALIGNED_DEGREES = 20.0
        /** …and while the next corner or the end of the range is further than this, and the last bend this far behind. */
        const val STRAIGHT_CORNER_M = 0.5
        /**
         * Slope trim on a straight line: the convergence angle is summed over the distance driven, one metre counting
         * 1 / [SLOPE_TRIM_M], so a steady sideways slip (cross slope) is met by holding the heading a few degrees uphill
         * instead of sitting off the line or swerving back to it. At most [SLOPE_TRIM_MAX_DEGREES]; dropped after a turn.
         */
        const val SLOPE_TRIM_M = 4.0
        /**
         * Trim and remembered slope together ([slope]). 12° until 1.44.10: 2026-12-10, user: turn uphill more on steeper
         * slopes; the mower kept going into the fence on the slope by the footpath.
         */
        const val SLOPE_TRIM_MAX_DEGREES = 25.0
        /**
         * Slip of the current line measured from the driving itself: change of the lateral offset per metre, less the
         * part the heading explains. Blended with the remembered slip ([slope]) as if that had been measured over
         * [SLOPE_PRIOR_M] (nothing remembered: zero over [SLOPE_FIRST_M]), so it takes over within a metre or so.
         */
        const val SLOPE_PRIOR_M = 1.5
        const val SLOPE_FIRST_M = 0.5
        /**
         * Slip measured only once settled on the line: past its first [SLOPE_SETTLE_M] and with the heading changing by
         * less than [SLOPE_STEADY_DEGREES] between two commands (just after a pivot, the reported heading lags the turn
         * and the offset it explains is read as slip: a route to a zone start stopped against its border in the bench).
         */
        const val SLOPE_SETTLE_M = 0.3
        /**
         * The line's own slip only beyond this share of the distance (≈ 2.3°): position and heading reported with
         * different delays read a few per cent of slip on flat ground (a bench route along an outline turned onto it);
         * gentle slopes are the trim's ([SLOPE_TRIM_M]), steep ones get the measured slip less this.
         */
        const val SLOPE_DEAD_BAND = 0.04
        const val SLOPE_STEADY_DEGREES = 3.0
        /**
         * Expected slip ([slipSensor], [slope]) dropped for the rest of the line once the robot sits this far off it on the
         * side that expectation steers towards: it is holding the robot downhill, not against the slope. 2026-12-12, by
         * the fence along the footpath: three passes in two minutes yawed 15° towards the fence with no "against its
         * steering" report (the follower meant it) until the chassis left the area. Off for the rest of the leg after
         * [SLOPE_CONTRADICT_LINES] lines in a row dropped it (a line of [SLOPE_HELD_LINE_M] that kept it resets the count).
         * Until 1.49.48, after any 2 such lines: along the front fence one 34-minute leg lost a right 4 % expectation
         * after its 7th line and the passes drifted. 1.49.48 dropped it per line only: 2026-12-19, on flat passes where it
         * was wrong every time (21 lines), each line started by steering for a slip that was not there and the robot
         * weaved (heading error 23° RMS on the straights, against 6° once 1.49.47 had switched it off).
         */
        const val SLOPE_CONTRADICT_M = 0.08
        const val SLOPE_CONTRADICT_LINES = 2
        const val SLOPE_HELD_LINE_M = 1.0
        /**
         * …and only after the robot has driven this far while moving further off on that side. 2026-12-15, user: the
         * mower kept misjudging the slope near the fence out front, ran into the small gate and lifted its front wheels.
         * Sitting 8 cm uphill of the line was enough: after each U-turn onto a fence pass the robot arrives uphill of its
         * line and converges to it, so the expectation was dropped on 21 lines of one leg and for the rest of the leg,
         * the trim seed with it, and the passes along the fence ran with almost no uphill trim.
         */
        const val SLOPE_CONTRADICT_AWAY_M = 0.05
        /**
         * Lines of at least this length (settled part) leave the trim they ended with in [slope] ([SlopeMemory.trim]),
         * and the next line there starts from it.
         */
        const val TRIM_LEARN_M = 1.0
        /**
         * Slower on slopes ([slopeSpeedLimit]): the heading arrives about once a second, so at full speed the robot drives
         * about 0.6 m before it sees its own heading, and on a slope that is when it is pushed off its line. 2026-12-19,
         * user: mow the sloping section by the front fence slower. Slowed to [SLOPE_SLOW_MPS] where the ground under the
         * robot slopes at least [SLOPE_SLOW_DEGREES] (gateway phone levelled on its flat-ground reference), where the slip
         * expected or remembered there reaches [SLOPE_SLOW_RATIO], or where the current line holds [SLOPE_SLOW_TRIM_DEGREES]
         * of uphill trim; kept for [SLOPE_SLOW_HOLD_M] after the last such reading, so the speed does not hunt.
         */
        const val SLOPE_SLOW_MPS = 0.25
        const val SLOPE_SLOW_DEGREES = 6.0
        const val SLOPE_SLOW_RATIO = 0.03
        const val SLOPE_SLOW_TRIM_DEGREES = 6.0
        const val SLOPE_SLOW_HOLD_M = 1.5
        /** Reference heading: direction of the route over this distance ahead of the robot (curved borders). */
        const val PREVIEW_M = 0.25
        /** Pivot along the line only if the lateral offset requires more than this angle. */
        const val PIVOT_LATERAL_DEGREES = 45.0
        /** Target deceleration before a stop (m/s²) and stop margin before the vertex. */
        const val DECELERATION = 0.25
        /**
         * Braking ahead of rolling turns and bends ([curveBrake]); sharp pivot corners keep [DECELERATION] (the vertex is
         * reached precisely at the plateau speed). 2026-12-11, user: the mower should slow progressively as it nears a
         * turn; logs of that mowing (rolling U-turns): 0.35–0.45 m/s until 3 s before each turn, then 0.16 and 0.12 m/s
         * in the last two seconds. At 0.12 braking from full speed starts about a metre (3 s) before the turn.
         */
        const val CURVE_DECELERATION = 0.12
        const val STOP_MARGIN_M = 0.08
        const val RANGE_END_DECELERATION = 0.15
        /** Window for measuring the curvature ahead of the robot (speed in curves, [curveSpeed]). */
        const val CURVE_WINDOW_M = 0.5
        /**
         * Braking ahead of a curve ([curveBrake]): the speed of each bend within braking distance ([curveSpeed] over
         * [CURVE_WINDOW_M] from it, as when the robot gets there) is reached this far before it, at [DECELERATION].
         * 2026-12-10, user: the mower kept overshooting where it needed to turn, then stopped too late and reversed;
         * slow it down towards the turn instead. Logs: 5 of the 6 corridor exits of a mowing came off a pass at
         * 0.48 m/s into a rolling U-turn driven at ≈ 0.15 m/s, the limit only seen within [CURVE_WINDOW_M] of the arc
         * (0.42 m of braking needed, with ≈ 1 s of position and heading delay on top).
         */
        const val CURVE_BRAKE_MARGIN_M = 0.2
        /**
         * Curve tracking (turn tracking plan, step C, docs/TRACKING_TURNS_AND_BORDER_CONTACTS.md): above this cumulative
         * turn over [CURVE_WINDOW_M] ahead, the reference heading is the tangent of the route at the foot of the
         * perpendicular instead of the [PREVIEW_M] chord (which led the tangent by ≈ 20° on a 0.35 m arc and settled the
         * robot inside the arc, then overshot at the exit), and the rotation the curve needs is commanded directly
         * (feed-forward, [CURVE_LOCAL_M]). Straight stretches keep the chord, unchanged.
         */
        const val CURVE_TANGENT_DEGREES = 3.0
        /**
         * Arc vertex: one of its edges shorter than this (rolling U-turns 2.4 cm, outer lap 4 cm, painted borders 7 cm,
         * transit links 14 cm). The chamfered corners of the map sync outlines (16.5 cm edges) keep the chord: driven as
         * curves they swung the chassis out of the recording corridor (MapSyncBenchTest); at 10 cm the transit links of
         * the bench lost the curve tracking (6 missions out of 175 beyond 30 cm at 100 % instead of 3).
         */
        const val CURVE_ARC_EDGE_M = 0.15
        /**
         * Share of the rotation limit given to the curve itself ([curveSpeed]): the speed in a curve is the one at which
         * the feed-forward rotation stays under this share. Before the feed-forward, 0.6 × half of the limit (30 %) was
         * kept for a proportional correction that had to carry the whole curve: 0.07 m/s on the rolling U-turns of
         * 2026-10-28. Bench sweep 0.4 / 0.5 / 0.6: see docs/TRACKING_EXECUTION.md.
         */
        const val CURVE_FF_SHARE = 0.6
        /**
         * Rotation (°/s) of a curve at most, whatever the speed setting: a delay off by 0.2 s turns the robot by this rate
         * × 0.2 s too early or too late at the entry and exit of a curve, a gain off by 20 % misses 20 % of it. Bench of
         * 2026-10-28 at 100 % (robot 0.8 s and 0.09 °/s·u against 0.6 s and 0.108 believed), first version of the curve
         * tracking: 32 °/s, 6 missions out of 175 beyond 30 cm and 28 cm at the exit of a painted curve of 2026-10-10;
         * 25 °/s, 6; 22 °/s, 1. The 63 % setting gives 23 °/s with the measured gain (0.11 °/s·u).
         */
        const val CURVE_MAX_RATE = 22.0
        /** Steering bound in a curve (share of the rotation limit): feed-forward plus the proportional correction. */
        const val CURVE_STEER_LIMIT = 0.8
        /** Feed-forward curvature: signed turn of the route within this distance on each side of the foot. */
        const val CURVE_LOCAL_M = 0.1
        /**
         * Feed-forward lead: rotation response of the LUBA 2 after the command delay (first-order, ≈ 0.25 s: surveys of
         * 2026-10-10, [DeadReckoning] predicts the delay but not this lag).
         */
        const val CURVE_LEAD_S = 0.25
        /** Length around a vertex over which its turn is spread in the tangent reference (short edges: half of each). */
        const val CURVE_BLEND_M = 0.1
        /**
         * In a curve (turn over [CURVE_TANGENT_DEGREES] ahead) and within [CURVE_PIVOT_LATERAL_M] of the line, in-place
         * pivot only beyond this heading error: the arc is followed, not cut into pivots (bench of 2026-10-28: 3 to 6
         * pivots per rolling U).
         */
        const val CURVE_PIVOT_DEGREES = 40.0
        const val CURVE_PIVOT_LATERAL_M = 0.15
        /** Exit of a curve: speed of the curve kept over this distance after its last curved vertex, then raised to the
         * set speed over [CURVE_EXIT_RAMP_M]. */
        const val CURVE_EXIT_HOLD_M = 0.3
        const val CURVE_EXIT_RAMP_M = 0.5
        /**
         * Rotation assumed in curves as long as the robot's rotation gain is not calibrated
         * ([DeadReckoning.rotationCalibrated]): execution bench of 2026-10-10, robot turning 25 % less than expected,
         * curve exit beyond 30 cm on the first borders at 100 %.
         */
        const val UNCALIBRATED_TURN_SHARE = 0.7
        /** Vertex of a sharp corner reached at this remainder along the edge (predicted pose). */
        const val CORNER_REACH_M = 0.04
        /**
         * Plateau at the minimum approach speed just before the vertex of a sharp corner: braking aims for this speed
         * [CORNER_PLATEAU_M] before [CORNER_REACH_M], instead of stopping [STOP_MARGIN_M] before the vertex followed by
         * a slow approach (≈ 1 s lost at each corner, twice per U-turn).
         * The plateau keeps the overshoot below the test thresholds when the actual delay reaches 1 s.
         */
        const val CORNER_PLATEAU_M = 0.02
        /** Anticipation time of the target passed to the caller (envelope and obstacle checks). */
        const val LOOKAHEAD_S = 1.2
        /** Maximum lag of the measured position behind the predicted pose, in route metres (≈ 1.6 s at 0.5 m/s). */
        const val LAG_M = 1.0
        /**
         * Governor on the measured deviation: beyond [GOVERNOR_START_M], forward speed reduced linearly down to half
         * the set speed at [GOVERNOR_FULL_M] (safety stop at 30 cm). Execution bench of 2026-10-10: at 100 %, robots
         * with misestimated delay or rotation gain, curve exits beyond 30 cm. Not slower: the heading must stay
         * measurable while driving.
         */
        const val GOVERNOR_START_M = 0.12

        /**
         * Off the line by more than this, a correction towards it may use the whole rotation, not half (straight and
         * gentle lines). 2026-12-08, a zone outline along a paver edge: the mower kept curving outwards for 15 s with
         * the half bound (-50 of 100) held, 28 cm off its line and a wheel on the lawn; a caster that grabbed played a part.
         */
        const val DRIFT_FULL_STEER_M = 0.12
        const val GOVERNOR_FULL_M = 0.25
        /**
         * Pivot on a slope ([slide]): the vertex of a sharp corner is targeted earlier (or later) by the share of the
         * slide expected during the following pivot along the edge, by at most [MAX_SLIDE_SHIFT_M]. Pivot duration
         * estimated at maximum rotation, plus [PIVOT_SETTLE_S] (acceleration, slowed end of pivot).
         */
        const val MAX_SLIDE_SHIFT_M = 0.15
        const val PIVOT_SETTLE_S = 0.8

        /** Route forward speed: 100 % = 500 units (≈ 0.48 m/s measured), 30 % = 150. */
        fun linearFor(speedPercent: Int): Int = speedPercent.coerceIn(10, 100) * 5
        /** Maximum rotation: 210 units at 10 % up to 450 (protocol bound, ≈ 50 °/s) at 100 %. */
        fun angularLimit(speedPercent: Int): Int =
            (183 + speedPercent.coerceIn(10, 100) * 267 / 100).coerceAtMost(Commands.MAX_ANGULAR_SPEED)
        fun headingOf(edge: SimEdge) = Math.toDegrees(atan2(edge.b.y - edge.a.y, edge.b.x - edge.a.x))
        /** Progress of [p] along [e]: 0 at [SimEdge.a], 1 at [SimEdge.b]. */
        fun progressOf(p: Point, e: SimEdge): Double {
            val dx = e.b.x - e.a.x; val dy = e.b.y - e.a.y
            val l2 = dx * dx + dy * dy
            return if (l2 < 1e-12) 1.0 else ((p.x - e.a.x) * dx + (p.y - e.a.y) * dy) / l2
        }
        fun turnDegrees(a: SimEdge, b: SimEdge) = abs(((headingOf(b) - headingOf(a) + 540) % 360) - 180)

        /**
         * Speed (m/s) at which a curve of [curvature] (°/m) is driven with the rotation share [CURVE_FF_SHARE] of
         * [angular] (raw units, [degreesPerUnit]); [UNCALIBRATED_TURN_SHARE] of it while the rotation gain is not
         * calibrated. Shared by the tracking and the duration model of the Turn Optimizer
         * ([fr.luba.poc.map.TurnOptimizer.drive]), so that a manoeuvre is planned at the speed it is driven.
         */
        fun curveSpeed(curvature: Double, angular: Int, degreesPerUnit: Double, rotationCalibrated: Boolean = true): Double =
            if (curvature <= 1e-6) Double.POSITIVE_INFINITY
            else min(angular * degreesPerUnit * CURVE_FF_SHARE, CURVE_MAX_RATE) * (if (rotationCalibrated) 1.0 else UNCALIBRATED_TURN_SHARE) / curvature

        /**
         * Speed limit (m/s) [behind] metres after the last curved vertex of a curve driven at [hold]: [hold] over
         * [CURVE_EXIT_HOLD_M], then up to [setSpeed] over [CURVE_EXIT_RAMP_M]; no limit beyond. Shared by the tracking
         * and [fr.luba.poc.map.TurnOptimizer.drive].
         */
        fun exitLimit(behind: Double, hold: Double, setSpeed: Double): Double = when {
            hold >= setSpeed || behind >= CURVE_EXIT_HOLD_M + CURVE_EXIT_RAMP_M -> Double.POSITIVE_INFINITY
            behind <= CURVE_EXIT_HOLD_M -> hold
            else -> hold + (setSpeed - hold) * (behind - CURVE_EXIT_HOLD_M) / CURVE_EXIT_RAMP_M
        }

        /**
         * Tight rounded turn: successive vertices turning the same way whose sum exceeds [CORNER_DEGREES] over at most
         * this route length. Execution bench of 2026-10-10: rounded no-go corners (≈ 55° over 7 cm), impossible to
         * follow while driving even at minimum speed (turning radius ≥ 0.3 m); the robot crawled at 5 cm/s and
         * deviated up to 30 cm.
         */
        const val ROUNDED_CORNER_M = 0.15

        /**
         * Stop vertices of the range [start, end): sharp corner (> [CORNER_DEGREES]) or tight rounded turn
         * ([ROUNDED_CORNER_M]): as soon as the sum exceeds [CORNER_DEGREES], a stop at the vertex where it reaches half
         * of that sum; the pivot aims at the rest of the route and the robot cuts the rounding by 1 to 2 cm at most.
         * Index i: vertex at the end of edge i.
         */
        fun stopVertices(edges: List<SimEdge>, start: Int, end: Int): BooleanArray {
            val stops = BooleanArray(edges.size)
            fun signed(i: Int) = ((headingOf(edges[i + 1]) - headingOf(edges[i]) + 540) % 360) - 180
            var i = start
            while (i < end - 1) {
                val t = signed(i)
                if (abs(t) > CORNER_DEGREES) { stops[i] = true; i++; continue }
                if (abs(t) < 0.5) { i++; continue }
                var sum = t; var j = i; var length = 0.0
                while (abs(sum) <= CORNER_DEGREES && j + 1 < end - 1) {
                    length += edges[j + 1].meters
                    val u = signed(j + 1)
                    if (length > ROUNDED_CORNER_M || u * t <= 0 || abs(u) > CORNER_DEGREES) break
                    sum += u; j++
                }
                if (abs(sum) <= CORNER_DEGREES) { i++; continue }
                var k = i; var acc = signed(i)
                while (k < j && abs(acc) < abs(sum) / 2) { k++; acc += signed(k) }
                stops[k] = true
                i = j + 1
            }
            return stops
        }
    }

    data class Command(val linear: Int, val angular: Int, val done: Boolean, val target: Point, val stopDistanceM: Double)

    init {
        require(start in 0 until end && end <= edges.size) { tr("Invalid edge range", "Plage d'arêtes invalide") }
        require(finalArrivalM.isFinite() && finalArrivalM in 0.01..ARRIVAL_M)
    }

    /** Followed edge: used for display, the deviation check and the resume after recharge. */
    var index = start
        private set
    private var turning = false
    /** Direction of the last pivot command (±1, 0: none) and its reversals in this turn ([PIVOT_MAX_REVERSALS]). */
    private var pivotSign = 0
    private var pivotReversals = 0
    /** Gave up pivoting here: no pivot until the robot has driven [PIVOT_HOLD_M] from this point. */
    private var pivotHold: Point? = null
    /** Turns near the end point ([NEAR_END_MAX_TURNS]) and the direction of the last one (+1 left, -1 right). */
    private var nearEndTurns = 0
    private var nearEndSign = 0
    /** Slope trim (°) of the straight line being followed ([SLOPE_TRIM_M]), its heading, and the last position summed. */
    private var slopeTrim = 0.0
    /** Slip remembered by place ([SlopeMemory]): each straight line starts from it; shared by the legs of a gateway. */
    var slope: SlopeMemory? = null

    /** Sideways slip expected from a live sensor ([TiltSlip]: tilt of the gateway phone), fitted to what each line measures. */
    interface SlipSensor {
        /** Expected slip to the left (share of the distance driven), or null: no reading or not enough evidence. */
        fun expected(): Double?
        fun observe(measured: Double, metres: Double)
        fun commit()
        /** Slope of the ground under the robot (°, any direction), or null: no levelled reading ([SLOPE_SLOW_DEGREES]). */
        fun slopeDegrees(): Double? = null
        /**
         * Expectation wrong on [SLOPE_CONTRADICT_LINES] lines in a row: off for the next legs too, not only this one
         * ([TiltSlip.OFF_MS]). Each recovery starts a new leg, which otherwise drove 2 wrong lines again (2026-12-19).
         */
        fun switchOff() {}
        fun switchedOff(): Boolean = false
    }
    /** Preferred over [slope] where it gives an expectation. */
    var slipSensor: SlipSensor? = null
    private var trimHeading: Double? = null
    /** Slip measured on the current line (sum of sideways movement not explained by the heading, m) over [lineMetres]. */
    private var lineSlip = 0.0
    private var lineMetres = 0.0
    private var lastLateral = 0.0
    /** Trim of the last command on the current line (°). */
    private var lastTrim = 0.0
    private var lastExpected: Double? = null
    private var lastSource = "none"
    private var lastOwn = 0.0
    private var lastEstimate = 0.0
    /** Trim the current line started from ([SlopeMemory.trim], °), and the settled samples it will leave its trim on. */
    private var trimSeed = 0.0
    private val trimSamples = ArrayList<DoubleArray>()

    /**
     * Slope state of the current straight line, for the gateway's failure report: expected slip (share of the distance,
     * positive to the left) and where it came from (phone tilt, remembered place, none), whether it was dropped, the
     * line's own measurement, the estimate used and the resulting uphill trim (°, positive turns right).
     */
    fun slopeDiagnostics(): Map<String, Any?> = mapOf("slopeSource" to lastSource, "slopeExpected" to lastExpected,
        "slopeDropped" to expectationDropped, "slopeDroppedLines" to droppedExpectations, "slopeOff" to expectationOff, "slopeOwn" to lastOwn,
        "slopeEstimate" to lastEstimate, "slopeTrimDeg" to lastTrim, "slopeIntegralDeg" to slopeTrim, "slopeTrimSeedDeg" to trimSeed,
        "slopeSlow" to (slowAt != null), "slopeDeg" to lastSlopeDegrees)

    /** Last position where the slope called for [SLOPE_SLOW_MPS], and the last ground slope read (°). */
    private var slowAt: Point? = null
    private var lastSlopeDegrees: Double? = null

    /**
     * [linear] capped to [SLOPE_SLOW_MPS] on sloping ground (see [SLOPE_SLOW_MPS]); unchanged elsewhere and without any
     * slope source (pilot tracking, ESP32 parity: neither [slipSensor] nor [slope] set).
     */
    fun slopeSpeedLimit(position: Point, linear: Int, metersPerUnit: Double): Int {
        if (slipSensor == null && slope == null) return linear
        val degrees = slipSensor?.slopeDegrees()
        lastSlopeDegrees = degrees
        val sensed = slipSensor?.expected()?.let(::abs) ?: 0.0
        val remembered = slope?.slip(position)?.let { hypot(it.x, it.y) } ?: 0.0
        if ((degrees ?: 0.0) >= SLOPE_SLOW_DEGREES || max(sensed, remembered) >= SLOPE_SLOW_RATIO || abs(lastTrim) >= SLOPE_SLOW_TRIM_DEGREES)
            slowAt = position
        val at = slowAt ?: return linear
        if (position.distance(at) > SLOPE_SLOW_HOLD_M) { slowAt = null; return linear }
        return min(linear, max(MIN_LINEAR, (SLOPE_SLOW_MPS / metersPerUnit).roundToInt()))
    }

    /** The expected slip was contradicted on the current line ([SLOPE_CONTRADICT_M]). */
    private var expectationDropped = false
    /** Metres driven on the current line moving further off on the side the expectation (the seed) steers towards. */
    private var contraryM = 0.0
    private var seedContraryM = 0.0
    /** Lines whose expected slip was contradicted, for the diagnostics. */
    var droppedExpectations = 0
        private set
    /** Lines in a row that dropped it ([SLOPE_CONTRADICT_LINES]), and whether the current line had one at all. */
    private var droppedInARow = 0
    private var lineHadExpectation = false
    private val expectationOff get() = droppedInARow >= SLOPE_CONTRADICT_LINES || slipSensor?.switchedOff() == true
    /** Distance driven along the current line and the heading of the last command. */
    private var lineDriven = 0.0
    private var lastHeading = Double.NaN
    private var trimFrom: Point? = null
    /** In-place pivot or multi-point turn commanded by the last command ([PivotSlide]: slide tolerated during and after). */
    val pivoting: Boolean get() = turning

    /** Turns by strokes instead of pivots in place ([STROKE_DEGREES]): mowing legs. */
    var rocking = false
    private var rockDirection = -1
    private var strokeHeading: Double? = null
    private var strokeFrom: Point? = null
    private var strokes = 0
    private var strokeCommands = 0
    /** Multi-point turn in progress: the robot moves back and forth on purpose (no blockage, no pivot stall). */
    val rockingNow: Boolean get() = turning && rocking && strokes < MAX_STROKES

    /**
     * Robot standing still: faces the first edge in place (within [PIVOT_EXIT_DEGREES]) before moving forward, instead of
     * an arc whenever the misalignment stays under [PIVOT_ENTER_DEGREES]. For a straight line that ends on a safety limit
     * (join onto an outline of the map sync), where the arc swings the chassis off the line towards that limit.
     */
    fun alignFirst() { turning = true }

    /** Expected slide during a pivot at a point (m/s, [SlideField.velocity]); null: none. */
    var slide: ((Point) -> Point?)? = null

    /**
     * Expected slide (m) along edge [i] during the pivot at its vertex, sharp corner only (not at the end of the
     * range): positive, the robot will slide forward and stops that much earlier.
     */
    private fun slideAlong(i: Int, degreesPerUnit: Double, angular: Int): Double {
        val field = slide ?: return 0.0
        if (i + 1 >= end || !stops[i]) return 0.0
        val v = field(edges[i].b) ?: return 0.0
        val rate = max(angular * degreesPerUnit, 5.0)
        val seconds = (turnDegrees(edges[i], edges[i + 1]) / rate + PIVOT_SETTLE_S).coerceIn(0.5, 6.0)
        return (alongAxis(v, headingOf(edges[i])) * seconds).coerceIn(-MAX_SLIDE_SHIFT_M, MAX_SLIDE_SHIFT_M)
    }

    private val stops = stopVertices(edges, start, end)

    /** The vertex at the end of edge i requires a stop: end of range, sharp corner or tight rounded turn. */
    private fun corner(i: Int) = i + 1 >= end || stops[i]

    private fun progress(p: Point, e: SimEdge) = progressOf(p, e)

    /**
     * Route deviation of the **measured** position: current edge and edges already left over at most [LAG_M]. The
     * followed edge advances on the predicted pose (up to ≈ 1.6 s ahead of the position published at 1 Hz): survey
     * of 2026-10-10, the tracking had skipped two short edges and the deviation, measured only on the current and
     * previous edges, was wrongly 45 cm.
     */
    fun deviation(p: Point): Double {
        var best = Geometry.distance(p, edges[index].a, edges[index].b)
        var i = index - 1
        var behind = 0.0
        while (i >= start && behind < LAG_M) {
            best = min(best, Geometry.distance(p, edges[i].a, edges[i].b))
            behind += edges[i].meters; i--
        }
        return best
    }

    /**
     * Escape out of an obstacle reserve in progress for the **measured** position [measured]: followed escape edge, or
     * previous escape edge that the measured position has not passed yet. The followed edge advances on the predicted
     * pose, up to ≈ 1.6 s ahead of the published position: on a 30 cm escape, the measured position was still inside
     * the reserve while the tracking already checked the next edge with the full reserve.
     */
    fun escaping(measured: Point): Boolean =
        edges[index].escape || (index > start && edges[index - 1].escape && progress(measured, edges[index - 1]) < 1.0)

    /** Distance left to travel along edge [edge] from [p] (negative if passed). */
    fun remainingAlong(p: Point, edge: Int = index): Double = (1.0 - progress(p, edges[edge])) * edges[edge].meters

    /**
     * [position] and [heading]: predicted pose ([DeadReckoning]); [degreesPerUnit] and [metersPerUnit] convert the
     * target speeds into raw units.
     */
    fun command(position: Point, heading: Double, linear: Int, angular: Int,
                degreesPerUnit: Double = DeadReckoning.DEFAULT_DEGREES_PER_UNIT,
                metersPerUnit: Double = DeadReckoning.DEFAULT_METERS_PER_UNIT,
                /** Minimum forward speed when approaching a stop; [MIN_LINEAR] by default. */
                minLinear: Int = MIN_LINEAR,
                /** Deviation of the measured position from the route ([deviation]): speed reduced if it grows. */
                deviationM: Double = 0.0,
                /** Rotation gain calibrated on this robot; otherwise a more careful speed in curves. */
                rotationCalibrated: Boolean = true): Command {
        require(position.x.isFinite() && position.y.isFinite() && heading.isFinite())
        require(linear in 1..Commands.MAX_LINEAR_SPEED && angular in 1..Commands.MAX_ANGULAR_SPEED)
        require(degreesPerUnit > 0 && metersPerUnit > 0)
        val speed = linear * metersPerUnit
        val lookahead = max(0.4, speed * LOOKAHEAD_S)
        var overshoot = false
        while (true) {
            val edge = edges[index]
            val last = index == end - 1
            val passed = progress(position, edge) >= 1.0
            // Sharp corner: pivot at the vertex, measured along the edge. With a 15 cm radius, the
            // robot pivoted before the corner and the next stripe started offset by as much.
            // End of range: point reached along the edge axis (at most [finalArrivalM] sideways),
            // otherwise the point is aimed at directly. Stopping [finalArrivalM] before the point offset
            // the start of the next range by as much.
            val atEnd = remainingAlong(position) <= CORNER_REACH_M + slideAlong(index, degreesPerUnit, angular)
            val reached = if (last) position.distance(edge.b) <= min(finalArrivalM, CORNER_REACH_M) ||
                    (atEnd && (abs(lateral(position, edge)) <= finalArrivalM || position.distance(edge.b) <= finalArrivalM))
                else if (corner(index)) atEnd
                else passed || position.distance(edge.b) <= ARRIVAL_M
            if (!reached) { overshoot = last && atEnd; break }
            if (last) { endTurn(); return Command(0, 0, true, edge.b, 0.0) }
            index++
        }
        val edge = edges[index]
        val t = progress(position, edge).coerceIn(0.0, 1.0)
        val foot = Point(edge.a.x + (edge.b.x - edge.a.x) * t, edge.a.y + (edge.b.y - edge.a.y) * t)
        // Walk along the route ahead of the foot of the perpendicular, up to the next sharp corner:
        // anticipated target (caller checks), reference heading and stop distance.
        val horizon = max(max(lookahead, PREVIEW_M), speed * speed / (2 * min(DECELERATION, CURVE_DECELERATION)) + 0.3)
        var from = foot
        var i = index
        var target: Point? = null
        var preview: Point? = null
        var travelled = 0.0
        // Cumulative turn over [CURVE_WINDOW_M] ahead of the robot (curved borders, angles < [CORNER_DEGREES]).
        var curveDegrees = 0.0
        // Same, vertices of arcs only (an edge shorter than [CURVE_ARC_EDGE_M] on one side): curve tracking.
        var arcDegrees = 0.0
        while (true) {
            if (i > index && travelled < CURVE_WINDOW_M) {
                curveDegrees += turnDegrees(edges[i - 1], edges[i])
                if (arcVertex(i - 1)) arcDegrees += turnDegrees(edges[i - 1], edges[i])
            }
            val to = edges[i].b
            val length = from.distance(to)
            fun along(d: Double) = if (length < 1e-9) to else Point(from.x + (to.x - from.x) * d / length, from.y + (to.y - from.y) * d / length)
            if (target == null && travelled + length >= lookahead) target = along(lookahead - travelled)
            if (preview == null && travelled + length >= PREVIEW_M) preview = along(PREVIEW_M - travelled)
            travelled += length
            if (corner(i)) {
                // Beyond a corner: reference extended along the edge axis, the robot arrives at the
                // vertex aligned with the stripe instead of cutting towards the corner.
                if (preview == null) {
                    val e = edges[i]; val l = max(e.meters, 1e-9); val rest = PREVIEW_M - travelled
                    preview = Point(to.x + (e.b.x - e.a.x) / l * rest, to.y + (e.b.y - e.a.y) / l * rest)
                }
                if (target == null) target = to
                break
            }
            if (travelled >= horizon && target != null && preview != null) break
            i++; from = edges[i].a
        }
        val stop = if (corner(i)) travelled - slideAlong(i, degreesPerUnit, angular) else Double.POSITIVE_INFINITY
        val curveBrake = curveBrake(index, foot, horizon, angular, degreesPerUnit, rotationCalibrated)
        val aim = requireNotNull(target)
        // In a curve: tangent at the nearest point of the route and signed curvature around it (feed-forward); otherwise
        // the chord ahead. The followed edge runs up to [ARRIVAL_M] ahead of the robot on short edges (its own heading
        // led the tangent by ≈ 25° on a 0.35 m arc): the vertices between the nearest edge and the followed one are still
        // ahead of the robot. Only arcs of short edges are curves ([CURVE_ARC_EDGE_M]): the bends of a polygonal path keep
        // the chord. Just after a stop vertex, and within [CURVE_WINDOW_M] before the stop of a tight rounded turn, the
        // chord and the pivot of the corner, as before.
        val near = nearestEdge(position)
        val skipped = (near until index).sumOf { if (arcVertex(it)) abs(vertexTurn(it)) else 0.0 }
        val nearStop = stopJustReached(position) ||
            (i + 1 < end && stops[i] && travelled <= CURVE_WINDOW_M && turnDegrees(edges[i], edges[i + 1]) <= CORNER_DEGREES)
        val curved = !nearStop && arcDegrees + skipped > CURVE_TANGENT_DEGREES
        val nearT = progress(position, edges[near]).coerceIn(0.0, 1.0)
        val reference = if (curved) tangentAt(near, nearT) else requireNotNull(preview).let { p ->
            if (p.distance(foot) < 1e-6) headingOf(edge) else Math.toDegrees(atan2(p.y - foot.y, p.x - foot.x)) }
        // Target heading: route reference corrected by the lateral offset, convergence damped over
        // [CONVERGE_M]. Aiming at a point 40 cm away made the tracking underdamped: ±10–20 cm zigzag
        // and pivots in the middle of a stripe (debug mowing of 2026-10-10, 14:55).
        val straight = !curved && !overshoot && curveDegrees < STRAIGHT_BEND_DEGREES && stop > STRAIGHT_CORNER_M &&
            (index == start || turnDegrees(edges[index - 1], edge) < STRAIGHT_BEND_DEGREES || t * edge.meters > STRAIGHT_CORNER_M) &&
            // Aligned with the line as held uphill ([lastTrim]): on a steep slope the robot points well off the line on purpose.
            abs(wrap(reference - (if (trimHeading != null) lastTrim else 0.0) - heading)) < STRAIGHT_ALIGNED_DEGREES
        if (!straight) endLine()
        val desired = if (overshoot) Math.toDegrees(atan2(edge.b.y - position.y, edge.b.x - position.x))
            else if (straight) reference - Math.toDegrees(atan(lateral(position, edge) / max(STRAIGHT_CONVERGE_M, speed * STRAIGHT_CONVERGE_S))) -
                trim(position, reference, lateral(position, edge), speed, heading)
            else reference - Math.toDegrees(atan(lateral(position, if (curved) edges[near] else edge) / max(CONVERGE_M, speed * CONVERGE_S)))
        val error = wrap(desired - heading)
        // On a straight line, against the line as held uphill ([lastTrim]): 2026-12-13, a 20° trim on a steep bench slope
        // read as 25° off the line, the robot pivoted back mid-pass and slid downhill (the 25° trim cap could never hold).
        val misaligned = abs(wrap(reference - (if (straight) lastTrim else 0.0) - heading))
        val lateralM = lateral(position, edges[near])
        // Rocking: at a corner the turn is made by strokes; elsewhere an arc back to the line up to [ROCK_MIDPASS_DEGREES].
        val atCorner = stopJustReached(position)
        val enter = if (rocking && !atCorner) max(ROCK_MIDPASS_DEGREES, if (curved) CURVE_PIVOT_DEGREES else 0.0)
            else if (curved && abs(lateralM) < CURVE_PIVOT_LATERAL_M) CURVE_PIVOT_DEGREES else PIVOT_ENTER_DEGREES
        val lateralEnter = if (rocking && !atCorner) ROCK_MIDPASS_DEGREES else PIVOT_LATERAL_DEGREES
        pivotHold?.let { if (position.distance(it) >= PIVOT_HOLD_M) pivotHold = null }
        if (turning) { if (abs(error) <= (if (rocking && strokes < MAX_STROKES) ROCK_EXIT_DEGREES else PIVOT_EXIT_DEGREES + PIVOT_WIDEN_DEGREES * pivotReversals)) endTurn() }
        else if (pivotHold == null && (misaligned > enter || abs(error) > lateralEnter)) turning = true
        if (turning && index == end - 1 && position.distance(edge.b) <= NEAR_END_ACCEPT_M) {
            val sign = if (error > 0) 1 else -1
            if (sign != nearEndSign) { nearEndTurns++; nearEndSign = sign }
            if (nearEndTurns >= NEAR_END_MAX_TURNS) { endTurn(); return Command(0, 0, true, edge.b, 0.0) }
        }
        if (turning && rocking && strokes < MAX_STROKES) return stroke(position, heading, error, angular, degreesPerUnit, metersPerUnit, aim, min(stop, horizon))
        if (turning) {
            val sign = if (error > 0) 1 else -1
            if (pivotSign != 0 && sign != pivotSign) pivotReversals++
            pivotSign = sign
            if (pivotReversals >= PIVOT_MAX_REVERSALS) { endTurn(); pivotHold = position }
            else {
                val magnitude = (abs(error) * PIVOT_GAIN / degreesPerUnit / (1 shl pivotReversals)).roundToInt().coerceIn(min(MIN_PIVOT, angular), angular)
                return Command(0, sign * magnitude, false, aim, min(stop, horizon))
            }
        }
        // Braking at constant deceleration before the stop (sharp vertex or end of range), on the predicted
        // pose: the command delay is already compensated.
        // End of range (blades, destination): gentler deceleration, the overshoot stays small
        // even if the actual delay exceeds the compensated one.
        // Sharp corner: arrival at the vertex at the minimum approach speed ([CORNER_PLATEAU_M]).
        val braking = if (i == end - 1) sqrt(2 * RANGE_END_DECELERATION * max(0.0, stop - STOP_MARGIN_M))
            else (min(minLinear, linear) * metersPerUnit).let { approach ->
                sqrt(approach * approach + 2 * DECELERATION * max(0.0, stop - CORNER_REACH_M - CORNER_PLATEAU_M)) }
        // Tight curve: speed limited so that the rotation the curve needs stays within [CURVE_FF_SHARE] of the limit
        // ([curveSpeed]), and kept after the exit of a curve ([exitSpeed]).
        val curvature = curveDegrees / max(min(travelled, CURVE_WINDOW_M), 0.2)
        val curveLimit = curveSpeed(curvature, angular, degreesPerUnit, rotationCalibrated)
        val governed = if (deviationM <= GOVERNOR_START_M) Double.POSITIVE_INFINITY
            else linear * metersPerUnit * (0.5 + 0.5 * ((GOVERNOR_FULL_M - deviationM) / (GOVERNOR_FULL_M - GOVERNOR_START_M)).coerceIn(0.0, 1.0))
        val allowed = minOf(minOf(braking, governed, curveLimit), curveBrake,
            exitSpeed(near, nearT, linear * metersPerUnit, angular, degreesPerUnit, rotationCalibrated)) / metersPerUnit
        val forward = (min(linear.toDouble(), allowed) * cos(Math.toRadians(error)).coerceAtLeast(0.0))
            .roundToInt().coerceIn(min(minLinear, linear), linear)
        if (!curved) {
            val usual = if (straight) min(angular / 2, (STRAIGHT_MAX_RATE / degreesPerUnit).roundToInt()) else angular / 2
            val raw = (error * (if (straight) STRAIGHT_STEER_GAIN else STEER_GAIN) / degreesPerUnit).roundToInt()
            // Drifting off ([DRIFT_FULL_STEER_M]) and steering back towards the line: the whole rotation allowed.
            val back = deviationM > DRIFT_FULL_STEER_M && raw != 0 && sign(raw.toDouble()) == -sign(lateralM)
            val bound = if (back) angular else usual
            val steer = raw.coerceIn(-bound, bound)
            return Command(forward, steer, false, aim, min(stop, horizon))
        }
        // Feed-forward: rotation of the curve at the commanded speed, plus the proportional correction.
        // Curvature taken [CURVE_LEAD_S] of travel ahead: the rotation of the robot follows its command with that lag.
        val feedForward = forward * metersPerUnit *
            localCurvature(near, nearT, (forward * metersPerUnit * CURVE_LEAD_S).coerceAtMost(CURVE_LOCAL_M))
        val bound = (CURVE_STEER_LIMIT * angular).roundToInt()
        val steer = ((error * STEER_GAIN + feedForward) / degreesPerUnit).roundToInt().coerceIn(-bound, bound)
        return Command(forward, steer, false, aim, min(stop, horizon))
    }

    /** No room for the stroke just commanded (obstacle, edge of the safe surface): this turn pivots in place, as before. */
    fun noRoom() { if (turning && rocking) strokes = MAX_STROKES }

    /**
     * Slope trim (°) for the straight line of heading [reference]: summed over the distance driven since the last
     * command ([SLOPE_TRIM_M]); reset when the line changes direction (a pass the other way slips the other way).
     */
    private fun trim(position: Point, reference: Double, lateralM: Double, speed: Double, heading: Double): Double {
        // Left normal of the line: lateral offsets and slips are positive towards it; a positive trim turns right,
        // against a slip towards the left (downhill on the left).
        val r = Math.toRadians(reference); val nx = -sin(r); val ny = cos(r)
        val line = trimHeading
        val previousLateral = lastLateral
        var step = 0.0
        if (line == null || abs(wrap(reference - line)) > 30.0) {
            if (!expectationOff) {
                if (expectationDropped) droppedInARow++ else if (lineHadExpectation && lineDriven >= SLOPE_HELD_LINE_M) droppedInARow = 0
                if (droppedInARow >= SLOPE_CONTRADICT_LINES) slipSensor?.switchOff()
            }
            lineHadExpectation = false
            endLine(); trimHeading = reference; trimFrom = position; slopeTrim = 0.0; contraryM = 0.0; seedContraryM = 0.0
            lineSlip = 0.0; lineMetres = 0.0; lastLateral = lateralM; lineDriven = 0.0; expectationDropped = false
            // The trim lines needed here before, beyond the slip they measured: the integrator starts from it.
            trimSeed = slope?.trim(position)?.let { t -> Math.toDegrees(asin((t.x * nx + t.y * ny).coerceIn(-1.0, 1.0))) }
                ?.coerceIn(-SlopeMemory.MAX_TRIM_SEED_DEGREES, SlopeMemory.MAX_TRIM_SEED_DEGREES) ?: 0.0
            slopeTrim = trimSeed
        } else {
            val driven = trimFrom?.distance(position) ?: 0.0
            trimFrom = position
            // A jump (resumed leg, relocated position) is not driving.
            if (driven in 1e-4..0.5) {
                step = driven
                slopeTrim = (slopeTrim + Math.toDegrees(atan(lateralM / max(STRAIGHT_CONVERGE_M, speed * STRAIGHT_CONVERGE_S))) * driven / SLOPE_TRIM_M)
                    .coerceIn(-SLOPE_TRIM_MAX_DEGREES, SLOPE_TRIM_MAX_DEGREES)
                lineDriven += driven
                // Sideways movement the heading does not explain: the slope's.
                val steady = lastHeading.isFinite() && abs(wrap(heading - lastHeading)) < SLOPE_STEADY_DEGREES
                if (lineDriven > SLOPE_SETTLE_M && steady) {
                    val measured = (lateralM - lastLateral) - sin(Math.toRadians(wrap(heading - reference))) * driven
                    lineSlip += measured; lineMetres += driven
                    slope?.observe(position, nx, ny, measured / driven, driven)
                    slipSensor?.observe(measured / driven, driven)
                    trimSamples += doubleArrayOf(position.x, position.y, nx, ny, driven)
                }
            }
            lastLateral = lateralM
        }
        lastHeading = heading
        // The seed pushes the robot off on the side it steers towards: wrong here (wet grass, another slope), taken back.
        // Off the line on the side [sign] steers towards: metres driven moving further off ([SLOPE_CONTRADICT_AWAY_M]);
        // converging back (the way out of a U-turn) adds nothing, back within [SLOPE_CONTRADICT_M] starts again.
        fun contrary(metres: Double, sign: Double): Double = when {
            abs(lateralM) <= SLOPE_CONTRADICT_M || lateralM * sign >= 0 -> 0.0
            abs(lateralM) > abs(previousLateral) -> metres + step
            else -> metres
        }
        seedContraryM = if (trimSeed != 0.0) contrary(seedContraryM, trimSeed) else 0.0
        if (trimSeed != 0.0 && seedContraryM >= SLOPE_CONTRADICT_AWAY_M) {
            slopeTrim = (slopeTrim - trimSeed).coerceIn(-SLOPE_TRIM_MAX_DEGREES, SLOPE_TRIM_MAX_DEGREES); trimSeed = 0.0
        }
        val sensed = slipSensor?.expected()
        val expected = sensed ?: slope?.slip(position)?.let { s -> s.x * nx + s.y * ny }
        lastExpected = expected; lastSource = if (sensed != null) "tilt" else if (expected != null) "memory" else "none"
        // Positive slip (towards the left) is met by turning right: the robot then right of the line (negative offset)
        // means the expectation pushes it off, wrong sign or too large (tilted holder, wet grass changed).
        val active = expected != null && !expectationDropped && !expectationOff
        if (active) lineHadExpectation = true
        contraryM = if (active) contrary(contraryM, requireNotNull(expected)) else 0.0
        if (active && contraryM >= SLOPE_CONTRADICT_AWAY_M) {
            expectationDropped = true; droppedExpectations++
        }
        val remembered = expected.takeUnless { expectationDropped || expectationOff }
        val prior = if (remembered != null) SLOPE_PRIOR_M else SLOPE_FIRST_M
        val own = if (lineMetres > 0) lineSlip / lineMetres else 0.0
        val beyond = sign(own) * max(0.0, abs(own) - SLOPE_DEAD_BAND)
        val estimate = (((remembered ?: 0.0) * prior + beyond * lineMetres) / (prior + lineMetres)).coerceIn(-SlopeMemory.MAX_RATIO, SlopeMemory.MAX_RATIO)
        lastTrim = (Math.toDegrees(asin(estimate)) + slopeTrim).coerceIn(-SLOPE_TRIM_MAX_DEGREES, SLOPE_TRIM_MAX_DEGREES)
        lastOwn = own; lastEstimate = estimate
        return lastTrim
    }

    /** End of a straight line: what it measured goes into [slope]. */
    private fun endLine() {
        if (trimHeading != null) {
            if (lineDriven >= TRIM_LEARN_M) {
                val sine = sin(Math.toRadians(slopeTrim))
                trimSamples.forEach { (x, y, nx, ny, m) -> slope?.observeTrim(Point(x, y), nx, ny, sine, m) }
            }
            slope?.commit(); slipSensor?.commit()
        }
        trimSamples.clear(); trimSeed = 0.0; trimHeading = null; lastTrim = 0.0
    }

    private fun endTurn() { endLine(); pivotSign = 0; pivotReversals = 0; slopeTrim = 0.0; turning = false; strokeHeading = null; strokeFrom = null; strokes = 0; strokeCommands = 0; rockDirection = -1 }

    /**
     * One command of a multi-point turn ([rocking]): an arc of radius [ROCK_RADIUS_M] turning towards [error], backwards
     * or forwards; the direction changes once the stroke has turned [STROKE_DEGREES] or travelled [STROKE_M].
     */
    private fun stroke(position: Point, heading: Double, error: Double, angular: Int, degreesPerUnit: Double, metersPerUnit: Double,
                       aim: Point, stopDistanceM: Double): Command {
        val from = strokeHeading
        if (from == null) { strokeHeading = heading; strokeFrom = position }
        else if (abs(wrap(heading - from)) >= STROKE_DEGREES || position.distance(requireNotNull(strokeFrom)) >= STROKE_M ||
            strokeCommands >= STROKE_COMMANDS) {
            val stalled = abs(wrap(heading - from)) < STROKE_DEGREES / 2 && strokeCommands >= STROKE_COMMANDS
            if (!ROCK_FORWARD_ONLY) rockDirection = -rockDirection
            strokeHeading = heading; strokeFrom = position; strokeCommands = 0
            strokes += if (ROCK_FORWARD_ONLY && stalled) ROLL_STALL_STROKES else 1
        }
        strokeCommands++
        val linear = if (ROCK_FORWARD_ONLY) ROLL_LINEAR else ROCK_LINEAR
        val rate = Math.toDegrees(linear * metersPerUnit / (if (ROCK_FORWARD_ONLY) ROLL_RADIUS_M else ROCK_RADIUS_M)) / degreesPerUnit
        val magnitude = rate.roundToInt().coerceIn(min(MIN_PIVOT, angular), angular)
        val direction = if (ROCK_FORWARD_ONLY) 1 else rockDirection
        return Command(direction * linear, if (error > 0) magnitude else -magnitude, false, aim, stopDistanceM)
    }

    /** Vertex at the end of edge [i] on an arc: one of its edges shorter than [CURVE_ARC_EDGE_M]. */
    private fun arcVertex(i: Int): Boolean = i + 1 < edges.size && min(edges[i].meters, edges[i + 1].meters) < CURVE_ARC_EDGE_M

    /** Signed turn (°, + to the left) at the vertex at the end of edge [i]; 0 at a stop vertex (pivot) or outside the range. */
    private fun vertexTurn(i: Int): Double =
        if (i < start || i + 1 >= end || stops[i]) 0.0 else wrap(headingOf(edges[i + 1]) - headingOf(edges[i]))

    /**
     * Edge of the route nearest to [position] among the followed edge and those left over the last [ARRIVAL_M], back to
     * the last stop vertex (pivot): on short edges the followed edge is reached up to [ARRIVAL_M] before its end.
     */
    private fun nearestEdge(position: Point): Int {
        var best = index
        var bestDistance = Geometry.distance(position, edges[index].a, edges[index].b)
        var k = index - 1
        var behind = 0.0
        while (k >= start && behind <= ARRIVAL_M + 0.05 && !stops[k]) {
            val d = Geometry.distance(position, edges[k].a, edges[k].b)
            if (d < bestDistance - 1e-9) { best = k; bestDistance = d }
            behind += edges[k].meters; k--
        }
        return best
    }

    /**
     * A stop vertex (pivot) lies within [ARRIVAL_M] of [position] among the vertices left over the last [ARRIVAL_M]:
     * the followed edge may already be several short edges beyond it.
     */
    private fun stopJustReached(position: Point): Boolean {
        var k = index - 1
        var behind = 0.0
        while (k >= start && behind <= ARRIVAL_M + 0.05) {
            if (stops[k]) return position.distance(edges[k].b) <= ARRIVAL_M
            behind += edges[k].meters; k--
        }
        return false
    }

    /**
     * Tangent of the route at [t] along edge [e]: its heading, the turn of each vertex spread over [CURVE_BLEND_M] (at
     * most half of the edge) on each side of it. On an arc cut into short edges this is the heading of the circle.
     */
    private fun tangentAt(e: Int, t: Double): Double {
        val length = edges[e].meters; val s = t * length
        val half = min(length / 2, CURVE_BLEND_M)
        if (half < 1e-9) return headingOf(edges[e])
        return headingOf(edges[e]) + when {
            s < half -> -vertexTurn(e - 1) / 2 * (1 - s / half)
            s > length - half -> vertexTurn(e) / 2 * (1 - (length - s) / half)
            else -> 0.0
        }
    }

    /**
     * Signed curvature (°/m) [shift] metres ahead of [t] along edge [e] ([shift] at most [CURVE_LOCAL_M]): turns of
     * the vertices within [CURVE_LOCAL_M] on each side of that point.
     */
    private fun localCurvature(e: Int, t: Double, shift: Double): Double {
        var sum = 0.0
        var ahead = (1 - t) * edges[e].meters
        var k = e
        while (ahead <= shift + CURVE_LOCAL_M && k + 1 < end) { sum += vertexTurn(k); k++; ahead += edges[k].meters }
        var behind = t * edges[e].meters
        k = e - 1
        while (behind <= CURVE_LOCAL_M - shift && k >= start) { sum += vertexTurn(k); behind += edges[k].meters; k-- }
        return sum / (2 * CURVE_LOCAL_M)
    }

    /**
     * Speed (m/s) after the exit of a curve, robot at [t] along edge [e]: the speed of that curve ([curveSpeed] of the
     * turns over [CURVE_WINDOW_M] behind its last curved vertex) for [CURVE_EXIT_HOLD_M], then up to [setSpeed] over
     * [CURVE_EXIT_RAMP_M].
     */
    /**
     * Speed limit (m/s) braking ahead of the curves within [horizon] of [foot] on edge [from] ([CURVE_BRAKE_MARGIN_M]),
     * up to the next sharp corner (its stop has its own braking); no limit without a curve.
     */
    private fun curveBrake(from: Int, foot: Point, horizon: Double, angular: Int, degreesPerUnit: Double, rotationCalibrated: Boolean): Double {
        // Vertices ahead: distance from the foot and turn, up to the window beyond the horizon.
        val distances = ArrayList<Double>(); val turns = ArrayList<Double>()
        var travelled = foot.distance(edges[from].b)
        var i = from + 1
        while (i < end && !corner(i - 1) && travelled < horizon + CURVE_WINDOW_M) {
            distances.add(travelled); turns.add(turnDegrees(edges[i - 1], edges[i]))
            travelled += edges[i].meters
            i++
        }
        val routeEnd = travelled
        var limit = Double.POSITIVE_INFINITY
        var j = 0; var sum = 0.0
        for (k in distances.indices) {
            if (distances[k] > horizon) break
            // Turn over the window from vertex k (two pointers): the limit the robot meets when it gets there.
            if (j < k) { j = k; sum = 0.0 }
            while (j < distances.size && distances[j] < distances[k] + CURVE_WINDOW_M) { sum += turns[j]; j++ }
            val window = max(min(routeEnd - distances[k], CURVE_WINDOW_M), 0.2)
            val speed = curveSpeed(sum / window, angular, degreesPerUnit, rotationCalibrated)
            if (speed.isFinite()) limit = min(limit, sqrt(speed * speed + 2 * CURVE_DECELERATION * max(0.0, distances[k] - CURVE_BRAKE_MARGIN_M)))
            sum -= turns[k]
        }
        return limit
    }

    private fun exitSpeed(e: Int, t: Double, setSpeed: Double, angular: Int, degreesPerUnit: Double, rotationCalibrated: Boolean): Double {
        var behind = t * edges[e].meters
        var k = e - 1
        while (k >= start && behind <= CURVE_EXIT_HOLD_M + CURVE_EXIT_RAMP_M) {
            if (abs(vertexTurn(k)) >= 0.5) {
                var sum = 0.0; var length = 0.0; var j = k
                while (j >= start && length < CURVE_WINDOW_M) { sum += abs(vertexTurn(j)); length += edges[j].meters; j-- }
                return exitLimit(behind, curveSpeed(sum / max(min(length, CURVE_WINDOW_M), 0.2), angular, degreesPerUnit, rotationCalibrated), setSpeed)
            }
            behind += edges[k].meters; k--
        }
        return Double.POSITIVE_INFINITY
    }

    private fun wrap(degrees: Double) = ((degrees + 540) % 360 + 360) % 360 - 180

    /** Signed offset of [p] from the line of [e]: positive to the left of the direction of travel. */
    private fun lateral(p: Point, e: SimEdge): Double {
        val dx = e.b.x - e.a.x; val dy = e.b.y - e.a.y; val l = hypot(dx, dy)
        return if (l < 1e-9) 0.0 else (dx * (p.y - e.a.y) - dy * (p.x - e.a.x)) / l
    }
}

/**
 * Arrival at the end of a range (blade state change, destination) confirmed by a position **measured after the
 * stop**. The tracking declares the arrival on the predicted pose; survey of 2026-10-10: the actual robot stopped 15
 * to 30 cm before the corner, the next range (blades running) started with a 0.8 s old position and the deviation
 * from the new stripe exceeded 30 cm straight away.
 *
 * [check]: `null` = stay stopped and wait for a position later than the stop;
 * `false` = robot stopped short, resume the approach; `true` = arrival accepted.
 */
class RangeArrival(private val commandDelayMs: Long, private val arrivalM: Double = ACCEPT_M) {
    companion object {
        /**
         * Arrival targeted by the tracking (predicted pose) at the end of a range: clearly below [ACCEPT_M].
         * Survey of 2026-10-10 (14:20): target and acceptance at 15 cm, the robot stopped at 15.5–16 cm, the resume
         * only lasted one 200 ms command (predicted pose immediately "arrived") and the robot no longer moved: stop
         * "blocage présumé, contact bumper non confirmé".
         */
        const val TARGET_M = 0.12
        /** Arrival accepted on the measured position (15 cm + RTK noise). */
        const val ACCEPT_M = 0.18
        /** Minimum forward speed when approaching: below ≈ 60 units the LUBA 2 hardly moves. */
        const val APPROACH_MIN_LINEAR = 80
        /** LUBA 2 deceleration after the stop takes effect. */
        const val SETTLE_MS = 300L
        const val MAX_APPROACHES = 3
        /** Tolerated remainder along the edge: beyond it, the stop is short and the approach resumes. */
        const val SHORT_M = 0.08

        /**
         * End-of-range decision of actual mowing: without [arrival] (approach of the base, docking follows), arrival
         * accepted; otherwise [check], whose `null` (stay stopped) must be kept. The BLE tracking wrote
         * `arrival?.check(...) ?: true`: the wait became an accepted arrival and the end of range was declared on the
         * predicted pose alone (execution bench of 2026-10-10).
         */
        fun settle(arrival: RangeArrival?, now: Long, fixAt: Long, measured: Point, follower: PathFollower, end: Point): Boolean? =
            if (arrival == null) true else arrival.check(now, fixAt, measured, follower, end)
    }
    private var stoppedAt = Long.MIN_VALUE
    var approaches = 0
        private set
    /** Last judged measurement: distance to the point and remainder along the edge. */
    var distanceM = Double.NaN
        private set
    var remainingM = Double.NaN
        private set

    fun check(now: Long, fixAt: Long, measured: Point, follower: PathFollower, end: Point): Boolean? {
        if (stoppedAt == Long.MIN_VALUE) stoppedAt = now
        if (fixAt < stoppedAt + commandDelayMs + SETTLE_MS) return null
        distanceM = measured.distance(end)
        remainingM = follower.remainingAlong(measured)
        // Passed, or offset only sideways (bounded by the deviation check): arrival granted.
        if (distanceM <= arrivalM || remainingM <= SHORT_M || approaches >= MAX_APPROACHES) return true
        approaches++
        stoppedAt = Long.MIN_VALUE
        return false
    }
}
