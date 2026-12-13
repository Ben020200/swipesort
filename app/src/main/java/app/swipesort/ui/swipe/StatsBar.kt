package app.swipesort.ui.swipe

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.swipesort.R
import app.swipesort.ui.components.MediaFormat
import java.text.NumberFormat

/** Compact stats: left to sort · sorted this session · sorted in total · MB freed (confirmed trash). */
@Composable
fun StatsBar(stats: Stats?, modifier: Modifier = Modifier) {
    val nf = NumberFormat.getIntegerInstance()
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat(stats?.remaining?.let(nf::format) ?: "–", stringResource(R.string.stats_left), Modifier.weight(1f))
            Stat(stats?.sortedThisSession?.let(nf::format) ?: "–", stringResource(R.string.stats_session), Modifier.weight(1f))
            Stat(stats?.sortedTotal?.let(nf::format) ?: "–", stringResource(R.string.stats_total), Modifier.weight(1f))
            Stat(
                stats?.let { stringResource(R.string.size_mb, MediaFormat.megabytes(it.freedBytes)) } ?: "–",
                stringResource(R.string.stats_freed),
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}
