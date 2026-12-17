package com.nazcarbon.music

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nazcarbon.music.ui.theme.PipesPalette as P

@Composable
internal fun PlayerBackdrop(artwork: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(androidx.compose.ui.graphics.RectangleShape).background(P.Background)) {
        Crossfade(artwork, animationSpec = tween(600), label = "artwork atmosphere") { url ->
            if (url.isNotBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ArtworkImage(url, null,
                    Modifier.fillMaxSize().artworkBlur(64.dp),
                    contentScale = ContentScale.Crop, alpha = .48f, showPlaceholder = false)
            }
        }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
            P.Background.copy(alpha = .38f),
            P.Background.copy(alpha = .60f),
            P.Background.copy(alpha = .78f),
        ))))
    }
}

// Blur a quarter-resolution layer, then scale it to fill the original bounds.
internal fun Modifier.artworkBlur(radius: Dp): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    val downsample = 4
    return layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val artwork = measurable.measure(Constraints.fixed(
            (width / downsample).coerceAtLeast(1),
            (height / downsample).coerceAtLeast(1),
        ))
        layout(width, height) {
            artwork.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = width.toFloat() / artwork.width
                scaleY = height.toFloat() / artwork.height
            }
        }
    }.blur(radius / downsample, BlurredEdgeTreatment.Unbounded)
}

internal fun Modifier.playerSurface(shape: Shape, elevation: Dp = 16.dp): Modifier =
    carbonSurface(shape, elevation, P.Background)
