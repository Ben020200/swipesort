package app.swipesort.domain

/** Persistence port for decisions. Implemented by Room in the app and by [InMemoryDecisionStore] in tests. */
interface DecisionStore {
    suspend fun upsert(decision: Decision)
    suspend fun get(mediaId: Long): Decision?
    suspend fun decidedIds(): Set<Long>
    suspend fun pending(type: DecisionType): List<Decision>
    suspend fun markDone(ids: Collection<Long>, completedAt: Long)
    suspend fun markMoved(id: Long, newDisplayName: String, newRelativePath: String, completedAt: Long)

    /** Copy made in the album; the decision stays PENDING until the original is trashed. */
    suspend fun markCopied(id: Long, copyUri: String, newDisplayName: String, newRelativePath: String)
    suspend fun delete(ids: Collection<Long>)
}

/** Simple map-backed store, for tests. All access goes through one lock. */
class InMemoryDecisionStore : DecisionStore {
    private val rows = linkedMapOf<Long, Decision>()
    private val lock = Any()

    override suspend fun upsert(decision: Decision) = synchronized(lock) { rows[decision.mediaId] = decision }

    override suspend fun get(mediaId: Long): Decision? = synchronized(lock) { rows[mediaId] }

    override suspend fun decidedIds(): Set<Long> = synchronized(lock) { rows.keys.toSet() }

    override suspend fun pending(type: DecisionType): List<Decision> = synchronized(lock) {
        rows.values.filter { it.type == type && it.status == DecisionStatus.PENDING }.sortedBy { it.decidedAt }
    }

    override suspend fun markDone(ids: Collection<Long>, completedAt: Long) = synchronized(lock) {
        ids.forEach { id -> rows[id]?.let { rows[id] = it.copy(status = DecisionStatus.DONE, completedAt = completedAt) } }
    }

    override suspend fun markMoved(id: Long, newDisplayName: String, newRelativePath: String, completedAt: Long) =
        synchronized(lock) {
            rows[id]?.let {
                rows[id] = it.copy(
                    status = DecisionStatus.DONE, displayName = newDisplayName,
                    targetPath = newRelativePath, completedAt = completedAt,
                )
            }
            Unit
        }

    override suspend fun markCopied(id: Long, copyUri: String, newDisplayName: String, newRelativePath: String) =
        synchronized(lock) {
            rows[id]?.let {
                rows[id] = it.copy(copyUri = copyUri, displayName = newDisplayName, targetPath = newRelativePath)
            }
            Unit
        }

    override suspend fun delete(ids: Collection<Long>) = synchronized(lock) { ids.forEach { rows.remove(it) } }

    fun all(): List<Decision> = synchronized(lock) { rows.values.toList() }
}
