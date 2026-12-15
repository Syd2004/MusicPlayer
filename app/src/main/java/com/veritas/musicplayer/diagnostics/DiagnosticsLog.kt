package com.veritas.musicplayer.diagnostics

import android.content.Context
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class DiagnosticCategory {
    SCAN,
    TAG_WRITE,
    PLAYBACK,
    STATS,
    EXPORT,
    DATABASE,
    ERROR,
}

data class DiagnosticEvent(
    val timestampMs: Long,
    val category: DiagnosticCategory,
    val message: String,
) {
    fun formatLine(): String {
        val iso = FORMATTER.format(Instant.ofEpochMilli(timestampMs))
        return "$iso [${category.name}] $message"
    }

    companion object {
        private val FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT.withZone(ZoneOffset.UTC)

        fun parseLine(line: String): DiagnosticEvent? {
            val firstSpace = line.indexOf(' ')
            if (firstSpace <= 0) return null
            val tsText = line.substring(0, firstSpace)
            val rest = line.substring(firstSpace + 1)
            if (!rest.startsWith("[")) return null
            val closeBracket = rest.indexOf(']')
            if (closeBracket <= 1) return null
            val catName = rest.substring(1, closeBracket)
            val message = rest.substring(closeBracket + 1).trimStart()
            val ts = runCatching { Instant.parse(tsText).toEpochMilli() }.getOrNull() ?: return null
            val category = runCatching { DiagnosticCategory.valueOf(catName) }.getOrNull() ?: return null
            return DiagnosticEvent(timestampMs = ts, category = category, message = message)
        }
    }
}

/**
 * Rolling file-backed diagnostics log keeping the last [maxEvents] events (Section 5.8, C9).
 * Never log audio data or tag contents beyond field names and paths (Section 5.7).
 */
class DiagnosticsLog(
    private val logFile: File,
    private val maxEvents: Int = DEFAULT_MAX_EVENTS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    constructor(context: Context) : this(
        logFile = File(context.applicationContext.filesDir, DEFAULT_FILE_NAME),
    )

    private val lock = Any()

    fun log(category: DiagnosticCategory, message: String) {
        val sanitized = message.replace('\n', ' ').replace('\r', ' ').trim()
        val event = DiagnosticEvent(
            timestampMs = clockMs(),
            category = category,
            message = sanitized,
        )
        synchronized(lock) {
            logFile.parentFile?.mkdirs()
            val lines = if (logFile.exists()) {
                logFile.readLines().toMutableList()
            } else {
                mutableListOf()
            }
            lines.add(event.formatLine())
            val trimmed = if (lines.size > maxEvents) {
                lines.subList(lines.size - maxEvents, lines.size)
            } else {
                lines
            }
            logFile.writeText(trimmed.joinToString("\n") + "\n")
        }
    }

    fun readEvents(): List<DiagnosticEvent> {
        synchronized(lock) {
            if (!logFile.exists()) return emptyList()
            return logFile.readLines()
                .asSequence()
                .filter { it.isNotBlank() }
                .mapNotNull(DiagnosticEvent::parseLine)
                .toList()
        }
    }

    fun exportText(): String {
        synchronized(lock) {
            if (!logFile.exists()) return ""
            return logFile.readText()
        }
    }

    fun clear() {
        synchronized(lock) {
            if (logFile.exists()) {
                logFile.delete()
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_EVENTS = 500
        const val DEFAULT_FILE_NAME = "diagnostics.log"
    }
}
