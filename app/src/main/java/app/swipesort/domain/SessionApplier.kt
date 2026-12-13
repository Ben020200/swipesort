package app.swipesort.domain

/** MediaStore operations the end-of-session flow needs. Implemented by MediaRepository, faked in tests. */
interface MediaGateway {
    /** Ids among [ids] that still exist and are not trashed. */
    suspend fun existingIds(ids: Collection<Long>): Set<Long>

    /**
     * Moves every item of [batch] to its targetPath by changing RELATIVE_PATH. Called only after the user
     * granted write access. Falls back to [MoveOutcome.Copied] if Android refuses the move for ownership reasons.
     */
    suspend fun move(batch: List<Decision>): Map<Long, MoveOutcome>

    /** Copies every item of [batch] into its targetPath. Needs no write grant: read access is enough. */
    suspend fun copy(batch: List<Decision>): Map<Long, MoveOutcome>

    /** Ids among [ids] that are now in the system trash, or null if that can't be checked. */
    suspend fun trashedIds(ids: Collection<Long>): Set<Long>?
}

sealed interface MoveOutcome {
    data class Moved(val displayName: String, val relativePath: String) : MoveOutcome

    /** A copy now exists in the album; the original still has to go to the trash. */
    data class Copied(val displayName: String, val relativePath: String, val copyUri: String) : MoveOutcome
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
    /** Copied into the album, original waiting for the trash step. */
    val copied: Int = 0,
)

data class TrashReport(
    val trashed: Int,
    val freedBytes: Long,
    val dropped: Int,
    val stillPending: Int,
    val cancelled: Boolean,
    /** Copy-moves completed because their original went to the trash. */
    val movedViaCopy: Int = 0,
    /** Copy-moves whose original is still in place because the trash dialog was cancelled. */
    val copiesAwaitingTrash: Int = 0,
)

/**
 * End-of-session logic, independent of Android UI:
 *
 * 1. [prepare] silently drops queued items that no longer exist (deleted elsewhere) and splits the moves into
 *    direct moves (one write-request dialog per batch) and copy-moves for files Android won't let apps move,
 *    such as WhatsApp images.
 * 2. After the write-request dialog, [applyMoves] performs the direct moves (or keeps them queued if cancelled).
 * 3. [applyCopies] copies the other files into their album. No dialog needed.
 * 4. [trashBatches] = left-swiped photos + originals of copied files. After the trash dialog, [applyTrash]
 *    completes them (or keeps them queued if cancelled; copies are not made twice).
 *
 * Every state change is written to the [DecisionStore] right away, so a kill at any point leaves the queue
 * consistent: anything not confirmed is still PENDING and comes back in the next session.
 */
