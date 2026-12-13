package app.swipesort.domain

/** Pure functions that turn the raw MediaStore index into the ordered stack of cards to sort. */
object StackBuilder {

    /**
     * Effective date for ordering: DATE_TAKEN (millis) if present, else DATE_MODIFIED, else DATE_ADDED
     * (both seconds in MediaStore). Returns 0 if nothing is known, so undated items sort first.
     */
    fun effectiveDate(dateTakenMillis: Long?, dateModifiedSec: Long?, dateAddedSec: Long?): Long = when {
        dateTakenMillis != null && dateTakenMillis > 0 -> dateTakenMillis
        dateModifiedSec != null && dateModifiedSec > 0 -> dateModifiedSec * 1000
        dateAddedSec != null && dateAddedSec > 0 -> dateAddedSec * 1000
        else -> 0L
    }

    /** Case-insensitive comparable form of a RELATIVE_PATH ("DCIM/Camera/" -> "dcim/camera"). */
    fun folderKey(path: String?): String = path?.trim()?.trim('/')?.lowercase() ?: ""

    /**
     * Oldest first, skipping already-decided items and anything already inside one of the album folders.
     * Ties are broken by id so the order is stable across launches.
     */
    fun build(
        index: List<MediaIndexEntry>,
        decidedIds: Set<Long>,
        albumPaths: Collection<String>,
    ): List<MediaIndexEntry> {
        val excluded = albumPaths.map(::folderKey).filter { it.isNotEmpty() }.toSet()
        return index.asSequence()
            .filter { it.id !in decidedIds }
            .filter { excluded.isEmpty() || folderKey(it.relativePath) !in excluded }
            .sortedWith(compareBy<MediaIndexEntry>({ it.sortDate }, { it.id }))
            .toList()
    }

    /** Folders an image can be moved into. MediaStore only allows images under DCIM/ and Pictures/. */
    fun movableFolders(index: List<MediaIndexEntry>): List<FolderInfo> =
        index.groupingBy { it.relativePath }
            .eachCount()
            .mapNotNull { (path, count) ->
                val normalized = Album.normalize(path) ?: return@mapNotNull null
                if (!isMovableTarget(normalized)) null else FolderInfo(normalized, count)
            }
            .groupBy { folderKey(it.relativePath) }
            .map { (_, same) -> FolderInfo(same.first().relativePath, same.sumOf { it.count }) }
            .sortedBy { it.relativePath.lowercase() }

    fun isMovableTarget(relativePath: String): Boolean {
        val top = relativePath.trim('/').substringBefore('/').lowercase()
        return top == "pictures" || top == "dcim"
    }
}
