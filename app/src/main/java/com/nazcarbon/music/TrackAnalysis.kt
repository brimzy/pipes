package com.nazcarbon.music

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

internal data class TrackAnalysis(val tempo: Int, val rms: Double, val peak: Double, val intro: Int, val outro: Int, val lufs: Double? = null) {
    val normalizedVolume get() = lufs?.let { 10.0.pow((-16.0 - it) / 20).coerceAtMost(1.0).toFloat() } ?: 1f
    fun label() = listOfNotNull(lufs?.let { "%.1f LUFS".format(it) }, tempo.takeIf { it > 0 }?.let { "≈$it BPM" },
        "RMS %.1f dBFS".format(rms), "Sample peak %.1f dBFS".format(peak)).joinToString("  ·  ")
    fun encode() = "$tempo,$rms,$peak,$intro,$outro,$lufs"

    fun fadeTo(next: TrackAnalysis?, maximum: Long): Long {
        if (maximum == 0L) return 0
        val tail = outro + (next?.intro ?: 0)
        val clash = tempo > 0 && next != null && next.tempo > 0 && abs(tempo - next.tempo) > 12
        val overlap = if (clash) 1200L else if (tempo > 0) 480000L / tempo else maximum
        return (overlap + tail).coerceAtMost(maximum)
    }

    companion object {
        fun decode(raw: String?) = runCatching {
            val v = requireNotNull(raw).split(',')
            TrackAnalysis(v[0].toInt(), v[1].toDouble(), v[2].toDouble(), v[3].toInt(), v[4].toInt(), v.getOrNull(5)?.toDoubleOrNull())
        }.getOrNull()
    }
}

// Accumulate during the existing background waveform decode. Keep only 90 s of 10 ms energy bins.
internal class AudioScan {
    private val energy = DoubleArray(9000)
    private var total = 0.0
    private var meter: LoudnessMeter? = null
    private var samples = 0L
    private var peak = 0
    private var first = -1L
    private var last = 0L
    fun accept(buffer: ByteBuffer, channels: Int, start: Long, rate: Int) {
        val pcm = buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        if (start == 0L && channels in 1..2 && rate >= 8000) meter = LoudnessMeter(rate, channels)
        var frame = start
        while (pcm.remaining() >= channels) {
            var sum = 0.0
            var high = 0
            repeat(channels) {
                val raw = pcm.get().toInt()
                meter?.sample(it, raw)
                val sample = abs(raw)
                high = max(high, sample)
                sum += sample.toDouble() * sample
            }
            if (high > 328) {
                if (first < 0) first = frame
                last = frame
            }
            peak = max(peak, high)
            val bin = (frame * 100 / rate).toInt()
            if (bin in energy.indices) energy[bin] += sum
            total += sum
            samples += channels
            frame++
        }
    }

    fun finish(frames: Long, rate: Int): TrackAnalysis {
        fun db(value: Double) = 20 * log10(max(value, 1.0) / 32768)
        val count = min(energy.size.toLong(), frames * 100 / rate).toInt()
        val onset = DoubleArray(count)
        for (i in 1 until count) onset[i] = max(0.0, sqrt(energy[i]) - sqrt(energy[i-1]))
        var best = .18
        var tempo = 0
        if (count >= 800) {
            for (lag in 30..90) {
                var xy = 0.0
                var xx = 0.0
                var yy = 0.0
                for (i in lag until count) {
                    val x = onset[i]
                    val y = onset[i - lag]
                    xy += x*y
                    xx += x*x
                    yy += y*y
                }
                val confidence = xy / sqrt(max(1.0, xx * yy))
                if (confidence > best) {
                    best = confidence
                    tempo = (6000.0 / lag).roundToInt()
                }
            }
        }
        return TrackAnalysis(tempo, db(sqrt(total / max(1L, samples))), db(peak.toDouble()),
            (max(0L, first) * 1000 / rate).toInt(), ((frames - last) * 1000 / rate).toInt(), meter?.integrated())
    }
}

// K weighting and two-stage gating for mono and stereo. Each channel needs its own filter state.
internal class LoudnessMeter(rate: Int, channels: Int) {
    private class Filter(rate: Int, shelf: Boolean) {
        private val k = tan(PI * (if (shelf) 1681.974450955533 else 38.13547087602444) / rate)
        private val q = if (shelf) .7071752369554196 else .5003270373238773
        private val d = 1 + k / q + k*k
        private val high = 10.0.pow(3.999843853973347 / 20)
        private val mid = high.pow(.4996667741545416)
        private val b0 = if (shelf) (high + mid*k/q + k*k) / d else 1.0
        private val b1 = if (shelf) 2*(k*k - high) / d else -2.0
        private val b2 = if (shelf) (high - mid*k/q + k*k) / d else 1.0
        private val a1 = 2*(k*k - 1) / d
        private val a2 = (1 - k/q + k*k) / d
        private var z1 = 0.0
        private var z2 = 0.0
        fun apply(x: Double): Double {
            val y = b0*x + z1
            z1 = b1*x - a1*y + z2
            z2 = b2*x - a2*y
            return y
        }
    }

    private val shelf = Array(channels) { Filter(rate, true) }
    private val highPass = Array(channels) { Filter(rate, false) }
    private val step = rate / 10
    private val ring = DoubleArray(4)
    private val blocks = mutableListOf<Double>()
    private var index = 0
    private var count = 0
    private var power = 0.0

    fun sample(channel: Int, value: Int) {
        val y = highPass[channel].apply(shelf[channel].apply(value / 32768.0))
        power += y*y
        if (channel == shelf.lastIndex && ++count == step) {
            ring[index++ % 4] = power / step
            if (index >= 4) {
                val energy = ring.sum() / 4
                if (energy > 1.1724653e-7) blocks.add(energy)
            }
            power = 0.0
            count = 0
        }
    }

    fun integrated(): Double? {
        if (blocks.isEmpty()) return null
        val gate = blocks.average() * .1
        return -.691 + 10 * log10(blocks.filter { it >= gate }.average())
    }
}
