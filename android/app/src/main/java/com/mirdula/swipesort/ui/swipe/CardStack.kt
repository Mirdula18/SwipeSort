package com.mirdula.swipesort.ui.swipe

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.mirdula.swipesort.data.media.MediaItem
import com.mirdula.swipesort.domain.Action
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/** Drag past this share of the width (or fling) to commit. */
private const val THRESHOLD_FRACTION = 0.30f
private const val MAX_ROTATION_DEGREES = 12f
private const val VISIBLE_CARDS = 3

/** Touch and hold this long (without moving) to open the album picker. */
private const val HOLD_MILLIS = 450L

/**
 * The stack of photo cards. The top card follows the finger; the two behind it peek out.
 *
 * @param cards upcoming cards, top first. Three are drawn; any further ones are only pre-loaded.
 * @param commands actions requested by the buttons / album picker. The card flies off the same
 *   way as with a finger: Keep = right, Delete = left, Move = up.
 * @param locked true while the album picker is open: the card is lifted and can't be dragged.
 * @param onLongPress touch-and-hold on the card.
 * @param onTap a short tap on the card (opens the full-screen viewer).
 * @param onSwiped called after the top card has flown off the screen.
 */
@Composable
fun CardStack(
    cards: List<MediaItem>,
    commands: Flow<Action>,
    hapticsEnabled: Boolean,
    locked: Boolean,
    onLongPress: () -> Unit,
    onTap: () -> Unit,
    onSwiped: (Action) -> Unit,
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

    /** True from the moment a touch-and-hold fired until the next touch: blocks dragging. */
    var holdFired by remember(top.id) { mutableStateOf(false) }

    var widthPx by remember { mutableIntStateOf(0) }
    var heightPx by remember { mutableIntStateOf(0) }
    val currentOnSwiped by rememberUpdatedState(onSwiped)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentHaptics by rememberUpdatedState(hapticsEnabled)
    val currentLocked by rememberUpdatedState(locked)

    // "The card lifts slightly" while the album picker is open.
    val lift by animateFloatAsState(
        targetValue = if (locked) 1.04f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cardLift",
    )

    fun flyOff(action: Action) {
        if (committing) return
        committing = true
        if (currentHaptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            val w = (if (widthPx > 0) widthPx else 1000).toFloat()
            val h = (if (heightPx > 0) heightPx else 2000).toFloat()
            when (action) {
                Action.Keep -> offsetX.animateTo(w * 1.6f, tween(durationMillis = 220))
                Action.Delete -> offsetX.animateTo(-w * 1.6f, tween(durationMillis = 220))
                is Action.Move -> offsetY.animateTo(-h * 1.4f, tween(durationMillis = 260))
            }
            currentOnSwiped(action)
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

    // Buttons and album picker.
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

    // Same touch settings as the phone, except the hold time from the spec (0.45 s).
    val baseViewConfiguration = LocalViewConfiguration.current
    val viewConfiguration = remember(baseViewConfiguration) {
        object : ViewConfiguration by baseViewConfiguration {
            override val longPressTimeoutMillis: Long get() = HOLD_MILLIS
        }
    }

    CompositionLocalProvider(LocalViewConfiguration provides viewConfiguration) {
        Box(
            modifier = modifier
                .onSizeChanged {
                    widthPx = it.width
                    heightPx = it.height
                }
                // Gestures are read on this (non-moving) box, so finger positions stay stable
                // while the card itself moves and rotates.
                //
                // 1) Touch and hold. It is cancelled automatically as soon as the drag detector
                //    below takes over the finger (i.e. once the finger has moved past the
                //    phone's touch slop), so a drag never ends in a long-press.
                .pointerInput(top.id) {
                    detectTapGestures(
                        onPress = { holdFired = false },
                        onTap = { if (!committing && !currentLocked) currentOnTap() },
                        onLongPress = {
                            if (!committing && !currentLocked) {
                                holdFired = true
                                if (currentHaptics) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                currentOnLongPress()
                            }
                        },
                    )
                }
                // 2) Drag. Declared after the hold detector so it sees the finger first.
                .pointerInput(top.id) {
                    val threshold = size.width * THRESHOLD_FRACTION
                    val minFlingVelocity = 1000.dp.toPx()
                    val tracker = VelocityTracker()
                    var pastThreshold = false
                    // Running position of this drag (kept here so no finger movement is lost
                    // between animation frames).
                    var dragX = 0f
                    var dragY = 0f
                    // A drag is ignored when the album picker is open or the hold already fired.
                    var ignore = false
                    detectDragGestures(
                        onDragStart = {
                            ignore = committing || currentLocked || holdFired
                            tracker.resetTracking()
                            pastThreshold = false
                            dragX = offsetX.value
                            dragY = offsetY.value
                        },
                        onDragCancel = { if (!ignore && !committing) springBack() },
                        onDragEnd = {
                            if (!ignore && !committing) {
                                val velocityX = tracker.calculateVelocity().x
                                val x = dragX
                                when {
                                    x > threshold || (x > 0f && velocityX > minFlingVelocity) ->
                                        flyOff(Action.Keep)

                                    x < -threshold || (x < 0f && velocityX < -minFlingVelocity) ->
                                        flyOff(Action.Delete)

                                    else -> springBack()
                                }
                            }
                        },
                        onDrag = { change, dragAmount ->
                            if (!ignore && !committing) {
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
                                    scaleX = lift
                                    scaleY = lift
                                    rotationZ = if (widthPx > 0) {
                                        (offsetX.value / widthPx * MAX_ROTATION_DEGREES)
                                            .coerceIn(-MAX_ROTATION_DEGREES, MAX_ROTATION_DEGREES)
                                    } else {
                                        0f
                                    }
                                } else {
                                    // Cards behind move forward as the top card is dragged away.
                                    val away = maxOf(
                                        abs(offsetX.value) / (widthPx.coerceAtLeast(1) * THRESHOLD_FRACTION),
                                        abs(offsetY.value) / (heightPx.coerceAtLeast(1) * THRESHOLD_FRACTION),
                                    )
                                    val progress = min(1f, away)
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
}
