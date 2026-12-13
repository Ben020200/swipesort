package app.swipesort.domain

/** MediaStore operations the end-of-session flow needs. Implemented by MediaRepository, faked in tests. */
interface MediaGateway {
    /** Ids among [ids] that still exist and are not trashed. */
    suspend fun existingIds(ids: Collection<Long>): Set<Long>

    /** Moves every item of [batch] to its targetPath. Called only after the user granted write access. */
    suspend fun move(batch: List<Decision>): Map<Long, MoveOutcome>

    /** Ids among [ids] that are now in the system trash, or null if that can't be checked. */
    suspend fun trashedIds(ids: Collection<Long>): Set<Long>?
}

sealed interface MoveOutcome {
    data class Moved(val displayName: String, val relativePath: String) : MoveOutcome
    data object NotFound : MoveOutcome
    data class Failed(val reason: String) : MoveOutcome
}

data class MoveReport(
    val moved: Int,
    val failed: Int,
    val dropped: Int,
    val cancelled: Boolean,
    /** Distinct failure reasons, for showing the user why a move didn't happen. */
    val errors: List<String> = emptyList(),
)

data class TrashReport(
    val trashed: Int,
    val freedBytes: Long,
    val dropped: Int,
    val stillPending: Int,
    val cancelled: Boolean,
)

/**
 * End-of-session logic, independent of Android UI:
 *
 * 1. [prepare] silently drops queued items that no longer exist (deleted elsewhere) and splits the rest
 *    into batches, each of which becomes one system dialog.
 * 2. After the write-request dialog, [applyMoves] performs the moves (or keeps everything queued if the
 *    dialog was cancelled).
 * 3. After the trash-request dialog, [applyTrash] marks confirmed items as done (or keeps them queued).
 *
 * Because every state change is written to the [DecisionStore] right away, a kill at any point leaves the
 * queue consistent: anything not confirmed is still PENDING and comes back in the next session.
 */
class SessionApplier(
    private val store: DecisionStore,
    private val gateway: MediaGateway,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Max items per system dialog. Keeps the PendingIntent well below Binder transaction limits. */
    private val batchSize: Int = DEFAULT_BATCH,
) {
    data class Plan(val moveBatches: List<List<Decision>>, val trashBatches: List<List<Decision>>, val dropped: Int) {
        val isEmpty get() = moveBatches.isEmpty() && trashBatches.isEmpty()
    }

    suspend fun prepare(): Plan {
        val moves = store.pending(DecisionType.MOVE)
        val trash = store.pending(DecisionType.TRASH)
        val all = (moves + trash).map { it.mediaId }
        val existing = if (all.isEmpty()) emptySet() else gateway.existingIds(all)
        val missing = all.filterNot { it in existing }
        if (missing.isNotEmpty()) store.delete(missing)
        return Plan(
            moveBatches = moves.filter { it.mediaId in existing }.chunked(batchSize),
            trashBatches = trash.filter { it.mediaId in existing }.chunked(batchSize),
            dropped = missing.size,
        )
    }

    suspend fun applyMoves(batch: List<Decision>, granted: Boolean): MoveReport {
        if (!granted || batch.isEmpty()) return MoveReport(0, 0, 0, cancelled = !granted)
        val outcomes = gateway.move(batch)
        var moved = 0
        var failed = 0
        val errors = linkedSetOf<String>()
        val dropped = mutableListOf<Long>()
        val now = clock()
        for (d in batch) {
            when (val o = outcomes[d.mediaId] ?: MoveOutcome.Failed("no result")) {
                is MoveOutcome.Moved -> {
                    store.markMoved(d.mediaId, o.displayName, o.relativePath, now)
                    moved++
                }
                MoveOutcome.NotFound -> dropped += d.mediaId
                is MoveOutcome.Failed -> { // stays PENDING, retried next session
                    failed++
                    errors += o.reason
                }
            }
        }
        if (dropped.isNotEmpty()) store.delete(dropped)
        return MoveReport(moved, failed, dropped.size, cancelled = false, errors = errors.toList())
    }

    suspend fun applyTrash(batch: List<Decision>, granted: Boolean): TrashReport {
        if (!granted || batch.isEmpty()) return TrashReport(0, 0, 0, batch.size, cancelled = !granted)
        val ids = batch.map { it.mediaId }
        // Trust the dialog result, but verify where possible: only confirmed items count as freed.
        val trashed = gateway.trashedIds(ids) ?: ids.toSet()
        store.markDone(trashed, clock())
        val notTrashed = ids.filterNot { it in trashed }
        val stillThere = if (notTrashed.isEmpty()) emptySet() else gateway.existingIds(notTrashed)
        val gone = notTrashed.filterNot { it in stillThere }
        if (gone.isNotEmpty()) store.delete(gone)
        return TrashReport(
            trashed = trashed.size,
            freedBytes = batch.filter { it.mediaId in trashed }.sumOf { it.sizeBytes },
            dropped = gone.size,
            stillPending = stillThere.size,
            cancelled = false,
        )
    }

    companion object {
        const val DEFAULT_BATCH = 1000
    }
}
