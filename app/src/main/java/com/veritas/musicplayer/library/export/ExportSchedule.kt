package com.veritas.musicplayer.library.export

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

object ExportSchedule {
    const val INTERVAL_MS = 7L * 24 * 60 * 60 * 1000
    const val KEEP = 5

    private val NAME = Regex("""music-player-export-\d{8}-\d{6}\.json""")
    private val TEMP = Regex("""\.music-player-export-\d{8}-\d{6}\.json\.tmp""")
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)

    fun isDue(enabled: Boolean, folder: String?, lastExportAtMs: Long?, now: Long): Boolean {
        if (!enabled || folder.isNullOrBlank()) return false
        val last = lastExportAtMs ?: 0L
        if (last <= 0L) return true
        val elapsed = now - last
        return elapsed < 0 || elapsed >= INTERVAL_MS   // negative = clock went backwards
    }

    fun fileName(now: Long): String = "music-player-export-${STAMP.format(Instant.ofEpochMilli(now))}.json"

    fun isExportFile(name: String) = NAME.matches(name)
    fun isTempFile(name: String) = TEMP.matches(name)

    /**
     * Names to delete so that [keep] export files remain, counting [protect] as one of them.
     * Foreign files and temp files are never returned.
     */
    fun filesToDelete(names: Collection<String>, protect: String, keep: Int = KEEP): List<String> =
        names.filter { isExportFile(it) && it != protect }
            .sortedDescending()              // UTC stamp in the name => lexicographic = chronological
            .drop((keep - 1).coerceAtLeast(0))

    fun manualFileName(now: Long): String =
        "music-player-manual-${STAMP.format(Instant.ofEpochMilli(now))}.json"
}