package app.swipesort.ui.review

import android.content.IntentSender
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.swipesort.data.MediaRepository
import app.swipesort.data.RoomDecisionStore
import app.swipesort.data.SettingsRepository
import app.swipesort.domain.Decision
import app.swipesort.domain.DecisionEngine
import app.swipesort.domain.DecisionType
import app.swipesort.domain.MoveReport
import app.swipesort.domain.SessionApplier
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ApplySummary(
    val moved: Int = 0,
    val moveFailed: Int = 0,
    val moveErrors: List<String> = emptyList(),
    val movesCancelled: Boolean = false,
    val trashed: Int = 0,
    val freedBytes: Long = 0,
    val trashCancelled: Boolean = false,
    /** Copied into the album, but the original stays because the trash dialog was cancelled. */
    val copiesAwaitingTrash: Int = 0,
)

sealed interface ApplyState {
    data object Idle : ApplyState
    data object Working : ApplyState

    /** A system dialog must be shown. [launched] guards against relaunching it after a rotation. */
    data class NeedsConsent(val step: Step, val sender: IntentSender, val launched: Boolean = false) : ApplyState

    data class Finished(val summary: ApplySummary) : ApplyState
}

data class Step(val type: DecisionType, val batch: List<Decision>)

class ReviewViewModel(
    private val store: RoomDecisionStore,
    private val engine: DecisionEngine,
    private val media: MediaRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val applier = SessionApplier(store, media)

    val pendingTrash: StateFlow<List<Decision>> =
        store.observePending(DecisionType.TRASH).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val pendingMoves: StateFlow<List<Decision>> =
        store.observePending(DecisionType.MOVE).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _state = MutableStateFlow<ApplyState>(ApplyState.Idle)
    val state: StateFlow<ApplyState> = _state.asStateFlow()

    private val _rescued = Channel<String>(Channel.BUFFERED)
    val rescued = _rescued.receiveAsFlow()

    private val steps = ArrayDeque<Step>()
    private var summary = ApplySummary()

    fun rescue(decision: Decision) {
        viewModelScope.launch { if (engine.rescue(decision.mediaId)) _rescued.send(decision.displayName) }
    }

    /**
     * 1. Moves (one write-request dialog per batch).
     * 2. Copies of files Android won't let us move, such as WhatsApp images (no dialog).
     * 3. Trash (one trash-request dialog per batch): left-swiped photos plus originals of the copies.
     */
    fun apply() {
        if (_state.value != ApplyState.Idle) return
        _state.value = ApplyState.Working
        viewModelScope.launch {
            val plan = applier.prepare()
            steps.clear()
            plan.moveBatches.forEach { steps += Step(DecisionType.MOVE, it) }
            copies = plan.copies
            trashPlanned = false
            summary = ApplySummary()
            next()
        }
    }

    private var copies: List<Decision> = emptyList()
    private var trashPlanned = false

    fun onDialogLaunched() {
        (_state.value as? ApplyState.NeedsConsent)?.let { _state.value = it.copy(launched = true) }
    }

    fun onConsentResult(granted: Boolean) {
        val current = _state.value as? ApplyState.NeedsConsent ?: return // e.g. after process death: stays queued
        _state.value = ApplyState.Working
        viewModelScope.launch { handle(current.step, granted) }
    }

    private suspend fun handle(step: Step, granted: Boolean) {
        when (step.type) {
            DecisionType.MOVE -> addMoves(applier.applyMoves(step.batch, granted))
            DecisionType.TRASH -> {
                val r = applier.applyTrash(step.batch, granted)
                summary = summary.copy(
                    moved = summary.moved + r.movedViaCopy,
                    trashed = summary.trashed + r.trashed,
                    freedBytes = summary.freedBytes + r.freedBytes,
                    trashCancelled = summary.trashCancelled || r.cancelled,
                    copiesAwaitingTrash = summary.copiesAwaitingTrash + r.copiesAwaitingTrash,
                )
            }
            DecisionType.KEEP -> Unit
        }
        next()
    }

    private fun addMoves(r: MoveReport) {
        summary = summary.copy(
            moved = summary.moved + r.moved,
            moveFailed = summary.moveFailed + r.failed,
            moveErrors = (summary.moveErrors + r.errors).distinct().take(3),
            movesCancelled = summary.movesCancelled || r.cancelled,
        )
    }

    private suspend fun next() {
        if (steps.isEmpty() && copies.isNotEmpty()) {
            val batch = copies
            copies = emptyList()
            addMoves(applier.applyCopies(batch))
        }
        if (steps.isEmpty() && !trashPlanned) {
            // Planned only now, so originals of copies made a moment ago are included.
            trashPlanned = true
            applier.trashBatches().forEach { steps += Step(DecisionType.TRASH, it) }
        }
        val step = steps.removeFirstOrNull()
        if (step == null) {
            settings.startNewSession()
            _state.value = ApplyState.Finished(summary)
            return
        }
        val uris = step.batch.map { it.uri }
        val sender = runCatching {
            if (step.type == DecisionType.MOVE) media.writeRequest(uris) else media.trashRequest(uris)
        }.onFailure { Log.e(MediaRepository.TAG, "Could not create system request", it) }.getOrNull()
        if (sender == null) handle(step, granted = false) else _state.value = ApplyState.NeedsConsent(step, sender)
    }

    fun reset() {
        _state.value = ApplyState.Idle
    }
}
