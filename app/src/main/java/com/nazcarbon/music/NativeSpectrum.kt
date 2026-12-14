package com.nazcarbon.music

import androidx.annotation.Keep

@Keep
internal object NativeSpectrum {
    val available = try {
        System.loadLibrary("pipes_spectrum")
        true
    } catch (_: LinkageError) {
        false
    }

    external fun pcm(buffer: java.nio.ByteBuffer, length: Int, channels: Int, rate: Int, settings: FloatArray, output: FloatArray, reset: Boolean): Int
    external fun fade(progress: Float): Float
    external fun features(buffer: java.nio.ByteBuffer, length: Int, channels: Int, start: Long, rate: Int, output: java.nio.ByteBuffer)
    external fun similarity(a: java.nio.ByteBuffer, b: java.nio.ByteBuffer): Float
    external fun peaks(buffer: java.nio.ByteBuffer, length: Int, channels: Int, start: Long, total: Long, output: FloatArray)
    external fun search(index: java.nio.ByteBuffer, query: String): IntArray?

    fun calculate(left: FloatArray, right: FloatArray, cursor: Int, sampleRate: Int, bands: FloatArray, reset: Boolean): Boolean =
        available && transform(left, right, cursor, sampleRate, bands, reset)

    private external fun transform(left: FloatArray, right: FloatArray, cursor: Int, sampleRate: Int, output: FloatArray, reset: Boolean): Boolean
}
