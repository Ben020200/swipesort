package app.swipesort.ui.swipe

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.swipesort.R
import app.swipesort.domain.AlbumConfig
import app.swipesort.domain.MediaItem
import app.swipesort.domain.SwipeDirection
import app.swipesort.domain.SwipeGeometry
import app.swipesort.ui.components.Haptics
import app.swipesort.ui.components.MediaFormat
import app.swipesort.ui.theme.SwipeColors
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Lets buttons trigger the same fly-out animation as a finger swipe. Only the top card listens. */
@Stable
class DeckController {
    internal val requests = Channel<SwipeDirection>(Channel.CONFLATED)

    fun swipe(direction: SwipeDirection) {
        requests.trySend(direction)
    }
}

/**
 * The card stack. [cards] has the top card first; the second one is drawn underneath and the rest are
 * preloaded into Coil's memory cache at screen size, so the next cards appear instantly.
 */
@Composable
fun SwipeDeck(
    cards: List<MediaItem>,
    albums: AlbumConfig,
    controller: DeckController,
    canSwipe: (SwipeDirection) -> Boolean,
    onSwiped: (MediaItem, SwipeDirection) -> Unit,
    onTap: (MediaItem) -> Unit,
    onImageError: (MediaItem, Throwable?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val window = LocalWindowInfo.current.containerSize

    // Preload the cards below the top one at the same size the card requests.
    LaunchedEffect(cards.map { it.id }, window) {
        cards.drop(1).forEach { context.imageLoader.enqueue(cardRequest(context, it, window.width, window.height)) }
    }

    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        var topProgress by remember { mutableFloatStateOf(0f) }

        // Draw bottom-up: second card first, then the top card.
        cards.take(2).asReversed().forEach { item ->
            key(item.id) {
                val isTop = item.id == cards.first().id
                if (isTop) {
                    TopCard(
                        item = item,
                        albums = albums,
                        width = width,
                        height = height,
                        controller = controller,
                        canSwipe = canSwipe,
                        onProgress = { topProgress = it },
                        onSwiped = onSwiped,
                        onTap = onTap,
                        onImageError = onImageError,
                    )
                } else {
                    val s = 0.94f + 0.06f * topProgress.coerceIn(0f, 1f)
                    PhotoCard(
                        item = item,
                        onImageError = onImageError,
                        modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = s; scaleY = s },
                    )
                }
            }
        }
    }
}

@Composable
private fun TopCard(
    item: MediaItem,
    albums: AlbumConfig,
    width: Float,
    height: Float,
    controller: DeckController,
    canSwipe: (SwipeDirection) -> Boolean,
    onProgress: (Float) -> Unit,
    onSwiped: (MediaItem, SwipeDirection) -> Unit,
    onTap: (MediaItem) -> Unit,
    onImageError: (MediaItem, Throwable?) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var offset by remember { mutableStateOf(Offset.Zero) }
    var armed by remember { mutableStateOf<SwipeDirection?>(null) }
    var flying by remember { mutableStateOf(false) }
    val currentOnSwiped by rememberUpdatedState(onSwiped)

    fun update(o: Offset) {
        offset = o
        onProgress(SwipeGeometry.progress(o.x, o.y, width, height))
        if (flying) return
        val now = SwipeGeometry.committed(o.x, o.y, width, height)
        if (now != armed) {
            if (now != null) Haptics.threshold(view) else Haptics.thresholdReleased(view)
            armed = now
        }
    }

    suspend fun flyOut(direction: SwipeDirection) {
        flying = true
        Haptics.confirm(view)
        val target = when (direction) {
            SwipeDirection.RIGHT -> Offset(width * 1.6f, offset.y)
            SwipeDirection.LEFT -> Offset(-width * 1.6f, offset.y)
            SwipeDirection.UP -> Offset(offset.x, -height * 1.4f)
            SwipeDirection.DOWN -> Offset(offset.x, height * 1.4f)
        }
        animate(Offset.VectorConverter, offset, target, animationSpec = tween(220)) { v, _ -> update(v) }
        onProgress(0f)
        currentOnSwiped(item, direction)
    }

    suspend fun snapBack() {
        animate(
            Offset.VectorConverter, offset, Offset.Zero,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        ) { v, _ -> update(v) }
        armed = null
    }

    // Button-triggered swipes.
    LaunchedEffect(controller) {
        for (dir in controller.requests) {
            if (!flying && offset == Offset.Zero && canSwipe(dir)) flyOut(dir)
        }
    }

    PhotoCard(
        item = item,
        onImageError = onImageError,
        overlay = { OverlayLabel(offset, width, height, albums) },
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = offset.x
                translationY = offset.y
                rotationZ = SwipeGeometry.rotation(offset.x, width)
            }
            .pointerInput(item.id) { detectTapGestures(onTap = { if (!flying) onTap(item) }) }
            .pointerInput(item.id) {
                val tracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = {
                        val v = tracker.calculateVelocity()
                        val dir = SwipeGeometry.onRelease(offset.x, offset.y, v.x, v.y, width, height)
                        scope.launch { if (dir != null && canSwipe(dir)) flyOut(dir) else snapBack() }
                    },
                    onDragCancel = { scope.launch { snapBack() } },
                    onDrag = { change, amount ->
                        if (flying) return@detectDragGestures
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        update(offset + amount)
                    },
                )
            },
    )
}

