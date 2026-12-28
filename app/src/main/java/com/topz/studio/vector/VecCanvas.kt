package com.topz.studio.vector

import com.topz.studio.workspace.Theme
import com.topz.studio.vecedit.CAnchor
import com.topz.studio.vecedit.ColorOps
import com.topz.studio.vecedit.SelectOps
import com.topz.studio.vecedit.CurvaturePen
import com.topz.studio.vecedit.Connector
import com.topz.studio.vecedit.Dimension
import com.topz.studio.vecedit.FaceSampler
import com.topz.studio.vecedit.Layout
import com.topz.studio.vecedit.SmartGuides
import com.topz.studio.vecedit.Box as VRect
import com.topz.studio.vecedit.WidthProfile
import android.content.Context
import android.graphics.*
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.*

enum class Tool(val label: String, val icon: String) {
    // icon format: parts split by '|' ; plain = outline stroke, '~' = soft accent fill, '@' = solid node marker
    PICK("Pick", "~M5.5 3.5l13 7.5-5.8 1.6L9.8 19z|M5.5 3.5l13 7.5-5.8 1.6L9.8 19z"),
    PAN("Pan", "M8 13V6.5a1.5 1.5 0 0 1 3 0V12 M11 11.5V4.5a1.5 1.5 0 0 1 3 0V12 M14 12V6a1.5 1.5 0 0 1 3 0v8 M17 10.5a1.5 1.5 0 0 1 3 0v4c0 4-2.5 6.5-6.5 6.5-3 0-4.5-1.5-6-3.5L4.5 14a1.5 1.5 0 0 1 2.4-1.8L8 13.5"),
    NODE("Shape / Node", "M4 18C5 9 12 5 20 6|@M2.5 16.5h3v3h-3z|@M18.5 4.5h3v3h-3z|@M7.9 6.75h3v3h-3z"),
    WIDTH("Width", "~M2.5 12C7 6 16 6 21.5 12C16 18 7 18 2.5 12z|M2.5 12C7 6 16 6 21.5 12C16 18 7 18 2.5 12z|M9 12h6|@M2 10.8h2.4v2.4H2z|@M19.6 10.8h2.4v2.4h-2.4z"),
    ENVELOPE("Envelope", "~M4 6C9 9 15 9 20 6V18C15 15 9 15 4 18z|M4 6C9 9 15 9 20 6V18C15 15 9 15 4 18z|@M2.5 4.5h3v3h-3z|@M18.5 4.5h3v3h-3z|@M18.5 16.5h3v3h-3z|@M2.5 16.5h3v3h-3z"),
    CROP("Crop", "M7 3v14h14|M3 7h14v14"),
    KNIFE("Knife", "~M3 21l2-7 8-8 5 5-8 8z|M3 21l2-7 8-8 5 5-8 8z|M13 6l5 5"),
    VSD("Delete segment", "M3 17C4 11 7 8.5 10.5 8|M13.5 8.5C17 9 20 12 21 17|M10.5 11.5l3 3 M13.5 11.5l-3 3|@M2 15.5h3v3H2z|@M19.5 15.5h3v3h-3z"),
    BUILDER("Shape Builder", "M9 5a6 6 0 1 0 0 12a6 6 0 1 0 0-12|M15 7a6 6 0 1 0 0 12a6 6 0 1 0 0-12|~M12 8.5c-1.6 1.6-1.6 5.4 0 7c1.6-1.6 1.6-5.4 0-7z"),
    FREEHAND("Freehand", "M3 16C6 6 9 6 11 12S16 18 21 8"),
    PEN("Pen", "~M12 3l6 8-6 10-6-10z|M12 3l6 8-6 10-6-10z|M12 11.5V16|@M11 9.5a1 1 0 1 0 2 0a1 1 0 1 0-2 0z"),
    BEZIER("Bezier", "M4 18C4 8 20 16 20 6|M4 18V11 M20 6v7|@M2.5 16.5h3v3h-3z|@M18.5 4.5h3v3h-3z"),
    CURVATURE("Curvature", "M3 17C7 5 17 5 21 17|@M1.8 15.8h2.4v2.4H1.8z|@M19.8 15.8h2.4v2.4h-2.4z|@M10.8 6.3h2.4v2.4h-2.4z"),
    POLYLINE("Polyline", "M3.5 18L9 9l5 6 6.5-9.5|@M2 16.5h3v3H2z|@M7.5 7.5h3v3h-3z|@M12.5 13.5h3v3h-3z|@M19 4h3v3h-3z"),
    BSPLINE("B-Spline", "M3 17C7 4 11 4 12 12S17 20 21 7|@M2 15.5h3v3H2z|@M19.5 5.5h3v3h-3z"),
    SMART("Smart draw", "M3 18c3-7 6-7 8-3s5 2 8-5|M18 2.5v4 M16 4.5h4"),
    RECT("Rectangle", "~M4 6h16v12H4z|M4 6h16v12H4z"),
    RECT3("3-pt Rect", "~M4 15L9 5l11 4-5 10z|M4 15L9 5l11 4-5 10z|@M2.5 13.5h3v3h-3z|@M7.5 3.5h3v3h-3z|@M13.5 17.5h3v3h-3z"),
    DIMENSION("Dimension", "M3 17h18|M3 13v8 M21 13v8|M7 10h10|M9.5 8l-2.5 2 2.5 2 M14.5 8l2.5 2-2.5 2"),
    ELLIPSE("Ellipse", "~M3 12a9 6 0 1 0 18 0a9 6 0 1 0-18 0|M3 12a9 6 0 1 0 18 0a9 6 0 1 0-18 0"),
    ELLIPSE3("3-pt Ellipse", "~M5 17a9 5-35 1 0 14-10a9 5-35 1 0-14 10z|M5 17a9 5-35 1 0 14-10a9 5-35 1 0-14 10z|@M3.5 15.5h3v3h-3z|@M17.5 5.5h3v3h-3z"),
    POLYGON("Polygon", "~M12 3l8 4.5v9L12 21l-8-4.5v-9z|M12 3l8 4.5v9L12 21l-8-4.5v-9z"),
    STAR("Star", "~M12 3l2.7 5.8 6.3.8-4.6 4.4 1.2 6.3L12 17.2 6.4 20.3l1.2-6.3L3 9.6l6.3-.8z|M12 3l2.7 5.8 6.3.8-4.6 4.4 1.2 6.3L12 17.2 6.4 20.3l1.2-6.3L3 9.6l6.3-.8z"),
    SPIRAL("Spiral", "M12 12a1 1 0 0 1 2 0a2.5 2.5 0 0 1-5 0a4 4 0 0 1 8 0a5.5 5.5 0 0 1-11 0a7 7 0 0 1 14 0"),
    BASIC("Basic shapes", "~M12 20C5 15 3 11.5 3 8.5A4.5 4.5 0 0 1 12 6.5 4.5 4.5 0 0 1 21 8.5C21 11.5 19 15 12 20z|M12 20C5 15 3 11.5 3 8.5A4.5 4.5 0 0 1 12 6.5 4.5 4.5 0 0 1 21 8.5C21 11.5 19 15 12 20z"),
    TEXT("Text", "M5 7V5h14v2 M12 5v14 M9 19h6"),
    EYE("Eyedropper", "M15 4l5 5-2.5 2.5-5-5z|M12 7.5L4.5 15v4.5H9l7.5-7.5|~M4.5 15L9 19.5H4.5z"),
    FILL("Interactive fill", "~M7 11l5-6 7 7-6 6z|M7 11l5-6 7 7-6 6z|M19 15c1.2 1.8 2 3 2 4a2 2 0 0 1-4 0c0-1 .8-2.2 2-4"),
    LASSO("Lasso fill", "~M6 10C6 5 14 4 18 8S19 17 12 18 5 14 6 10z|M6 10C6 5 14 4 18 8S19 17 12 18 5 14 6 10z|M9 18c-1 2-3 2-3 4"),
    MESH("Mesh fill", "~M4 4h16v16H4z|M4 4h16v16H4z|M4 12c4-2 8 2 16 0 M12 4c-2 4 2 8 0 16|@M10.5 10.5h3v3h-3z"),
    TRANS("Transparency", "~M12 3C12 3 5 11 5 15a7 7 0 0 0 14 0C19 11 12 3 12 3z|M12 3C12 3 5 11 5 15a7 7 0 0 0 14 0C19 11 12 3 12 3z|M12 19a4 4 0 0 1-4-4")
}

/** One piece of the live trace preview: filled (strokeW = 0) or stroked outline. */
class PrevItem(val path: Path, val color: Int, val strokeW: Float)

class VecCanvas(ctx: Context) : View(ctx) {
    companion object {
        const val M_NONE = 0; const val M_PAN = 1; const val M_MOVE = 2; const val M_SCALE = 3; const val M_ROT = 4
        const val M_MARQ = 5; const val M_NODE = 6; const val M_HIN = 7; const val M_HOUT = 8; const val M_SHAPE = 9
        const val M_SHAPE3 = 10; const val M_PEN = 11; const val M_FH = 12; const val M_ENV = 13; const val M_MESHV = 14; const val M_MESHH = 15; const val M_GUIDE = 16; const val M_LASSO = 17; const val M_BEND = 18
        const val M_CURVE = 19; const val M_WIDTH = 20; const val M_BUILD = 21
        var clip: List<VObj> = emptyList(); var pasteCount = 0
    }

    var pages = mutableListOf(Doc()); var pageIdx = 0
    var doc: Doc                                   // the page being edited
        get() = pages[pageIdx]
        set(value) { pages[pageIdx] = value }
    var scale = 3.78f; var panX = 30f; var panY = 30f
    var tool = Tool.PICK
        set(v) { finishPen(); p3 = 0; field = v; meshV = -1; if (v == Tool.ENVELOPE) envInit() else envQ = null; if (v != Tool.NODE) selNode = -1; invalidate(); status(); onChange() }
    val sel = mutableListOf<VObj>()
    var selNode = -1
        set(v) { field = v; if (v < 0) selContour = -1 }
    /** Node tool: -1 = the outline of the path, k >= 0 = hole / extra contour k of a compound path. */
    private var selContour = -1
    /** Node tool: a tap on the selected path's line inserts a node exactly there. */
    var nodeAddMode = false
        set(v) { field = v; status(if (v) "Add node: tap the line" else ""); invalidate() }
    var activeLayer = 0
    var snapGrid = true; var snapGuides = true; var snapObjs = false; var showGrid = true
    var lockRatio = true
    // customisable settings (see the Settings dialog)
    var bgColor = Theme.CANVAS_BG; var gridColor = Color.BLACK; var gridAlpha = 15
    var guideColor = 0xFF00BCD4.toInt(); var selColor = Theme.METAL
    var snapRadius = 10f; var snapNodes = true; var snapCenters = false; var snapEdges = false
    var freehandEps = 2f; var undoLimit = 60
    var handleScale = 1f   // size of touch handles / hit areas
    var showRulers = true; var tapGestures = true; var rulersSuppressed = false   // rulers are hidden in the full-canvas layout
    var onTouching: (Boolean) -> Unit = {}
    var lassoMode = 2   // 0 = inside shapes only, 1 = gaps outside shapes only, 2 = anywhere
    var pressureStroke = true   // stylus pressure gives the Freehand tool a variable width
    private var guideAxis = 0; private var guideIdx = -1; private var guideVal = 0f      // axis 0 = vertical guide (x), 1 = horizontal (y)
    private var maxPtr = 0; private var tapT = 0L; private var tapX = 0f; private var tapY = 0f; private var tapMoved = false; private var gestureScaled = false
    private val rulerPx: Float get() = if (showRulers && !rulersSuppressed) 22f * resources.displayMetrics.density else 0f
    var meshRows = 3; var meshCols = 3; private var meshV = -1
    private var meshHdir = -1
    var polySides = 6; var starPts = 5; var basicIdx = 0
    val style = VObj().also { it.strokeW = 0.3f }
    var onChange: () -> Unit = {}
    var onStatus: (String) -> Unit = {}
    var onText: (VObj, Boolean) -> Unit = { _, _ -> }

