package app.swipesort.domain

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Simulates MediaStore: which ids exist, which are trashed, and what a move does. */
private class FakeGateway(existing: Collection<Long>) : MediaGateway {
    val existing = existing.toMutableSet()
    val trashed = mutableSetOf<Long>()
    val locations = mutableMapOf<Long, String>()
    val failMoves = mutableSetOf<Long>()
    var verifyTrash = true
    var moveCalls = 0
    val copies = mutableMapOf<Long, String>() // id -> album of the copy

    /** Ids Android refuses to move ("Changing ownership"), even though their path looked movable. */
    val ownershipRefused = mutableSetOf<Long>()

    override suspend fun existingIds(ids: Collection<Long>) = ids.filter { it in existing && it !in trashed }.toSet()

    override suspend fun move(batch: List<Decision>): Map<Long, MoveOutcome> {
        moveCalls++
        return batch.associate { d ->
            d.mediaId to when {
                d.mediaId !in existing -> MoveOutcome.NotFound
                d.mediaId in failMoves -> MoveOutcome.Failed("boom")
                d.mediaId in ownershipRefused -> copyOne(d)
                else -> {
                    locations[d.mediaId] = d.targetPath!!
                    MoveOutcome.Moved(d.displayName, d.targetPath)
                }
            }
        }
    }

    override suspend fun copy(batch: List<Decision>): Map<Long, MoveOutcome> =
        batch.associate { d -> d.mediaId to if (d.mediaId !in existing) MoveOutcome.NotFound else copyOne(d) }

    private fun copyOne(d: Decision): MoveOutcome {
        copies[d.mediaId] = d.targetPath!!
        return MoveOutcome.Copied(d.displayName, d.targetPath, "content://copy/${d.mediaId}")
    }

    override suspend fun trashedIds(ids: Collection<Long>): Set<Long>? =
        if (verifyTrash) ids.filter { it in trashed }.toSet() else null

    /** What the system does when the user confirms the trash dialog. */
    fun systemTrashes(ids: Collection<Long>) {
        trashed += ids.filter { it in existing }
    }
}

class SessionApplierTest {

    private val clock = FakeClock()
    private val store = InMemoryDecisionStore()
    private val engine = DecisionEngine(store, clock)

    private suspend fun swipe(id: Long, dir: SwipeDirection, size: Long = 1_000_000L, path: String = "DCIM/Camera/") =
        engine.record(item(id, size, path), dir, ALBUMS)

    private val whatsApp = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"

    @Test
    fun `happy path moves and trashes and frees bytes`() = runTest {
        swipe(1, SwipeDirection.UP); swipe(2, SwipeDirection.DOWN)
        swipe(3, SwipeDirection.LEFT, 2_000_000); swipe(4, SwipeDirection.LEFT, 3_000_000)
        val gw = FakeGateway(listOf(1, 2, 3, 4))
        val applier = SessionApplier(store, gw, clock)

        val plan = applier.prepare()
        assertEquals(1, plan.moveBatches.size)
        assertEquals(1, applier.trashBatches().size)

        val mr = applier.applyMoves(plan.moveBatches[0], granted = true)
        assertEquals(MoveReport(moved = 2, failed = 0, dropped = 0, cancelled = false), mr)
        assertEquals("Pictures/Best/", gw.locations[1])
        assertEquals("Pictures/Family/", gw.locations[2])

        val batch = applier.trashBatches()[0]
        gw.systemTrashes(listOf(3, 4))
        val tr = applier.applyTrash(batch, granted = true)
        assertEquals(2, tr.trashed)
        assertEquals(5_000_000L, tr.freedBytes)

        assertTrue(engine.pendingMoves().isEmpty())
        assertTrue(engine.pendingTrash().isEmpty())
        assertTrue(store.all().all { it.status == DecisionStatus.DONE })
    }

    @Test
    fun `cancelled write dialog keeps moves queued`() = runTest {
        swipe(1, SwipeDirection.UP)
        val gw = FakeGateway(listOf(1))
        val applier = SessionApplier(store, gw, clock)
        val plan = applier.prepare()
        val r = applier.applyMoves(plan.moveBatches[0], granted = false)
        assertTrue(r.cancelled)
        assertEquals(0, gw.moveCalls) // nothing touched without consent
        assertEquals(listOf(1L), engine.pendingMoves().map { it.mediaId })
        // Next session offers it again.
        assertEquals(1, SessionApplier(store, gw, clock).prepare().moveBatches.single().size)
    }

