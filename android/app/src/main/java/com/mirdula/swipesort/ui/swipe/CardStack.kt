package com.mirdula.swipesort.ui.swipe

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.mirdula.swipesort.data.media.MediaItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

enum class SwipeDirection { LEFT, RIGHT }

/** Drag past this share of the width (or fling) to commit. */
private const val THRESHOLD_FRACTION = 0.30f
private const val MAX_ROTATION_DEGREES = 12f
private const val VISIBLE_CARDS = 3

/**
 * The stack of photo cards. The top card follows the finger; the two behind it peek out.
 *
 * @param cards upcoming cards, top first. Three are drawn; any further ones are only pre-loaded.
 * @param commands swipes requested by the bottom buttons (same animation as a finger swipe).
 * @param onSwiped called after the top card has flown off the screen.
 */
@Composable
fun CardStack(
    cards: List<MediaItem>,
    commands: Flow<SwipeDirection>,
    hapticsEnabled: Boolean,
    onSwiped: (SwipeDirection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val top = cards.firstOrNull() ?: return
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    // Fresh position for every new top card.
    val offsetX = remember(top.id) { Animatable(0f) }
    val offsetY = remember(top.id) { Animatable(0f) }
    var committing by remember(top.id) { mutableStateOf(false) }

    var widthPx by remember { mutableIntStateOf(0) }
    var heightPx by remember { mutableIntStateOf(0) }
    val currentOnSwiped by rememberUpdatedState(onSwiped)
    val currentHaptics by rememberUpdatedState(hapticsEnabled)

    fun flyOff(direction: SwipeDirection) {
        if (committing) return
        committing = true
        if (currentHaptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            val distance = (if (widthPx > 0) widthPx else 1000) * 1.6f
            val target = if (direction == SwipeDirection.RIGHT) distance else -distance
            offsetX.animateTo(target, tween(durationMillis = 220))
            currentOnSwiped(direction)
        }
    }

    fun springBack() {
        val spec = spring<Float>(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
        scope.launch { offsetX.animateTo(0f, spec) }
        scope.launch { offsetY.animateTo(0f, spec) }
    }

    // Bottom buttons.
    LaunchedEffect(top.id) {
        commands.collect { flyOff(it) }
    }

    // Pre-load the images of the next cards at card size, so they appear instantly.
    val upcomingIds = cards.drop(1).map { it.id }
    LaunchedEffect(upcomingIds, widthPx, heightPx) {
        if (widthPx <= 0 || heightPx <= 0) return@LaunchedEffect
        val loader = SingletonImageLoader.get(context)
        cards.drop(1).forEach { item ->
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(item.uri)
                    .size(widthPx, heightPx)
                    .build(),
            )
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged {
                widthPx = it.width
                heightPx = it.height
            }
            // The gesture is read on this (non-moving) box, so finger positions stay stable
            // while the card itself moves and rotates.
            .pointerInput(top.id) {
                val threshold = size.width * THRESHOLD_FRACTION
                val minFlingVelocity = 1000.dp.toPx()
                val tracker = VelocityTracker()
                var pastThreshold = false
                // Running position of this drag (kept here so no finger movement is lost
                // between animation frames).
                var dragX = 0f
                var dragY = 0f
                detectDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        pastThreshold = false
                        dragX = offsetX.value
                        dragY = offsetY.value
                    },
                    onDragCancel = { if (!committing) springBack() },
                    onDragEnd = {
                        if (!committing) {
                            val velocityX = tracker.calculateVelocity().x
                            val x = dragX
                            when {
                                x > threshold || (x > 0f && velocityX > minFlingVelocity) ->
                                    flyOff(SwipeDirection.RIGHT)

                                x < -threshold || (x < 0f && velocityX < -minFlingVelocity) ->
                                    flyOff(SwipeDirection.LEFT)

                                else -> springBack()
                            }
                        }
                    },
                    onDrag = { change, dragAmount ->
                        if (!committing) {
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            dragX += dragAmount.x
                            dragY += dragAmount.y
                            val newX = dragX
                            val newY = dragY
                            scope.launch {
                                offsetX.snapTo(newX)
                                offsetY.snapTo(newY)
                            }
                            val nowPast = abs(newX) > threshold
                            if (nowPast != pastThreshold) {
                                pastThreshold = nowPast
                                if (nowPast && currentHaptics) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    },
                )
            },
    ) {
        val visible = cards.take(VISIBLE_CARDS)
        // Draw the deepest card first so the top card ends up in front.
        for (index in visible.indices.reversed()) {
            val item = visible[index]
            key(item.id) {
                SwipeCard(
                    item = item,
                    dragProgress = if (index == 0) {
                        { if (widthPx > 0) offsetX.value / (widthPx * THRESHOLD_FRACTION) else 0f }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            shape = RoundedCornerShape(24.dp)
                            clip = true
                            shadowElevation = 8.dp.toPx()
                            if (index == 0) {
                                translationX = offsetX.value
                                translationY = offsetY.value
                                rotationZ = if (widthPx > 0) {
                                    (offsetX.value / widthPx * MAX_ROTATION_DEGREES)
                                        .coerceIn(-MAX_ROTATION_DEGREES, MAX_ROTATION_DEGREES)
                                } else {
                                    0f
                                }
                            } else {
                                // Cards behind move forward as the top card is dragged away.
                                val progress = if (widthPx > 0) {
                                    min(1f, abs(offsetX.value) / (widthPx * THRESHOLD_FRACTION))
                                } else {
                                    0f
                                }
                                val depth = index - progress
                                val scale = 1f - 0.05f * depth
                                scaleX = scale
                                scaleY = scale
                                translationY = 14.dp.toPx() * depth
                            }
                        },
                )
            }
        }
    }
}
