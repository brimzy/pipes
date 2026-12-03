package com.nazcarbon.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nazcarbon.music.ui.theme.PipesPalette as P

internal val DockClearance = 96.dp
private val destinations = listOf("Home", "Search", "Explore", "Library")

private fun selectedTab(page: String): Int = when (page) {
    "Now playing", "Up next" -> 0
    "Playlist" -> 3
    "Artist Search", "Artist", "Release" -> 1
    else -> destinations.indexOf(page)
}

@Composable
internal fun BendPanel(page: String, modifier: Modifier, artwork: String = "") {
    val selected = selectedTab(page)
    val density = LocalDensity.current
    val firstCenter = .5f / destinations.size
    val center by animateFloatAsState((selected.coerceAtLeast(0) + .5f) / destinations.size,
        if (page == "Search") snap() else spring(dampingRatio = .88f, stiffness = 480f), label = "panel cutout position")
    val depth by animateFloatAsState(if (selected >= 0) 1f else 0f,
        animationSpec = if (page == "Search") snap() else spring(),
        label = "panel cutout depth")
    val shape = remember(center, depth, density) {
        GenericShape { size, direction ->
            with(density) {
                val position = center.coerceIn(firstCenter, 1f - firstCenter)
                val x = size.width * (if (direction == LayoutDirection.Rtl) 1f - position else position)
                val bottom = size.height
                val shelf = bottom - minOf(76.dp.toPx(), bottom * .85f) * depth
                val radius = minOf(34.dp.toPx(), size.width / 2f, shelf / 2f)
                val left = (x - size.width * firstCenter).coerceAtLeast(0f)
                val right = (x + size.width * firstCenter).coerceAtMost(size.width)
                val cutRadius = minOf(23.dp.toPx(), (right - left) / 2f, (bottom - shelf) / 2f)
                val leftJoin = minOf(23.dp.toPx(), left, (bottom - shelf) / 2f)
                val rightJoin = minOf(23.dp.toPx(), size.width - right, (bottom - shelf) / 2f)
                val leftCorner = minOf(radius, left - leftJoin)
                val rightCorner = minOf(radius, size.width - right - rightJoin)

                moveTo(radius, 0f)
                lineTo(size.width - radius, 0f)
                quadraticTo(size.width, 0f, size.width, radius)
                if (size.width - right < 6.dp.toPx()) {
                    lineTo(size.width, shelf - radius)
                    quadraticTo(size.width, shelf, size.width - radius, shelf)
                } else {
                    lineTo(size.width, bottom - rightCorner)
                    quadraticTo(size.width, bottom, size.width - rightCorner, bottom)
                    lineTo(right + rightJoin, bottom)
                    quadraticTo(right, bottom, right, bottom - rightJoin)
                    lineTo(right, shelf + cutRadius)
                    quadraticTo(right, shelf, right - cutRadius, shelf)
                }
                if (left < 6.dp.toPx()) {
                    lineTo(radius, shelf)
                    quadraticTo(0f, shelf, 0f, shelf - radius)
                } else {
                    lineTo(left + cutRadius, shelf)
                    quadraticTo(left, shelf, left, shelf + cutRadius)
                    lineTo(left, bottom - leftJoin)
                    quadraticTo(left, bottom, left - leftJoin, bottom)
                    lineTo(leftCorner, bottom)
                    quadraticTo(0f, bottom, 0f, bottom - leftCorner)
                }
                lineTo(0f, radius)
                quadraticTo(0f, 0f, radius, 0f)
                close()
            }
        }
    }
    Box(modifier.carbonSurface(shape, elevation = 20.dp, color = P.Background)) {
        if (artwork.isNotBlank()) PlayerBackdrop(artwork, Modifier.matchParentSize())
    }
}

@Composable
internal fun NavigationDock(page: String, standalone: Boolean = false, onSelect: (String) -> Unit) {
    val selected = selectedTab(page)
    val inPlayer = page == "Now playing" || page == "Up next"
    val haptics = LocalHapticFeedback.current
    val focusShape = RoundedCornerShape(16.dp)

    Box(Modifier.fillMaxWidth().height(DockClearance)) {
        if (standalone) BendPanel(page, Modifier.matchParentSize())
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 8.dp)
            .selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            destinations.forEachIndexed { index, destination ->
                val title = if (index == 0 && inPlayer) "Now playing" else destination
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
                        DockGlyph(if (index == 0 && inPlayer) -1 else index,
                            if (active) P.Text else P.TextSoft.copy(alpha = .72f))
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
                -1 -> {
                    path.moveTo(9f, 18f); path.lineTo(9f, 5f); path.lineTo(20f, 3f); path.lineTo(20f, 16f)
                    drawCircle(color, 2.5f, Offset(6.5f, 18f), style = line)
                    drawCircle(color, 2.5f, Offset(17.5f, 16f), style = line)
                }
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
