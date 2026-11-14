package com.topz.studio.document

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** A layer to be written: [pixels] returns the whole canvas as non-premultiplied ARGB (w*h). Called once. */
class PsdLayerOut(
    val name: String, val visible: Boolean, val opacity: Int, val blendKey: String,
    val clip: Boolean, val alphaLock: Boolean, val pixels: () -> IntArray
)

/** A layer that was read: pixels cover the rectangle (left, top, w, h) of the canvas, non-premultiplied ARGB. */
class PsdLayerIn(
    val name: String, val left: Int, val top: Int, val w: Int, val h: Int, val argb: IntArray,
    var opacity: Int, val blendKey: String, var visible: Boolean, val clip: Boolean, val alphaLock: Boolean
)

class PsdData(val w: Int, val h: Int, val dpi: Int, val layers: List<PsdLayerIn>, val composite: IntArray?)

/**
 * Adobe Photoshop (.psd) reader and writer for 8-bit RGB documents: layers with name, position, opacity, blend mode,
 * visibility, clipping, transparency lock, layer masks (baked into the layer's alpha on read) and the merged image.
 * The writer stores RLE-compressed layers trimmed to their content. 16-bit RGB and grayscale files are read;
 * CMYK / Lab / indexed, big (PSB) files, adjustment layers, smart objects and text are not supported
 * (their pixels are read when the file contains a rendered preview of the layer).
 */
object PsdFormat {
    const val MAX_SIDE = 16384
    const val MAX_PIXELS = 100_000_000L
    const val MAX_LAYERS = 512

    val blendKeys: List<Pair<String, String>> = listOf(
        "Normal" to "norm", "Multiply" to "mul ", "Screen" to "scrn", "Overlay" to "over", "Soft Light" to "sLit",
        "Hard Light" to "hLit", "Darken" to "dark", "Lighten" to "lite", "Color Dodge" to "div ", "Color Burn" to "idiv",
        "Difference" to "diff", "Exclusion" to "smud", "Hue" to "hue ", "Saturation" to "sat ", "Color" to "colr",
        "Luminosity" to "lum "
    )
    fun keyOf(blendName: String): String = blendKeys.firstOrNull { it.first == blendName }?.second ?: "norm"

    /** Photoshop blend key -> Topz Studio blend name (closest match for modes the app does not have). */
    fun nameOfKey(key: String): String = blendKeys.firstOrNull { it.second == key }?.first ?: when (key) {
        "lbrn" -> "Color Burn"; "lddg" -> "Color Dodge"; "dkCl" -> "Darken"; "lgCl" -> "Lighten"
        "vLit", "lLit", "pLit", "hMix" -> "Hard Light"; else -> "Normal"
    }

    // ================================================================ writer

    private class Out {
        val b = ByteArrayOutputStream()
        fun u8(v: Int) { b.write(v and 0xFF) }
        fun u16(v: Int) { b.write((v shr 8) and 0xFF); b.write(v and 0xFF) }
        fun i32(v: Int) { b.write(v ushr 24); b.write((v shr 16) and 0xFF); b.write((v shr 8) and 0xFF); b.write(v and 0xFF) }
        fun tag(s: String) { b.write(s.toByteArray(Charsets.ISO_8859_1)) }
        fun bytes(x: ByteArray) { b.write(x) }
        fun pad(n: Int) { while (b.size() % n != 0) b.write(0) }
        fun toByteArray(): ByteArray = b.toByteArray()
    }

    /** PackBits-encode [n] bytes of [src] starting at [off]. */
    private fun packRow(src: ByteArray, off: Int, n: Int, o: ByteArrayOutputStream) {
        var i = 0
        while (i < n) {
            var run = 1
            while (i + run < n && run < 128 && src[off + i + run] == src[off + i]) run++
            if (run >= 3 || (run == 2 && (i + 2 >= n))) {
                o.write(1 - run); o.write(src[off + i].toInt()); i += run
            } else {
                var j = i; var lit = 0
                while (j < n && lit < 128) {
                    if (j + 2 < n && src[off + j] == src[off + j + 1] && src[off + j] == src[off + j + 2]) break
                    j++; lit++
                }
                if (lit == 0) { lit = 1; j = i + 1 }
                o.write(lit - 1); o.write(src, off + i, lit); i = j
            }
        }
    }

