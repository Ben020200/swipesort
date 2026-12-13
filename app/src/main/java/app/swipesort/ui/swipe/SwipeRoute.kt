package app.swipesort.ui.swipe

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.swipesort.R

@Composable
fun SwipeRoute(
    vm: SwipeViewModel,
    onFinishSession: () -> Unit,
    onSettings: () -> Unit,
) {
    val stats by vm.stats.collectAsStateWithLifecycle()
    val deck by vm.deck.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val activity = LocalActivity.current
    var confirmLeave by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            val msg = when (e) {
                SwipeEvent.AlbumNotSet -> R.string.album_not_set_hint
                SwipeEvent.ImageUnreadable -> R.string.image_unreadable
            }
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(resources.getString(msg))
        }
    }

    // Leaving the swipe screen with queued items: offer to finish the session first.
    BackHandler(enabled = pending > 0) { confirmLeave = true }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.leave_title)) },
            text = { Text(pluralStringResource(R.plurals.leave_body, pending, pending)) },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; onFinishSession() }) {
                    Text(stringResource(R.string.leave_finish))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false; activity?.finish() }) {
                    Text(stringResource(R.string.leave_later))
                }
            },
        )
    }

    // No app bar: every pixel goes to the photo. Stats and the settings button share one row.
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatsBar(stats, Modifier.weight(1f))
                IconButton(onClick = onSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                }
            }
            DeckArea(
                deck = deck,
                albums = albums,
                canSwipe = vm::canSwipe,
                onSwiped = vm::onSwiped,
                onImageError = vm::onImageError,
                emptyExtra = {
                    if (pending > 0) {
                        Text(stringResource(R.string.all_done_pending))
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            Button(
                onClick = onFinishSession,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
            ) {
                Text(
                    if (pending > 0) stringResource(R.string.finish_session_count, pending)
                    else stringResource(R.string.finish_session),
                )
            }
        }
    }
}
