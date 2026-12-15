package com.veritas.musicplayer.library.export

data class SongRef(val id: Long, val uuid: String?, val path: String)

data class PlannedListen(val songId: Long, val startedAt: Long, val tzOffsetMin: Int, val localDay: Int, val listenedMs: Long, val isPlay: Int)
data class PlannedItem(val songId: Long, val addedAt: Long)
data class PlannedPlaylist(val name: String, val createdAt: Long, val updatedAt: Long, val items: List<PlannedItem>)
data class PlannedPreset(val name: String, val preampDb: Float, val bandGainsDb: List<Float>)

data class ImportPlan(
    val listens: List<PlannedListen>,
    val playlists: List<PlannedPlaylist>,
    val presets: List<PlannedPreset>,
    val unmatchedSongs: Int,
    val listensSkippedUnmatched: Int,
    val playlistsSkippedExisting: Int,
    val playlistItemsSkipped: Int,
    val presetsSkippedExisting: Int,
)

data class ImportReport(
    val listensAdded: Int,
    val listensAlreadyPresent: Int,
    val listensSkippedUnmatched: Int,
    val unmatchedSongs: Int,
    val playlistsAdded: Int,
    val playlistsSkippedExisting: Int,
    val playlistItemsSkipped: Int,
    val presetsAdded: Int,
    val presetsSkippedExisting: Int,
)

object ImportPlanner {
    private const val DAY_MS = 86_400_000L

    fun plan(
        file: ExportFile,
        localSongs: List<SongRef>,
        existingPlaylistNames: Collection<String>,
        existingPresetNames: Collection<String>,
    ): ImportPlan {
        val byUuid = localSongs.mapNotNull { s -> s.uuid?.let { it to s.id } }.toMap()
        val byPath = localSongs.associate { it.path to it.id }

        // Export index -> local song id (null = unmatched). UUID first, then path.
        val resolved: List<Long?> = file.songs.map { s -> s.uuid?.let(byUuid::get) ?: byPath[s.path] }

        val listens = ArrayList<PlannedListen>()
        var listensUnmatched = 0
        for (l in file.listens) {
            val songId = resolved[l.song]
            if (songId == null) { listensUnmatched++; continue }
            listens += PlannedListen(songId, l.startedAt, l.tzOffsetMin, localDay(l.startedAt, l.tzOffsetMin), l.listenedMs, l.isPlay)
        }

        val takenNames = existingPlaylistNames.mapTo(HashSet()) { it.trim().lowercase() }
        val playlists = ArrayList<PlannedPlaylist>()
        var playlistsSkipped = 0
        var itemsSkipped = 0
        for (p in file.playlists) {
            // Also guards against two same-named playlists inside one file.
            if (!takenNames.add(p.name.trim().lowercase())) { playlistsSkipped++; continue }
            val matched = p.items.filter { resolved[it.song] != null }
            itemsSkipped += p.items.size - matched.size
            val addedAt = uniqueAddedAt(matched.map { it.addedAt })
            playlists += PlannedPlaylist(p.name, p.createdAt, p.updatedAt,
                matched.mapIndexed { i, it -> PlannedItem(resolved[it.song]!!, addedAt[i]) })
        }

        val takenPresets = existingPresetNames.mapTo(HashSet()) { it.trim().lowercase() }
        val presets = ArrayList<PlannedPreset>()
        var presetsSkipped = 0
        for (e in file.eqPresets) {
            if (!takenPresets.add(e.name.trim().lowercase())) { presetsSkipped++; continue }
            presets += PlannedPreset(e.name, e.preampDb.coerceIn(-12f, 12f), e.bandGainsDb.map { it.coerceIn(-12f, 12f) })
        }

        return ImportPlan(listens, playlists, presets, resolved.count { it == null },
            listensUnmatched, playlistsSkipped, itemsSkipped, presetsSkipped)
    }

    /** Whole days since 1970-01-01 of the local date (design doc 5.1.4). floorDiv handles negatives. */
    fun localDay(startedAt: Long, tzOffsetMin: Int): Int =
        Math.floorDiv(startedAt + tzOffsetMin * 60_000L, DAY_MS).toInt()

    /** Makes added_at unique while keeping add order; result is in the input's (list) order. */
    internal fun uniqueAddedAt(values: List<Long>): List<Long> {
        val order = values.indices.sortedBy { values[it] }   // stable
        val out = LongArray(values.size)
        var prev = Long.MIN_VALUE
        for (i in order) {
            val v = if (values[i] <= prev) prev + 1 else values[i]
            out[i] = v
            prev = v
        }
        return out.toList()
    }
}