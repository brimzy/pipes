package com.nazcarbon.music

import androidx.annotation.Keep

@Keep
internal object NativeSpectrum {
    private val available = try {
        System.loadLibrary("pipes_spectrum")
        true
    } catch (_: LinkageError) {
        false
    }

    fun calculate(left: FloatArray, right: FloatArray, cursor: Int, sampleRate: Int, bands: FloatArray, reset: Boolean): Boolean =
        available && transform(left, right, cursor, sampleRate, bands, reset)

    private external fun transform(left: FloatArray, right: FloatArray, cursor: Int, sampleRate: Int, output: FloatArray, reset: Boolean): Boolean
}
