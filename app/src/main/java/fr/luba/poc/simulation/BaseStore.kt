package fr.luba.poc.simulation

import android.content.Context
import androidx.core.content.edit
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.MapHeading
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import java.security.MessageDigest
import kotlin.math.abs

data class MapBase(val point:Point,val origin:String,val influenceRadiusM:Double?=DEFAULT_INFLUENCE_RADIUS_M,val entryHeadingDegrees:Double?=null,val approachDistanceM:Double=1.5) {
    companion object { const val DEFAULT_INFLUENCE_RADIUS_M = 1.5 }
    init {
        require(approachDistanceM.isFinite() && approachDistanceM in 1.0..1.5)
        require(influenceRadiusM == null || (influenceRadiusM.isFinite() && influenceRadiusM > 0))
        require(entryHeadingDegrees == null || (entryHeadingDegrees.isFinite() && entryHeadingDegrees in 0.0..360.0))
    }
}
/**
 * Display label of a base origin. Origins are persisted and compared in French ("Transmise par le robot",
 * "Observée en recharge…", "Placée manuellement"…): the stored value is kept and only translated here.
 */
fun baseOriginLabel(origin: String): String = when {
    origin == "Transmise par le robot" -> tr("Sent by the robot", origin)
    origin == "Position et axe observés en recharge" -> tr("Position and axis observed while charging", origin)
    origin == "Placée manuellement" -> tr("Placed manually", origin)
    origin == "Démonstration" -> tr("Demo", origin)
    origin.startsWith("Observée en recharge") -> tr("Observed while charging" + origin.removePrefix("Observée en recharge"), origin)
    else -> origin
}

/** Frame tied to the exact geometry, not shared between maps/robots. */
class BaseStore(context:Context,map:RobotMap) {
    private val prefs=context.getSharedPreferences("map-bases",Context.MODE_PRIVATE)
    /** Learned exit line, in a file of its own: it goes back from the gateway to the pilot ([fr.luba.poc.ble.MissionBundle.RETURN_PREFS]). */
    private val exitPrefs=context.getSharedPreferences(DOCK_EXIT_PREFS,Context.MODE_PRIVATE)
    private val key=MessageDigest.getInstance("SHA-256").digest(map.originalShapes.joinToString { "${it.id}:${it.type}:${it.points}" }.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
    fun read():MapBase? {
        val value=prefs.getString(key,null)?.split('|') ?: return null
        return try { MapBase(Point(value[0].toDouble(),value[1].toDouble()),value[2],value.getOrNull(3)?.toDoubleOrNull() ?: MapBase.DEFAULT_INFLUENCE_RADIUS_M,value.getOrNull(4)?.toDoubleOrNull()?.let { heading ->
            if(value.getOrNull(6)=="2" || value[2]=="Placée manuellement" || value[2]=="Démonstration") heading
            else if(value[2].contains("recharge")) MapHeading.migrateDockEntry(heading)
            else null
        },value.getOrNull(5)?.toDoubleOrNull() ?: 1.5) } catch(_:Exception) { null }
    }
    /**
     * Base of a real map: station sent by the robot, otherwise the base observed while charging. Its axis is the exit
     * line learned from the robot's real exits ([DockExitMemory]) when one was learned on this dock.
     */
    fun resolve(map:RobotMap,saved:MapBase?=read(),exit:DockExitMemory?=readExit()):MapBase? = (map.station?.let { station ->
        MapBase(station.point, station.origin, saved?.influenceRadiusM ?: 1.5,
            station.entryHeadingDegrees, saved?.approachDistanceM ?: 1.5)
    } ?: saved?.takeIf { it.origin == "Transmise par le robot" || it.origin.startsWith("Observée en recharge") ||
        it.origin == "Position et axe observés en recharge" })?.let { learnedAxis(it, exit) }
    /**
     * Exit line of the dock, kept across map changes ([DOCK_EXIT_KEY]; it only applies within [DockExitMemory.NEAR_M] of
     * where it was learned): 2026-12-02, every sync changed the map key and dropped the learned line (140°, 184°, 207°
     * and 156° stored for four versions of the same map). Falls back to the line stored with the bases, then with this map.
     */
    fun readExit():DockExitMemory? = DockExitMemory.decode(exitPrefs.getString(DOCK_EXIT_KEY,null)) ?: DockExitMemory.decode(prefs.getString(DOCK_EXIT_KEY,null)) ?: DockExitMemory.decode(prefs.getString("$key-exit",null))
    fun saveExit(memory:DockExitMemory) { exitPrefs.edit { putString(DOCK_EXIT_KEY,memory.encode()) } }
    /**
     * Exit line of a dock that turned ([DockExitMemory.turnedBy]), for the prompt to set the station again; null when it
     * did not, for another dock than [base], or once the user answered for about that direction ([turnedSeen]).
     */
    fun turnedExit(base:MapBase?):DockExitMemory? = readExit()?.takeIf { exit ->
        val seen=prefs.getString(TURNED_SEEN_KEY,null)?.split('|')?.mapNotNull { it.toDoubleOrNull() }
        base!=null && exit.turnedBy()!=null && exit.appliesTo(base.point,null) && !(seen?.size==2 &&
            abs(RouteRecharge.headingError(seen[0],exit.restHeading))<=DockExitMemory.TURNED_DEG &&
            abs(RouteRecharge.headingError(seen[1],exit.axis))<=DockExitMemory.TURNED_DEG)
    }
    /** The user answered the prompt of [turnedExit]: not asked again until the dock turns further. */
    fun turnedSeen(exit:DockExitMemory) { prefs.edit { putString(TURNED_SEEN_KEY,"${exit.restHeading}|${exit.axis}") } }
    companion object {
        const val DOCK_EXIT_PREFS = "dock_exit"
        const val DOCK_EXIT_KEY = "dock-exit"
        private const val TURNED_SEEN_KEY = "dock-turned-seen"
        /**
         * [base] with the exit axis learned on its dock ([exit]), rounded to the degree so that a few hundredths
         * between exits do not change the prepared route. Unchanged without a learned axis or for another dock.
         */
        fun learnedAxis(base:MapBase,exit:DockExitMemory?):MapBase {
            val entry=base.entryHeadingDegrees ?: return base
            val memory=exit?.takeIf { it.appliesTo(base.point,MapHeading.normalize(entry-180.0)) } ?: return base
            return base.copy(entryHeadingDegrees=MapHeading.normalize(Math.round(memory.axis)+180.0))
        }
    }
    fun accesses():List<List<Point>> = try {
        val array=org.json.JSONArray(prefs.getString("$key-accesses", "[]"))
        (0 until array.length()).map { index ->
            val path=array.getJSONArray(index)
            (0 until path.length()).map { i -> val p=path.getJSONArray(i); Point(p.getDouble(0),p.getDouble(1)) }
        }
    } catch(_:Exception) { emptyList() }
    fun saveAccesses(paths:List<List<Point>>) {
        val array=org.json.JSONArray()
        paths.forEach { path -> val points=org.json.JSONArray(); path.forEach { points.put(org.json.JSONArray().put(it.x).put(it.y)) }; array.put(points) }
        prefs.edit { putString("$key-accesses",array.toString()) }
    }
    fun save(base:MapBase) { prefs.edit { putString(key,"${base.point.x}|${base.point.y}|${base.origin}|${base.influenceRadiusM ?: ""}|${base.entryHeadingDegrees ?: ""}|${base.approachDistanceM}|2") } }
}
