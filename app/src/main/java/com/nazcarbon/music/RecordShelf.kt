package com.nazcarbon.music

import androidx.compose.animation.core.*
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazcarbon.music.data.MusicTrack
import com.nazcarbon.music.ui.theme.PipesPalette

@Composable internal fun PipesWordmark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Pipes", color = PipesPalette.Brand,
            fontSize = 24.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable internal fun PlayerArtwork(track: MusicTrack, modifier: Modifier) {
    Box(modifier.artworkSurface(RoundedCornerShape(28.dp), 28.dp)) {
        Crossfade(track.thumbnailUrl, animationSpec = tween(240), label = "artwork change") { artwork ->
            val description = "Artwork for ${track.title}. Swipe left for lyrics."
            if (artwork.isBlank()) {
                Box(Modifier.fillMaxSize().semantics { contentDescription = description },
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize(.84f).background(PipesPalette.Dock, RoundedCornerShape(26.dp)))
                    Box(Modifier.fillMaxSize(.60f).background(PipesPalette.Background, RoundedCornerShape(22.dp)))
                    Box(Modifier.fillMaxSize(.26f).background(PipesPalette.Card, RoundedCornerShape(12.dp)))
                }
            } else {
                ArtworkImage(artwork, description, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop, showPlaceholder = false)
            }
        }
    }
}
