package app.swipesort.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.Images.Media
import android.util.Log
import androidx.core.net.toUri
import app.swipesort.domain.Album
import app.swipesort.domain.Decision
import app.swipesort.domain.MediaGateway
import app.swipesort.domain.MediaIndexEntry
import app.swipesort.domain.MediaItem
import app.swipesort.domain.MoveOutcome
import app.swipesort.domain.NameCollision
import app.swipesort.domain.StackBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * All MediaStore access. Queries the aggregated "external" volume, which covers internal storage and
 * SD cards. Trashed and pending items are excluded by MediaStore's defaults on API 30+.
 */
class MediaRepository(context: Context) : MediaGateway {

    private val resolver: ContentResolver = context.contentResolver
    private val images: Uri = Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

    /**
     * Scans the whole image library in pages of [pageSize] rows (keyset pagination on _ID), reading only the
     * few columns needed for ordering and filtering. Keeps each cursor window small for 20k+ libraries.
     */
    suspend fun loadIndex(pageSize: Int = 2_000): List<MediaIndexEntry> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            Media._ID, Media.VOLUME_NAME, Media.DATE_TAKEN, Media.DATE_MODIFIED, Media.DATE_ADDED, Media.RELATIVE_PATH,
        )
        val result = ArrayList<MediaIndexEntry>()
        val paths = HashMap<String, String>() // de-duplicate the many identical path strings
        var lastId = -1L
        while (true) {
            val args = Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${Media._ID} > ?")
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(lastId.toString()))
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${Media._ID} ASC")
                putInt(ContentResolver.QUERY_ARG_LIMIT, pageSize)
            }
            var rows = 0
            resolver.query(images, projection, args, null)?.use { c ->
                val iId = c.getColumnIndexOrThrow(Media._ID)
                val iVol = c.getColumnIndexOrThrow(Media.VOLUME_NAME)
                val iTaken = c.getColumnIndexOrThrow(Media.DATE_TAKEN)
                val iMod = c.getColumnIndexOrThrow(Media.DATE_MODIFIED)
                val iAdded = c.getColumnIndexOrThrow(Media.DATE_ADDED)
                val iPath = c.getColumnIndexOrThrow(Media.RELATIVE_PATH)
                while (c.moveToNext()) {
                    rows++
                    val id = c.getLong(iId)
                    lastId = maxOf(lastId, id)
                    val path = c.getStringOrNull(iPath)?.let { paths.getOrPut(it) { it } }
                    result += MediaIndexEntry(
                        id = id,
                        volume = c.getStringOrNull(iVol)?.let { paths.getOrPut(it) { it } } ?: MediaStore.VOLUME_EXTERNAL,
                        sortDate = StackBuilder.effectiveDate(c.getLongOrNull(iTaken), c.getLongOrNull(iMod), c.getLongOrNull(iAdded)),
                        relativePath = path,
                    )
                }
            }
            if (rows < pageSize) break
        }
        Log.i(TAG, "Indexed ${result.size} images")
        result
    }

    /** Loads full details for [ids]. Missing ids (deleted meanwhile) are simply absent from the result. */
    suspend fun loadDetails(ids: Collection<Long>): Map<Long, MediaItem> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            Media._ID, Media.VOLUME_NAME, Media.DISPLAY_NAME, Media.RELATIVE_PATH, Media.SIZE, Media.WIDTH,
            Media.HEIGHT, Media.MIME_TYPE, Media.DATE_TAKEN, Media.DATE_MODIFIED, Media.DATE_ADDED,
        )
        val out = HashMap<Long, MediaItem>(ids.size)
        for (chunk in ids.distinct().chunked(IN_CHUNK)) {
            queryIn(images, projection, chunk)?.use { c ->
                val iId = c.getColumnIndexOrThrow(Media._ID)
                val iVol = c.getColumnIndexOrThrow(Media.VOLUME_NAME)
                val iName = c.getColumnIndexOrThrow(Media.DISPLAY_NAME)
                val iPath = c.getColumnIndexOrThrow(Media.RELATIVE_PATH)
                val iSize = c.getColumnIndexOrThrow(Media.SIZE)
                val iW = c.getColumnIndexOrThrow(Media.WIDTH)
                val iH = c.getColumnIndexOrThrow(Media.HEIGHT)
                val iMime = c.getColumnIndexOrThrow(Media.MIME_TYPE)
                val iTaken = c.getColumnIndexOrThrow(Media.DATE_TAKEN)
                val iMod = c.getColumnIndexOrThrow(Media.DATE_MODIFIED)
                val iAdded = c.getColumnIndexOrThrow(Media.DATE_ADDED)
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val volume = c.getStringOrNull(iVol) ?: MediaStore.VOLUME_EXTERNAL
                    val taken = c.getLongOrNull(iTaken)
                    out[id] = MediaItem(
                        id = id,
                        volume = volume,
                        uri = itemUri(volume, id).toString(),
                        displayName = c.getStringOrNull(iName) ?: id.toString(),
                        relativePath = c.getStringOrNull(iPath),
                        sizeBytes = c.getLongOrNull(iSize) ?: 0L,
                        width = c.getIntOrNull(iW) ?: 0,
                        height = c.getIntOrNull(iH) ?: 0,
                        mimeType = c.getStringOrNull(iMime),
                        date = StackBuilder.effectiveDate(taken, c.getLongOrNull(iMod), c.getLongOrNull(iAdded)),
                        dateIsTaken = taken != null && taken > 0,
                    )
                }
            }
        }
        out
    }

    override suspend fun existingIds(ids: Collection<Long>): Set<Long> = withContext(Dispatchers.IO) {
        val out = HashSet<Long>()
        for (chunk in ids.distinct().chunked(IN_CHUNK)) {
            queryIn(images, arrayOf(Media._ID), chunk)?.use { c -> while (c.moveToNext()) out += c.getLong(0) }
        }
        out
    }

    override suspend fun trashedIds(ids: Collection<Long>): Set<Long>? = withContext(Dispatchers.IO) {
        runCatching {
            val out = HashSet<Long>()
            for (chunk in ids.distinct().chunked(IN_CHUNK)) {
                queryIn(images, arrayOf(Media._ID), chunk) {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                }?.use { c -> while (c.moveToNext()) out += c.getLong(0) }
            }
            out
        }.onFailure { Log.w(TAG, "Could not verify trashed items", it) }.getOrNull()
    }

    /**
     * Moves files by changing RELATIVE_PATH (and DISPLAY_NAME on a name collision). MediaStore moves the
     * file on disk itself: no copy, no duplicate. Requires a prior grant via [writeRequest].
     */
    override suspend fun move(batch: List<Decision>): Map<Long, MoveOutcome> = withContext(Dispatchers.IO) {
        val namesByFolder = HashMap<String, MutableSet<String>>() // "volume|folderKey" -> lowercase names
        batch.associate { d ->
            d.mediaId to runCatching { moveOne(d, namesByFolder) }.getOrElse {
                Log.w(TAG, "Move failed for ${d.mediaId}", it)
                MoveOutcome.Failed(it.describe())
            }
        }
    }

    private fun moveOne(d: Decision, namesByFolder: HashMap<String, MutableSet<String>>): MoveOutcome {
        val target = Album.normalize(d.targetPath) ?: return MoveOutcome.Failed("no target")
        val uri = d.uri.toUri()
        val current = resolver.query(uri, arrayOf(Media.DISPLAY_NAME, Media.RELATIVE_PATH, Media.VOLUME_NAME), null, null)
            ?.use { c -> if (c.moveToFirst()) Triple(c.getString(0), c.getStringOrNull(1), c.getString(2)) else null }
            ?: return MoveOutcome.NotFound
        val (name, path, volume) = current
        // Already there (e.g. the app was killed right after moving it last time).
        if (StackBuilder.folderKey(path) == StackBuilder.folderKey(target)) return MoveOutcome.Moved(name, path!!)

        val names = namesByFolder.getOrPut("$volume|${StackBuilder.folderKey(target)}") { namesIn(volume, target) }
        var lastError: String? = null
        repeat(MAX_RENAME_ATTEMPTS) {
            val newName = NameCollision.resolve(name, names)
            val values = ContentValues().apply {
                put(Media.RELATIVE_PATH, target)
                if (newName != name) put(Media.DISPLAY_NAME, newName)
            }
            val updated = try {
                resolver.update(uri, values, null, null) > 0
            } catch (e: SecurityException) {
                throw e
            } catch (e: Exception) {
                // Most likely a file we could not see already uses this name: try the next suffix.
                Log.w(TAG, "Update to $target/$newName failed for ${d.mediaId}", e)
                lastError = e.describe()
                false
            }
            names += newName.lowercase()
            if (updated) return MoveOutcome.Moved(newName, target)
            if (existingIdsBlocking(listOf(d.mediaId)).isEmpty()) return MoveOutcome.NotFound
        }
        return MoveOutcome.Failed(lastError ?: "MediaStore did not move the file to $target")
    }

    /** Lowercase names of everything visible to us in [relativePath] on [volume]. */
    private fun namesIn(volume: String, relativePath: String): MutableSet<String> {
        val out = HashSet<String>()
        resolver.query(
            MediaStore.Files.getContentUri(volume),
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(relativePath),
            null,
        )?.use { c -> while (c.moveToNext()) c.getStringOrNull(0)?.let { out += it.lowercase() } }
        return out
    }

    private fun existingIdsBlocking(ids: List<Long>): Set<Long> =
        queryIn(images, arrayOf(Media._ID), ids)?.use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
            ?: emptySet()

    /** One system dialog asking to modify all [uris]. */
    fun writeRequest(uris: List<String>): IntentSender =
        MediaStore.createWriteRequest(resolver, uris.map { it.toUri() }).intentSender

    /** One system dialog moving all [uris] to the recoverable system trash ("Recently deleted"). */
    fun trashRequest(uris: List<String>): IntentSender =
        MediaStore.createTrashRequest(resolver, uris.map { it.toUri() }, true).intentSender

    private fun queryIn(uri: Uri, projection: Array<String>, ids: List<Long>, extra: Bundle.() -> Unit = {}): Cursor? {
        val args = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.MediaColumns._ID} IN (${ids.joinToString(",") { "?" }})",
            )
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, ids.map { it.toString() }.toTypedArray())
            extra()
        }
        return resolver.query(uri, projection, args, null)
    }

    companion object {
        const val TAG = "SwipeSort"
        private const val IN_CHUNK = 500
        private const val MAX_RENAME_ATTEMPTS = 5

        fun itemUri(volume: String, id: Long): Uri = ContentUris.withAppendedId(Media.getContentUri(volume), id)
    }
}

private fun Throwable.describe(): String = listOfNotNull(javaClass.simpleName, message).joinToString(": ")

internal fun Cursor.getStringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
internal fun Cursor.getLongOrNull(i: Int): Long? = if (isNull(i)) null else getLong(i)
internal fun Cursor.getIntOrNull(i: Int): Int? = if (isNull(i)) null else getInt(i)
