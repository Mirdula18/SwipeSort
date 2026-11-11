package com.mirdula.swipesort.ui.swipe

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mirdula.swipesort.domain.Action
import com.mirdula.swipesort.domain.Album
import com.mirdula.swipesort.domain.Filter
import com.mirdula.swipesort.ui.album.AlbumPickerSheet
import com.mirdula.swipesort.ui.common.formatCount
import com.mirdula.swipesort.ui.common.formatMonth
import com.mirdula.swipesort.ui.filter.FilterSheet
import com.mirdula.swipesort.ui.common.formatSize
import com.mirdula.swipesort.ui.theme.AlbumBlue
import com.mirdula.swipesort.ui.theme.DeleteRed
import com.mirdula.swipesort.ui.theme.KeepGreen
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest

/** Main screen: the card stack, the "N left" counter and the delete / undo / keep buttons. */
@Composable
fun SwipeScreen(
    state: SwipeUiState,
    events: Flow<SwipeEvent>,
    limitedAccess: Boolean,
    hapticsEnabled: Boolean,
    onAction: (Action) -> Unit,
    onUndo: () -> Unit,
    onOpenAlbumPicker: () -> Unit,
    onDismissAlbumPicker: () -> Unit,
    albumForNewName: (String) -> Album?,
    onSetFilter: (Filter) -> Unit,
    onLoadFilterAlbums: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenViewer: () -> Unit,
    onChangeAccess: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showFilters by rememberSaveable { mutableStateOf(false) }

    if (showFilters) {
        FilterSheet(
            filter = state.filter,
            albums = state.filterAlbums,
            onChange = onSetFilter,
            onOpenTimeline = {
                showFilters = false
                onOpenTimeline()
            },
            onDismiss = { showFilters = false },
        )
    }
    val currentOnUndo by rememberUpdatedState(onUndo)

    // "Kept · Undo" for 4 seconds after each action. A newer event replaces the older snackbar.
    LaunchedEffect(events) {
        events.collectLatest { event ->
            when (event) {
                is SwipeEvent.Acted -> {
                    val result = snackbarHostState.showSnackbar(
                        message = when (event.action) {
                            Action.Keep -> "Kept"
                            Action.Delete -> "Marked to delete"
                            is Action.Move -> "Moved to ${event.action.albumName}"
                        },
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) currentOnUndo()
                }

                SwipeEvent.Undone -> Unit // collectLatest already dismissed the old snackbar
            }
        }
    }

    // Button presses and album choices are sent to the card stack so they use the same
    // fly-off animation as a finger swipe.
    val commands = remember {
        MutableSharedFlow<Action>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    }

    state.albumPicker?.let { picker ->
        AlbumPickerSheet(
            state = picker,
            albumForNewName = albumForNewName,
            onPick = { album ->
                onDismissAlbumPicker()
                commands.tryEmit(Action.Move(album.name, album.relativePath))
            },
            onDismiss = onDismissAlbumPicker,
        )
    }

    Scaffold(
        topBar = {
            TopBar(
                state = state,
                onOpenSettings = onOpenSettings,
                onOpenFilters = {
                    onLoadFilterAlbums()
                    showFilters = true
                },
                onOpenTimeline = onOpenTimeline,
                onOpenReview = onOpenReview,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (limitedAccess) {
                LimitedAccessBanner(onChangeAccess)
                Spacer(Modifier.height(8.dp))
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    state.loading -> CircularProgressIndicator()

                    state.cards.isNotEmpty() -> CardStack(
                        cards = state.cards,
                        commands = commands,
                        hapticsEnabled = hapticsEnabled,
                        locked = state.albumPicker != null,
                        onLongPress = onOpenAlbumPicker,
                        onTap = onOpenViewer,
                        onSwiped = onAction,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 4.dp, bottom = 32.dp),
                    )

                    state.emptyGallery -> EmptyGallery()

                    state.filteredOut -> FilteredOut(
                        filter = state.filter,
                        onClear = { onSetFilter(Filter()) },
                        onOpenTimeline = onOpenTimeline,
                    )
                    else -> AllDone(state, onOpenReview)
                }
            }

            ActionButtons(
                hasCard = state.cards.isNotEmpty(),
                canUndo = state.canUndo,
                onDelete = { commands.tryEmit(Action.Delete) },
                onKeep = { commands.tryEmit(Action.Keep) },
                onAlbum = onOpenAlbumPicker,
                onUndo = onUndo,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun TopBar(
    state: SwipeUiState,
    onOpenSettings: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenReview: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings")
            }
            IconButton(onClick = onOpenFilters) {
                Icon(
                    Icons.Filled.Tune,
                    contentDescription = if (state.filter.isActive) "Filters (active)" else "Filters",
                    tint = if (state.filter.isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            IconButton(onClick = onOpenTimeline) {
                Icon(
                    Icons.Filled.CalendarMonth,
                    contentDescription = "Timeline: jump to a month",
                    tint = if (state.filter.month != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (state.loading) "" else "${formatCount(state.remaining)} left",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                // What is being cleaned right now, e.g. "March 2024 · Screenshots".
                val scope = listOfNotNull(
                    state.filter.month?.let { formatMonth(it) },
                    state.filter.albumName,
                ).joinToString(" · ")
                if (scope.isNotEmpty()) {
                    Text(
                        text = scope,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            PendingBadge(state.pendingCount, onOpenReview)
        }
    }
}

/** "Review N": how many photos are waiting to be deleted or moved. Opens the Review screen. */
@Composable
private fun PendingBadge(count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(end = 8.dp)
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = "Open review", onClick = onClick)
            .padding(vertical = 8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Review, $count waiting"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.PendingActions,
            contentDescription = null,
            tint = if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(text = formatCount(count), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ActionButtons(
    hasCard: Boolean,
    canUndo: Boolean,
    onDelete: () -> Unit,
    onKeep: () -> Unit,
    onAlbum: () -> Unit,
    onUndo: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledIconButton(
            onClick = onDelete,
            enabled = hasCard,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = DeleteRed,
                contentColor = Color.White,
            ),
            modifier = Modifier.size(68.dp),
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Delete", modifier = Modifier.size(34.dp))
        }
        FilledTonalIconButton(
            onClick = onUndo,
            enabled = canUndo,
            modifier = Modifier.size(52.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
        }
        FilledIconButton(
            onClick = onAlbum,
            enabled = hasCard,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = AlbumBlue,
                contentColor = Color.White,
            ),
            modifier = Modifier.size(52.dp),
        ) {
            Icon(Icons.Filled.Folder, contentDescription = "Move to album")
        }
        FilledIconButton(
            onClick = onKeep,
            enabled = hasCard,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = KeepGreen,
                contentColor = Color.White,
            ),
            modifier = Modifier.size(68.dp),
        ) {
            Icon(Icons.Filled.Check, contentDescription = "Keep", modifier = Modifier.size(34.dp))
        }
    }
}

@Composable
private fun AllDone(state: SwipeUiState, onOpenReview: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "All caught up 🎉",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Text(text = "This session", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        StatLine("Kept", formatCount(state.session.kept))
        StatLine("Marked to delete", formatCount(state.session.toDelete))
        StatLine("Marked to move", formatCount(state.session.moved))
        StatLine("Space to free", formatSize(context, state.session.bytesToFree))
        if (state.pendingCount > 0) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = "${formatCount(state.pendingCount)} photos are waiting to be deleted or moved. " +
                    "They are still on your phone until you apply.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onOpenReview, modifier = Modifier.heightIn(min = 52.dp)) {
                Text("Review & apply")
            }
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(text = value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
    }
}

/** The stack is empty only because of the filter. */
@Composable
private fun FilteredOut(filter: Filter, onClear: () -> Unit, onOpenTimeline: () -> Unit) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (filter.month != null) {
                "${formatMonth(filter.month)} is done \uD83C\uDF89"
            } else {
                "Nothing left for this filter"
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "There are more photos outside this filter.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onOpenTimeline, modifier = Modifier.heightIn(min = 52.dp)) {
            Text("Pick another month")
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Show everything")
        }
    }
}

@Composable
private fun EmptyGallery() {
    Text(
        text = "No photos found.\n\nTake a few photos with the camera, " +
            "or open Settings (top left) to add test photos.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(24.dp),
    )
}

@Composable
private fun LimitedAccessBanner(onChange: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Change photo access", onClick = onChange),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "You gave access to some photos only",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "Change",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
