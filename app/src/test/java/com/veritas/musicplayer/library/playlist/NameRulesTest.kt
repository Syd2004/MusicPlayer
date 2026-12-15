package com.veritas.musicplayer.library.playlist

import com.veritas.musicplayer.common.NameCheck
import com.veritas.musicplayer.common.NameRules
import com.veritas.musicplayer.sound.normalizePresetName
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertTrue
import org.junit.Test

class NameRulesTest {
    private fun ok(name: String) = NameCheck.Ok(name)

    @Test
    fun trimsAndCollapsesWhitespace() {
        assertEquals(ok("Gym Mix"), NameRules.check("  Gym \t  Mix \n", emptyList()))
    }
    @Test fun emptyAndWhitespaceOnlyAreEmpty() {
        assertEquals(NameCheck.Empty, NameRules.check("", emptyList()))
        assertEquals(NameCheck.Empty, NameRules.check(" \t\n ", emptyList()))
    }
    @Test fun lengthLimitIsFortyAfterNormalizing() {
        assertEquals(ok("a".repeat(40)), NameRules.check("a".repeat(40), emptyList()))
        assertEquals(NameCheck.TooLong, NameRules.check("a".repeat(41), emptyList()))
        // 40 letters with a run of spaces in the middle normalizes to 41 -> too long
        assertEquals(NameCheck.TooLong, NameRules.check("a".repeat(20) + "      " + "a".repeat(20), emptyList()))
        // 39 + 1 space + extra spaces collapse to exactly 40 -> ok
        assertTrue(NameRules.check("a".repeat(19) + "    " + "a".repeat(20), emptyList()) is NameCheck.Ok)
    }
    @Test fun takenIsCaseInsensitive() {
        assertEquals(NameCheck.Taken, NameRules.check("gym", listOf("Gym")))
        assertEquals(NameCheck.Taken, NameRules.check(" GYM ", listOf("Gym")))
    }
    @Test fun otherNamesAreNotTaken() {
        assertEquals(NameRules.check("Run", listOf("Gym")), ok("Run"))
    }
    @Test fun checksRunInOrder() {
        assertEquals(NameCheck.Empty, NameRules.check("  ", listOf("")))
        assertEquals(NameCheck.TooLong, NameRules.check("a".repeat(41), listOf("a".repeat(41))))
    }
    @Test fun normalizePresetNameDelegates() {
        assertEquals("Warm Bass", normalizePresetName("  Warm   Bass "))
    }
}