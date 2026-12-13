package app.swipesort.domain

/**
 * Lightweight row from the MediaStore index scan. Kept small so 20k+ entries fit easily in memory.
 * [sortDate] is the effective "taken" timestamp in epoch millis (see [StackBuilder.effectiveDate]).
 */
data class MediaIndexEntry(
    val id: Long,
    val volume: String,
    val sortDate: Long,
    val relativePath: String?,
)

/** Full details of one image, loaded lazily for the cards near the top of the stack. */
data class MediaItem(
    val id: Long,
    val volume: String,
    /** content:// URI of the item on its own volume. Kept as String so the domain layer stays JVM-testable. */
    val uri: String,
    val displayName: String,
    val relativePath: String?,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String?,
    /** Effective date in epoch millis. */
    val date: Long,
    /** True if [date] is the real DATE_TAKEN, false if it fell back to modified/added. */
    val dateIsTaken: Boolean,
)

enum class SwipeDirection { RIGHT, LEFT, UP, DOWN }

enum class DecisionType { KEEP, TRASH, MOVE }

enum class DecisionStatus {
    /** Waiting for the end-of-session batch (trash or move). */
    PENDING,

    /** Finished: kept, moved or confirmed trashed. */
    DONE,
}

/** One persisted decision. One row per MediaStore id. */
data class Decision(
    val mediaId: Long,
    val type: DecisionType,
    val status: DecisionStatus,
    val decidedAt: Long,
    val uri: String,
    val displayName: String,
    val sizeBytes: Long,
    val volume: String,
    val sourcePath: String?,
    /** Target RELATIVE_PATH for [DecisionType.MOVE], e.g. "Pictures/Holidays/". */
    val targetPath: String? = null,
    val completedAt: Long? = null,
    /**
     * For moves Android doesn't allow (e.g. out of WhatsApp's folder): URI of the copy already made in the
     * album. The decision stays PENDING until the original has been moved to the trash.
     */
    val copyUri: String? = null,
)

/** One of the two album targets. [relativePath] always ends with '/', e.g. "Pictures/Holidays/". */
data class Album(val relativePath: String) {
    val name: String get() = relativePath.trimEnd('/').substringAfterLast('/')

    companion object {
        /** Normalizes user or MediaStore input into "Top/Sub/" form. Returns null for blank input. */
        fun normalize(path: String?): String? {
            val parts = path?.split('/')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: return null
            if (parts.isEmpty()) return null
            return parts.joinToString("/", postfix = "/")
        }

        fun of(path: String?): Album? = normalize(path)?.let { Album(it) }
    }
}

data class AlbumConfig(val up: Album?, val down: Album?) {
    fun forDirection(direction: SwipeDirection): Album? = when (direction) {
        SwipeDirection.UP -> up
        SwipeDirection.DOWN -> down
        else -> null
    }

    val paths: List<String> get() = listOfNotNull(up?.relativePath, down?.relativePath)
}

data class FolderInfo(val relativePath: String, val count: Int)

object AlbumNames {
    private val allowed = Regex("^[\\p{L}\\p{N} _\\-]{1,60}$")

    /** Trimmed name if usable as a folder name under Pictures/, else null. */
    fun validate(input: String): String? = input.trim().takeIf { allowed.matches(it) && it.isNotBlank() }

    fun newAlbum(input: String): Album? = validate(input)?.let { Album("Pictures/$it/") }
}

object MoveRules {
    /**
     * Files inside another app's media folder (Android/media/<package>/, e.g. WhatsApp) belong to that app.
     * MediaStore refuses to move them out ("Changing ownership ... not allowed"), so they are copied into the
     * album and the original goes to the trash instead.
     */
    fun requiresCopy(relativePath: String?): Boolean = StackBuilder.folderKey(relativePath).startsWith("android/")

    /** The error MediaStore throws for such a move, in case a path we didn't expect is affected. */
    fun isOwnershipError(message: String?): Boolean = message?.contains("ownership", ignoreCase = true) == true

    /** Errors that suggest the target name is taken by a file we can't see, so another suffix may work. */
    fun isNameClash(message: String?): Boolean =
        message != null && listOf("exist", "unique", "collision", "duplicate").any { message.contains(it, ignoreCase = true) }
}
