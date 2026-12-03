package com.nazcarbon.music

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nazcarbon.music.ui.theme.PipesPalette

internal object PipesSpace {
    val Page = 20.dp
    val Section = 24.dp
    val Gap = 16.dp
    val ArtworkText = 8.dp
    val Metadata = 4.dp
}

internal fun Modifier.carbonSurface(
    shape: Shape,
    elevation: Dp = 4.dp,
    color: Color = PipesPalette.Card,
): Modifier = dropShadow(
    shape,
    Shadow(radius = elevation, color = Color.Black.copy(alpha = .7f),
        offset = DpOffset(0.dp, elevation / 3)),
).background(color, shape).clip(shape)

internal fun Modifier.artworkSurface(shape: Shape, elevation: Dp = 4.dp): Modifier =
    carbonSurface(shape, elevation, PipesPalette.Dock)
