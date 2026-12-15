package com.veritas.musicplayer.library.export

import java.io.File

object ExportRetention {
    private const val STALE_TEMP_MS = 60 * 60 * 1000L

    /** Returns the number of files deleted. */
    fun prune(folder: File, justWritten: String, now: Long): Int {
        val names = folder.list()?.toList() ?: return 0
        var deleted = 0
        for (n in ExportSchedule.filesToDelete(names, protect = justWritten)) {
            if (File(folder, n).delete()) deleted++
        }
        for (n in names.filter(ExportSchedule::isTempFile)) {
            val f = File(folder, n)
            if (now - f.lastModified() > STALE_TEMP_MS && f.delete()) deleted++
        }
        return deleted
    }
}