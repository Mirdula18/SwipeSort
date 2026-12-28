package com.mirdula.swipesort.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val BRAND = "MECXN UTILITIES"
private const val DRAW_MILLIS = 600
private val MarkAccent = Color(0xFF2B3BE5)
private val MarkEasing = CubicBezierEasing(0.28f, 0.11f, 0.32f, 1f)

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

/** Mark and name from the milk diary app's loader. [ink] is the ring and name colour. */
@Composable
fun BrandLoader(modifier: Modifier = Modifier, ink: Color = MaterialTheme.colorScheme.onSurface) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(DRAW_MILLIS, easing = LinearEasing)) }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(Modifier.size(72.dp)) { drawMark(progress.value, ink) }
        Spacer(Modifier.height(22.dp))
        Text(
            text = "MECXN",
            style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 7.sp),
            fontWeight = FontWeight.ExtraBold,
            color = ink,
        )
    }
}

/** The loop mark on a 200x200 grid: the ring over the first 80% of [t], the square over the last 40%. */
private fun DrawScope.drawMark(t: Float, ink: Color) {
    val unit = size.width / 200f
    val drawn = MarkEasing.transform((t / 0.8f).coerceIn(0f, 1f))
    val node = MarkEasing.transform(((t - 0.6f) / 0.4f).coerceIn(0f, 1f))
    if (drawn > 0f) {
        drawArc(
            color = ink,
            startAngle = -7.43f,
            sweepAngle = 284.86f * drawn,
            useCenter = false,
            topLeft = Offset(18f * unit, 18f * unit),
            size = Size(164f * unit, 164f * unit),
            style = Stroke(width = 36f * unit, cap = StrokeCap.Round),
        )
    }
    if (node > 0f) {
        val side = 40f * node * unit
        drawRect(
            color = MarkAccent,
            topLeft = Offset(162f * unit - side / 2, 38f * unit - side / 2),
            size = Size(side, side),
        )
    }
}
