package com.nazcarbon.music

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.*

@UnstableApi
internal class Crossfade(
    private val main: ExoPlayer,
    private val create: () -> ExoPlayer
) : Player.Listener {
    private var incoming: ExoPlayer? = null
    private fun gain(t: Float) = if (NativeSpectrum.available) NativeSpectrum.fade(t) else t
    private var original = 1f
    private var failed: MediaItem? = null

    private fun clear() {
        val other = incoming ?: return
        incoming = null
        other.release()
        main.volume = original
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying) clear()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) clear()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        failed = null
        val other = incoming ?: return
        val elapsed = other.currentPosition
        val resume = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
            other.currentMediaItem == mediaItem && elapsed > 0 && main.isCurrentMediaItemSeekable
        clear()
        if (resume) main.seekTo(elapsed)
    }

    fun start(scope: CoroutineScope) {
        main.addListener(this)
        scope.launch {
            try {
                while (isActive) {
                    val window = Sound.fade * 1000L
                    val left = main.duration - main.currentPosition
                    val next = main.nextMediaItemIndex
                    if (window == 0L || !main.isPlaying || main.repeatMode == Player.REPEAT_MODE_ONE ||
                        main.duration <= window * 2 || left !in 1..window + 2500 || next < 0) {
                        if (left > 0 || !main.isPlaying || window == 0L) clear()
                        delay(if (window == 0L) 500 else 150)
                        continue
                    }
                    val item = main.getMediaItemAt(next)
                    if (incoming?.currentMediaItem != item) clear()
                    if (failed == item) { delay(250); continue }
                    val other = incoming ?: create().also {
                        original = main.volume
                        incoming = it
                        it.volume = 0f
                        it.setMediaItem(item)
                        it.prepare()
                    }
                    if (other.playerError != null || other.playbackState == Player.STATE_ENDED ||
                        (other.playWhenReady && other.playbackState == Player.STATE_BUFFERING)) {
                        failed = item
                        clear()
                    } else if (left <= window && other.playbackState == Player.STATE_READY &&
                        other.isCurrentMediaItemSeekable && other.duration > window * 2) {
                        if (!other.playWhenReady) other.play()
                        val fraction = minOf(window - left, other.currentPosition).toFloat() / window
                        main.volume = original * gain(1f - fraction)
                        other.volume = original * gain(fraction)
                    }
                    delay(30)
                }
            } finally {
                main.removeListener(this@Crossfade)
                clear()
            }
        }
    }
}
