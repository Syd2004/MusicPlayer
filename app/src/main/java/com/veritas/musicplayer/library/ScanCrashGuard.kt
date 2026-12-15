package com.veritas.musicplayer.library

import java.io.File

/**
 * Crash guard for tag reading (C3, Flow C step 4).
 * Writes a per-worker marker before reading a file and clears it afterwards.
 * If stale markers are found on the next scan, those files are quarantined as unreadable
 * until their size or modified timestamp changes.
 */
class ScanCrashGuard(
    private val stateDir: File,
) {
    private val quarantineFile = File(stateDir, "scan_quarantine.txt")
    private val quarantineLock = Any()

    data class QuarantinedFile(
        val path: String,
        val fileSize: Long,
        val fileModified: Long,
        val reason: String,
    )

    private fun markerFile(slot: Int): File =
        File(stateDir, "scan_crash_marker_$slot.txt")

    fun recoverStaleMarkers(): List<QuarantinedFile> {
        val markers = stateDir.listFiles { file ->
            file.isFile && (file.name == "scan_crash_marker.txt" ||
                (file.name.startsWith("scan_crash_marker_") && file.name.endsWith(".txt")))
        } ?: return emptyList()

        val recovered = mutableListOf<QuarantinedFile>()
        for (marker in markers) {
            val content = runCatching { marker.readText() }.getOrNull()
            marker.delete()
            if (content.isNullOrBlank()) continue

            val parts = content.split("\t")
            val path = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: continue
            val size = parts.getOrNull(1)?.toLongOrNull() ?: -1L
            val modified = parts.getOrNull(2)?.toLongOrNull() ?: -1L
            val entry = QuarantinedFile(
                path = path,
                fileSize = size,
                fileModified = modified,
                reason = "Previous scan crashed while reading this file",
            )
            addQuarantined(entry)
            recovered.add(entry)
        }
        return recovered
    }

    fun recoverStaleMarker(): QuarantinedFile? = recoverStaleMarkers().firstOrNull()

    fun markReading(path: String, fileSize: Long, fileModified: Long, slot: Int = 0) {
        stateDir.mkdirs()
        markerFile(slot).writeText("$path\t$fileSize\t$fileModified")
    }

    fun clearReading(slot: Int = 0) {
        val file = markerFile(slot)
        if (file.exists()) {
            file.delete()
        }
    }

    fun loadQuarantined(): Map<String, QuarantinedFile> = synchronized(quarantineLock) {
        if (!quarantineFile.isFile) return emptyMap()
        val result = LinkedHashMap<String, QuarantinedFile>()
        runCatching {
            quarantineFile.readLines().forEach { line ->
                val parts = line.split("\t")
                val path = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@forEach
                val size = parts.getOrNull(1)?.toLongOrNull() ?: -1L
                val modified = parts.getOrNull(2)?.toLongOrNull() ?: -1L
                val reason = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
                    ?: "Crashed on previous scan"
                result[path] = QuarantinedFile(path, size, modified, reason)
            }
        }
        result
    }

    fun isQuarantined(path: String, fileSize: Long, fileModified: Long): QuarantinedFile? {
        val entry = loadQuarantined()[path] ?: return null
        return if (entry.fileSize == fileSize && entry.fileModified == fileModified) {
            entry
        } else {
            removeQuarantined(path)
            null
        }
    }

    fun removeQuarantined(path: String) = synchronized(quarantineLock) {
        val current = loadQuarantined().toMutableMap()
        if (current.remove(path) != null) {
            writeQuarantine(current.values)
        }
    }

    private fun addQuarantined(entry: QuarantinedFile) = synchronized(quarantineLock) {
        val current = loadQuarantined().toMutableMap()
        current[entry.path] = entry
        writeQuarantine(current.values)
    }

    private fun writeQuarantine(entries: Collection<QuarantinedFile>) {
        stateDir.mkdirs()
        if (entries.isEmpty()) {
            quarantineFile.delete()
            return
        }
        val text = entries.joinToString("\n") { e ->
            "${e.path}\t${e.fileSize}\t${e.fileModified}\t${e.reason.replace('\t', ' ').replace('\n', ' ')}"
        }
        quarantineFile.writeText(text)
    }
}
