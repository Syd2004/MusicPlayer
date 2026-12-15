package com.veritas.musicplayer.library.export

import com.veritas.musicplayer.data.*

object ExportMapper {
    fun build(
        exportedAt: Long,
        songs: List<ExportSongRow>,
        listens: List<ListenEntity>,
        playlists: List<PlaylistEntity>,
        items: List<PlaylistItemEntity>,
        presets: List<EqPresetEntity>,
    ): ExportFile {
        val indexById = songs.withIndex().associate { (i, s) -> s.id to i }
        val itemsByPlaylist = items.groupBy { it.playlistId }

        // Songs come from the same snapshot as listens/items, so lookups always hit;
        // mapNotNull is just a guard against throwing mid-export.
        return ExportFile(
            format = EXPORT_FORMAT,
            version = EXPORT_VERSION,
            exportedAt = exportedAt,
            songs = songs.map { ExportSong(it.uuid, it.path, it.title, it.artistRaw) },
            listens = listens.mapNotNull { l ->
                indexById[l.songId]?.let { ExportListen(it, l.startedAt, l.tzOffsetMin, l.listenedMs, l.isPlay) }
            },
            playlists = playlists.map { p ->
                ExportPlaylist(
                    name = p.name,
                    createdAt = p.createdAt,
                    updatedAt = p.updatedAt,
                    items = itemsByPlaylist[p.id].orEmpty().mapNotNull { i ->
                        indexById[i.songId]?.let { ExportPlaylistItem(it, i.addedAt) }
                    },
                )
            },
            eqPresets = presets.map { ExportEqPreset(it.name, it.preampDb, parseBandGains(it.bandGains)) },
        )
    }

    /** Accepts "1,2,3" and "[1,2,3]". */
    internal fun parseBandGains(raw: String): List<Float> =
        raw.trim().removePrefix("[").removeSuffix("]").split(',').mapNotNull { it.trim().toFloatOrNull() }
}