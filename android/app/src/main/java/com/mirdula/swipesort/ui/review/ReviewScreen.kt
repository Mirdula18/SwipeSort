package com.mirdula.swipesort.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mirdula.swipesort.data.media.MediaActions
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.ui.common.SystemConfirmEffect
import com.mirdula.swipesort.ui.common.formatCount
import com.mirdula.swipesort.ui.common.formatSize

/** Review & apply: pending deletes and moves, un-mark by tapping, then Apply. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    state: ReviewUiState,
    actions: MediaActions,
    onUnmark: (Long) -> Unit,
    onApply: () -> Unit,
    onClaimConfirm: (Int) -> Boolean,
    onConfirmResult: (Boolean) -> Unit,
    onDismissResult: () -> Unit,
    onOpenTrash: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // Android's own confirmation dialog. Cancel there = nothing changes.
    SystemConfirmEffect(state.confirm, actions, onClaimConfirm, onConfirmResult)

    state.result?.let { result ->
        ResultDialog(result, onDismiss = onDismissResult, onOpenTrash = onOpenTrash)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Review") },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !state.applying) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (state.applying) {
                    Text(
                        text = state.progress ?: "Working…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                }
                Button(
                    onClick = onApply,
                    enabled = !state.applying && !state.loading && state.total > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) {
                    Text(if (state.total > 0) "Apply (${formatCount(state.total)})" else "Apply")
                }
                Text(
                    text = "Android will ask you to confirm before anything is moved or deleted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text("Delete (${formatCount(state.deletes.size)})") },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text("Move (${formatCount(state.moveCount)})") },
                )
            }

            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                tab == 0 -> if (state.deletes.isEmpty()) {
                    EmptyTab("Nothing marked to delete.\nSwipe a photo left to mark it.")
                } else {
                    PhotoGrid {
                        header("delete-header") {
                            HeaderText(
                                "Frees ≈ ${formatSize(context, state.deleteBytes)} · " +
                                    "Tap a photo to keep it instead",
                            )
                        }
                        items(state.deletes, key = { it.id }) { item ->
                            Thumb(item, enabled = !state.applying, onClick = { onUnmark(item.id) })
                        }
                    }
                }

                else -> if (state.moveGroups.isEmpty()) {
                    EmptyTab("Nothing marked to move.\nTouch and hold a photo to pick an album.")
                } else {
                    PhotoGrid {
                        state.moveGroups.forEach { group ->
                            header("move-${group.relativePath}") {
                                Column {
                                    Text(
                                        text = "To ${group.albumName} (${formatCount(group.items.size)})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = group.relativePath.trimEnd('/') + " · Tap a photo to cancel its move",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            items(group.items, key = { it.id }) { item ->
                                Thumb(item, enabled = !state.applying, onClick = { onUnmark(item.id) })
                            }
                        }
                    }
                }
            }
        }
    }
}

private class GridBuilder(val scope: androidx.compose.foundation.lazy.grid.LazyGridScope) {
    fun header(key: String, content: @Composable () -> Unit) {
        scope.item(key = key, span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.padding(top = 8.dp, bottom = 4.dp)) { content() }
        }
    }

    fun items(list: List<MediaItem>, key: (MediaItem) -> Any, content: @Composable (MediaItem) -> Unit) {
        scope.items(list, key = key) { content(it) }
    }
}

@Composable
private fun PhotoGrid(content: GridBuilder.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        GridBuilder(this).content()
    }
}

@Composable
private fun HeaderText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun EmptyTab(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(24.dp),
        )
    }
}

@Composable
private fun Thumb(item: MediaItem, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(
                enabled = enabled,
                onClickLabel = "Take out of the queue",
                onClick = onClick,
            ),
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            error = rememberVectorPainter(Icons.Filled.BrokenImage),
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(Color(0x99000000)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
        if (item.isVideo) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .size(20.dp),
            )
        }
    }
}

@Composable
private fun ResultDialog(result: ApplyResult, onDismiss: () -> Unit, onOpenTrash: () -> Unit) {
    val context = LocalContext.current
    val nothingDone = result.deleted == 0 && result.moved == 0 && result.failed.isEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    result.cancelled && nothingDone -> "Cancelled"
                    result.cancelled -> "Stopped part-way"
                    else -> "Done"
                },
            )
        },
        text = {
            Column {
                if (result.cancelled && nothingDone) {
                    Text("Nothing was changed. Your queue is still here.")
                } else {
                    Text(
                        text = "Deleted ${formatCount(result.deleted)} · " +
                            "Moved ${formatCount(result.moved)} · " +
                            "Freed ${formatSize(context, result.freedBytes)}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (result.deleted > 0 && !result.permanent) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Deleted photos are in the Android trash for about 30 days. " +
                                "You can bring them back from Settings → Trash.",
                        )
                    }
                    if (result.cancelled) {
                        Spacer(Modifier.height(8.dp))
                        Text("You cancelled a confirmation, so the rest is still in the queue.")
                    }
                }
                if (result.failed.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Could not be changed (${result.failed.size}) and removed from the queue:",
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        result.failed.take(8).joinToString("\n") +
                            if (result.failed.size > 8) "\n…and ${result.failed.size - 8} more" else "",
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        dismissButton = if (result.deleted > 0 && !result.permanent) {
            {
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenTrash()
                    },
                ) { Text("Open Trash") }
            }
        } else {
            null
        },
    )
}
