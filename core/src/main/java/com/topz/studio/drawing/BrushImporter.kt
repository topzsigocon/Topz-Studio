package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.IOException

/**
 * Turns foreign brush files into Topz Studio brushes: Procreate (.brush / .brushset), Photoshop (.abr) and Topz
 * (.topzbrush). Only the pictures (tip shape, grain texture) and the name are taken over; the other settings start
 * from sensible defaults and can be tuned in the brush editor. Use only brushes you own or are licensed to use.
 */
object BrushImporter {
    enum class Kind { TOPZ, PROCREATE, ABR }

    fun sniff(b: ByteArray): Kind {
        if (b.size >= 2 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()) return Kind.PROCREATE
        for (x in b) {
            val c = x.toInt()
            if (c == 32 || c == 9 || c == 10 || c == 13 || c == 0xEF || c == 0xBB || c == 0xBF) continue
            return if (c == '{'.code) Kind.TOPZ else Kind.ABR
        }
        return Kind.ABR
    }

    /** Decide how a picture encodes its shape: own transparency, dark ink on light paper, or light on dark. */
    fun autoMode(src: Bitmap): TipStore.Mode {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        var minA = 255
        var border = 0.0; var nb = 0
        for (y in 0 until h) for (x in 0 until w) {
            val c = px[y * w + x]
            val a = Color.alpha(c)
            if (a < minA) minA = a
            if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                border += (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0 * (a / 255.0) ; nb++
            }
        }
        if (minA < 200) return TipStore.Mode.ALPHA
        return if (border / maxOf(1, nb) > 0.5) TipStore.Mode.DARK else TipStore.Mode.LIGHT
    }

    private fun decode(png: ByteArray, max: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / s > max * 2) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return BitmapFactory.decodeByteArray(png, 0, png.size, o2)
    }

    private fun base(size: Float, spacing: Float, name: String, tip: String?) = Brush(
        name = name.trim().ifEmpty { "Imported" }.take(40), category = "Custom", size = size, hardness = 1f, spacing = spacing,
        minSize = 0.3f, smoothing = 0.2f, pressureOpacity = true, tipId = tip
    )

    /** Result of an import: the brushes plus a note for the user (what was skipped / what the file contained). */
    class Result(val brushes: List<Brush>, val note: String)

    private fun applyMapped(br: Brush, m: MappedBrush, useGrainKind: Boolean) {
        br.size = m.size; br.opacity = m.opacity; br.spacing = m.spacing; br.scatter = m.scatter
        br.angle = m.angle; br.angleJitter = m.angleJitter; br.roundness = m.roundness
        if (br.tipId == null) br.hardness = m.hardness
        br.pressureSize = m.pressureSize; br.pressureOpacity = m.pressureOpacity; br.minSize = m.minSize
        br.sizeJitter = m.sizeJitter; br.opacityJitter = m.opacityJitter; br.tilt = m.tilt; br.smoothing = m.smoothing
        br.taperStart = m.taperStart; br.taperEnd = m.taperEnd; br.mix = m.mix; br.angleFollow = m.angleFollow
        if (useGrainKind && m.grain != null) {
            br.grain = try { GrainKind.valueOf(m.grain) } catch (e: IllegalArgumentException) { GrainKind.NONE }
            br.grainStrength = m.grainStrength; br.grainScale = m.grainScale
        }
    }

    fun fromProcreate(file: java.io.File, baseName: String): Result {
        val out = ArrayList<Brush>()
        val diag = ArrayList<String>()
        var noPic = 0; var index = 0; var badPic = 0
        val found = ProcreateReader.scan(file, diag) { pb ->
            index++
            val name = pb.name ?: "$baseName $index"
            var tipId: String? = null
            pb.shapePng?.let { png ->
                val bmp = try { decode(png, TipStore.MAX_TIP) } catch (e: OutOfMemoryError) { null }
                if (bmp != null) { tipId = TipStore.put(TipStore.convert(bmp, autoMode(bmp), false, TipStore.MAX_TIP, true)); bmp.recycle() } else badPic++
            }
            val br = base(40f, 0.1f, name, tipId)
            pb.grainPng?.let { png ->
                val bmp = try { decode(png, TipStore.MAX_GRAIN) } catch (e: OutOfMemoryError) { null }
                if (bmp != null) {
                    br.grainId = TipStore.put(TipStore.convertGrain(bmp, autoMode(bmp), false))
                    br.grain = GrainKind.CUSTOM; br.grainStrength = 0.6f
                    bmp.recycle()
                } else badPic++
            }
            // the settings stored in the file (spacing, pressure, jitter, grain depth...) carry over
            pb.settings?.let { st -> applyMapped(br, ProcreateMap.map(st, name), br.grainId == null) }
            // a brush with no pictures of its own uses Procreate's built-in shape: it still comes in as a round brush
            if (br.tipId == null && br.grainId == null && br.grain == GrainKind.NONE) noPic++
            out.add(br)
        }
        if (found == 0) {
            val sample = diag.take(8).joinToString(", ") { it.takeLast(40) }
            throw IOException("No brushes found. The file holds ${diag.size}${if (diag.size >= 40) "+" else ""} file(s)" + if (sample.isNotEmpty()) ": $sample" else " (it is empty)")
        }
        val notes = ArrayList<String>()
        if (noPic > 0) notes.add("$noPic used built-in Procreate shapes (not stored in the file): their settings were copied but the tip is a plain round shape")
        if (badPic > 0) notes.add("$badPic picture(s) could not be read")
        return Result(out, notes.joinToString("; "))
    }

    fun fromAbr(bytes: ByteArray, baseName: String): List<Brush> {
        val tips = AbrReader.read(bytes)
        val out = ArrayList<Brush>()
        for ((i, t) in tips.withIndex()) {
            // the polarity of tip data differs between files: the empty background is on the border
            var sum = 0L; var n = 0
            for (x in 0 until t.w) { sum += t.alpha[x].toInt() and 255; sum += t.alpha[(t.h - 1) * t.w + x].toInt() and 255; n += 2 }
            for (y in 0 until t.h) { sum += t.alpha[y * t.w].toInt() and 255; sum += t.alpha[y * t.w + t.w - 1].toInt() and 255; n += 2 }
            val invert = sum / maxOf(1, n) > 127
            val px = IntArray(t.w * t.h) { k ->
                val a0 = t.alpha[k].toInt() and 255
                ((if (invert) 255 - a0 else a0) shl 24) or 0x00FFFFFF
            }
            val bmp = Bitmap.createBitmap(px, t.w, t.h, Bitmap.Config.ARGB_8888)
            val id = TipStore.put(TipStore.convert(bmp, TipStore.Mode.ALPHA, false, TipStore.MAX_TIP, true))
            bmp.recycle()
            out.add(base(50f, 0.15f, "$baseName ${i + 1}", id))
        }
        if (out.isEmpty()) throw IOException("No picture brushes found (round brushes are skipped)")
        return out
    }
}