    /** One channel (plane of w*h bytes) as RLE: compression code, row table and data. */
    private fun rleChannel(plane: ByteArray, w: Int, h: Int): ByteArray {
        val rows = ArrayList<ByteArray>(h)
        val tmp = ByteArrayOutputStream()
        for (y in 0 until h) { tmp.reset(); packRow(plane, y * w, w, tmp); rows.add(tmp.toByteArray()) }
        val o = Out()
        o.u16(1)
        for (r in rows) o.u16(r.size)
        for (r in rows) o.bytes(r)
        return o.toByteArray()
    }

    private fun pascal(name: String): ByteArray {
        val s = name.map { if (it.code in 32..126) it else '?' }.joinToString("").take(31)
        val o = Out(); o.u8(s.length); o.tag(s); o.pad(4)
        return o.toByteArray()
    }

    fun write(w: Int, h: Int, dpi: Int, layers: List<PsdLayerOut>, composite: IntArray, out: OutputStream) {
        require(w in 1..MAX_SIDE && h in 1..MAX_SIDE && composite.size == w * h)
        // ---- layers, compressed one at a time so only one canvas of pixels is in memory
        class Packed(val l: PsdLayerOut, val top: Int, val left: Int, val bottom: Int, val right: Int, val ch: List<ByteArray>)
        val packed = ArrayList<Packed>()
        for (l in layers) {
            val px = l.pixels()
            var x0 = w; var y0 = h; var x1 = 0; var y1 = 0
            for (y in 0 until h) { val r = y * w; for (x in 0 until w) if ((px[r + x] ushr 24) != 0) {
                if (x < x0) x0 = x; if (x + 1 > x1) x1 = x + 1; if (y < y0) y0 = y; y1 = y + 1 } }
            if (x1 <= x0 || y1 <= y0) {
                val empty = byteArrayOf(0, 0)
                packed.add(Packed(l, 0, 0, 0, 0, listOf(empty, empty, empty, empty)))
                continue
            }
            val cw = x1 - x0; val chh = y1 - y0
            val planes = Array(4) { ByteArray(cw * chh) }       // A, R, G, B
            for (y in 0 until chh) for (x in 0 until cw) {
                val c = px[(y + y0) * w + x + x0]; val i = y * cw + x
                planes[0][i] = (c ushr 24).toByte(); planes[1][i] = (c shr 16).toByte(); planes[2][i] = (c shr 8).toByte(); planes[3][i] = c.toByte()
            }
            packed.add(Packed(l, y0, x0, y1, x1, planes.map { rleChannel(it, cw, chh) }))
        }
        // ---- layer info
        val li = Out()
        li.u16(packed.size)
        val ids = intArrayOf(-1, 0, 1, 2)
        for (p in packed) {
            li.i32(p.top); li.i32(p.left); li.i32(p.bottom); li.i32(p.right)
            li.u16(4)
            for (k in 0 until 4) { li.u16(ids[k]); li.i32(p.ch[k].size) }
            li.tag("8BIM"); li.tag(p.l.blendKey.padEnd(4).take(4))
            li.u8(p.l.opacity.coerceIn(0, 255)); li.u8(if (p.l.clip) 1 else 0)
            li.u8((if (p.l.alphaLock) 1 else 0) or (if (p.l.visible) 0 else 2) or 8); li.u8(0)
            val ex = Out()
            ex.i32(0); ex.i32(0)
            ex.bytes(pascal(p.l.name))
            val uni = p.l.name.take(255)
            ex.tag("8BIM"); ex.tag("luni"); ex.i32(4 + uni.length * 2)
            ex.i32(uni.length)
            for (c in uni) ex.u16(c.code)
            ex.pad(4)
            val eb = ex.toByteArray()
            li.i32(eb.size); li.bytes(eb)
        }
        for (p in packed) for (k in 0 until 4) li.bytes(p.ch[k])
        if (li.b.size() % 2 != 0) li.u8(0)
        val liBytes = li.toByteArray()
        // ---- merged image (RGB, RLE)
        val planes = Array(3) { ByteArray(w * h) }
        for (i in 0 until w * h) { val c = composite[i]; planes[0][i] = (c shr 16).toByte(); planes[1][i] = (c shr 8).toByte(); planes[2][i] = c.toByte() }
        val rows = ArrayList<ByteArray>(3 * h)
        val tmp = ByteArrayOutputStream()
        for (c in 0 until 3) for (y in 0 until h) { tmp.reset(); packRow(planes[c], y * w, w, tmp); rows.add(tmp.toByteArray()) }
        // ---- assemble
        val o = Out()
        o.tag("8BPS"); o.u16(1); o.bytes(ByteArray(6)); o.u16(3); o.i32(h); o.i32(w); o.u16(8); o.u16(3)
        o.i32(0)                                           // colour mode data
        val res = Out()
        res.tag("8BIM"); res.u16(1005); res.u16(0); res.i32(16)
        val fixed = dpi.coerceIn(1, 32000) shl 16
        res.i32(fixed); res.u16(1); res.u16(1); res.i32(fixed); res.u16(1); res.u16(1)
        o.i32(res.b.size()); o.bytes(res.toByteArray())
        val sec = Out()
        if (packed.isNotEmpty()) { sec.i32(liBytes.size); sec.bytes(liBytes) } else sec.i32(0)
        sec.i32(0)                                         // global layer mask info
        o.i32(sec.b.size()); o.bytes(sec.toByteArray())
        o.u16(1)
        for (r in rows) o.u16(r.size)
        out.write(o.toByteArray())
        for (r in rows) out.write(r)
        out.flush()
    }

