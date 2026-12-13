package app.swipesort.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumNamesTest {
    @Test
    fun `valid names become Pictures albums`() {
        assertEquals(Album("Pictures/Urlaub 2026/"), AlbumNames.newAlbum("  Urlaub 2026 "))
        assertEquals("Familie_Müller-Fotos", AlbumNames.validate("Familie_Müller-Fotos"))
    }

    @Test
    fun `rejects paths, symbols and blanks`() {
        assertNull(AlbumNames.validate(""))
        assertNull(AlbumNames.validate("   "))
        assertNull(AlbumNames.validate("a/b"))
        assertNull(AlbumNames.validate(".."))
        assertNull(AlbumNames.validate("x".repeat(61)))
    }
}
