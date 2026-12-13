package app.swipesort.ui.nav

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.swipesort.AppContainer
import app.swipesort.ui.review.ReviewScreen
import app.swipesort.ui.review.ReviewViewModel
import app.swipesort.ui.swipe.SwipeRoute
import app.swipesort.ui.swipe.SwipeViewModel

private object Routes {
    const val SWIPE = "swipe"
    const val REVIEW = "review"
}

@Composable
fun AppNav(container: AppContainer) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = Routes.SWIPE) {
        composable(Routes.SWIPE) {
            val vm: SwipeViewModel = viewModel {
                SwipeViewModel(container.media, container.settings, container.engine, container.store.observePendingCount())
            }
            SwipeRoute(
                vm = vm,
                onFinishSession = { nav.navigate(Routes.REVIEW) { launchSingleTop = true } },
                onSettings = { },
            )
        }
        composable(Routes.REVIEW) {
            val vm: ReviewViewModel = viewModel {
                ReviewViewModel(container.store, container.engine, container.media, container.settings)
            }
            ReviewScreen(vm = vm, onBack = { nav.popBackStack() }, onDone = { nav.popBackStack() })
        }
    }
}