    // ================================================================ reader

    private class C(val b: ByteArray, var p: Int = 0) {
        fun need(n: Int) { if (n < 0 || p + n > b.size) throw IOException("The PSD file is damaged or cut off") }
        fun u8(): Int { need(1); return b[p++].toInt() and 0xFF }
        fun u16(): Int { need(2); val v = ((b[p].toInt() and 0xFF) shl 8) or (b[p + 1].toInt() and 0xFF); p += 2; return v }
        fun i16(): Int = u16().let { if (it >= 0x8000) it - 0x10000 else it }
        fun i32(): Int { need(4); val v = ((b[p].toInt() and 0xFF) shl 24) or ((b[p + 1].toInt() and 0xFF) shl 16) or ((b[p + 2].toInt() and 0xFF) shl 8) or (b[p + 3].toInt() and 0xFF); p += 4; return v }
        fun tag(): String { need(4); val s = String(b, p, 4, Charsets.ISO_8859_1); p += 4; return s }
        fun skip(n: Int) { need(n); p += n }
    }

    private class Rec(val top: Int, val left: Int, val bottom: Int, val right: Int) {
        var chIds = IntArray(0); var chLen = IntArray(0)
        var key = "norm"; var opacity = 255; var clip = false; var flags = 0
        var name = ""; var section = 0
        var hasMask = false; var mTop = 0; var mLeft = 0; var mBottom = 0; var mRight = 0; var mDefault = 0; var mDisabled = false
        val w get() = right - left
        val h get() = bottom - top
    }

    /** Decode one channel (rows of [w] samples, [bpp] bytes each) to 8-bit samples. */
    private fun channel(b: ByteArray, start: Int, len: Int, w: Int, h: Int, bpp: Int): ByteArray {
        if (len < 2) throw IOException("The PSD file is damaged")
        val c = C(b, start)
        val comp = c.u16()
        val end = start + len
        return decodeData(b, c.p, end, comp, w, h, bpp)
    }

