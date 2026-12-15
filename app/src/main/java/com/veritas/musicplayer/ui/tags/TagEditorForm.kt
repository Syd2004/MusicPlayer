package com.veritas.musicplayer.ui.tags

import com.veritas.musicplayer.data.AlbumEntity
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.library.EntityResolver
import com.veritas.musicplayer.tags.CoverChange
import com.veritas.musicplayer.tags.TagField
import java.text.Normalizer
import java.util.Locale

/**
 * One editable field.
 *
 * [initial] is the value every selected song shares, or "" when [mixed] (the songs differ).
 * A mixed field is left untouched unless the person types into it or asks to clear it for all.
 */
data class FieldState(
    val initial: String,
    val mixed: Boolean,
    val text: String = initial,
    val clearAll: Boolean = false,
) {
    val isChanged: Boolean
        get() = if (mixed) clearAll || text.trim().isNotEmpty() else text.trim() != initial.trim()

    /** What to write when [isChanged]: null clears the field. */
    val value: String?
        get() = text.trim().ifEmpty { null }
}

enum class FieldError { BadYear, BadNumber }

data class EditorForm(
    val batch: Boolean,
    val fields: Map<TagField, FieldState>,
) {
    /** Batch mode shows shared fields only: no title, no track number. */
    val visibleFields: List<TagField> =
        if (batch) {
            listOf(TagField.Artist, TagField.Album, TagField.AlbumArtist, TagField.Genre, TagField.Year, TagField.DiscNo)
        } else {
            listOf(
                TagField.Title, TagField.Artist, TagField.Album, TagField.AlbumArtist,
                TagField.Genre, TagField.Year, TagField.TrackNo, TagField.DiscNo,
            )
        }

    fun withText(field: TagField, text: String): EditorForm =
        update(field) { it.copy(text = text, clearAll = false) }

    fun toggleClearAll(field: TagField): EditorForm =
        update(field) { if (it.clearAll) it.copy(clearAll = false) else it.copy(clearAll = true, text = "") }

    private fun update(field: TagField, f: (FieldState) -> FieldState): EditorForm {
        val current = fields[field] ?: return this
        return copy(fields = fields + (field to f(current)))
    }

    /** Only visible, changed fields. Becomes the `fields` of a TagEdit (set semantics). */
    fun changedFields(): Map<TagField, String?> =
        visibleFields.mapNotNull { f -> fields[f]?.takeIf { it.isChanged }?.let { f to it.value } }.toMap()

    fun errors(): Map<TagField, FieldError> {
        val out = LinkedHashMap<TagField, FieldError>()
        for ((field, value) in changedFields()) {
            if (value == null) continue // clearing is always fine
            when (field) {
                TagField.Year -> if (value.toIntOrNull()?.let { it in 1000..9999 } != true) out[field] = FieldError.BadYear
                TagField.TrackNo, TagField.DiscNo ->
                    if (value.toIntOrNull()?.let { it in 1..9999 } != true) out[field] = FieldError.BadNumber
                else -> Unit
            }
        }
        return out
    }

    fun hasChanges(cover: CoverChange): Boolean = changedFields().isNotEmpty() || cover != CoverChange.Keep

    companion object {
        /**
         * Values come from the database (design doc 5.4, Flow B step 1). Album and album artist live on the
         * album row, so a file that has an album artist but no album shows it blank here.
         * A song with no title tag shows its file-name title, but that is only written if edited.
         */
        fun from(songs: List<SongEntity>, albums: Map<Long, AlbumEntity>): EditorForm {
            require(songs.isNotEmpty())
            fun field(value: (SongEntity) -> String?): FieldState {
                val distinct = songs.map { value(it).orEmpty() }.distinct()
                return if (distinct.size == 1) FieldState(distinct.single(), mixed = false) else FieldState("", mixed = true)
            }
            return EditorForm(
                batch = songs.size > 1,
                fields = mapOf(
                    TagField.Title to field { it.title },
                    TagField.Artist to field { it.artistRaw },
                    TagField.Album to field { it.albumId?.let(albums::get)?.title },
                    TagField.AlbumArtist to field { it.albumId?.let(albums::get)?.albumArtist },
                    TagField.Genre to field { it.genreRaw },
                    TagField.Year to field { it.year?.toString() },
                    TagField.TrackNo to field { it.trackNo?.toString() },
                    TagField.DiscNo to field { it.discNo?.toString() },
                ),
            )
        }
    }
}

/** Live chips and autocomplete for the comma-separated Artist and Genre fields. A display aid only: nothing is validated. */
object EntityTextTools {

    data class Chip(val name: String, val isNew: Boolean)

    /** How the text will split (same resolver the scan uses). [isNew] means no existing entity has that key. */
    fun chips(text: String, existingKeys: Set<String>): List<Chip> =
        EntityResolver.resolveList(text).map { Chip(it.name, it.key !in existingKeys) }

    fun currentToken(text: String): String = text.substringAfterLast(',').trim()

    /** Existing names containing the token being typed, excluding names already in the field. */
    fun suggestions(text: String, candidates: List<String>, limit: Int = 5): List<String> {
        val token = currentToken(text)
        if (token.isEmpty()) return emptyList()
        val folded = fold(token)
        val used = EntityResolver.resolveList(text.substringBeforeLast(',', "")).map { it.key }.toSet()
        return candidates.asSequence()
            .filter { it != token }
            .filter { fold(it).contains(folded) }
            .filter { name -> EntityResolver.resolveList(name).firstOrNull()?.key?.let { it !in used } ?: false }
            .sortedWith(compareBy({ !fold(it).startsWith(folded) }, { fold(it) }))
            .take(limit)
            .toList()
    }

    /** Replaces the token being typed with [suggestion], keeping what came before it. */
    fun applySuggestion(text: String, suggestion: String): String {
        val head = text.substringBeforeLast(',', "").trimEnd()
        return if (head.isBlank()) suggestion else "$head, $suggestion"
    }

    private fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)
}
