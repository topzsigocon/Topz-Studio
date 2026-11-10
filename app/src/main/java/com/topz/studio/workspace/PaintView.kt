package com.topz.studio.workspace

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.topz.studio.drawing.Brush
import com.topz.studio.drawing.BrushLibrary
import com.topz.studio.drawing.FloodFill
import com.topz.studio.drawing.PaintDocument
import com.topz.studio.drawing.StrokeRenderer
import kotlin.math.floor
import kotlin.math.min

enum class Tool { BRUSH, ERASER, FILL, PICKER, HAND }

/**
 * The painting surface: shows the flattened document, handles zoom / pan (two fingers),
 * drawing (one finger or stylus with pressure), colour picking and palm rejection.
 */
class PaintView(ctx: Context) : View(ctx) {
    lateinit var doc: PaintDocument
        private set
    private lateinit var display: Bitmap
    private lateinit var dc: Canvas

    var tool = Tool.BRUSH
    var brush: Brush = BrushLibrary.presets[0].copy()
    var color: Int = Theme.INK
    var fillTolerance = 32
    var stylusOnly = false
    var onColorPicked: (Int) -> Unit = {}
    var onDocChanged: () -> Unit = {}
    var onMessage: (String) -> Unit = {}

    private var scale = 1f
    private var panX = 0f
    private var panY = 0f
    private var stroke: StrokeRenderer? = null
    private var gesture = false
    private var ignoring = false
    private var lastStylus = -10000L
    private var hx = 0f
    private var hy = 0f
    private var lfx = 0f
    private var lfy = 0f
    private val bmpPaint = Paint()
    private val framePaint = Paint().apply { style = Paint.Style.STROKE; color = Theme.GOLD }