    private fun decodeData(b: ByteArray, at: Int, end: Int, comp: Int, w: Int, h: Int, bpp: Int): ByteArray {
        val rowBytes = w * bpp
        val raw = ByteArray(rowBytes * h)
        when (comp) {
            0 -> { if (at + raw.size > end || end > b.size) throw IOException("The PSD file is damaged"); System.arraycopy(b, at, raw, 0, raw.size) }
            1 -> {
                val c = C(b, at)
                val counts = IntArray(h) { c.u16() }
                var p = c.p
                for (y in 0 until h) {
                    unpack(b, p, minOf(end, p + counts[y]), raw, y * rowBytes, rowBytes)
                    p += counts[y]
                }
            }
            2, 3 -> {
                val inf = Inflater()
                try {
                    inf.setInput(b, at, end - at)
                    var o = 0
                    while (o < raw.size) { val n = inf.inflate(raw, o, raw.size - o); if (n == 0 && (inf.finished() || inf.needsInput())) break; o += n }
                    if (o != raw.size) throw IOException("The PSD file is damaged")
                } catch (e: DataFormatException) { throw IOException("The PSD file is damaged") } finally { inf.end() }
                if (comp == 3) {
                    // prediction: every row stores differences to the previous sample
                    if (bpp == 1) for (y in 0 until h) for (x in 1 until w) raw[y * w + x] = (raw[y * w + x] + raw[y * w + x - 1]).toByte()
                    else for (y in 0 until h) for (x in 1 until w) {
                        val i = (y * w + x) * 2; val j = i - 2
                        val v = (((raw[i].toInt() and 0xFF) shl 8) or (raw[i + 1].toInt() and 0xFF)) + (((raw[j].toInt() and 0xFF) shl 8) or (raw[j + 1].toInt() and 0xFF))
                        raw[i] = (v shr 8).toByte(); raw[i + 1] = v.toByte()
                    }
                }
            }
            else -> throw IOException("Unsupported PSD compression")
        }
        if (bpp == 1) return raw
        val a = ByteArray(w * h)
        for (i in a.indices) a[i] = raw[i * 2]
        return a
    }

    private fun unpack(src: ByteArray, s: Int, e: Int, dst: ByteArray, d: Int, want: Int) {
        var i = s; var o = 0
        while (i < e && o < want) {
            val n = src[i++].toInt()
            if (n >= 0) {
                val c = n + 1
                if (i + c > e || o + c > want) throw IOException("The PSD file is damaged")
                System.arraycopy(src, i, dst, d + o, c); i += c; o += c
            } else if (n != -128) {
                val c = 1 - n
                if (i >= e || o + c > want) throw IOException("The PSD file is damaged")
                java.util.Arrays.fill(dst, d + o, d + o + c, src[i]); i++; o += c
            }
        }
        if (o != want) throw IOException("The PSD file is damaged")
    }

