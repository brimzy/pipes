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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

internal object Waveforms {
    private const val FEATURE_BYTES = 1200 * 4
    private const val RECORD_BYTES = 288 + 4 + FEATURE_BYTES
    private fun features() = ByteBuffer.allocateDirect(FEATURE_BYTES).order(ByteOrder.nativeOrder())

    private suspend fun compare(folder: File, file: File, data: ByteArray, title: String): String? {
        val seconds = ByteBuffer.wrap(data, 288, 4).int
        File(folder, file.name + ".title").writeText(title.take(256))
        if (seconds < 20) return null
        val reference = features().apply { put(data, 292, FEATURE_BYTES) }
        val candidate = features()
        for (other in folder.listFiles().orEmpty()) {
            currentCoroutineContext().ensureActive()
            if (other == file || other.length() != RECORD_BYTES.toLong()) continue
            val bytes = runCatching { other.readBytes() }.getOrNull() ?: continue
            if (bytes.size != RECORD_BYTES || kotlin.math.abs(ByteBuffer.wrap(bytes, 288, 4).int - seconds) > 2) continue
            candidate.clear()
            candidate.put(bytes, 292, FEATURE_BYTES)
            if (NativeSpectrum.similarity(reference, candidate) > .86f) {
                val label = File(folder, other.name + ".title")
                if (label.exists()) return "Possible audio match · " + label.readText()
            }
        }
        return null
    }

    val bars = mutableStateOf<FloatArray?>(null)
    val duplicate = mutableStateOf<String?>(null)
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    private fun sourceKey(context: Context, uri: Uri): String {
        val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        return MessageDigest.getInstance("SHA-256").digest("$uri/$size".toByteArray()).hex()
    }

    // Reuse only identical decoded audio. Similarity alone can confuse alternate edits.
    fun matchingDownload(context: Context, trackId: String, downloads: List<com.nazcarbon.music.data.AudioDownload>,
        uriFor: (Long) -> Uri?): String? {
        val analysis = context.getSharedPreferences("analysis", Context.MODE_PRIVATE)
        val reference = analysis.getString("source:$trackId", null) ?: return null
        val folder = File(context.cacheDir, "waveforms")
        fun digest(key: String): ByteArray? {
            if (key.length != 64 || !key.all { it in "0123456789abcdef" }) return null
            val file = File(folder, key)
            if (file.length() != RECORD_BYTES.toLong()) return null
            return runCatching { file.readBytes().takeIf { it.size == RECORD_BYTES }?.copyOfRange(256, 288) }.getOrNull()
        }
        val hash = digest(reference) ?: return null
        for (download in downloads) {
            val keys = listOf("download:${download.id}", download.sourceTrackId).mapNotNull {
                analysis.getString("source:$it", null)
            }
            if (keys.none { hash.contentEquals(digest(it)) }) continue
            val uri = uriFor(download.id) ?: continue
            val actual = runCatching { sourceKey(context, uri) }.getOrNull() ?: continue
            if (actual in keys && hash.contentEquals(digest(actual))) return uri.toString()
        }
        return null
    }

    suspend fun load(context: Context, track: MusicTrack) {
        if (!NativeSpectrum.available) return
        val result = withContext(Dispatchers.IO) {
            val source = AudioDownloads.resolveForPlayback(context, track) { it }.streamUrl
            val uri = Uri.parse(source)
            if (uri.scheme !in listOf("content", "file")) return@withContext null
            val key = sourceKey(context, uri)
            val folder = File(context.cacheDir, "waveforms").apply { mkdirs() }
            val file = File(folder, key)
            val analyses = context.getSharedPreferences("analysis", 0)
            val data = if (file.length() == RECORD_BYTES.toLong() && analyses.getString("source:" + track.id, null) == key) file.readBytes() else {
                val (peaks, stats) = decode(context, uri)
                currentCoroutineContext().ensureActive()
                file.writeBytes(peaks)
                val genre = runCatching {
                    val tags = android.media.MediaMetadataRetriever()
                    try {
                        tags.setDataSource(context, uri)
                        tags.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_GENRE)?.trim()?.takeIf { it.isNotBlank() }
                    } finally { tags.release() }
                }.getOrNull()
                analyses.edit().putString("source:" + track.id, key).putString(track.id, stats.encode())
                    .putString("genre:" + track.id, genre).apply()
                peaks
            }
            val hash = data.copyOfRange(256, 288).hex()
            val history = context.getSharedPreferences("pcm-hashes", Context.MODE_PRIVATE)
            val first = history.getString(hash, null)
            if (first == null) history.edit().putString(hash, "$key${track.title}").apply()
            val possible = compare(folder, file, data, track.title)
            val exact = first?.takeUnless { it.startsWith(key) }?.drop(64)
            FloatArray(256) { (data[it].toInt() and 255) / 255f } to
                (exact?.let { "Identical audio · $it" } ?: possible)
        }
        bars.value = result?.first
        duplicate.value = result?.second
    }

    private suspend fun decode(context: Context, uri: Uri): Pair<ByteArray, TrackAnalysis> {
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
            val scan = AudioScan()
            val peaks = FloatArray(256)
            val fingerprint = features()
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
                    if (frames < rate * 60L) NativeSpectrum.features(pcm, info.size, channels, frames, rate, fingerprint)
                    scan.accept(pcm, channels, frames, rate)
                    digest.update(pcm)
                    frames += info.size / (channels * 2)
                }
                decoder.releaseOutputBuffer(output, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            require(frames > 0)
            return ByteArray(256) { (peaks[it] * 255).toInt().toByte() } + digest.digest() +
                ByteBuffer.allocate(4).putInt((frames / rate).toInt()).array() +
                ByteArray(FEATURE_BYTES).also { fingerprint.get(it) } to scan.finish(frames, rate)
        } finally {
            codec?.release()
            extractor.release()
        }
    }
}
