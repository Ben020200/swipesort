package app.swipesort.data

import app.swipesort.data.db.DecisionDao
import app.swipesort.data.db.DecisionEntity
import app.swipesort.domain.Decision
import app.swipesort.domain.DecisionStore
import app.swipesort.domain.DecisionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomDecisionStore(private val dao: DecisionDao) : DecisionStore {
    override suspend fun upsert(decision: Decision) = dao.upsert(DecisionEntity.from(decision))
    override suspend fun get(mediaId: Long): Decision? = dao.get(mediaId)?.toDomain()
    override suspend fun decidedIds(): Set<Long> = dao.allIds().toHashSet()
    override suspend fun pending(type: DecisionType): List<Decision> = dao.pending(type.name).map { it.toDomain() }

    override suspend fun markDone(ids: Collection<Long>, completedAt: Long) {
        ids.chunked(CHUNK).forEach { dao.markDone(it, completedAt) }
    }

    override suspend fun markMoved(id: Long, newDisplayName: String, newRelativePath: String, completedAt: Long) =
        dao.markMoved(id, newDisplayName, newRelativePath, completedAt)

    override suspend fun markCopied(id: Long, copyUri: String, newDisplayName: String, newRelativePath: String) =
        dao.markCopied(id, copyUri, newDisplayName, newRelativePath)

    override suspend fun delete(ids: Collection<Long>) {
        ids.chunked(CHUNK).forEach { dao.delete(it) }
    }

    fun observePending(type: DecisionType): Flow<List<Decision>> =
        dao.observePending(type.name).map { list -> list.map { it.toDomain() } }

    fun observePendingCount(): Flow<Int> = dao.observePendingCount()
    fun observeCountSince(since: Long): Flow<Int> = dao.observeCountSince(since)
    fun observeCount(): Flow<Int> = dao.observeCount()
    fun observeFreedBytes(): Flow<Long> = dao.observeFreedBytes()

    private companion object {
        /** Stay well below SQLite's bound-variable limit. */
        const val CHUNK = 500
    }
}