    private val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean { lfx = d.focusX; lfy = d.focusY; return true }
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val ns = (scale * d.scaleFactor).coerceIn(0.05f, 40f)
            val k = ns / scale
            panX = d.focusX - (d.focusX - panX) * k + (d.focusX - lfx)
            panY = d.focusY - (d.focusY - panY) * k + (d.focusY - lfy)
            scale = ns; lfx = d.focusX; lfy = d.focusY
            invalidate()
            return true
        }
    })

    init { setDocument(PaintDocument(2048, 2048)) }

    fun setDocument(d: PaintDocument) {
        cancelStroke()
        if (::doc.isInitialized) doc.release()
        if (::display.isInitialized) display.recycle()
        doc = d
        display = Bitmap.createBitmap(d.w, d.h, Bitmap.Config.ARGB_8888)
        dc = Canvas(display)
        refresh(null)
        fit()
    }

    fun fit() {
        if (width == 0 || height == 0) return
        scale = min(width.toFloat() / doc.w, height.toFloat() / doc.h) * 0.94f
        panX = (width - doc.w * scale) / 2f
        panY = (height - doc.h * scale) / 2f
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); fit() }

    /** Re-composite the document (whole canvas when [dirty] is null) and redraw. */
    fun refresh(dirty: Rect?) { doc.composite(dc, dirty); invalidate() }
    fun redraw() = refresh(null)

    fun undo() { cancelStroke(); if (doc.history.undo()) { refresh(null); onDocChanged() } }
    fun redo() { cancelStroke(); if (doc.history.redo()) { refresh(null); onDocChanged() } }

    /** A copy of the flattened image (paper included) for export. */
    fun snapshot(): Bitmap = display.copy(Bitmap.Config.ARGB_8888, false)

    override fun onDraw(c: Canvas) {
        c.drawColor(Theme.BLACK)
        c.save()
        c.translate(panX, panY)
        c.scale(scale, scale)
        bmpPaint.isFilterBitmap = scale < 2f
        c.drawBitmap(display, 0f, 0f, bmpPaint)
        framePaint.strokeWidth = 1f / scale
        c.drawRect(0f, 0f, doc.w.toFloat(), doc.h.toFloat(), framePaint)
        c.restore()
    }

    private fun dx(sx: Float) = (sx - panX) / scale
    private fun dy(sy: Float) = (sy - panY) / scale

    private fun pr(e: MotionEvent, v: Float): Float =
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) v.coerceIn(0.05f, 1f) else 1f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) lastStylus = e.eventTime
        scaler.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { gesture = false; ignoring = false; down(e) }
            MotionEvent.ACTION_POINTER_DOWN -> { if (!gesture) cancelStroke(); gesture = true }
            MotionEvent.ACTION_MOVE -> if (!gesture && !ignoring && e.pointerCount == 1) move(e)
            MotionEvent.ACTION_UP -> { if (!gesture && !ignoring) up(e); gesture = false }
            MotionEvent.ACTION_CANCEL -> { cancelStroke(); gesture = false }
        }
        return true
    }

    private fun down(e: MotionEvent) {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && e.touchMajor > resources.displayMetrics.density * 48f * 1.6f) { ignoring = true; return }
        // palm rejection: ignore finger touches shortly after the stylus was used
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && (stylusOnly || e.eventTime - lastStylus < 2500)) { ignoring = true; return }
        val x = dx(e.x); val y = dy(e.y)
        when (tool) {
            Tool.PICKER -> pick(x, y)
            Tool.HAND -> { hx = e.x; hy = e.y }
            Tool.FILL -> fillAt(x, y)
            else -> beginStroke(x, y, pr(e, e.pressure))
        }
    }

    private fun beginStroke(x: Float, y: Float, p: Float) {
        val l = doc.activeLayer()
        val msg = when {
            !l.visible -> "The active layer is hidden"
            l.locked -> "The active layer is locked"
            tool == Tool.ERASER && l.alphaLock -> "Alpha lock is on: the eraser is disabled"
            else -> null
        }
        if (msg != null) { onMessage(msg); ignoring = true; return }
        val b = if (tool == Tool.ERASER) brush.copy(eraser = true) else brush
        val s = StrokeRenderer(l, b, color)
        stroke = s
        s.begin(x, y, p)
        flush(s)
    }

    private fun fillAt(x: Float, y: Float) {
        val l = doc.activeLayer()
        val msg = when {
            !l.visible -> "The active layer is hidden"
            l.locked -> "The active layer is locked"
            doc.w.toLong() * doc.h > FloodFill.MAX_PIXELS -> "This canvas is too large for the fill tool"
            else -> null
        }
        if (msg != null) { onMessage(msg); ignoring = true; return }
        val entry = FloodFill.fill(l, floor(x).toInt(), floor(y).toInt(), color, fillTolerance)
        if (entry != null) { doc.history.push(entry); refresh(null); onDocChanged() }
        ignoring = true
    }

    private fun move(e: MotionEvent) {
        when (tool) {
            Tool.PICKER -> pick(dx(e.x), dy(e.y))
            Tool.HAND -> { panX += e.x - hx; panY += e.y - hy; hx = e.x; hy = e.y; invalidate() }
            Tool.FILL -> {}
            else -> {
                val s = stroke ?: return
                for (i in 0 until e.historySize)
                    s.move(dx(e.getHistoricalX(i)), dy(e.getHistoricalY(i)), pr(e, e.getHistoricalPressure(i)))
                s.move(dx(e.x), dy(e.y), pr(e, e.pressure))
                flush(s)
            }
        }
    }

    private fun up(e: MotionEvent) {
        val s = stroke ?: return
        val entry = s.end(dx(e.x), dy(e.y), pr(e, e.pressure))
        flush(s)
        stroke = null
        if (entry != null) { doc.history.push(entry); onDocChanged() }
    }

    /** Abort the stroke in progress and restore the pixels it touched. */
    private fun cancelStroke() {
        val s = stroke ?: return
        stroke = null
        s.finish()?.undo()
        refresh(null)
    }

    private fun flush(s: StrokeRenderer) { s.takeDirty()?.let { refresh(it) } }

    private fun pick(x: Float, y: Float) {
        val px = x.toInt().coerceIn(0, doc.w - 1); val py = y.toInt().coerceIn(0, doc.h - 1)
        onColorPicked(display.getPixel(px, py) or 0xFF000000.toInt())
    }
}
