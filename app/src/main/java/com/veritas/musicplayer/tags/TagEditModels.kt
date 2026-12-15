package com.veritas.musicplayer.tags

enum class TagField { Title, Artist, Album, AlbumArtist, Genre, Year, TrackNo, DiscNo }

sealed interface CoverChange {
    data object Keep : CoverChange
    data object Remove : CoverChange
    class Replace(val bytes: ByteArray) : CoverChange
}

/** Size and modified time, as in design doc 5.2.1 (optimistic concurrency). */
data class FileFingerprint(val size: Long, val modified: Long)

/**
 * Set semantics (design doc 5.2.3): a field absent from [fields] is unchanged,
 * a null or blank value clears it.
 */
data class TagEdit(
    val path: String,
    val expected: FileFingerprint,
    val fields: Map<TagField, String?>,
    val cover: CoverChange = CoverChange.Keep,
)

sealed interface TagWriteResult {
    data class Success(val fingerprint: FileFingerprint) : TagWriteResult
    data class StaleFile(val actual: FileFingerprint) : TagWriteResult
    /** The temp copy failed verification. The original is untouched. */
    data class VerifyFailed(val reason: String) : TagWriteResult
    data object FileMissing : TagWriteResult
    data object PermissionDenied : TagWriteResult
    data object UnsupportedFormat : TagWriteResult
    data object NotEnoughSpace : TagWriteResult
    /** New in M8a: replacement cover is not a JPEG/PNG, empty, or over the 20 MB cap. */
    data object InvalidCover : TagWriteResult
    data class IoError(val cause: Throwable) : TagWriteResult
}

/** Failures that make the rest of a batch pointless (design doc 5.2.3). */
val TagWriteResult.isSystemic: Boolean
    get() = this is TagWriteResult.PermissionDenied || this is TagWriteResult.NotEnoughSpace

data class RawTags(
    val properties: Map<String, List<String>>,
    val pictureSha256: List<String>,
)
