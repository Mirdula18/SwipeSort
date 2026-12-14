package com.mirdula.swipesort.ui.swipe

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mirdula.swipesort.domain.Action
import com.mirdula.swipesort.domain.Album
import com.mirdula.swipesort.domain.Filter
import com.mirdula.swipesort.ui.album.AlbumPickerSheet
import com.mirdula.swipesort.ui.common.formatCount
import com.mirdula.swipesort.ui.common.formatMonth
import com.mirdula.swipesort.ui.common.formatSize
import com.mirdula.swipesort.ui.filter.FilterSheet
import com.mirdula.swipesort.ui.theme.AccentViolet
import com.mirdula.swipesort.ui.theme.AlbumBlue
import com.mirdula.swipesort.ui.theme.DeleteRed
import com.mirdula.swipesort.ui.theme.KeepGreen
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

/** What the middle of the screen shows. Changes are cross-faded. */
private enum class Content { LOADING, CARDS, EMPTY_GALLERY, FILTERED_OUT, ALL_DONE }

/** Main screen: the card stack, the "N left" counter and the delete / undo / album / keep buttons. */
@Composable
fun SwipeScreen(
    state: SwipeUiState,
    events: Flow<SwipeEvent>,
    limitedAccess: Boolean,
    hapticsEnabled: Boolean,
    onAction: (Action) -> Unit,
    onMoveGroup: (Set<Long>, Action.Move) -> Unit,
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
                            is Action.Move -> if (event.count > 1) {
                                "Moved ${formatCount(event.count)} photos to ${event.action.albumName}"
                            } else {
                                "Moved to ${event.action.albumName}"
                            }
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

    /** Photos of a group move whose fly-off animation is running (empty otherwise). */
    var groupMove by remember { mutableStateOf<Set<Long>>(emptySet()) }

    /** -1 .. +1 while the top card is dragged towards Delete / Keep (written by the stack). */
    val dragProgress = remember { mutableFloatStateOf(0f) }

    state.albumPicker?.let { picker ->
        AlbumPickerSheet(
            state = picker,
            albumForNewName = albumForNewName,
            onPick = { album, ids ->
                onDismissAlbumPicker()
                val move = Action.Move(album.name, album.relativePath)
                val topId = state.cards.firstOrNull()?.id
                when {
                    // Only the top card: the usual fly-up.
                    ids.size == 1 && topId in ids -> commands.tryEmit(move)
                    // Several photos including the top card: they fly up together.
                    topId != null && topId in ids -> {
                        groupMove = ids
                        commands.tryEmit(move)
                    }
                    // The top card was left out of the selection: it stays where it is.
                    else -> onMoveGroup(ids, move)
                }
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
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(16.dp),
                    actionColor = MaterialTheme.colorScheme.inversePrimary,
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(visible = limitedAccess) {
                Column {
                    LimitedAccessBanner(onChangeAccess)
                    Spacer(Modifier.height(8.dp))
                }
            }

            val content = when {
                state.loading -> Content.LOADING
                state.cards.isNotEmpty() -> Content.CARDS
                state.emptyGallery -> Content.EMPTY_GALLERY
                state.filteredOut -> Content.FILTERED_OUT
                else -> Content.ALL_DONE
            }
            // The last card flew off: the buttons and the glow go back to normal.
            LaunchedEffect(content) {
                if (content != Content.CARDS) dragProgress.floatValue = 0f
            }

            AnimatedContent(
                targetState = content,
                transitionSpec = {
                    (fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.92f)) togetherWith
                        fadeOut(tween(180))
                },
                contentAlignment = Alignment.Center,
                label = "swipeContent",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { shown ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (shown) {
                        Content.LOADING -> CircularProgressIndicator()

                        Content.CARDS -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                // A soft green / red glow on the side the card is dragged to.
                                .drawBehind {
                                    val p = dragProgress.floatValue
                                    val strength = abs(p).coerceAtMost(1f)
                                    if (strength > 0.02f) {
                                        val color = if (p > 0f) KeepGreen else DeleteRed
                                        drawRect(
                                            Brush.radialGradient(
                                                colors = listOf(color.copy(alpha = 0.30f * strength), Color.Transparent),
                                                center = Offset(if (p > 0f) size.width else 0f, size.height / 2f),
                                                radius = size.width * 0.9f,
                                            ),
                                        )
                                    }
                                },
                        ) {
                            CardStack(
                                cards = state.cards,
                                commands = commands,
                                groupIds = { groupMove },
                                undone = state.undone,
                                dragProgress = dragProgress,
                                hapticsEnabled = hapticsEnabled,
                                locked = state.albumPicker != null,
                                onLongPress = onOpenAlbumPicker,
                                onTap = onOpenViewer,
                                onSwiped = { action ->
                                    val group = groupMove
                                    groupMove = emptySet()
                                    if (action is Action.Move && group.size > 1) {
                                        onMoveGroup(group, action)
                                    } else {
                                        onAction(action)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = 4.dp, bottom = 28.dp),
                            )
                        }

                        Content.EMPTY_GALLERY -> EmptyGallery()

                        Content.FILTERED_OUT -> FilteredOut(
                            filter = state.filter,
                            onClear = { onSetFilter(Filter()) },
                            onOpenTimeline = onOpenTimeline,
                        )

                        Content.ALL_DONE -> AllDone(state, onOpenReview)
                    }
                }
            }

            ActionButtons(
                hasCard = state.cards.isNotEmpty(),
                canUndo = state.canUndo,
                dragProgress = { dragProgress.floatValue },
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
        Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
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
                    // The number rolls up / down as photos are done or undone.
                    AnimatedContent(
                        targetState = state.remaining,
                        transitionSpec = {
                            if (targetState < initialState) {
                                (slideInVertically { it } + fadeIn()) togetherWith
                                    (slideOutVertically { -it } + fadeOut())
                            } else {
                                (slideInVertically { -it } + fadeIn()) togetherWith
                                    (slideOutVertically { it } + fadeOut())
                            }
                        },
                        label = "remaining",
                    ) { remaining ->
                        Text(
                            text = if (state.loading) "" else "${formatCount(remaining)} left",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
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

            // This session's progress through what is left.
            val total = state.doneThisSession + state.remaining
            val target = if (total > 0) state.doneThisSession.toFloat() / total else 0f
            val progress by animateFloatAsState(
                targetValue = target,
                animationSpec = spring(stiffness = Spring.StiffnessLow),
                label = "sessionProgress",
            )
            AnimatedVisibility(visible = !state.loading && state.doneThisSession > 0) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(3.dp)
                        .clip(CircleShape),
                )
            }
        }
    }
}

/** "Review N": how many photos are waiting to be deleted or moved. Opens the Review screen. */
@Composable
private fun PendingBadge(count: Int, onClick: () -> Unit) {
    // Little bounce whenever something is added to the queue.
    val bump = remember { Animatable(1f) }
    var lastCount by remember { mutableIntStateOf(count) }
    LaunchedEffect(count) {
        if (count > lastCount) {
            bump.snapTo(1.25f)
            bump.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium))
        }
        lastCount = count
    }
    val active = count > 0
    Row(
        modifier = Modifier
            .padding(end = 8.dp)
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = "Open review", onClick = onClick)
            .padding(vertical = 8.dp)
            .graphicsLayer {
                scaleX = bump.value
                scaleY = bump.value
            }
            .clip(CircleShape)
            .background(
                if (active) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Review, $count waiting"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.PendingActions,
            contentDescription = null,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        AnimatedContent(
            targetState = count,
            transitionSpec = {
                (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut())
            },
            label = "pendingCount",
        ) { n ->
            Text(
                text = formatCount(n),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (n > 0) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun ActionButtons(
    hasCard: Boolean,
    canUndo: Boolean,
    dragProgress: () -> Float,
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
        ActionCircle(
            icon = Icons.Filled.Close,
            label = "Delete",
            color = DeleteRed,
            size = 68.dp,
            iconSize = 34.dp,
            enabled = hasCard,
            emphasis = { -dragProgress() },
            onClick = onDelete,
        )
        ActionCircle(
            icon = Icons.AutoMirrored.Filled.Undo,
            label = "Undo",
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            size = 52.dp,
            iconSize = 24.dp,
            enabled = canUndo,
            emphasis = { 0f },
            onClick = onUndo,
        )
        ActionCircle(
            icon = Icons.Filled.Folder,
            label = "Move to album",
            color = AlbumBlue,
            size = 52.dp,
            iconSize = 24.dp,
            enabled = hasCard,
            emphasis = { 0f },
            onClick = onAlbum,
        )
        ActionCircle(
            icon = Icons.Filled.Check,
            label = "Keep",
            color = KeepGreen,
            size = 68.dp,
            iconSize = 34.dp,
            enabled = hasCard,
            emphasis = { dragProgress() },
            onClick = onKeep,
        )
    }
}

/**
 * Round action button that squashes when pressed and grows while the card is dragged towards
 * its action ([emphasis] 0..1, read while drawing only).
 */
@Composable
private fun ActionCircle(
    icon: ImageVector,
    label: String,
    color: Color,
    size: Dp,
    iconSize: Dp,
    enabled: Boolean,
    emphasis: () -> Float,
    onClick: () -> Unit,
    contentColor: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = color,
            contentColor = contentColor,
        ),
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                val e = emphasis().coerceIn(0f, 1f)
                val s = pressScale * (1f + 0.18f * e)
                scaleX = s
                scaleY = s
                shape = CircleShape
                shadowElevation = if (enabled) (4f + 8f * e).dp.toPx() else 0f
            },
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun AllDone(state: SwipeUiState, onOpenReview: () -> Unit) {
    val context = LocalContext.current
    val pulse = rememberInfiniteTransition(label = "celebrate")
    val glow by pulse.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "celebrateScale",
    )
    Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .graphicsLayer {
                    scaleX = glow
                    scaleY = glow
                }
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(AccentViolet, AlbumBlue))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Celebration,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(48.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "All caught up",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "This session",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(0, Icons.Filled.Favorite, "Kept", formatCount(state.session.kept), KeepGreen, Modifier.weight(1f))
            StatTile(1, Icons.Filled.Delete, "To delete", formatCount(state.session.toDelete), DeleteRed, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(2, Icons.Filled.Folder, "To move", formatCount(state.session.moved), AlbumBlue, Modifier.weight(1f))
            StatTile(
                3,
                Icons.Filled.Storage,
                "Space to free",
                formatSize(context, state.session.bytesToFree),
                AccentViolet,
                Modifier.weight(1f),
            )
        }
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

/** One number on the All-caught-up screen; the tiles slide in one after the other. */
@Composable
private fun StatTile(
    order: Int,
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visible,
        enter = fadeIn(tween(400, delayMillis = 90 * order)) +
            slideInVertically(tween(400, delayMillis = 90 * order)) { it / 2 },
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text(text = value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The stack is empty only because of the filter. */
@Composable
private fun FilteredOut(filter: Filter, onClear: () -> Unit, onOpenTimeline: () -> Unit) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RoundIcon(Icons.Filled.CalendarMonth, AccentViolet)
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (filter.month != null) {
                "${formatMonth(filter.month)} is done 🎉"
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
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RoundIcon(Icons.Filled.PhotoLibrary, AlbumBlue)
        Spacer(Modifier.height(16.dp))
        Text(
            text = "No photos found",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Take a few photos with the camera, or open Settings (top left) to add test photos.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, color: Color) {
    Box(
        modifier = Modifier
            .size(80.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(40.dp))
    }
}

@Composable
private fun LimitedAccessBanner(onChange: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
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