    fun read(bytes: ByteArray): PsdData {
        val c = C(bytes)
        if (bytes.size < 30 || c.tag() != "8BPS") throw IOException("Not a Photoshop file")
        val ver = c.u16()
        if (ver == 2) throw IOException("Large (PSB) Photoshop files are not supported")
        if (ver != 1) throw IOException("Unsupported PSD version")
        c.skip(6)
        val nch = c.u16(); val h = c.i32(); val w = c.i32(); val depth = c.u16(); val mode = c.u16()
        if (w !in 1..MAX_SIDE || h !in 1..MAX_SIDE || w.toLong() * h > MAX_PIXELS) throw IOException("This PSD canvas is too large for Topz Studio")
        if (depth != 8 && depth != 16) throw IOException("Only 8-bit and 16-bit PSD files are supported")
        if (mode != 3 && mode != 1) throw IOException("Only RGB and grayscale PSD files are supported (this one uses another colour mode)")
        val bpp = depth / 8
        c.skip(c.i32().also { if (it < 0) throw IOException("The PSD file is damaged") })        // colour mode data
        // image resources: dpi
        var dpi = 300
        val resLen = c.i32(); if (resLen < 0) throw IOException("The PSD file is damaged")
        c.need(resLen)
        val resEnd = c.p + resLen
        try {
            while (c.p + 12 <= resEnd) {
                if (c.tag() != "8BIM") break
                val id = c.u16()
                val nl = c.u8(); c.skip(nl); if ((nl + 1) % 2 != 0) c.skip(1)
                val sz = c.i32()
                if (sz < 0 || c.p + sz > resEnd) break
                if (id == 1005 && sz >= 4) { val save = c.p; dpi = (c.i32() ushr 16).coerceIn(1, 2400); c.p = save }
                c.skip(sz); if (sz % 2 != 0 && c.p < resEnd) c.skip(1)
            }
        } catch (e: IOException) { /* resources are optional */ }
        c.p = resEnd
        // layer and mask info
        val lmLen = c.i32(); if (lmLen < 0) throw IOException("The PSD file is damaged")
        c.need(lmLen)
        val lmEnd = c.p + lmLen
        val layers = ArrayList<PsdLayerIn>()
        if (lmLen > 4) {
            val liLen = c.i32()
            if (liLen > 0) layers.addAll(readLayers(c, minOf(lmEnd, c.p + liLen), w, h, bpp))
        }
        c.p = lmEnd
        // merged image
        var composite: IntArray? = null
        if (c.p + 2 <= bytes.size && (mode == 3 && nch >= 3 || mode == 1 && nch >= 1)) {
            try {
                val comp = c.u16()
                val planeCount = if (mode == 3) minOf(nch, if (nch >= 4) 4 else 3) else 1
                val planes = ArrayList<ByteArray>()
                if (comp == 1) {
                    val counts = IntArray(nch * h) { c.u16() }
                    var p = c.p
                    for (k in 0 until planeCount) {
                        val raw = ByteArray(w * bpp * h)
                        for (y in 0 until h) { val n = counts[k * h + y]; unpack(bytes, p, minOf(bytes.size, p + n), raw, y * w * bpp, w * bpp); p += n }
                        planes.add(if (bpp == 1) raw else ByteArray(w * h) { raw[it * 2] })
                    }
                } else if (comp == 0) {
                    var p = c.p
                    for (k in 0 until planeCount) {
                        if (p + w * h * bpp > bytes.size) throw IOException("cut")
                        val raw = bytes.copyOfRange(p, p + w * h * bpp); p += raw.size
                        planes.add(if (bpp == 1) raw else ByteArray(w * h) { raw[it * 2] })
                    }
                }
                if (planes.size == planeCount) {
                    composite = IntArray(w * h) { i ->
                        if (mode == 3) {
                            val r = planes[0][i].toInt() and 0xFF; val g = planes[1][i].toInt() and 0xFF; val b2 = planes[2][i].toInt() and 0xFF
                            (255 shl 24) or (r shl 16) or (g shl 8) or b2
                        } else { val g = planes[0][i].toInt() and 0xFF; (255 shl 24) or (g shl 16) or (g shl 8) or g }
                    }
                }
            } catch (e: IOException) { composite = null }
        }
        if (layers.isEmpty() && composite == null) throw IOException("This PSD file has no readable image data")
        return PsdData(w, h, dpi, layers, composite)
    }

