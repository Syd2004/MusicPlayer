// library/playlist/PlaylistRepository.kt
package com.veritas.musicplayer.library.playlist

import androidx.room.withTransaction
import com.veritas.musicplayer.common.NameCheck
import com.veritas.musicplayer.common.NameRules
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.data.PlaylistEntity
import com.veritas.musicplayer.data.PlaylistItemEntity
import com.veritas.musicplayer.library.RoomLibraryRepository.Companion.toSongRow
import com.veritas.musicplayer.settings.SortPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

// imports: Room withTransaction, Flow combine/flowOn, Dispatchers, MusicDatabase,
// PlaylistEntity, PlaylistItemEntity, NameRules, NameCheck, RoomLibraryRepository,
// RoomLibraryRepository.Companion.toSongRow, SortPreference

sealed interface PlaylistSaveResult {
    data class Saved(val id: Long) : PlaylistSaveResult
    data object NameEmpty : PlaylistSaveResult
    data object NameTooLong : PlaylistSaveResult
    data object NameTaken : PlaylistSaveResult
}

data class AddResult(val added: Int, val alreadyPresent: Int)

data class PlaylistRow(
    val id: Long, val name: String, val songCount: Int, val missingCount: Int,
    val createdAt: Long, val updatedAt: Long, val sampleSongs: List<Pair<Long, String>>,
)

data class PlaylistDetail(
    val id: Long, val name: String, val createdAt: Long, val updatedAt: Long,
    val entries: List<PlaylistEntryRow>,
    val playableCount: Int, val missingCount: Int,
    val duplicateCount: Int,
)

data class PlaylistSnapshot(
    val playlist: PlaylistEntity,
    val items: List<PlaylistItemEntity>,
)

