package app.swipesort.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.swipesort.domain.Decision
import app.swipesort.domain.DecisionStatus
import app.swipesort.domain.DecisionType

@Entity(
    tableName = "decisions",
    indices = [Index("status", "type"), Index("decidedAt")],
)
data class DecisionEntity(
    @PrimaryKey val mediaId: Long,
    val type: String,
    val status: String,
    val decidedAt: Long,
    val uri: String,
    val displayName: String,
    val sizeBytes: Long,
    val volume: String,
    val sourcePath: String?,
    val targetPath: String?,
    val completedAt: Long?,
    val copyUri: String? = null,
) {
    fun toDomain() = Decision(
        mediaId = mediaId,
        type = DecisionType.valueOf(type),
        status = DecisionStatus.valueOf(status),
        decidedAt = decidedAt,
        uri = uri,
        displayName = displayName,
        sizeBytes = sizeBytes,
        volume = volume,
        sourcePath = sourcePath,
        targetPath = targetPath,
        completedAt = completedAt,
        copyUri = copyUri,
    )

    companion object {
        fun from(d: Decision) = DecisionEntity(
            mediaId = d.mediaId,
            type = d.type.name,
            status = d.status.name,
            decidedAt = d.decidedAt,
            uri = d.uri,
            displayName = d.displayName,
            sizeBytes = d.sizeBytes,
            volume = d.volume,
            sourcePath = d.sourcePath,
            targetPath = d.targetPath,
            completedAt = d.completedAt,
            copyUri = d.copyUri,
        )
    }
}