class SessionApplier(
    private val store: DecisionStore,
    private val gateway: MediaGateway,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Max items per system dialog. Keeps the PendingIntent well below Binder transaction limits. */
    private val batchSize: Int = DEFAULT_BATCH,
) {
    data class Plan(
        val moveBatches: List<List<Decision>>,
        val copies: List<Decision>,
        val hasTrash: Boolean,
        val dropped: Int,
    ) {
        val isEmpty get() = moveBatches.isEmpty() && copies.isEmpty() && !hasTrash
    }

    suspend fun prepare(): Plan {
        val moves = store.pending(DecisionType.MOVE)
        val trash = store.pending(DecisionType.TRASH)
        val all = (moves + trash).map { it.mediaId }
        val existing = if (all.isEmpty()) emptySet() else gateway.existingIds(all)

        // Gone elsewhere: drop from the queue. A copy-move whose original vanished is simply done.
        val missing = (moves + trash).filterNot { it.mediaId in existing }
        val now = clock()
        missing.filter { it.copyUri != null }.forEach { store.markMoved(it.mediaId, it.displayName, it.targetPath!!, now) }
        missing.filter { it.copyUri == null }.map { it.mediaId }.takeIf { it.isNotEmpty() }?.let { store.delete(it) }

        val toMove = moves.filter { it.mediaId in existing && it.copyUri == null }
        val (copies, direct) = toMove.partition { MoveRules.requiresCopy(it.sourcePath) }
        return Plan(
            moveBatches = direct.chunked(batchSize),
            copies = copies,
            hasTrash = trash.any { it.mediaId in existing } || moves.any { it.mediaId in existing && it.copyUri != null },
            dropped = missing.count { it.copyUri == null },
        )
    }

    suspend fun applyMoves(batch: List<Decision>, granted: Boolean): MoveReport {
        if (!granted || batch.isEmpty()) return MoveReport(0, 0, 0, cancelled = !granted)
        return record(batch, gateway.move(batch))
    }

    suspend fun applyCopies(batch: List<Decision>): MoveReport {
        if (batch.isEmpty()) return MoveReport(0, 0, 0, cancelled = false)
        return record(batch, gateway.copy(batch))
    }

    private suspend fun record(batch: List<Decision>, outcomes: Map<Long, MoveOutcome>): MoveReport {
        var moved = 0
        var copied = 0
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
                is MoveOutcome.Copied -> {
                    store.markCopied(d.mediaId, o.copyUri, o.displayName, o.relativePath)
                    copied++
                }
                MoveOutcome.NotFound -> dropped += d.mediaId
                is MoveOutcome.Failed -> { // stays PENDING, retried next session
                    failed++
                    errors += o.reason
                }
            }
        }
        if (dropped.isNotEmpty()) store.delete(dropped)
        return MoveReport(moved, failed, dropped.size, cancelled = false, errors = errors.toList(), copied = copied)
    }

    /** Left-swiped photos plus originals of copied files, in dialog-sized batches. */
    suspend fun trashBatches(): List<List<Decision>> {
        val items = store.pending(DecisionType.TRASH) +
            store.pending(DecisionType.MOVE).filter { it.copyUri != null }
        if (items.isEmpty()) return emptyList()
        val existing = gateway.existingIds(items.map { it.mediaId })
        return items.filter { it.mediaId in existing }.chunked(batchSize)
    }

    suspend fun applyTrash(batch: List<Decision>, granted: Boolean): TrashReport {
        val copyMoves = batch.count { it.type == DecisionType.MOVE }
        if (!granted || batch.isEmpty()) {
            return TrashReport(0, 0, 0, batch.size, cancelled = !granted, copiesAwaitingTrash = if (granted) 0 else copyMoves)
        }
        val ids = batch.map { it.mediaId }
        // Trust the dialog result, but verify where possible: only confirmed items count as freed.
        val trashed = gateway.trashedIds(ids) ?: ids.toSet()
        val notTrashed = ids.filterNot { it in trashed }
        val stillThere = if (notTrashed.isEmpty()) emptySet() else gateway.existingIds(notTrashed)
        val now = clock()

        var trashedCount = 0
        var movedViaCopy = 0
        var freed = 0L
        val gone = mutableListOf<Long>()
        for (d in batch) {
            val done = d.mediaId in trashed
            val vanished = !done && d.mediaId !in stillThere
            when {
                d.type == DecisionType.MOVE && (done || vanished) -> {
                    store.markMoved(d.mediaId, d.displayName, d.targetPath!!, now)
                    movedViaCopy++
                }
                done -> {
                    trashedCount++
                    freed += d.sizeBytes
                }
                vanished -> gone += d.mediaId
            }
        }
        store.markDone(batch.filter { it.type == DecisionType.TRASH && it.mediaId in trashed }.map { it.mediaId }, now)
        if (gone.isNotEmpty()) store.delete(gone)
        return TrashReport(
            trashed = trashedCount,
            freedBytes = freed,
            dropped = gone.size,
            stillPending = stillThere.size,
            cancelled = false,
            movedViaCopy = movedViaCopy,
        )
    }

    companion object {
        const val DEFAULT_BATCH = 1000
    }
}
