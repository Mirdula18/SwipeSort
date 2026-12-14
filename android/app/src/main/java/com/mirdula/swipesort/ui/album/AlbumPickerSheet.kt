package com.mirdula.swipesort.ui.album

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.domain.Album
import com.mirdula.swipesort.domain.AlbumNames
import com.mirdula.swipesort.ui.common.formatCount
import com.mirdula.swipesort.ui.common.formatDate
import com.mirdula.swipesort.ui.swipe.AlbumPickerState
import com.mirdula.swipesort.ui.theme.AlbumBlue
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * "Move to album" bottom sheet.
 *
 * By default it moves the photo it was opened for. "Select more" switches to a grid of the next
 * photos in the stack (grouped by day) where several can be picked; the chosen album then gets
 * all of them in one go.
 *
 * @param albumForNewName turns a typed name into an album (existing one with that name, or a new
 *   one); null if the name is not allowed.
 * @param onPick called after the sheet has closed, with the chosen album and the ids of the photos
 *   to move (never empty; photos already in that album are left out).
 * @param onDismiss the sheet was closed without choosing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumPickerSheet(
    state: AlbumPickerState,
    albumForNewName: (String) -> Album?,
    onPick: (Album, Set<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var selecting by remember(state.item.id) { mutableStateOf(false) }
    var selected by remember(state.item.id) { mutableStateOf(setOf(state.item.id)) }

    val byId = remember(state.candidates) { state.candidates.associateBy { it.id } }
    /** Selected photos in stack order. */
    val selectedItems = remember(selected, state.candidates) {
        state.candidates.filter { it.id in selected }
    }

    /** The selected photos that are not in [album] yet. */
    fun toMove(album: Album): Set<Long> =
        selected.filterTo(HashSet()) { byId[it]?.relativePath != album.relativePath }

    fun pick(album: Album) {
        val ids = toMove(album)
        if (ids.isEmpty()) return
        scope.launch { sheetState.hide() }.invokeOnCompletion { onPick(album, ids) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        AnimatedContent(
            targetState = selecting,
            transitionSpec = {
                if (targetState) {
                    (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 3 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it / 3 } + fadeOut())
                }
            },
            label = "pickerPage",
        ) { isSelecting ->
            if (isSelecting) {
                SelectPhotosPage(
                    candidates = state.candidates,
                    currentId = state.item.id,
                    selected = selected,
                    onChange = { selected = it.ifEmpty { setOf(state.item.id) } },
                    onDone = { selecting = false },
                )
            } else {
                AlbumsPage(
                    state = state,
                    selectedItems = selectedItems,
                    albumForNewName = albumForNewName,
                    toMove = ::toMove,
                    onSelectMore = { selecting = true },
                    onPick = ::pick,
                )
            }
        }
    }
}

// ---- Page 1: choose the album ------------------------------------------------------------

@Composable
private fun AlbumsPage(
    state: AlbumPickerState,
    selectedItems: List<MediaItem>,
    albumForNewName: (String) -> Album?,
    toMove: (Album) -> Set<Long>,
    onSelectMore: () -> Unit,
    onPick: (Album) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    var newNameError by remember { mutableStateOf<String?>(null) }
    val count = selectedItems.size.coerceAtLeast(1)

    fun create() {
        val error = AlbumNames.validate(newName)
        if (error != null) {
            newNameError = error
            return
        }
        val album = albumForNewName(newName)
        when {
            album == null -> newNameError = "That name can't be used"
            toMove(album).isEmpty() -> newNameError = if (count == 1) {
                "This photo is already in that album"
            } else {
                "These photos are already in that album"
            }
            else -> onPick(album)
        }
    }

    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        // Header: what is being moved + "Select more".
        Row(verticalAlignment = Alignment.CenterVertically) {
            SelectionPreview(selectedItems.ifEmpty { listOf(state.item) })
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Move to album",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                AnimatedContent(
                    targetState = count,
                    transitionSpec = {
                        (slideInVertically { it } + fadeIn()) togetherWith
                            (slideOutVertically { -it } + fadeOut())
                    },
                    label = "selectedCount",
                ) { n ->
                    Text(
                        text = if (n == 1) "1 photo" else "${formatCount(n)} photos",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (n > 1) AlbumBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (n > 1) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
            if (state.candidates.size > 1) {
                FilledTonalButton(onClick = onSelectMore, modifier = Modifier.heightIn(min = 44.dp)) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (count > 1) "Edit" else "Select more")
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search albums") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))

        AnimatedContent(targetState = creating, label = "newAlbum") { isCreating ->
            if (isCreating) {
                Column {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = {
                            newName = it
                            newNameError = null
                        },
                        label = { Text("New album name") },
                        singleLine = true,
                        isError = newNameError != null,
                        shape = RoundedCornerShape(16.dp),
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
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { creating = true }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AlbumBlue.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = AlbumBlue)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = "New album",
                        style = MaterialTheme.typography.titleMedium,
                        color = AlbumBlue,
                    )
                }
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
                        onClick = { onPick(album) },
                        enabled = toMove(album).isNotEmpty(),
                        label = { Text(album.name, maxLines = 1) },
                        shape = RoundedCornerShape(12.dp),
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
                    val moving = toMove(album).size
                    AlbumRow(
                        album = album,
                        moving = moving,
                        selectedCount = count,
                        onClick = { onPick(album) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Up to three of the selected photos, fanned out like a small stack of prints. */
@Composable
private fun SelectionPreview(items: List<MediaItem>) {
    val shown = items.take(3)
    Box(modifier = Modifier.size(width = (56 + 12 * (shown.size - 1)).dp, height = 60.dp)) {
        shown.asReversed().forEachIndexed { reversedIndex, item ->
            val index = shown.size - 1 - reversedIndex
            key(item.id) {
                val rotation by animateFloatAsState(
                    targetValue = if (shown.size == 1) 0f else (index - 1) * 7f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "previewTilt",
                )
                AsyncImage(
                    model = item.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .offset(x = (12 * index).dp, y = 2.dp)
                        .size(56.dp)
                        .graphicsLayer { rotationZ = rotation }
                        .clip(RoundedCornerShape(12.dp))
                        .border(2.dp, MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        }
    }
}

@Composable
private fun AlbumRow(
    album: Album,
    /** How many of the selected photos would move into this album. */
    moving: Int,
    selectedCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val disabled = moving == 0
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !disabled, onClick = onClick)
            .alpha(if (disabled) 0.45f else 1f)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (album.cover != null) {
                AsyncImage(
                    model = album.cover.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(54.dp),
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
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    disabled && selectedCount == 1 -> "This photo is here now"
                    disabled -> "These photos are here now"
                    moving < selectedCount -> "${selectedCount - moving} already here · ${formatCount(moving)} will move"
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
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

// ---- Page 2: select several photos -------------------------------------------------------

private data class Day(val date: LocalDate, val items: List<MediaItem>)

@Composable
private fun SelectPhotosPage(
    candidates: List<MediaItem>,
    currentId: Long,
    selected: Set<Long>,
    onChange: (Set<Long>) -> Unit,
    onDone: () -> Unit,
) {
    val days = remember(candidates) {
        val zone = ZoneId.systemDefault()
        candidates
            .groupBy { Instant.ofEpochMilli(it.dateTaken).atZone(zone).toLocalDate() }
            .map { (date, items) -> Day(date, items) }
    }
    val allSelected = selected.size >= candidates.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(horizontal = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to albums")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Select photos",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                AnimatedContent(
                    targetState = selected.size,
                    transitionSpec = {
                        (slideInVertically { it } + fadeIn()) togetherWith
                            (slideOutVertically { -it } + fadeOut())
                    },
                    label = "gridCount",
                ) { n ->
                    Text(
                        text = "${formatCount(n)} selected",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AlbumBlue,
                    )
                }
            }
            TextButton(
                onClick = {
                    onChange(if (allSelected) setOf(currentId) else candidates.mapTo(HashSet()) { it.id })
                },
            ) { Text(if (allSelected) "Clear" else "Select all") }
        }
        Text(
            text = "Tap photos to add them to the move, or tap a day's \"Select\" to add the whole day.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            days.forEach { day ->
                item(key = "day-${day.date}", span = { GridItemSpan(maxLineSpan) }) {
                    val dayIds = day.items.map { it.id }
                    val dayAll = dayIds.all { it in selected }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, top = 10.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatDate(day.items.first().dateTaken),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = formatCount(day.items.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                onChange(if (dayAll) selected - dayIds.toSet() else selected + dayIds)
                            },
                        ) { Text(if (dayAll) "Unselect" else "Select") }
                    }
                }
                items(day.items, key = { it.id }) { item ->
                    SelectableThumb(
                        item = item,
                        selected = item.id in selected,
                        isCurrent = item.id == currentId,
                        onToggle = {
                            onChange(if (item.id in selected) selected - item.id else selected + item.id)
                        },
                    )
                }
            }
        }

        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp)
                .heightIn(min = 52.dp),
        ) {
            Text(
                text = if (selected.size == 1) "Choose album for 1 photo" else "Choose album for ${formatCount(selected.size)} photos",
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

@Composable
private fun SelectableThumb(
    item: MediaItem,
    selected: Boolean,
    isCurrent: Boolean,
    onToggle: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 0.86f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "thumbScale",
    )
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AlbumBlue.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() }),
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = if (item.isVideo) "Video ${item.name}" else "Photo ${item.name}",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    shape = RoundedCornerShape(8.dp)
                    clip = true
                },
        )
        if (item.isVideo) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .size(20.dp)
                    .background(Color(0x88000000), CircleShape),
            )
        }
        if (isCurrent) {
            Text(
                text = "This one",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(AlbumBlue)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp),
        ) {
            if (!selected) {
                Icon(
                    Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(24.dp)
                        .background(Color(0x66000000), CircleShape),
                )
            }
            AnimatedVisibility(
                visible = selected,
                enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                exit = scaleOut() + fadeOut(),
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = AlbumBlue,
                    modifier = Modifier
                        .size(24.dp)
                        .background(Color.White, CircleShape),
                )
            }
        }
    }
}
