package com.mirdula.swipesort.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val BRAND = "MECXN UTILITIES"

/** Small, quiet brand line for screen footers. */
@Composable
fun BrandFooter(modifier: Modifier = Modifier) {
    Text(
        text = BRAND,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 3.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Minimal loader: the app name over the brand line, with a light sweeping across the brand. */
@Composable
fun BrandLoader(modifier: Modifier = Modifier) {
    val progress by rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer",
    )
    val base = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val highlight = MaterialTheme.colorScheme.onSurface
    // The band starts left of the text and leaves on the right; sizes are in pixels.
    val band = 220f
    val x = -band + progress * 900f
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "SwipeSort",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = BRAND,
            style = MaterialTheme.typography.labelLarge.copy(
                letterSpacing = 4.sp,
                brush = Brush.linearGradient(
                    colors = listOf(base, highlight, base),
                    start = Offset(x, 0f),
                    end = Offset(x + band, 0f),
                ),
            ),
        )
    }
}
