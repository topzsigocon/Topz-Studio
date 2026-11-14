package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import com.topz.studio.vector.Doc
import com.topz.studio.vector.Kind
import com.topz.studio.vector.Layer
import com.topz.studio.vector.Node
import com.topz.studio.vector.Render
import com.topz.studio.vector.VObj
import org.json.JSONObject

/**
 * Vector layers: a [PaintLayer] whose content is a vector [Doc] (the Vec.Draw engine). The layer's bitmap is a
 * cache of the vector drawing rasterised at canvas resolution, so compositing, blend modes, opacity, export and
 * layer thumbnails work exactly like for painted layers. The vector document uses 1 canvas pixel = 1/96 inch.
 */
object VectorLayers {
    /** Canvas pixels per millimetre of the vector document. */
    const val PX_PER_MM = 96f / 25.4f

    fun newDoc(w: Int, h: Int): Doc = Doc().also { d ->
        d.w = w / PX_PER_MM; d.h = h / PX_PER_MM
        d.unit = "px"; d.grid = 16f / PX_PER_MM
    }

    /** Keep the vector page exactly the size of the canvas (the page size cannot change on a layer). */
    fun normalize(vec: Doc, w: Int, h: Int) { vec.w = w / PX_PER_MM; vec.h = h / PX_PER_MM }

    /** Redraw the layer bitmap from its vector content. */
    fun render(layer: PaintLayer) {
        val vec = layer.vec ?: return
        layer.bmp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(layer.bmp)
        c.scale(PX_PER_MM, PX_PER_MM)
        Render.drawAll(c, vec)
    }

    fun copyDoc(d: Doc): Doc = Doc.fromJson(JSONObject(d.toJson().toString()))

    /** Move / scale [objs] so that they fit in the page of [vec] (centred, at most 90 % of the page when too big). */
    fun fitInto(vec: Doc, objs: List<VObj>) {
        if (objs.isEmpty()) return
        val b = RectF(objs[0].bounds()); objs.forEach { b.union(it.bounds()) }
        val page = RectF(0f, 0f, vec.w, vec.h)
        val m = Matrix()
        if (b.width() > 0f && b.height() > 0f) {
            val s = if (b.width() > vec.w || b.height() > vec.h) minOf(vec.w * 0.9f / b.width(), vec.h * 0.9f / b.height()) else 1f
            if (!page.contains(b) || s != 1f) {
                m.setScale(s, s, b.left, b.top)
                val nb = RectF(); m.mapRect(nb, b)
                m.postTranslate((vec.w - nb.width()) / 2 - nb.left, (vec.h - nb.height()) / 2 - nb.top)
            }
        }
        val k = m.mapRadius(1f)
        for (o in objs) { o.transform(m); o.fRot = 0f; o.strokeW *= k; o.layer = 0 }
    }
}

/**
 * Builds one vector [Doc] out of a whole painting so it can be exported as SVG or PDF. Vector layers stay vector
 * (paths, text); painted layers are embedded as images. Layer opacity and visibility are kept; blend modes cannot
 * be expressed in SVG / PDF and are exported as Normal.
 */
object UnifiedExport {
    fun toVecDoc(src: PaintDocument): Doc {
        val d = Doc()
        d.w = src.w / VectorLayers.PX_PER_MM; d.h = src.h / VectorLayers.PX_PER_MM; d.unit = "px"
        d.layers.clear()
        d.layers.add(Layer("Paper"))
        val paper = VObj(Kind.PATH)
        paper.fill = src.paper or 0xFF000000.toInt(); paper.stroke = null; paper.closed = true
        paper.nodes = mutableListOf(Node(0f, 0f), Node(d.w, 0f), Node(d.w, d.h), Node(0f, d.h))
        paper.layer = 0
        d.objs.add(paper)
        src.layers.forEachIndexed { li, l ->
            val uidOffset = (li + 1) * 1_000_000
            val vec = l.vec
            if (vec != null) {
                val base = d.layers.size
                for (vl in vec.layers) d.layers.add(Layer(l.name + " / " + vl.name, l.visible && vl.visible, false, l.opacity * vl.opacity))
                for (o in vec.objs) {
                    val c = o.copy()
                    c.layer = base + o.layer.coerceIn(0, vec.layers.lastIndex)
                    if (c.uid != 0) c.uid += uidOffset
                    if (c.clipUid != 0) c.clipUid += uidOffset
                    d.objs.add(c)
                }
            } else {
                d.layers.add(Layer(l.name, l.visible, false, l.opacity))
                val img = VObj(Kind.IMAGE)
                val mk = l.mask
                img.bmp = if (mk == null) l.bmp else {
                    val baked = l.bmp.copy(Bitmap.Config.ARGB_8888, true)
                    Canvas(baked).drawBitmap(mk, 0f, 0f, Paint().apply { blendMode = BlendMode.DST_IN })
                    baked
                }
                img.rect = RectF(0f, 0f, d.w, d.h)
                img.layer = d.layers.lastIndex
                img.fill = null; img.stroke = null
                d.objs.add(img)
            }
        }
        return d
    }
}
