package com.example.voicepanel

import kotlin.math.floor

/** Fixed voice presets. Each one is a plain pitch shift, not a copy of any voice. */
enum class Preset(val label: String, val ratio: Double) {
    DEEP("Deep", 0.78),
    HIGH("High Pitch", 1.30),
    FEMALE("Female", 1.18)
}

internal fun floatToPcm(v: Float): Short =
    (v * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()

/**
 * Pitch shift by resampling. ratio > 1 raises the pitch, ratio < 1 lowers it.
 * Keeps state between chunks so live audio has no clicks at chunk edges.
 */
class PitchShifter(var ratio: Double) {
    private var pos = 2.0
    private var last2 = 0f
    private var last1 = 0f

    /** out needs room for about n / ratio + 4 samples. Returns the number written. */
    fun process(input: FloatArray, n: Int, out: FloatArray): Int {
        val ext = FloatArray(n + 2)
        ext[0] = last2
        ext[1] = last1
        System.arraycopy(input, 0, ext, 2, n)

        var count = 0
        var p = pos
        while (p <= n) {
            val i = floor(p).toInt()
            val f = (p - i).toFloat()
            out[count++] = ext[i] * (1f - f) + ext[i + 1] * f
            p += ratio
        }
        pos = p - n
        last2 = ext[n]
        last1 = ext[n + 1]
        return count
    }
}