    @Test
    fun `cancelled trash dialog keeps items queued and frees nothing`() = runTest {
        swipe(5, SwipeDirection.LEFT)
        val gw = FakeGateway(listOf(5))
        val applier = SessionApplier(store, gw, clock)
        val r = applier.applyTrash(applier.prepare().let { applier.trashBatches()[0] }, granted = false)
        assertTrue(r.cancelled)
        assertEquals(0L, r.freedBytes)
        assertEquals(listOf(5L), engine.pendingTrash().map { it.mediaId })
    }

    @Test
    fun `queued photos deleted elsewhere are dropped silently`() = runTest {
        swipe(1, SwipeDirection.LEFT); swipe(2, SwipeDirection.LEFT); swipe(3, SwipeDirection.UP)
        val gw = FakeGateway(listOf(2)) // 1 and 3 were deleted in another app
        val applier = SessionApplier(store, gw, clock)
        val plan = applier.prepare()
        assertEquals(2, plan.dropped)
        assertEquals(listOf(2L), applier.trashBatches().flatten().map { it.mediaId })
        assertTrue(plan.moveBatches.isEmpty())
        assertEquals(setOf(2L), store.decidedIds())
    }

    @Test
    fun `item vanishing between plan and move is dropped, failures stay queued`() = runTest {
        swipe(1, SwipeDirection.UP); swipe(2, SwipeDirection.UP); swipe(3, SwipeDirection.UP)
        val gw = FakeGateway(listOf(1, 2, 3))
        val applier = SessionApplier(store, gw, clock)
        val plan = applier.prepare()
        gw.existing.remove(2)
        gw.failMoves += 3
        val r = applier.applyMoves(plan.moveBatches[0], granted = true)
        assertEquals(MoveReport(moved = 1, failed = 1, dropped = 1, cancelled = false, errors = listOf("boom")), r)
        assertEquals(listOf(3L), engine.pendingMoves().map { it.mediaId })
        assertFalse(2L in store.decidedIds())
    }

    @Test
    fun `only confirmed trashed items count as freed`() = runTest {
        swipe(1, SwipeDirection.LEFT, 10); swipe(2, SwipeDirection.LEFT, 20); swipe(3, SwipeDirection.LEFT, 40)
        val gw = FakeGateway(listOf(1, 2, 3))
        val applier = SessionApplier(store, gw, clock)
        applier.prepare()
        val batch = applier.trashBatches()[0]
        gw.systemTrashes(listOf(1))
        gw.existing.remove(3) // deleted permanently by someone else meanwhile
        val r = applier.applyTrash(batch, granted = true)
        assertEquals(1, r.trashed)
        assertEquals(10L, r.freedBytes)
        assertEquals(1, r.dropped)
        assertEquals(1, r.stillPending)
        assertEquals(listOf(2L), engine.pendingTrash().map { it.mediaId })
    }

    @Test
    fun `without verification the dialog result is trusted`() = runTest {
        swipe(1, SwipeDirection.LEFT, 7)
        val gw = FakeGateway(listOf(1)).apply { verifyTrash = false }
        val applier = SessionApplier(store, gw, clock)
        val r = applier.applyTrash(applier.prepare().let { applier.trashBatches()[0] }, granted = true)
        assertEquals(1, r.trashed)
        assertEquals(7L, r.freedBytes)
    }

    @Test
    fun `rescued photos are not trashed`() = runTest {
        swipe(1, SwipeDirection.LEFT); swipe(2, SwipeDirection.LEFT)
        engine.rescue(1)
        val applier = SessionApplier(store, FakeGateway(listOf(1, 2)), clock)
        applier.prepare()
        assertEquals(listOf(2L), applier.trashBatches().flatten().map { it.mediaId })
        assertEquals(DecisionType.KEEP, store.get(1)!!.type)
    }

    @Test
    fun `kill after granting but before recording resumes cleanly next session`() = runTest {
        swipe(1, SwipeDirection.UP)
        val gw = FakeGateway(listOf(1))
        val plan = SessionApplier(store, gw, clock).prepare()
        // The system moved the file, then the process died before markMoved was written.
        gw.move(plan.moveBatches[0])
        assertEquals(listOf(1L), engine.pendingMoves().map { it.mediaId })

        // Fresh process, fresh objects, same store.
        val again = SessionApplier(store, gw, clock)
        val r = again.applyMoves(again.prepare().moveBatches[0], granted = true)
        assertEquals(1, r.moved)
        assertTrue(engine.pendingMoves().isEmpty())
    }

