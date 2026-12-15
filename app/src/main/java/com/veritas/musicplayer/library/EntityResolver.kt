package com.veritas.musicplayer.library

import java.text.Normalizer
import java.util.Locale

data class ResolvedEntity(
    val name: String,
    val key: String,
    val position: Int,
    val searchText: String,
    val sortKey: String,
)

/**
 * Pure entity resolution, normalization, search, and sort-key rules (Section 5.1.3, C4).
 */
object EntityResolver {
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")

    /**
     * Splits a comma-separated artist or genre tag string into distinct entities,
     * preserving first-seen display name and 0-based position.
     */
    fun resolveList(raw: String?): List<ResolvedEntity> {
        if (raw.isNullOrBlank()) return emptyList()
        val seenKeys = HashSet<String>()
        val result = ArrayList<ResolvedEntity>()
        var position = 0

        for (part in raw.split(',')) {
            val cleaned = collapseSpaces(part)
            if (cleaned.isEmpty()) continue
            val nfc = Normalizer.normalize(cleaned, Normalizer.Form.NFC)
            val key = nfc.lowercase(Locale.ROOT)
            if (seenKeys.add(key)) {
                result.add(
                    ResolvedEntity(
                        name = nfc,
                        key = key,
                        position = position++,
                        searchText = searchText(nfc),
                        sortKey = sortKey(nfc),
                    ),
                )
            }
        }
        return result
    }

    /**
     * Locale-independent lowercase of trimmed, space-collapsed, NFC-normalized text.
     * Accents are preserved (e.g., "Beyoncé" != "Beyonce").
     */
    fun normalizeKey(text: String): String {
        val cleaned = collapseSpaces(text)
        return Normalizer.normalize(cleaned, Normalizer.Form.NFC).lowercase(Locale.ROOT)
    }

    /**
     * Album key: normalized title + album artist, or normalized title + folder when album artist is empty.
     */
    fun albumKey(title: String, albumArtist: String?, folder: String): String {
        val titleKey = normalizeKey(title)
        val artistCleaned = albumArtist?.let(::collapseSpaces).orEmpty()
        return if (artistCleaned.isNotEmpty()) {
            "$titleKey\u0000artist:${normalizeKey(artistCleaned)}"
        } else {
            val folderNfc = Normalizer.normalize(folder.trim(), Normalizer.Form.NFC)
            "$titleKey\u0000folder:$folderNfc"
        }
    }

    /**
     * Lowercased, NFC-normalized, accent-folded concatenation for search_text (C4).
     */
    fun searchText(vararg parts: String?): String {
        return parts
            .asSequence()
            .filterNotNull()
            .map(::foldAccentsForSearch)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }

    /**
     * Lowercased, NFC-normalized sort_key (C4), stripping a leading "The " when something
     * remains after it (Visual Design Section 4.1 / Section 9). Accents are not folded.
     */
    fun sortKey(text: String): String {
        val normalized = normalizeKey(text)
        return if (normalized.startsWith("the ") && normalized.length > 4) {
            normalized.substring(4)
        } else {
            normalized
        }
    }

    /**
     * Escapes LIKE wildcards (`\`, `%`, `_`) so user search input is matched literally.
     */
    fun escapeLike(query: String): String {
        val folded = foldAccentsForSearch(query)
        val sb = StringBuilder(folded.length)
        for (ch in folded) {
            when (ch) {
                '\\', '%', '_' -> {
                    sb.append('\\')
                    sb.append(ch)
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun foldAccentsForSearch(text: String): String {
        val cleaned = collapseSpaces(text)
        if (cleaned.isEmpty()) return ""
        val nfd = Normalizer.normalize(cleaned, Normalizer.Form.NFD)
        val stripped = COMBINING_MARKS_REGEX.replace(nfd, "")
        return Normalizer.normalize(stripped, Normalizer.Form.NFC).lowercase(Locale.ROOT)
    }

    private fun collapseSpaces(text: String): String =
        text.trim().replace(WHITESPACE_REGEX, " ")
}
