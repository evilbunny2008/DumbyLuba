package fr.luba.poc.ble

import fr.luba.poc.i18n.tr
import fr.luba.poc.obstacles.LocalObstacle

// Constants and route outcomes shared by [RobotBle] and its collaborators (same package, module-internal).

/** Recoveries by recomputing the path, per move to a point. */
internal const val MAX_NAV_RECOVERIES = 3
/**
 * Minimum battery to start a sync with the Mammotion map (several outlines may be driven in a row); its drives stop 5 %
 * below. 40 until 2026-12-05 (user: 20 % rather than 40 %; an outline of 30-40 m takes 3-4 min, blades stopped).
 */
internal const val SYNC_BATTERY_FLOOR = 20
/** Back-off after a contact: raw speed (≈ 10 cm/s, like leaving the station) and maximum duration. */
internal const val BACK_OFF_LINEAR = 100
/** Maximum number of slide map cells sent to the gateway (≈ 20 bytes each, 16 KB frame). */
internal const val SLIDE_CELLS_TO_GATEWAY = 300
internal const val BACK_OFF_TIMEOUT_MS = 20_000L
/** A back-off past its time limit goes on while it gets this much further within [BACK_OFF_STALL_MS]. */
internal const val BACK_OFF_PROGRESS_M = 0.03
internal const val BACK_OFF_STALL_MS = 4_000L
/** Forward escape after a spinning back-off ([SafetyTestRunner.forwardEscape]): longest distance and time. */
internal const val FORWARD_ESCAPE_MAX_M = 1.2
internal const val FORWARD_ESCAPE_MS = 12_000L

/** Bumper contact during a route: pose at contact (fused tracking heading, cleared by the STOP). */
internal data class RouteContact(val code: Int, val x: Double, val y: Double, val heading: Double, val atMs: Long)
/** Straight back-off that left its line sideways (wheel slip): after a contact during a mission, recovered like a trajectory exit. */
internal class BackOffDeviation(message: String) : IllegalStateException(message)
/** Back-off commanded without progress (wheels spinning on sand or wet ground), outside any collision lock. */
internal class BackOffBlocked(message: String) : IllegalStateException(message)
/** Obstacle discovered while tracking a route: [index] = current edge. */
internal class ObstacleEncounter(val index: Int, val contact: RouteContact?, val added: List<LocalObstacle>,
                                message: String,
                                /** Wheels turning without moving ([RouteBlocked]): handled like a contact without its code, recorded as a blockage. */
                                val blockage: Boolean = false) : Exception(message)
/**
 * Tracking handed to the gateway and lost by it (start order lost in a Wi-Fi outage, gateway restarted):
 * robot stopped by the gateway, [index] = last known edge. The route resumes from the actual pose.
 */
/** The robot refused to turn (error -2804, [fr.luba.poc.autonomy.TurnStart]): robot stopped, [index] = current edge. */
internal class RouteTurnRefused(val index: Int, message: String) : IllegalStateException(message)
internal class RouteLegLost(val index: Int, message: String, /** Congested link ([fr.luba.poc.simulation.LinkStall]), robot stopped. */ val stall: Boolean = false,
                            /** Stopped by the gateway camera ([fr.luba.poc.vision.CameraStop]): lost image, someone ahead, or an object it could not place. */
                            val camera: Boolean = false, val settleMs: Long = 0L,
                            /** Camera stop for a lost image, not for something seen. */ val stale: Boolean = false) : IllegalStateException(message)
/** End of the working hours during a mowing: robot returned to (or stayed on) the base, mission stopped. */
internal class WorkWindowEnded : IllegalStateException(tr("End of the working hours", "Fin de la plage horaire de travail"))
/** Maximum number of tracking runs lost by the gateway resumed during one mission (beyond that, the link is deemed too unstable). */
internal const val MAX_LOST_LEG_RECOVERIES = 4
/** How long a place where the robot refused to turn is remembered, across resumes ([fr.luba.poc.autonomy.TurnStart]). */
internal const val TURN_REFUSAL_MEMORY_MS = 30 * 60_000L
internal const val MAX_RECONNECTS = 5
/**
 * After the phone gateway announced a restart ([fr.luba.poc.gateway.GatewayProtocol.RESTARTING_EVENT]): the pilot keeps
 * reconnecting and holds its link alerts this long, then notifies the loss if the gateway is still not back.
 */
internal const val GATEWAY_RESTART_GRACE_MS = 3 * 60_000L

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }

/** Listening delay before concluding that only one robot is in range. */
internal const val AUTO_CONNECT_SETTLE_MS = 4000L
