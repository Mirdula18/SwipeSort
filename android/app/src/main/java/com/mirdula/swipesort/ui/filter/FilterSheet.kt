package com.mirdula.swipesort.ui.filter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mirdula.swipesort.domain.Album
import com.mirdula.swipesort.domain.Filter
import com.mirdula.swipesort.domain.MediaType
import com.mirdula.swipesort.domain.SortOrder
import com.mirdula.swipesort.ui.common.formatCount
import com.mirdula.swipesort.ui.common.formatMonth

/** Filters for the swipe stack. Every change is applied immediately. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(
    filter: Filter,
    albums: List<Album>,
    onChange: (Filter) -> Unit,
    onOpenTimeline: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var albumsOpen by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Filters",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (filter.isActive) {
                    TextButton(onClick = { onChange(Filter()) }) { Text("Clear all") }
                }
            }

            SectionTitle("Show")
            ChipRow {
                Choice("Both", filter.type == MediaType.BOTH) { onChange(filter.copy(type = MediaType.BOTH)) }
                Choice("Photos", filter.type == MediaType.PHOTOS) { onChange(filter.copy(type = MediaType.PHOTOS)) }
                Choice("Videos", filter.type == MediaType.VIDEOS) { onChange(filter.copy(type = MediaType.VIDEOS)) }
            }

            SectionTitle("Order")
            ChipRow {
                Choice("Newest first", filter.order == SortOrder.NEWEST) { onChange(filter.copy(order = SortOrder.NEWEST)) }
                Choice("Oldest first", filter.order == SortOrder.OLDEST) { onChange(filter.copy(order = SortOrder.OLDEST)) }
                Choice("Random", filter.order == SortOrder.RANDOM) { onChange(filter.copy(order = SortOrder.RANDOM)) }
                Choice("Largest first", filter.order == SortOrder.LARGEST) { onChange(filter.copy(order = SortOrder.LARGEST)) }
            }

            SectionTitle("Date")
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onOpenTimeline) {
                    Icon(Icons.Filled.CalendarMonth, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(filter.month?.let { formatMonth(it) } ?: "Any date · open timeline")
                }
                if (filter.month != null) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { onChange(filter.copy(month = null)) }) { Text("Any date") }
                }
            }

            SectionTitle("From album")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { albumsOpen = !albumsOpen }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = filter.albumName ?: "All albums",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    if (albumsOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (albumsOpen) "Hide albums" else "Show albums",
                )
            }
            if (albumsOpen) {
                // Fixed height: a scrolling list inside the scrolling sheet.
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                ) {
                    item(key = "all") {
                        AlbumChoice("All albums", null, null, filter.albumPath == null) {
                            onChange(filter.copy(albumPath = null, albumName = null))
                            albumsOpen = false
                        }
                    }
                    items(albums, key = { it.relativePath }) { album ->
                        AlbumChoice(
                            name = album.name,
                            path = album.relativePath.trimEnd('/'),
                            count = album.count,
                            selected = filter.albumPath == album.relativePath,
                        ) {
                            onChange(filter.copy(albumPath = album.relativePath, albumName = album.name))
                            albumsOpen = false
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
    )
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.padding(end = 8.dp),
    )
}

@Composable
private fun AlbumChoice(name: String, path: String?, count: Int?, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (path != null) {
                Text(
                    text = path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (count != null) {
            Text(
                text = formatCount(count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
        }
    }
}
