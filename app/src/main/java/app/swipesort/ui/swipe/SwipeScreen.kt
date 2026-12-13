package app.swipesort.ui.swipe

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.swipesort.R
import app.swipesort.domain.AlbumConfig
import app.swipesort.domain.MediaItem
import app.swipesort.domain.SwipeDirection
import app.swipesort.ui.components.FullscreenViewer
import app.swipesort.ui.theme.SwipeColors

/** The deck area: loading, the card stack with action buttons, or the "all done" state. */
@Composable
fun DeckArea(
    deck: DeckState,
    albums: AlbumConfig,
    canSwipe: (SwipeDirection) -> Boolean,
    onSwiped: (MediaItem, SwipeDirection) -> Unit,
    onImageError: (MediaItem, Throwable?) -> Unit,
    emptyExtra: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var fullscreen by remember { mutableStateOf<MediaItem?>(null) }
    val controller = remember { DeckController() }

    Box(modifier, contentAlignment = Alignment.Center) {
        when (deck) {
            DeckState.Loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.loading))
            }
            DeckState.Empty -> Column(
                Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.all_done_title), style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.all_done_body), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                emptyExtra()
            }
            is DeckState.Ready -> Column(Modifier.fillMaxSize()) {
                SwipeDeck(
                    cards = deck.cards,
                    albums = albums,
                    controller = controller,
                    canSwipe = canSwipe,
                    onSwiped = onSwiped,
                    onTap = { fullscreen = it },
                    onImageError = onImageError,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                ActionRow(albums, onAction = controller::swipe)
            }
        }
    }
    fullscreen?.let { FullscreenViewer(it, onDismiss = { fullscreen = null }) }
}

@Composable
private fun ActionRow(albums: AlbumConfig, onAction: (SwipeDirection) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionButton(Icons.Filled.Close, stringResource(R.string.swipe_delete), SwipeColors.Delete) {
            onAction(SwipeDirection.LEFT)
        }
        ActionButton(
            Icons.Filled.KeyboardArrowUp,
            albums.up?.name ?: stringResource(R.string.album_not_set),
            SwipeColors.AlbumUp,
        ) { onAction(SwipeDirection.UP) }
        ActionButton(
            Icons.Filled.KeyboardArrowDown,
            albums.down?.name ?: stringResource(R.string.album_not_set),
            SwipeColors.AlbumDown,
        ) { onAction(SwipeDirection.DOWN) }
        ActionButton(Icons.Filled.Check, stringResource(R.string.swipe_keep), SwipeColors.Keep) {
            onAction(SwipeDirection.RIGHT)
        }
    }
}

@Composable
private fun ActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = color.copy(alpha = 0.18f),
                contentColor = color,
            ),
        ) { Icon(icon, contentDescription = label) }
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
