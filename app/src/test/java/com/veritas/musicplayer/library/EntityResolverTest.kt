package com.veritas.musicplayer.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class EntityResolverTest {

    @Test
    fun resolveList_splitsTrimsCollapsesSpacesAndDropsEmpty() {
        val resolved = EntityResolver.resolveList("  Drake ,  ,  Bad   Bunny , ")
        assertEquals(2, resolved.size)
        assertEquals("Drake", resolved[0].name)
        assertEquals("drake", resolved[0].key)
        assertEquals(0, resolved[0].position)
        assertEquals("Bad Bunny", resolved[1].name)
        assertEquals("bad bunny", resolved[1].key)
        assertEquals(1, resolved[1].position)
    }

    @Test
    fun resolveList_deduplicatesCaseInsensitivelyKeepingFirstPosition() {
        val resolved = EntityResolver.resolveList("Drake, Bad Bunny, drake, BAD BUNNY")
        assertEquals(2, resolved.size)
        assertEquals("Drake", resolved[0].name)
        assertEquals(0, resolved[0].position)
        assertEquals("Bad Bunny", resolved[1].name)
        assertEquals(1, resolved[1].position)
    }

    @Test
    fun resolveList_normalizesNfcWithoutFoldingAccents() {
        val nfdBeyonce = "Beyonc\u0065\u0301"
        val nfcBeyonce = "Beyonc\u00e9"
        val plainBeyonce = "Beyonce"

        val nfdResolved = EntityResolver.resolveList(nfdBeyonce).single()
        val nfcResolved = EntityResolver.resolveList(nfcBeyonce).single()
        val plainResolved = EntityResolver.resolveList(plainBeyonce).single()

        assertEquals(nfcResolved.key, nfdResolved.key)
        assertNotEquals(plainResolved.key, nfcResolved.key)
    }

    @Test
    fun resolveList_emptyAndBlankReturnEmptyList() {
        assertEquals(emptyList<ResolvedEntity>(), EntityResolver.resolveList(null))
        assertEquals(emptyList<ResolvedEntity>(), EntityResolver.resolveList(""))
        assertEquals(emptyList<ResolvedEntity>(), EntityResolver.resolveList(" , , "))
    }

    @Test
    fun albumKey_usesAlbumArtistWhenPresentElseFolder() {
        val withArtist1 = EntityResolver.albumKey("Greatest Hits", "Queen", "/Music/A")
        val withArtist2 = EntityResolver.albumKey("greatest hits", "queen", "/Music/B")
        assertEquals(withArtist1, withArtist2)

        val noArtistFolder1 = EntityResolver.albumKey("Greatest Hits", null, "/Music/A")
        val noArtistFolder2 = EntityResolver.albumKey("Greatest Hits", "", "/Music/B")
        assertNotEquals(noArtistFolder1, noArtistFolder2)
        assertNotEquals(withArtist1, noArtistFolder1)
    }

    @Test
    fun searchText_foldsAccentsAndSortKeyPreservesThem() {
        val search = EntityResolver.searchText("Beyoncé", "  Café  Tacvba ")
        assertEquals("beyonce cafe tacvba", search)

        val sort = EntityResolver.sortKey("  Beyoncé  ")
        assertEquals("beyoncé", sort)
    }

    @Test
    fun sortKey_stripsLeadingTheOnlyWhenSomethingRemains() {
        assertEquals("weeknd", EntityResolver.sortKey("The Weeknd"))
        assertEquals("doors", EntityResolver.sortKey("  the   Doors "))
        assertEquals("the", EntityResolver.sortKey("The"))
        assertEquals("the", EntityResolver.sortKey("The   "))
        assertEquals("there", EntityResolver.sortKey("There"))

        val artist = EntityResolver.resolveList("The Weeknd").single()
        assertEquals("the weeknd", artist.key)
        assertEquals("weeknd", artist.sortKey)
        assertEquals("The Weeknd", artist.name)
    }

    @Test
    fun escapeLike_escapesSqlWildcards() {
        assertEquals("100\\%\\_\\\\test", EntityResolver.escapeLike("100%_\\test"))
    }
}
