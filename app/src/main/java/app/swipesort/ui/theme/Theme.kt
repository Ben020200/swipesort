package app.swipesort.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Brand = Color(0xFF5B4BDB)

private val LightColors = lightColorScheme(primary = Brand, secondary = Color(0xFF625B71))
private val DarkColors = darkColorScheme(primary = Color(0xFFC6BFFF), secondary = Color(0xFFCCC2DC))

/** Colors for the four swipe directions, shared by overlays, labels and the review screen. */
object SwipeColors {
    val Keep = Color(0xFF2E9E5B)
    val Delete = Color(0xFFD93A3A)
    val AlbumUp = Color(0xFF2F7BE0)
    val AlbumDown = Color(0xFFE08A1E)
}

@Composable
fun SwipeSortTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
