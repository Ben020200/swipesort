package app.swipesort.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.swipesort.R
import app.swipesort.domain.Album
import app.swipesort.domain.AlbumNames
import app.swipesort.domain.FolderInfo
import app.swipesort.domain.SwipeDirection
import app.swipesort.ui.theme.SwipeColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf<SwipeDirection?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    fun choose(direction: SwipeDirection, album: Album?) {
        if (!vm.setAlbum(direction, album)) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.settings_same_album)) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SectionTitle(stringResource(R.string.settings_albums))
            AlbumRow(SwipeDirection.UP, albums.up, onPick = { picking = SwipeDirection.UP }, onClear = { choose(SwipeDirection.UP, null) })
            AlbumRow(SwipeDirection.DOWN, albums.down, onPick = { picking = SwipeDirection.DOWN }, onClear = { choose(SwipeDirection.DOWN, null) })
            Text(
                stringResource(R.string.settings_folders_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_about))
            Text(stringResource(R.string.settings_about_body), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Text(stringResource(R.string.settings_google_photos), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            val context = LocalContext.current
            val version = remember {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
            }
            Text(
                stringResource(R.string.settings_version, version ?: "?"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }

    picking?.let { direction ->
        AlbumPickerDialog(
            vm = vm,
            onDismiss = { picking = null },
            onPicked = { album ->
                picking = null
                choose(direction, album)
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun AlbumRow(direction: SwipeDirection, album: Album?, onPick: () -> Unit, onClear: () -> Unit) {
    val up = direction == SwipeDirection.UP
    ListItem(
        modifier = Modifier.clickable(onClick = onPick),
        leadingContent = {
            Icon(
                if (up) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = if (up) SwipeColors.AlbumUp else SwipeColors.AlbumDown,
            )
        },
        headlineContent = { Text(stringResource(if (up) R.string.settings_album_up else R.string.settings_album_down)) },
        supportingContent = { Text(album?.relativePath?.trimEnd('/') ?: stringResource(R.string.settings_album_none)) },
        trailingContent = {
            if (album != null) TextButton(onClick = onClear) { Text(stringResource(R.string.settings_clear)) }
        },
    )
}

@Composable
private fun AlbumPickerDialog(vm: SettingsViewModel, onDismiss: () -> Unit, onPicked: (Album) -> Unit) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadFolders() }
    var name by rememberSaveable { mutableStateOf("") }
    val valid = AlbumNames.validate(name)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_choose_album)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_new_album), style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.settings_new_album_name)) },
                        singleLine = true,
                        isError = name.isNotBlank() && valid == null,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { AlbumNames.newAlbum(name)?.let(onPicked) },
                        enabled = valid != null,
                    ) { Text(stringResource(R.string.settings_create)) }
                }
                Text(
                    if (name.isNotBlank() && valid == null) stringResource(R.string.settings_invalid_name)
                    else stringResource(R.string.settings_new_album_info, valid ?: "…"),
                    style = MaterialTheme.typography.bodySmall,
                )
                HorizontalDivider()
                Text(stringResource(R.string.settings_existing_folders), style = MaterialTheme.typography.titleSmall)
                FolderList(folders, onPicked)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun FolderList(folders: List<FolderInfo>?, onPicked: (Album) -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 280.dp), contentAlignment = Alignment.Center) {
        when {
            folders == null -> CircularProgressIndicator()
            folders.isEmpty() -> Text(stringResource(R.string.settings_no_folders))
            else -> LazyColumn(Modifier.fillMaxWidth()) {
                items(folders, key = { it.relativePath }) { f ->
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { onPicked(Album(f.relativePath)) },
                        headlineContent = { Text(f.relativePath.trimEnd('/')) },
                        supportingContent = { Text(pluralStringResource(R.plurals.settings_folder_count, f.count, f.count)) },
                    )
                }
            }
        }
    }
}
