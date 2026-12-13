package app.swipesort.domain

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionEngineTest {

    private val store = InMemoryDecisionStore()
    private val engine = DecisionEngine(store, FakeClock())

    @Test
    fun `right swipe keeps immediately without queuing`() = runTest {
        val d = engine.record(item(1), SwipeDirection.RIGHT, ALBUMS)
        assertEquals(DecisionType.KEEP, d.type)
        assertEquals(DecisionStatus.DONE, d.status)
        assertTrue(engine.pendingTrash().isEmpty())
        assertTrue(engine.pendingMoves().isEmpty())
        assertEquals(setOf(1L), engine.decidedIds())
    }

    @Test
    fun `left swipe queues for trash`() = runTest {
        engine.record(item(2), SwipeDirection.LEFT, ALBUMS)
        assertEquals(listOf(2L), engine.pendingTrash().map { it.mediaId })
        assertEquals(DecisionStatus.PENDING, store.get(2)!!.status)
    }

    @Test
    fun `up and down queue moves to the configured albums`() = runTest {
        engine.record(item(3), SwipeDirection.UP, ALBUMS)
        engine.record(item(4), SwipeDirection.DOWN, ALBUMS)
        val moves = engine.pendingMoves().associate { it.mediaId to it.targetPath }
        assertEquals(mapOf(3L to "Pictures/Best/", 4L to "Pictures/Family/"), moves)
    }

    @Test(expected = DecisionEngine.AlbumNotConfiguredException::class)
    fun `swiping to an unset album is refused`() = runTest {
        engine.record(item(5), SwipeDirection.UP, AlbumConfig(up = null, down = null))
    }

    @Test
    fun `canSwipe blocks only unset albums`() {
        val none = AlbumConfig(null, Album("Pictures/X/"))
        assertTrue(engine.canSwipe(SwipeDirection.LEFT, none))
        assertTrue(engine.canSwipe(SwipeDirection.RIGHT, none))
        assertFalse(engine.canSwipe(SwipeDirection.UP, none))
        assertTrue(engine.canSwipe(SwipeDirection.DOWN, none))
    }

    @Test
    fun `rescue turns a pending trash item into keep`() = runTest {
        engine.record(item(6), SwipeDirection.LEFT, ALBUMS)
        assertTrue(engine.rescue(6))
        val d = store.get(6)!!
        assertEquals(DecisionType.KEEP, d.type)
        assertEquals(DecisionStatus.DONE, d.status)
        assertTrue(engine.pendingTrash().isEmpty())
        // Still decided, so it never comes back into the stack.
        assertTrue(6L in engine.decidedIds())
    }

    @Test
    fun `rescue ignores items that are not pending trash`() = runTest {
        engine.record(item(7), SwipeDirection.UP, ALBUMS)
        assertFalse(engine.rescue(7))
        assertFalse(engine.rescue(999))
        assertEquals(DecisionType.MOVE, store.get(7)!!.type)
    }

    @Test
    fun `re-deciding the same photo replaces the old decision`() = runTest {
        engine.record(item(8), SwipeDirection.LEFT, ALBUMS)
        engine.record(item(8), SwipeDirection.UP, ALBUMS)
        assertTrue(engine.pendingTrash().isEmpty())
        assertEquals(listOf(8L), engine.pendingMoves().map { it.mediaId })
    }

    @Test
    fun `queues survive a process restart`() = runTest {
        // The store outlives the process (Room on disk); engines are recreated after a kill.
        val persistent = InMemoryDecisionStore()
        DecisionEngine(persistent, FakeClock()).apply {
            record(item(10), SwipeDirection.LEFT, ALBUMS)
            record(item(11), SwipeDirection.RIGHT, ALBUMS)
            record(item(12), SwipeDirection.DOWN, ALBUMS)
        }
        // ... process killed here ...
        val restarted = DecisionEngine(persistent, FakeClock())
        assertEquals(listOf(10L), restarted.pendingTrash().map { it.mediaId })
        assertEquals(listOf(12L), restarted.pendingMoves().map { it.mediaId })
        assertEquals(setOf(10L, 11L, 12L), restarted.decidedIds())

        // Sorted photos don't come back into the stack.
        val index = (9L..13L).map { MediaIndexEntry(it, "external_primary", it, "DCIM/Camera/") }
        val stack = StackBuilder.build(index, restarted.decidedIds(), ALBUMS.paths)
        assertEquals(listOf(9L, 13L), stack.map { it.id })
    }

    @Test
    fun `pending queues keep swipe order`() = runTest {
        listOf(30L, 20L, 40L).forEach { engine.record(item(it), SwipeDirection.LEFT, ALBUMS) }
        assertEquals(listOf(30L, 20L, 40L), engine.pendingTrash().map { it.mediaId })
    }

    @Test
    fun `nothing pending after keep`() = runTest {
        engine.record(item(50), SwipeDirection.RIGHT, ALBUMS)
        assertNull(engine.pendingTrash().firstOrNull())
    }
}
