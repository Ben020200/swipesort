package app.swipesort.ui.swipe

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.swipesort.data.MediaRepository
import app.swipesort.data.RoomDecisionStore
import app.swipesort.data.SettingsRepository
import app.swipesort.domain.AlbumConfig
import app.swipesort.domain.DecisionEngine
import app.swipesort.domain.MediaIndexEntry
import app.swipesort.domain.MediaItem
import app.swipesort.domain.StackBuilder
import app.swipesort.domain.SwipeDirection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DeckState {
    data object Loading : DeckState

    /** [cards] holds the top card first, followed by the next ones (used for the stack and for preloading). */
    data class Ready(val cards: List<MediaItem>, val remaining: Int) : DeckState

    data object Empty : DeckState
}

sealed interface SwipeEvent {
    data object AlbumNotSet : SwipeEvent
    data object ImageUnreadable : SwipeEvent
}

/**
 * Holds the ordered stack. The full ordering comes from a cheap index of all images; full details are
 * loaded in small pages just ahead of the top card, so 20k+ libraries stay fast and light.
 */
data class Stats(val remaining: Int?, val sortedThisSession: Int, val sortedTotal: Int, val freedBytes: Long)

class SwipeViewModel(
    private val media: MediaRepository,
    private val settings: SettingsRepository,
    private val engine: DecisionEngine,
    store: RoomDecisionStore,
) : ViewModel() {

    private val _deck = MutableStateFlow<DeckState>(DeckState.Loading)
    val deck: StateFlow<DeckState> = _deck.asStateFlow()

    /** Photos waiting for the end-of-session batch (trash + moves). */
    val pending: StateFlow<Int> = store.observePendingCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val sortedThisSession: Flow<Int> = settings.sessionStartedAt.flatMapLatest { store.observeCountSince(it) }

    val stats: StateFlow<Stats?> = combine(
        _deck,
        sortedThisSession,
        store.observeCount(),
        store.observeFreedBytes(),
    ) { deck, session, total, freed ->
        Stats(
            remaining = when (deck) {
                is DeckState.Ready -> deck.remaining
                DeckState.Empty -> 0
                DeckState.Loading -> null
            },
            sortedThisSession = session,
            sortedTotal = total,
            freedBytes = freed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)


    private val _events = Channel<SwipeEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val albums: StateFlow<AlbumConfig> =
        settings.albums.stateIn(viewModelScope, SharingStarted.Eagerly, AlbumConfig(null, null))

    private var order: List<MediaIndexEntry> = emptyList()
    private var cursor = 0 // next index in [order] whose details are not loaded yet
    private val queue = ArrayDeque<MediaItem>() // loaded cards, top first
    private val skippedThisRun = HashSet<Long>() // unreadable images, skipped until next launch
    private var loadJob: Job? = null
    private var refillJob: Job? = null

    init {
        viewModelScope.launch { settings.ensureSessionStarted() }
        reload()
        // Album folders are excluded from the stack, so a changed album means a new stack.
        viewModelScope.launch { settings.albums.drop(1).collect { reload() } }
    }

    fun reload() {
        loadJob?.cancel()
        refillJob?.cancel()
        loadJob = viewModelScope.launch {
            _deck.value = DeckState.Loading
            val index = runCatching { media.loadIndex() }
                .onFailure { Log.e(MediaRepository.TAG, "Loading the library failed", it) }
                .getOrDefault(emptyList())
            val decided = engine.decidedIds()
            val albums = settings.albums.first()
            order = StackBuilder.build(index, decided + skippedThisRun, albums.paths)
            cursor = 0
            queue.clear()
            refill()
            publish()
        }
    }

    /** Returns false (card snaps back) if the direction can't be used, e.g. no album configured. */
    fun canSwipe(direction: SwipeDirection): Boolean {
        val ok = engine.canSwipe(direction, albums.value)
        if (!ok) _events.trySend(SwipeEvent.AlbumNotSet)
        return ok
    }

    fun onSwiped(item: MediaItem, direction: SwipeDirection) {
        if (queue.firstOrNull()?.id != item.id) return
        queue.removeFirst()
        publish()
        val albums = albums.value
        viewModelScope.launch {
            runCatching { engine.record(item, direction, albums) }
                .onFailure { Log.e(MediaRepository.TAG, "Could not record decision for ${item.id}", it) }
        }
        scheduleRefill()
    }

    /** Coil reported a decode failure: corrupt or unreadable file. Log it and skip it for this run. */
    fun onImageError(item: MediaItem, error: Throwable?) {
        if (!queue.removeIf { it.id == item.id }) return
        Log.w(MediaRepository.TAG, "Skipping unreadable image id=${item.id} name=${item.displayName}", error)
        skippedThisRun += item.id
        _events.trySend(SwipeEvent.ImageUnreadable)
        publish()
        scheduleRefill()
    }

    private fun scheduleRefill() {
        if (queue.size >= LOW_WATER || cursor >= order.size || refillJob?.isActive == true) return
        refillJob = viewModelScope.launch {
            refill()
            publish()
        }
    }

    /** Loads details for the next page of ids until the queue is comfortably full. */
    private suspend fun refill() {
        while (queue.size < HIGH_WATER && cursor < order.size) {
            val page = order.subList(cursor, minOf(cursor + PAGE, order.size))
            cursor += page.size
            val details = runCatching { media.loadDetails(page.map { it.id }) }
                .onFailure { Log.e(MediaRepository.TAG, "Loading details failed", it) }
                .getOrDefault(emptyMap())
            // Items missing from the result were deleted meanwhile: skip them silently.
            page.forEach { entry -> details[entry.id]?.let { if (it.id !in skippedThisRun) queue.addLast(it) } }
        }
    }

    private fun publish() {
        _deck.value = if (queue.isEmpty() && cursor >= order.size) {
            DeckState.Empty
        } else if (queue.isEmpty()) {
            DeckState.Loading
        } else {
            DeckState.Ready(cards = queue.take(VISIBLE), remaining = queue.size + (order.size - cursor))
        }
    }

    companion object {
        /** Top card + 3 preloaded. */
        const val VISIBLE = 4
        private const val PAGE = 30
        private const val LOW_WATER = 10
        private const val HIGH_WATER = 20
    }
}
