package com.bearinmind.equalizer314.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * Easy mode's sliders, one group at a time: Bass (4 sliders), Mids (3) or Treble (3), each a
 * quarter to a third of the width, so a fingertip only ever lands on one. Each slider fills
 * from the middle line (Normal) up or down and shows its plain name and level word below.
 *
 * Touch: a slider is grabbed only when the finger starts on (or near) its white handle;
 * a touch anywhere else is left to the page, so swiping over the sliders scrolls. Once
 * grabbed it moves after a clearly vertical drag, relative to where the drag began (never
 * jumping to the finger), and stays on that slider until the finger lifts.
 * [onDragStart], [onChange] and [onDragEnd] report the drag.
 */
class EasyBandsView(context: Context) : View(context) {

    /** All 10 slider gains (dB); only [group]'s are drawn. */
    var gains = FloatArray(10)
        set(value) { field = value.copyOf(); invalidate() }

    /** 0 = Bass, 1 = Mids, 2 = Treble. */
    var group = 0
        set(value) { field = value.coerceIn(0, 2); invalidate(); updateDescription() }

    var onDragStart: (() -> Unit)? = null
    var onChange: ((Int, Float) -> Unit)? = null
    var onDragEnd: (() -> Unit)? = null

    companion object {
        val GROUPS = arrayOf(0 until 4, 4 until 7, 7 until 10)
        /** Handle hit box (the handle is 56 x 12 dp; this is a comfortable fingertip around it). */
        private const val GRAB_X_DP = 40f
        private const val GRAB_Y_DP = 28f
    }

    private val names = PlainLabels.FREQUENCIES.map { PlainLabels.bandName(context, it) }
    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val trackW = 44 * d
    private val labelsH = 52 * d

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x10FFFFFF }
    private val trackStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d; color = 0x1FFFFFFF }
    private val trackActive = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; color = 0x99FFFFFF.toInt() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x8CFFFFFF.toInt() }
    private val mid = Paint().apply { color = 0x2EFFFFFF; strokeWidth = d }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF4F4F4.toInt() }
    private val knobEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; color = 0x99000000.toInt() }
    private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 15 * sp; textAlign = Paint.Align.CENTER; color = 0xFFF2F2F2.toInt(); typeface = Typeface.DEFAULT_BOLD
    }
    private val level = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13 * sp; textAlign = Paint.Align.CENTER; color = 0xFFC8C8C8.toInt() }
    private val r = RectF()

    init {
        isClickable = true
        updateDescription()
    }

    private fun bands() = GROUPS[group]
    private fun colW() = width / bands().count().toFloat()
    private fun centerX(k: Int) = (k + 0.5f) * colW()
    private fun trackTop() = 6 * d
    private fun trackBottom() = height - labelsH
    private fun yOf(g: Float): Float {
        val t = trackTop(); val b = trackBottom()
        return b - (g + 12f) / 24f * (b - t)
    }

    private fun updateDescription() {
        contentDescription = bands().joinToString(", ") { "${names[it]} ${PlainLabels.level(context, gains[it])}" }
    }

    override fun onDraw(canvas: Canvas) {
        val zero = yOf(0f)
        bands().forEachIndexed { k, i ->
            val cx = centerX(k); val g = gains[i]; val active = i == dragging && moving
            r.set(cx - trackW / 2, trackTop(), cx + trackW / 2, trackBottom())
            canvas.drawRoundRect(r, trackW / 2, trackW / 2, track)
            canvas.drawRoundRect(r, trackW / 2, trackW / 2, if (active) trackActive else trackStroke)
            canvas.drawLine(cx - trackW / 2 - 6 * d, zero, cx + trackW / 2 + 6 * d, zero, mid)
            val y = yOf(g)
            if (abs(g) > 0.01f) {
                r.set(cx - trackW / 2, minOf(y, zero), cx + trackW / 2, maxOf(y, zero))
                canvas.drawRoundRect(r, trackW / 2, trackW / 2, fill)
            }
            r.set(cx - 28 * d, y - 6 * d, cx + 28 * d, y + 6 * d)
            canvas.drawRoundRect(r, 6 * d, 6 * d, knobEdge)
            canvas.drawRoundRect(r, 6 * d, 6 * d, knob)
            canvas.drawText(names[i], cx, trackBottom() + 22 * d, name)
            canvas.drawText(PlainLabels.level(context, g), cx, trackBottom() + 42 * d, level)
        }
    }

    private var dragging = -1
    private var moving = false
    private var downX = 0f
    private var downY = 0f
    private var startGain = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val k = (e.x / colW()).toInt().coerceIn(0, bands().count() - 1)
                // Not on the handle: let the page have this touch (scrolling).
                if (!onHandle(k, e.x, e.y)) { dragging = -1; return false }
                parent?.requestDisallowInterceptTouchEvent(true)
                dragging = bands().first + k
                moving = false
                downX = e.x; downY = e.y
                startGain = gains[dragging]
            }
            MotionEvent.ACTION_MOVE -> if (dragging >= 0) {
                if (!moving) {
                    val dy = abs(e.y - downY); val dx = abs(e.x - downX)
                    if (dy > slop && dy > dx) { moving = true; downY = e.y; onDragStart?.invoke(); invalidate() }
                    else if (dx > slop * 2) { parent?.requestDisallowInterceptTouchEvent(false); dragging = -1 }
                } else {
                    val g = Math.round((startGain + (downY - e.y) / (trackBottom() - trackTop()) * 24f).coerceIn(-12f, 12f)).toFloat()
                    if (g != gains[dragging]) {
                        gains[dragging] = g
                        updateDescription()
                        invalidate()
                        onChange?.invoke(dragging, g)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = dragging >= 0 && moving
                dragging = -1; moving = false
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                if (was) onDragEnd?.invoke()
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
        }
        return true
    }

    /** Generous hit box around a handle: ±[GRAB_X_DP] across, ±[GRAB_Y_DP] up and down. */
    private fun onHandle(k: Int, x: Float, y: Float): Boolean {
        val i = bands().first + k
        return abs(x - centerX(k)) <= GRAB_X_DP * d && abs(y - yOf(gains[i])) <= GRAB_Y_DP * d
    }

    override fun performClick(): Boolean = super.performClick()
}
