package com.veritas.musicplayer.library.export

import androidx.room.withTransaction
import com.veritas.musicplayer.data.MusicDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class Exporter(
    private val db: MusicDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { prettyPrint = true; explicitNulls = false }

    /** Writes the export to [out]. Does not close it. */
    @OptIn(ExperimentalSerializationApi::class)
    suspend fun export(out: OutputStream): ExportReport {
        val dao = db.exportDao()
        // One transaction = one consistent snapshot across all five reads.
        val file = db.withTransaction {
            ExportMapper.build(
                exportedAt = clock(),
                songs = dao.referencedSongs(),
                listens = dao.allListens(),
                playlists = dao.allPlaylists(),
                items = dao.allPlaylistItems(),
                presets = dao.allEqPresets(),
            )
        }
        withContext(Dispatchers.IO) { json.encodeToStream(file, out); out.flush() }
        return ExportReport(file.songs.size, file.listens.size, file.playlists.size, file.eqPresets.size)
    }

    /**
     * Writes to a hidden temp file in the same folder, fsyncs, then renames into place,
     * so a crash never leaves a half-written file under the real name.
     */
    suspend fun exportToFile(target: File): ExportReport = withContext(Dispatchers.IO) {
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        try {
            val report = FileOutputStream(tmp).use { fos ->
                val buffered = BufferedOutputStream(fos)
                export(buffered).also { buffered.flush(); fos.fd.sync() }
            }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            report
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }
}