package com.veritas.musicplayer.tags

import java.security.MessageDigest
import java.util.Locale

/**
 * Pure functions behind the tag write: build the property map to save, and check the
 * re-read result. No Android or TagLib types, so everything here is JVM-testable.
 *
 * Reason strings returned by the verify functions name fields only, never tag values
 * (design doc 5.7: tag contents are never logged).
 */
internal object TagPropertyEditor {

    /** Canonical key first. The rest are aliases the reader also accepts. */
    fun keysFor(field: TagField): List<String> = when (field) {
        TagField.Title -> listOf("TITLE")
        TagField.Artist -> listOf("ARTIST")
        TagField.Album -> listOf("ALBUM")
        TagField.AlbumArtist -> listOf("ALBUMARTIST", "ALBUM ARTIST")
        TagField.Genre -> listOf("GENRE")
        TagField.Year -> listOf("DATE", "YEAR")
        TagField.TrackNo -> listOf("TRACKNUMBER", "TRACK")
        TagField.DiscNo -> listOf("DISCNUMBER", "DISC")
    }

    /** Trim edge whitespace, blank becomes null (clear). Used by both apply and verify. */
    fun normalize(fields: Map<TagField, String?>): Map<TagField, String?> =
        fields.mapValues { (_, v) -> v?.trim()?.takeIf { it.isNotEmpty() } }

    private fun editedKeys(fields: Map<TagField, String?>): Set<String> =
        fields.keys.flatMapTo(HashSet()) { keysFor(it) }

    private fun String.upper() = uppercase(Locale.ROOT)

    /**
     * The map to save: every existing property except the edited fields' keys (any alias,
     * any case), plus the new values under their canonical key. Untouched properties
     * (SONG_ID, ReplayGain, encoder frames) are carried over exactly.
     */
    fun apply(
        current: Map<String, List<String>>,
        fields: Map<TagField, String?>,
    ): Map<String, List<String>> {
        val norm = normalize(fields)
        val edited = editedKeys(norm)
        val out = LinkedHashMap<String, List<String>>()
        for ((key, values) in current) {
            if (key.upper() !in edited) out[key] = values
        }
        for ((field, value) in norm) {
            if (value != null) out[keysFor(field).first()] = listOf(value)
        }
        return out
    }

    /** Null when the re-read tags match the edit; otherwise a value-free reason. */
    fun verifyTags(
        before: Map<String, List<String>>,
        after: Map<String, List<String>>,
        fields: Map<TagField, String?>,
    ): String? {
        val norm = normalize(fields)
        val edited = editedKeys(norm)

        for ((field, expected) in norm) {
            val actual = after.entries
                .filter { it.key.upper() in keysFor(field) }
                .flatMap { it.value }
                .filter { it.isNotBlank() }
            val want = if (expected == null) emptyList() else listOf(expected)
            if (actual != want) return "${field.name} does not match the request"
        }

        val untouchedBefore = untouched(before, edited)
        val untouchedAfter = untouched(after, edited)
        if (untouchedBefore != untouchedAfter) {
            val changed = (untouchedBefore.keys + untouchedAfter.keys)
                .filter { untouchedBefore[it] != untouchedAfter[it] }
                .sorted()
            return "unedited properties changed: $changed"
        }
        return null
    }

    private fun untouched(
        map: Map<String, List<String>>,
        edited: Set<String>,
    ): Map<String, List<String>> =
        map.entries
            .filter { it.key.upper() !in edited && it.value.any { v -> v.isNotBlank() } }
            .associate { it.key.upper() to it.value }

    fun verifyCover(before: List<String>, after: List<String>, change: CoverChange): String? =
        when (change) {
            CoverChange.Keep -> if (before == after) null else "cover changed unexpectedly"
            CoverChange.Remove -> if (after.isEmpty()) null else "cover was not removed"
            is CoverChange.Replace ->
                if (after == listOf(sha256Hex(change.bytes))) null else "cover does not match the request"
        }
}

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** JPEG or PNG by magic bytes, else null. */
internal fun detectImageMime(bytes: ByteArray): String? = when {
    bytes.size >= 3 &&
        bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "image/jpeg"
    bytes.size >= 8 &&
        bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "image/png"
    else -> null
}
