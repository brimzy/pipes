package com.nazcarbon.music

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.*

@UnstableApi
internal class Crossfade(
    private val main: ExoPlayer,
    private val analysis: (String) -> TrackAnalysis?,
    private val create: () -> ExoPlayer
) : Player.Listener {
    private var incoming: ExoPlayer? = null
    private fun gain(t: Float) = if (NativeSpectrum.available) NativeSpectrum.fade(t) else t
    private var original = 1f
    private var incomingVolume = 1f
    private var normalized = false
    private fun level(item: MediaItem?): Float {
        val controls = Sound.controls
        if (!Sound.normalize || (controls[13] > 0 && controls[12] > 0)) return 1f
        return item?.let { analysis(it.mediaId)?.normalizedVolume } ?: 1f
    }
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
        if (!SleepTimer.fading && (Sound.normalize || normalized)) {
            original = level(mediaItem)
            normalized = Sound.normalize
            main.volume = original
        }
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
                    val maximum = if (SleepTimer.deadline != 0L && SleepTimer.remaining < 17000) 0L else Sound.fade * 1000L
                    val left = main.duration - main.currentPosition
                    val next = main.nextMediaItemIndex
                    val window = if (Sound.adaptive && next >= 0 && left in 1..maximum + 3000)
                        main.currentMediaItem?.let { analysis(it.mediaId) }?.fadeTo(analysis(main.getMediaItemAt(next).mediaId), maximum) ?: maximum
                    else maximum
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
                        incomingVolume = if (Sound.normalize) level(item) else original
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
                        other.volume = incomingVolume * gain(fraction)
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
