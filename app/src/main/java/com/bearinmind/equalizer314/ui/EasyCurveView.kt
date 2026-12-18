package com.bearinmind.equalizer314.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import androidx.core.graphics.PathParser
import kotlin.math.exp

/**
 * Display-only picture of a 10-slider sound: a smooth line through the slider gains
 * (Easy mode edits with the sliders, never on this curve). [mini] draws the compact
 * version used on preset cards.
 */
class EasyCurveView(context: Context, private val mini: Boolean = false) : View(context) {

    var gains = FloatArray(10)
        set(value) { field = value.copyOf(); invalidate() }
    var lineColor = 0xFFEDEDED.toInt()
        set(value) { field = value; invalidate() }

    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = (if (mini) 2f else 2.5f) * d; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val area = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14FFFFFF }
    private val zero = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x24FFFFFF; strokeWidth = d; style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(3 * d, 5 * d), 0f)
    }
    private val path = Path()
    private val areaPath = Path()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Smooth stand-in for the summed band responses (same shape the sliders suggest). */
    private fun response(x: Float): Float {
        var y = 0f
        for (i in 0 until 10) { val dd = x - i; y += gains.getOrElse(i) { 0f } * exp(-(dd * dd) / (2f * 0.75f * 0.75f)) }
        return (y * 0.62f).coerceIn(-12f, 12f)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val inset = if (mini) 4 * d else 6 * d
        val mid = h / 2f
        if (!mini) canvas.drawLine(0f, mid, w, mid, zero)
        path.reset()
        for (k in 0..60) {
            val x = k / 60f * 9f
            val px = k / 60f * w
            val py = mid - response(x) / 12f * (mid - inset)
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        if (!mini) {
            areaPath.set(path); areaPath.lineTo(w, mid); areaPath.lineTo(0f, mid); areaPath.close()
            canvas.drawPath(areaPath, area)
        }
        line.color = lineColor
        canvas.drawPath(path, line)
    }
}

/** Stroke icons drawn from 24×24 SVG path data, tinted with [color]. */
class EasyIconView(context: Context, pathData: String, private val sizeDp: Int = 24) : View(context) {
    private val src: Path = PathParser.createPathFromPathData(pathData)
    private val scaled = Path()
    private val m = android.graphics.Matrix()
    var color = 0xFFF2F2F2.toInt()
        set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = (sizeDp * resources.displayMetrics.density).toInt()
        setMeasuredDimension(resolveSize(s, widthMeasureSpec), resolveSize(s, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height) / 24f
        m.setScale(s, s); m.postTranslate((width - 24 * s) / 2f, (height - 24 * s) / 2f)
        src.transform(m, scaled)
        paint.strokeWidth = 1.8f * s
        paint.color = color
        canvas.drawPath(scaled, paint)
    }

    companion object {
        const val HEADPHONES = "M4 14v-2a8 8 0 0 1 16 0v2M4 14h3v6H5a1 1 0 0 1-1-1zM20 14h-3v6h2a1 1 0 0 0 1-1z"
        const val USB = "M12 2v14M8 6l4-4 4 4M7 12h10v4a5 5 0 0 1-10 0z"
        const val PHONE = "M7 2h10a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V3a1 1 0 0 1 1-1zM12 18h.01"
        const val SPEAKER = "M11 5L6 9H2v6h4l5 4zM15.5 8.5a5 5 0 0 1 0 7M19 5a10 10 0 0 1 0 14"
        const val SOUND = "M4 18V12M8 18V7M12 18V10M16 18V5M20 18v-4"
        const val LIST = "M4 6h16M4 12h16M4 18h10"
        const val GEAR = "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"
        const val POWER = "M12 3v8M6.3 7.2a8 8 0 1 0 11.4 0"
        const val CHEVRON_DOWN = "M6 9l6 6 6-6"
        const val CHEVRON_RIGHT = "M9 6l6 6-6 6"
        const val CHECK = "M5 12l5 5 9-10"
        const val STAR = "M12 3l2.6 5.6 6.1.7-4.5 4.2 1.2 6L12 16.6 6.6 19.5l1.2-6L3.3 9.3l6.1-.7z"
        const val EASY = "M5 18V12M9 18V7M13 18V10M17 18V5M21 18v-4"
        const val ADVANCED = "M3 15c3 0 4-8 7-8s3 10 6 10 3-6 5-6"
    }
}
