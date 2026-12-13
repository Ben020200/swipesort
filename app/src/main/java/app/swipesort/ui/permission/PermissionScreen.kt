package app.swipesort.ui.permission

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.swipesort.R

/**
 * Shown while access is not FULL. [access] is re-read by the caller on every resume, so returning from
 * the system settings updates it.
 */
@Composable
fun PermissionScreen(access: PhotoAccess, onResult: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var deniedPermanently by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val now = PhotoPermissions.current(context)
        // After a denial, no rationale means the system will no longer show the dialog: go to settings.
        deniedPermanently = now == PhotoAccess.NONE &&
            activity?.shouldShowRequestPermissionRationale(PhotoPermissions.primary) == false
        onResult()
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val partial = access == PhotoAccess.PARTIAL
        Text(
            stringResource(if (partial) R.string.perm_partial_title else R.string.perm_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(
                when {
                    partial -> R.string.perm_partial_body
                    deniedPermanently -> R.string.perm_denied_body
                    else -> R.string.perm_body
                },
            ),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        if (partial || deniedPermanently) {
            Button(onClick = { context.startActivity(PhotoPermissions.appSettingsIntent(context)) }) {
                Text(stringResource(R.string.perm_open_settings))
            }
            if (partial) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { launcher.launch(PhotoPermissions.requested) }) {
                    Text(stringResource(R.string.perm_partial_retry))
                }
            }
        } else {
            Button(onClick = { launcher.launch(PhotoPermissions.requested) }) {
                Text(stringResource(R.string.perm_grant))
            }
        }
    }
}