    private val uStack = ArrayDeque<List<VObj>>(); private val rStack = ArrayDeque<List<VObj>>()
    private var mode = M_NONE
    private var lx = 0f; private var ly = 0f
    private var sx0 = 0f; private var sy0 = 0f; private var cx = 0f; private var cy = 0f
    private var ox0 = 0f; private var oy0 = 0f; private var pdx = 0f; private var pdy = 0f
    private var moved = false; private var gCk = false; private var multi = false; private var skipDown = false
    private var rawDx = 0f; private var rawDy = 0f; private var sb = RectF()
    private var anchorX = 0f; private var anchorY = 0f; private var corner = 0
    private var rotCx = 0f; private var rotCy = 0f
    private var pen: VObj? = null
    private val fh = ArrayList<PointF>()
    private var tracePrev: List<PrevItem> = emptyList(); private var traceCover: Path? = null
    private val tracePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fhP = ArrayList<Float>(); private var curPressure = 1f; private var curStylus = false
    private var envQ: FloatArray? = null; private var envB0 = RectF(); private var envOrig: List<VObj> = emptyList()
    private var envSel: List<VObj> = emptyList(); private var envCorner = -1
    // ---- v0.20.0: Curvature pen, Width tool, Shape Builder ----
    private val curve = ArrayList<CAnchor>(); private var curveSel = -1; private var curveNew = false
    private var lastToggle = -1; private var lastToggleT = 0L
    private var wIdx = -1; private var wNew = false
    /** Smart guides: while dragging, snap to the edges / centres of other objects and the page and show the guide lines. */
    var smartGuides = true
    private var smartLines: List<SmartGuides.Line> = emptyList()
    var dimOffset = 6f
    private val smartP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF2D95.toInt(); style = Paint.Style.STROKE; strokeWidth = 2f }
    /** Shape Builder: false = merge the dragged regions into one shape, true = erase them from the selected shapes. */
    var builderErase = false
    private var p3 = 0; private var b1x = 0f; private var b1y = 0f; private var b2x = 0f; private var b2y = 0f

    // ---------- paints ----------
    private val pagePaint = Paint().apply { color = Color.WHITE }
    private val shadowPaint = Paint().apply { color = 0x66000000 }
    private val gridPaint = Paint().apply { color = 0x26000000; style = Paint.Style.STROKE; strokeWidth = 0f }
    private val guidePaint = Paint().apply { color = 0xFF00BCD4.toInt(); style = Paint.Style.STROKE; strokeWidth = 0f }
    private val pv = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF00E5FF.toInt(); style = Paint.Style.STROKE }
    private val selP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE5B94C.toInt(); style = Paint.Style.STROKE; strokeWidth = 2f; pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f) }
    private val hFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val meshP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringW = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3f }
    private val hGold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE5B94C.toInt() }
    private val hStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE5B94C.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f }

    // ---------- coordinate helpers ----------
    private fun docX(x: Float) = (x - panX) / scale
    private fun docY(y: Float) = (y - panY) / scale
    private fun scrX(x: Float) = x * scale + panX
    private fun scrY(y: Float) = y * scale + panY

    fun fit() {
        if (width == 0) return
        val rh = rulerPx
        scale = min((width - rh) / doc.w, (height - rh) / doc.h) * 0.88f
        panX = rh + ((width - rh) - doc.w * scale) / 2; panY = rh + ((height - rh) - doc.h * scale) / 2; invalidate(); status()
    }

    private fun zoomRect(r: RectF) {
        if (width == 0) return
        val rh = rulerPx; val w = max(r.width(), 1f); val h = max(r.height(), 1f)
        scale = min((width - rh) / w, (height - rh) / h).coerceIn(0.3f, 400f)
        panX = rh + ((width - rh) - r.width() * scale) / 2 - r.left * scale; panY = rh + ((height - rh) - r.height() * scale) / 2 - r.top * scale
        invalidate(); status()
    }
    fun zoomPage() = fit()
    fun zoomSel() { val b = selBounds() ?: return; val m = max(b.width(), b.height()) * 0.12f; zoomRect(RectF(b.left - m, b.top - m, b.right + m, b.bottom + m)) }
    fun zoomBy(f: Float) {
        val cxs = width / 2f; val cys = height / 2f; val ns = (scale * f).coerceIn(0.3f, 400f); val k = ns / scale
        panX = cxs - (cxs - panX) * k; panY = cys - (cys - panY) * k; scale = ns; invalidate(); status()
    }
    fun zoom100() {
        val cxd = docX(width / 2f); val cyd = docY(height / 2f); scale = 3.7795f
        panX = width / 2f - cxd * scale; panY = height / 2f - cyd * scale; invalidate(); status()
    }

    fun status(extra: String = "") {
        onStatus(extra + "  ${tool.label}  ${(scale / 3.7795f * 100).roundToInt()}%  ${doc.unit}" + (if (pages.size > 1) "  p${pageIdx + 1}/${pages.size}" else ""))
    }

    fun applyTheme() {
        gridPaint.color = ((gridAlpha.coerceIn(0, 100) * 255 / 100) shl 24) or (gridColor and 0xFFFFFF)
        guidePaint.color = guideColor; selP.color = selColor; hGold.color = selColor; hStroke.color = selColor
        invalidate()
    }

    fun changed() { invalidate(); onChange() }

    // ---------- history ----------
    fun checkpoint() { uStack.addLast(doc.objs.map { it.copy() }); while (uStack.size > undoLimit) uStack.removeFirst(); rStack.clear() }
    private fun ensureCk() { if (!gCk) { checkpoint(); gCk = true } }
    fun undo() { if (uStack.isEmpty()) return; rStack.addLast(doc.objs.map { it.copy() }); doc.objs = uStack.removeLast().toMutableList(); if (!isolating) doc.objs.forEach { it.dim = false }; sel.clear(); selNode = -1; envQ = null; changed() }
    fun redo() { if (rStack.isEmpty()) return; uStack.addLast(doc.objs.map { it.copy() }); doc.objs = rStack.removeLast().toMutableList(); if (!isolating) doc.objs.forEach { it.dim = false }; sel.clear(); selNode = -1; envQ = null; changed() }
    fun newDoc(d: Doc) { finishPen(); pages = mutableListOf(d); pageIdx = 0; afterPageChange() }
    fun loadProject(list: List<Doc>, cur: Int) { finishPen(); pages = list.toMutableList(); pageIdx = cur.coerceIn(0, pages.lastIndex); afterPageChange() }
    fun projectJson() = Project.toJson(pages, pageIdx)
    private fun afterPageChange() { finishPen(); exitIsolation(false); sel.clear(); selNode = -1; uStack.clear(); rStack.clear(); activeLayer = 0; fit(); changed() }

    // ---------- pages (undo history is per visit: it is cleared when you switch page) ----------
    fun setPage(i: Int) { finishPen(); if (i !in pages.indices || i == pageIdx) return; pageIdx = i; afterPageChange() }
    fun addPage() {
        finishPen(); val d = Doc(); d.w = doc.w; d.h = doc.h; d.unit = doc.unit; d.grid = doc.grid
        pages.add(pageIdx + 1, d); pageIdx += 1; afterPageChange()
    }
    fun duplicatePage() {
        finishPen(); val s = doc; val d = Doc(); d.w = s.w; d.h = s.h; d.unit = s.unit; d.grid = s.grid
        d.layers.clear(); s.layers.forEach { d.layers.add(Layer(it.name, it.visible, it.locked, it.opacity)) }
        d.objs = s.objs.map { it.copy() }.toMutableList(); d.hg.addAll(s.hg); d.vg.addAll(s.vg)
        pages.add(pageIdx + 1, d); pageIdx += 1; afterPageChange()
    }
    fun deletePage(): Boolean { finishPen(); if (pages.size <= 1) return false; pages.removeAt(pageIdx); pageIdx = min(pageIdx, pages.lastIndex); afterPageChange(); return true }
    fun movePage(dir: Int) { val j = pageIdx + dir; if (j !in pages.indices) return; java.util.Collections.swap(pages, pageIdx, j); pageIdx = j; changed() }

    // ---------- object creation ----------
    fun copyStyle(s: VObj, d: VObj) {
        d.fill = s.fill; d.fill2 = s.fill2; d.gradAngle = s.gradAngle; d.stroke = s.stroke; d.strokeW = s.strokeW
        d.cap = s.cap; d.join = s.join; d.dash = s.dash; d.arrow = s.arrow; d.alpha = s.alpha; d.shadow = s.shadow
        d.gradType = s.gradType; d.fillMid = s.fillMid
        d.ap = s.ap.map { it.copy() }.toMutableList()
    }
    private fun newObj() = VObj().also { copyStyle(style, it); it.layer = activeLayer.coerceIn(0, doc.layers.lastIndex) }
    private fun commitNew(o: VObj) { checkpoint(); doc.objs.add(o); sel.clear(); sel.add(o); selNode = -1; changed() }
    fun commitText(o: VObj, isNew: Boolean) { if (isNew) { if (o.text.isNotBlank()) commitNew(o) } else changed() }

    // ---------- snapping ----------
    fun snapPt(x: Float, y: Float): PointF {
        val tol = snapRadius / scale
        if (snapObjs) {
            var best: PointF? = null; var bd = tol
            fun consider(px: Float, py: Float) { val d = hypot(px - x, py - y); if (d < bd) { bd = d; best = PointF(px, py) } }
            for (o in doc.objs) {
                if (o in sel || !o.visible) continue
                if (snapNodes && o.kind == Kind.PATH) for (n in o.nodes) consider(n.x, n.y)
                if (snapCenters || snapEdges) {
                    val bb = o.bounds()
                    if (snapCenters) consider(bb.centerX(), bb.centerY())
                    if (snapEdges) {
                        consider(bb.left, bb.top); consider(bb.right, bb.top); consider(bb.right, bb.bottom); consider(bb.left, bb.bottom)
                        consider(bb.centerX(), bb.top); consider(bb.centerX(), bb.bottom); consider(bb.left, bb.centerY()); consider(bb.right, bb.centerY())
                    }
                }
            }
            val hit = best; if (hit != null) return hit
        }
        var px = x; var py = y; var gx = false; var gy = false
        if (snapGuides) {
            doc.vg.forEach { if (abs(it - x) < tol) { px = it; gx = true } }
            doc.hg.forEach { if (abs(it - y) < tol) { py = it; gy = true } }
        }
        if (snapGrid && doc.grid > 0f) {
            if (!gx) px = (x / doc.grid).roundToInt() * doc.grid
            if (!gy) py = (y / doc.grid).roundToInt() * doc.grid
        }
        return PointF(px, py)
    }

    // ---------- hit testing ----------
    private fun hit(o: VObj, x: Float, y: Float, tol: Float): Boolean {
        val b = RectF(o.bounds()); b.inset(-tol, -tol); if (!b.contains(x, y)) return false
        if (o.kind != Kind.PATH) return true
        val pts = Geo.flatten(o.path(), 0.5f)
        if (o.fill != null && Geo.inPoly(pts, x, y)) return true
        val t = tol + o.strokeW / 2
        for (i in 0 until pts.size - 1) if (Geo.segDist(x, y, pts[i], pts[i + 1]) <= t) return true
        return false
    }
    private fun pickable(o: VObj): Boolean { val l = doc.layers.getOrNull(o.layer) ?: return false; return l.visible && !l.locked && o.visible && !o.locked && !o.dim }
    fun topHit(x: Float, y: Float): VObj? { for (i in doc.objs.indices.reversed()) { val o = doc.objs[i]; if (pickable(o) && hit(o, x, y, 8f / scale)) return o }; return null }
    fun selBounds(): RectF? { if (sel.isEmpty()) return null; val r = RectF(sel[0].bounds()); for (i in 1 until sel.size) r.union(sel[i].bounds()); return r }
    private fun nodeObj() = sel.firstOrNull { it.kind == Kind.PATH }

    /** The contour the node tool is working on, as a path facade sharing the node list (edits reach the real contour). */
    private fun contourOf(o: VObj): VObj {
        val h = o.holes.getOrNull(selContour) ?: return o
        return VObj(Kind.PATH).also { it.nodes = h.nodes; it.closed = h.closed }
    }
    private fun allContours(o: VObj): List<Triple<Int, MutableList<Node>, Boolean>> =
        listOf(Triple(-1, o.nodes, o.closed)) + o.holes.mapIndexed { i, h -> Triple(i, h.nodes, h.closed) }

    // ---------- drawing ----------
    override fun onDraw(c: Canvas) {
        c.drawColor(bgColor)
        c.save(); c.translate(panX, panY); c.scale(scale, scale)
        c.drawRect(1.5f, 1.5f, doc.w + 1.5f, doc.h + 1.5f, shadowPaint)
        c.drawRect(0f, 0f, doc.w, doc.h, pagePaint)
        if (showGrid && doc.grid * scale >= 6f) {
            var x = 0f; while (x <= doc.w + 0.001f) { c.drawLine(x, 0f, x, doc.h, gridPaint); x += doc.grid }
            var y = 0f; while (y <= doc.h + 0.001f) { c.drawLine(0f, y, doc.w, y, gridPaint); y += doc.grid }
        }
        Render.drawAll(c, doc, isolating)
        traceCover?.let { tracePaint.style = Paint.Style.FILL; tracePaint.color = Color.WHITE; tracePaint.alpha = 255; c.drawPath(it, tracePaint) }
        for (pi in tracePrev) {
            if (pi.strokeW > 0f) { tracePaint.style = Paint.Style.STROKE; tracePaint.strokeWidth = pi.strokeW; tracePaint.strokeCap = Paint.Cap.ROUND; tracePaint.strokeJoin = Paint.Join.ROUND }
            else tracePaint.style = Paint.Style.FILL
            tracePaint.color = pi.color; tracePaint.alpha = 200; c.drawPath(pi.path, tracePaint)
        }
        doc.vg.forEach { c.drawLine(it, -5000f, it, 5000f, guidePaint) }
        doc.hg.forEach { c.drawLine(-5000f, it, 5000f, it, guidePaint) }
        pv.strokeWidth = 1.5f / scale; pv.pathEffect = DashPathEffect(floatArrayOf(6f / scale, 4f / scale), 0f)
        pen?.let { Render.drawObj(c, it, 1f) }
        preview()?.let { c.drawPath(it, pv) }
        c.restore()
        overlays(c)
        drawRulers(c)
    }

    private val rulerBg = Paint().apply { color = Theme.RULER_BG }
    private val rulerCorner = Paint().apply { color = Theme.RULER_CORNER }
    private val rulerInk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.RULER_INK; strokeWidth = 1f; textSize = 9f * resources.displayMetrics.density }
    private val guidePrev = Paint().apply { color = 0xFFFFC107.toInt(); strokeWidth = 2f }

    private fun niceStep(minUnits: Float): Float {
        var s = 0.001f
        while (s < 1e8f) { for (f in floatArrayOf(1f, 2f, 5f)) if (s * f >= minUnits) return s * f; s *= 10f }
        return s
    }

    private fun drawRulers(c: Canvas) {
        if (mode == M_GUIDE) {
            if (guideAxis == 1) { val sy = scrY(guideVal); c.drawLine(0f, sy, width.toFloat(), sy, guidePrev) }
            else { val sx = scrX(guideVal); c.drawLine(sx, 0f, sx, height.toFloat(), guidePrev) }
        }
        val rh = rulerPx; if (rh <= 0f) return
        val uMm = doc.uf(); val ppu = scale * uMm; val step = niceStep(70f / ppu); val minor = step / 5f
        val inc = if (minor * ppu >= 6f) minor else step
        val dec = if (step >= 1f) 0 else ceil(-log10(step.toDouble())).toInt().coerceIn(0, 3)
        val fmt = "%.${dec}f"
        c.drawRect(0f, 0f, width.toFloat(), rh, rulerBg); c.drawRect(0f, 0f, rh, height.toFloat(), rulerBg)
        var v = floor(docX(rh) / uMm / inc) * inc; var n = 0
        while (n < 4000) {
            val sx = scrX(v * uMm); if (sx > width) break
            if (sx >= rh) {
                val major = abs(v / step - Math.round(v / step)) < 0.01f
                c.drawLine(sx, if (major) rh * 0.4f else rh * 0.75f, sx, rh, rulerInk)
                if (major) c.drawText(String.format(java.util.Locale.US, fmt, v), sx + 3f, rh * 0.62f, rulerInk)
            }
            v += inc; n++
        }
        v = floor(docY(rh) / uMm / inc) * inc; n = 0
        while (n < 4000) {
            val sy = scrY(v * uMm); if (sy > height) break
            if (sy >= rh) {
                val major = abs(v / step - Math.round(v / step)) < 0.01f
                c.drawLine(if (major) rh * 0.4f else rh * 0.75f, sy, rh, sy, rulerInk)
                if (major) { c.save(); c.translate(rh * 0.62f, sy - 3f); c.rotate(-90f); c.drawText(String.format(java.util.Locale.US, fmt, v), 0f, 0f, rulerInk); c.restore() }
            }
            v += inc; n++
        }
        c.drawRect(0f, 0f, rh, rh, rulerCorner)
    }


    private fun preview(): Path? = when {
        p3 == 1 -> build3(cx, cy)?.path()
        mode == M_LASSO && fh.size > 1 -> Path().apply { moveTo(fh[0].x, fh[0].y); for (i in 1 until fh.size) lineTo(fh[i].x, fh[i].y); close() }
        (mode == M_FH || mode == M_BUILD) && fh.size > 1 -> Path().apply { moveTo(fh[0].x, fh[0].y); for (i in 1 until fh.size) lineTo(fh[i].x, fh[i].y) }
        mode == M_SHAPE && (tool == Tool.CROP || tool == Tool.TEXT) -> Path().apply { addRect(min(sx0, cx), min(sy0, cy), max(sx0, cx), max(sy0, cy), Path.Direction.CW) }
        mode == M_SHAPE && (tool == Tool.FILL || tool == Tool.TRANS || tool == Tool.KNIFE || tool == Tool.DIMENSION || tool == Tool.RECT3 || tool == Tool.ELLIPSE3) -> Path().apply { moveTo(sx0, sy0); lineTo(cx, cy) }
        mode == M_SHAPE -> buildShape()?.path()
        else -> null
    }

    private fun cornersScr(b: RectF) = floatArrayOf(scrX(b.left), scrY(b.top), scrX(b.right), scrY(b.top), scrX(b.right), scrY(b.bottom), scrX(b.left), scrY(b.bottom))

    private fun overlays(c: Canvas) {
        selBounds()?.let { b ->
            val k = cornersScr(b)
            c.drawRect(k[0], k[1], k[4], k[5], selP)
            if (tool == Tool.PICK) {
                for (i in 0 until 4) { c.drawRect(k[i * 2] - 9 * handleScale, k[i * 2 + 1] - 9 * handleScale, k[i * 2] + 9 * handleScale, k[i * 2 + 1] + 9 * handleScale, hFill); c.drawRect(k[i * 2] - 9 * handleScale, k[i * 2 + 1] - 9 * handleScale, k[i * 2] + 9 * handleScale, k[i * 2 + 1] + 9 * handleScale, hStroke) }
                val rx = (k[0] + k[2]) / 2; val ry = k[1] - 40
                c.drawLine(rx, k[1], rx, ry, selP); c.drawCircle(rx, ry, 10f * handleScale, hFill); c.drawCircle(rx, ry, 10f * handleScale, hStroke)
            }
        }
        if (tool == Tool.NODE) nodeObj()?.let { o ->
            for ((ci, nodes, _) in allContours(o)) for ((i, n) in nodes.withIndex()) {
                val x = scrX(n.x); val y = scrY(n.y)
                if (i == selNode && ci == selContour) {
                    if (!n.inLine()) { c.drawLine(x, y, scrX(n.ix), scrY(n.iy), selP); c.drawCircle(scrX(n.ix), scrY(n.iy), 8f * handleScale, hGold) }
                    if (!n.outLine()) { c.drawLine(x, y, scrX(n.ox), scrY(n.oy), selP); c.drawCircle(scrX(n.ox), scrY(n.oy), 8f * handleScale, hGold) }
                    c.drawRect(x - 9 * handleScale, y - 9 * handleScale, x + 9 * handleScale, y + 9 * handleScale, hGold)
                } else { c.drawRect(x - 7 * handleScale, y - 7 * handleScale, x + 7 * handleScale, y + 7 * handleScale, hFill); c.drawRect(x - 7 * handleScale, y - 7 * handleScale, x + 7 * handleScale, y + 7 * handleScale, hStroke) }
            }
        }
        if (tool == Tool.MESH) meshObj()?.takeIf { it.mesh != null }?.let { o ->
            val m = o.mesh!!
            for (i in 0 until o.meshR) for (j in 0 until o.meshC) {
                val p = meshPt(o, i * o.meshC + j)
                if (j < o.meshC - 1) { val q = meshPt(o, i * o.meshC + j + 1); c.drawLine(scrX(p.x), scrY(p.y), scrX(q.x), scrY(q.y), selP) }
                if (i < o.meshR - 1) { val q = meshPt(o, (i + 1) * o.meshC + j); c.drawLine(scrX(p.x), scrY(p.y), scrX(q.x), scrY(q.y), selP) }
            }
            for (k in m.indices) {
                val p = meshPt(o, k); meshP.color = m[k]
                c.drawCircle(scrX(p.x), scrY(p.y), (if (k == meshV) 16f else 12f) * handleScale, meshP)
                c.drawCircle(scrX(p.x), scrY(p.y), (if (k == meshV) 16f else 12f) * handleScale, if (k == meshV) hStroke else ringW)
            }
            if (meshV in m.indices) {
                val vp = meshPt(o, meshV)
                for (d in 0 until 4) {
                    val hp = meshHandle(o, meshV, d) ?: continue
                    c.drawLine(scrX(vp.x), scrY(vp.y), scrX(hp.x), scrY(hp.y), selP)
                    c.drawCircle(scrX(hp.x), scrY(hp.y), 10f * handleScale, hGold); c.drawCircle(scrX(hp.x), scrY(hp.y), 10f * handleScale, ringW)
                }
            }
        }
        envQ?.let { q ->
            if (tool == Tool.ENVELOPE && sel.isNotEmpty()) {
                val ep = Path().apply { moveTo(scrX(q[0]), scrY(q[1])); for (i in 1..3) lineTo(scrX(q[i * 2]), scrY(q[i * 2 + 1])); close() }
                c.drawPath(ep, selP)
                for (i in 0 until 4) { c.drawCircle(scrX(q[i * 2]), scrY(q[i * 2 + 1]), 11f * handleScale, hFill); c.drawCircle(scrX(q[i * 2]), scrY(q[i * 2 + 1]), 11f * handleScale, hStroke) }
            }
        }
        pen?.let { p -> for (n in p.nodes) { c.drawCircle(scrX(n.x), scrY(n.y), 7f, hGold) } }
        if (tool == Tool.CURVATURE) for (a in curve) if (a.corner) c.drawRect(scrX(a.x) - 9f, scrY(a.y) - 9f, scrX(a.x) + 9f, scrY(a.y) + 9f, hStroke)
        if (tool == Tool.WIDTH) widthObj()?.let { o -> widthLine(o)?.let { l ->
            val pos = o.wpos ?: FloatArray(0); val w = o.wval ?: FloatArray(0)
            for (k in pos.indices) {
                val fr = WidthProfile.frame(l, pos[k]); val hw = w[k] / 2f
                val ax = scrX(fr[0] + fr[2] * hw); val ay = scrY(fr[1] + fr[3] * hw); val bx = scrX(fr[0] - fr[2] * hw); val by = scrY(fr[1] - fr[3] * hw)
                c.drawLine(ax, ay, bx, by, selP)
                for (q in 0..1) { val hx = if (q == 0) ax else bx; val hy = if (q == 0) ay else by
                    c.drawCircle(hx, hy, (if (k == wIdx) 11f else 9f) * handleScale, hFill); c.drawCircle(hx, hy, (if (k == wIdx) 11f else 9f) * handleScale, hStroke) }
                c.drawCircle(scrX(fr[0]), scrY(fr[1]), 4f * handleScale, hGold)
            }
        } }
        for (ln in smartLines) { if (ln.vertical) c.drawLine(scrX(ln.pos), scrY(ln.from), scrX(ln.pos), scrY(ln.to), smartP) else c.drawLine(scrX(ln.from), scrY(ln.pos), scrX(ln.to), scrY(ln.pos), smartP) }
        if (mode == M_MARQ) c.drawRect(scrX(min(ox0, pdx)), scrY(min(oy0, pdy)), scrX(max(ox0, pdx)), scrY(max(oy0, pdy)), selP)
    }

    // ---------- touch ----------
    private val sd = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        private var lfx = 0f; private var lfy = 0f; private var sfx = 0f; private var sfy = 0f
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean { lfx = d.focusX; lfy = d.focusY; sfx = d.focusX; sfy = d.focusY; return true }
        override fun onScale(d: ScaleGestureDetector): Boolean {
            if (abs(d.scaleFactor - 1f) > 0.02f || hypot(d.focusX - sfx, d.focusY - sfy) > 30f) gestureScaled = true
            val ns = (scale * d.scaleFactor).coerceIn(0.3f, 400f); val k = ns / scale
            panX = d.focusX - (lfx - panX) * k; panY = d.focusY - (lfy - panY) * k
            scale = ns; lfx = d.focusX; lfy = d.focusY; invalidate(); status(); return true
        }
    })
    private val gd = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (pen != null) {
                if (tool == Tool.CURVATURE && lastToggle in curve.indices && e.eventTime - lastToggleT < 700) { curve[lastToggle].corner = !curve[lastToggle].corner; curveRebuild() }
                finishPen(); skipDown = true
            }
            else if (tool == Tool.PICK) topHit(docX(e.x), docY(e.y))?.takeIf { it.kind == Kind.TEXT }?.let { onText(it, false) }
            return true
        }
    })

    override fun onTouchEvent(e: MotionEvent): Boolean {
        sd.onTouchEvent(e); gd.onTouchEvent(e)
        curPressure = e.pressure; curStylus = e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        if (e.actionMasked == MotionEvent.ACTION_DOWN) onTouching(true) else if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) onTouching(false)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { maxPtr = 1; tapT = e.eventTime; tapX = e.x; tapY = e.y; tapMoved = false; gestureScaled = false }
            MotionEvent.ACTION_POINTER_DOWN -> maxPtr = max(maxPtr, e.pointerCount)
            MotionEvent.ACTION_MOVE -> if (hypot(e.x - tapX, e.y - tapY) > 28f) tapMoved = true
            MotionEvent.ACTION_UP -> if (tapGestures && maxPtr >= 2 && !tapMoved && !gestureScaled && e.eventTime - tapT < 300) { if (maxPtr == 2) undo() else redo() }
        }
        if (e.pointerCount > 1 || sd.isInProgress) { if (!multi) cancelGesture(); multi = true; return true }
        if (multi) { if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) multi = false; return true }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { if (skipDown) { skipDown = false; mode = M_NONE } else down(e.x, e.y) }
            MotionEvent.ACTION_MOVE -> move(e.x, e.y)
            MotionEvent.ACTION_UP -> up(e.x, e.y)
            MotionEvent.ACTION_CANCEL -> cancelGesture()
        }
        return true
    }

    private fun cancelGesture() {
        if (gCk && uStack.isNotEmpty()) { doc.objs = uStack.removeLast().toMutableList(); sel.clear() }
        mode = M_NONE; gCk = false; fh.clear(); smartLines = emptyList(); invalidate()
    }

    private fun down(x: Float, y: Float) {
        lx = x; ly = y; moved = false; gCk = false
        ox0 = docX(x); oy0 = docY(y); pdx = ox0; pdy = oy0
        val p = snapPt(ox0, oy0); sx0 = p.x; sy0 = p.y; cx = p.x; cy = p.y
        mode = M_NONE
        val rh = rulerPx
        if (rh > 0f && (y < rh || x < rh)) {
            if (y < rh && x < rh) return                   // corner square
            guideAxis = if (y < rh) 1 else 0; guideIdx = -1; guideVal = if (guideAxis == 1) oy0 else ox0; mode = M_GUIDE; invalidate(); return
        }
        when (tool) {
            Tool.PAN -> mode = M_PAN
            Tool.PICK -> pickDown(x, y)
            Tool.NODE -> nodeDown(x, y)
            Tool.PEN, Tool.BEZIER, Tool.POLYLINE, Tool.BSPLINE -> penDown(p)
            Tool.CURVATURE -> curveDown(p)
            Tool.WIDTH -> widthDown(x, y)
            Tool.BUILDER -> { fh.clear(); fh.add(PointF(ox0, oy0)); mode = M_BUILD }
            Tool.FREEHAND, Tool.SMART -> { fh.clear(); fhP.clear(); fh.add(PointF(ox0, oy0)); fhP.add(curPressure); mode = M_FH }
            Tool.LASSO -> { fh.clear(); fh.add(PointF(ox0, oy0)); mode = M_LASSO }
            Tool.RECT3, Tool.ELLIPSE3 -> mode = if (p3 == 1) M_SHAPE3 else M_SHAPE
            Tool.TEXT -> {
                val h = topHit(ox0, oy0)
                if (h != null && h.kind == Kind.TEXT) { sel.clear(); sel.add(h); changed(); onText(h, false) } else mode = M_SHAPE
            }
            Tool.ENVELOPE -> envDown(x, y)
            Tool.MESH -> meshDown(x, y)
            Tool.VSD -> vsdDown()
            Tool.EYE -> eyeDown()
            Tool.FILL, Tool.TRANS -> { if (sel.isEmpty()) topHit(ox0, oy0)?.let { sel.add(it); changed() }; mode = M_SHAPE }
            else -> mode = M_SHAPE
        }
        invalidate()
    }

    private fun move(x: Float, y: Float) {
        val rx = docX(x); val ry = docY(y); val p = snapPt(rx, ry)
        if (abs(x - lx) + abs(y - ly) > 3f) moved = true
        when (mode) {
            M_PAN -> { panX += x - lx; panY += y - ly }
            M_MOVE -> if (moved) {
                ensureCk(); rawDx += rx - pdx; rawDy += ry - pdy
                val b = selBounds()!!; val t = snapPt(sb.left + rawDx, sb.top + rawDy)
                var mx = t.x; var my = t.y; smartLines = emptyList()
                if (smartGuides) {
                    val r = SmartGuides.snap(VRect(mx, my, mx + b.width(), my + b.height()), smartTargets(), 6f / scale)
                    mx += r.dx; my += r.dy; smartLines = r.lines
                }
                transformSel(Matrix().apply { setTranslate(mx - b.left, my - b.top) })
            }
            M_SCALE -> { ensureCk(); scaleSel(rx, ry) }
            M_ROT -> {
                ensureCk()
                val a0 = atan2(pdy - rotCy, pdx - rotCx); val a1 = atan2(ry - rotCy, rx - rotCx)
                transformSel(Matrix().apply { setRotate(Math.toDegrees((a1 - a0).toDouble()).toFloat(), rotCx, rotCy) })
            }
            M_NODE, M_HIN, M_HOUT -> nodeDrag(rx, ry, p)
            M_BEND -> bendDrag(rx, ry)
            M_PEN -> penDrag(p)
            M_CURVE -> curveDrag(p)
            M_WIDTH -> widthDrag(rx, ry)
            M_BUILD -> fh.add(PointF(rx, ry))
            M_ENV -> if (moved) { ensureCk(); envDrag(p) }
            M_MESHV -> if (moved) { ensureCk(); meshDrag(rx, ry) }
            M_MESHH -> if (moved) { ensureCk(); meshHandleDrag(rx, ry) }
            M_GUIDE -> guideVal = if (guideAxis == 1) ry else rx
            M_FH -> { fh.add(PointF(rx, ry)); fhP.add(curPressure) }
            M_LASSO -> fh.add(PointF(rx, ry))
        }
        pdx = rx; pdy = ry; cx = p.x; cy = p.y; lx = x; ly = y
        invalidate(); status("%.1f, %.1f".format(rx, ry))
    }

    private fun up(x: Float, y: Float) {
        val rx = docX(x); val ry = docY(y); val p = snapPt(rx, ry); cx = p.x; cy = p.y; pdx = rx; pdy = ry
        when (mode) {
            M_GUIDE -> finishGuide(x, y)
            M_MARQ -> {
                val r = RectF(min(ox0, rx), min(oy0, ry), max(ox0, rx), max(oy0, ry))
                sel.clear(); doc.objs.filter { pickable(it) && r.contains(it.bounds()) }.let { sel.addAll(it) }; addGroupMates()
                changed()
            }
            M_SHAPE -> shapeUp()
            M_SHAPE3 -> { build3(cx, cy)?.let { commitNew(it) }; p3 = 0 }
            M_FH -> finishFreehand()
            M_CURVE -> curveUp()
            M_WIDTH -> widthUp()
            M_BUILD -> shapeBuild()
            M_LASSO -> if (moved) finishLasso() else smartFill(ox0, oy0)
        }
        mode = M_NONE; gCk = false; fh.clear(); smartLines = emptyList(); invalidate(); onChange()
    }

    // ---------- Pick tool ----------
    private fun handleAt(b: RectF, x: Float, y: Float): Int {
        val k = cornersScr(b)
        for (i in 0 until 4) if (hypot(x - k[i * 2], y - k[i * 2 + 1]) < 36f * handleScale) return i
        if (hypot(x - (k[0] + k[2]) / 2, y - (k[1] - 40)) < 36f * handleScale) return 4
        return -1
    }

    private fun pickDown(x: Float, y: Float) {
        selBounds()?.let { b ->
            val h = handleAt(b, x, y)
            if (h >= 0) {
                if (h == 4) { mode = M_ROT; rotCx = b.centerX(); rotCy = b.centerY() }
                else {
                    mode = M_SCALE; corner = h
                    val opp = (h + 2) % 4; val k = floatArrayOf(b.left, b.top, b.right, b.top, b.right, b.bottom, b.left, b.bottom)
                    anchorX = k[opp * 2]; anchorY = k[opp * 2 + 1]
                }
                return
            }
        }
        val o = topHit(ox0, oy0)
        if (o != null) { if (o !in sel) { sel.clear(); sel.add(o); addGroupMates() }; mode = M_MOVE; sb = selBounds()!!; rawDx = 0f; rawDy = 0f }
        else {
            val gi = guideAt(x, y)
            if (gi != null) { guideAxis = gi.first; guideIdx = gi.second; guideVal = if (gi.first == 1) doc.hg[gi.second] else doc.vg[gi.second]; mode = M_GUIDE }
            else { sel.clear(); mode = M_MARQ }
        }
        selNode = -1; onChange()
    }

    private fun guideAt(x: Float, y: Float): Pair<Int, Int>? {
        val tol = 14f
        doc.vg.forEachIndexed { i, g -> if (abs(scrX(g) - x) < tol) return 0 to i }
        doc.hg.forEachIndexed { i, g -> if (abs(scrY(g) - y) < tol) return 1 to i }
        return null
    }

    /** Drop a guide: a new one is added, an existing one moves; releasing it back on its ruler removes it. */
    private fun finishGuide(x: Float, y: Float) {
        val rh = rulerPx; val v = Math.round(guideVal * 10f) / 10f
        val onRuler = if (guideAxis == 1) y < rh else x < rh
        val list = if (guideAxis == 1) doc.hg else doc.vg
        if (guideIdx in list.indices) { if (onRuler) list.removeAt(guideIdx) else list[guideIdx] = v }
        else if (!onRuler) list.add(v)
        guideIdx = -1; changed()
    }

    private fun transformSel(m: Matrix) { sel.forEach { it.transform(m) } }

    private fun scaleSel(rx: Float, ry: Float) {
        val dxP = pdx - anchorX; val dyP = pdy - anchorY
        var sx = if (abs(dxP) > 1e-3f) (rx - anchorX) / dxP else 1f
        var sy = if (abs(dyP) > 1e-3f) (ry - anchorY) / dyP else 1f
        if (lockRatio) {
            val dP = hypot(dxP, dyP); val dC = hypot(rx - anchorX, ry - anchorY)
            val f = if (dP > 1e-3f) dC / dP else 1f; sx = f; sy = f
        }
        sx = sx.coerceIn(0.02f, 50f); sy = sy.coerceIn(0.02f, 50f)
        transformSel(Matrix().apply { setScale(sx, sy, anchorX, anchorY) })
    }

    // ---------- Node tool ----------
    private fun nodeDown(x: Float, y: Float) {
        val o = nodeObj()
        if (o != null) {
            val tol = 24f * handleScale
            val cur = contourOf(o)
            if (selNode in cur.nodes.indices) {
                val n = cur.nodes[selNode]
                if (!n.inLine() && hypot(scrX(n.ix) - x, scrY(n.iy) - y) < tol) { mode = M_HIN; return }
                if (!n.outLine() && hypot(scrX(n.ox) - x, scrY(n.oy) - y) < tol) { mode = M_HOUT; return }
            }
            for ((ci, nodes, _) in allContours(o)) for ((i, n) in nodes.withIndex()) if (hypot(scrX(n.x) - x, scrY(n.y) - y) < tol) { selContour = ci; selNode = i; mode = M_NODE; changed(); return }
            if (nodeAddMode && insertNodeAt(o, ox0, oy0)) return
            if (!nodeAddMode && startBend(o, ox0, oy0)) return
        }
        val h = topHit(ox0, oy0)
        if (h != null && h.kind == Kind.PATH) { sel.clear(); sel.add(h); selNode = -1; changed() }
    }

    // ---- drag a segment to bend it ----
    private var bendIdx = -1; private var bendT = 0.5f
    private var bendA0: Node? = null; private var bendB0: Node? = null

    /** Closest segment over all contours of [o] within reach: returns (contour, segment index, t). */
    private fun nearestSeg(o: VObj, px: Float, py: Float, reach: Float): Triple<Int, Int, Float>? {
        var bc = -2; var bi = -1; var bt = 0f; var bd = Float.MAX_VALUE
        for ((ci, nodes, closed) in allContours(o)) {
            val n = nodes.size; if (n < 2) continue
            val segs = if (closed) n else n - 1
            for (i in 0 until segs) { val r = Geo.nearestOnSeg(nodes[i], nodes[(i + 1) % n], px, py); if (r[1] < bd) { bd = r[1]; bc = ci; bi = i; bt = r[0] } }
        }
        return if (bi < 0 || bd * scale > reach * handleScale) null else Triple(bc, bi, bt)
    }

    /** Touch on a line of the selected path (not on a node): dragging it bends that segment. */
    private fun startBend(o: VObj, px: Float, py: Float): Boolean {
        val (ci, i, t) = nearestSeg(o, px, py, 20f) ?: return false
        selContour = ci
        val nodes = contourOf(o).nodes; val n = nodes.size
        bendIdx = i; bendT = t
        bendA0 = nodes[i].copy(); bendB0 = nodes[(i + 1) % n].copy()
        mode = M_BEND; return true
    }

    private fun bendDrag(rx: Float, ry: Float) {
        val o = nodeObj()?.let { contourOf(it) } ?: return; val a0 = bendA0 ?: return; val b0 = bendB0 ?: return
        if (!moved || bendIdx !in o.nodes.indices) return
        ensureCk()
        val n = o.nodes.size; val a = o.nodes[bendIdx]; val b = o.nodes[(bendIdx + 1) % n]
        Geo.bendSeg(a0, b0, bendT, rx - ox0, ry - oy0, a, b)
        if (a.smooth && !a.inLine()) mirror(a, true)
        if (b.smooth && !b.outLine()) mirror(b, false)
    }

    /** Insert a node on the segment (of any contour) closest to the document point, if it is within reach. */
    private fun insertNodeAt(o: VObj, px: Float, py: Float): Boolean {
        val (ci, bi, t0) = nearestSeg(o, px, py, 22f) ?: return false
        selContour = ci
        val nodes = contourOf(o).nodes; val n = nodes.size
        val bt = t0.coerceIn(0.02f, 0.98f)
        checkpoint(); gCk = true
        val nn = Geo.splitSeg(nodes[bi], nodes[(bi + 1) % n], bt)
        nodes.add(bi + 1, nn); selNode = bi + 1; mode = M_NODE
        changed(); return true
    }

    private fun nodeDrag(rx: Float, ry: Float, p: PointF) {
        val o = nodeObj()?.let { contourOf(it) } ?: return; if (selNode !in o.nodes.indices || !moved) return
        ensureCk(); val n = o.nodes[selNode]
        when (mode) {
            M_NODE -> n.move(p.x - n.x, p.y - n.y)
            M_HOUT -> { n.ox = rx; n.oy = ry; if (n.smooth && !n.inLine()) mirror(n, true) }
            M_HIN -> { n.ix = rx; n.iy = ry; if (n.smooth && !n.outLine()) mirror(n, false) }
        }
    }

    private fun mirror(n: Node, fromOut: Boolean) {
        val vx = if (fromOut) n.ox - n.x else n.ix - n.x; val vy = if (fromOut) n.oy - n.y else n.iy - n.y
        val l = hypot(vx, vy); if (l < 1e-4f) return
        val ol = if (fromOut) hypot(n.ix - n.x, n.iy - n.y) else hypot(n.ox - n.x, n.oy - n.y)
        val ux = -vx / l * ol; val uy = -vy / l * ol
        if (fromOut) { n.ix = n.x + ux; n.iy = n.y + uy } else { n.ox = n.x + ux; n.oy = n.y + uy }
    }

    private inline fun nodeOp(minNodes: Int = 2, block: (VObj, Int) -> Unit) {
        val o = nodeObj()?.let { contourOf(it) } ?: return
        if (o.nodes.size < minNodes) return
        checkpoint(); block(o, selNode); changed()
    }
    fun nodeAdd() = nodeOp { o, s ->
        val n = o.nodes.size; var i = if (s < 0) 0 else s
        if (!o.closed && i >= n - 1) i = n - 2
        val a = o.nodes[i]; val b = o.nodes[(i + 1) % n]
        o.nodes.add(i + 1, Geo.splitSeg(a, b, 0.5f)); selNode = i + 1
    }
    fun nodeDelete() = nodeOp(if ((nodeObj()?.let { contourOf(it) }?.closed) == true) 4 else 3) { o, s -> if (s in o.nodes.indices) { o.nodes.removeAt(s); selNode = -1 } }
    fun nodeSmooth() = nodeOp { o, s ->
        if (s !in o.nodes.indices) return@nodeOp
        val n = o.nodes[s]; val cnt = o.nodes.size
        val pv = o.nodes[(s - 1 + cnt) % cnt]; val nx = o.nodes[(s + 1) % cnt]
        val tx = nx.x - pv.x; val ty = nx.y - pv.y; val l = hypot(tx, ty); if (l == 0f) return@nodeOp
        val ux = tx / l; val uy = ty / l
        val lo = if (n.outLine()) hypot(nx.x - n.x, nx.y - n.y) / 3 else hypot(n.ox - n.x, n.oy - n.y)
        val li = if (n.inLine()) hypot(pv.x - n.x, pv.y - n.y) / 3 else hypot(n.ix - n.x, n.iy - n.y)
        n.ox = n.x + ux * lo; n.oy = n.y + uy * lo; n.ix = n.x - ux * li; n.iy = n.y - uy * li; n.smooth = true
    }
    fun nodeCusp() = nodeOp { o, s -> if (s in o.nodes.indices) o.nodes[s].smooth = false }
    fun nodeToLine() = nodeOp { o, s -> if (s in o.nodes.indices) o.nodes[s].let { it.ix = it.x; it.iy = it.y; it.ox = it.x; it.oy = it.y; it.smooth = false } }
    fun nodeToCurve() = nodeOp { o, s ->
        if (s !in o.nodes.indices) return@nodeOp
        val cnt = o.nodes.size; val n = o.nodes[s]; val pv = o.nodes[(s - 1 + cnt) % cnt]; val nx = o.nodes[(s + 1) % cnt]
        n.ox = n.x + (nx.x - n.x) / 3; n.oy = n.y + (nx.y - n.y) / 3; n.ix = n.x + (pv.x - n.x) / 3; n.iy = n.y + (pv.y - n.y) / 3
    }
    fun nodeBreak() {
        val o = nodeObj() ?: return; val s = selNode; if (s !in o.nodes.indices) return
        if (selContour >= 0) { status("Break works on the outline only"); return }
        checkpoint()
        if (o.closed) {
            val rot = o.nodes.subList(s, o.nodes.size) + o.nodes.subList(0, s)
            o.nodes = (rot.map { it.copy() } + rot[0].copy()).toMutableList(); o.closed = false
        } else if (s > 0 && s < o.nodes.size - 1) {
            val second = o.copy(); second.nodes = o.nodes.subList(s, o.nodes.size).map { it.copy() }.toMutableList()
            o.nodes = o.nodes.subList(0, s + 1).map { it.copy() }.toMutableList()
            doc.objs.add(doc.objs.indexOf(o) + 1, second)
        }
        selNode = -1; changed()
    }
    fun nodeJoin() {
        val o = nodeObj() ?: return
        o.holes.getOrNull(selContour)?.let { h -> if (!h.closed && h.nodes.size >= 3) { checkpoint(); h.closed = true; changed() }; return }
        if (o.closed || o.nodes.size < 3) return; checkpoint(); o.closed = true; if (o.fill == null) o.fill = style.fill; changed() }

    // ---------- Pen / Bezier / Polyline / B-spline ----------
    private fun penDown(p: PointF) {
        val pn = pen ?: newObj().also { it.closed = false; it.fill = null; pen = it }
        val f = pn.nodes.firstOrNull()
        if (f != null && pn.nodes.size > 2 && hypot(p.x - f.x, p.y - f.y) < 12f / scale) { pn.closed = true; finishPen(); mode = M_NONE; return }
        pn.nodes.add(Node(p.x, p.y)); mode = M_PEN
    }
    private fun penDrag(p: PointF) {
        if (tool != Tool.PEN && tool != Tool.BEZIER) return
        val n = pen?.nodes?.lastOrNull() ?: return; if (!moved) return
        n.ox = p.x; n.oy = p.y; n.ix = 2 * n.x - p.x; n.iy = 2 * n.y - p.y; n.smooth = true
    }
    fun finishPen() {
        val pn = pen ?: return; pen = null; curve.clear(); curveSel = -1
        if (pn.nodes.size >= 2) {
            val a = pn.nodes[pn.nodes.size - 1]; val b = pn.nodes[pn.nodes.size - 2]
            if (hypot(a.x - b.x, a.y - b.y) < 0.01f) pn.nodes.removeAt(pn.nodes.size - 1)
        }
        if (pn.nodes.size >= 2) {
            if (tool == Tool.BSPLINE) pn.nodes = Geo.smooth(pn.nodes.map { PointF(it.x, it.y) }, pn.closed)
            if (pn.closed) pn.fill = style.fill
            commitNew(pn)
        }
        invalidate()
    }

    // ---------- Curvature pen: tap points, the curve follows. Tap an anchor to switch smooth/corner; tap the first to close ----------
    private fun curveRebuild() {
        val pn = pen ?: return
        val h = CurvaturePen.build(curve, pn.closed)
        pn.nodes = h.mapIndexed { i, a -> Node(a[0], a[1]).also { n -> n.ix = a[2]; n.iy = a[3]; n.ox = a[4]; n.oy = a[5]; n.smooth = !curve[i].corner } }.toMutableList()
        invalidate()
    }

    private fun curveDown(p: PointF) {
        if (pen == null) newObj().also { it.closed = false; it.fill = null; pen = it }
        val tol = 22f * handleScale / scale
        var hit = -1
        for (i in curve.indices.reversed()) if (hypot(curve[i].x - ox0, curve[i].y - oy0) < tol) { hit = i; break }
        if (hit >= 0) { curveSel = hit; curveNew = false }
        else { curve.add(CAnchor(p.x, p.y)); curveSel = curve.size - 1; curveNew = true; curveRebuild() }
        mode = M_CURVE
    }

    private fun curveDrag(p: PointF) {
        if (!moved || curveSel !in curve.indices) return
        curve[curveSel].x = p.x; curve[curveSel].y = p.y; curveRebuild()
    }

    private fun curveUp() {
        val i = curveSel; curveSel = -1
        if (moved || curveNew || i !in curve.indices) return
        if (i == 0 && curve.size >= 3) { pen?.let { it.closed = true; it.fill = style.fill }; curveRebuild(); finishPen(); return }
        curve[i].corner = !curve[i].corner; lastToggle = i; lastToggleT = android.os.SystemClock.uptimeMillis()
        curveRebuild(); status(if (curve[i].corner) "Corner point" else "Smooth point")
    }

    // ---------- Width tool: tap the line to add a width point, drag it sideways to widen, tap a point to remove it ----------
    private fun widthObj(): VObj? = sel.firstOrNull { it.kind == Kind.PATH && it.nodes.size >= 2 }
    private fun widthLine(o: VObj): WidthProfile.Line? = WidthProfile.flatten(o.nodes.map { floatArrayOf(it.x, it.y, it.ix, it.iy, it.ox, it.oy) }, o.closed, 0.3f)

    private fun widthDown(x: Float, y: Float) {
        wIdx = -1; wNew = false
        val o = widthObj()
        if (o != null) {
            val l = widthLine(o)
            if (l != null) {
                val pos = o.wpos ?: FloatArray(0); val w = o.wval ?: FloatArray(0)
                val reach = 26f * handleScale
                for (k in pos.indices) {
                    val fr = WidthProfile.frame(l, pos[k]); val hw = w[k] / 2f
                    for (sg in intArrayOf(1, -1)) {
                        if (hypot(scrX(fr[0] + fr[2] * hw * sg) - x, scrY(fr[1] + fr[3] * hw * sg) - y) < reach) { wIdx = k; mode = M_WIDTH; invalidate(); return }
                    }
                    if (hypot(scrX(fr[0]) - x, scrY(fr[1]) - y) < reach) { wIdx = k; mode = M_WIDTH; invalidate(); return }
                }
                val near = WidthProfile.nearest(l, ox0, oy0)
                if (near[1] * scale < reach) {
                    val cur = WidthProfile.widthAt(near[0], pos, w, o.strokeW, o.closed)
                    checkpoint(); gCk = true
                    if (o.stroke == null) o.stroke = style.stroke ?: Color.BLACK
                    val r = WidthProfile.put(pos, w, near[0], max(cur, 0.1f), o.closed)
                    o.wpos = r.first; o.wval = r.second; wIdx = r.third; wNew = true; mode = M_WIDTH; changed(); return
                }
            }
        }
        val h = topHit(ox0, oy0)
        if (h != null && h.kind == Kind.PATH) { sel.clear(); sel.add(h); selNode = -1; changed() }
    }

    private fun widthDrag(rx: Float, ry: Float) {
        val o = widthObj() ?: return; val pos = o.wpos ?: return; val w = o.wval ?: return
        if (!moved || wIdx !in pos.indices) return
        ensureCk()
        val l = widthLine(o) ?: return
        val fr = WidthProfile.frame(l, pos[wIdx])
        w[wIdx] = max(0.05f, 2f * abs((rx - fr[0]) * fr[2] + (ry - fr[1]) * fr[3]))
        status("Width %.2f".format(w[wIdx]))
    }

    private fun widthUp() {
        val i = wIdx; val o = widthObj()
        if (!moved && !wNew && o != null && i in (o.wpos?.indices ?: IntRange.EMPTY)) {
            checkpoint()
            val r = WidthProfile.remove(o.wpos!!, o.wval!!, i)
            if (r.first.isEmpty()) { o.wpos = null; o.wval = null } else { o.wpos = r.first; o.wval = r.second }
            wIdx = -1; status("Width point removed")
        }
        changed()
    }

    /** Ready-made width profiles for every selected path: 0 taper both ends, 1 taper the end, 2 taper the start, 3 bulge, 4 uniform. */
    fun widthPreset(kind: Int) {
        val items = sel.filter { it.kind == Kind.PATH && it.nodes.size >= 2 }; if (items.isEmpty()) { status("Select a path first"); return }
        checkpoint()
        for (o in items) {
            val b = max(o.strokeW, 0.3f)
            if (kind == 4) { o.wpos = null; o.wval = null; continue }
            if (o.stroke == null) o.stroke = style.stroke ?: Color.BLACK
            when (kind) {
                0 -> if (o.closed) { o.wpos = floatArrayOf(0.25f, 0.75f); o.wval = floatArrayOf(b * 3f, 0.1f) } else { o.wpos = floatArrayOf(0f, 0.5f, 1f); o.wval = floatArrayOf(0.05f, b * 2.5f, 0.05f) }
                1 -> { o.wpos = floatArrayOf(0f, 1f); o.wval = floatArrayOf(b * 2.5f, 0.05f) }
                2 -> { o.wpos = floatArrayOf(0f, 1f); o.wval = floatArrayOf(0.05f, b * 2.5f) }
                else -> { o.wpos = floatArrayOf(0.5f); o.wval = floatArrayOf(b * 3.5f) }
            }
        }
        wIdx = -1; changed()
    }

    // ---------- Shape Builder: with two or more overlapping shapes selected, drag across the parts to merge them (or erase them) ----------
    private fun unionPath(a: Path?, b: Path): Path { if (a == null) return Path(b); val r = Path(); return if (r.op(a, b, Path.Op.UNION)) r else a }

    private fun shapeBuild() {
        val shapes = closedSel()
        if (shapes.size < 2) { status("Select two or more overlapping closed shapes first"); return }
        val polys = shapes.map { s -> val pts = Geo.flatten(s.path(), 0.25f); FloatArray(pts.size * 2) { k -> if (k % 2 == 0) pts[k / 2].x else pts[k / 2].y } }
        val drag = FloatArray(fh.size * 2) { k -> if (k % 2 == 0) fh[k / 2].x else fh[k / 2].y }
        val faces = FaceSampler.touched(polys, drag, max(0.3f, 3f / scale))
        if (faces.isEmpty()) { status("Drag across the shapes"); return }
        var merged: Path? = null
        for (f in faces) {
            var face = Path(shapes[f.sig[0]].path()); var ok = true
            for (k in f.sig.drop(1)) { val r = Path(); if (r.op(face, shapes[k].path(), Path.Op.INTERSECT)) face = r else { ok = false; break } }
            if (!ok) continue
            unionOf(shapes.filterIndexed { i, _ -> i !in f.sig })?.let { u -> val r = Path(); if (r.op(face, u, Path.Op.DIFFERENCE)) face = r }
            val comps = polysToObjs(face, shapes[f.sig.last()]).filter { c -> f.px.indices.any { containsPt(c, f.px[it], f.py[it]) } }
            for (c in comps) merged = unionPath(merged, c.path())
        }
        val m = merged ?: run { status("No region found"); return }
        val made = ArrayList<VObj>()
        for (s in shapes) { val r = Path(); if (r.op(s.path(), m, Path.Op.DIFFERENCE)) made.addAll(polysToObjs(r, s)) }
        if (!builderErase) made.addAll(polysToObjs(m, shapes[faces.first().sig.last()]))
        checkpoint()
        if (made.isEmpty()) { doc.objs.removeAll(shapes.toSet()); sel.clear(); changed() } else replace(shapes, made)
        status(if (builderErase) "Regions erased" else "Regions merged")
    }

    // ---------- Freehand / Smart drawing ----------
    private fun finishFreehand() {
        if (fh.size < 3) return
        if (tool == Tool.FREEHAND && pressureStroke && curStylus && fhP.size == fh.size && ((fhP.maxOrNull() ?: 0f) - (fhP.minOrNull() ?: 0f)) > 0.08f) { finishPressure(); return }
        if (tool == Tool.SMART) recognize(fh)?.let { commitNew(it); return }
        val pts = Geo.rdp(fh, freehandEps / scale); if (pts.size < 2) return
        val o = newObj(); o.closed = false; o.fill = null; o.nodes = Geo.smooth(pts, false); commitNew(o)
    }

    private fun recognize(pts: List<PointF>): VObj? {
        val a = pts.first(); val z = pts.last()
        var l = pts[0].x; var t = pts[0].y; var r = l; var b = t
        pts.forEach { l = min(l, it.x); r = max(r, it.x); t = min(t, it.y); b = max(b, it.y) }
        val w = r - l; val h = b - t; val diag = hypot(w, h); if (diag < 1f) return null
        val o = newObj()
        if (hypot(a.x - z.x, a.y - z.y) > 0.2f * diag) {
            val dev = pts.maxOf { Geo.segDist(it.x, it.y, a, z) }
            o.closed = false; o.fill = null
            o.nodes = if (dev < 0.05f * hypot(z.x - a.x, z.y - a.y)) mutableListOf(Node(a.x, a.y), Node(z.x, z.y)) else Geo.smooth(Geo.rdp(pts, freehandEps / scale), false)
            return o
        }
        val ccx = (l + r) / 2; val ccy = (t + b) / 2
        if (w > 1f && h > 1f) {
            val ellErr = pts.map { abs(hypot((it.x - ccx) / (w / 2), (it.y - ccy) / (h / 2)) - 1f) }.average()
            if (ellErr < 0.12) { o.closed = true; o.nodes = Geo.ellipse(ccx, ccy, w / 2, 0f, 0f, h / 2); return o }
            val rectErr = pts.map { minOf(abs(it.x - l), abs(it.x - r), abs(it.y - t), abs(it.y - b)) }.average()
            if (rectErr < 0.04 * diag) { o.closed = true; o.nodes = Geo.rect(l, t, r, b); return o }
        }
        o.closed = true; o.nodes = Geo.smooth(Geo.rdp(pts, freehandEps / scale), true); return o
    }

    // ---------- Shapes ----------
    private fun buildShape(): VObj? {
        val x0 = sx0; val y0 = sy0; val x1 = cx; val y1 = cy
        if (abs(x1 - x0) < 0.3f && abs(y1 - y0) < 0.3f) return null
        val o = newObj(); o.closed = true
        val r = hypot(x1 - x0, y1 - y0); val ang = atan2(y1 - y0, x1 - x0)
        when (tool) {
            Tool.RECT -> o.nodes = Geo.rect(x0, y0, x1, y1)
            Tool.ELLIPSE -> o.nodes = Geo.ellipse((x0 + x1) / 2, (y0 + y1) / 2, (x1 - x0) / 2, 0f, 0f, (y1 - y0) / 2)
            Tool.POLYGON -> o.nodes = Geo.polygon(x0, y0, r, ang, polySides)
            Tool.STAR -> o.nodes = Geo.star(x0, y0, r, ang, starPts)
            Tool.SPIRAL -> { o.closed = false; o.fill = null; o.nodes = Geo.spiral(x0, y0, r, ang) }
            Tool.BASIC -> o.nodes = Geo.basic(basicIdx, x0, y0, x1, y1)
            else -> return null
        }
        return o
    }

    private fun build3(px: Float, py: Float): VObj? {
        val ux = b2x - b1x; val uy = b2y - b1y; val l = hypot(ux, uy); if (l < 0.3f) return null
        val nx = -uy / l; val ny = ux / l; val h = (px - b1x) * nx + (py - b1y) * ny
        val o = newObj(); o.closed = true
        o.nodes = if (tool == Tool.RECT3) mutableListOf(Node(b1x, b1y), Node(b2x, b2y), Node(b2x + nx * h, b2y + ny * h), Node(b1x + nx * h, b1y + ny * h))
        else Geo.ellipse((b1x + b2x) / 2, (b1y + b2y) / 2, ux / 2, uy / 2, nx * h, ny * h)
        return o
    }

    private fun shapeUp() {
        val dist = hypot(cx - sx0, cy - sy0)
        when (tool) {
            Tool.RECT3, Tool.ELLIPSE3 -> if (dist > 1f) { b1x = sx0; b1y = sy0; b2x = cx; b2y = cy; p3 = 1 }
            Tool.TEXT -> {
                val o = newObj(); o.kind = Kind.TEXT; o.fill = Color.BLACK; o.size = 10f; o.stroke = null
                if (abs(cx - sx0) > 5f) { o.tx = min(sx0, cx); o.ty = min(sy0, cy) + o.size; o.frameW = abs(cx - sx0) } else { o.tx = sx0; o.ty = sy0 }
                onText(o, true)
            }
            Tool.KNIFE -> knife(sx0, sy0, cx, cy)
            Tool.DIMENSION -> dimensionUp()
            Tool.CROP -> cropTo(RectF(min(sx0, cx), min(sy0, cy), max(sx0, cx), max(sy0, cy)))
            Tool.TRANS -> if (sel.isNotEmpty()) {
                checkpoint()
                if (dist > 2f) {
                    val ang = Math.toDegrees(atan2((cy - sy0).toDouble(), (cx - sx0).toDouble())).toFloat()
                    sel.forEach { if (it.tMode != 1) { it.tMode = 1; it.tA1 = 1f; it.tA2 = 0f }; it.tAngle = ang }
                } else sel.forEach { it.tMode = 0 }
                changed()
            }
            Tool.FILL -> if (sel.isNotEmpty()) {
                checkpoint()
                if (dist > 2f) { val ang = Math.toDegrees(atan2((cy - sy0).toDouble(), (cx - sx0).toDouble())).toFloat(); sel.forEach { if (it.fill2 == null) it.fill2 = Color.WHITE; it.gradAngle = ang } }
                else sel.forEach { it.fill2 = null }
                changed()
            }
            else -> buildShape()?.let { commitNew(it) }
        }
    }

    // ---------- Crop (boolean intersect; result is flattened to polyline nodes) ----------
    private fun cropTo(r: RectF) {
        if (r.width() < 1f || r.height() < 1f) return
        val targets = (if (sel.isEmpty()) doc.objs.filter { pickable(it) } else sel.toList()).filter { it.kind == Kind.PATH && it.closed }
        if (targets.isEmpty()) return
        checkpoint(); val clip = Path().apply { addRect(r, Path.Direction.CW) }; val newSel = mutableListOf<VObj>()
        for (o in targets) {
            val res = Path(); val ok = res.op(o.path(), clip, Path.Op.INTERSECT)
            val idx = doc.objs.indexOf(o); doc.objs.remove(o)
            if (!ok || res.isEmpty) continue
            val pm = PathMeasure(res, false); var at = idx
            do {
                val len = pm.length; if (len <= 0f) continue
                val n = max(8, (len / 0.5f).toInt().coerceAtMost(800)); val pos = FloatArray(2)
                val piece = o.copy(); piece.holes = mutableListOf(); piece.closed = pm.isClosed
                piece.nodes = MutableList(n) { i -> pm.getPosTan(len * i / n, pos, null); Node(pos[0], pos[1]) }
                doc.objs.add(at++, piece); newSel.add(piece)
            } while (pm.nextContour())
        }
        sel.clear(); sel.addAll(newSel); changed()
    }

    // ---------- Eyedropper ----------
    private fun eyeDown() {
        val o = topHit(ox0, oy0) ?: return
        if (sel.isNotEmpty()) checkpoint()
        if (o.kind == Kind.IMAGE) {
            val b = o.bmp ?: return
            val u = ((ox0 - o.rect.left) / o.rect.width() * b.width).toInt().coerceIn(0, b.width - 1)
            val v = ((oy0 - o.rect.top) / o.rect.height() * b.height).toInt().coerceIn(0, b.height - 1)
            val col = b.getPixel(u, v) or (0xFF shl 24); style.fill = col; sel.forEach { it.fill = col }
        } else { copyStyle(o, style); sel.forEach { if (it !== o) copyStyle(style, it) } }
        changed()
    }

    // ---------- public editing API ----------
    fun editSel(ck: Boolean = true, block: (VObj) -> Unit) { if (sel.isNotEmpty()) { if (ck) checkpoint(); sel.forEach(block) }; changed() }
    // ---------- v0.22.0: global colours, Recolor, isolation mode ----------
    /** True while a part of the drawing is isolated: everything else is faded and cannot be picked. */
    var isolating = false; private set

    /** Isolate the selection (and the rest of its groups): all other objects are faded and locked until [exitIsolation]. */
    fun isolate() {
        if (sel.isEmpty()) { status("Select something to isolate first"); return }
        addGroupMates()
        val keep = sel.toSet(); for (o in doc.objs) o.dim = o !in keep
        isolating = true; status("Isolation mode: only the selection can be edited"); changed()
    }
    fun exitIsolation(redraw: Boolean = true) {
        if (!isolating && doc.objs.none { it.dim }) return
        pages.forEach { d -> d.objs.forEach { it.dim = false } }
        isolating = false; if (redraw) { status("Isolation mode off"); changed() }
    }

    fun swatchOf(id: Int): GSwatch? = doc.swatches.firstOrNull { it.id == id }
    fun addSwatch(name: String, color: Int) { val id = (doc.swatches.maxOfOrNull { it.id } ?: 0) + 1; doc.swatches.add(GSwatch(id, name, color or (0xFF shl 24))); changed() }
    fun renameSwatch(id: Int, name: String) { swatchOf(id)?.name = name; changed() }
    fun deleteSwatch(id: Int) { checkpoint(); doc.swatches.removeAll { it.id == id }; for (o in doc.objs) { if (o.fillG == id) o.fillG = 0; if (o.strokeG == id) o.strokeG = 0 }; changed() }
    fun applyGlobal(id: Int, asFill: Boolean) {
        val sw = swatchOf(id) ?: return
        if (asFill) { style.fill = sw.color; editSel { it.fill = sw.color; it.fillG = id } } else { style.stroke = sw.color; editSel { it.stroke = sw.color; it.strokeG = id } }
    }
    /** Change a global colour: every object tied to it (and still showing its old colour) follows. */
    fun updateSwatch(id: Int, color: Int): Int {
        val sw = swatchOf(id) ?: return 0; val old = sw.color; val new = color or (0xFF shl 24); if (old == new) return 0
        checkpoint(); sw.color = new; var n = 0
        for (o in doc.objs) {
            if (o.fillG == id) { val r = ColorOps.retarget(o.fill, o.fillG, id, old, new); if (r.first != o.fill) n++; o.fill = r.first; o.fillG = r.second }
            if (o.strokeG == id) { val r = ColorOps.retarget(o.stroke, o.strokeG, id, old, new); if (r.first != o.stroke) n++; o.stroke = r.first; o.strokeG = r.second }
        }
        changed(); return n
    }

    private fun recolorScope(): List<VObj> = (if (sel.isNotEmpty()) sel.toList() else doc.objs.filter { pickable(it) }).filter { it.kind != Kind.IMAGE }
    /** The colours used by the selection (or the whole page when nothing is selected), most used first. */
    fun usedColours(): List<Int> = ColorOps.distinct(recolorScope().flatMap { o -> listOfNotNull(o.fill, o.fill2, o.stroke) + o.ap.map { it.color } + (o.mesh?.toList() ?: emptyList()) }, 24)
    /** Apply [fn] to every colour of the selection (or the whole page). Returns how many objects were touched. */
    fun recolor(fn: (Int) -> Int): Int {
        val objs = recolorScope(); if (objs.isEmpty()) return 0
        checkpoint()
        for (o in objs) { o.fill = o.fill?.let(fn); o.fill2 = o.fill2?.let(fn); o.stroke = o.stroke?.let(fn); o.ap.forEach { it.color = fn(it.color) }; o.mesh?.let { m -> for (i in m.indices) m[i] = fn(m[i]) } }
        changed(); return objs.size
    }

    fun setFill(c: Int?) {
        if (tool == Tool.MESH && c != null) {
            val o = meshObj()
            if (o != null && o.mesh != null && meshV in 0 until o.meshR * o.meshC) { checkpoint(); o.mesh!![meshV] = c or (0xFF shl 24); changed(); return }
        }
        style.fill = c; editSel { it.fill = c }
    }
    fun setFill2(c: Int?, angle: Float? = null) { style.fill2 = c; editSel { it.fill2 = c; if (angle != null) it.gradAngle = angle } }
    fun setStroke(c: Int?) { style.stroke = c; editSel { it.stroke = c } }
    fun setStrokeW(w: Float) { style.strokeW = w; editSel { it.strokeW = w } }
    fun deleteSel() { if (sel.isEmpty()) return; checkpoint(); doc.objs.removeAll(sel.toSet()); sel.clear(); selNode = -1; changed() }
    fun duplicate(dx: Float = 5f, dy: Float = 5f, copies: Int = 1) {
        if (sel.isEmpty()) return; checkpoint()
        val src = doc.objs.filter { it in sel }; var last: List<VObj> = emptyList()
        for (k in 1..copies.coerceIn(1, 100)) {
            val gmap = HashMap<Int, Int>(); var next = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1
            val c = src.map { o -> o.copy().also { d -> d.transform(Matrix().apply { setTranslate(dx * k, dy * k) }); if (d.group != 0) d.group = gmap.getOrPut(d.group) { next++ } } }
            remapUids(c); doc.objs.addAll(c); last = c
        }
        sel.clear(); sel.addAll(last); changed()
    }

    // ---------- v0.21.0 helpers: smart guide targets, select next / previous, align to key, equal spacing, dimension, connector ----------
    private fun smartTargets(): List<VRect> {
        val out = ArrayList<VRect>(); out.add(VRect(0f, 0f, doc.w, doc.h))
        for (o in doc.objs) { if (o in sel || !o.visible || !pickable(o)) continue; val b = o.bounds(); if (!b.isEmpty && out.size < 400) out.add(VRect(b.left, b.top, b.right, b.bottom)) }
        return out
    }

    /** Select the next (dir > 0) or previous object in stacking order, wrapping round. */
    fun selectCycle(dir: Int) {
        val list = doc.objs.filter { pickable(it) }; if (list.isEmpty()) return
        val cur = if (sel.size >= 1) list.indexOf(sel.first()) else -1
        val ni = Layout.cycle(list.size, cur, dir); if (ni < 0) return
        selectOne(list[ni]); zoomIfOffscreen(list[ni])
    }
    private fun zoomIfOffscreen(o: VObj) {
        val b = o.bounds(); val l = scrX(b.centerX()); val t = scrY(b.centerY())
        if (l < 0 || t < 0 || l > width || t > height) { panX += width / 2f - l; panY += height / 2f - t; invalidate() }
    }

    /** Align the selection to its key object: the back-most (frontMost = false) or front-most selected object stays put. */
    fun alignKey(mode: Int, frontMost: Boolean) {
        val us = units(); if (us.size < 2) { status("Select two or more objects"); return }
        val order = us.sortedBy { u -> doc.objs.indexOf(u[0]) }; val key = if (frontMost) order.lastIndex else 0
        val mv = Layout.alignToKey(mode, order.map { u -> unitBounds(u).let { VRect(it.left, it.top, it.right, it.bottom) } }, key)
        checkpoint(); order.forEachIndexed { i, u -> moveUnit(u, mv[i][0], mv[i][1]) }; changed()
    }

    /** Fixed gap between neighbouring objects (the left-most / top-most one stays). */
    fun distributeSpacing(gap: Float, horizontal: Boolean) {
        val us = units(); if (us.size < 2) { status("Select two or more objects"); return }
        val mv = Layout.distributeSpacing(us.map { u -> unitBounds(u).let { VRect(it.left, it.top, it.right, it.bottom) } }, gap, horizontal, -1)
        checkpoint(); us.forEachIndexed { i, u -> moveUnit(u, mv[i][0], mv[i][1]) }; changed()
    }

    private fun lengthText(mm: Float): String {
        val v = mm / doc.uf()
        return java.lang.String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.') + " " + doc.unit
    }

    /** Drag from point A to point B: a dimension line with extension lines, end ticks and the measured length (grouped, editable text). */
    private fun dimensionUp() {
        val d = Dimension.build(sx0, sy0, cx, cy, dimOffset) ?: return
        checkpoint(); val gid = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1; val made = ArrayList<VObj>()
        for (l in d.lines) {
            val o = VObj(); o.closed = false; o.fill = null; o.fill2 = null; o.stroke = Color.BLACK; o.strokeW = 0.2f; o.cap = 2; o.join = 0
            o.layer = activeLayer.coerceIn(0, doc.layers.lastIndex); o.group = gid
            o.nodes = mutableListOf(Node(l[0], l[1]), Node(l[2], l[3])); made.add(o)
        }
        val t = VObj(Kind.TEXT); t.text = lengthText(d.length); t.size = 3.5f; t.fill = Color.BLACK; t.stroke = null; t.align = 1
        t.layer = activeLayer.coerceIn(0, doc.layers.lastIndex); t.group = gid; t.tRot = d.angle
        val w = t.textW(); val rad = Math.toRadians(d.angle.toDouble())
        t.tx = d.labelX - (Math.cos(rad) * w / 2.0).toFloat(); t.ty = d.labelY - (Math.sin(rad) * w / 2.0).toFloat()
        made.add(t); doc.objs.addAll(made); sel.clear(); sel.addAll(made); selNode = -1; changed()
    }

    /** Join the two selected objects with a line (or an elbow line) between their facing sides. A fixed line: it does not follow the objects when they move later. */
    fun connect(elbow: Boolean): Boolean {
        val us = units(); if (us.size != 2) { status("Select exactly two objects"); return false }
        val a = unitBounds(us[0]).let { VRect(it.left, it.top, it.right, it.bottom) }; val b = unitBounds(us[1]).let { VRect(it.left, it.top, it.right, it.bottom) }
        val pts = Connector.route(a, b, elbow)
        val o = newObj(); o.closed = false; o.fill = null; o.fill2 = null; if (o.stroke == null) o.stroke = Color.BLACK; if (o.strokeW < 0.2f) o.strokeW = 0.3f
        o.nodes = MutableList(pts.size / 2) { Node(pts[it * 2], pts[it * 2 + 1]) }
        commitNew(o); return true
    }
    /** A temporary document that contains just the selection (page = its bounds + 1 mm), used by "Export selection". */
    fun docOfSelection(): Doc? {
        val items = doc.objs.filter { it in sel }; if (items.isEmpty()) return null
        val b = RectF(items[0].bounds()); items.forEach { b.union(it.bounds()) }
        if (b.width() < 0.1f || b.height() < 0.1f) return null
        b.inset(-1f, -1f)
        val d = Doc(); d.w = b.width(); d.h = b.height(); d.unit = doc.unit; d.grid = doc.grid
        d.layers.clear(); doc.layers.forEach { d.layers.add(Layer(it.name, it.visible, false, it.opacity)) }
        val m = Matrix().apply { setTranslate(-b.left, -b.top) }
        items.forEach { o -> val c = o.copy(); c.transform(m); d.objs.add(c) }
        return d
    }

    /** Make [count] copies; copy k is offset by k*(dx,dy), turned by k*rot about the selection centre and scaled by sizeK^k. */
    fun stepRepeat(count: Int, dx: Float, dy: Float, rot: Float, sizeK: Float) {
        val items = doc.objs.filter { it in sel }; val b = selBounds() ?: return
        if (items.isEmpty() || sizeK <= 0f) return
        checkpoint()
        val cx0 = b.centerX(); val cy0 = b.centerY(); val made = ArrayList<VObj>(); var next = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1
        for (k in 1..count) {
            val s = Math.pow(sizeK.toDouble(), k.toDouble()).toFloat()
            val m = Matrix(); m.setScale(s, s, cx0, cy0); m.postRotate(rot * k, cx0, cy0); m.postTranslate(dx * k, dy * k)
            val gmap = HashMap<Int, Int>()
            val batch = ArrayList<VObj>()
            for (o in items) { val c = o.copy(); c.transform(m); if (c.group != 0) c.group = gmap.getOrPut(c.group) { next++ }; batch.add(c) }
            remapUids(batch, made); made.addAll(batch)
        }
        doc.objs.addAll(made); sel.clear(); sel.addAll(made); selNode = -1; changed()
    }

    /** Apply a saved style to the selection (toSel) and make it the default for new shapes. */
    fun applyStyle(src: VObj, toSel: Boolean) {
        if (toSel && sel.isNotEmpty()) { checkpoint(); sel.forEach { copyStyle(src, it) } }
        copyStyle(src, style); changed()
    }

    // ---------- groups ----------
    private fun addGroupMates() {
        val ids = sel.filter { it.group != 0 }.map { it.group }.toSet(); if (ids.isEmpty()) return
        for (o in doc.objs) if (o.group in ids && o !in sel && pickable(o)) sel.add(o)
    }

    fun selectOne(o: VObj) { sel.clear(); sel.add(o); addGroupMates(); selNode = -1; changed() }

    fun group() {
        if (sel.size < 2) return; checkpoint()
        val id = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1
        val items = doc.objs.filter { it in sel }; val top = doc.objs.indexOf(items.last())
        items.forEach { it.group = id }
        doc.objs.removeAll(items.toSet()); doc.objs.addAll((top + 1 - items.size).coerceIn(0, doc.objs.size), items)
        changed()
    }

    fun ungroup() {
        val g = sel.filter { it.group != 0 }; if (g.isEmpty()) return
        checkpoint(); g.forEach { it.group = 0 }; changed()
    }

    // ---------- copy / cut / paste ----------
    fun copySel() { if (sel.isEmpty()) return; clip = doc.objs.filter { it in sel }.map { it.copy() }; pasteCount = 0 }
    fun cutSel() { if (sel.isEmpty()) return; copySel(); deleteSel() }
    fun paste(inPlace: Boolean) {
        if (clip.isEmpty()) return; checkpoint(); pasteCount++
        val d = if (inPlace) 0f else 5f * pasteCount
        val gmap = HashMap<Int, Int>(); var next = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1
        val made = clip.map { src ->
            val c = src.copy(); c.transform(Matrix().apply { setTranslate(d, d) }); c.layer = activeLayer.coerceIn(0, doc.layers.lastIndex)
            if (c.group != 0) c.group = gmap.getOrPut(c.group) { next++ }
            c
        }
        remapUids(made)
        doc.objs.addAll(made); sel.clear(); sel.addAll(made); selNode = -1; changed()
    }

    // ---------- align / distribute (a group moves as one unit) ----------
    private fun units(): List<List<VObj>> {
        val seen = HashSet<Int>(); val out = ArrayList<List<VObj>>()
        for (o in sel) { if (o.group == 0) out.add(listOf(o)) else if (seen.add(o.group)) out.add(sel.filter { it.group == o.group }) }
        return out
    }
    private fun unitBounds(u: List<VObj>): RectF { val r = RectF(u[0].bounds()); for (i in 1 until u.size) r.union(u[i].bounds()); return r }
    private fun moveUnit(u: List<VObj>, dx: Float, dy: Float) { if (dx == 0f && dy == 0f) return; val m = Matrix().apply { setTranslate(dx, dy) }; u.forEach { it.transform(m) } }

    /** mode: 0 left, 1 centre horizontally, 2 right, 3 top, 4 centre vertically, 5 bottom. */
    fun align(mode: Int, toPage: Boolean) {
        val us = units(); if (us.isEmpty() || (!toPage && us.size < 2)) return
        val ref = if (toPage) RectF(0f, 0f, doc.w, doc.h) else RectF(unitBounds(us[0])).also { r -> us.forEach { r.union(unitBounds(it)) } }
        checkpoint()
        for (u in us) {
            val b = unitBounds(u)
            when (mode) {
                0 -> moveUnit(u, ref.left - b.left, 0f); 1 -> moveUnit(u, ref.centerX() - b.centerX(), 0f); 2 -> moveUnit(u, ref.right - b.right, 0f)
                3 -> moveUnit(u, 0f, ref.top - b.top); 4 -> moveUnit(u, 0f, ref.centerY() - b.centerY()); else -> moveUnit(u, 0f, ref.bottom - b.bottom)
            }
        }
        changed()
    }

    /** mode: 0 equal horizontal gaps, 1 equal vertical gaps, 2 equal horizontal centres, 3 equal vertical centres (needs 3+ objects). */
    fun distribute(mode: Int) {
        val us = units(); if (us.size < 3) return; checkpoint()
        val horiz = mode == 0 || mode == 2; val gaps = mode < 2
        val sorted = us.sortedBy { val b = unitBounds(it); if (horiz) b.centerX() else b.centerY() }
        val bs = sorted.map { unitBounds(it) }
        if (gaps) {
            val first = if (horiz) bs.first().left else bs.first().top; val last = if (horiz) bs.last().right else bs.last().bottom
            var total = 0f; bs.forEach { total += if (horiz) it.width() else it.height() }
            val gap = (last - first - total) / (sorted.size - 1); var pos = first
            for ((i, u) in sorted.withIndex()) {
                val b = bs[i]; val size = if (horiz) b.width() else b.height()
                if (horiz) moveUnit(u, pos - b.left, 0f) else moveUnit(u, 0f, pos - b.top)
                pos += size + gap
            }
        } else {
            val c0 = if (horiz) bs.first().centerX() else bs.first().centerY(); val c1 = if (horiz) bs.last().centerX() else bs.last().centerY()
            for ((i, u) in sorted.withIndex()) {
                val b = bs[i]; val target = c0 + (c1 - c0) * i / (sorted.size - 1); val cur = if (horiz) b.centerX() else b.centerY()
                if (horiz) moveUnit(u, target - cur, 0f) else moveUnit(u, 0f, target - cur)
            }
        }
        changed()
    }

    // ---------- combine / break apart / shape operations ----------
    /** Replace [old] by [new] at the position of the back-most old object and select the new ones. */
    private fun replace(old: List<VObj>, new: List<VObj>) {
        val at = old.minOf { doc.objs.indexOf(it) }
        doc.objs.removeAll(old.toSet()); doc.objs.addAll(at.coerceIn(0, doc.objs.size), new)
        sel.clear(); sel.addAll(new); selNode = -1; changed()
    }

    /** Combine: the back-most shape keeps its style, the others become extra contours (overlaps turn into holes, even-odd). */
    fun combine() {
        val items = doc.objs.filter { it in sel && it.kind == Kind.PATH && it.nodes.size >= 2 }
        if (items.size < 2) return; checkpoint()
        val base = items.first().copy(); base.group = 0
        for (o in items.drop(1)) { base.holes.add(SubPath(o.nodes.map { it.copy() }.toMutableList(), o.closed)); o.holes.forEach { base.holes.add(it.copy()) } }
        if (base.fill == null) base.fill = style.fill
        replace(items, listOf(base))
    }

    fun breakApart() {
        val items = doc.objs.filter { it in sel && it.kind == Kind.PATH && it.holes.isNotEmpty() }; if (items.isEmpty()) return
        checkpoint(); val made = ArrayList<VObj>()
        for (o in items) {
            val main = o.copy(); main.holes = mutableListOf(); main.group = 0; made.add(main)
            for (h in o.holes) { val p = o.copy(); p.holes = mutableListOf(); p.group = 0; p.nodes = h.nodes.map { it.copy() }.toMutableList(); p.closed = h.closed; made.add(p) }
        }
        replace(items, made)
    }

    private fun closedSel(): List<VObj> = doc.objs.filter { it in sel && it.kind == Kind.PATH && it.closed && it.nodes.size >= 3 }

    /** Turns a boolean result into shapes: outer contours become shapes, contours nested one level deeper become their holes. */
    private fun polysToObjs(res: Path, proto: VObj): List<VObj> {
        val pm = PathMeasure(res, false); val polys = ArrayList<List<PointF>>()
        do {
            val len = pm.length; if (len < 0.3f) continue
            val n = max(12, min(2500, (len / 0.25f).toInt())); val pos = FloatArray(2)
            val pts = List(n) { k -> pm.getPosTan(len * k / n, pos, null); PointF(pos[0], pos[1]) }
            val s = Geo.rdp(pts, 0.02f); if (s.size >= 3) polys.add(s)
        } while (pm.nextContour())
        if (polys.isEmpty()) return emptyList()
        fun area(p: List<PointF>): Float { var a = 0f; for (i in p.indices) { val q = p[(i + 1) % p.size]; a += p[i].x * q.y - q.x * p[i].y }; return abs(a) / 2f }
        val depth = IntArray(polys.size) { i -> polys.indices.count { j -> j != i && Geo.inPoly(polys[j], polys[i][0].x, polys[i][0].y) } }
        val outers = polys.indices.filter { depth[it] % 2 == 0 }
        val made = HashMap<Int, VObj>()
        for (i in outers) made[i] = proto.copy().also { o ->
            o.nodes = polys[i].map { Node(it.x, it.y) }.toMutableList(); o.closed = true; o.holes = mutableListOf(); o.group = 0
            o.mesh = null; o.meshPos = null; o.meshH = null; o.wpos = null; o.wval = null
        }
        for (h in polys.indices.filter { depth[it] % 2 == 1 }) {
            val owner = outers.filter { depth[it] == depth[h] - 1 && Geo.inPoly(polys[it], polys[h][0].x, polys[h][0].y) }.minByOrNull { area(polys[it]) } ?: continue
            made[owner]?.holes?.add(SubPath(polys[h].map { Node(it.x, it.y) }.toMutableList(), true))
        }
        return outers.mapNotNull { made[it] }
    }

    private fun boolAll(op: Path.Op) {
        val items = closedSel(); if (items.size < 2) return
        var acc = Path(items[0].path())
        for (o in items.drop(1)) { val r = Path(); if (!r.op(acc, o.path(), op)) return; acc = r }
        val made = polysToObjs(acc, items.first())
        checkpoint(); if (made.isEmpty()) { doc.objs.removeAll(items.toSet()); sel.clear(); changed() } else replace(items, made)
    }

    /** Weld: merge all selected shapes into one outline (style of the back-most shape). */
    fun weld() = boolAll(Path.Op.UNION)
    /** Intersect: keep only the area shared by all selected shapes. */
    fun intersect() = boolAll(Path.Op.INTERSECT)
    /** Exclude: keep the areas covered by an odd number of shapes (overlaps become holes). */
    fun exclude() = boolAll(Path.Op.XOR)

    /** Trim: the front-most selected shape cuts away its overlap from the others; keepCutter = false also removes it. */
    fun trim(keepCutter: Boolean) {
        val items = closedSel(); if (items.size < 2) return
        val cutter = items.last(); val targets = items.dropLast(1); val made = ArrayList<VObj>()
        for (t in targets) { val r = Path(); if (r.op(t.path(), cutter.path(), Path.Op.DIFFERENCE)) made.addAll(polysToObjs(r, t)) }
        checkpoint()
        val old = if (keepCutter) targets else items
        if (made.isEmpty()) { doc.objs.removeAll(old.toSet()); sel.clear(); changed() } else replace(old, made)
    }

    fun selectAll() { sel.clear(); sel.addAll(doc.objs.filter { pickable(it) }); changed() }
    private fun sigOf(o: VObj) = SelectOps.Sig(o.fill, o.stroke, o.strokeW, o.alpha, o.kind.ordinal, o.layer)
    private fun setSelection(list: List<VObj>): Int { sel.clear(); sel.addAll(list); selNode = -1; changed(); return list.size }
    /** Select every object that matches the first selected one under [mode]. [tolPct] is the colour tolerance in percent. Returns the count, -1 if nothing is selected. */
    fun selectSame(mode: SelectOps.Mode, tolPct: Float): Int {
        val ref = sel.firstOrNull() ?: return -1
        val pool = doc.objs.filter { pickable(it) }
        val hits = SelectOps.selectSame(pool.map { sigOf(it) }, sigOf(ref), mode, tolPct / 100f)
        return setSelection(hits.map { pool[it] })
    }
    /** Select every object whose fill or outline is within [tolPct] percent of [colour]. */
    fun selectByColour(colour: Int, tolPct: Float): Int {
        val pool = doc.objs.filter { pickable(it) }
        return setSelection(SelectOps.selectByColour(pool.map { sigOf(it) }, colour, tolPct / 100f).map { pool[it] })
    }
    fun invertSelection(): Int {
        val pool = doc.objs.filter { pickable(it) }
        return setSelection(SelectOps.invert(pool.size, pool.indices.filter { pool[it] in sel }).map { pool[it] })
    }
    fun selectActiveLayer(): Int = setSelection(doc.objs.filter { pickable(it) && it.layer == activeLayer })
    fun matrixSel(build: (RectF) -> Matrix) { val b = selBounds() ?: return; checkpoint(); transformSel(build(b)); changed() }
    fun flipH() = matrixSel { Matrix().apply { setScale(-1f, 1f, it.centerX(), it.centerY()) } }
    fun flipV() = matrixSel { Matrix().apply { setScale(1f, -1f, it.centerX(), it.centerY()) } }
    fun rotate(deg: Float) = matrixSel { Matrix().apply { setRotate(deg, it.centerX(), it.centerY()) } }
    fun skew(axDeg: Float, ayDeg: Float) = matrixSel { Matrix().apply { setSkew(tan(Math.toRadians(axDeg.toDouble())).toFloat(), tan(Math.toRadians(ayDeg.toDouble())).toFloat(), it.centerX(), it.centerY()) } }
    fun setBounds(x: Float, y: Float, w: Float, h: Float) {
        val b = selBounds() ?: return; if (w <= 0f || h <= 0f) return
        checkpoint(); transformSel(Matrix().apply { setRectToRect(b, RectF(x, y, x + w, y + h), Matrix.ScaleToFit.FILL) }); changed()
    }
    fun order(front: Boolean, step: Boolean) {
        if (sel.isEmpty()) return; checkpoint()
        val items = doc.objs.filter { it in sel }
        if (!step) { doc.objs.removeAll(items.toSet()); if (front) doc.objs.addAll(items) else doc.objs.addAll(0, items) }
        else if (front) { for (o in items.reversed()) { val i = doc.objs.indexOf(o); if (i < doc.objs.size - 1 && doc.objs[i + 1] !in sel) java.util.Collections.swap(doc.objs, i, i + 1) } }
        else { for (o in items) { val i = doc.objs.indexOf(o); if (i > 0 && doc.objs[i - 1] !in sel) java.util.Collections.swap(doc.objs, i, i - 1) } }
        changed()
    }

    fun attachTextToPath() {
        val t = sel.firstOrNull { it.kind == Kind.TEXT }; val p = sel.firstOrNull { it.kind == Kind.PATH } ?: return
        if (t == null) return
        checkpoint(); t.onPath = true; t.nodes = p.nodes.map { it.copy() }.toMutableList(); t.closed = p.closed; changed()
    }
    /** The first selected text that can be warped (not text on a path). */
    fun warpTarget(): VObj? = doc.objs.firstOrNull { it in sel && it.kind == Kind.TEXT && !it.onPath && it.text.isNotBlank() }

    /** Live change while the warp dialog is open: no undo step yet. */
    fun warpLive(o: VObj, type: Int, amt: Float) { o.warp = type; o.warpAmt = amt; changed() }

    /** The warp dialog was applied: [type] / [amt] are final, [oldType] / [oldAmt] the values before. One undo step. */
    fun warpCommit(o: VObj, type: Int, amt: Float, oldType: Int, oldAmt: Float) {
        o.warp = oldType; o.warpAmt = oldAmt; checkpoint(); o.warp = type; o.warpAmt = amt; changed()
    }

    fun detachText() { sel.filter { it.kind == Kind.TEXT && it.onPath }.let { if (it.isNotEmpty()) { checkpoint(); it.forEach { t -> t.onPath = false; t.nodes.clear() }; changed() } } }

    /** Place imported shapes: kept where they are if they fit on the page, otherwise scaled down (if needed) and centred. */
    fun importObjects(objs: List<VObj>) {
        if (objs.isEmpty()) return
        val b = RectF(objs[0].bounds()); objs.forEach { b.union(it.bounds()) }
        val m = Matrix(); val page = RectF(0f, 0f, doc.w, doc.h)
        if (!page.contains(b) && b.width() > 0f && b.height() > 0f) {
            val s = if (b.width() > doc.w || b.height() > doc.h) min(doc.w * 0.9f / b.width(), doc.h * 0.9f / b.height()) else 1f
            m.setScale(s, s, b.left, b.top)
            val nb = RectF(); m.mapRect(nb, b)
            m.postTranslate((doc.w - nb.width()) / 2 - nb.left, (doc.h - nb.height()) / 2 - nb.top)
        }
        checkpoint()
        val k = m.mapRadius(1f)
        objs.forEach { it.transform(m); it.fRot = 0f; it.strokeW *= k; it.wval?.let { w -> for (q in w.indices) w[q] *= k }; it.layer = activeLayer.coerceIn(0, doc.layers.lastIndex); doc.objs.add(it) }
        sel.clear(); sel.addAll(objs); selNode = -1; changed()
    }

    fun importImage(bmp: Bitmap) {
        checkpoint()
        doc.layers.add(Layer("Reference", true, true, 0.5f)); val ri = doc.layers.lastIndex
        doc.layers.add(Layer("Trace")); activeLayer = doc.layers.lastIndex
        val o = VObj(Kind.IMAGE); o.bmp = bmp; o.layer = ri
        val s = min(doc.w / bmp.width, doc.h / bmp.height) * 0.9f; val w = bmp.width * s; val h = bmp.height * s
        o.rect = RectF((doc.w - w) / 2, (doc.h - h) / 2, (doc.w + w) / 2, (doc.h + h) / 2)
        doc.objs.add(0, o); sel.clear(); changed()
    }

    // ---------- Transparency masks ----------
    fun transFountain(a1: Float, a2: Float, angle: Float) = editSel { it.tMode = 1; it.tA1 = a1.coerceIn(0f, 1f); it.tA2 = a2.coerceIn(0f, 1f); it.tAngle = angle }
    fun transPattern(idx: Int, a1: Float, a2: Float, tile: Float) = editSel { it.tMode = 2; it.tPat = idx; it.tA1 = a1.coerceIn(0f, 1f); it.tA2 = a2.coerceIn(0f, 1f); it.tTile = max(tile, 0.5f) }
    fun transPatternImage(bmp: Bitmap, a1: Float, a2: Float, tile: Float) = editSel { it.tMode = 2; it.tPat = -1; it.tBmp = bmp; it.tA1 = a1.coerceIn(0f, 1f); it.tA2 = a2.coerceIn(0f, 1f); it.tTile = max(tile, 0.5f) }
    fun transClear() = editSel { it.tMode = 0 }

    // ---------- Lasso fill: tap a region to fill it, or drag a loop ----------
    private fun unionOf(list: List<VObj>): Path? {
        if (list.isEmpty()) return null
        var acc = Path(list[0].path())
        for (o in list.drop(1)) { val r = Path(); if (!r.op(acc, o.path(), Path.Op.UNION)) return null; acc = r }
        return acc
    }

    private fun containsPt(o: VObj, x: Float, y: Float): Boolean {
        val sp = Path(); o.path().transform(Matrix().apply { setScale(100f, 100f) }, sp)
        val rg = Region(); rg.setPath(sp, Region(-400000, -400000, 400000, 400000))
        return rg.contains((x * 100).toInt(), (y * 100).toInt())
    }

    private fun lassoProto(): VObj = newObj().also { it.stroke = null; if (it.fill == null) it.fill = 0xFF3A86FF.toInt() }

    private fun addFills(made: List<VObj>) {
        if (made.isEmpty()) return
        checkpoint(); made.forEach { it.layer = activeLayer.coerceIn(0, doc.layers.lastIndex); doc.objs.add(it) }
        sel.clear(); sel.addAll(made); selNode = -1; changed()
    }

    /** Drag a loop: fills it (mode 2), only where shapes are (mode 0) or only the gaps between shapes (mode 1). */
    private fun finishLasso() {
        if (fh.size < 4) return
        val pts = Geo.rdp(fh, freehandEps / scale); if (pts.size < 3) return
        if (lassoMode == 2) { val o = lassoProto(); o.closed = true; o.nodes = Geo.smooth(pts, true); addFills(listOf(o)); return }
        val lasso = Path().apply { moveTo(pts[0].x, pts[0].y); for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y); close() }
        val u = unionOf(doc.objs.filter { pickable(it) && it.kind == Kind.PATH && it.closed && it.nodes.size >= 3 })
        val res = Path()
        val ok = if (lassoMode == 0) { if (u == null) return; res.op(lasso, u, Path.Op.INTERSECT) }
            else { if (u == null) { res.set(lasso); true } else res.op(lasso, u, Path.Op.DIFFERENCE) }
        if (ok) addFills(polysToObjs(res, lassoProto()))
    }

    /** Tap: fill the region (face) under the finger that is bounded by the outlines of the overlapping closed shapes. */
    private fun smartFill(x: Float, y: Float) {
        val shapes = doc.objs.filter { pickable(it) && it.kind == Kind.PATH && it.closed && it.nodes.size >= 3 }
        val inside = shapes.filter { containsPt(it, x, y) }
        if (inside.isEmpty()) { status("No closed shape here"); return }
        var face = Path(inside[0].path())
        for (s in inside.drop(1)) { val r = Path(); if (!r.op(face, s.path(), Path.Op.INTERSECT)) return; face = r }
        unionOf(shapes.filter { it !in inside })?.let { u -> val r = Path(); if (r.op(face, u, Path.Op.DIFFERENCE)) face = r }
        val made = polysToObjs(face, lassoProto()).filter { containsPt(it, x, y) }
        if (made.isEmpty()) { status("No region found"); return }
        addFills(listOf(made[0]))
    }

    /** Convert the selected text into shapes (glyph outlines become fine polylines; counters become real holes). */
    fun textToCurves(): Boolean {
        val texts = doc.objs.filter { it in sel && it.kind == Kind.TEXT && !it.onPath && it.text.isNotBlank() }
        if (texts.isEmpty()) return false
        checkpoint(); val newSel = ArrayList<VObj>(); var next = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1
        for (t in texts) {
            val all = Path()
            if (t.warped) all.addPath(t.warpPath())     // the warped outline (already rotated)
            else {
                val pt = t.textPaint().apply { textAlign = Paint.Align.LEFT }
                val w = t.textW()
                t.lines().forEachIndexed { i, s ->
                    val lw = pt.measureText(s)
                    val x = when (t.align) { 1 -> t.tx + (w - lw) / 2; 2 -> t.tx + w - lw; else -> t.tx }
                    val tp = Path(); pt.getTextPath(s, 0, s.length, x, t.ty + i * t.size * t.leading, tp); all.addPath(tp)
                }
                if (t.tRot != 0f) all.transform(Matrix().apply { setRotate(t.tRot, t.tx, t.ty) })
            }
            val proto = t.copy().also { it.kind = Kind.PATH; it.text = ""; it.holes = mutableListOf(); it.stroke = null; it.group = 0; it.tRot = 0f; it.onPath = false; it.warp = 0 }
            val made = polysToObjs(all, proto); if (made.isEmpty()) continue
            if (made.size > 1) { made.forEach { it.group = next }; next++ }
            val at = doc.objs.indexOf(t); doc.objs.removeAt(at); doc.objs.addAll(at, made); newSel.addAll(made)
        }
        sel.clear(); sel.addAll(newSel); selNode = -1; changed()
        return true
    }

    // ---------- put inside a shape (live clip), blend along a path, trace, symbols, pressure pen ----------
    private fun remapUids(batch: List<VObj>, extra: List<VObj> = emptyList()) {
        var next = maxOf(doc.objs.maxOfOrNull { it.uid } ?: 0, extra.maxOfOrNull { it.uid } ?: 0, batch.maxOfOrNull { it.uid } ?: 0) + 1
        val map = HashMap<Int, Int>()
        for (c in batch) if (c.uid != 0) { map[c.uid] = next; c.uid = next; next++ }
        for (c in batch) if (c.clipUid != 0) map[c.clipUid]?.let { c.clipUid = it }
    }

    /** The top-most selected closed shape becomes a frame; everything else selected is drawn clipped to it (and grouped with it). */
    fun putInside(): Boolean {
        val items = doc.objs.filter { it in sel }
        val cont = items.lastOrNull { it.kind == Kind.PATH && it.closed && it.nodes.size >= 3 } ?: return false
        if (items.size < 2) return false
        checkpoint()
        if (cont.uid == 0) cont.uid = (doc.objs.maxOfOrNull { it.uid } ?: 0) + 1
        val gid = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1
        for (o in items) { if (o !== cont) o.clipUid = cont.uid; o.group = gid }
        doc.objs.remove(cont)
        val at = items.filter { it !== cont }.minOf { doc.objs.indexOf(it) }
        doc.objs.add(at.coerceIn(0, doc.objs.size), cont)      // frame sits behind its contents
        changed(); return true
    }

    /** Remove the clip from the selected contents (or from all contents of a selected frame) and ungroup them. */
    fun releaseClip() {
        val ids = sel.filter { it.uid != 0 }.map { it.uid }.toSet()
        val targets = doc.objs.filter { it.clipUid != 0 && (it in sel || it.clipUid in ids) }
        if (targets.isEmpty()) return
        checkpoint()
        val gids = targets.map { it.group }.filter { it != 0 }.toSet()
        targets.forEach { it.clipUid = 0 }
        doc.objs.forEach { if (it.group in gids) it.group = 0 }
        changed()
    }

    /** Blend two shapes with the steps spread along the selected open path (the guide), optionally turning with the path. */
    fun blendAlongPath(steps: Int, rotate: Boolean): Boolean {
        val ps = doc.objs.filter { it in sel && it.kind == Kind.PATH && it.nodes.size >= 2 }
        val guide = ps.firstOrNull { !it.closed } ?: return false
        val others = ps.filter { it !== guide }; if (others.size < 2) return false
        val a = others[0]; val b = others[1]
        val n = 64; val pa = Geo.flatten(a.path(), 1f); val pb = Geo.flatten(b.path(), 1f)
        if (pa.size < 2 || pb.size < 2) return false
        val pm = PathMeasure(guide.path(), false); val len = pm.length; if (len <= 0f) return false
        checkpoint()
        fun at(l: List<PointF>, i: Int): PointF = l[(i * (l.size - 1)) / (n - 1)]
        val both = a.closed && b.closed; val ins = doc.objs.indexOf(a) + 1; val made = mutableListOf<VObj>()
        val pos = FloatArray(2); val tan = FloatArray(2)
        for (k in 1..steps) {
            val t = k.toFloat() / (steps + 1)
            pm.getPosTan(len * t, pos, tan)
            val raw = List(n) { i -> val p = at(pa, i); val q = at(pb, i); PointF(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t) }
            val cx0 = (raw.minOf { it.x } + raw.maxOf { it.x }) / 2f; val cy0 = (raw.minOf { it.y } + raw.maxOf { it.y }) / 2f
            val ang = if (rotate) Math.toDegrees(atan2(tan[1].toDouble(), tan[0].toDouble())).toFloat() else 0f
            val mt = Matrix().apply { setTranslate(pos[0] - cx0, pos[1] - cy0); if (rotate) postRotate(ang, pos[0], pos[1]) }
            val arr = FloatArray(n * 2); for (i in 0 until n) { arr[i * 2] = raw[i].x; arr[i * 2 + 1] = raw[i].y }
            mt.mapPoints(arr)
            val pts = List(n) { PointF(arr[it * 2], arr[it * 2 + 1]) }
            val o = a.copy(); o.shadow = false; o.group = 0; o.uid = 0; o.clipUid = 0; o.holes = mutableListOf(); o.closed = both
            o.nodes = Geo.smooth(Geo.rdp(pts, 0.05f).let { if (it.size < 3) pts else it }, both)
            val fa = a.fill; val fb = b.fill; o.fill = if (fa != null && fb != null) lerpColor(fa, fb, t) else fa
            val sa = a.stroke; val sb2 = b.stroke; o.stroke = if (sa != null && sb2 != null) lerpColor(sa, sb2, t) else sa
            o.strokeW = a.strokeW + (b.strokeW - a.strokeW) * t; made.add(o)
        }
        doc.objs.addAll(ins.coerceIn(0, doc.objs.size), made); changed(); return true
    }

    // ---------- live trace preview ----------
    fun traceTarget(): VObj? = sel.firstOrNull { it.kind == Kind.IMAGE && it.bmp != null } ?: doc.objs.lastOrNull { it.kind == Kind.IMAGE && it.bmp != null }

    private fun coverPath(img: VObj?): Path? {
        if (img == null) return null
        val p = Path(); p.addRect(img.rect, Path.Direction.CW)
        if (img.tRot != 0f) p.transform(Matrix().apply { setRotate(img.tRot, img.rect.centerX(), img.rect.centerY()) })
        return p
    }

    private fun addPoly(p: Path, pts: List<PointF>) { if (pts.size < 3) return; p.moveTo(pts[0].x, pts[0].y); for (i in 1 until pts.size) p.lineTo(pts[i].x, pts[i].y); p.close() }

    fun setPreviewOutline(levels: List<Trace.Level>, hide: VObj?) {
        val items = ArrayList<PrevItem>()
        for (lv in levels) {
            val p = Path(); p.fillType = Path.FillType.EVEN_ODD
            for (sh in lv.shapes) { addPoly(p, sh.outer); sh.holes.forEach { addPoly(p, it) } }
            items.add(PrevItem(p, lv.color, 0f))
        }
        tracePrev = items; traceCover = coverPath(hide); invalidate()
    }

    fun setPreviewCenter(c: Trace.Center, hide: VObj?) {
        val p = Path()
        for (l in c.lines) { if (l.pts.size < 2) continue; p.moveTo(l.pts[0].x, l.pts[0].y); for (i in 1 until l.pts.size) p.lineTo(l.pts[i].x, l.pts[i].y) }
        tracePrev = listOf(PrevItem(p, Color.BLACK, c.widthMm)); traceCover = coverPath(hide); invalidate()
    }

    fun clearTracePreview() { tracePrev = emptyList(); traceCover = null; invalidate() }

    /** Centerline trace into open stroked paths (single colour). Returns the number of lines, -1 if there is no image. */
    fun traceCenterline(thresholdPct: Int, detail: Int, eps: Float, minLen: Float, smooth: Boolean, invert: Boolean): Int {
        val img = traceTarget() ?: return -1
        val res = Trace.centerline(img.bmp!!, img.rect, img.tRot, thresholdPct, eps, minLen, invert, detail)
        val made = ArrayList<VObj>(); val gid = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1
        for (l in res.lines) {
            if (l.pts.size < 2) continue
            val o = newObj(); o.fill = null; o.fill2 = null; o.stroke = Color.BLACK; o.strokeW = res.widthMm; o.cap = 0; o.join = 0; o.closed = false; o.group = gid
            o.nodes = if (smooth) Geo.smooth(l.pts, false) else l.pts.map { Node(it.x, it.y) }.toMutableList()
            made.add(o)
        }
        if (made.isEmpty()) return 0
        if (made.size == 1) made[0].group = 0
        checkpoint(); doc.objs.addAll(made); sel.clear(); sel.addAll(made); selNode = -1; changed()
        return made.size
    }

    /** Trace the selected image (or the top-most image in the document) into vector shapes. Returns the shape count, -1 if there is no image. */
    fun traceImage(thresholdPct: Int, levels: Int, detail: Int, eps: Float, minArea: Float, smooth: Boolean, invert: Boolean): Int {
        val img = traceTarget() ?: return -1
        return commitLevels(Trace.run(img.bmp!!, img.rect, img.tRot, thresholdPct, levels, eps, minArea, invert, detail), smooth)
    }

    /** Full-colour trace of the selected image into stacked coloured shapes. Returns the shape count, -1 if there is no image. */
    fun traceColors(colors: Int, detail: Int, eps: Float, minArea: Float, smooth: Boolean, skipMain: Boolean): Int {
        val img = traceTarget() ?: return -1
        return commitLevels(Trace.runColors(img.bmp!!, img.rect, img.tRot, colors, eps, minArea, skipMain, detail), smooth)
    }

    private fun commitLevels(res: List<Trace.Level>, smooth: Boolean): Int {
        val made = ArrayList<VObj>(); val gid = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1
        fun nodesOf(p: List<PointF>) = if (smooth) Geo.smooth(p, true) else p.map { Node(it.x, it.y) }.toMutableList()
        for (lv in res) for (sh in lv.shapes) {
            val o = newObj(); o.stroke = null; o.fill = lv.color; o.fill2 = null; o.closed = true; o.group = gid
            o.nodes = nodesOf(sh.outer); sh.holes.forEach { o.holes.add(SubPath(nodesOf(it), true)) }
            made.add(o)
        }
        if (made.isEmpty()) return 0
        if (made.size == 1) made[0].group = 0
        checkpoint(); doc.objs.addAll(made); sel.clear(); sel.addAll(made); selNode = -1; changed()
        return made.size
    }

    /** Insert objects (for example a saved symbol) centred in the visible canvas, on the active layer, with fresh group / frame ids. */
    fun insertObjects(objs: List<VObj>) {
        if (objs.isEmpty()) return
        val b = RectF(objs[0].bounds()); objs.forEach { b.union(it.bounds()) }
        val rh = rulerPx; val m = Matrix().apply { setTranslate(docX((width + rh) / 2f) - b.centerX(), docY((height + rh) / 2f) - b.centerY()) }
        checkpoint()
        val made = objs.map { it.copy() }
        made.forEach { it.transform(m); it.layer = activeLayer.coerceIn(0, doc.layers.lastIndex) }
        val gmap = HashMap<Int, Int>(); var next = (doc.objs.maxOfOrNull { it.group } ?: 0) + 1
        made.forEach { if (it.group != 0) it.group = gmap.getOrPut(it.group) { next++ } }
        remapUids(made)
        doc.objs.addAll(made); sel.clear(); sel.addAll(made); selNode = -1; changed()
    }

    /** Stylus freehand: a filled outline whose width follows the pen pressure (round caps). */
    private fun finishPressure() {
        val pts = ArrayList<PointF>(); val ps = ArrayList<Float>()
        for (i in fh.indices) if (pts.isEmpty() || hypot(fh[i].x - pts.last().x, fh[i].y - pts.last().y) >= 0.4f) { pts.add(fh[i]); ps.add(fhP[i]) }
        if (pts.size < 2) return
        val last = pts.size - 1
        val maxW = max(style.strokeW, 0.3f) * 6f
        val half = FloatArray(pts.size) { i -> val sp = (ps[max(0, i - 1)] + ps[i] + ps[min(last, i + 1)]) / 3f; maxW * (0.15f + 0.85f * sp.coerceIn(0f, 1f)) / 2f }
        val left = ArrayList<PointF>(); val right = ArrayList<PointF>(); val nxs = FloatArray(pts.size); val nys = FloatArray(pts.size)
        for (i in pts.indices) {
            val a = pts[max(0, i - 1)]; val b = pts[min(last, i + 1)]
            var dx = b.x - a.x; var dy = b.y - a.y; val l = hypot(dx, dy)
            if (l < 1e-6f) { dx = 1f; dy = 0f } else { dx /= l; dy /= l }
            nxs[i] = -dy; nys[i] = dx
            left.add(PointF(pts[i].x + nxs[i] * half[i], pts[i].y + nys[i] * half[i])); right.add(PointF(pts[i].x - nxs[i] * half[i], pts[i].y - nys[i] * half[i]))
        }
        val outline = ArrayList<PointF>(left)
        // end cap (left -> right around the front), then back along the right side, then the start cap
        val ex = nys[last]; val ey = -nxs[last]            // forward direction at the end
        for (k in 1..4) { val th = Math.PI * k / 5; val c = Math.cos(th).toFloat(); val s = Math.sin(th).toFloat()
            outline.add(PointF(pts[last].x + half[last] * (c * nxs[last] + s * ex), pts[last].y + half[last] * (c * nys[last] + s * ey))) }
        for (i in last downTo 0) outline.add(right[i])
        val sx = -nys[0]; val sy = nxs[0]                  // backward direction at the start
        for (k in 1..4) { val th = Math.PI * k / 5; val c = Math.cos(th).toFloat(); val s = Math.sin(th).toFloat()
            outline.add(PointF(pts[0].x + half[0] * (-c * nxs[0] + s * sx), pts[0].y + half[0] * (-c * nys[0] + s * sy))) }
        val o = newObj(); o.closed = true; o.fill = style.stroke ?: style.fill ?: Color.BLACK; o.fill2 = null; o.stroke = null
        o.nodes = Geo.rdp(outline, 0.03f).map { Node(it.x, it.y) }.toMutableList()
        if (o.nodes.size >= 3) commitNew(o)
    }

    // ---------- Mesh fill ----------
    private fun meshObj(): VObj? = sel.firstOrNull { it.kind == Kind.PATH && it.closed }

    private fun meshPt(o: VObj, idx: Int): PointF = Render.meshVertex(o, idx, Render.frameOf(o))

    private fun makeMesh(o: VObj, rows: Int, cols: Int) {
        val r = rows.coerceIn(2, 8); val c = cols.coerceIn(2, 8)
        if (o.mesh != null && o.meshR == r && o.meshC == c) return
        val old = o.mesh; val oR = o.meshR; val oC = o.meshC; val base = o.fill ?: Color.WHITE
        o.mesh = IntArray(r * c) { k -> if (old != null && oR >= 2 && oC >= 2) Render.meshAt(old, oR, oC, (k % c) / (c - 1f), (k / c) / (r - 1f)) else base }
        o.meshR = r; o.meshC = c; o.meshPos = null; o.meshH = null; if (o.fill == null) o.fill = base
    }

    private fun meshDown(x: Float, y: Float) {
        meshObj()?.takeIf { it.mesh != null }?.let { o ->
            if (meshV in 0 until o.meshR * o.meshC) {
                for (d in 0 until 4) {
                    val hp = meshHandle(o, meshV, d) ?: continue
                    if (hypot(scrX(hp.x) - x, scrY(hp.y) - y) < 28f * handleScale) { meshHdir = d; mode = M_MESHH; return }
                }
            }
            for (k in 0 until o.meshR * o.meshC) {
                val p = meshPt(o, k)
                if (hypot(scrX(p.x) - x, scrY(p.y) - y) < 30f * handleScale) { meshV = k; mode = M_MESHV; invalidate(); onChange(); return }
            }
        }
        val h = topHit(ox0, oy0)
        if (h != null && h.kind == Kind.PATH && h.closed) {
            if (h !in sel) { sel.clear(); sel.add(h) }
            if (h.mesh == null) { checkpoint(); makeMesh(h, meshRows, meshCols) }
            meshV = -1; changed()
        } else { meshV = -1; invalidate() }
    }

    private fun meshDrag(rx: Float, ry: Float) {
        val o = meshObj() ?: return; val r = o.meshR; val c = o.meshC
        if (o.mesh == null || meshV !in 0 until r * c) return
        val f = Render.frameOf(o); if (f.b.width() < 1e-3f || f.b.height() < 1e-3f) return
        var pos = o.meshPos
        if (pos == null) { pos = FloatArray(r * c * 2) { k -> if (k % 2 == 0) ((k / 2) % c) / (c - 1f) else ((k / 2) / c) / (r - 1f) }; o.meshPos = pos }
        val l = f.toLocal(rx, ry)
        pos[meshV * 2] = ((l.x - f.b.left) / f.b.width()).coerceIn(-0.2f, 1.2f)
        pos[meshV * 2 + 1] = ((l.y - f.b.top) / f.b.height()).coerceIn(-0.2f, 1.2f)
    }

    /** Neighbour vertex index in direction d (0 left, 1 right, 2 up, 3 down), or -1 on the border. */
    private fun meshNeighbor(o: VObj, k: Int, d: Int): Int {
        val c = o.meshC; val i = k / c; val j = k % c
        return when (d) { 0 -> if (j > 0) k - 1 else -1; 1 -> if (j < c - 1) k + 1 else -1; 2 -> if (i > 0) k - c else -1; else -> if (i < o.meshR - 1) k + c else -1 }
    }

    private fun meshHandle(o: VObj, k: Int, d: Int): PointF? {
        val nb = meshNeighbor(o, k, d); if (nb < 0) return null
        return Render.meshCtrl(o, k, nb, d, Render.frameOf(o))
    }

    private fun meshHandleDrag(rx: Float, ry: Float) {
        val o = meshObj() ?: return; val k = meshV; val d = meshHdir
        if (o.mesh == null || k !in 0 until o.meshR * o.meshC || d !in 0..3) return
        val nb = meshNeighbor(o, k, d); if (nb < 0) return
        val f = Render.frameOf(o); if (f.b.width() < 1e-3f || f.b.height() < 1e-3f) return
        val pa = Render.meshVertex(o, k, f); val pb = Render.meshVertex(o, nb, f)
        var h = o.meshH
        if (h == null || h.size < o.meshR * o.meshC * 8) { h = FloatArray(o.meshR * o.meshC * 8); o.meshH = h }
        val dv = f.vecToLocal(rx - (pa.x + (pb.x - pa.x) / 3), ry - (pa.y + (pb.y - pa.y) / 3))
        h[k * 8 + d * 2] = dv.x / f.b.width()
        h[k * 8 + d * 2 + 1] = dv.y / f.b.height()
    }

    fun meshStraighten() { val t = sel.filter { it.meshH != null }; if (t.isEmpty()) return; checkpoint(); t.forEach { it.meshH = null }; changed() }

    fun meshReset() { val t = sel.filter { it.meshPos != null }; if (t.isEmpty()) return; checkpoint(); t.forEach { it.meshPos = null }; changed() }

    /** Apply meshRows x meshCols to the selected closed paths (re-samples an existing mesh). */
    fun meshApply() { val t = sel.filter { it.kind == Kind.PATH && it.closed }; if (t.isEmpty()) return; checkpoint(); t.forEach { makeMesh(it, meshRows, meshCols) }; meshV = -1; changed() }
    fun meshClear() { val t = sel.filter { it.mesh != null }; if (t.isEmpty()) return; checkpoint(); t.forEach { it.mesh = null; it.meshR = 0; it.meshC = 0 }; meshV = -1; changed() }

    // ---------- Virtual segment delete ----------
    private fun vsdDown() {
        val o = topHit(ox0, oy0)?.takeIf { it.kind == Kind.PATH && it.nodes.size >= 2 } ?: return
        val n = o.nodes.size; val segs = if (o.closed) n else n - 1
        var best = -1; var bd = Float.MAX_VALUE
        for (i in 0 until segs) {
            val a = o.nodes[i]; val b = o.nodes[(i + 1) % n]
            for (k in 0..16) { val p = Geo.segPoint(a, b, k / 16f); val d = hypot(p.x - ox0, p.y - oy0); if (d < bd) { bd = d; best = i } }
        }
        if (best < 0 || bd > 14f / scale) return
        checkpoint()
        if (o.closed) {
            o.nodes = (0 until n).map { o.nodes[(best + 1 + it) % n].copy() }.toMutableList(); o.closed = false; o.fill = null
        } else {
            val first = o.nodes.subList(0, best + 1).map { it.copy() }; val second = o.nodes.subList(best + 1, n).map { it.copy() }
            var at = doc.objs.indexOf(o); doc.objs.remove(o); val made = mutableListOf<VObj>()
            for (part in listOf(first, second)) if (part.size >= 2) { val c = o.copy(); c.nodes = part.toMutableList(); c.fill = null; doc.objs.add(at++, c); made.add(c) }
            sel.clear(); sel.addAll(made); selNode = -1
        }
        changed()
    }

    // ---------- Knife (cuts closed shapes along a line; pieces become straight-edged polygons) ----------
    private fun knife(x0: Float, y0: Float, x1: Float, y1: Float) {
        if (hypot(x1 - x0, y1 - y0) < 1f) return
        val a = PointF(x0, y0); val b = PointF(x1, y1)
        val targets = (if (sel.isEmpty()) doc.objs.filter { pickable(it) } else sel.toList()).filter { it.kind == Kind.PATH && it.closed }
        var did = false; val newSel = mutableListOf<VObj>()
        for (o in targets) {
            var pts = Geo.flatten(o.path(), 0.5f); if (pts.size < 4) continue
            if (hypot(pts.last().x - pts.first().x, pts.last().y - pts.first().y) < 1e-3f) pts = pts.dropLast(1)
            val m = pts.size; val hits = ArrayList<Pair<Int, PointF>>()
            for (j in 0 until m) {
                val c = pts[j]; val d = pts[(j + 1) % m]; val r = Geo.segInter(a, b, c, d) ?: continue
                hits.add(j to PointF(c.x + (d.x - c.x) * r[1], c.y + (d.y - c.y) * r[1]))
            }
            if (hits.size < 2) continue
            if (!did) { checkpoint(); did = true }
            val j1 = hits[0].first; val p1 = hits[0].second; val j2 = hits[1].first; val p2 = hits[1].second
            val piece1 = mutableListOf(p1); for (k in (j1 + 1)..j2) piece1.add(pts[k]); piece1.add(p2)
            val piece2 = mutableListOf(p2); for (k in (j2 + 1) until m) piece2.add(pts[k]); for (k in 0..j1) piece2.add(pts[k]); piece2.add(p1)
            val at = doc.objs.indexOf(o); doc.objs.remove(o)
            for ((ci, pc) in listOf(piece1, piece2).withIndex()) {
                val c = o.copy(); c.holes = mutableListOf(); c.closed = true; c.nodes = Geo.rdp(pc, 0.03f).map { Node(it.x, it.y) }.toMutableList()
                doc.objs.add(at + ci, c); newSel.add(c)
            }
        }
        if (did) { sel.clear(); sel.addAll(newSel); selNode = -1; changed() }
    }

    // ---------- Envelope (4-corner bilinear warp of the selected paths' nodes and handles) ----------
    private fun envInit(): Boolean {
        val targets = sel.filter { it.kind == Kind.PATH }; if (targets.isEmpty()) return false
        if (envQ == null || envSel.size != targets.size || envSel.indices.any { envSel[it] !== targets[it] }) {
            envSel = targets; envOrig = targets.map { it.copy() }
            val b = RectF(targets[0].bounds()); targets.forEach { b.union(it.bounds()) }
            envB0 = b; envQ = floatArrayOf(b.left, b.top, b.right, b.top, b.right, b.bottom, b.left, b.bottom)
        }
        return true
    }

    private fun envDown(x: Float, y: Float) {
        if (!envInit()) { topHit(ox0, oy0)?.takeIf { it.kind == Kind.PATH }?.let { sel.clear(); sel.add(it); envInit(); changed() }; return }
        val q = envQ!!
        for (i in 0 until 4) if (hypot(scrX(q[i * 2]) - x, scrY(q[i * 2 + 1]) - y) < 36f * handleScale) { envCorner = i; mode = M_ENV; return }
        topHit(ox0, oy0)?.takeIf { it.kind == Kind.PATH }?.let { if (it !in sel) { sel.clear(); sel.add(it); envInit(); changed() } }
    }

    private fun envMap(x: Float, y: Float): PointF {
        val q = envQ!!; val u = (x - envB0.left) / max(envB0.width(), 1e-3f); val v = (y - envB0.top) / max(envB0.height(), 1e-3f)
        val a = (1 - u) * (1 - v); val b = u * (1 - v); val c = u * v; val d = (1 - u) * v
        return PointF(a * q[0] + b * q[2] + c * q[4] + d * q[6], a * q[1] + b * q[3] + c * q[5] + d * q[7])
    }

    private fun envDrag(p: PointF) {
        val q = envQ ?: return; if (envCorner < 0) return
        q[envCorner * 2] = p.x; q[envCorner * 2 + 1] = p.y
        fun warp(list: List<Node>) = list.map { n ->
            val c = n.copy()
            envMap(n.x, n.y).let { c.x = it.x; c.y = it.y }
            envMap(n.ix, n.iy).let { c.ix = it.x; c.iy = it.y }
            envMap(n.ox, n.oy).let { c.ox = it.x; c.oy = it.y }
            c
        }.toMutableList()
        for ((k, o) in envSel.withIndex()) { o.nodes = warp(envOrig[k].nodes); o.holes = envOrig[k].holes.map { SubPath(warp(it.nodes), it.closed) }.toMutableList() }
    }

    // ---------- effects ----------
    private fun lerpColor(a: Int, b: Int, t: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())

    /**
     * True contour: each step offsets the outline by stroking it (round / sharp / bevel corners) and combining the
     * stroke band with the shape using path booleans. Results are polylines (finely flattened) and every resulting
     * piece becomes its own shape, so holes in the result are not preserved.
     */
    fun contour(dist: Float, steps: Int, outward: Boolean, joinKind: Int = 0) {
        val o = sel.firstOrNull { it.kind == Kind.PATH && it.closed } ?: return
        val join = arrayOf(Paint.Join.ROUND, Paint.Join.MITER, Paint.Join.BEVEL)[joinKind.coerceIn(0, 2)]
        val src = o.path(); val at = doc.objs.indexOf(o); val made = mutableListOf<VObj>()
        for (i in 1..steps) {
            val ring = Path()
            Paint().apply { style = Paint.Style.STROKE; strokeWidth = dist * i * 2f; strokeJoin = join; strokeMiter = 4f; strokeCap = Paint.Cap.ROUND }.getFillPath(src, ring)
            val res = Path(); val ok = if (outward) res.op(src, ring, Path.Op.UNION) else res.op(src, ring, Path.Op.DIFFERENCE)
            if (!ok || res.isEmpty) break
            val t = i.toFloat() / (steps + 1); val pm = PathMeasure(res, false); var got = false
            do {
                val len = pm.length; if (len <= 0.5f) continue
                val n = max(8, min(1500, (len / 0.25f).toInt())); val pos = FloatArray(2)
                val pts = List(n) { k -> pm.getPosTan(len * k / n, pos, null); PointF(pos[0], pos[1]) }
                val c = o.copy(); c.shadow = false; c.group = 0; c.uid = 0; c.mesh = null; c.meshPos = null; c.meshH = null; c.fill2 = null; c.tMode = 0; c.holes = mutableListOf()
                c.nodes = Geo.rdp(pts, 0.02f).map { Node(it.x, it.y) }.toMutableList(); c.closed = true
                c.fill = o.fill?.let { Render.mix(it, Color.WHITE, t * 0.7f) }
                made.add(c); got = true
            } while (pm.nextContour())
            if (!got) break
        }
        if (made.isEmpty()) return
        checkpoint()
        if (outward) doc.objs.addAll(at, made.reversed()) else doc.objs.addAll(at + 1, made)
        changed()
    }

    /** Blend between the first two selected paths: resampled, interpolated intermediate shapes. */
    fun blend(steps: Int) {
        val ps = sel.filter { it.kind == Kind.PATH && it.nodes.size >= 2 }; if (ps.size < 2) return
        val a = ps[0]; val b = ps[1]; checkpoint()
        val n = 64; val pa = Geo.flatten(a.path(), 1f); val pb = Geo.flatten(b.path(), 1f)
        if (pa.size < 2 || pb.size < 2) return
        fun at(l: List<PointF>, i: Int): PointF = l[(i * (l.size - 1)) / (n - 1)]
        val both = a.closed && b.closed; val ins = doc.objs.indexOf(a) + 1; val made = mutableListOf<VObj>()
        for (k in 1..steps) {
            val t = k.toFloat() / (steps + 1)
            val pts = List(n) { i -> val p = at(pa, i); val q = at(pb, i); PointF(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t) }
            val o = a.copy(); o.shadow = false; o.group = 0; o.uid = 0; o.holes = mutableListOf(); o.closed = both
            o.nodes = Geo.smooth(Geo.rdp(pts, 0.05f).let { if (it.size < 3) pts else it }, both)
            val fa = a.fill; val fb = b.fill; o.fill = if (fa != null && fb != null) lerpColor(fa, fb, t) else fa
            val sa = a.stroke; val sb2 = b.stroke; o.stroke = if (sa != null && sb2 != null) lerpColor(sa, sb2, t) else sa
            o.strokeW = a.strokeW + (b.strokeW - a.strokeW) * t; made.add(o)
        }
        doc.objs.addAll(ins, made); changed()
    }

    /** Perspective extrude: every layer is the shape scaled toward a vanishing point (offset from the shape's centre), shaded toward the back. */
    fun extrudePersp(depthPct: Float, vpOffX: Float, vpOffY: Float, steps: Int) {
        val o = sel.firstOrNull { it.kind == Kind.PATH } ?: return; checkpoint()
        val b = o.bounds(); val vx = b.centerX() + vpOffX; val vy = b.centerY() + vpOffY
        val at = doc.objs.indexOf(o); val made = mutableListOf<VObj>(); val d = (depthPct / 100f).coerceIn(0.02f, 0.95f)
        for (i in steps downTo 1) {
            val f = i.toFloat() / steps; val s = 1f - d * f
            val c = o.copy(); c.shadow = false; c.group = 0; c.uid = 0; c.transform(Matrix().apply { setScale(s, s, vx, vy) }); c.fRot = o.fRot
            val shade = 0.25f + 0.35f * f
            c.fill = o.fill?.let { lerpColor(it, Color.BLACK, shade) }; c.fill2 = null; c.mesh = null
            c.stroke = o.stroke?.let { lerpColor(it, Color.BLACK, shade) }; made.add(c)
        }
        doc.objs.addAll(at, made); changed()
    }

    /** Oblique (parallel-projection) extrude: stacked offset copies behind the object, shaded toward black. */
    fun extrude(depth: Float, angleDeg: Float, steps: Int) {
        val o = sel.firstOrNull { it.kind == Kind.PATH } ?: return; checkpoint()
        val at = doc.objs.indexOf(o); val a = Math.toRadians(angleDeg.toDouble()); val made = mutableListOf<VObj>()
        for (i in steps downTo 1) {
            val f = i.toFloat() / steps
            val c = o.copy(); c.shadow = false; c.group = 0; c.uid = 0
            c.transform(Matrix().apply { setTranslate((cos(a) * depth * f).toFloat(), (sin(a) * depth * f).toFloat()) })
            val shade = 0.25f + 0.35f * f
            c.fill = o.fill?.let { lerpColor(it, Color.BLACK, shade) }; c.fill2 = null
            c.stroke = o.stroke?.let { lerpColor(it, Color.BLACK, shade) }; made.add(c)
        }
        doc.objs.addAll(at, made); changed()
    }
}