    @Test
    fun `large queues are split into batches`() = runTest {
        (1L..25L).forEach { swipe(it, SwipeDirection.LEFT) }
        val applier = SessionApplier(store, FakeGateway((1L..25L).toList()), clock, batchSize = 10)
        applier.prepare()
        assertEquals(listOf(10, 10, 5), applier.trashBatches().map { it.size })
    }

    @Test
    fun `empty session has an empty plan`() = runTest {
        swipe(1, SwipeDirection.RIGHT)
        assertTrue(SessionApplier(store, FakeGateway(listOf(1)), clock).prepare().isEmpty)
    }

    @Test
    fun `whatsapp photos are copied and their original goes to the trash`() = runTest {
        swipe(1, SwipeDirection.UP, path = whatsApp); swipe(2, SwipeDirection.UP); swipe(3, SwipeDirection.LEFT, 5)
        val gw = FakeGateway(listOf(1, 2, 3))
        val applier = SessionApplier(store, gw, clock)
        val plan = applier.prepare()
        assertEquals(listOf(2L), plan.moveBatches.flatten().map { it.mediaId }) // no write request for 1
        assertEquals(listOf(1L), plan.copies.map { it.mediaId })

        applier.applyMoves(plan.moveBatches[0], granted = true)
        val cr = applier.applyCopies(plan.copies)
        assertEquals(1, cr.copied)
        assertEquals("Pictures/Best/", gw.copies[1])
        assertEquals("content://copy/1", store.get(1)!!.copyUri)
        assertEquals(DecisionStatus.PENDING, store.get(1)!!.status)

        val batch = applier.trashBatches().single()
        assertEquals(setOf(1L, 3L), batch.map { it.mediaId }.toSet())
        gw.systemTrashes(listOf(1, 3))
        val tr = applier.applyTrash(batch, granted = true)
        assertEquals(1, tr.trashed)
        assertEquals(5L, tr.freedBytes) // the copied original frees nothing: its bytes live on in the album
        assertEquals(1, tr.movedViaCopy)
        assertTrue(store.all().all { it.status == DecisionStatus.DONE })
        assertEquals(DecisionType.MOVE, store.get(1)!!.type)
    }

    @Test
    fun `cancelled trash after a copy keeps the original queued without copying again`() = runTest {
        swipe(1, SwipeDirection.DOWN, path = whatsApp)
        val gw = FakeGateway(listOf(1))
        val applier = SessionApplier(store, gw, clock)
        applier.applyCopies(applier.prepare().copies)
        val tr = applier.applyTrash(applier.trashBatches().single(), granted = false)
        assertTrue(tr.cancelled)
        assertEquals(1, tr.copiesAwaitingTrash)
        assertEquals(listOf(1L), engine.pendingMoves().map { it.mediaId })

        // Next session (fresh objects): straight to the trash step, no second copy.
        gw.copies.clear()
        val again = SessionApplier(store, gw, clock)
        val plan = again.prepare()
        assertTrue(plan.copies.isEmpty() && plan.moveBatches.isEmpty())
        assertTrue(plan.hasTrash)
        val batch = again.trashBatches().single()
        gw.systemTrashes(listOf(1))
        assertEquals(1, again.applyTrash(batch, granted = true).movedViaCopy)
        assertTrue(gw.copies.isEmpty())
        assertTrue(engine.pendingMoves().isEmpty())
    }

    @Test
    fun `copied photo whose original vanished counts as moved`() = runTest {
        swipe(1, SwipeDirection.UP, path = whatsApp)
        val gw = FakeGateway(listOf(1))
        val applier = SessionApplier(store, gw, clock)
        applier.applyCopies(applier.prepare().copies)
        gw.existing.remove(1) // the user deleted the original in WhatsApp
        val plan = SessionApplier(store, gw, clock).prepare()
        assertTrue(plan.isEmpty)
        assertEquals(0, plan.dropped)
        assertEquals(DecisionStatus.DONE, store.get(1)!!.status)
        assertEquals(DecisionType.MOVE, store.get(1)!!.type)
    }

    @Test
    fun `ownership refusal during a move falls back to a copy`() = runTest {
        swipe(1, SwipeDirection.UP)
        val gw = FakeGateway(listOf(1)).apply { ownershipRefused += 1 }
        val applier = SessionApplier(store, gw, clock)
        val r = applier.applyMoves(applier.prepare().moveBatches.single(), granted = true)
        assertEquals(1, r.copied)
        assertEquals(0, r.failed)
        assertEquals(listOf(1L), applier.trashBatches().flatten().map { it.mediaId })
    }
}
