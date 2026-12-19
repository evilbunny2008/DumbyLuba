package fr.luba.poc.ble

import fr.luba.poc.simulation.SimConfig
import org.json.JSONObject

/**
 * A mowing handed over to the gateway ([fr.luba.poc.gateway.MissionControl.HANDOVER]): the robot, and the mowing
 * settings the pilot prepared it with. The settings travel because they change the plan (part of the route, battery
 * thresholds): the gateway prepares the plan again from the checkpoint with exactly these, and refuses when its plan
 * differs from the pilot's ([fr.luba.poc.simulation.MissionCheckpoint.planFingerprint]).
 */
data class MissionRequest(val address: String, val name: String, val config: SimConfig) {
    fun encode(): String = JSONObject().put("address", address).put("name", name).put("config", JSONObject()
        .put("initialProgress", config.initialProgress).put("initialBattery", config.initialBattery).put("autonomyMinutes", config.autonomyMinutes)
        .put("speedMps", config.speedMps).put("returnPercent", config.returnPercent).put("resumePercent", config.resumePercent)
        .put("chargeMinutes", config.chargeMinutes).put("turnDegreesPerSecond", config.turnDegreesPerSecond)
        .put("baseEntryHeadingDegrees", config.baseEntryHeadingDegrees ?: JSONObject.NULL).put("baseApproachMeters", config.baseApproachMeters)
        .put("dockingSpeedMps", config.dockingSpeedMps).put("instantCharging", config.instantCharging)
        .put("returnReservePercent", config.returnReservePercent).put("rangeStartPercent", config.rangeStartPercent)
        .put("rangeStopPercent", config.rangeStopPercent)).toString()

    companion object {
        fun decode(text: String): MissionRequest {
            val j = JSONObject(text)
            val c = j.getJSONObject("config")
            val config = SimConfig(c.getDouble("initialProgress"), c.getDouble("initialBattery"), c.getDouble("autonomyMinutes"),
                speedMps = c.getDouble("speedMps"), returnPercent = c.getDouble("returnPercent"), resumePercent = c.getDouble("resumePercent"),
                chargeMinutes = c.getDouble("chargeMinutes"), turnDegreesPerSecond = c.getDouble("turnDegreesPerSecond"),
                baseEntryHeadingDegrees = if (c.isNull("baseEntryHeadingDegrees")) null else c.getDouble("baseEntryHeadingDegrees"),
                baseApproachMeters = c.getDouble("baseApproachMeters"), dockingSpeedMps = c.getDouble("dockingSpeedMps"),
                instantCharging = c.getBoolean("instantCharging"), returnReservePercent = c.getDouble("returnReservePercent"),
                rangeStartPercent = c.getDouble("rangeStartPercent"), rangeStopPercent = c.getDouble("rangeStopPercent"))
            return MissionRequest(j.getString("address"), j.getString("name"), config)
        }
    }
}
