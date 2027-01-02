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
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.topz.studio.drawing.Retouch
import com.topz.studio.drawing.Brush
import com.topz.studio.drawing.BrushLibrary
import com.topz.studio.drawing.FloodFill
import com.topz.studio.drawing.Heal
import com.topz.studio.drawing.HealOps
import com.topz.studio.drawing.PaintDocument
import com.topz.studio.drawing.Selection
import com.topz.studio.drawing.StrokeRenderer
import com.topz.studio.drawing.VBMath
import com.topz.studio.drawing.StrokeSurface
import com.topz.studio.drawing.TransformSession
import com.topz.studio.gesture.GestureAction
import com.topz.studio.guide.DrawingGuides
import com.topz.studio.guide.GridLines
import com.topz.studio.guide.Ruler
import com.topz.studio.guide.RulerType
import com.topz.studio.gesture.TapGestures
import com.topz.studio.gesture.TapKind
import com.topz.studio.settings.AppSettings
import com.topz.studio.shape.Pt
import com.topz.studio.shape.Shape
import com.topz.studio.shape.ShapeRecognizer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class Tool { BRUSH, SMUDGE, ERASER, FILL, SELECT, PICKER, HAND, TRANSFORM, RETOUCH }
enum class SelShape { RECT, ELLIPSE, LASSO, WAND }
/** Where the fill bucket and magic wand read colours from. */
enum class FillSample(val label: String) { LAYER("Current layer"), REFERENCE("Reference layer"), ALL("All layers") }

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
    /** Retouch tool: which [com.topz.studio.drawing.Retouch] mode is active, and the clone stamp's source point / offset. */
    var retouchMode = com.topz.studio.drawing.Retouch.DODGE
    var cloneSrc: android.graphics.PointF? = null
    private var cloneOff: android.graphics.PointF? = null     // destination minus source, fixed by the first stroke after the source is set (aligned clone)
    private var cloneNow: android.graphics.PointF? = null     // where the stamp is reading from right now (for the marker)
    var settingSource = false
    fun clearCloneSource() { cloneSrc = null; cloneOff = null; cloneNow = null; settingSource = false; invalidate() }
    /** True while painting on the active layer's mask instead of its pixels (only effective when it has a mask). */
    var editMask = false
    fun maskEditing(): Boolean = editMask && doc.activeLayer().mask != null
    var brush: Brush = BrushLibrary.presets[0].copy()
    var color: Int = Theme.INK
    var fillTolerance = 32
    var fillSample = FillSample.LAYER
    /** Grow the fill by this many pixels so it also covers the soft edge of the lines. */
    var fillExpand = 0
    var stylusOnly = false
    var palmMs = 2500L        // ignore finger touches this long after the pen was used (0 = off)
    /** Symmetry and grid guides (set from the Guides dialog). */
    var guides = DrawingGuides()
        set(v) { field = v; gridKey = ""; syncRuler(); invalidate() }
    /** The drawing ruler (strokes that start near it are held to it); its place is not saved. */
    var ruler: Ruler? = null
        private set
    /** While true, dragging on the canvas moves the ruler or one of its handles instead of painting. */
    var rulerEdit = false
        set(v) { field = v; rulerDrag = -9; invalidate() }
    private var rulerDrag = -9           // -9 = not dragging, -2 = moving the whole ruler, >= 0 = a handle
    private var rulerLock = false
    private var rulerLastX = 0f
    private var rulerLastY = 0f
    private val rulerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Theme.GOLD }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Theme.GOLD }
    private val handleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Theme.ON_GOLD }

    private fun syncRuler() {
        if (!::doc.isInitialized) return
        val t = guides.ruler
        val r = ruler
        if (t == RulerType.OFF) { ruler = null; rulerEdit = false }
        else if (r == null || r.type != t) ruler = Ruler.default(t, doc.w, doc.h)
    }

    fun resetRuler() { ruler = null; syncRuler(); invalidate() }

    private fun rulerPt(x: Float, y: Float): Pt {
        val r = ruler
        return if (rulerLock && r != null) r.project(x, y) else Pt(x, y)
    }

    private fun rulerDown(x: Float, y: Float) {
        val r = ruler ?: return
        val h = r.nearestHandle(x, y, resources.displayMetrics.density * 28f / scale)
        rulerDrag = if (h >= 0) h else -2
        rulerLastX = x; rulerLastY = y
    }

    private fun rulerMove(e: MotionEvent) {
        val r = ruler ?: return
        val x = dx(e.x, e.y); val y = dy(e.x, e.y)
        ruler = if (rulerDrag >= 0) r.drag(rulerDrag, x, y) else r.move(x - rulerLastX, y - rulerLastY)
        rulerLastX = x; rulerLastY = y
        invalidate()
    }
    private var gridKey = ""
    private var gridPts = FloatArray(0)
    private val gridPaint = Paint().apply { style = Paint.Style.STROKE; color = (Theme.GOLD and 0x00FFFFFF) or (0x70 shl 24) }
    private val axisPaint = Paint().apply { style = Paint.Style.STROKE; color = (Theme.GOLD and 0x00FFFFFF) or (0xE0 shl 24) }
    /** Quick gestures (set from Settings). */
    var twoTapAction = GestureAction.UNDO
    var threeTapAction = GestureAction.REDO
    var longPressAction = GestureAction.PICKER
    /** Extra stroke smoothing in percent; the stronger of this and the brush's own smoothing is used. */
    var stabiliser = 0
    /** Hold still at the end of a brush or eraser stroke this long (ms) to snap it to a line / circle / ellipse / rectangle / triangle (0 = off). */
    var quickShapeMs = 650
    private val taps = TapGestures()
    private val shapeHold = Runnable { checkShapeHold() }
    private var recX = FloatArray(512)
    private var recY = FloatArray(512)
    private var recP = FloatArray(512)
    private var recN = 0
    private var recOver = false
    private var snapped: Shape? = null
    private var snapP = 1f
    private var snapEnd = Pt(0f, 0f)
    private var anchorX = 0f
    private var anchorY = 0f
    private val holdCheck = Runnable { checkHold() }
    private var holdX = 0f
    private var lastDownX = 0f
    private var lastDownY = 0f
    private var holdY = 0f
    var selShape = SelShape.RECT
    var selMode = Selection.Mode.REPLACE
    var onColorPicked: (Int) -> Unit = {}
    var onDocChanged: () -> Unit = {}
    var onMessage: (String) -> Unit = {}

    /** Hand-editing of a found subject straight on the canvas: one finger paints through this, two fingers zoom and pan as always. */
    interface SubjectPainter { fun paint(x: Float, y: Float, first: Boolean); fun lift(); fun cancel() }
    var subjectPainter: SubjectPainter? = null
    /** Red picture of the found subject, drawn over the canvas (any size; stretched to the canvas). */
    var subjectOverlay: Bitmap? = null
    var subjectRingR = 0f
    private var subjectRing: android.graphics.PointF? = null
    private val overlayPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    /** Canvas pixels that one screen dp covers at the current zoom (so a brush of a fixed size on screen gets finer when zoomed in). */
    fun docPerDp(): Float = resources.displayMetrics.density / scale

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

    /** View rotation (degrees, clockwise, about the canvas centre) and horizontal mirror. Only the view changes, never the pixels. */
    var viewRot = 0f
        private set
    var flipped = false
        private set
    var rotateGesture = true
    /** While true all touches are ignored (a long operation is changing the layer). */
    @Volatile var busy = false
    private var rotPrev = Float.NaN
    private var rotAccum = 0f
    private var rotating = false
    private val bmpPaint = Paint()
    private val floatPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Pixels lifted for moving / scaling / rotating; null when no transform is in progress. */
    var transform: TransformSession? = null
        private set
    private val framePaint = Paint().apply { style = Paint.Style.STROKE; color = Theme.GOLD }
    private val healPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0x77D4AF37 }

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
        transform?.floating?.recycle(); transform = null
        if (::doc.isInitialized) doc.release()
        if (::display.isInitialized) display.recycle()
        doc = d
        ruler = null; syncRuler()
        display = Bitmap.createBitmap(d.w, d.h, Bitmap.Config.ARGB_8888)
        dc = Canvas(display)
        refresh(null)
        fit()
    }

    fun fit() {
        if (width == 0 || height == 0) return
        val a = Math.toRadians(viewRot.toDouble())
        val c = abs(cos(a)).toFloat(); val s = abs(sin(a)).toFloat()
        val bw = doc.w * c + doc.h * s; val bh = doc.w * s + doc.h * c
        scale = min(width / bw, height / bh) * 0.94f
        panX = width / 2f          // pan = where the canvas centre is on the screen
        panY = height / 2f
        invalidate()
    }

    private fun normRot() {
        while (viewRot > 180f) viewRot -= 360f
        while (viewRot <= -180f) viewRot += 360f
    }

    private fun rotateAbout(deg: Float, fx: Float, fy: Float) {
        viewRot += deg; normRot()
        val r = Math.toRadians(deg.toDouble()); val co = cos(r).toFloat(); val si = sin(r).toFloat()
        val vx = panX - fx; val vy = panY - fy
        panX = fx + vx * co - vy * si
        panY = fy + vx * si + vy * co
        invalidate()
    }

    fun rotate90() { viewRot += 90f; normRot(); fit() }
    /** Mirror the canvas left-right on screen (the picture itself is not changed). */
    fun mirrorView() { flipped = !flipped; viewRot = -viewRot; normRot(); invalidate() }
    fun resetView() { viewRot = 0f; flipped = false; fit() }

    private fun snapRotation() {
        val q = Math.round(viewRot / 90f) * 90f
        if (abs(viewRot - q) < 4f) { viewRot = q; normRot(); invalidate() }
    }

    private fun angleOf(e: MotionEvent): Float =
        Math.toDegrees(atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble())).toFloat()

    private fun rotationGesture(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> { rotPrev = if (e.pointerCount == 2) angleOf(e) else Float.NaN; rotAccum = 0f; rotating = false }
            MotionEvent.ACTION_MOVE -> if (rotateGesture && e.pointerCount == 2 && !rotPrev.isNaN()) {
                val a = angleOf(e)
                var d = a - rotPrev
                while (d > 180f) d -= 360f
                while (d < -180f) d += 360f
                rotPrev = a
                if (!rotating) { rotAccum += d; if (abs(rotAccum) > 8f) { rotating = true; d = rotAccum } }
                if (rotating) rotateAbout(d, (e.getX(0) + e.getX(1)) / 2f, (e.getY(0) + e.getY(1)) / 2f)
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (rotating) snapRotation()
                rotPrev = Float.NaN; rotating = false; rotAccum = 0f
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); fit() }

    /** Re-composite the document (whole canvas when [dirty] is null) and redraw. */
    fun refresh(dirty: Rect?) { doc.composite(dc, dirty); invalidate() }
    fun redraw() = refresh(null)

    // ---- transform tool ----
    fun beginTransform(): Boolean {
        if (transform != null) return true
        val l = doc.activeLayer()
        val why = when {
            l.isVector -> "Rasterize the vector layer first"
            !l.visible -> "The active layer is hidden"
            l.locked -> "The active layer is locked"
            l.alphaLock -> "Turn alpha lock off to transform this layer"
            l.mask != null -> "Apply or delete the layer mask before transforming this layer"
            else -> null
        }
        if (why != null) { onMessage(why); return false }
        val t = try { TransformSession.begin(doc, l) } catch (e: OutOfMemoryError) { onMessage("Not enough memory to transform"); null }
        if (t == null) { if (doc.selection.active) onMessage("Nothing is selected"); return false }
        transform = t
        refresh(null)
        return true
    }

    /** Finish the transform: keep the result ([apply]) or put everything back. */
    fun endTransform(apply: Boolean) {
        val t = transform ?: return
        transform = null
        if (!doc.layers.contains(t.layer)) { t.floating.recycle(); refresh(null); return }
        if (apply) doc.pushGrouped(t.commit(), t.hadSelection) else t.cancel()
        refresh(null); onDocChanged()
    }

    // ---- replay of the drawing from the undo history ----
    /** True while the drawing is being replayed (the history is walked back to its oldest step and then forward, step by step). */
    @Volatile var replaying = false
        private set
    private var replayLeft = 0
    private var replayDone: (() -> Unit)? = null
    private var replayTick: Runnable? = null
    /** Steps the replay would show (what the undo history still holds). */
    fun replaySteps(): Int = doc.history.undoCount

    /** Replays the drawing in about [totalMs] milliseconds. [done] runs when it has ended (also after [stopReplay]). Returns false when it cannot start. */
    fun startReplay(totalMs: Long, done: () -> Unit): Boolean {
        if (replaying || busy) return false
        if (transform != null) endTransform(true)
        cancelStroke()
        if (doc.history.undoCount < 2) { onMessage("There are not enough steps to replay yet"); return false }
        replaying = true; busy = true; replayDone = done
        var back = 0
        while (doc.history.undo()) back++
        replayLeft = back
        refresh(null)
        val frameMs = 40L
        val k = maxOf(1, Math.ceil(back.toDouble() / maxOf(1L, totalMs / frameMs)).toInt())
        val r = object : Runnable {
            override fun run() {
                if (!replaying) return
                var c = 0
                while (c < k && replayLeft > 0 && doc.history.redo()) { c++; replayLeft-- }
                refresh(null)
                if (replayLeft <= 0 || c == 0) stopReplay() else postDelayed(this, frameMs)
            }
        }
        replayTick = r
        postDelayed(r, 400)
        return true
    }

    /** Ends the replay at once: every step still to come is redone, so the drawing is exactly as it was. */
    fun stopReplay() {
        if (!replaying) return
        replayTick?.let { removeCallbacks(it) }; replayTick = null
        while (replayLeft > 0 && doc.history.redo()) replayLeft--
        replayLeft = 0
        replaying = false; busy = false
        refresh(null); onDocChanged()
        replayDone?.invoke(); replayDone = null
    }

    fun undo() { if (transform != null) { endTransform(false); return }; cancelStroke(); if (doc.history.undo()) { refresh(null); onDocChanged() } }
    fun redo() { if (transform != null) return; cancelStroke(); if (doc.history.redo()) { refresh(null); onDocChanged() } }

    /** A copy of the flattened image (paper included) for export. */
    fun snapshot(): Bitmap = display.copy(Bitmap.Config.ARGB_8888, false)

    /** A small copy of the canvas for the time-lapse (longest side at most [maxSide]); the caller owns and recycles it. */
    fun thumb(maxSide: Int): Bitmap {
        val (tw, th) = com.topz.studio.timelapse.TimelapseMath.fit(doc.w, doc.h, maxSide)
        var b = display
        var own = false
        while (b.width / 2 >= tw && b.height / 2 >= th) {          // halve step by step so big canvases are not left jagged
            val n = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
            if (own) b.recycle()
            b = n; own = true
        }
        if (b.width == tw && b.height == th) return if (own) b else b.copy(Bitmap.Config.ARGB_8888, false)
        val out = Bitmap.createScaledBitmap(b, tw, th, true)
        if (own) b.recycle()
        return if (out === display) out.copy(Bitmap.Config.ARGB_8888, false) else out
    }

    // ---- selection commands (used by the workspace buttons) ----
    fun selectAll() { guardSelection { doc.selectionEdit { doc.selection.selectAll() } } }
    fun selectNone() { if (doc.selection.active) guardSelection { doc.selectionEdit { doc.selection.clear() } } }
    fun applySubject(a: ByteArray, aw: Int, ah: Int, mode: Selection.Mode) { guardSelection { doc.selectionEdit { doc.selection.setAlpha(a, aw, ah, mode) } } }
    fun invertSelection() { if (doc.selection.active) guardSelection { doc.selectionEdit { doc.selection.invert() } } else onMessage("Nothing is selected") }

    fun clearSelected() {
        val l = doc.activeLayer()
        when {
            !doc.selection.active -> onMessage("Nothing is selected")
            l.isVector -> onMessage("This is a vector layer: rasterize it first")
            !l.visible -> onMessage("The active layer is hidden")
            l.locked -> onMessage("The active layer is locked")
            else -> {
                val e = doc.selection.clearPixels(l)
                if (e != null) { doc.history.push(e); refresh(null); onDocChanged() }
            }
        }
    }

    private fun guardSelection(f: () -> Unit) {
        try { f(); onDocChanged() } catch (e: OutOfMemoryError) { onMessage("Not enough memory for a selection on this canvas") }
        invalidate()
    }

    // ---- drawing of the view ----
    override fun onDraw(c: Canvas) {
        c.drawColor(Theme.BACKDROP)
        c.save()
        c.translate(panX, panY)
        c.scale(scale, scale)
        c.rotate(viewRot)
        if (flipped) c.scale(-1f, 1f)
        c.translate(-doc.w / 2f, -doc.h / 2f)
        bmpPaint.isFilterBitmap = scale < 2f || viewRot % 90f != 0f
        c.drawBitmap(display, 0f, 0f, bmpPaint)
        framePaint.strokeWidth = 1f / scale
        c.drawRect(0f, 0f, doc.w.toFloat(), doc.h.toFloat(), framePaint)
        val tr = transform
        if (tr != null) {
            val m = tr.matrix()
            floatPaint.alpha = (255 * tr.layer.opacity).roundToInt().coerceIn(0, 255)
            c.save(); c.concat(m); c.drawBitmap(tr.floating, 0f, 0f, floatPaint); c.restore()
            val box = Path().apply { addRect(0f, 0f, tr.floating.width.toFloat(), tr.floating.height.toFloat(), Path.Direction.CW) }
            box.transform(m)
            ants(c, box)
        } else {
            doc.selection.mask?.let { c.drawBitmap(it, 0f, 0f, tint) }
            doc.selection.outline?.let { ants(c, it) }
        }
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
        subjectOverlay?.let { c.drawBitmap(it, null, RectF(0f, 0f, doc.w.toFloat(), doc.h.toFloat()), overlayPaint) }
        subjectRing?.let { q -> framePaint.strokeWidth = 1.5f / scale; c.drawCircle(q.x, q.y, subjectRingR, framePaint) }
        if (guides.active) drawGuides(c)
        healPts?.let { pts ->
            val path = Path(); path.moveTo(pts[0], pts[1])
            var k = 2; while (k + 1 < pts.size) { path.lineTo(pts[k], pts[k + 1]); k += 2 }
            if (pts.size == 2) path.lineTo(pts[0] + 0.01f, pts[1])
            healPaint.strokeWidth = max(1f, brush.size)
            c.drawPath(path, healPaint)
        }
        if (tool == Tool.RETOUCH && (retouchMode == Retouch.CLONE || retouchMode == Retouch.HEAL)) cloneNow?.let { q ->
            val r = 10f / scale
            framePaint.strokeWidth = 2f / scale
            c.drawCircle(q.x, q.y, r, framePaint); c.drawLine(q.x - r * 1.6f, q.y, q.x + r * 1.6f, q.y, framePaint); c.drawLine(q.x, q.y - r * 1.6f, q.x, q.y + r * 1.6f, framePaint)
        }
        c.restore()
    }

    private fun drawGuides(c: Canvas) {
        c.save()
        c.clipRect(0f, 0f, doc.w.toFloat(), doc.h.toFloat())
        val g = guides
        if (g.showLines && g.grid != com.topz.studio.guide.GridType.OFF) {
            val key = "${g.grid.key}/${g.gridSpacing}/${doc.w}x${doc.h}"
            if (key != gridKey) {
                val ls = GridLines.lines(g.grid, doc.w.toFloat(), doc.h.toFloat(), g.gridSpacing.toFloat())
                gridPts = FloatArray(ls.size * 4)
                ls.forEachIndexed { i, s -> System.arraycopy(s, 0, gridPts, i * 4, 4) }
                gridKey = key
            }
            gridPaint.strokeWidth = 1f / scale
            c.drawLines(gridPts, gridPaint)
        }
        val sym = g.symmetry(doc.w, doc.h)
        if (g.showLines && sym != null) {
            axisPaint.strokeWidth = 1.5f / scale
            axisPaint.pathEffect = DashPathEffect(floatArrayOf(8f / scale, 5f / scale), 0f)
            for (a in sym.axes(hypot(doc.w.toFloat(), doc.h.toFloat()))) c.drawLine(a[0], a[1], a[2], a[3], axisPaint)
        }
        c.restore()
        drawRuler(c)
    }

    private fun drawRuler(c: Canvas) {
        val r = ruler ?: return
        rulerPaint.strokeWidth = (if (rulerEdit) 2.5f else 1.5f) / scale
        when (r) {
            is Ruler.Line -> {
                val lx = r.b.x - r.a.x; val ly = r.b.y - r.a.y
                val len = hypot(lx, ly)
                if (len > 1e-3f) {
                    val k = hypot(doc.w.toFloat(), doc.h.toFloat()) * 3f / len
                    c.drawLine(r.a.x - lx * k, r.a.y - ly * k, r.a.x + lx * k, r.a.y + ly * k, rulerPaint)
                }
            }
            is Ruler.Circle -> c.drawCircle(r.c.x, r.c.y, r.r, rulerPaint)
            is Ruler.Ellipse -> {
                c.save(); c.translate(r.c.x, r.c.y); c.rotate(Math.toDegrees(r.rot.toDouble()).toFloat())
                c.drawOval(-r.rx, -r.ry, r.rx, r.ry, rulerPaint)
                c.restore()
            }
        }
        if (rulerEdit) {
            val hr = resources.displayMetrics.density * 9f / scale
            handleRing.strokeWidth = 2f / scale
            for (h in r.handles()) { c.drawCircle(h.x, h.y, hr, handlePaint); c.drawCircle(h.x, h.y, hr, handleRing) }
        }
    }

    private fun ants(c: Canvas, p: Path) {
        val w = 1.5f / scale
        antA.strokeWidth = w; antB.strokeWidth = w
        antA.pathEffect = DashPathEffect(floatArrayOf(6f / scale, 6f / scale), 0f)
        antB.pathEffect = DashPathEffect(floatArrayOf(6f / scale, 6f / scale), 6f / scale)
        c.drawPath(p, antA)
        c.drawPath(p, antB)
    }

    /** Screen point -> canvas coordinates (undoes pan, zoom, rotation and mirror). */
    private fun dx(sx: Float, sy: Float): Float {
        val a = -Math.toRadians(viewRot.toDouble())
        val ux = (sx - panX) / scale; val uy = (sy - panY) / scale
        val x = (ux * cos(a) - uy * sin(a)).toFloat()
        return (if (flipped) -x else x) + doc.w / 2f
    }
    private fun dy(sx: Float, sy: Float): Float {
        val a = -Math.toRadians(viewRot.toDouble())
        val ux = (sx - panX) / scale; val uy = (sy - panY) / scale
        return (ux * sin(a) + uy * cos(a)).toFloat() + doc.h / 2f
    }
    /** A direction angle on the screen (radians) -> the same direction in canvas coordinates. */
    private fun docAngle(theta: Float): Float {
        val a = -Math.toRadians(viewRot.toDouble())
        val vx = cos(theta.toDouble()); val vy = sin(theta.toDouble())
        var x = vx * cos(a) - vy * sin(a); val y = vx * sin(a) + vy * cos(a)
        if (flipped) x = -x
        return atan2(y, x).toFloat()
    }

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
        return docAngle(o - Math.PI.toFloat() / 2f)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (busy) return true
        if (stylus(e)) lastStylus = e.eventTime
        scaler.onTouchEvent(e)
        rotationGesture(e)
        feedTaps(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { gesture = false; ignoring = false; down(e) }
            MotionEvent.ACTION_POINTER_DOWN -> { if (snapped != null) { if (!gesture) constrainSnap() } else if (!gesture) cancelStroke(); gesture = true }
            MotionEvent.ACTION_MOVE -> if (!gesture && !ignoring && e.pointerCount == 1) move(e)
            MotionEvent.ACTION_UP -> { removeCallbacks(shapeHold); if (snapped != null) finishSnap() else if (!gesture && !ignoring) up(e); gesture = false }
            MotionEvent.ACTION_CANCEL -> { cancelStroke(); gesture = false }
        }
        return true
    }

    // ---- quick gestures: two / three finger tap and long-press ----
    private fun tapTool() = tool == Tool.BRUSH || tool == Tool.ERASER || tool == Tool.SMUDGE || tool == Tool.RETOUCH || tool == Tool.HAND

    private fun feedTaps(e: MotionEvent) {
        val t = e.eventTime
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                taps.cancel()
                taps.pointerDown(e.getPointerId(0), e.x, e.y, t)
                holdX = e.x; holdY = e.y; lastDownX = e.x; lastDownY = e.y
                removeCallbacks(holdCheck)
                if (longPressAction != GestureAction.NONE && tool == Tool.BRUSH && subjectPainter == null) postDelayed(holdCheck, taps.holdMs)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                taps.pointerDown(e.getPointerId(i), e.getX(i), e.getY(i), t)
                removeCallbacks(holdCheck)
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) taps.pointerMove(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                removeCallbacks(holdCheck)
                val kind = taps.pointerUp(e.getPointerId(e.actionIndex), t)
                if (kind != TapKind.NONE && !ignoring && subjectPainter == null && tapTool()) doGesture(if (kind == TapKind.TWO) twoTapAction else threeTapAction)
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(holdCheck); taps.cancel() }
        }
    }

    private fun doGesture(a: GestureAction) {
        when (a) {
            GestureAction.UNDO -> undo()
            GestureAction.REDO -> redo()
            else -> {}
        }
    }

    /** Fired by the hold timer: a still finger picks the colour under it (the dab it had started is rolled back). */
    private fun checkHold() {
        if (ignoring || gesture || busy || rulerEdit || subjectPainter != null || tool != Tool.BRUSH || longPressAction != GestureAction.PICKER) return
        if (!taps.holdDue(SystemClock.uptimeMillis())) return
        cancelStroke()
        ignoring = true
        pick(dx(holdX, holdY), dy(holdX, holdY))
    }

    private fun down(e: MotionEvent) {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && e.touchMajor > resources.displayMetrics.density * 48f * 1.6f) { ignoring = true; return }
        // palm rejection: ignore finger touches shortly after the stylus was used
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && (stylusOnly || (palmMs > 0 && e.eventTime - lastStylus < palmMs))) { ignoring = true; return }
        val x = dx(e.x, e.y); val y = dy(e.x, e.y)
        subjectPainter?.let { sp -> subjectRing = android.graphics.PointF(x, y); sp.paint(x, y, true); invalidate(); return }
        if (vbDelete) { vbDeleteAt(x, y); ignoring = true; return }
        if (rulerEdit && ruler != null && (tool == Tool.BRUSH || tool == Tool.ERASER || tool == Tool.SMUDGE)) { rulerDown(x, y); return }
        if (tool == Tool.RETOUCH && settingSource) {
            cloneSrc = android.graphics.PointF(x, y); cloneOff = null; cloneNow = android.graphics.PointF(x, y); settingSource = false
            onMessage("Clone source set: now paint where the copy should go")
            invalidate(); ignoring = true; return
        }
        if (tool == Tool.RETOUCH && (retouchMode == Retouch.HEAL || retouchMode == Retouch.SPOT)) { healDown(x, y); return }
        when (tool) {
            Tool.PICKER -> pick(x, y)
            Tool.HAND -> { hx = e.x; hy = e.y }
            Tool.FILL -> fillAt(x, y)
            Tool.SELECT -> selectDown(x, y)
            Tool.TRANSFORM -> { if (transform != null) { hx = e.x; hy = e.y } else ignoring = true }
            else -> {
                val r = ruler
                rulerLock = r != null && r.distance(x, y) <= resources.displayMetrics.density * 36f / scale
                val q = rulerPt(x, y)
                beginStroke(q.x, q.y, pr(e, e.pressure), tiltOf(e, -1), azOf(e, -1))
            }
        }
    }

    // ---- healing brush and spot heal: the marked area is healed when the finger lifts ----
    private var healPts: ArrayList<Float>? = null

    private fun healDown(x: Float, y: Float) {
        val mode = retouchMode
        val msg = checkLayer() ?: when {
            maskEditing() -> "Retouch tools work on the layer, not on its mask"
            mode == Retouch.HEAL && cloneSrc == null -> "Healing brush: tap 'Set source', then tap the spot to copy from"
            else -> null
        }
        if (msg != null) { onMessage(msg); ignoring = true; return }
        if (mode == Retouch.HEAL) {
            val src = cloneSrc!!
            val off = cloneOff ?: android.graphics.PointF(x - src.x, y - src.y).also { cloneOff = it }
            cloneNow = android.graphics.PointF(x - off.x, y - off.y)
        }
        healPts = arrayListOf(x, y)
        invalidate()
    }

    private fun healFinish() {
        val pts = healPts ?: return
        healPts = null
        invalidate()
        val l = doc.activeLayer()
        val r = max(1f, brush.size / 2f)
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var k = 0; while (k + 1 < pts.size) { minX = min(minX, pts[k]); maxX = max(maxX, pts[k]); minY = min(minY, pts[k + 1]); maxY = max(maxY, pts[k + 1]); k += 2 }
        val margin = max(8, (r * 0.6f).toInt() + 4)   // the ring of untouched pixels whose colours the healing matches
        val x0 = max(0, floor(minX - r).toInt() - margin); val y0 = max(0, floor(minY - r).toInt() - margin)
        val x1 = min(doc.w, floor(maxX + r).toInt() + 1 + margin); val y1 = min(doc.h, floor(maxY + r).toInt() + 1 + margin)
        val w = x1 - x0; val h = y1 - y0
        if (w < 4 || h < 4) return
        if (w.toLong() * h > 2_000_000L) { onMessage("The marked area is too big: heal it in smaller parts"); return }
        // the marked area as a soft mask
        val mb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val mc = Canvas(mb)
        val mp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = r * 2f }
        val feather = min(max(1.5f, r * (1f - brush.hardness.coerceIn(0f, 1f)) * 0.6f), margin / 2f)   // the soft edge must stay inside the ring
        mp.maskFilter = android.graphics.BlurMaskFilter(feather, android.graphics.BlurMaskFilter.Blur.NORMAL)
        val path = Path(); path.moveTo(pts[0] - x0, pts[1] - y0)
        k = 2; while (k + 1 < pts.size) { path.lineTo(pts[k] - x0, pts[k + 1] - y0); k += 2 }
        if (pts.size == 2) path.lineTo(pts[0] - x0 + 0.01f, pts[1] - y0)
        mc.drawPath(path, mp)
        val mpx = IntArray(w * h); mb.getPixels(mpx, 0, w, 0, 0, w, h); mb.recycle()
        val strength = brush.opacity.coerceIn(0.05f, 1f)
        val mask = FloatArray(w * h) { val v = (mpx[it] ushr 24) / 255f * strength; if (v < 0.01f) 0f else v }
        doc.selection.mask?.let { sm ->
            val sp = IntArray(w * h); sm.getPixels(sp, 0, w, x0, y0, w, h)
            for (i in 0 until w * h) mask[i] *= (sp[i] ushr 24) / 255f
        }
        var marked = false
        for (i in 0 until w * h) if (mask[i] > 0.01f) { marked = true; break }
        if (!marked) return
        val dst = IntArray(w * h); l.bmp.getPixels(dst, 0, w, x0, y0, w, h)
        val src: IntArray
        if (retouchMode == Retouch.HEAL) {
            val o = cloneOff ?: return
            val sx = x0 - o.x.roundToInt(); val sy = y0 - o.y.roundToInt()
            if (sx < 0 || sy < 0 || sx + w > doc.w || sy + h > doc.h) { onMessage("The source is outside the picture: set a new source"); return }
            src = IntArray(w * h); l.bmp.getPixels(src, 0, w, sx, sy, w, h)
        } else {
            // spot heal: look around for the place that looks most like the surroundings of the spot
            val ext = max(w, h)
            var grow = ext * 3
            if ((w + 2L * grow) * (h + 2L * grow) > 4_000_000L) grow = ext * 2
            val wx0 = max(0, x0 - grow); val wy0 = max(0, y0 - grow)
            val wx1 = min(doc.w, x1 + grow); val wy1 = min(doc.h, y1 + grow)
            val ww = wx1 - wx0; val wh = wy1 - wy0
            val win = IntArray(ww * wh); l.bmp.getPixels(win, 0, ww, wx0, wy0, ww, wh)
            val off = Heal.pickSource(win, ww, wh, mask, x0 - wx0, y0 - wy0, w, h, Heal.candidates(ext))
            if (off == null) { onMessage("No place nearby fits this spot: use the Healing brush with a source you choose"); return }
            src = IntArray(w * h)
            for (yy in 0 until h) System.arraycopy(win, (y0 - wy0 + off[1] + yy) * ww + (x0 - wx0 + off[0]), src, yy * w, w)
        }
        val out = Heal.heal(dst, src, mask, w, h) ?: run { onMessage("Nothing to heal here"); return }
        if (l.alphaLock) for (i in 0 until w * h) out[i] = (dst[i] and 0xFF000000.toInt()) or (out[i] and 0xFFFFFF)
        val entry = HealOps.commit(l, x0, y0, w, h, out)
        if (entry != null) { doc.history.push(entry); refresh(Rect(x0, y0, x1, y1)); onDocChanged() }
    }

    private fun checkLayer(): String? {
        val l = doc.activeLayer()
        return when {
            maskEditing() -> if (l.locked) "The active layer is locked" else null
            l.vec != null -> "This is a vector layer: use Edit vector, or Rasterize it to paint on it"
            l.vb != null && tool != Tool.BRUSH && tool != Tool.ERASER -> "This is a vector brush layer: only the brush and the eraser draw on it (Rasterize it to use other tools)"
            l.vb != null && doc.selection.active -> "Vector brush layers ignore selections: deselect first, or Rasterize the layer"
            !l.visible -> "The active layer is hidden"
            l.locked -> "The active layer is locked"
            else -> null
        }
    }

    private fun beginStroke(x: Float, y: Float, p: Float, t: Float, az: Float, exact: Boolean = false) {
        val real = doc.activeLayer()
        val editingMask = maskEditing()
        val l = if (editingMask) (doc.maskProxy(real) ?: real) else real
        val base = when (tool) {
            Tool.ERASER -> brush.copy(eraser = true, smudge = false)
            Tool.SMUDGE -> brush.copy(smudge = true, eraser = false)
            Tool.RETOUCH -> brush.copy(retouch = retouchMode, smudge = false, eraser = false)
            else -> if (brush.smudge || brush.eraser) brush.copy(smudge = false, eraser = false) else brush
        }
        val b = when {
            exact -> base.copy(smoothing = 0f, streamline = 0f)
            stabiliser > 0 -> base.copy(smoothing = AppSettings.smoothing(base.smoothing, stabiliser))
            else -> base
        }
        val buffer = if (b.smudge || b.retouch > 0) null else doc.buffer()
        val msg = checkLayer() ?: when {
            b.eraser && l.alphaLock && !editingMask -> "Alpha lock is on: the eraser is disabled"
            doc.selection.active && !b.smudge && b.retouch == 0 && buffer == null -> "Selections need a canvas of 16 megapixels or less"
            editingMask && b.retouch > 0 -> "Retouch tools work on the layer, not on its mask"
            b.retouch == Retouch.CLONE && cloneSrc == null -> "Clone stamp: tap 'Set source', then tap the spot to copy from"
            else -> null
        }
        if (msg != null) { onMessage(msg); ignoring = true; return }
        var cdx = 0f; var cdy = 0f
        if (b.retouch == Retouch.CLONE) {
            val src = cloneSrc!!
            val off = cloneOff ?: android.graphics.PointF(x - src.x, y - src.y).also { cloneOff = it }   // the first stroke fixes the offset; later strokes keep it
            cdx = off.x; cdy = off.y; cloneNow = android.graphics.PointF(x - off.x, y - off.y)
        }
        val symm = if (!b.smudge && (tool == Tool.BRUSH || tool == Tool.ERASER)) guides.symmetry(doc.w, doc.h) else null
        val s = StrokeRenderer(l, b, if (editingMask) 0xFFFFFFFF.toInt() else color, StrokeSurface(buffer, doc.selection), symm, cdx, cdy)
        stroke = s
        s.begin(x, y, p, t, az)
        flush(s)
        if (!exact) { recN = 0; recOver = false; snapped = null; rec(x, y, p); anchorX = lastDownX; anchorY = lastDownY; scheduleShapeHold(true) }
    }

    // ---- QuickShape: hold still at the end of a stroke to snap it to a perfect shape ----
    private fun shapeTool() = quickShapeMs > 0 && !rulerLock && (tool == Tool.BRUSH || tool == Tool.ERASER)

    private fun rec(x: Float, y: Float, p: Float) {
        if (recOver) return
        if (recN >= 20000) { recOver = true; return }
        if (recN == recX.size) { recX = recX.copyOf(recN * 2); recY = recY.copyOf(recN * 2); recP = recP.copyOf(recN * 2) }
        recX[recN] = x; recY[recN] = y; recP[recN] = p; recN++
    }

    private fun scheduleShapeHold(reset: Boolean) {
        removeCallbacks(shapeHold)
        if (shapeTool()) postDelayed(shapeHold, quickShapeMs.toLong())
    }

    private fun checkShapeHold() {
        if (stroke == null || snapped != null || gesture || ignoring || recOver || recN < 8 || !shapeTool()) return
        val minLen = resources.displayMetrics.density * 24f / max(scale, 0.01f)
        val shape = ShapeRecognizer.recognize(recX, recY, recN, minLen) ?: return
        var sum = 0f
        for (i in 0 until recN) sum += recP[i]
        snapTo(shape, sum / recN)
    }

    /** Replace the stroke being drawn by the perfect [shape]; it stays open until the finger lifts (a second finger constrains it). */
    private fun snapTo(shape: Shape, p: Float) {
        cancelStroke()
        val pts = ShapeRecognizer.outline(shape, 2f)
        beginStroke(pts[0].x, pts[0].y, p, 0f, 0f, exact = true)
        val s = stroke ?: return
        for (i in 1 until pts.size) s.move(pts[i].x, pts[i].y, p, 0f, 0f)
        flush(s)
        snapped = shape; snapP = p; snapEnd = pts.last()
    }

    private fun finishSnap() {
        val s = stroke
        snapped = null
        removeCallbacks(shapeHold)
        if (s == null) return
        stroke = null
        val entry = s.end(snapEnd.x, snapEnd.y, snapP, 0f, 0f)
        flush(s)
        if (entry != null) { doc.history.push(entry); onDocChanged() }
    }

    private fun constrainSnap() {
        val sh = snapped ?: return
        snapTo(ShapeRecognizer.constrain(sh), snapP)
    }

    /** The picture the fill / wand reads colours from, or null (after telling the user) when it is not available. */
    private fun sampleBitmap(): Bitmap? = when (fillSample) {
        FillSample.LAYER -> null
        FillSample.ALL -> display
        FillSample.REFERENCE -> doc.referenceLayer()?.bmp
    }

    private fun sampleMissing(): Boolean {
        if (fillSample == FillSample.REFERENCE && doc.referenceLayer() == null) {
            onMessage("No reference layer yet: open the layer's options and turn Reference on")
            return true
        }
        return false
    }

    private fun fillAt(x: Float, y: Float) {
        val editingMask = maskEditing()
        val l = if (editingMask) (doc.maskProxy(doc.activeLayer()) ?: doc.activeLayer()) else doc.activeLayer()
        val msg = checkLayer() ?: if (doc.w.toLong() * doc.h > FloodFill.MAX_PIXELS) "This canvas is too large for the fill tool" else null
        ignoring = true
        if (msg != null) { onMessage(msg); return }
        if (sampleMissing()) return
        val entry = FloodFill.fill(l, floor(x).toInt(), floor(y).toInt(), if (editingMask) 0xFFFFFFFF.toInt() else color, fillTolerance, doc.selection.toBooleanArray(), sampleBitmap(), fillExpand)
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
        if (sampleMissing()) return
        val reg = FloodFill.region(l, floor(x).toInt(), floor(y).toInt(), fillTolerance, null, sampleBitmap(), fillExpand)
        if (reg == null) { onMessage("Nothing to select here"); return }
        guardSelection { doc.selectionEdit { doc.selection.setRegion(reg, selMode) } }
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
        guardSelection { doc.selectionEdit { doc.selection.setPath(p, selMode) } }
    }

    private fun lassoTooSmall(p: Path): Boolean {
        val b = android.graphics.RectF(); p.computeBounds(b, true)
        return b.width() < 2f || b.height() < 2f
    }

    private fun move(e: MotionEvent) {
        subjectPainter?.let { sp ->
            for (i in 0 until e.historySize) sp.paint(dx(e.getHistoricalX(i), e.getHistoricalY(i)), dy(e.getHistoricalX(i), e.getHistoricalY(i)), false)
            val x = dx(e.x, e.y); val y = dy(e.x, e.y)
            subjectRing = android.graphics.PointF(x, y); sp.paint(x, y, false); invalidate(); return
        }
        if (rulerDrag != -9) { rulerMove(e); return }
        healPts?.let { pts ->
            for (i in 0 until e.historySize) { pts.add(dx(e.getHistoricalX(i), e.getHistoricalY(i))); pts.add(dy(e.getHistoricalX(i), e.getHistoricalY(i))) }
            val x = dx(e.x, e.y); val y = dy(e.x, e.y); pts.add(x); pts.add(y)
            cloneOff?.let { o -> if (retouchMode == Retouch.HEAL) cloneNow = android.graphics.PointF(x - o.x, y - o.y) }
            invalidate(); return
        }
        when (tool) {
            Tool.PICKER -> pick(dx(e.x, e.y), dy(e.x, e.y))
            Tool.HAND -> { panX += e.x - hx; panY += e.y - hy; hx = e.x; hy = e.y; invalidate() }
            Tool.FILL -> {}
            Tool.TRANSFORM -> {
                val t = transform ?: return
                t.tx += dx(e.x, e.y) - dx(hx, hy); t.ty += dy(e.x, e.y) - dy(hx, hy)
                hx = e.x; hy = e.y
                invalidate()
            }
            Tool.SELECT -> {
                if (!selDragging) return
                selX1 = dx(e.x, e.y); selY1 = dy(e.x, e.y)
                lasso?.lineTo(selX1, selY1)
                invalidate()
            }
            else -> {
                val s = stroke ?: return
                if (snapped != null) return
                for (i in 0 until e.historySize) {
                    val hq = rulerPt(dx(e.getHistoricalX(i), e.getHistoricalY(i)), dy(e.getHistoricalX(i), e.getHistoricalY(i))); val hp = pr(e, e.getHistoricalPressure(i))
                    s.move(hq.x, hq.y, hp, tiltOf(e, i), azOf(e, i)); rec(hq.x, hq.y, hp)
                }
                val cq = rulerPt(dx(e.x, e.y), dy(e.x, e.y)); val cp = pr(e, e.pressure)
                s.move(cq.x, cq.y, cp, tiltOf(e, -1), azOf(e, -1)); rec(cq.x, cq.y, cp)
                flush(s)
                cloneOff?.let { o -> if (tool == Tool.RETOUCH && retouchMode == Retouch.CLONE) { cloneNow = android.graphics.PointF(cq.x - o.x, cq.y - o.y); invalidate() } }
                // restart the hold timer only when the pen really moved (a resting pen jitters a little)
                val slop = resources.displayMetrics.density * 4f
                if (kotlin.math.hypot(e.x - anchorX, e.y - anchorY) > slop) { anchorX = e.x; anchorY = e.y; scheduleShapeHold(false) }
            }
        }
    }

    private fun up(e: MotionEvent) {
        subjectPainter?.let { it.lift(); subjectRing = null; invalidate(); return }
        if (healPts != null) { healFinish(); return }
        if (rulerDrag != -9) { rulerDrag = -9; return }
        if (tool == Tool.TRANSFORM) return
        if (tool == Tool.SELECT) { selectUp(dx(e.x, e.y), dy(e.x, e.y)); return }
        val s = stroke ?: return
        val eq = rulerPt(dx(e.x, e.y), dy(e.x, e.y))
        val entry = s.end(eq.x, eq.y, pr(e, e.pressure), tiltOf(e, -1), azOf(e, -1))
        flush(s)
        stroke = null
        if (entry != null) { doc.history.push(entry); onDocChanged() }
    }

    /** Abort the stroke (or selection drag) in progress and restore the pixels it touched. */
    /** Vector brush layer: while on, a tap on a stroke deletes that stroke (one undo step). */
    var vbDelete = false

    private fun vbDeleteAt(x: Float, y: Float) {
        val l = doc.activeLayer(); val vb = l.vb
        if (vb == null) { vbDelete = false; return }
        if (l.locked || !l.visible) { onMessage(if (l.locked) "The active layer is locked" else "The active layer is hidden"); return }
        val tol = resources.displayMetrics.density * 14f / max(scale, 0.01f)
        val i = VBMath.hit(vb.strokes, x, y, tol)
        if (i < 0) { onMessage("No stroke here"); return }
        val after = ArrayList(vb.strokes); after.removeAt(i)
        doc.vbEdit(l, after)
        redraw(); onDocChanged()
    }

    private fun cancelStroke() {
        if (subjectPainter != null) { subjectPainter?.cancel(); subjectRing = null; invalidate() }
        if (healPts != null) { healPts = null; invalidate() }
        snapped = null
        rulerDrag = -9
        removeCallbacks(shapeHold)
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
