package com.veritas.musicplayer.ui.search

import com.veritas.musicplayer.ui.components.fastScrollerLetter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchAndScrollerTest {

    @Test
    fun allFilterCapsSectionsAtFiveWhileSpecificFilterShowsAll() {
        val items = (1..8).toList()
        assertEquals(listOf(1, 2, 3, 4, 5), sectionItemsForFilter(items, SearchFilter.ALL))
        assertEquals(items, sectionItemsForFilter(items, SearchFilter.SONGS))
        assertEquals(items, sectionItemsForFilter(items, SearchFilter.ALBUMS))
        assertEquals(listOf(1, 2), sectionItemsForFilter(listOf(1, 2), SearchFilter.ALL))
    }

    @Test
    fun fastScrollerLetterUsesSortKeyRules() {
        assertEquals("W", fastScrollerLetter("The Weeknd"))
        assertEquals("A", fastScrollerLetter("alpha"))
        assertEquals("#", fastScrollerLetter("123 Track"))
        assertNull(fastScrollerLetter("   "))
        assertNull(fastScrollerLetter(null))
    }
}
