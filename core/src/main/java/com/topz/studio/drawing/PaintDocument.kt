package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.topz.studio.vector.Doc
import com.topz.studio.vector.VObj
import org.json.JSONObject
import java.util.Collections
import kotlin.math.max
import kotlin.math.roundToInt

/** The 16 blend modes of the spec, mapped to the platform BlendMode (API 29+). */
object Blends {
    val all: List<Pair<String, BlendMode>> = listOf(
        "Normal" to BlendMode.SRC_OVER, "Multiply" to BlendMode.MULTIPLY, "Screen" to BlendMode.SCREEN,
        "Overlay" to BlendMode.OVERLAY, "Soft Light" to BlendMode.SOFT_LIGHT, "Hard Light" to BlendMode.HARD_LIGHT,
        "Darken" to BlendMode.DARKEN, "Lighten" to BlendMode.LIGHTEN, "Color Dodge" to BlendMode.COLOR_DODGE,
        "Color Burn" to BlendMode.COLOR_BURN, "Difference" to BlendMode.DIFFERENCE, "Exclusion" to BlendMode.EXCLUSION,
        "Hue" to BlendMode.HUE, "Saturation" to BlendMode.SATURATION, "Color" to BlendMode.COLOR,
        "Luminosity" to BlendMode.LUMINOSITY
    )

    fun nameOf(m: BlendMode): String = all.firstOrNull { it.second == m }?.first ?: "Normal"
}

data class LayerState(
    val name: String, val visible: Boolean, val locked: Boolean, val alphaLock: Boolean,
    val opacity: Float, val blend: BlendMode, val clip: Boolean = false
)

class PaintLayer(val w: Int, val h: Int, var name: String, bitmap: Bitmap? = null) {
    var bmp: Bitmap = bitmap ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    var visible = true
    var locked = false
    var alphaLock = false
    var opacity = 1f
    var blend: BlendMode = BlendMode.SRC_OVER
    /** Clipping mask: only shows where the nearest layer below that is not clipped has content. */
    var clip = false
    /** Vector content (null for a painted layer). The bitmap is then only a cache of its rendering. */
    var vec: Doc? = null

    val byteSize: Long get() = w.toLong() * h * 4

    fun state() = LayerState(name, visible, locked, alphaLock, opacity, blend, clip)

    fun restore(s: LayerState) {
        name = s.name; visible = s.visible; locked = s.locked
        alphaLock = s.alphaLock; opacity = s.opacity; blend = s.blend; clip = s.clip
    }

    fun duplicate(): PaintLayer {
        val c = PaintLayer(w, h, "$name copy", bmp.copy(Bitmap.Config.ARGB_8888, true))
        c.restore(state().copy(name = "$name copy"))
        c.vec = vec?.let { VectorLayers.copyDoc(it) }
        return c
    }
}

/**
 * A raster document: a stack of layers over a paper colour, plus its history.
 * All structural edits (add / delete / duplicate / move / merge / property change) are undoable.
 */
class PaintDocument(val w: Int, val h: Int, withLayer: Boolean = true) {
    var dpi = 300
    val layers = ArrayList<PaintLayer>()
    var active = 0
    var paper: Int = Color.WHITE
    val history = History()
    val selection = Selection(w, h)
    private var strokeBuf: Bitmap? = null
    private var seq = 1
    private val lp = Paint()
    private val clipMask = Paint().apply { blendMode = BlendMode.DST_IN }
    private val clipSrc = Paint().apply { blendMode = BlendMode.SRC }
    private var clipTmp: Bitmap? = null

    companion object { const val BUFFER_MAX_PIXELS = 16_000_000L }

    init { if (withLayer) layers.add(PaintLayer(w, h, "Layer 1")) }

    fun activeLayer(): PaintLayer = layers[active.coerceIn(0, layers.size - 1)]

    /** Layer budget from the memory the app may use (about 60% of the heap, one RGBA bitmap per layer). */
    fun maxLayers(): Int {
        val per = w.toLong() * h * 4
        return max(3, (Runtime.getRuntime().maxMemory() * 6 / 10 / per).toInt())
    }

    /** Composite paper + visible layers (with opacity and blend mode) into [c], optionally only inside [dirty]. */
    fun composite(c: Canvas, dirty: Rect?) {
        val r = dirty ?: Rect(0, 0, w, h)
        c.save()
        c.clipRect(r)
        c.drawColor(paper, BlendMode.SRC)
        var base: PaintLayer? = null
        for (l in layers) {
            if (!l.clip || base == null) {
                base = l
                if (!l.visible) continue
                lp.alpha = (255 * l.opacity).roundToInt().coerceIn(0, 255)
                lp.blendMode = l.blend
                c.drawBitmap(l.bmp, r, r, lp)
            } else {
                val b = base ?: continue
                if (!l.visible || !b.visible) continue
                var t = clipTmp
                if (t == null || t.width < r.width() || t.height < r.height()) {
                    t?.recycle()
                    t = Bitmap.createBitmap(max(r.width(), 64), max(r.height(), 64), Bitmap.Config.ARGB_8888)
                    clipTmp = t
                }
                val to = Rect(0, 0, r.width(), r.height())
                val tc = Canvas(t)
                tc.drawBitmap(l.bmp, r, to, clipSrc)
                clipMask.alpha = (255 * b.opacity).roundToInt().coerceIn(0, 255)
                tc.drawBitmap(b.bmp, r, to, clipMask)
                lp.alpha = (255 * l.opacity).roundToInt().coerceIn(0, 255)
                lp.blendMode = l.blend
                c.drawBitmap(t, to, r, lp)
            }
        }
        c.restore()
    }

