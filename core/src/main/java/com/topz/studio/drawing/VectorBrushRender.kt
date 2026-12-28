package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import com.topz.studio.guide.SymMode
import com.topz.studio.guide.Symmetry
import org.json.JSONArray
import org.json.JSONObject

/**
 * Live preview of a stroke edit: the changed strokes are rendered into a spare bitmap (on a worker thread) and that bitmap
 * is shown in place of the layer's pixels; the layer's own bitmap and strokes are not touched until [commit].
 * Two spare bitmaps alternate, so the one on screen is never drawn into. Created on the UI thread.
 */
class VBPreview(private val doc: PaintDocument, private val layer: PaintLayer) {
    private val orig = layer.bmp
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private var scratch: PaintLayer? = null
    @Volatile private var shown: Bitmap? = null

    /** Worker thread. Renders [strokes] into the hidden bitmap; null when [stop] asked to give up. May throw OutOfMemoryError. */
    fun compute(strokes: List<VStroke>, stop: () -> Boolean): Bitmap? {
        val cur = shown
        val idx = if (bitmaps[0] != null && bitmaps[0] === cur) 1 else 0
        val target = bitmaps[idx] ?: Bitmap.createBitmap(doc.w, doc.h, Bitmap.Config.ARGB_8888).also { bitmaps[idx] = it }
        val sl = scratch ?: PaintLayer(doc.w, doc.h, "preview", target).also { scratch = it }
        sl.bmp = target; sl.vb = VBrush(ArrayList(strokes))
        return if (VBRender.render(sl, doc.buffer(), stop)) target else null
    }

    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private var small: PaintLayer? = null
    private var smallBuf: Bitmap? = null

    private fun hidden(): Bitmap {
        val cur = shown
        val idx = if (bitmaps[0] != null && bitmaps[0] === cur) 1 else 0
        return bitmaps[idx] ?: Bitmap.createBitmap(doc.w, doc.h, Bitmap.Config.ARGB_8888).also { bitmaps[idx] = it }
    }

    /** Worker thread. Instant preview for size / rotation / position changes: the original picture drawn through [m]. */
    fun computeMatrix(m: Matrix): Bitmap {
        val target = hidden()
        val c = Canvas(target)
        c.drawColor(0, PorterDuff.Mode.CLEAR)
        c.drawBitmap(orig, m, smooth)
        return target
    }

    /** Worker thread. Quick preview: the strokes are rendered on a canvas scaled by [k] (0 < k < 1) and drawn up to full size. */
    fun computeScaled(strokes: List<VStroke>, k: Float, stop: () -> Boolean): Bitmap? {
        val sw = Math.max(1, Math.round(doc.w * k)); val sh = Math.max(1, Math.round(doc.h * k))
        val sl = small ?: PaintLayer(sw, sh, "preview-small").also { small = it }
        val buf = smallBuf ?: Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888).also { smallBuf = it }
        sl.vb = VBrush(ArrayList(VBMath.scaleCanvas(strokes, k)))
        if (!VBRender.render(sl, buf, stop)) return null
        val target = hidden()
        val c = Canvas(target)
        c.drawColor(0, PorterDuff.Mode.CLEAR)
        c.drawBitmap(sl.bmp, null, Rect(0, 0, doc.w, doc.h), smooth)
        return target
    }

    /** UI thread: put a computed bitmap on the layer. */
    fun show(bmp: Bitmap) { layer.bmp = bmp; shown = bmp }

    /** UI thread: back to the original pixels. (The spare bitmaps are left to the garbage collector, a worker may still be drawing.) */
    fun cancel() { layer.bmp = orig; shown = null }

    /** UI thread, after [show] of the bitmap rendered from [strokes]: make the edit permanent as one undo step. */
    fun commit(strokes: List<VStroke>) {
        val vb = layer.vb ?: return
        val before = ArrayList(vb.strokes)
        vb.strokes.clear(); vb.strokes.addAll(strokes)
        doc.history.push(VBEditEntry(doc, layer, before, ArrayList(strokes)))
    }
}

/** Re-paints a vector brush layer from its strokes. */
object VBRender {
    /** Clear the layer and replay every stroke in order. [buffer] is the document's shared stroke buffer (may be null on huge canvases). */
    fun render(layer: PaintLayer, buffer: Bitmap?, stop: () -> Boolean = { false }): Boolean {
        val vb = layer.vb ?: return true
        layer.bmp.eraseColor(0)
        val keepLock = layer.alphaLock
        layer.alphaLock = false                 // the alpha lock would turn the replay into SRC_ATOP and paint nothing
        try {
            for (s in vb.strokes) { if (stop()) return false; replay(layer, s, buffer) }
        } finally { layer.alphaLock = keepLock }
        return true
    }

