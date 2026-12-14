package com.nazcarbon.music

import androidx.compose.runtime.*
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import androidx.lifecycle.repeatOnLifecycle

internal object AudioLevels {
    @Volatile var frame = FloatArray(49)
    @Volatile var updatedAt = 0L
    fun clear() { frame = FloatArray(49); updatedAt = 0L }
}

@UnstableApi
internal class ReactiveAudioProcessor : BaseAudioProcessor() {
    private var resetEngine = true
    private val frame = FloatArray(49)
    private var spectrum: MusicSpectrum? = null
    private var channel = 0
    private var left = 0f
    private var right = 0f
    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET
    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        if (NativeSpectrum.available) {
            val length = inputBuffer.remaining()
            val output = replaceOutputBuffer(length)
            output.put(inputBuffer).flip()
            val result = NativeSpectrum.pcm(output, length, inputAudioFormat.channelCount, inputAudioFormat.sampleRate,
                Sound.controls, frame, resetEngine)
            resetEngine = result < 0
            if (result == 1) {
                AudioLevels.frame = frame.copyOf()
                AudioLevels.updatedAt = System.nanoTime()
            }
            return
        }
        val copy = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val analyzer = spectrum ?: MusicSpectrum(inputAudioFormat.sampleRate).also { spectrum = it }
        var changed = false
        while (copy.remaining() >= 2) {
            val sample = copy.short / 32768f
            if (channel % 2 == 0) left += sample else right += sample
            channel++
            if (channel == channels) {
                val l = left / ((channels + 1) / 2)
                val r = if (channels == 1) l else right / (channels / 2)
                if (analyzer.accept(l, r)) changed = true
                channel = 0; left = 0f; right = 0f
            }
        }
        if (changed) {
            AudioLevels.frame = analyzer.audioFrame()
            AudioLevels.updatedAt = System.nanoTime()
        }
        replaceOutputBuffer(inputBuffer.remaining()).apply { put(inputBuffer); flip() }
    }
    override fun onFlush() {
        resetEngine = true
        spectrum = null; channel = 0; left = 0f; right = 0f
        AudioLevels.clear()
    }
    override fun onReset() = onFlush()
}

@Composable
internal fun rememberAudioLevels(active: Boolean, artwork: Boolean = false): State<FloatArray> {
    val silence = remember(artwork) { FloatArray(if (artwork) 1 else 48) }
    val levels = remember(artwork) { mutableStateOf(silence) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active, lifecycle, artwork) {
        if (!active) {
            levels.value = silence
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            val smoothed = FloatArray(silence.size)
            var previousFrame = withFrameNanos { it }
            while (true) {
                val frameTime = withFrameNanos { it }
                val elapsed = ((frameTime - previousFrame) / 16_666_667f).coerceIn(0f, 4f)
                previousFrame = frameTime
                val attack = 1f - .2f.pow(elapsed)
                val decay = 1f - .9f.pow(elapsed)
                val target = if (System.nanoTime() - AudioLevels.updatedAt < 500_000_000L) AudioLevels.frame else silence
                val current = levels.value
                var changed = false
                for (i in smoothed.indices) {
                    val value = if (artwork) target.last() else target[i]
                    val delta = value - current[i]
                    smoothed[i] = if (abs(delta) < .001f) value
                        else current[i] + delta * if (delta > 0f) attack else decay
                    changed = changed || smoothed[i] != current[i]
                }
                if (changed) levels.value = smoothed.copyOf()
            }
        }
    }
    return levels
}
