package app.swipesort

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.swipesort.ui.permission.PermissionScreen
import app.swipesort.ui.permission.PhotoAccess
import app.swipesort.ui.permission.PhotoPermissions
import app.swipesort.ui.theme.SwipeSortTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SwipeSortApp).container
        setContent {
            SwipeSortTheme {
                Surface(Modifier.fillMaxSize()) {
                    val context = LocalContext.current
                    var access by remember { mutableStateOf(PhotoPermissions.current(context)) }
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = PhotoPermissions.current(context) }
                    if (access != PhotoAccess.FULL) {
                        PermissionScreen(access) { access = PhotoPermissions.current(context) }
                    } else {
                        var count by remember { mutableIntStateOf(-1) }
                        LaunchedEffect(Unit) { count = container.media.loadIndex().size }
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(if (count < 0) "…" else "$count")
                        }
                    }
                }
            }
        }
    }
}
