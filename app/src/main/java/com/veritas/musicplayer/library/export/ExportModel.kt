package com.veritas.musicplayer.library.export

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val EXPORT_FORMAT = "music-player-export"
const val EXPORT_VERSION = 1

@Serializable
data class ExportFile(
    val format: String,
    val version: Int,
    @SerialName("exported_at") val exportedAt: Long,
    val songs: List<ExportSong>,
    val listens: List<ExportListen>,
    val playlists: List<ExportPlaylist>,
    @SerialName("eq_presets") val eqPresets: List<ExportEqPreset>,
)

@Serializable
data class ExportSong(val uuid: String? = null, val path: String, val title: String? = null, val artist: String? = null)

@Serializable
data class ExportListen(
    val song: Int,
    @SerialName("started_at") val startedAt: Long,
    @SerialName("tz_offset_min") val tzOffsetMin: Int,
    @SerialName("listened_ms") val listenedMs: Long,
    @SerialName("is_play") val isPlay: Int,
)

@Serializable
data class ExportPlaylistItem(val song: Int, @SerialName("added_at") val addedAt: Long)

@Serializable
data class ExportPlaylist(
    val name: String,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    val items: List<ExportPlaylistItem>,
)

@Serializable
data class ExportEqPreset(
    val name: String,
    @SerialName("preamp_db") val preampDb: Float,
    @SerialName("band_gains_db") val bandGainsDb: List<Float>,
)

data class ExportReport(val songs: Int, val listens: Int, val playlists: Int, val eqPresets: Int)