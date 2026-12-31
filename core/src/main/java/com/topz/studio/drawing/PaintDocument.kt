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
    val opacity: Float, val blend: BlendMode, val clip: Boolean = false, val reference: Boolean = false,
    val fx: List<FxSpec> = emptyList()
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
    /** Reference layer: the fill bucket and magic wand can read their colours from it (line art). At most one per document. */
    var reference = false
    /** Vector content (null for a painted layer). The bitmap is then only a cache of its rendering. */
    var vec: Doc? = null
    /** Vector brush strokes (null for other layers). The bitmap is then only a cache of their rendering; see [VBRender]. */
    var vb: VBrush? = null
    /** Layers whose pixels are produced from data: pixel tools, merging into them and baking into them are not allowed. */
    val isVector: Boolean get() = vec != null || vb != null
    /** Layer mask: a canvas-sized bitmap, white with alpha = visibility (255 shows the layer, 0 hides it). */
    var mask: Bitmap? = null
    /** Live (non-destructive) adjustments, applied from the first to the last each time the layer is composited. */
    var fx: List<FxSpec> = emptyList()

    val byteSize: Long get() = w.toLong() * h * 4

    fun state() = LayerState(name, visible, locked, alphaLock, opacity, blend, clip, reference, fx)

    fun restore(s: LayerState) {
        name = s.name; visible = s.visible; locked = s.locked
        alphaLock = s.alphaLock; opacity = s.opacity; blend = s.blend; clip = s.clip; reference = s.reference; fx = s.fx
    }

    fun duplicate(): PaintLayer {
        val c = PaintLayer(w, h, "$name copy", bmp.copy(Bitmap.Config.ARGB_8888, true))
        c.restore(state().copy(name = "$name copy", reference = false))
        c.vec = vec?.let { VectorLayers.copyDoc(it) }
        c.vb = vb?.copy()
        c.mask = mask?.copy(Bitmap.Config.ARGB_8888, true)
        return c
    }
}

/** What a new layer mask starts as. */
enum class MaskInit { REVEAL, HIDE, SELECTION }

/**
 * A raster document: a stack of layers over a paper colour, plus its history.
 * All structural edits (add / delete / duplicate / move / merge / property change) are undoable.
 */
class PaintDocument(val w: Int, val h: Int, withLayer: Boolean = true) {
    var dpi = 300
    val layers = ArrayList<PaintLayer>()
    var active = 0
    var paper: Int = Color.WHITE
    /** Colour palettes of this project (saved in the .topz file). The list and its palettes are never changed in place. */
    var palettes: List<com.topz.studio.color.ColorPalette> = emptyList()
    val history = History()
    val selection = Selection(w, h)
    private var strokeBuf: Bitmap? = null
    private var seq = 1
    private val lp = Paint()
    private val clipMask = Paint().apply { blendMode = BlendMode.DST_IN }
    private val clipSrc = Paint().apply { blendMode = BlendMode.SRC }
    private val maskP = Paint().apply { blendMode = BlendMode.DST_IN }
    private var clipTmp: Bitmap? = null
    private var fxTmp: Bitmap? = null

    companion object { const val BUFFER_MAX_PIXELS = 16_000_000L }

    init { if (withLayer) layers.add(PaintLayer(w, h, "Layer 1")) }

    fun activeLayer(): PaintLayer = layers[active.coerceIn(0, layers.size - 1)]

    /** Layer budget from the memory the app may use (about 60% of the heap, one RGBA bitmap per layer). */
    fun maxLayers(): Int {
        val per = w.toLong() * h * 4
        return max(3, (Runtime.getRuntime().maxMemory() * 6 / 10 / per).toInt())
    }

    private fun tmpFor(r: Rect): Bitmap {
        var t = clipTmp
        if (t == null || t.width < r.width() || t.height < r.height()) {
            t?.recycle()
            t = Bitmap.createBitmap(max(r.width(), 64), max(r.height(), 64), Bitmap.Config.ARGB_8888)
            clipTmp = t
        }
        return t
    }

    /** The pixels of [r] with the layer's live adjustments applied, in a temporary bitmap (valid until the next call); draw it from (0, 0, r.width, r.height). */
    private fun fxRegion(l: PaintLayer, r: Rect): Bitmap {
        val rw = r.width(); val rh = r.height()
        var t = fxTmp
        if (t == null || t.width < rw || t.height < rh) {
            t?.recycle()
            t = Bitmap.createBitmap(max(rw, 64), max(rh, 64), Bitmap.Config.ARGB_8888)
            fxTmp = t
        }
        val px = IntArray(rw * rh)
        l.bmp.getPixels(px, 0, rw, r.left, r.top, rw, rh)
        Fx.apply(l.fx, px)
        t.setPixels(px, 0, rw, 0, 0, rw, rh)
        return t
    }

