package app.swipesort.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.swipesort.data.MediaRepository
import app.swipesort.data.SettingsRepository
import app.swipesort.domain.Album
import app.swipesort.domain.AlbumConfig
import app.swipesort.domain.FolderInfo
import app.swipesort.domain.StackBuilder
import app.swipesort.domain.SwipeDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val media: MediaRepository,
) : ViewModel() {

    val albums: StateFlow<AlbumConfig> =
        settings.albums.stateIn(viewModelScope, SharingStarted.Eagerly, AlbumConfig(null, null))

    /** null while loading. Only folders an image can legally be moved into (DCIM/…, Pictures/…). */
    private val _folders = MutableStateFlow<List<FolderInfo>?>(null)
    val folders: StateFlow<List<FolderInfo>?> = _folders.asStateFlow()

    fun loadFolders() {
        viewModelScope.launch { _folders.value = StackBuilder.movableFolders(media.loadIndex()) }
    }

    /** Returns false if the album is already used for the other direction. */
    fun setAlbum(direction: SwipeDirection, album: Album?): Boolean {
        val other = albums.value.forDirection(if (direction == SwipeDirection.UP) SwipeDirection.DOWN else SwipeDirection.UP)
        if (album != null && other != null &&
            StackBuilder.folderKey(album.relativePath) == StackBuilder.folderKey(other.relativePath)
        ) return false
        viewModelScope.launch { settings.setAlbum(direction, album) }
        return true
    }
}
