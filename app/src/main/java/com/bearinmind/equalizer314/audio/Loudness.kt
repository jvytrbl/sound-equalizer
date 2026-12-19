package com.bearinmind.equalizer314.audio

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Low-volume loudness compensation. Ears lose bass (and some treble) at low
 * listening levels (equal-loudness contours), so below [START_FRACTION] of
 * the media volume a gentle lift is added to the low and high Simple bands,
 * growing to [MAX_DB] at the bottom of the volume range.
 *
 * Pure math (no Android calls), so it is unit-tested.
 */
object Loudness {
    /** Volume fraction (0..1) where the lift starts. */
    const val START_FRACTION = 0.6f
    /** Largest lift, at the lowest volume. */
    const val MAX_DB = 6f
    /** The lift never pushes a band above this (a preset already higher is left alone). */
    const val CEILING_DB = 8f

    /** Share of the lift per Simple band: 31, 63, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz. */
    val WEIGHTS = floatArrayOf(1f, 1f, 0.6f, 0.2f, 0f, 0f, 0f, 0f, 0.3f, 0.5f)

    /** Total lift in dB for a volume fraction (0 = silent, 1 = max). */
    fun amountDb(volumeFraction: Float): Float {
        if (volumeFraction.isNaN()) return 0f
        val v = volumeFraction.coerceIn(0f, 1f)
        return ((START_FRACTION - v) / START_FRACTION).coerceIn(0f, 1f) * MAX_DB
    }

    /** Extra dB per band, rounded to 0.5 dB so small volume steps don't rewrite the effect. */
    fun extraFor(volumeFraction: Float): FloatArray {
        val a = amountDb(volumeFraction)
        return FloatArray(WEIGHTS.size) { i -> (a * WEIGHTS[i] * 2f).roundToInt() / 2f }
    }

    /** A band's gain with the lift added, capped at [CEILING_DB]. */
    fun combine(gainDb: Float, extraDb: Float): Float {
        if (extraDb <= 0f || extraDb.isNaN()) return gainDb
        return max(gainDb, min(gainDb + extraDb, CEILING_DB))
    }

    /** Media volume index → fraction of its range. */
    fun fraction(index: Int, min: Int, max: Int): Float =
        if (max <= min) 1f else ((index - min).toFloat() / (max - min)).coerceIn(0f, 1f)
}
