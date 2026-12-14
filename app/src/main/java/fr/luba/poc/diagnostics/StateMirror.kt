package fr.luba.poc.diagnostics

import android.content.Context
import fr.luba.poc.quietly
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Read-only copy of the app's map state for adb (2026-12-11, user: if private app data cannot be accessed, add an
 * interface adb can reach). The files below are copied from the app's private folder to `files/state` in its external
 * folder (`adb pull /sdcard/Android/data/fr.luba.poc/files/state`) when the app starts and every [PERIOD_S] seconds
 * when they changed. Nothing is ever read back from there, and no account, relay or other credential file is copied.
 */
object StateMirror {
    /** Map state only: waypoint outlines, corrections, names, obstacles, difficulties, border types, history. */
    val FILES = listOf("placed-outlines.json", "map-corrections.json", "area-names.json", "obstacles.json", "difficulties.json",
        "border-types.json", "zone-orientations.json", "mowing-history.json", "slide-field.json")
    const val PERIOD_S = 30L

    @Volatile private var started = false

    fun install(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val target = runCatching { app.getExternalFilesDir("state") }.getOrNull() ?: return
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "state-mirror").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
            .scheduleWithFixedDelay({ quietly { mirror(app.filesDir, target) } }, 2, PERIOD_S, TimeUnit.SECONDS)
    }

    /** Copies each of [FILES] found anywhere under [source] that is newer than its copy in [target]; returns the copied names. */
    fun mirror(source: File, target: File): List<String> {
        target.mkdirs()
        val found = source.walkTopDown().maxDepth(3).filter { it.isFile && it.name in FILES }
        return found.mapNotNull { f ->
            val relative = f.relativeTo(source).path
            val copy = File(target, relative)
            if (copy.exists() && copy.lastModified() >= f.lastModified() && copy.length() == f.length()) return@mapNotNull null
            copy.parentFile?.mkdirs()
            val tmp = File(copy.path + ".tmp")
            f.copyTo(tmp, overwrite = true)
            if (!tmp.renameTo(copy)) { tmp.delete(); return@mapNotNull null }
            copy.setLastModified(f.lastModified())
            relative
        }.toList()
    }
}