    /**
     * Shared stroke buffer (one canvas-sized bitmap, created on first use). Null for very large canvases or
     * when memory is short - strokes then paint directly and selections are unavailable.
     */
    fun buffer(): Bitmap? {
        if (w.toLong() * h > BUFFER_MAX_PIXELS) return null
        var b = strokeBuf
        if (b == null) {
            b = try { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) } catch (e: OutOfMemoryError) { null }
            strokeBuf = b
        }
        return b
    }

    fun release() {
        for (l in layers) l.bmp.recycle()
        layers.clear(); history.clear(); selection.clear()
        strokeBuf?.recycle(); strokeBuf = null
        clipTmp?.recycle(); clipTmp = null
    }

    // ---- structural edits -------------------------------------------------

    fun addLayer(): Boolean {
        if (layers.size >= maxLayers()) return false
        val l = PaintLayer(w, h, "Layer ${++seq}")
        insert(l, active + 1)
        return true
    }

    /** Add [img] as a new layer above the active one, scaled to fit the canvas and centred. Undoable. */
    fun addImageLayer(img: Bitmap, name: String): Boolean {
        if (layers.size >= maxLayers()) return false
        val l = PaintLayer(w, h, name)
        val s = minOf(w.toFloat() / img.width, h.toFloat() / img.height)
        val dw = img.width * s; val dh = img.height * s
        val left = (w - dw) / 2f; val top = (h - dh) / 2f
        Canvas(l.bmp).drawBitmap(img, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
        insert(l, active + 1)
        return true
    }

    /** Independent copy of the pixels and layer settings (no history), e.g. for saving in the background. */
    fun snapshot(): PaintDocument {
        val d = PaintDocument(w, h, false)
        d.dpi = dpi; d.paper = paper; d.active = active
        for (l in layers) {
            val c = PaintLayer(w, h, l.name, l.bmp.copy(Bitmap.Config.ARGB_8888, true))
            c.restore(l.state())
            c.vec = l.vec?.let { VectorLayers.copyDoc(it) }
            d.layers.add(c)
        }
        return d
    }

    fun duplicateLayer(): Boolean {
        if (layers.size >= maxLayers()) return false
        insert(activeLayer().duplicate(), active + 1)
        return true
    }

    private fun insert(l: PaintLayer, idx: Int) {
        layers.add(idx, l); active = idx
        history.push(AddEntry(this, l, idx))
    }

    fun deleteLayer(): Boolean {
        if (layers.size <= 1) return false
        val i = active
        val l = layers.removeAt(i)
        active = minOf(i, layers.size - 1)
        history.push(DeleteEntry(this, l, i))
        return true
    }

    /** dir = +1 moves the active layer up, -1 down. */
    fun moveLayer(dir: Int): Boolean {
        val i = active; val j = i + dir
        if (j !in layers.indices) return false
        Collections.swap(layers, i, j); active = j
        history.push(MoveEntry(this, i, j))
        return true
    }

    /** New empty vector layer above the active layer, or one holding [objs] (fitted to the canvas). Undoable. */
    fun addVectorLayer(objs: List<VObj>? = null, name: String? = null): Boolean {
        if (layers.size >= maxLayers()) return false
        val l = PaintLayer(w, h, name ?: "Vector ${++seq}")
        val vec = VectorLayers.newDoc(w, h)
        if (objs != null) { VectorLayers.fitInto(vec, objs); vec.objs.addAll(objs) }
        l.vec = vec
        VectorLayers.render(l)
        insert(l, active + 1)
        return true
    }

    /**
     * Finish an edit of a vector layer: re-render it and record an undo step when its content changed.
     * [beforeJson] is `layer.vec.toJson().toString()` taken before editing. Returns true when something changed.
     */
    fun commitVectorEdit(l: PaintLayer, beforeJson: String): Boolean {
        val vec = l.vec ?: return false
        VectorLayers.normalize(vec, w, h)
        val after = vec.toJson().toString()
        if (after == beforeJson) return false
        VectorLayers.render(l)
        history.push(VecEditEntry(l, beforeJson, after))
        return true
    }

    /** Turn a vector layer into an ordinary painted layer (keeps the pixels, drops the vector data). Undoable. */
    fun rasterize(l: PaintLayer): Boolean {
        val vec = l.vec ?: return false
        l.vec = null
        history.push(RasterizeEntry(l, vec))
        return true
    }

    fun mergeDown(): Boolean {
        if (active <= 0) return false
        if (layers[active - 1].vec != null) return false     // painting into a vector layer would desync its vector data
        val upIdx = active
        val upper = layers[upIdx]; val lower = layers[upIdx - 1]
        if (!upper.visible) return false
        val backup = lower.bmp.copy(Bitmap.Config.ARGB_8888, true)
        val p = Paint()
        p.alpha = (255 * upper.opacity).roundToInt().coerceIn(0, 255)
        p.blendMode = upper.blend
        Canvas(lower.bmp).drawBitmap(upper.bmp, 0f, 0f, p)
        layers.removeAt(upIdx); active = upIdx - 1
        history.push(MergeEntry(this, upper, lower, backup, upIdx))
        return true
    }

    /** Push a pixel edit and (optionally) the removal of the selection as ONE undo step. */
    fun pushGrouped(pixels: HistoryEntry?, dropSelection: Boolean) {
        val list = ArrayList<HistoryEntry>()
        if (pixels != null) list.add(pixels)
        if (dropSelection && selection.active) {
            val before = selection.capture()
            selection.clear()
            list.add(SelEntry(selection, before, selection.capture()))
        }
        if (list.size == 1) history.push(list[0]) else if (list.size > 1) history.push(GroupEntry(list))
    }

    /** Run [change] on the selection and record one undo step for it. */
    fun selectionEdit(change: () -> Unit) {
        val before = selection.capture()
        try {
            change()
        } catch (e: OutOfMemoryError) {
            selection.restore(before)
            throw e
        }
        val after = selection.capture()
        if (before.alpha == null && after.alpha == null) return
        history.push(SelEntry(selection, before, after))
    }

    /** Record a property change (name / visibility / lock / opacity / blend) made since [before]. */
    fun pushProp(l: PaintLayer, before: LayerState) {
        val after = l.state()
        if (after != before) history.push(PropEntry(l, before, after))
    }

    // ---- history entries --------------------------------------------------

    private class AddEntry(val d: PaintDocument, val l: PaintLayer, val idx: Int) : HistoryEntry {
        override val bytes = 0L
        override fun undo() { d.layers.remove(l); d.active = minOf(d.active, d.layers.size - 1).coerceAtLeast(0) }
        override fun redo() { d.layers.add(idx, l); d.active = idx }
    }

    private class DeleteEntry(val d: PaintDocument, val l: PaintLayer, val idx: Int) : HistoryEntry {
        override val bytes: Long get() = l.byteSize
        override fun undo() { d.layers.add(idx, l); d.active = idx }
        override fun redo() { d.layers.remove(l); d.active = minOf(idx, d.layers.size - 1).coerceAtLeast(0) }
    }

    private class MoveEntry(val d: PaintDocument, val from: Int, val to: Int) : HistoryEntry {
        override val bytes = 0L
        override fun undo() { Collections.swap(d.layers, from, to); d.active = from }
        override fun redo() { Collections.swap(d.layers, from, to); d.active = to }
    }

    private class MergeEntry(
        val d: PaintDocument, val upper: PaintLayer, val lower: PaintLayer,
        var saved: Bitmap, val upIdx: Int
    ) : HistoryEntry {
        override val bytes: Long get() = upper.byteSize * 2
        private fun swap() { val cur = lower.bmp; lower.bmp = saved; saved = cur }
        override fun undo() { swap(); d.layers.add(upIdx, upper); d.active = upIdx }
        override fun redo() { swap(); d.layers.remove(upper); d.active = upIdx - 1 }
    }

    private class GroupEntry(val list: List<HistoryEntry>) : HistoryEntry {
        override val bytes: Long get() = list.sumOf { it.bytes }
        override fun undo() { for (i in list.indices.reversed()) list[i].undo() }
        override fun redo() { for (e in list) e.redo() }
    }

    private class SelEntry(val s: Selection, val before: Selection.Snapshot, val after: Selection.Snapshot) : HistoryEntry {
        override val bytes: Long get() = before.bytes + after.bytes
        override fun undo() = s.restore(before)
        override fun redo() = s.restore(after)
    }

    private class VecEditEntry(val l: PaintLayer, val before: String, val after: String) : HistoryEntry {
        override val bytes: Long get() = (before.length + after.length) * 2L
        private fun apply(json: String) {
            l.vec = Doc.fromJson(JSONObject(json))
            VectorLayers.render(l)
        }
        override fun undo() = apply(before)
        override fun redo() = apply(after)
    }

    private class RasterizeEntry(val l: PaintLayer, val vec: Doc) : HistoryEntry {
        override val bytes = 0L
        override fun undo() { l.vec = vec }
        override fun redo() { l.vec = null }
    }

    private class PropEntry(val l: PaintLayer, val before: LayerState, val after: LayerState) : HistoryEntry {
        override val bytes = 0L
        override fun undo() { l.restore(before) }
        override fun redo() { l.restore(after) }
    }
}
