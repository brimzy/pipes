package com.nazcarbon.music

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun trackSwipeDirection(distance: Float, threshold: Float, hasNext: Boolean): Int = when {
    distance <= -threshold && hasNext -> 1
    distance >= threshold -> -1
    else -> 0
}

internal fun Modifier.trackSwipe(key: String, hasNext: Boolean, previous: () -> Unit, next: () -> Unit): Modifier = composed {
    var offset by remember(key) { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { 56.dp.toPx() }
    val haptic = LocalHapticFeedback.current
    val latestPrevious by rememberUpdatedState(previous)
    val latestNext by rememberUpdatedState(next)
    val latestHasNext by rememberUpdatedState(hasNext)
    this.graphicsLayer { translationX = offset }.semantics {
        customActions = listOfNotNull(
            CustomAccessibilityAction("Previous song") { latestPrevious(); true },
            if (hasNext) CustomAccessibilityAction("Next song") { latestNext(); true } else null)
    }.pointerInput(key, threshold) {
        var drag = 0f
        var settle: Job? = null
        fun settleOffset() {
            settle = scope.launch {
                animate(offset, 0f, animationSpec = spring(.85f, 500f)) { value, _ ->
                    offset = value
                }
            }
        }
        try {
            detectHorizontalDragGestures(onDragStart = {
                settle?.cancel()
                drag = 0f
            }, onDragCancel = { settleOffset() }, onDragEnd = {
                val direction = trackSwipeDirection(drag, threshold, latestHasNext)
                settleOffset()
                if (direction != 0) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (direction > 0) latestNext() else latestPrevious()
                }
            }) { change, amount ->
                change.consume()
                val nextDrag = (drag + amount).coerceIn(-threshold * 2, threshold * 2)
                offset = (offset + (nextDrag - drag) * .25f).coerceIn(-threshold / 2, threshold / 2)
                drag = nextDrag
            }
        } finally {
            settle?.cancel()
            offset = 0f
        }
    }
}
