package app.swipesort.domain

/**
 * Turns swipes into persisted decisions. Every call writes through to the [DecisionStore] immediately,
 * so nothing is lost if the process is killed.
 *
 * - RIGHT: KEEP, done straight away (no file change).
 * - LEFT: TRASH, pending until the end-of-session trash request.
 * - UP / DOWN: MOVE to the configured album, pending until the end-of-session write request.
 */
class DecisionEngine(
    private val store: DecisionStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    class AlbumNotConfiguredException(direction: SwipeDirection) :
        IllegalStateException("No album configured for $direction")

    fun canSwipe(direction: SwipeDirection, albums: AlbumConfig): Boolean = when (direction) {
        SwipeDirection.LEFT, SwipeDirection.RIGHT -> true
        SwipeDirection.UP, SwipeDirection.DOWN -> albums.forDirection(direction) != null
    }

    suspend fun record(item: MediaItem, direction: SwipeDirection, albums: AlbumConfig): Decision {
        val now = clock()
        val base = Decision(
            mediaId = item.id,
            type = DecisionType.KEEP,
            status = DecisionStatus.DONE,
            decidedAt = now,
            uri = item.uri,
            displayName = item.displayName,
            sizeBytes = item.sizeBytes,
            volume = item.volume,
            sourcePath = item.relativePath,
        )
        val decision = when (direction) {
            SwipeDirection.RIGHT -> base.copy(completedAt = now)
            SwipeDirection.LEFT -> base.copy(type = DecisionType.TRASH, status = DecisionStatus.PENDING)
            SwipeDirection.UP, SwipeDirection.DOWN -> {
                val album = albums.forDirection(direction) ?: throw AlbumNotConfiguredException(direction)
                base.copy(type = DecisionType.MOVE, status = DecisionStatus.PENDING, targetPath = album.relativePath)
            }
        }
        store.upsert(decision)
        return decision
    }

    /** Review-grid rescue: a pending trash item becomes KEEP. Returns false if there was nothing to rescue. */
    suspend fun rescue(mediaId: Long): Boolean {
        val d = store.get(mediaId) ?: return false
        if (d.type != DecisionType.TRASH || d.status != DecisionStatus.PENDING) return false
        val now = clock()
        store.upsert(d.copy(type = DecisionType.KEEP, status = DecisionStatus.DONE, completedAt = now))
        return true
    }

    suspend fun decidedIds(): Set<Long> = store.decidedIds()
    suspend fun pendingTrash(): List<Decision> = store.pending(DecisionType.TRASH)
    suspend fun pendingMoves(): List<Decision> = store.pending(DecisionType.MOVE)
}
