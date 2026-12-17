package com.nazcarbon.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazcarbon.music.data.MusicTrack
import com.nazcarbon.music.ui.theme.PipesPalette as P

// The lower corner curves around the 48 dp action with a 6 dp gap.
@Composable
private fun featuredShape(): GenericShape {
    val density = LocalDensity.current
    return remember(density) {
        GenericShape { size, direction ->
            val w = size.width
            val h = size.height
            fun x(value: Float) = if (direction == LayoutDirection.Rtl) w - value else value
            val r = minOf(with(density) { 24.dp.toPx() }, w / 4, h / 4)
            val inset = minOf(with(density) { 54.dp.toPx() }, w / 2, h / 2)
            moveTo(x(0f), r)
            quadraticTo(x(0f), 0f, x(r), 0f)
            lineTo(x(w - r), 0f)
            quadraticTo(x(w), 0f, x(w), r)
            lineTo(x(w), h - inset - r)
            quadraticTo(x(w), h - inset, x(w - r), h - inset)
            quadraticTo(x(w - inset), h - inset, x(w - inset), h - r)
            quadraticTo(x(w - inset), h, x(w - inset - r), h)
            lineTo(x(r), h)
            quadraticTo(x(0f), h, x(0f), h - r)
            close()
        }
    }
}

@Composable
internal fun MusicArtworkCard(track: MusicTrack, onPlay: (MusicTrack) -> Unit,
    onLike: (MusicTrack) -> Unit, onRadio: (MusicTrack) -> Unit, onSave: (MusicTrack) -> Unit,
    featured: Boolean = false, openPlayer: (() -> Unit)? = null) {
    val add = LocalAddToQueue.current
    val remove = LocalRemoveFromQueue.current
    val shape = if (featured) featuredShape() else RoundedCornerShape(20.dp)
    QueueGesture(track, openPlayer ?: { onPlay(track) }, { add(track) }, { remove(track) },
        { onLike(track) }, { onRadio(track) }, { onSave(track) },
        onClickLabel = if (openPlayer != null) "Open full player" else "Play ${track.title}") {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().clip(shape).background(P.Card)) {
                ArtworkImage(track.thumbnailUrl, null, Modifier.fillMaxWidth()
                    .aspectRatio(if (featured) 1.55f else 1f).clip(RoundedCornerShape(18.dp)),
                    contentScale = ContentScale.Crop)
                Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = if (featured) 70.dp else 14.dp,
                    top = 10.dp, bottom = 14.dp)) {
                    Text(track.title, color = P.SongTitle, fontSize = if (featured) 19.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = P.TextSoft, fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (featured) Icon(if (openPlayer == null) Icons.Default.PlayArrow else Icons.Default.KeyboardArrowUp,
                null, tint = P.Background, modifier = Modifier.align(Alignment.BottomEnd).size(48.dp)
                    .background(P.Text, CircleShape).padding(11.dp))
        }
    }
}
