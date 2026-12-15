package com.veritas.musicplayer.common

sealed interface NameCheck {
    data class Ok(val name: String) : NameCheck
    data object Empty : NameCheck
    data object TooLong : NameCheck
    data object Taken : NameCheck
}

object NameRules {
    const val MAX_LENGTH = 40
    private val WHITESPACE = Regex("\\s+")

    fun normalize(raw: String): String = raw.trim().replace(WHITESPACE, " ")

    /** Checks run in this order: empty, too long, taken. [existing] is compared case-insensitively. */
    fun check(raw: String, existing: Iterable<String>): NameCheck {
        val name = normalize(raw)
        if (name.isEmpty()) return NameCheck.Empty
        if (name.length > MAX_LENGTH) return NameCheck.TooLong
        if (existing.any { it.equals(name, ignoreCase = true) }) return NameCheck.Taken
        return NameCheck.Ok(name)
    }
}