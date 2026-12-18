package com.bearinmind.equalizer314.ui

import android.content.Context
import com.bearinmind.equalizer314.R
import kotlin.math.abs

/**
 * Easy mode's plain-language wording: names for frequency regions instead of Hz,
 * and loudness words instead of dB. Every editor (Simple bars, Graphic cards,
 * the graph's drag label) goes through here so the words stay consistent.
 */
object PlainLabels {

    /** The 10 slider frequencies (Hz) shared by Simple mode and Easy mode. */
    val FREQUENCIES = floatArrayOf(31f, 63f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

    /** Upper edge (Hz, exclusive) of each named region, matched to [NAMES] by index. */
    private val EDGES = floatArrayOf(45f, 90f, 180f, 350f, 700f, 1400f, 2800f, 5600f, 11000f)
    private val NAMES = intArrayOf(
        R.string.plain_band_rumble, R.string.plain_band_deep_bass, R.string.plain_band_bass,
        R.string.plain_band_warmth, R.string.plain_band_body, R.string.plain_band_voice,
        R.string.plain_band_edge, R.string.plain_band_clarity, R.string.plain_band_crisp,
        R.string.plain_band_sparkle,
    )

    /** "Bass", "Voice", "Sparkle"… for a frequency in Hz. */
    fun bandName(context: Context, frequencyHz: Float): String {
        val i = EDGES.indexOfFirst { frequencyHz < it }.let { if (it < 0) NAMES.size - 1 else it }
        return context.getString(NAMES[i])
    }

    /** "Much less" … "Normal" … "Much more" for a gain in dB. */
    fun level(context: Context, gainDb: Float): String = context.getString(
        when {
            abs(gainDb) < 0.5f -> R.string.plain_level_normal
            gainDb >= 7f -> R.string.plain_level_much_more
            gainDb >= 3f -> R.string.plain_level_more
            gainDb > 0f -> R.string.plain_level_bit_more
            gainDb <= -7f -> R.string.plain_level_much_less
            gainDb <= -3f -> R.string.plain_level_less
            else -> R.string.plain_level_bit_less
        }
    )

    /** Compact mark for tight spaces: "+++", "+", "•", "−−"… (same thresholds as [level]). */
    fun marks(gainDb: Float): String = when {
        abs(gainDb) < 0.5f -> "\u2022"
        gainDb >= 7f -> "+++"
        gainDb >= 3f -> "++"
        gainDb > 0f -> "+"
        gainDb <= -7f -> "\u2212\u2212\u2212"
        gainDb <= -3f -> "\u2212\u2212"
        else -> "\u2212"
    }

    /** "Bass: More" — one line for a band being dragged. */
    fun describe(context: Context, frequencyHz: Float, gainDb: Float): String =
        context.getString(R.string.plain_band_level, bandName(context, frequencyHz), level(context, gainDb))
}
