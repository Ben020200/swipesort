package app.swipesort.ui.review

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.swipesort.R
import app.swipesort.domain.Album
import app.swipesort.domain.MoveRules
import app.swipesort.domain.Decision
import app.swipesort.ui.components.MediaFormat
import app.swipesort.ui.theme.SwipeColors
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(vm: ReviewViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val trash by vm.pendingTrash.collectAsStateWithLifecycle()
    val moves by vm.pendingMoves.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onConsentResult(it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(state) {
        val s = state
        if (s is ApplyState.NeedsConsent && !s.launched) {
            vm.onDialogLaunched()
            launcher.launch(IntentSenderRequest.Builder(s.sender).build())
        }
    }
    LaunchedEffect(vm) {
        vm.rescued.collect {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(resources.getString(R.string.review_rescued, it))
        }
    }

    // Don't leave mid-apply: the pending system dialog result would be lost (items would stay queued).
    BackHandler(enabled = state !is ApplyState.Idle) {
        if (state is ApplyState.Finished) onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state is ApplyState.Finished) R.string.result_title else R.string.review_title)) },
                navigationIcon = {
                    if (state is ApplyState.Idle) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = state) {
                is ApplyState.Finished -> ResultContent(s.summary, onDone)
                ApplyState.Working, is ApplyState.NeedsConsent -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.applying))
                }
                ApplyState.Idle -> ReviewContent(trash, moves, onRescue = vm::rescue, onApply = vm::apply)
            }
        }
    }
}

@Composable
private fun ReviewContent(
    trash: List<Decision>,
    moves: List<Decision>,
    onRescue: (Decision) -> Unit,
    onApply: () -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (moves.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        SectionHeader(stringResource(R.string.review_moves_header), SwipeColors.AlbumUp)
                        moves.groupBy { it.targetPath }.forEach { (path, list) ->
                            Text(stringResource(R.string.review_move_line, list.size, Album.of(path)?.name ?: path.orEmpty()))
                        }
                        if (moves.any { it.copyUri != null || MoveRules.requiresCopy(it.sourcePath) }) {
                            Text(
                                stringResource(R.string.review_copy_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    SectionHeader(stringResource(R.string.review_trash_header), SwipeColors.Delete)
                    if (trash.isEmpty()) {
                        Text(stringResource(R.string.review_trash_none))
                    } else {
                        Text(
                            pluralStringResource(
                                R.plurals.review_trash_count, trash.size, trash.size,
                                MediaFormat.megabytes(trash.sumOf { it.sizeBytes }),
                            ),
                        )
                        Text(stringResource(R.string.review_hint), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            items(trash, key = { it.mediaId }) { d ->
                val request = remember(d.uri) {
                    ImageRequest.Builder(context).data(d.uri).size(320, 320).build()
                }
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.DarkGray)
                        .clickable { onRescue(d) },
                ) {
                    AsyncImage(
                        model = request,
                        contentDescription = stringResource(R.string.photo_cd, d.displayName),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.review_trash_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        val nothing = trash.isEmpty() && moves.isEmpty()
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (nothing) Text(stringResource(R.string.review_nothing), textAlign = TextAlign.Center)
            Button(onClick = onApply, enabled = !nothing, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.review_apply))
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = color, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun ResultContent(summary: ApplySummary, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val nothing = summary.moved == 0 && summary.trashed == 0 && summary.moveFailed == 0 &&
                    !summary.movesCancelled && !summary.trashCancelled
                if (nothing) Text(stringResource(R.string.result_nothing))
                if (summary.moved > 0) Text(pluralStringResource(R.plurals.result_moved, summary.moved, summary.moved))
                if (summary.moveFailed > 0) {
                    Text(pluralStringResource(R.plurals.result_move_failed, summary.moveFailed, summary.moveFailed))
                    summary.moveErrors.forEach {
                        Text(
                            stringResource(R.string.result_error_reason, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (summary.movesCancelled) Text(stringResource(R.string.result_moves_cancelled))
                if (summary.trashed > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.result_trashed, summary.trashed, summary.trashed,
                            MediaFormat.megabytes(summary.freedBytes),
                        ),
                    )
                }
                if (summary.trashCancelled) Text(stringResource(R.string.result_trash_cancelled))
                if (summary.copiesAwaitingTrash > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.result_copies_waiting, summary.copiesAwaitingTrash, summary.copiesAwaitingTrash,
                        ),
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onDone) { Text(stringResource(R.string.continue_sorting)) }
    }
}
