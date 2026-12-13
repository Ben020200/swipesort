package app.swipesort.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.swipesort.domain.Album
import app.swipesort.domain.AlbumConfig
import app.swipesort.domain.SwipeDirection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val albumUp = stringPreferencesKey("album_up")
        val albumDown = stringPreferencesKey("album_down")
        val firstRunNoteShown = booleanPreferencesKey("first_run_note_shown")
        val sessionStartedAt = longPreferencesKey("session_started_at")
    }

    val albums: Flow<AlbumConfig> = context.dataStore.data
        .map { AlbumConfig(up = Album.of(it[Keys.albumUp]), down = Album.of(it[Keys.albumDown])) }
        .distinctUntilChanged()

    val firstRunNoteShown: Flow<Boolean> = context.dataStore.data.map { it[Keys.firstRunNoteShown] ?: false }

    /** Start of the current session (epoch millis). Created lazily on first read. */
    val sessionStartedAt: Flow<Long> = context.dataStore.data.map { it[Keys.sessionStartedAt] ?: 0L }
        .distinctUntilChanged()

    suspend fun setAlbum(direction: SwipeDirection, album: Album?) {
        val key: Preferences.Key<String> = when (direction) {
            SwipeDirection.UP -> Keys.albumUp
            SwipeDirection.DOWN -> Keys.albumDown
            else -> error("Albums exist only for UP and DOWN")
        }
        context.dataStore.edit { if (album == null) it.remove(key) else it[key] = album.relativePath }
    }

    suspend fun setFirstRunNoteShown() {
        context.dataStore.edit { it[Keys.firstRunNoteShown] = true }
    }

    suspend fun ensureSessionStarted(now: Long = System.currentTimeMillis()) {
        if (context.dataStore.data.first()[Keys.sessionStartedAt] == null) startNewSession(now)
    }

    suspend fun startNewSession(now: Long = System.currentTimeMillis()) {
        context.dataStore.edit { it[Keys.sessionStartedAt] = now }
    }
}
