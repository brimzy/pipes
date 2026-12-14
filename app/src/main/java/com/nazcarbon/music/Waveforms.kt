package com.nazcarbon.music

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import com.nazcarbon.music.data.AudioDownloads
import com.nazcarbon.music.data.MusicTrack
import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest

internal object Waveforms {
    val bars = mutableStateOf<FloatArray?>(null)
    val duplicate = mutableStateOf<String?>(null)
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    suspend fun load(context: Context, track: MusicTrack) {
        if (!NativeSpectrum.available) return
        val result = withContext(Dispatchers.IO) {
            val source = AudioDownloads.resolveForPlayback(context, track) { it }.streamUrl
            val uri = Uri.parse(source)
            if (uri.scheme !in listOf("content", "file")) return@withContext null
            val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            val key = MessageDigest.getInstance("SHA-256").digest("$source/$size".toByteArray()).hex()
            val folder = File(context.cacheDir, "waveforms").apply { mkdirs() }
            val file = File(folder, key)
            val data = if (file.length() == 288L) file.readBytes() else {
                val peaks = decode(context, uri)
                currentCoroutineContext().ensureActive()
                file.writeBytes(peaks)
                peaks
            }
            val hash = data.copyOfRange(256, 288).hex()
            val history = context.getSharedPreferences("pcm-hashes", Context.MODE_PRIVATE)
            val first = history.getString(hash, null)
            if (first == null) history.edit().putString(hash, "$key${track.title}").apply()
            FloatArray(256) { (data[it].toInt() and 255) / 255f } to
                first?.takeUnless { it.startsWith(key) }?.drop(64)
        }
        bars.value = result?.first
        duplicate.value = result?.second
    }

    private suspend fun decode(context: Context, uri: Uri): ByteArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val index = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            extractor.selectTrack(index)
            val format = extractor.getTrackFormat(index)
            val duration = format.getLong(MediaFormat.KEY_DURATION)
            require(duration > 0)
            val decoder = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            val peaks = FloatArray(256)
            val digest = MessageDigest.getInstance("SHA-256")
            var inputDone = false
            var frames = 0L
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var stalled = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                check(++stalled < 500)
                val input = if (inputDone) -1 else decoder.dequeueInputBuffer(5000)
                if (input >= 0) {
                    val n = extractor.readSampleData(requireNotNull(decoder.getInputBuffer(input)), 0)
                    inputDone = n < 0
                    decoder.queueInputBuffer(input, 0, n.coerceAtLeast(0), extractor.sampleTime.coerceAtLeast(0),
                        if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!inputDone) extractor.advance()
                }
                val output = decoder.dequeueOutputBuffer(info, 5000)
                if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val actual = decoder.outputFormat
                    channels = actual.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    rate = actual.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    require(!actual.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
                        actual.getInteger(MediaFormat.KEY_PCM_ENCODING) == android.media.AudioFormat.ENCODING_PCM_16BIT)
                }
                if (output < 0) continue
                stalled = 0
                if (info.size > 0) {
                    val pcm = requireNotNull(decoder.getOutputBuffer(output)).slice()
                    NativeSpectrum.peaks(pcm, info.size, channels, frames, duration * rate / 1_000_000, peaks)
                    digest.update(pcm)
                    frames += info.size / (channels * 2)
                }
                decoder.releaseOutputBuffer(output, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            require(frames > 0)
            return ByteArray(256) { (peaks[it] * 255).toInt().toByte() } + digest.digest()
        } finally {
            codec?.release()
            extractor.release()
        }
    }
}
