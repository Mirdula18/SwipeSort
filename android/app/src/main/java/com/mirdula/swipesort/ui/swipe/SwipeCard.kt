package com.mirdula.swipesort.ui.swipe

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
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
import com.mirdula.swipesort.ui.theme.AlbumBlue
import com.mirdula.swipesort.ui.theme.DeleteRed
import com.mirdula.swipesort.ui.theme.KeepGreen

val CardBackground = Color(0xFF15151B)

/**
 * One photo card: the whole photo (aspect-fit) on a dark background, plus date / size / album.
 *
 * @param dragProgress for the top card only: -1 = dragged left to the delete threshold,
 *   +1 = dragged right to the keep threshold. Drives the KEEP / DELETE stamps and the colour tint.
 * @param moveProgress for the top card only: 0..1 while it is dragged up or lifted by the album
 *   picker. Drives the MOVE stamp.
 */
@Composable
fun SwipeCard(
    item: MediaItem,
    modifier: Modifier = Modifier,
    dragProgress: (() -> Float)? = null,
    moveProgress: (() -> Float)? = null,
) {
    val context = LocalContext.current
    Box(modifier = modifier.background(CardBackground)) {
        AsyncImage(
            model = item.uri,
            contentDescription = if (item.isVideo) "Video ${item.name}" else "Photo ${item.name}",
            contentScale = ContentScale.Fit,
            // Corrupt file: show a placeholder; the card can still be swiped.
            error = rememberVectorPainter(Icons.Filled.BrokenImage),
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 64.dp),
        )

        // Green / red wash that grows as the card is dragged towards Keep / Delete.
        if (dragProgress != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val p = dragProgress()
                        val color = if (p >= 0f) KeepGreen else DeleteRed
                        val strength = (kotlin.math.abs(p) * 0.22f).coerceIn(0f, 0.28f)
                        if (strength > 0.001f) drawRect(color.copy(alpha = strength))
                    },
            )
        }

        // Information strip at the bottom, over a soft gradient.
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.35f to CardBackground.copy(alpha = 0.85f),
                        1f to CardBackground,
                    ),
                )
                .padding(start = 18.dp, end = 18.dp, top = 28.dp, bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatDate(item.dateTaken),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatSize(context, item.size),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Folder,
                    contentDescription = null,
                    tint = Color(0xFFB9B6C6),
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = item.bucketName.ifEmpty { "No album" },
                    color = Color(0xFFB9B6C6),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (item.isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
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
                    .padding(28.dp)
                    .graphicsLayer {
                        val p = dragProgress().coerceIn(0f, 1f)
                        alpha = p
                        val s = 0.6f + 0.4f * p
                        scaleX = s
                        scaleY = s
                        rotationZ = -14f
                    },
            )
            Stamp(
                text = "DELETE",
                color = DeleteRed,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(28.dp)
                    .graphicsLayer {
                        val p = (-dragProgress()).coerceIn(0f, 1f)
                        alpha = p
                        val s = 0.6f + 0.4f * p
                        scaleX = s
                        scaleY = s
                        rotationZ = 14f
                    },
            )
        }
        if (moveProgress != null) {
            Stamp(
                text = "MOVE",
                color = AlbumBlue,
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        val p = moveProgress().coerceIn(0f, 1f)
                        alpha = p
                        val s = 0.6f + 0.4f * p
                        scaleX = s
                        scaleY = s
                    },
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
        letterSpacing = 2.sp,
        modifier = modifier
            .background(Color(0x88000000), RoundedCornerShape(12.dp))
            .border(4.dp, color, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 4.dp),
    )
}
