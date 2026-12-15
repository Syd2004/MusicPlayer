package com.veritas.musicplayer.library.export

import com.veritas.musicplayer.diagnostics.DiagnosticCategory
import com.veritas.musicplayer.diagnostics.DiagnosticsLog
import com.veritas.musicplayer.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class ScheduledExporter(
    private val exporter: Exporter,
    private val settingsStore: SettingsStore,
    private val diagnostics: DiagnosticsLog,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    enum class Outcome { NOT_DUE, DONE, FAILED }

    // Cheap protection against overlapping triggers (app open + resume hook).
    private val mutex = Mutex()

    suspend fun runIfDue(): Outcome = mutex.withLock {
        val s = settingsStore.settings.first()
        val now = clock()
        if (!ExportSchedule.isDue(s.scheduledExportEnabled, s.exportFolder, s.lastExportAtMs, now)) {
            return@withLock Outcome.NOT_DUE
        }
        run(File(s.exportFolder!!), now)
    }

    private suspend fun run(folder: File, now: Long): Outcome = withContext(Dispatchers.IO) {
        try {
            if (!folder.isDirectory) {
                diagnostics.log(DiagnosticCategory.EXPORT, "Scheduled export failed: folder not found: ${folder.path}")
                return@withContext Outcome.FAILED
            }
            val name = ExportSchedule.fileName(now)
            val r = exporter.exportToFile(File(folder, name))
            settingsStore.recordExportTimestamp(now)   // only after the file is in place
            diagnostics.log(DiagnosticCategory.EXPORT,
                "Scheduled export wrote $name (songs=${r.songs}, listens=${r.listens}, playlists=${r.playlists}, presets=${r.eqPresets})")
            runCatching { ExportRetention.prune(folder, name, now) }
                .onSuccess { if (it > 0) diagnostics.log(DiagnosticCategory.EXPORT, "Retention removed $it old file(s)") }
                .onFailure { diagnostics.log(DiagnosticCategory.EXPORT, "Retention failed: ${it.javaClass.simpleName}") }
            Outcome.DONE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            diagnostics.log(DiagnosticCategory.EXPORT, "Scheduled export failed: ${e.javaClass.simpleName}: ${e.message}")
            Outcome.FAILED
        }
    }
}