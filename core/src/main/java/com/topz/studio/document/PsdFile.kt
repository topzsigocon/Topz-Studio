package com.topz.studio.document

import android.graphics.Bitmap
import android.graphics.Color
import com.topz.studio.drawing.Blends
import com.topz.studio.drawing.Fx
import com.topz.studio.drawing.PaintDocument
import com.topz.studio.drawing.PaintLayer
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Glue between [PsdFormat] (pure file format) and the painting document. */
object PsdFile {
    fun isPsd(head: ByteArray): Boolean =
        head.size >= 4 && head[0] == '8'.code.toByte() && head[1] == 'B'.code.toByte() && head[2] == 'P'.code.toByte() && head[3] == 'S'.code.toByte()

    /** [composite] is the flattened picture as shown on the canvas (used for the PSD's preview image). */
    fun write(doc: PaintDocument, composite: Bitmap, out: OutputStream) {
        val w = doc.w; val h = doc.h
        val layers = doc.layers.map { l ->
            PsdLayerOut(
                l.name, l.visible, (l.opacity.coerceIn(0f, 1f) * 255f).roundToInt(), PsdFormat.keyOf(Blends.nameOf(l.blend)), l.clip, l.alphaLock
            ) { val a = IntArray(w * h); l.bmp.getPixels(a, 0, w, 0, 0, w, h)
                Fx.apply(l.fx, a)        // live adjustments are baked into the exported pixels
                // the layer mask is baked into the alpha channel (PSD layer masks are not written)
                l.mask?.let { mk -> val m = IntArray(w * h); mk.getPixels(m, 0, w, 0, 0, w, h)
                    for (i in a.indices) { val al = (a[i] ushr 24) * (m[i] ushr 24) / 255; a[i] = (al shl 24) or (a[i] and 0xFFFFFF) } }
                a }
        }
        val comp = IntArray(w * h)
        composite.getPixels(comp, 0, w, 0, 0, w, h)
        for (i in comp.indices) comp[i] = comp[i] or 0xFF000000.toInt()
        PsdFormat.write(w, h, doc.dpi, layers, comp, out)
    }

    fun read(bytes: ByteArray): PaintDocument {
        val d = PsdFormat.read(bytes)
        val doc = PaintDocument(d.w, d.h, false)
        doc.dpi = d.dpi; doc.paper = Color.WHITE
        val count = if (d.layers.isEmpty()) 1 else d.layers.size
        if (count > doc.maxLayers()) throw IOException("This PSD has $count layers; this device can hold ${doc.maxLayers()} at ${d.w} x ${d.h}")
        if (d.layers.isEmpty()) {
            val bmp = Bitmap.createBitmap(d.w, d.h, Bitmap.Config.ARGB_8888)
            bmp.setPixels(d.composite!!, 0, d.w, 0, 0, d.w, d.h)
            doc.layers.add(PaintLayer(d.w, d.h, "Background", bmp))
        } else {
            for (l in d.layers) {
                val bmp = Bitmap.createBitmap(d.w, d.h, Bitmap.Config.ARGB_8888)
                val x0 = max(l.left, 0); val y0 = max(l.top, 0)
                val x1 = min(l.left + l.w, d.w); val y1 = min(l.top + l.h, d.h)
                if (x1 > x0 && y1 > y0) bmp.setPixels(l.argb, (y0 - l.top) * l.w + (x0 - l.left), l.w, x0, y0, x1 - x0, y1 - y0)
                val pl = PaintLayer(d.w, d.h, l.name.take(60), bmp)
                pl.visible = l.visible; pl.opacity = (l.opacity.coerceIn(0, 255) / 255f); pl.clip = l.clip; pl.alphaLock = l.alphaLock
                pl.blend = Blends.all.firstOrNull { it.first == PsdFormat.nameOfKey(l.blendKey) }?.second ?: Blends.all[0].second
                doc.layers.add(pl)
            }
        }
        doc.active = doc.layers.size - 1
        return doc
    }

    fun read(input: InputStream): PaintDocument {
        val b = input.readBytes()
        if (b.size > 600L * 1024 * 1024) throw IOException("PSD file is too large")
        return read(b)
    }
}