class PlaylistRepository(
    private val database: MusicDatabase,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.playlistDao()
    private val albumDao = database.albumDao()

    fun playlists(sort: SortPreference): Flow<List<PlaylistRow>> =
        combine(dao.observeSummaries(), dao.observeSongRefs()) { sums, refs ->
            val byPlaylist = refs.groupBy { it.entityId }
            PlaylistLogic.sortPlaylists(
                sums.map { s ->
                    val samples = byPlaylist[s.id].orEmpty().distinctBy { it.songId }.take(4)
                        .map { it.songId to it.songPath }
                    PlaylistRow(s.id, s.name, s.songCount, s.missingCount, s.createdAt, s.updatedAt, samples)
                },
                sort,
            )
        }.flowOn(Dispatchers.Default)

    fun playlist(id: Long, sort: SortPreference): Flow<PlaylistDetail?> =
        combine(dao.observePlaylist(id), dao.observeItems(id), albumDao.observeAll()) { p, items, albums ->
            if (p == null) return@combine null
            val albumMap = albums.associateBy { it.id }
            val rows = items.map {
                val a = albumMap[it.song.albumId]
                PlaylistEntryRow(
                    itemId = it.item.id,
                    position = it.item.position,
                    addedAt = it.item.addedAt,
                    song = it.song.toSongRow(a?.title, a?.sortKey),
                    isMissing = it.song.isMissing,   // adjust if SongEntity.isMissing is Boolean
                )
            }
            val dupes = PlaylistLogic.duplicateItemIds(rows.map { ItemRef(it.itemId, it.song.id) }).size
            PlaylistDetail(
                id = p.id, name = p.name, createdAt = p.createdAt, updatedAt = p.updatedAt,
                entries = PlaylistLogic.sortEntries(rows, sort),
                playableCount = rows.count { !it.isMissing },
                missingCount = rows.count { it.isMissing },
                duplicateCount = dupes,
            )
        }.flowOn(Dispatchers.Default)

    suspend fun create(rawName: String, songIds: List<Long> = emptyList()): PlaylistSaveResult =
        database.withTransaction {
            val check = NameRules.check(rawName, dao.allNames().map { it.name })
            val name = (check as? NameCheck.Ok)?.name ?: return@withTransaction check.toFailure()
            val now = nowMs()
            val id = dao.insertPlaylist(
                PlaylistEntity(
                    name = name,
                    createdAt = now,
                    updatedAt = now
                )
            )
            if (songIds.isNotEmpty()) appendItems(id, songIds, now)
            PlaylistSaveResult.Saved(id)
        }

    suspend fun rename(id: Long, rawName: String): PlaylistSaveResult = database.withTransaction {
        // The playlist's own current name must not count as taken, so a case-only rename works.
        val others = dao.allNames().filter { it.id != id }.map { it.name }
        val check = NameRules.check(rawName, others)
        val name = (check as? NameCheck.Ok)?.name ?: return@withTransaction check.toFailure()
        dao.renamePlaylist(id, name, nowMs())
        PlaylistSaveResult.Saved(id)
    }

    suspend fun delete(id: Long) = dao.deletePlaylist(id)

    suspend fun snapshotItems(playlistId: Long): List<PlaylistItemEntity> =
        dao.getItems(playlistId)

    suspend fun restoreItems(playlistId: Long, items: List<PlaylistItemEntity>) = database.withTransaction {
        dao.deleteItemsForPlaylist(playlistId)
        if (items.isNotEmpty()) {
            dao.insertItemsReplace(items)
        }
        dao.touch(playlistId, nowMs())
    }

    suspend fun snapshotPlaylist(playlistId: Long): PlaylistSnapshot? = database.withTransaction {
        val playlist = dao.getPlaylistById(playlistId) ?: return@withTransaction null
        PlaylistSnapshot(playlist = playlist, items = dao.getItems(playlistId))
    }

    suspend fun restorePlaylist(snapshot: PlaylistSnapshot) = database.withTransaction {
        dao.insertPlaylistReplace(snapshot.playlist)
        dao.deleteItemsForPlaylist(snapshot.playlist.id)
        if (snapshot.items.isNotEmpty()) {
            dao.insertItemsReplace(snapshot.items)
        }
    }

    suspend fun add(playlistId: Long, songIds: List<Long>): AddResult = database.withTransaction {
        if (songIds.isEmpty()) return@withTransaction AddResult(0, 0)
        val present = dao.itemRefs(playlistId).mapTo(HashSet()) { it.songId }
        appendItems(playlistId, songIds, nowMs())
        AddResult(songIds.size, songIds.count { it in present })
    }

    suspend fun remove(playlistId: Long, itemIds: List<Long>) = database.withTransaction {
        if (itemIds.isEmpty()) return@withTransaction
        dao.deleteItems(itemIds)
        renumber(playlistId)
        dao.touch(playlistId, nowMs())
    }

    suspend fun move(playlistId: Long, itemId: Long, toIndex: Int) = database.withTransaction {
        val ids = dao.itemRefs(playlistId).map { it.itemId }
        val reordered = PlaylistLogic.moved(ids, itemId, toIndex)
        if (reordered == ids) return@withTransaction
        reordered.forEachIndexed { i, id -> dao.setPosition(id, i) }
        dao.touch(playlistId, nowMs())
    }

    /** Keeps the first entry of each song. Returns how many entries were deleted. */
    suspend fun removeDuplicates(playlistId: Long): Int = database.withTransaction {
        val dupes = PlaylistLogic.duplicateItemIds(
            dao.itemRefs(playlistId).map { ItemRef(it.itemId, it.songId) }
        )
        if (dupes.isNotEmpty()) {
            dao.deleteItems(dupes)
            renumber(playlistId)
            dao.touch(playlistId, nowMs())
        }
        dupes.size
    }

    private suspend fun appendItems(playlistId: Long, songIds: List<Long>, now: Long) {
        val start = dao.maxPosition(playlistId) + 1
        val times = PlaylistLogic.addedAtValues(dao.maxAddedAt(playlistId), now, songIds.size)
        dao.insertItems(songIds.mapIndexed { i, sid ->
            PlaylistItemEntity(
                playlistId = playlistId,
                songId = sid,
                position = start + i,
                addedAt = times[i]
            )
        })
        dao.touch(playlistId, now)
    }

    private suspend fun renumber(playlistId: Long) {
        dao.itemRefs(playlistId).forEachIndexed { i, r -> dao.setPosition(r.itemId, i) }
    }

    private fun NameCheck.toFailure(): PlaylistSaveResult = when (this) {
        NameCheck.Empty -> PlaylistSaveResult.NameEmpty
        NameCheck.TooLong -> PlaylistSaveResult.NameTooLong
        NameCheck.Taken -> PlaylistSaveResult.NameTaken
        is NameCheck.Ok -> error("Ok is not a failure")
    }
}