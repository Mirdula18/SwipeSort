package com.mirdula.swipesort.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.domain.MonthGroup
import com.mirdula.swipesort.ui.common.formatCount
import com.mirdula.swipesort.ui.common.formatMonth
import com.mirdula.swipesort.ui.common.formatSize
import kotlinx.coroutines.launch
import java.time.YearMonth

private const val PREVIEW_COLUMNS = 4

/**
 * Timeline: every month that still has photos to review, newest first, each with a few
 * previews. Tap a month to clean only that month. Year chips at the top jump to a year.
 *
 * @param groups null while loading.
 * @param selected the month currently used as filter (highlighted), if any.
 * @param onPick the chosen month, or null for "All dates".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(
    groups: List<MonthGroup>?,
    selected: YearMonth?,
    onPick: (YearMonth?) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Index of the first month of each year in the list (+1 for the "All dates" row).
    val yearIndex = remember(groups) {
        val map = LinkedHashMap<Int, Int>()
        groups?.forEachIndexed { index, group -> map.getOrPut(group.month.year) { index + 1 } }
        map
    }

    // Open at the month that is currently selected.
    LaunchedEffect(groups) {
        val index = groups?.indexOfFirst { it.month == selected } ?: -1
        if (index >= 0) listState.scrollToItem(index + 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Timeline") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        when {
            groups == null -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }

            groups.isEmpty() -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Nothing left to review here.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp),
                )
            }

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                // Jump to a year.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                ) {
                    yearIndex.forEach { (year, index) ->
                        FilterChip(
                            selected = false,
                            onClick = { scope.launch { listState.animateScrollToItem(index) } },
                            label = { Text(year.toString()) },
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "all") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onPick(null) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "All dates",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "${formatCount(groups.sumOf { it.count })} items in " +
                                            "${formatCount(groups.size)} months",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                            }
                        }
                    }
                    items(groups, key = { it.month.toString() }) { group ->
                        MonthCard(group, isSelected = group.month == selected, onClick = { onPick(group.month) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthCard(group: MonthGroup, isSelected: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    Surface(
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClickLabel = "Clean ${formatMonth(group.month)}", onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatMonth(group.month),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    val photos = group.count - group.videoCount
                    val parts = buildList {
                        if (photos > 0) add("${formatCount(photos)} ${if (photos == 1) "photo" else "photos"}")
                        if (group.videoCount > 0) {
                            add("${formatCount(group.videoCount)} ${if (group.videoCount == 1) "video" else "videos"}")
                        }
                        add(formatSize(context, group.bytes))
                    }
                    Text(
                        text = parts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
            Spacer(Modifier.height(10.dp))
            // Previews: newest items of the month, 4 per row.
            group.previews.chunked(PREVIEW_COLUMNS).forEachIndexed { rowIndex, row ->
                if (rowIndex > 0) Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEachIndexed { index, item ->
                        val isLast = rowIndex * PREVIEW_COLUMNS + index == group.previews.lastIndex
                        val more = group.count - group.previews.size
                        PreviewThumb(
                            item = item,
                            moreLabel = if (isLast && more > 0) "+${formatCount(more)}" else null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Keep thumbnails the same size when the row is not full.
                    repeat(PREVIEW_COLUMNS - row.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewThumb(item: MediaItem, moreLabel: String?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            error = rememberVectorPainter(Icons.Filled.BrokenImage),
            modifier = Modifier.fillMaxSize(),
        )
        if (item.isVideo) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "Video",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(3.dp)
                    .size(18.dp),
            )
        }
        if (moreLabel != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = moreLabel,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
