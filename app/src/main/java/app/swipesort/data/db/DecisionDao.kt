package app.swipesort.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DecisionDao {
    @Upsert
    suspend fun upsert(entity: DecisionEntity)

    @Query("SELECT * FROM decisions WHERE mediaId = :id")
    suspend fun get(id: Long): DecisionEntity?

    @Query("SELECT mediaId FROM decisions")
    suspend fun allIds(): List<Long>

    @Query("SELECT * FROM decisions WHERE status = 'PENDING' AND type = :type ORDER BY decidedAt")
    suspend fun pending(type: String): List<DecisionEntity>

    @Query("SELECT * FROM decisions WHERE status = 'PENDING' AND type = :type ORDER BY decidedAt")
    fun observePending(type: String): Flow<List<DecisionEntity>>

    @Query("SELECT COUNT(*) FROM decisions WHERE status = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("UPDATE decisions SET status = 'DONE', completedAt = :at WHERE mediaId IN (:ids)")
    suspend fun markDone(ids: List<Long>, at: Long)

    @Query(
        "UPDATE decisions SET status = 'DONE', displayName = :name, targetPath = :path, completedAt = :at " +
            "WHERE mediaId = :id",
    )
    suspend fun markMoved(id: Long, name: String, path: String, at: Long)

    @Query(
        "UPDATE decisions SET copyUri = :copyUri, displayName = :name, targetPath = :path WHERE mediaId = :id",
    )
    suspend fun markCopied(id: Long, copyUri: String, name: String, path: String)

    @Query("DELETE FROM decisions WHERE mediaId IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM decisions WHERE decidedAt >= :since")
    fun observeCountSince(since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM decisions")
    fun observeCount(): Flow<Int>

    /** Bytes of files whose move to the system trash was confirmed. */
    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM decisions WHERE type = 'TRASH' AND status = 'DONE'")
    fun observeFreedBytes(): Flow<Long>
}
