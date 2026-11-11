package com.mirdula.swipesort.ui.album

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mirdula.swipesort.domain.Album
import com.mirdula.swipesort.domain.AlbumNames
import com.mirdula.swipesort.ui.common.formatCount
import com.mirdula.swipesort.ui.swipe.AlbumPickerState
import com.mirdula.swipesort.ui.theme.AlbumBlue
import kotlinx.coroutines.launch

/**
 * "Move to album" bottom sheet.
 *
 * @param albumForNewName turns a typed name into an album (existing one with that name, or a new
 *   one); null if the name is not allowed.
 * @param onPick called after the sheet has closed, with the chosen album.
 * @param onDismiss the sheet was closed without choosing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumPickerSheet(
    state: AlbumPickerState,
    albumForNewName: (String) -> Album?,
    onPick: (Album) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    var newNameError by remember { mutableStateOf<String?>(null) }

    val currentPath = state.item.relativePath

    fun pick(album: Album) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onPick(album) }
    }

    fun create() {
        val error = AlbumNames.validate(newName)
        if (error != null) {
            newNameError = error
            return
        }
        val album = albumForNewName(newName)
        when {
            album == null -> newNameError = "That name can't be used"
            album.relativePath == currentPath -> newNameError = "This photo is already in that album"
            else -> pick(album)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(
                text = "Move to album",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search albums") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))

            if (creating) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = {
                        newName = it
                        newNameError = null
                    },
                    label = { Text("New album name") },
                    singleLine = true,
                    isError = newNameError != null,
                    supportingText = {
                        Text(newNameError ?: "${AlbumNames.clean(newName).length} / ${AlbumNames.MAX_LENGTH}")
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { create() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            creating = false
                            newName = ""
                            newNameError = null
                        },
                    ) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { create() }) { Text("Create") }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { creating = true }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = AlbumBlue)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "New album",
                        style = MaterialTheme.typography.titleMedium,
                        color = AlbumBlue,
                    )
                }
            }

            if (state.recent.isNotEmpty() && query.isBlank()) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Recent:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.recent.forEach { album ->
                        Spacer(Modifier.width(8.dp))
                        SuggestionChip(
                            onClick = { pick(album) },
                            enabled = album.relativePath != currentPath,
                            label = { Text(album.name, maxLines = 1) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "All albums",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))

            val shown = remember(state.albums, query) {
                val q = query.trim()
                if (q.isEmpty()) state.albums else state.albums.filter { it.name.contains(q, ignoreCase = true) }
            }

            when {
                state.loading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }

                shown.isEmpty() -> Text(
                    text = if (query.isBlank()) {
                        "No albums yet. Tap \"New album\" to create one."
                    } else {
                        "No album matches \"${query.trim()}\"."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )

                else -> LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(shown, key = { it.relativePath }) { album ->
                        AlbumRow(
                            album = album,
                            isCurrent = album.relativePath == currentPath,
                            onClick = { pick(album) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AlbumRow(album: Album, isCurrent: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !isCurrent, onClick = onClick)
            .alpha(if (isCurrent) 0.45f else 1f)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (album.cover != null) {
                AsyncImage(
                    model = album.cover.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(52.dp),
                )
            } else {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = AlbumBlue)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    isCurrent -> "This photo is here now"
                    album.count == 0 -> "New album"
                    else -> album.relativePath.trimEnd('/')
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (album.count > 0) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatCount(album.count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
