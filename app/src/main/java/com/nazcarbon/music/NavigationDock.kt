package com.nazcarbon.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nazcarbon.music.ui.theme.PipesPalette as P

internal val DockClearance = 96.dp
private val destinations = listOf("Home", "Search", "Explore", "Library")

@Composable
internal fun NavigationDock(page: String, onSelect: (String) -> Unit) {
    val selected = when (page) {
        "Playlist" -> 3
        "Artist Search", "Artist", "Release" -> 1
        else -> destinations.indexOf(page)
    }
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val center by animateFloatAsState((selected.coerceAtLeast(0) + .5f) / destinations.size,
        spring(dampingRatio = .88f, stiffness = 480f), label = "dock notch position")
    val depth by animateFloatAsState(if (selected >= 0) 1f else 0f, label = "dock notch depth")
    val focusShape = RoundedCornerShape(16.dp)

    Box(Modifier.fillMaxWidth().padding(horizontal = PipesSpace.Page, vertical = 6.dp),
        contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 420.dp).fillMaxWidth().height(84.dp)) {
            Canvas(Modifier.matchParentSize()) {
                val firstCenter = .5f / destinations.size
                val position = center.coerceIn(firstCenter, 1f - firstCenter)
                val x = size.width * (if (rtl) 1f - position else position)
                val bottom = size.height - 6.dp.toPx()
                val top = 2.dp.toPx()
                val radius = 12.dp.toPx()
                val halfWidth = minOf(39.dp.toPx(), size.width * firstCenter)
                val notchTop = bottom - 62.dp.toPx() * depth
                val left = x - halfWidth
                val right = x + halfWidth
                val leftRadius = minOf(radius, left.coerceAtLeast(0f))
                val rightRadius = minOf(radius, (size.width - right).coerceAtLeast(0f))
                val leftEdge = notchTop + (bottom - notchTop) * (leftRadius / radius)
                val rightEdge = notchTop + (bottom - notchTop) * (rightRadius / radius)
                val outline = Path().apply {
                    moveTo(radius, top)
                    lineTo(size.width - radius, top)
                    quadraticTo(size.width, top, size.width, top + radius)
                    lineTo(size.width, rightEdge - rightRadius)
                    quadraticTo(size.width, rightEdge, size.width - rightRadius, rightEdge)
                    lineTo(right, rightEdge)
                    cubicTo(x + halfWidth * .48f, rightEdge, x + halfWidth * .76f, notchTop,
                        x, notchTop)
                    cubicTo(x - halfWidth * .76f, notchTop, x - halfWidth * .48f, leftEdge,
                        left, leftEdge)
                    lineTo(leftRadius, leftEdge)
                    quadraticTo(0f, leftEdge, 0f, leftEdge - leftRadius)
                    lineTo(0f, top + radius)
                    quadraticTo(0f, top, radius, top)
                    close()
                }
                drawPath(outline, Brush.verticalGradient(listOf(P.Card, P.Background)))
                drawPath(outline, P.TextSoft.copy(alpha = .36f), style = Stroke(1.dp.toPx()))
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 10.dp)
                .selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                destinations.forEachIndexed { index, title ->
                    val active = selected == index
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val focused by interaction.collectIsFocusedAsState()
                    val compression by animateFloatAsState(if (pressed) .88f else 1f,
                        spring(.72f, 650f), label = "dock press $title")
                    Box(Modifier.weight(1f).height(54.dp)
                        .clip(focusShape)
                        .border(1.dp, if (focused) P.Accent else Color.Transparent, focusShape)
                        .selectable(active, interactionSource = interaction, indication = null, role = Role.Tab) {
                            if (!active) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onSelect(title)
                        }.semantics { contentDescription = title },
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.graphicsLayer { scaleX = compression; scaleY = compression }) {
                            DockGlyph(index, if (active) P.Text else P.TextSoft)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockGlyph(index: Int, color: Color) {
    Canvas(Modifier.size(24.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            val line = Stroke(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val path = Path()
            when (index) {
                0 -> {
                    path.moveTo(3f, 10f); path.lineTo(12f, 3f); path.lineTo(21f, 10f)
                    path.moveTo(5f, 9f); path.lineTo(5f, 21f); path.lineTo(10f, 21f)
                    path.lineTo(10f, 15f); path.lineTo(14f, 15f); path.lineTo(14f, 21f)
                    path.lineTo(19f, 21f); path.lineTo(19f, 9f)
                }
                1 -> {
                    drawCircle(color, 7f, Offset(10f, 10f), style = line)
                    path.moveTo(15f, 15f); path.lineTo(21f, 21f)
                }
                2 -> {
                    drawCircle(color, 9f, Offset(12f, 12f), style = line)
                    path.moveTo(16f, 8f); path.lineTo(14f, 14f); path.lineTo(8f, 16f)
                    path.lineTo(10f, 10f); path.close()
                }
                else -> {
                    path.moveTo(4f, 4f); path.lineTo(4f, 20f)
                    path.moveTo(9f, 4f); path.lineTo(9f, 20f)
                    path.moveTo(14f, 5f); path.lineTo(18f, 4f); path.lineTo(22f, 19f)
                    path.lineTo(18f, 20f); path.close()
                }
            }
            drawPath(path, color, style = line)
        }
    }
}
