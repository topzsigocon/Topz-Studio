package com.topz.studio.workspace

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.MotionEvent
import android.view.View
import com.topz.studio.drawing.Curves
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Tone curve editor: touch the curve to add a point, drag a point to bend the curve, drag an inner point out of
 * the box to delete it. Four curves: master (RGB), red, green, blue.
 */
class CurveView(ctx: Context) : View(ctx) {
    val pts = Array(4) { arrayListOf(PointF(0f, 0f), PointF(255f, 255f)) }
    var channel = 0
        set(v) { field = v; invalidate() }
    var onChange: (() -> Unit)? = null
    var onTouch: ((Boolean) -> Unit)? = null

    private val d = ctx.resources.displayMetrics.density
    private val pad = 14f * d
    private val grid = Paint().apply { color = 0x33FFFFFF; strokeWidth = 1f }
    private val diag = Paint().apply { color = 0x22FFFFFF; strokeWidth = 1f }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bg = Paint().apply { color = 0xFF080A0F.toInt() }
    private var drag = -1

    private val colors = intArrayOf(0xFFF5F5F5.toInt(), 0xFFFF5A5A.toInt(), 0xFF5AD25A.toInt(), 0xFF5A9BFF.toInt())

    fun lut(ch: Int): IntArray {
        val p = pts[ch]
        return Curves.lut(FloatArray(p.size) { p[it].x }, FloatArray(p.size) { p[it].y })
    }
    fun luts(): Array<IntArray> = Array(4) { lut(it) }
    fun reset() { for (p in pts) { p.clear(); p.add(PointF(0f, 0f)); p.add(PointF(255f, 255f)) }; invalidate(); onChange?.invoke() }
    fun isIdentity(): Boolean = pts.all { p -> p.size == 2 && p[0].y == 0f && p[1].y == 255f }

    override fun onMeasure(w: Int, h: Int) {
        val s = min(MeasureSpec.getSize(w), (300 * d).toInt())
        setMeasuredDimension(s, s)
    }

    private fun px(v: Float) = pad + v / 255f * (width - 2 * pad)
    private fun py(v: Float) = height - pad - v / 255f * (height - 2 * pad)
    private fun vx(x: Float) = ((x - pad) / (width - 2 * pad) * 255f)
    private fun vy(y: Float) = ((height - pad - y) / (height - 2 * pad) * 255f)

    override fun onDraw(c: Canvas) {
        c.drawRect(pad, pad, width - pad, height - pad, bg)
        for (i in 0..4) {
            val v = i * 255f / 4
            c.drawLine(px(v), py(0f), px(v), py(255f), grid)
            c.drawLine(px(0f), py(v), px(255f), py(v), grid)
        }
        c.drawLine(px(0f), py(0f), px(255f), py(255f), diag)
        // curves of the other channels faintly, the active one on top
        for (ch in intArrayOf(0, 1, 2, 3).filter { it != channel } + channel) {
            if (ch != channel && pts[ch].size == 2 && pts[ch][0].y == 0f && pts[ch][1].y == 255f) continue
            val lu = lut(ch)
            val path = Path()
            for (x in 0..255) { if (x == 0) path.moveTo(px(0f), py(lu[0].toFloat())) else path.lineTo(px(x.toFloat()), py(lu[x].toFloat())) }
            line.color = colors[ch]; line.alpha = if (ch == channel) 255 else 70
            c.drawPath(path, line)
        }
        for ((i, p) in pts[channel].withIndex()) {
            dot.color = if (i == drag) 0xFFE5B94C.toInt() else 0xFFD4AF37.toInt()
            c.drawCircle(px(p.x), py(p.y), (if (i == drag) 9f else 7f) * d, dot)
            dot.color = 0xFF080A0F.toInt(); c.drawCircle(px(p.x), py(p.y), 3f * d, dot)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val p = pts[channel]
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                onTouch?.invoke(true)
                var best = -1; var bd = 26f * d
                for ((i, q) in p.withIndex()) { val dd = max(abs(px(q.x) - e.x), abs(py(q.y) - e.y)); if (dd < bd) { bd = dd; best = i } }
                if (best < 0 && p.size < 14) {
                    val x = vx(e.x).coerceIn(1f, 254f); val y = vy(e.y).coerceIn(0f, 255f)
                    var at = p.indexOfFirst { it.x > x }
                    if (at < 0) at = p.size
                    if (at > 0 && at < p.size && abs(p[at].x - x) >= 1f && abs(p[at - 1].x - x) >= 1f) { p.add(at, PointF(x, y)); best = at }
                }
                drag = best
                invalidate(); if (best >= 0) onChange?.invoke()
            }
            MotionEvent.ACTION_MOVE -> if (drag >= 0 && drag < p.size) {
                val last = p.size - 1
                val inner = drag in 1 until last
                if (inner && (e.y < pad - 36f * d || e.y > height - pad + 36f * d || e.x < pad - 36f * d || e.x > width - pad + 36f * d)) {
                    p.removeAt(drag); drag = -1
                } else {
                    val q = p[drag]
                    q.y = vy(e.y).coerceIn(0f, 255f)
                    if (inner) q.x = vx(e.x).coerceIn(p[drag - 1].x + 1f, p[drag + 1].x - 1f)
                }
                invalidate(); onChange?.invoke()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { drag = -1; onTouch?.invoke(false); invalidate() }
        }
        return true
    }
}