    private fun replay(layer: PaintLayer, s: VStroke, buffer: Bitmap?) {
        val n = s.count
        if (n < 1) return
        val r = StrokeRenderer(layer, s.brush.copy(eraser = s.eraser), s.color, StrokeSurface(buffer, null), s.sym, 0f, 0f, history = false, grainSeed = s.seed)
        val p = s.pts
        fun at(i: Int, f: (Float, Float, Float, Float, Float) -> Unit) { val o = i * VBMath.STRIDE; f(p[o], p[o + 1], p[o + 2], p[o + 3], p[o + 4]) }
        at(0) { x, y, pr, t, az -> r.begin(x, y, pr, t, az) }
        for (i in 1 until n - 1) at(i) { x, y, pr, t, az -> r.move(x, y, pr, t, az) }
        at(n - 1) { x, y, pr, t, az -> r.end(x, y, pr, t, az) }
    }
}

/** Undo step of one stroke drawn on a vector brush layer: the pixels (tiles) and the recorded stroke go together. */
class VStrokeEntry(private val layer: PaintLayer, private val pixels: HistoryEntry, private val stroke: VStroke) : HistoryEntry {
    override val bytes: Long get() = pixels.bytes + stroke.bytes
    override fun undo() {
        pixels.undo()
        layer.vb?.strokes?.let { if (it.isNotEmpty() && it.last() === stroke) it.removeAt(it.size - 1) else it.remove(stroke) }
    }
    override fun redo() {
        pixels.redo()
        layer.vb?.strokes?.add(stroke)
    }
}

/** Undo step of an edit that replaced the strokes (move, scale, recolour, delete a stroke…): the layer is re-rendered. */
class VBEditEntry(private val doc: PaintDocument, private val layer: PaintLayer, private val before: List<VStroke>, private val after: List<VStroke>) : HistoryEntry {
    override val bytes: Long get() {
        val a = java.util.IdentityHashMap<VStroke, Boolean>(); for (s in before) a[s] = true
        val b = java.util.IdentityHashMap<VStroke, Boolean>(); for (s in after) b[s] = true
        var t = 0L
        for (s in after) if (!a.containsKey(s)) t += s.bytes
        for (s in before) if (!b.containsKey(s)) t += s.bytes
        return t
    }
    private fun apply(list: List<VStroke>) {
        val vb = layer.vb ?: return
        vb.strokes.clear(); vb.strokes.addAll(list)
        doc.vbRender(layer)
    }
    override fun undo() = apply(before)
    override fun redo() = apply(after)
}

/** Undo step of "Rasterize": the strokes come back, the pixels stay. */
class VBRasterizeEntry(private val layer: PaintLayer, private val vb: VBrush) : HistoryEntry {
    override val bytes = 0L
    override fun undo() { layer.vb = vb }
    override fun redo() { layer.vb = null }
}

/** `.topz` storage of the strokes (the brush list uses the same JSON as `.topzbrush` files; the points are packed floats). */
object VectorBrushIO {
    private const val MAX_STROKES = 200_000

    fun toJson(vb: VBrush): String {
        val brushes = ArrayList<Brush>()
        val index = ArrayList<Int>(vb.strokes.size)
        for (s in vb.strokes) {
            val k = brushes.indexOfFirst { it == s.brush }
            if (k >= 0) index.add(k) else { brushes.add(s.brush); index.add(brushes.size - 1) }
        }
        val arr = JSONArray()
        vb.strokes.forEachIndexed { i, s ->
            val o = JSONObject().put("b", index[i]).put("c", s.color).put("s", s.seed).put("p", VBMath.encode(s.pts))
            if (s.eraser) o.put("e", 1)
            s.sym?.let { y -> o.put("y", JSONArray().put(y.mode.key).put(y.cx.toDouble()).put(y.cy.toDouble()).put(y.n)) }
            arr.put(o)
        }
        return JSONObject().put("v", 1).put("brushes", JSONObject(BrushLibrary.toJson(brushes, true))).put("strokes", arr).toString()
    }

    /** Null when the text is damaged; single damaged strokes are skipped. */
    fun fromJson(text: String): VBrush? {
        return try {
            val o = JSONObject(text)
            val brushes = BrushLibrary.fromJson(o.getJSONObject("brushes").toString())
            val arr = o.getJSONArray("strokes")
            val out = ArrayList<VStroke>()
            for (i in 0 until minOf(arr.length(), MAX_STROKES)) {
                val s = arr.optJSONObject(i) ?: continue
                val b = brushes.getOrNull(s.optInt("b", -1)) ?: continue
                val pts = VBMath.decode(s.optString("p", "")) ?: continue
                val sym = s.optJSONArray("y")?.let { y ->
                    val m = SymMode.values().firstOrNull { it.key == y.optString(0) } ?: return@let null
                    Symmetry(m, y.optDouble(1).toFloat(), y.optDouble(2).toFloat(), y.optInt(3, 6))
                }
                out.add(VStroke(b.copy(), s.optInt("c", 0xFF000000.toInt()), s.optInt("e", 0) == 1, pts, s.optLong("s", 1L), sym))
            }
            VBrush(out)
        } catch (e: Exception) { null }
    }
}
