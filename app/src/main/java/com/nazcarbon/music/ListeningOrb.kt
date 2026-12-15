package com.nazcarbon.music

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nazcarbon.music.ui.theme.PipesPalette as P
import kotlin.math.roundToInt

private val bars = intArrayOf(3, 7, 14, 8, 22, 15, 9, 12, 3)

@Composable
private fun WaveMark(playing: Boolean, modifier: Modifier) {
    val levels = rememberAudioLevels(playing && ValueAnimator.areAnimatorsEnabled())
    Canvas(modifier) {
        val unit = size.minDimension / 52f
        bars.forEachIndexed { index, height ->
            val level = levels.value[index * 5].coerceIn(0f, 1f)
            val length = (height + level * (24 - height)) * unit
            val x = center.x + (index - 4) * 6 * unit
            drawLine(Color.White, Offset(x, center.y - length), Offset(x, center.y + length),
                4f * unit, StrokeCap.Round)
        }
    }
}

@Composable
internal fun ListeningOrb(
    playing: Boolean,
    bottomClearance: Dp,
    inPlayer: Boolean,
    panel: @Composable (close: () -> Unit) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var right by rememberSaveable { mutableStateOf(true) }
    var heightFraction by rememberSaveable { mutableFloatStateOf(-1f) }
    var dragX by remember { mutableStateOf<Float?>(null) }
    val defaultHeight = if (inPlayer) .28f else 1f
    val pulse = rememberAudioLevels(playing && !open && ValueAnimator.areAnimatorsEnabled(), artwork = true)
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 12.dp)) {
        val diameter = 52.dp
        val density = LocalDensity.current
        val span = with(density) { (maxWidth - diameter).toPx().coerceAtLeast(0f) }
        val top = with(density) { 68.dp.toPx().coerceAtMost((maxHeight - diameter).toPx().coerceAtLeast(0f)) }
        val range = with(density) { (maxHeight - bottomClearance - diameter).toPx().minus(top).coerceAtLeast(0f) }
        val targetX = if (right) span else 0f
        val settledX by animateFloatAsState(dragX ?: targetX,
            if (dragX != null) snap() else spring(stiffness = Spring.StiffnessMedium), label = "Orb edge")
        val x = (dragX ?: settledX).coerceIn(0f, span)
        val fraction = heightFraction.takeIf { it >= 0f } ?: defaultHeight
        val y = top + range * fraction
        val latestFraction by rememberUpdatedState(fraction)
        val semanticsMove = if (right) "Move to left edge" else "Move to right edge"
        if (!open) {
            Box(Modifier.absoluteOffset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(diameter)
                .graphicsLayer {
                    val lift = pulse.value[0].coerceIn(0f, 1f)
                    scaleX = 1f + .045f * lift
                    scaleY = scaleX
                    shadowElevation = (9.dp.toPx() + 6.dp.toPx() * lift)
                    shape = CircleShape
                    ambientShadowColor = P.Cyan
                    spotShadowColor = P.Cyan
                }
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xff34464a), P.Dock, P.Background),
                    center = with(density) { Offset(14.dp.toPx(), 5.dp.toPx()) },
                    radius = with(density) { 54.dp.toPx() }))
                .border(1.dp, Brush.linearGradient(listOf(P.Cyan, P.Line, P.Cyan.copy(alpha = .45f))), CircleShape)
                .pointerInput(span, range) {
                    detectDragGestures(
                        onDragCancel = { dragX = null },
                        onDragEnd = { right = (dragX ?: x) >= span / 2; dragX = null },
                    ) { change, delta ->
                        change.consume()
                        dragX = ((dragX ?: settledX) + delta.x).coerceIn(0f, span)
                        if (range > 0) heightFraction = ((heightFraction.takeIf { it >= 0f } ?: latestFraction) +
                            delta.y / range).coerceIn(0f, 1f)
                    }
                }
                .semantics {
                    contentDescription = "My Pipes"
                    customActions = listOf(CustomAccessibilityAction(semanticsMove) { right = !right; true })
                }
                .clickable(role = Role.Button, onClickLabel = "Open My Pipes") { open = true },
                contentAlignment = Alignment.Center) {
                WaveMark(playing, Modifier.size(27.dp))
            }
        } else {
            val origin = with(density) { Offset(x - span / 2, y - (maxHeight - diameter).toPx() / 2) }
            OrbCard(origin, playing, { open = false }, panel)
        }
    }
}

@Composable
private fun OrbCard(origin: Offset, playing: Boolean, dismiss: () -> Unit, panel: @Composable (() -> Unit) -> Unit) {
    val progress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val close = { closing = true }
    LaunchedEffect(closing) {
        if (closing) {
            progress.animateTo(0f, tween(190, easing = FastOutLinearInEasing))
            dismiss()
        } else progress.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
    }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { close() } })
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(14.dp),
                contentAlignment = Alignment.Center) {
                val cardHeight = minOf(maxHeight, 680.dp, maxOf(480.dp, maxHeight * .86f))
                Surface(
                    modifier = Modifier.widthIn(max = 468.dp).fillMaxWidth().height(cardHeight)
                        .graphicsLayer {
                            val remaining = 1f - progress.value
                            translationX = origin.x * remaining
                            translationY = origin.y * remaining
                            scaleX = 1f - remaining * (1f - 52.dp.toPx() / size.width.coerceAtLeast(1f))
                            scaleY = 1f - remaining * (1f - 52.dp.toPx() / size.height.coerceAtLeast(1f))
                        },
                    shape = RoundedCornerShape(30.dp + (minOf(maxWidth, 468.dp, cardHeight) / 2 - 30.dp) *
                        (1f - progress.value)),
                    color = P.Dock, contentColor = P.Text,
                    border = BorderStroke(1.dp, Brush.linearGradient(listOf(P.Cyan.copy(alpha = .7f), P.Line, P.Raised))),
                    shadowElevation = 16.dp,
                ) {
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(P.Cyan.copy(alpha = .065f),
                        Color.Transparent, P.Background.copy(alpha = .4f))))) {
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((progress.value - .3f) / .7f).coerceIn(0f, 1f) }) {
                            panel(close)
                        }
                        if (progress.value < .8f) WaveMark(playing, Modifier.align(Alignment.Center)
                            .fillMaxSize(.45f).graphicsLayer { alpha = 1f - progress.value / .8f })
                    }
                }
            }
        }
    }
}
