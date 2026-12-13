package app.swipesort.ui.nav

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.swipesort.AppContainer
import app.swipesort.R
import app.swipesort.ui.swipe.DeckArea
import app.swipesort.ui.swipe.SwipeEvent
import app.swipesort.ui.swipe.SwipeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNav(container: AppContainer) {
    val vm: SwipeViewModel = viewModel { SwipeViewModel(container.media, container.settings, container.engine) }
    val deck by vm.deck.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            val msg = when (e) {
                SwipeEvent.AlbumNotSet -> R.string.album_not_set_hint
                SwipeEvent.ImageUnreadable -> R.string.image_unreadable
            }
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(context.getString(msg))
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        DeckArea(
            deck = deck,
            albums = albums,
            canSwipe = vm::canSwipe,
            onSwiped = vm::onSwiped,
            onImageError = vm::onImageError,
            emptyExtra = {},
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}
