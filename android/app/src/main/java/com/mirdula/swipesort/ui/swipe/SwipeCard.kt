package com.mirdula.swipesort.ui.swipe

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.ui.common.formatDate
import com.mirdula.swipesort.ui.common.formatDuration
import com.mirdula.swipesort.ui.common.formatSize
import com.mirdula.swipesort.ui.theme.DeleteRed
import com.mirdula.swipesort.ui.theme.KeepGreen

val CardBackground = Color(0xFF15151B)

/**
 * One photo card: the whole photo (aspect-fit) on a dark background, plus date / size / album.
 *
 * @param dragProgress for the top card only: -1 = dragged left to the delete threshold,
 *   +1 = dragged right to the keep threshold. Drives the KEEP / DELETE stamps.
 */
@Composable
fun SwipeCard(
    item: MediaItem,
    modifier: Modifier = Modifier,
    dragProgress: (() -> Float)? = null,
) {
    val context = LocalContext.current
    Column(modifier = modifier.background(CardBackground)) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = item.uri,
                contentDescription = if (item.isVideo) "Video ${item.name}" else "Photo ${item.name}",
                contentScale = ContentScale.Fit,
                // Corrupt file: show a placeholder; the card can still be swiped.
                error = rememberVectorPainter(Icons.Filled.BrokenImage),
                modifier = Modifier.fillMaxSize(),
            )
            if (item.isVideo) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = formatDuration(item.durationMs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            if (dragProgress != null) {
                Stamp(
                    text = "KEEP",
                    color = KeepGreen,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(24.dp)
                        .graphicsLayer {
                            alpha = dragProgress().coerceIn(0f, 1f)
                            rotationZ = -14f
                        },
                )
                Stamp(
                    text = "DELETE",
                    color = DeleteRed,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(24.dp)
                        .graphicsLayer {
                            alpha = (-dragProgress()).coerceIn(0f, 1f)
                            rotationZ = 14f
                        },
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = "${formatDate(item.dateTaken)} · ${formatSize(context, item.size)}",
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = item.bucketName.ifEmpty { "No album" },
                color = Color(0xFFB9B6C6),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Stamp(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = color,
        fontSize = 34.sp,
        fontWeight = FontWeight.Black,
        modifier = modifier
            .background(Color(0x66000000), RoundedCornerShape(10.dp))
            .border(4.dp, color, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 4.dp),
    )
}
