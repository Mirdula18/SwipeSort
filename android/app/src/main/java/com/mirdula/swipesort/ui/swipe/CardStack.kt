package com.mirdula.swipesort.ui.swipe

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Drag past this share of the width (or fling) to commit. */
private const val THRESHOLD_FRACTION = 0.30f

/** Drag up past this share of the height to open the album picker. */
private const val UP_THRESHOLD_FRACTION = 0.20f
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
 * @param groupIds photos of a group move. When a Move command arrives, the cards behind the top
 *   one that are in this set fly up together with it.
 * @param undone the card an undo just brought back: it flies back in from where it left.
 * @param dragProgress written by the stack: -1 = dragged left to the delete threshold,
 *   +1 = dragged right to the keep threshold. Read by the buttons below to react to the drag.
 * @param locked true while the album picker is open: the card is lifted and can't be dragged.
 * @param onLongPress touch-and-hold on the card, or a swipe up.
 * @param onTap a short tap on the card (opens the full-screen viewer).
 * @param onSwiped called after the top card has flown off the screen.
 */
@Composable
fun CardStack(
    cards: List<MediaItem>,
    commands: Flow<Action>,
    groupIds: () -> Set<Long>,
    undone: UndoneCard?,
    dragProgress: MutableFloatState,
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

    var widthPx by remember { mutableIntStateOf(0) }
    var heightPx by remember { mutableIntStateOf(0) }

    // Fresh position for every new top card. A card brought back by undo starts off-screen,
    // on the side it left from, and springs back into place.
    val enterFrom = undone?.takeIf { it.id == top.id }?.action
    val offsetX = remember(top.id) {
        val w = (if (widthPx > 0) widthPx else 1000).toFloat()
        Animatable(
            when (enterFrom) {
                Action.Keep -> w * 1.3f
                Action.Delete -> -w * 1.3f
                else -> 0f
            },
        )
    }
    val offsetY = remember(top.id) {
        val h = (if (heightPx > 0) heightPx else 2000).toFloat()
        Animatable(if (enterFrom is Action.Move) -h * 1.1f else 0f)
    }
    /** 0 -> 1 while the other cards of a group move fly away. */
    val groupFly = remember(top.id) { Animatable(0f) }
    var committing by remember(top.id) { mutableStateOf(false) }

    /** True from the moment a touch-and-hold fired until the next touch: blocks dragging. */
    var holdFired by remember(top.id) { mutableStateOf(false) }

    val currentOnSwiped by rememberUpdatedState(onSwiped)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentHaptics by rememberUpdatedState(hapticsEnabled)
    val currentLocked by rememberUpdatedState(locked)
    val currentGroupIds by rememberUpdatedState(groupIds)

    // "The card lifts slightly" while the album picker is open.
    val lift by animateFloatAsState(
        targetValue = if (locked) 1.04f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cardLift",
    )

    val returnSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun flyOff(action: Action) {
        if (committing) return
        committing = true
        if (currentHaptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            val w = (if (widthPx > 0) widthPx else 1000).toFloat()
            val h = (if (heightPx > 0) heightPx else 2000).toFloat()
            coroutineScope {
                when (action) {
                    Action.Keep -> launch {
                        offsetX.animateTo(w * 1.6f, tween(durationMillis = 230, easing = FastOutSlowInEasing))
                    }
                    Action.Delete -> launch {
                        offsetX.animateTo(-w * 1.6f, tween(durationMillis = 230, easing = FastOutSlowInEasing))
                    }
                    is Action.Move -> {
                        launch {
                            offsetY.animateTo(-h * 1.4f, tween(durationMillis = 280, easing = FastOutSlowInEasing))
                        }
                        if (currentGroupIds().size > 1) {
                            launch { groupFly.animateTo(1f, tween(durationMillis = 420, easing = FastOutSlowInEasing)) }
                        }
                    }
                }
            }
            currentOnSwiped(action)
        }
    }

    fun springBack() {
        scope.launch { offsetX.animateTo(0f, returnSpec) }
        scope.launch { offsetY.animateTo(0f, returnSpec) }
    }

    // Undo: fly the card back in.
    LaunchedEffect(top.id) {
        if (offsetX.value != 0f) launch { offsetX.animateTo(0f, returnSpec) }
        if (offsetY.value != 0f) launch { offsetY.animateTo(0f, returnSpec) }
    }

    // Tell the buttons how far the card is dragged (read only while drawing, so no recomposition).
    LaunchedEffect(top.id) {
        snapshotFlow { offsetX.value }.collect { x ->
            val w = (if (widthPx > 0) widthPx else 1000).toFloat()
            dragProgress.floatValue = (x / (w * THRESHOLD_FRACTION)).coerceIn(-1.5f, 1.5f)
        }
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
                    val upThreshold = size.height * UP_THRESHOLD_FRACTION
                    val minFlingVelocity = 1000.dp.toPx()
                    val tracker = VelocityTracker()
                    var pastThreshold = false
                    var pastUp = false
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
                            pastUp = false
                            dragX = offsetX.value
                            dragY = offsetY.value
                        },
                        onDragCancel = { if (!ignore && !committing) springBack() },
                        onDragEnd = {
                            if (!ignore && !committing) {
                                val velocityX = tracker.calculateVelocity().x
                                val x = dragX
                                val y = dragY
                                when {
                                    x > threshold || (x > 0f && velocityX > minFlingVelocity) ->
                                        flyOff(Action.Keep)

                                    x < -threshold || (x < 0f && velocityX < -minFlingVelocity) ->
                                        flyOff(Action.Delete)

                                    // Swipe up = open the album picker (nothing is queued yet).
                                    y < -upThreshold -> {
                                        springBack()
                                        currentOnLongPress()
                                    }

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
                                val nowUp = newY < -upThreshold && !nowPast
                                if (nowUp != pastUp) {
                                    pastUp = nowUp
                                    if (nowUp && currentHaptics) {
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
                        moveProgress = if (index == 0) {
                            {
                                val up = if (heightPx > 0) -offsetY.value / (heightPx * UP_THRESHOLD_FRACTION) else 0f
                                max(up, (lift - 1f) / 0.04f)
                            }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                shape = RoundedCornerShape(28.dp)
                                clip = true
                                shadowElevation = if (index == 0) 14.dp.toPx() else 6.dp.toPx()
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
                                    translationY = 16.dp.toPx() * depth
                                    // Group move: selected cards behind follow the top card up,
                                    // one after the other.
                                    if (item.id in currentGroupIds()) {
                                        val t = (groupFly.value * 1.6f - 0.3f * index).coerceIn(0f, 1f)
                                        translationY -= t * heightPx.coerceAtLeast(1) * 1.4f
                                        alpha = 1f - t * 0.6f
                                    }
                                }
                            },
                    )
                }
            }
        }
    }
}
