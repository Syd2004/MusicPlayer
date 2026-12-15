package com.veritas.musicplayer.library.export

import androidx.room.withTransaction
import com.veritas.musicplayer.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

class Importer(private val db: MusicDatabase) {

    /** Throws [ImportException] for a bad file; any other failure rolls the transaction back. */
    suspend fun import(input: InputStream): ImportReport {
        // File I/O and parsing happen before the transaction (lock order, design doc 5.5).
        val file = withContext(Dispatchers.IO) { ImportParser.parse(input) }
        val dao = db.exportDao()

        return db.withTransaction {
            val songs = db.songDao().getAllSongs().map { SongRef(it.id, it.uuid, it.path) }
            val plan = ImportPlanner.plan(file, songs, dao.playlistNames(), dao.eqPresetNames())

            val results = dao.insertListensIgnore(plan.listens.map {
                ListenEntity(songId = it.songId, startedAt = it.startedAt, updatedAt = it.startedAt,
                    tzOffsetMin = it.tzOffsetMin, localDay = it.localDay, listenedMs = it.listenedMs, isPlay = it.isPlay)
            })
            val added = results.count { it != -1L }

            val playlistDao = db.playlistDao()
            for (p in plan.playlists) {
                val id = playlistDao.insertPlaylist(PlaylistEntity(name = p.name, createdAt = p.createdAt, updatedAt = p.updatedAt))
                playlistDao.insertItems(p.items.mapIndexed { pos, it ->
                    PlaylistItemEntity(playlistId = id, songId = it.songId, position = pos, addedAt = it.addedAt)
                })
            }
            for (e in plan.presets) {
                dao.insertEqPreset(EqPresetEntity(name = e.name, preampDb = e.preampDb,
                    bandGains = e.bandGainsDb.joinToString(",")))
            }

            ImportReport(
                listensAdded = added,
                listensAlreadyPresent = plan.listens.size - added,
                listensSkippedUnmatched = plan.listensSkippedUnmatched,
                unmatchedSongs = plan.unmatchedSongs,
                playlistsAdded = plan.playlists.size,
                playlistsSkippedExisting = plan.playlistsSkippedExisting,
                playlistItemsSkipped = plan.playlistItemsSkipped,
                presetsAdded = plan.presets.size,
                presetsSkippedExisting = plan.presetsSkippedExisting,
            )
        }
    }
}