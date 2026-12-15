package com.veritas.musicplayer.tags

data class AudioFileTags(
    val uuid: String? = null,
    val title: String? = null,
    val artistRaw: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val genreRaw: String? = null,
    val year: Int? = null,
    val trackNo: Int? = null,
    val discNo: Int? = null,
    val durationMs: Long = 0L,
    val rgTrackGainDb: Float? = null,
    val rgTrackPeak: Float? = null,
    val rgAlbumGainDb: Float? = null,
    val rgAlbumPeak: Float? = null,
)

sealed interface TagReadResult {
    data class Success(val tags: AudioFileTags) : TagReadResult
    data class Error(val reason: String) : TagReadResult
}

interface TagService {
    suspend fun read(path: String): TagReadResult
    suspend fun readCover(path: String): ByteArray?

    /**
     * Unparsed view of a file's tags, used only to verify writes: the full property map
     * (nothing trimmed or joined) plus a SHA-256 per embedded picture. Null if unreadable.
     */
    suspend fun readRaw(path: String): RawTags?

    /**
     * Low-level write straight into [path]. NOT safe on its own: it must only be called on a
     * temp copy by [SafeTagWriter]. Throws java.io.IOException on any failure.
     */
    suspend fun writeInPlace(path: String, fields: Map<TagField, String?>, cover: CoverChange)
}
