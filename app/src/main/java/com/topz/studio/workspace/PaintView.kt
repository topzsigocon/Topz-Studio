package com.topz.studio.workspace

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.topz.studio.drawing.Brush
import com.topz.studio.drawing.BrushLibrary
import com.topz.studio.drawing.FloodFill
import com.topz.studio.drawing.PaintDocument
import com.topz.studio.drawing.Selection
import com.topz.studio.drawing.StrokeRenderer
import com.topz.studio.drawing.StrokeSurface
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

enum class Tool { BRUSH, SMUDGE, ERASER, FILL, SELECT, PICKER, HAND }
enum class SelShape { RECT, ELLIPSE, LASSO, WAND }

/**
 * The painting surface: shows the flattened document, handles zoom / pan (two fingers),
 * drawing (one finger or stylus with pressure and tilt), smudge, fill, selections, colour picking
 * and palm rejection.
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
    var selShape = SelShape.RECT
    var selMode = Selection.Mode.REPLACE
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

    // selection drag state (document coordinates)
    private var selDragging = false
    private var selX0 = 0f
    private var selY0 = 0f
    private var selX1 = 0f
    private var selY1 = 0f
    private var lasso: Path? = null
    private val tint = Paint().apply {
        colorFilter = PorterDuffColorFilter(Theme.GOLD, PorterDuff.Mode.SRC_IN)
        alpha = 70
    }
    private val antA = Paint().apply { style = Paint.Style.STROKE; color = 0xFF000000.toInt() }
    private val antB = Paint().apply { style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt() }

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
        selDragging = false; lasso = null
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

    // ---- selection commands (used by the workspace buttons) ----
    fun selectAll() { guardSelection { doc.selection.selectAll() } }
    fun selectNone() { doc.selection.clear(); invalidate() }
    fun invertSelection() { if (doc.selection.active) guardSelection { doc.selection.invert() } else onMessage("Nothing is selected") }

    fun clearSelected() {
        val l = doc.activeLayer()
        when {
            !doc.selection.active -> onMessage("Nothing is selected")
            l.vec != null -> onMessage("This is a vector layer: rasterize it first")
            !l.visible -> onMessage("The active layer is hidden")
            l.locked -> onMessage("The active layer is locked")
            else -> {
                val e = doc.selection.clearPixels(l)
                if (e != null) { doc.history.push(e); refresh(null); onDocChanged() }
            }
        }
    }

    private fun guardSelection(f: () -> Unit) {
        try { f() } catch (e: OutOfMemoryError) { onMessage("Not enough memory for a selection on this canvas") }
        invalidate()
    }

    // ---- drawing of the view ----
    override fun onDraw(c: Canvas) {
        c.drawColor(Theme.BLACK)
        c.save()
        c.translate(panX, panY)
        c.scale(scale, scale)
        bmpPaint.isFilterBitmap = scale < 2f
        c.drawBitmap(display, 0f, 0f, bmpPaint)
        framePaint.strokeWidth = 1f / scale
        c.drawRect(0f, 0f, doc.w.toFloat(), doc.h.toFloat(), framePaint)
        doc.selection.mask?.let { c.drawBitmap(it, 0f, 0f, tint) }
        doc.selection.outline?.let { ants(c, it) }
        if (selDragging) {
            val p = Path()
            when (selShape) {
                SelShape.RECT -> p.addRect(min(selX0, selX1), min(selY0, selY1), max(selX0, selX1), max(selY0, selY1), Path.Direction.CW)
                SelShape.ELLIPSE -> p.addOval(min(selX0, selX1), min(selY0, selY1), max(selX0, selX1), max(selY0, selY1), Path.Direction.CW)
                SelShape.LASSO -> lasso?.let { p.addPath(it) }
                SelShape.WAND -> {}
            }
            ants(c, p)
        }
        c.restore()
    }

    private fun ants(c: Canvas, p: Path) {
        val w = 1.5f / scale
        antA.strokeWidth = w; antB.strokeWidth = w
        antA.pathEffect = DashPathEffect(floatArrayOf(6f / scale, 6f / scale), 0f)
        antB.pathEffect = DashPathEffect(floatArrayOf(6f / scale, 6f / scale), 6f / scale)
        c.drawPath(p, antA)
        c.drawPath(p, antB)
    }

    private fun dx(sx: Float) = (sx - panX) / scale
    private fun dy(sy: Float) = (sy - panY) / scale

    private fun stylus(e: MotionEvent) = e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
    private fun pr(e: MotionEvent, v: Float): Float = if (stylus(e)) v.coerceIn(0.05f, 1f) else 1f
    private fun tiltOf(e: MotionEvent, i: Int): Float {
        if (!stylus(e)) return 0f
        return if (i < 0) e.getAxisValue(MotionEvent.AXIS_TILT) else e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i)
    }
    /** Direction the stylus leans towards, in canvas angle (radians, 0 = +x). */
    private fun azOf(e: MotionEvent, i: Int): Float {
        if (!stylus(e)) return 0f
        val o = if (i < 0) e.getAxisValue(MotionEvent.AXIS_ORIENTATION) else e.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, i)
        return o - Math.PI.toFloat() / 2f
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (stylus(e)) lastStylus = e.eventTime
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
            Tool.SELECT -> selectDown(x, y)
            else -> beginStroke(x, y, pr(e, e.pressure), tiltOf(e, -1), azOf(e, -1))
        }
    }

    private fun checkLayer(): String? {
        val l = doc.activeLayer()
        return when {
            l.vec != null -> "This is a vector layer: use Edit vector, or Rasterize it to paint on it"
            !l.visible -> "The active layer is hidden"
            l.locked -> "The active layer is locked"
            else -> null
        }
    }

    private fun beginStroke(x: Float, y: Float, p: Float, t: Float, az: Float) {
        val l = doc.activeLayer()
        val b = when (tool) {
            Tool.ERASER -> brush.copy(eraser = true, smudge = false)
            Tool.SMUDGE -> brush.copy(smudge = true, eraser = false)
            else -> if (brush.smudge || brush.eraser) brush.copy(smudge = false, eraser = false) else brush
        }
        val buffer = if (b.smudge) null else doc.buffer()
        val msg = checkLayer() ?: when {
            b.eraser && l.alphaLock -> "Alpha lock is on: the eraser is disabled"
            doc.selection.active && !b.smudge && buffer == null -> "Selections need a canvas of 16 megapixels or less"
            else -> null
        }
        if (msg != null) { onMessage(msg); ignoring = true; return }
        val s = StrokeRenderer(l, b, color, StrokeSurface(buffer, doc.selection))
        stroke = s
        s.begin(x, y, p, t, az)
        flush(s)
    }

    private fun fillAt(x: Float, y: Float) {
        val l = doc.activeLayer()
        val msg = checkLayer() ?: if (doc.w.toLong() * doc.h > FloodFill.MAX_PIXELS) "This canvas is too large for the fill tool" else null
        ignoring = true
        if (msg != null) { onMessage(msg); return }
        val entry = FloodFill.fill(l, floor(x).toInt(), floor(y).toInt(), color, fillTolerance, doc.selection.toBooleanArray())
        if (entry != null) { doc.history.push(entry); refresh(null); onDocChanged() }
    }

    // ---- selection gestures ----
    private fun selectDown(x: Float, y: Float) {
        if (selShape == SelShape.WAND) { wand(x, y); ignoring = true; return }
        selDragging = true
        selX0 = x; selY0 = y; selX1 = x; selY1 = y
        lasso = if (selShape == SelShape.LASSO) Path().also { it.moveTo(x, y) } else null
        invalidate()
    }

    private fun wand(x: Float, y: Float) {
        val l = doc.activeLayer()
        val reg = FloodFill.region(l, floor(x).toInt(), floor(y).toInt(), fillTolerance, null)
        if (reg == null) { onMessage("Nothing to select here"); return }
        guardSelection { doc.selection.setRegion(reg, selMode) }
    }

    private fun selectUp(x: Float, y: Float) {
        if (!selDragging) return
        selDragging = false
        selX1 = x; selY1 = y
        val p = Path()
        when (selShape) {
            SelShape.RECT, SelShape.ELLIPSE -> {
                val l = max(0f, min(selX0, selX1)); val t = max(0f, min(selY0, selY1))
                val r = min(doc.w.toFloat(), max(selX0, selX1)); val b = min(doc.h.toFloat(), max(selY0, selY1))
                if (r - l < 2f || b - t < 2f) { invalidate(); return }
                if (selShape == SelShape.RECT) p.addRect(l, t, r, b, Path.Direction.CW) else p.addOval(l, t, r, b, Path.Direction.CW)
            }
            SelShape.LASSO -> {
                val lp = lasso ?: return
                lp.lineTo(x, y); lp.close()
                if (abs(selX1 - selX0) < 1f && abs(selY1 - selY0) < 1f && lassoTooSmall(lp)) { lasso = null; invalidate(); return }
                p.addPath(lp)
            }
            SelShape.WAND -> return
        }
        lasso = null
        guardSelection { doc.selection.setPath(p, selMode) }
    }

    private fun lassoTooSmall(p: Path): Boolean {
        val b = android.graphics.RectF(); p.computeBounds(b, true)
        return b.width() < 2f || b.height() < 2f
    }

    private fun move(e: MotionEvent) {
        when (tool) {
            Tool.PICKER -> pick(dx(e.x), dy(e.y))
            Tool.HAND -> { panX += e.x - hx; panY += e.y - hy; hx = e.x; hy = e.y; invalidate() }
            Tool.FILL -> {}
            Tool.SELECT -> {
                if (!selDragging) return
                selX1 = dx(e.x); selY1 = dy(e.y)
                lasso?.lineTo(selX1, selY1)
                invalidate()
            }
            else -> {
                val s = stroke ?: return
                for (i in 0 until e.historySize)
                    s.move(dx(e.getHistoricalX(i)), dy(e.getHistoricalY(i)), pr(e, e.getHistoricalPressure(i)), tiltOf(e, i), azOf(e, i))
                s.move(dx(e.x), dy(e.y), pr(e, e.pressure), tiltOf(e, -1), azOf(e, -1))
                flush(s)
            }
        }
    }

    private fun up(e: MotionEvent) {
        if (tool == Tool.SELECT) { selectUp(dx(e.x), dy(e.y)); return }
        val s = stroke ?: return
        val entry = s.end(dx(e.x), dy(e.y), pr(e, e.pressure), tiltOf(e, -1), azOf(e, -1))
        flush(s)
        stroke = null
        if (entry != null) { doc.history.push(entry); onDocChanged() }
    }

    /** Abort the stroke (or selection drag) in progress and restore the pixels it touched. */
    private fun cancelStroke() {
        if (selDragging) { selDragging = false; lasso = null; invalidate() }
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