    /** A copy of the whole layer bitmap with its live adjustments applied (the layer itself is not changed). */
    fun bakedCopy(l: PaintLayer): Bitmap {
        val px = IntArray(w * h)
        l.bmp.getPixels(px, 0, w, 0, 0, w, h)
        Fx.apply(l.fx, px)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** Make the live adjustments of [l] permanent (the pixels change, the list empties) as one undo step. False when there is nothing to apply. */
    fun bakeFx(l: PaintLayer): Boolean {
        if (!Fx.active(l.fx) || l.isVector) return false
        val baked = bakedCopy(l)
        val entry = BakeEntry(l, l.bmp, l.fx)
        l.bmp = baked; l.fx = emptyList()
        history.push(entry)
        return true
    }

    /** Composite paper + visible layers (with opacity, mask and blend mode) into [c], optionally only inside [dirty]. */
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
                val m = l.mask
                val fxOn = Fx.active(l.fx)
                val sb = if (fxOn) fxRegion(l, r) else l.bmp
                val sr = if (fxOn) Rect(0, 0, r.width(), r.height()) else r
                if (m == null) {
                    c.drawBitmap(sb, sr, r, lp)
                } else {
                    val t = tmpFor(r)
                    val to = Rect(0, 0, r.width(), r.height())
                    val tc = Canvas(t)
                    tc.drawBitmap(sb, sr, to, clipSrc)
                    tc.drawBitmap(m, r, to, maskP)
                    c.drawBitmap(t, to, r, lp)
                }
            } else {
                val b = base ?: continue
                if (!l.visible || !b.visible) continue
                val t = tmpFor(r)
                val to = Rect(0, 0, r.width(), r.height())
                val tc = Canvas(t)
                if (Fx.active(l.fx)) tc.drawBitmap(fxRegion(l, r), Rect(0, 0, r.width(), r.height()), to, clipSrc) else tc.drawBitmap(l.bmp, r, to, clipSrc)
                l.mask?.let { tc.drawBitmap(it, r, to, maskP) }
                clipMask.alpha = (255 * b.opacity).roundToInt().coerceIn(0, 255)
                tc.drawBitmap(b.bmp, r, to, clipMask)
                b.mask?.let { tc.drawBitmap(it, r, to, maskP) }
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
        for (l in layers) { l.bmp.recycle(); l.mask?.recycle() }
        layers.clear(); history.clear(); selection.clear()
        strokeBuf?.recycle(); strokeBuf = null
        clipTmp?.recycle(); clipTmp = null
        fxTmp?.recycle(); fxTmp = null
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
        d.dpi = dpi; d.paper = paper; d.active = active; d.palettes = palettes
        for (l in layers) {
            val c = PaintLayer(w, h, l.name, l.bmp.copy(Bitmap.Config.ARGB_8888, true))
            c.restore(l.state())
            c.vec = l.vec?.let { VectorLayers.copyDoc(it) }
            c.vb = l.vb?.copy()
            c.mask = l.mask?.copy(Bitmap.Config.ARGB_8888, true)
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

    /** New empty vector brush layer above the active layer: brush and eraser strokes are recorded and can be edited later. Undoable. */
    fun addVectorBrushLayer(): Boolean {
        if (layers.size >= maxLayers()) return false
        val l = PaintLayer(w, h, "Vector brush ${++seq}")
        l.vb = VBrush()
        insert(l, active + 1)
        return true
    }

    /** Re-render a vector brush layer from its strokes. */
    fun vbRender(l: PaintLayer) { VBRender.render(l, buffer()) }

    /** Replace the strokes of a vector brush layer (the layer is re-rendered) as one undo step. */
    fun vbEdit(l: PaintLayer, strokes: List<VStroke>): Boolean {
        val vb = l.vb ?: return false
        val before = ArrayList(vb.strokes)
        vb.strokes.clear(); vb.strokes.addAll(strokes)
        vbRender(l)
        history.push(VBEditEntry(this, l, before, ArrayList(strokes)))
        return true
    }

    /** Turn a vector brush layer into an ordinary painted layer (the pixels stay, the strokes are dropped). Undoable. */
    fun vbRasterize(l: PaintLayer): Boolean {
        val vb = l.vb ?: return false
        l.vb = null
        history.push(VBRasterizeEntry(l, vb))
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
        if (layers[active - 1].isVector) return false     // painting into a vector layer would desync its vector data
        val upIdx = active
        val upper = layers[upIdx]; val lower = layers[upIdx - 1]
        if (!upper.visible) return false
        if (lower.mask != null) return false                   // the mask of the lower layer would hide part of the merge
        if (Fx.active(lower.fx)) return false                  // the lower layer's live adjustments would also change the merged pixels: apply them first
        val backup = lower.bmp.copy(Bitmap.Config.ARGB_8888, true)
        val p = Paint()
        p.alpha = (255 * upper.opacity).roundToInt().coerceIn(0, 255)
        p.blendMode = upper.blend
        val um = upper.mask
        val upBmp = if (Fx.active(upper.fx)) bakedCopy(upper) else null
        if (um == null) {
            Canvas(lower.bmp).drawBitmap(upBmp ?: upper.bmp, 0f, 0f, p)
        } else {
            val tmp = (upBmp ?: upper.bmp).copy(Bitmap.Config.ARGB_8888, true)
            Canvas(tmp).drawBitmap(um, 0f, 0f, maskP)
            Canvas(lower.bmp).drawBitmap(tmp, 0f, 0f, p)
            tmp.recycle()
        }
        upBmp?.recycle()
        layers.removeAt(upIdx); active = upIdx - 1
        history.push(MergeEntry(this, upper, lower, backup, upIdx))
        return true
    }

    // ---- layer masks ----

    /** A stand-in layer whose pixels ARE the mask of [l]: the brush engine paints on it like on any layer. */
    fun maskProxy(l: PaintLayer): PaintLayer? = l.mask?.let { PaintLayer(w, h, "mask", it) }

    fun addMask(l: PaintLayer, init: MaskInit): Boolean {
        if (l.mask != null) return false
        val m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        when (init) {
            MaskInit.REVEAL -> m.eraseColor(Color.WHITE)
            MaskInit.HIDE -> {}
            MaskInit.SELECTION -> {
                val sm = selection.mask
                if (sm != null) Canvas(m).drawBitmap(sm, 0f, 0f, null) else m.eraseColor(Color.WHITE)
            }
        }
        l.mask = m
        history.push(MaskEntry(l, null, m, null, null))
        return true
    }

    fun deleteMask(l: PaintLayer): Boolean {
        val m = l.mask ?: return false
        l.mask = null
        history.push(MaskEntry(l, m, null, null, null))
        return true
    }

    fun invertMask(l: PaintLayer): Boolean {
        val m = l.mask ?: return false
        val n = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        n.eraseColor(Color.WHITE)
        Canvas(n).drawBitmap(m, 0f, 0f, Paint().apply { blendMode = BlendMode.DST_OUT })
        l.mask = n
        history.push(MaskEntry(l, m, n, null, null))
        return true
    }

    /** Bake the mask into the layer's pixels and remove it. Not for vector layers. */
    fun applyMask(l: PaintLayer): Boolean {
        val m = l.mask ?: return false
        if (l.isVector) return false
        val before = l.bmp
        val after = before.copy(Bitmap.Config.ARGB_8888, true)
        Canvas(after).drawBitmap(m, 0f, 0f, maskP)
        l.bmp = after; l.mask = null
        history.push(MaskEntry(l, m, null, before, after))
        return true
    }

    /** Fill the whole mask: reveal everything or hide everything (undoable). */
    fun fillMask(l: PaintLayer, reveal: Boolean): Boolean {
        val m = l.mask ?: return false
        val n = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (reveal) n.eraseColor(Color.WHITE)
        l.mask = n
        history.push(MaskEntry(l, m, n, null, null))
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

    fun referenceLayer(): PaintLayer? = layers.firstOrNull { it.reference }

    /** Make [l] the one reference layer (null = none) as ONE undo step. */
    fun setReference(l: PaintLayer?) {
        val changes = ArrayList<HistoryEntry>()
        for (x in layers) {
            val want = x === l
            if (x.reference != want) { val b = x.state(); x.reference = want; changes.add(PropEntry(x, b, x.state())) }
        }
        if (changes.size == 1) history.push(changes[0]) else if (changes.size > 1) history.push(GroupEntry(changes))
    }

    /** Record a property change (name / visibility / lock / opacity / blend) made since [before]. */
    fun pushProp(l: PaintLayer, before: LayerState) {
        val after = l.state()
        if (after != before) history.push(PropEntry(l, before, after))
    }

    // ---- history entries --------------------------------------------------

    /** Mask changes swap bitmap references, so entries from before and after stay valid in stack order. */
    private class MaskEntry(
        val l: PaintLayer, val maskBefore: Bitmap?, val maskAfter: Bitmap?, val bmpBefore: Bitmap?, val bmpAfter: Bitmap?
    ) : HistoryEntry {
        override val bytes: Long get() = (maskBefore?.byteCount?.toLong() ?: 0L) + (maskAfter?.byteCount?.toLong() ?: 0L) +
            (bmpBefore?.byteCount?.toLong() ?: 0L) + (bmpAfter?.byteCount?.toLong() ?: 0L)
        override fun undo() { l.mask = maskBefore; if (bmpBefore != null) l.bmp = bmpBefore }
        override fun redo() { l.mask = maskAfter; if (bmpAfter != null) l.bmp = bmpAfter }
    }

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

    private class BakeEntry(val l: PaintLayer, var saved: Bitmap, var fx: List<FxSpec>) : HistoryEntry {
        override val bytes: Long get() = l.byteSize
        private fun swap() { val cb = l.bmp; l.bmp = saved; saved = cb; val cf = l.fx; l.fx = fx; fx = cf }
        override fun undo() = swap()
        override fun redo() = swap()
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
