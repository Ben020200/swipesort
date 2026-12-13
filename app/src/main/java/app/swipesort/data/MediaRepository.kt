package app.swipesort.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.Images.Media
import android.util.Log
import app.swipesort.domain.MediaIndexEntry
import app.swipesort.domain.MediaItem
import app.swipesort.domain.StackBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * All MediaStore access. Queries the aggregated "external" volume, which covers internal storage and
 * SD cards. Trashed and pending items are excluded by MediaStore's defaults on API 30+.
 */
class MediaRepository(context: Context) {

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

        fun itemUri(volume: String, id: Long): Uri = ContentUris.withAppendedId(Media.getContentUri(volume), id)
    }
}

internal fun Cursor.getStringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
internal fun Cursor.getLongOrNull(i: Int): Long? = if (isNull(i)) null else getLong(i)
internal fun Cursor.getIntOrNull(i: Int): Int? = if (isNull(i)) null else getInt(i)