@Composable
private fun OverlayLabel(offset: Offset, width: Float, height: Float, albums: AlbumConfig) {
    val dir = SwipeGeometry.direction(offset.x, offset.y) ?: return
    val progress = SwipeGeometry.progress(offset.x, offset.y, width, height).coerceIn(0f, 1f)
    if (progress < 0.05f) return
    val (color, text) = when (dir) {
        SwipeDirection.RIGHT -> SwipeColors.Keep to stringResource(R.string.swipe_keep)
        SwipeDirection.LEFT -> SwipeColors.Delete to stringResource(R.string.swipe_delete)
        SwipeDirection.UP -> SwipeColors.AlbumUp to (albums.up?.name ?: stringResource(R.string.album_not_set))
        SwipeDirection.DOWN -> SwipeColors.AlbumDown to (albums.down?.name ?: stringResource(R.string.album_not_set))
    }
    val committed = progress >= 1f
    Box(
        Modifier
            .fillMaxSize()
            .background(color.copy(alpha = 0.35f * progress)),
        contentAlignment = when (dir) {
            SwipeDirection.RIGHT -> Alignment.TopStart
            SwipeDirection.LEFT -> Alignment.TopEnd
            SwipeDirection.UP -> Alignment.BottomCenter
            SwipeDirection.DOWN -> Alignment.TopCenter
        },
    ) {
        Text(
            text = text.uppercase(),
            color = Color.White,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Black,
            modifier = Modifier
                .padding(28.dp)
                .graphicsLayer {
                    alpha = 0.4f + 0.6f * progress
                    val s = if (committed) 1.1f else 1f
                    scaleX = s; scaleY = s
                    rotationZ = when (dir) {
                        SwipeDirection.RIGHT -> -12f
                        SwipeDirection.LEFT -> 12f
                        else -> 0f
                    }
                }
                .clip(RoundedCornerShape(12.dp))
                .background(color.copy(alpha = if (committed) 0.95f else 0.7f))
                .border(3.dp, Color.White, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun PhotoCard(
    item: MediaItem,
    onImageError: (MediaItem, Throwable?) -> Unit,
    modifier: Modifier = Modifier,
    overlay: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val window = LocalWindowInfo.current.containerSize
    // One silent retry before giving up on an image: errors right after start-up can be transient.
    var attempt by remember(item.id) { mutableIntStateOf(0) }
    val request = remember(item.uri, window, attempt) { cardRequest(context, item, window.width, window.height) }
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                model = request,
                contentDescription = stringResource(R.string.photo_cd, item.displayName),
                contentScale = ContentScale.Fit,
                onError = { if (attempt == 0) attempt = 1 else onImageError(item, it.result.throwable) },
                modifier = Modifier.fillMaxSize(),
            )
            CardInfo(item, Modifier.align(Alignment.BottomStart))
            overlay()
        }
    }
}

@Composable
private fun CardInfo(item: MediaItem, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        val date = MediaFormat.dateTime(item.date)
        Text(
            if (item.dateIsTaken) date else "$date (${stringResource(R.string.file_date_hint)})",
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(R.string.size_mb, MediaFormat.megabytes(item.sizeBytes)),
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
        )
    }
}

/** Same request for the card and the preloader, so the preloaded bitmap is a memory-cache hit. */
private fun cardRequest(context: android.content.Context, item: MediaItem, w: Int, h: Int): ImageRequest =
    ImageRequest.Builder(context)
        .data(item.uri)
        .size(maxOf(w, 1), maxOf(h, 1))
        .memoryCacheKey("card:${item.id}:${w}x$h")
        .build()

