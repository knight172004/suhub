package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistsTest {
    @Test
    fun createKeepsOrderAndDropsDuplicates() {
        val list = Playlists.create(emptyList(), "  Favorites ", listOf("a", "b", "a", "c"), 100L, "p1")
        assertEquals(1, list.size)
        assertEquals("Favorites", list[0].name)
        assertEquals(listOf("a", "b", "c"), list[0].itemIds)
        assertEquals(100L, list[0].createdAt)
        assertEquals("p1", list[0].id)
    }

    @Test
    fun createIgnoresBlankNameOrNoItems() {
        assertTrue(Playlists.create(emptyList(), "   ", listOf("a"), 1L, "p").isEmpty())
        assertTrue(Playlists.create(emptyList(), "Mix", emptyList(), 1L, "p").isEmpty())
    }

    @Test
    fun renameRemoveAndRemoveItem() {
        val base = listOf(
            Playlist("p1", "Mix", listOf("a", "b", "c"), 1L),
            Playlist("p2", "Drive", listOf("d"), 2L)
        )
        val renamed = Playlists.rename(base, "p1", " Road ")
        assertEquals("Road", renamed.first { it.id == "p1" }.name)
        assertEquals("Mix", base.first { it.id == "p1" }.name)
        assertEquals("Mix", Playlists.rename(base, "p1", "   ").first { it.id == "p1" }.name)
        val removedItem = Playlists.removeItem(base, "p1", "b")
        assertEquals(listOf("a", "c"), removedItem.first { it.id == "p1" }.itemIds)
        assertEquals(listOf("a", "b", "c"), base.first { it.id == "p1" }.itemIds)
        val removed = Playlists.remove(base, "p1")
        assertEquals(listOf("p2"), removed.map { it.id })
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val original = listOf(
            Playlist("p1", "Mix", listOf("a", "b"), 10L),
            Playlist("p2", "Drive", listOf("c"), 20L)
        )
        val decoded = Playlists.decode(Playlists.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun decodeToleratesBadInput() {
        assertTrue(Playlists.decode("not json").isEmpty())
        assertTrue(Playlists.decode("{}").isEmpty())
        val partial = Playlists.decode(
            "[{\"id\":\"p1\",\"name\":\"Mix\",\"items\":[\"a\",\"a\",\"\",\"b\"],\"createdAt\":5},{\"id\":\"\",\"name\":\"Bad\"},{\"id\":\"p2\",\"name\":\"\",\"items\":[]}]"
        )
        assertEquals(1, partial.size)
        assertEquals(listOf("a", "b"), partial[0].itemIds)
        assertEquals(5L, partial[0].createdAt)
    }

    @Test
    fun decodeKeepsEmptyPlaylist() {
        val list = Playlists.decode("[{\"id\":\"p1\",\"name\":\"Empty\",\"items\":[]}]")
        assertEquals(1, list.size)
        assertTrue(list[0].itemIds.isEmpty())
        assertFalse(list[0].name.isBlank())
        assertNull(list.firstOrNull { it.id == "missing" })
    }
}
