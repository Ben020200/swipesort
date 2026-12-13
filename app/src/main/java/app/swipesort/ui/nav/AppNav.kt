package app.swipesort.ui.nav

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import app.swipesort.R
import app.swipesort.data.SettingsRepository
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.swipesort.AppContainer
import app.swipesort.ui.review.ReviewScreen
import app.swipesort.ui.settings.SettingsScreen
import app.swipesort.ui.settings.SettingsViewModel
import app.swipesort.ui.review.ReviewViewModel
import app.swipesort.ui.swipe.SwipeRoute
import app.swipesort.ui.swipe.SwipeViewModel

private object Routes {
    const val SWIPE = "swipe"
    const val REVIEW = "review"
    const val SETTINGS = "settings"
}

@Composable
fun AppNav(container: AppContainer) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = Routes.SWIPE) {
        composable(Routes.SWIPE) {
            val vm: SwipeViewModel = viewModel {
                SwipeViewModel(container.media, container.settings, container.engine, container.store)
            }
            SwipeRoute(
                vm = vm,
                onFinishSession = { nav.navigate(Routes.REVIEW) { launchSingleTop = true } },
                onSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
            )
            FirstRunNote(container.settings)
        }
        composable(Routes.REVIEW) {
            val vm: ReviewViewModel = viewModel {
                ReviewViewModel(container.store, container.engine, container.media, container.settings)
            }
            ReviewScreen(vm = vm, onBack = { nav.popBackStack() }, onDone = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            val vm: SettingsViewModel = viewModel { SettingsViewModel(container.settings, container.media) }
            SettingsScreen(vm = vm, onBack = { nav.popBackStack() })
        }
    }
}

/** One-time note on first launch, including the Google Photos backup caveat. */
@Composable
private fun FirstRunNote(settings: SettingsRepository) {
    // null until DataStore answered, so the dialog never flashes for returning users.
    val flow = remember(settings) { settings.firstRunNoteShown.map<Boolean, Boolean?> { it } }
    val shown by flow.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    if (shown == false) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.first_run_title)) },
            text = { Text(stringResource(R.string.first_run_body)) },
            confirmButton = {
                TextButton(onClick = { scope.launch { settings.setFirstRunNoteShown() } }) {
                    Text(stringResource(R.string.first_run_ok))
                }
            },
        )
    }
}