    private fun readLayers(c: C, end: Int, cw: Int, ch: Int, bpp: Int): List<PsdLayerIn> {
        var count = c.i16(); if (count < 0) count = -count
        if (count > MAX_LAYERS * 4) throw IOException("This PSD has too many layers")
        val recs = ArrayList<Rec>()
        for (i in 0 until count) {
            val top = c.i32(); val left = c.i32(); val bottom = c.i32(); val right = c.i32()
            val r = Rec(top, left, bottom, right)
            if (r.w < 0 || r.h < 0 || r.w > 40000 || r.h > 40000) throw IOException("The PSD file is damaged")
            val n = c.u16()
            if (n > 56) throw IOException("The PSD file is damaged")
            r.chIds = IntArray(n); r.chLen = IntArray(n)
            for (k in 0 until n) { r.chIds[k] = c.i16(); r.chLen[k] = c.i32() }
            if (c.tag() != "8BIM") throw IOException("The PSD file is damaged")
            r.key = c.tag(); r.opacity = c.u8(); r.clip = c.u8() != 0; r.flags = c.u8(); c.skip(1)
            val exLen = c.i32(); if (exLen < 0) throw IOException("The PSD file is damaged")
            c.need(exLen)
            val exEnd = c.p + exLen
            val mLen = c.i32()
            if (mLen >= 20) {
                val s = c.p
                r.mTop = c.i32(); r.mLeft = c.i32(); r.mBottom = c.i32(); r.mRight = c.i32(); r.mDefault = c.u8(); val mf = c.u8()
                r.mDisabled = (mf and 2) != 0; r.hasMask = true
                c.p = s
            }
            c.skip(maxOf(0, mLen))
            val brLen = c.i32(); c.skip(maxOf(0, brLen))
            if (c.p < exEnd) {
                val nl = c.u8(); r.name = String(c.b, c.p, minOf(nl, c.b.size - c.p), Charsets.ISO_8859_1); c.skip(nl)
                val used = 1 + nl; c.skip((4 - used % 4) % 4)
            }
            // additional layer information: unicode name and group markers
            while (c.p + 12 <= exEnd) {
                var sig = c.tag()
                if (sig != "8BIM" && sig != "8B64") { c.p -= 3; continue }   // alignment padding
                val key = c.tag(); val len = c.i32()
                if (len < 0 || c.p + len > exEnd) break
                val bs = c.p
                if (key == "luni" && len >= 4) {
                    val n = c.i32()
                    if (n in 0..len / 2) { val sb = StringBuilder(); for (k in 0 until n) sb.append(c.u16().toChar()); r.name = sb.toString() }
                } else if (key == "lsct" && len >= 4) r.section = c.i32()
                c.p = bs + len
                if (len % 2 != 0 && c.p < exEnd) c.skip(1)
            }
            c.p = exEnd
            recs.add(r)
        }
        // channel data, in the same order as the records
        val out = ArrayList<PsdLayerIn>()
        val groups = ArrayList<IntArray>()          // [startIndexInOut]
        for (r in recs) {
            val chData = HashMap<Int, ByteArray>()
            var maskData: ByteArray? = null
            for (k in r.chIds.indices) {
                val len = r.chLen[k]
                if (len < 0 || c.p + len > c.b.size) throw IOException("The PSD file is damaged")
                val id = r.chIds[k]
                try {
                    if (id in -1..2) { if (r.w > 0 && r.h > 0) chData[id] = channel(c.b, c.p, len, r.w, r.h, bpp) }
                    else if (id == -2 && r.hasMask && !r.mDisabled) {
                        val mw = r.mRight - r.mLeft; val mh = r.mBottom - r.mTop
                        if (mw in 1..40000 && mh in 1..40000 && mw.toLong() * mh < 150_000_000L) maskData = channel(c.b, c.p, len, mw, mh, bpp)
                    }
                } catch (e: IOException) { /* a damaged channel is skipped */ }
                c.p += len
            }
            when (r.section) {
                3 -> { groups.add(intArrayOf(out.size)); continue }
                1, 2 -> {
                    if (groups.isNotEmpty()) {
                        val st = groups.removeAt(groups.size - 1)[0]
                        val hidden = (r.flags and 2) != 0
                        for (i in st until out.size) {
                            val l = out[i]
                            if (hidden) l.visible = false
                            l.opacity = (l.opacity * r.opacity / 255)
                        }
                    }
                    continue
                }
            }
            if (r.w <= 0 || r.h <= 0) {
                if (r.w == 0 || r.h == 0) { out.add(PsdLayerIn(r.name.ifEmpty { "Layer" }, 0, 0, 1, 1, IntArray(1), r.opacity, r.key, (r.flags and 2) == 0, r.clip, (r.flags and 1) != 0)) }
                continue
            }
            val n = r.w * r.h
            val red = chData[0]; val grn = chData[1]; val blu = chData[2]; val alp = chData[-1]
            val px = IntArray(n)
            for (i in 0 until n) {
                val rr = (red?.get(i) ?: 0).toInt() and 0xFF
                val gg = (if (grn != null) grn[i] else red?.get(i) ?: 0).toInt() and 0xFF
                val bb = (if (blu != null) blu[i] else red?.get(i) ?: 0).toInt() and 0xFF
                var a = if (alp != null) alp[i].toInt() and 0xFF else 255
                val md = maskData
                if (md != null) {
                    val x = r.left + i % r.w; val y = r.top + i / r.w
                    val mx = x - r.mLeft; val my = y - r.mTop
                    val m = if (mx in 0 until (r.mRight - r.mLeft) && my in 0 until (r.mBottom - r.mTop)) md[my * (r.mRight - r.mLeft) + mx].toInt() and 0xFF else r.mDefault
                    a = a * m / 255
                }
                px[i] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
            out.add(PsdLayerIn(r.name.ifEmpty { "Layer" }, r.left, r.top, r.w, r.h, px, r.opacity, r.key, (r.flags and 2) == 0, r.clip, (r.flags and 1) != 0))
            if (out.size > MAX_LAYERS) throw IOException("This PSD has too many layers")
        }
        return out
    }
}
