// library/playlist/PlaylistLogic.kt
package com.veritas.musicplayer.library.playlist

import com.veritas.musicplayer.library.EntityResolver
import com.veritas.musicplayer.library.RoomLibraryRepository
import com.veritas.musicplayer.library.SongRow
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference

data class ItemRef(val itemId: Long, val songId: Long)

data class PlaylistEntryRow(
    val itemId: Long,
    val position: Int,
    val addedAt: Long,
    val song: SongRow,
    val isMissing: Boolean,
)

data class PlaybackPlan(val songIds: List<Long>, val startIndex: Int)

object PlaylistLogic {

    /** Item ids to delete: every entry whose song already appeared earlier. [refs] must be in playlist order. */
    fun duplicateItemIds(refs: List<ItemRef>): List<Long> {
        val seen = HashSet<Long>()
        return refs.filter { !seen.add(it.songId) }.map { it.itemId }
    }

    /** Strictly increasing timestamps for [count] new items, even if the clock is behind the newest existing one. */
    fun addedAtValues(existingMax: Long, now: Long, count: Int): List<Long> {
        val first = maxOf(existingMax + 1, now)
        return List(count) { first + it }
    }

    /** New order after moving [itemId] to [toIndex] (clamped). An unknown id returns the list unchanged. */
    fun moved(ids: List<Long>, itemId: Long, toIndex: Int): List<Long> {
        val from = ids.indexOf(itemId)
        if (from < 0) return ids
        val out = ids.toMutableList()
        out.removeAt(from)
        out.add(toIndex.coerceIn(0, out.size), itemId)
        return out
    }

    /**
     * Queue for Play, Shuffle and row taps, in the order given. Missing entries are skipped.
     * [tappedItemId] identifies the entry, not the song, so duplicates start at the right place.
     * Returns null when nothing is playable or the tapped entry is missing.
     */
    fun playbackPlan(entries: List<PlaylistEntryRow>, tappedItemId: Long? = null): PlaybackPlan? {
        val playable = entries.filter { !it.isMissing }
        if (playable.isEmpty()) return null
        val start = if (tappedItemId == null) 0 else {
            val i = playable.indexOfFirst { it.itemId == tappedItemId }
            if (i < 0) return null
            i
        }
        return PlaybackPlan(playable.map { it.song.id }, start)
    }

    fun sortEntries(rows: List<PlaylistEntryRow>, sort: SortPreference): List<PlaylistEntryRow> {
        val base: Comparator<PlaylistEntryRow> = when (sort.field) {
            SortField.PLAYLIST_ORDER -> compareBy { it.position }
            SortField.ORDER_ADDED -> compareBy<PlaylistEntryRow> { it.addedAt }.thenBy { it.position }
            else -> {
                val songCmp = RoomLibraryRepository.songComparator(sort.field)
                Comparator<PlaylistEntryRow> { a, b -> songCmp.compare(a.song, b.song) }
                    .thenBy { it.position }
            }
        }
        return if (sort.ascending) rows.sortedWith(base) else rows.sortedWith(base.reversed())
    }

    /**
     * Filters playlist entries by title and artist using accent-insensitive matching from [EntityResolver].
     */
    fun filterEntries(entries: List<PlaylistEntryRow>, query: String): List<PlaylistEntryRow> {
        val needle = EntityResolver.searchText(query)
        if (needle.isEmpty()) return entries
        return entries.filter { entry ->
            val haystack = EntityResolver.searchText(
                entry.song.title,
                entry.song.artistDisplay,
                *entry.song.artistNames.toTypedArray(),
            )
            haystack.contains(needle)
        }
    }

    fun sortPlaylists(rows: List<PlaylistRow>, sort: SortPreference): List<PlaylistRow> {
        val name: (PlaylistRow) -> String = { EntityResolver.sortKey(it.name) }
        val cmp: Comparator<PlaylistRow> = when (sort.field) {
            SortField.SONG_COUNT -> compareBy<PlaylistRow> { it.songCount }.thenBy(name)
            SortField.DATE_CREATED -> compareBy<PlaylistRow> { it.createdAt }.thenBy(name)
            SortField.DATE_MODIFIED -> compareBy<PlaylistRow> { it.updatedAt }.thenBy(name)
            else -> compareBy(name)
        }
        return if (sort.ascending) rows.sortedWith(cmp) else rows.sortedWith(cmp.reversed())
    }
}