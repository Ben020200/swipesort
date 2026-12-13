package app.swipesort.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StackBuilderTest {

    private fun e(id: Long, date: Long, path: String? = "DCIM/Camera/") = MediaIndexEntry(id, "external_primary", date, path)

    @Test
    fun `effective date prefers date taken then modified then added`() {
        assertEquals(5_000L, StackBuilder.effectiveDate(5_000L, 7L, 9L))
        assertEquals(7_000L, StackBuilder.effectiveDate(null, 7L, 9L))
        assertEquals(7_000L, StackBuilder.effectiveDate(0L, 7L, 9L))
        assertEquals(9_000L, StackBuilder.effectiveDate(null, null, 9L))
        assertEquals(0L, StackBuilder.effectiveDate(null, 0L, null))
    }

    @Test
    fun `oldest first with id as tie breaker`() {
        val stack = StackBuilder.build(listOf(e(3, 200), e(1, 300), e(2, 200), e(4, 100)), emptySet(), emptyList())
        assertEquals(listOf(4L, 2L, 3L, 1L), stack.map { it.id })
    }

    @Test
    fun `excludes decided ids and album folders case-insensitively`() {
        val index = listOf(
            e(1, 1), e(2, 2, "Pictures/Best/"), e(3, 3, "pictures/family"), e(4, 4, "Pictures/Best/Sub/"), e(5, 5),
        )
        val stack = StackBuilder.build(index, setOf(5L), listOf("Pictures/Best/", "Pictures/Family/"))
        assertEquals(listOf(1L, 4L), stack.map { it.id })
    }

    @Test
    fun `handles a large library`() {
        val index = (1L..25_000L).map { e(it, 25_000L - it) }
        val decided = (1L..5_000L).toSet()
        val stack = StackBuilder.build(index, decided, emptyList())
        assertEquals(20_000, stack.size)
        assertEquals(25_000L, stack.first().id) // oldest
    }

    @Test
    fun `movable folders are only under DCIM and Pictures and merged by case`() {
        val index = listOf(
            e(1, 1, "DCIM/Camera/"), e(2, 2, "dcim/camera/"), e(3, 3, "Pictures/Screenshots/"),
            e(4, 4, "Download/"), e(5, 5, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"), e(6, 6, null),
        )
        val folders = StackBuilder.movableFolders(index)
        assertEquals(listOf("DCIM/Camera/" to 2, "Pictures/Screenshots/" to 1), folders.map { it.relativePath to it.count })
        assertTrue(StackBuilder.isMovableTarget("Pictures/New/"))
        assertFalse(StackBuilder.isMovableTarget("Download/x/"))
    }

    @Test
    fun `album path normalization`() {
        assertEquals("Pictures/Holidays/", Album.normalize(" Pictures//Holidays "))
        assertEquals("Holidays", Album("Pictures/Holidays/").name)
        assertEquals(null, Album.normalize("  / "))
    }
}
