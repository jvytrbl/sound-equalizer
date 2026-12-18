package com.bearinmind.equalizer314.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Easy mode's 10 sliders, grouped into Bass (4), Mids (3) and Treble (3) panels.
 * Each slider fills from the middle line (Normal) up or down; the band names sit under
 * the sliders on two staggered rows so every word stays whole. Drag a slider to change
 * it; [onSelect] fires on touch, [onChange] while dragging, [onDragEnd] on release.
 */
class EasyBandsView(context: Context) : View(context) {

    var gains = FloatArray(10)
        set(value) { field = value.copyOf(); invalidate() }
    var selected = 2
        set(value) { field = value; invalidate() }

    var onSelect: ((Int) -> Unit)? = null
    var onChange: ((Int, Float) -> Unit)? = null
    var onDragEnd: (() -> Unit)? = null

    private val groups = listOf(Triple("BASS", 0, 4), Triple("MIDS", 4, 7), Triple("TREBLE", 7, 10))
    private val names = PlainLabels.FREQUENCIES.map { PlainLabels.bandName(context, it) }

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val groupGap = 6 * d
    private val pad = 3 * d
    private val headerH = 22 * d
    private val marksH = 18 * d
    private val labelsH = 38 * d
    private val trackW = 22 * d

    private val panel = Paint(Paint.ANTI_ALIAS_FLAG)
    private val panelStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d; color = 0x14FFFFFF }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF4F4F4.toInt() }
    // Dark outline instead of a shadow layer: shadows forced slow software drawing on every frame of a drag.
    private val knobEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; color = 0x99000000.toInt() }
    private val mid = Paint().apply { color = 0x29FFFFFF; strokeWidth = d }
    private val header = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * sp; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.08f
    }
    private val marks = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * sp; textAlign = Paint.Align.CENTER; color = 0xFFCFCFCF.toInt() }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * sp; textAlign = Paint.Align.CENTER }
    private val r = RectF()

    init {
        isClickable = true
        contentDescription = context.getString(com.bearinmind.equalizer314.R.string.easy_sliders_desc)
    }

    private fun colW(): Float = (width - 2 * groupGap - 6 * pad) / 10f
    private fun centerX(i: Int): Float {
        val g = groups.indexOfFirst { i in it.second until it.third }
        return g * groupGap + (2 * g + 1) * pad + (i + 0.5f) * colW()
    }
    private fun trackTop() = headerH + marksH
    private fun trackBottom() = height - labelsH - 4 * d
    private fun yOf(gain: Float): Float {
        val t = trackTop(); val b = trackBottom()
        return b - (gain + 12f) / 24f * (b - t)
    }

    override fun onDraw(canvas: Canvas) {
        val cw = colW()
        // Group panels + headers
        groups.forEachIndexed { g, (title, a, b) ->
            val left = g * groupGap + 2 * g * pad + a * cw
            val right = left + (b - a) * cw + 2 * pad
            r.set(left, 0f, right, height.toFloat() - 2 * d)
            panel.color = if (g == 1) 0x08FFFFFF else 0x10FFFFFF
            canvas.drawRoundRect(r, 18 * d, 18 * d, panel)
            canvas.drawRoundRect(r, 18 * d, 18 * d, panelStroke)
            header.color = if (g == 1) 0xFFB8B8B8.toInt() else 0xFFE6E6E6.toInt()
            canvas.drawText(title, (left + right) / 2f, 16 * d, header)
        }
        val top = trackTop(); val bottom = trackBottom(); val zeroY = yOf(0f)
        for (i in 0 until 10) {
            val cx = centerX(i); val on = i == selected; val g = gains.getOrElse(i) { 0f }
            canvas.drawText(PlainLabels.marks(g), cx, headerH + 13 * d, marks)
            track.color = if (on) 0x1FFFFFFF else 0x0DFFFFFF
            trackStroke.color = if (on) 0x59FFFFFF else 0x14FFFFFF
            r.set(cx - trackW / 2, top, cx + trackW / 2, bottom)
            canvas.drawRoundRect(r, trackW / 2, trackW / 2, track)
            canvas.drawRoundRect(r, trackW / 2, trackW / 2, trackStroke)
            canvas.drawLine(cx - trackW / 2 - 3 * d, zeroY, cx + trackW / 2 + 3 * d, zeroY, mid)
            val y = yOf(g)
            if (abs(g) > 0.01f) {
                fill.color = if (on) 0xBFFFFFFF.toInt() else 0x61FFFFFF
                r.set(cx - trackW / 2, minOf(y, zeroY), cx + trackW / 2, maxOf(y, zeroY))
                canvas.drawRoundRect(r, trackW / 2, trackW / 2, fill)
            }
            r.set(cx - 14 * d, y - 4 * d, cx + 14 * d, y + 4 * d)
            canvas.drawRoundRect(r, 4 * d, 4 * d, knobEdge)
            canvas.drawRoundRect(r, 4 * d, 4 * d, knob)
            label.color = if (on) 0xFFFFFFFF.toInt() else 0xFFB4B4B4.toInt()
            label.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val ly = bottom + 18 * d + if (i % 2 == 1) 17 * d else 0f
            canvas.drawText(names[i], cx, ly, label)
        }
    }

    // Touch: a touch only selects a band; the value moves after a deliberate vertical drag, relative to
    // where the drag started (no jump to the finger), and stays on that band until the finger lifts.
    private var dragging = -1
    private var moving = false
    private var downX = 0f
    private var downY = 0f
    private var startGain = 0f
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    /** Nearest band, but the selected one wins within ¾ of a column, so it is easy to stay on. */
    private fun bandAt(x: Float): Int {
        if (abs(centerX(selected) - x) < colW() * 0.75f) return selected
        return (0 until 10).minByOrNull { abs(centerX(it) - x) } ?: 0
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                dragging = bandAt(e.x)
                moving = false
                downX = e.x; downY = e.y
                startGain = gains[dragging]
                selected = dragging
                onSelect?.invoke(dragging)
            }
            MotionEvent.ACTION_MOVE -> if (dragging >= 0) {
                val dy = e.y - downY
                if (!moving) {
                    // Start only on a clearly vertical drag; a sideways drift hands the touch back to the page.
                    if (abs(dy) > slop && abs(dy) > abs(e.x - downX)) { moving = true; downY = e.y }
                    else if (abs(e.x - downX) > slop * 2) { parent?.requestDisallowInterceptTouchEvent(false); dragging = -1 }
                } else update(e.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging >= 0 && moving) onDragEnd?.invoke()
                dragging = -1
                moving = false
                parent?.requestDisallowInterceptTouchEvent(false)
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun update(y: Float) {
        val t = trackTop(); val b = trackBottom()
        // Relative: the full track height is the full −12…+12 range.
        val g = Math.round((startGain + (downY - y) / (b - t) * 24f).coerceIn(-12f, 12f)).toFloat()
        if (g != gains[dragging]) {
            gains[dragging] = g
            invalidate()
            onChange?.invoke(dragging, g)
        }
    }
}
