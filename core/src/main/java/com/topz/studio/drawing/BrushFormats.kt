package com.topz.studio.drawing

import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/** A brush tip read from a foreign brush file: [alpha] is w*h bytes, 255 = full paint (polarity is not yet settled). */
class RawTip(val w: Int, val h: Int, val alpha: ByteArray)

/** One brush found in a Procreate file: PNG bytes of its shape / grain pictures and, if readable, its name. */
class ProcreateBrush(val name: String?, val shapePng: ByteArray?, val grainPng: ByteArray?, val settings: Map<String, Any?>? = null)

/** Brush settings derived from a Procreate brush (see [ProcreateMap]); values already in Topz Studio units. */
class MappedBrush(
    val size: Float, val opacity: Float, val spacing: Float, val scatter: Float, val angle: Float, val angleJitter: Float,
    val roundness: Float, val hardness: Float, val pressureSize: Boolean, val pressureOpacity: Boolean, val minSize: Float,
    val sizeJitter: Float, val opacityJitter: Float, val tilt: Float, val smoothing: Float, val taperStart: Float,
    val taperEnd: Float, val mix: Float, val angleFollow: Boolean,
    /** one of NONE PAPER CHARCOAL CANVAS CRAYON WATER, or null when the brush has no grain */
    val grain: String?, val grainStrength: Float, val grainScale: Float
)

/**
 * Maps the settings stored in a Procreate Brush.archive (plain numbers such as plotSpacing, dynamicsPressureSize,
 * grainDepth) onto Topz Studio brush settings. The shape and grain pictures that Procreate ships with the app are not
 * part of the file, so the tip stays round (a flat brush gets a flat tip) and a built-in grain is replaced by the
 * closest procedural texture chosen from its file name. The result is an approximation to tune by hand.
 */
object ProcreateMap {
    fun map(s: Map<String, Any?>, name: String): MappedBrush {
        fun f(k: String): Float? = (s[k] as? Number)?.toFloat()
        fun b(k: String): Boolean = s[k] as? Boolean ?: false
        fun fs(k: String): String? = (s[k] as? String)?.takeIf { it != "\$null" && it.isNotBlank() }
        val n = name.lowercase()
        val maxOp = (f("maxOpacity") ?: 1f).coerceIn(0.05f, 1f)
        val paintOp = (f("paintOpacity") ?: 1f).coerceIn(0.05f, 1f)
        val pressSize = (f("dynamicsPressureSize") ?: 0f).coerceIn(0f, 1f)
        val pressOp = (f("dynamicsPressureOpacity") ?: 0f).coerceIn(0f, 1f)
        var rot = (f("shapeRotation") ?: 0f) * 360f
        while (rot > 180f) rot -= 360f
        while (rot < -180f) rot += 360f
        val flat = n.contains("flat") || n.contains("chisel")
        val wet = n.contains("wet") || n.contains("wash") || n.contains("water") || n.contains("damp") || (f("dynamicsMix") ?: 0f) > 0.05f
        val tl = { k: String -> val v = f(k) ?: 0f; if (v in 0.01f..0.5f) (v * 0.5f).coerceAtMost(0.4f) else 0f }
        // grain from the file name of Procreate's bundled texture
        val gp = fs("bundledGrainPath")?.lowercase()
        val kind: String? = when {
            gp == null || gp.contains("blank") -> null
            gp.contains("canvas") || gp.contains("linen") || gp.contains("cloth") -> "CANVAS"
            gp.contains("paper") -> "PAPER"
            gp.contains("charcoal") || gp.contains("chalk") || gp.contains("pastel") -> "CHARCOAL"
            gp.contains("cloud") || gp.contains("water") || gp.contains("agate") || gp.contains("aggate") || gp.contains("marble") -> "WATER"
            gp.contains("bark") || gp.contains("brick") || gp.contains("grunge") || gp.contains("dry") || gp.contains("stone") || gp.contains("rough") || gp.contains("sponge") -> "CRAYON"
            else -> "PAPER"
        }
        return MappedBrush(
            size = (8f + (f("paintSize") ?: 0.15f).coerceIn(0f, 1f) * 80f),
            opacity = (paintOp * maxOp).coerceIn(0.05f, 1f),
            spacing = (f("plotSpacing") ?: 0.1f).coerceIn(0.02f, 3f),
            scatter = ((f("plotJitter") ?: 0f) * 0.6f).coerceIn(0f, 2f),
            angle = rot, angleJitter = if (b("shapeRandomise")) 1f else 0f,
            roundness = (f("shapeRoundness") ?: 1f).coerceIn(0.05f, 1f).let { if (flat) minOf(it, 0.3f) else it },
            hardness = if (wet) 0.75f else 1f,
            pressureSize = pressSize > 0.05f, pressureOpacity = pressOp > 0.05f,
            minSize = (1f - pressSize).coerceIn(0.05f, 1f),
            sizeJitter = (f("dynamicsJitterSize") ?: 0f).coerceIn(0f, 1f), opacityJitter = (f("dynamicsJitterOpacity") ?: 0f).coerceIn(0f, 1f),
            tilt = (f("dynamicsTiltSize") ?: 0f).coerceIn(0f, 1f),
            smoothing = (f("plotSmoothing") ?: 0f).coerceIn(0f, 0.9f),
            taperStart = tl("taperStartLength"), taperEnd = tl("taperEndLength"),
            mix = ((f("dynamicsMix") ?: 0f) * 0.6f).coerceIn(0f, 1f), angleFollow = b("oriented"),
            grain = kind, grainStrength = ((f("grainDepth") ?: 1f) * 0.75f).coerceIn(0f, 1f), grainScale = (f("textureScale") ?: 1f).coerceIn(0.25f, 8f)
        )
    }
}

/**
 * Reader for Photoshop `.abr` brush files: sampled (picture) tips of versions 1, 2 and 6+. Computed (round) tips
 * are skipped. The sample header is located by validating its structure (rectangle, depth, compression and a
 * decodable pixel block) instead of relying on fixed offsets, so small differences between versions do not matter.
 */
object AbrReader {
    private const val MAX_TIPS = 300
    private const val MAX_SIDE = 4096

    private class R(val b: ByteArray) {
        fun u8(p: Int): Int = b[p].toInt() and 0xFF
        fun u16(p: Int): Int = (u8(p) shl 8) or u8(p + 1)
        fun i32(p: Int): Long = ((u8(p).toLong() shl 24) or (u8(p + 1).toLong() shl 16) or (u8(p + 2).toLong() shl 8) or u8(p + 3).toLong()).let { if (it >= 0x80000000L) it - 0x100000000L else it }
        fun tag(p: Int): String = String(b, p, 4, Charsets.ISO_8859_1)
    }

    fun read(bytes: ByteArray): List<RawTip> {
        if (bytes.size < 8) throw IOException("Not a brush file")
        val r = R(bytes)
        val ver = r.u16(0)
        val out = ArrayList<RawTip>()
        when (ver) {
            1, 2 -> {
                val count = r.u16(2)
                var p = 4
                for (i in 0 until count) {
                    if (p + 6 > bytes.size || out.size >= MAX_TIPS) break
                    val type = r.u16(p); val size = r.i32(p + 2)
                    val s = p + 6
                    if (size < 0 || s + size > bytes.size) break
                    if (type == 2) parseItem(r, s, (s + size).toInt())?.let { out.add(it) }
                    p = (s + size).toInt()
                }
            }
            6, 7, 8, 9, 10 -> {
                var p = 4
                while (p + 12 <= bytes.size && out.size < MAX_TIPS) {
                    if (r.tag(p) != "8BIM") {
                        // resynchronise on the next section marker
                        var q = p + 1
                        while (q + 4 <= bytes.size && r.tag(q) != "8BIM") q++
                        p = q; continue
                    }
                    val name = r.tag(p + 4); val size = r.i32(p + 8)
                    val s = p + 12
                    if (size < 0 || s + size > bytes.size) break
                    if (name == "samp") readSamples(r, s, (s + size).toInt(), out)
                    p = (s + size).toInt()
                }
            }
            else -> throw IOException("Unsupported brush file version $ver")
        }
        return out
    }

    private fun readSamples(r: R, start: Int, end: Int, out: MutableList<RawTip>) {
        var p = start
        while (p + 4 <= end && out.size < MAX_TIPS) {
            val len = r.i32(p)
            if (len <= 0 || p + 4 + len > end) break
            parseItem(r, p + 4, (p + 4 + len).toInt())?.let { out.add(it) }
            p = (p + 4 + len).toInt()
            while (p % 4 != 0 && p < end) p++      // items are padded to 4 bytes
        }
    }

    /** Find and decode the pixel block of one sample inside [start, end). */
    private fun parseItem(r: R, start: Int, end: Int): RawTip? {
        var o = start
        val last = minOf(end - 20, start + 600)
        while (o <= last) {
            val top = r.i32(o); val left = r.i32(o + 4); val bottom = r.i32(o + 8); val right = r.i32(o + 12)
            val w = right - left; val h = bottom - top
            if (top in 0..MAX_SIDE && left in 0..MAX_SIDE && w in 2..MAX_SIDE && h in 2..MAX_SIDE) {
                val depth = r.u16(o + 16); val comp = r.u8(o + 18)
                if ((depth == 8 || depth == 16) && (comp == 0 || comp == 1)) {
                    decode(r, o + 19, end, w.toInt(), h.toInt(), depth / 8, comp == 1)?.let { return RawTip(w.toInt(), h.toInt(), it) }
                }
            }
            o++
        }
        return null
    }

    private fun decode(r: R, at: Int, end: Int, w: Int, h: Int, bpp: Int, rle: Boolean): ByteArray? {
        val rowBytes = w * bpp
        val raw = ByteArray(rowBytes * h)
        if (!rle) {
            if (at + raw.size > end) return null
            System.arraycopy(r.b, at, raw, 0, raw.size)
        } else {
            var p = at + h * 2
            if (p > end) return null
            for (y in 0 until h) {
                val n = r.u16(at + y * 2)
                if (n <= 0 || p + n > end) return null
                if (!unpack(r.b, p, p + n, raw, y * rowBytes, rowBytes)) return null
                p += n
            }
        }
        if (bpp == 1) return raw
        val a = ByteArray(w * h)
        for (i in a.indices) a[i] = raw[i * bpp]       // high byte of each 16-bit sample
        return a
    }

    /** PackBits; true when exactly [want] bytes were produced. */
    private fun unpack(src: ByteArray, s: Int, e: Int, dst: ByteArray, d: Int, want: Int): Boolean {
        var i = s; var o = 0
        while (i < e && o < want) {
            val n = src[i++].toInt()
            if (n >= 0) {
                val c = n + 1
                if (i + c > e || o + c > want) return false
                System.arraycopy(src, i, dst, d + o, c); i += c; o += c
            } else if (n != -128) {
                val c = 1 - n
                if (i >= e || o + c > want) return false
                java.util.Arrays.fill(dst, d + o, d + o + c, src[i]); i++; o += c
            }
        }
        return o == want
    }
}

/** Minimal reader for binary property lists (`bplist00`): enough to read names out of a Procreate Brush.archive. */
object Bplist {
    class Uid(val v: Int)

    fun parse(b: ByteArray): Any? {
        if (b.size < 40 || String(b, 0, 8, Charsets.ISO_8859_1) != "bplist00") throw IOException("Not a property list")
        val t = b.size - 32
        val offSize = b[t + 6].toInt() and 0xFF
        val refSize = b[t + 7].toInt() and 0xFF
        val count = be(b, t + 8, 8).toInt()
        val top = be(b, t + 16, 8).toInt()
        val tableAt = be(b, t + 24, 8).toInt()
        if (offSize !in 1..8 || refSize !in 1..8 || count <= 0 || count > 2_000_000 || tableAt < 8 || tableAt + count.toLong() * offSize > t) throw IOException("Damaged property list")
        val cache = HashMap<Int, Any?>()
        fun off(i: Int): Int = be(b, tableAt + i * offSize, offSize).toInt()
        fun obj(i: Int, depth: Int): Any? {
            if (depth > 40 || i !in 0 until count) return null
            cache[i]?.let { return it }
            var p = off(i)
            if (p < 8 || p >= t) return null
            val m = b[p].toInt() and 0xFF
            val kind = m shr 4; var n = m and 0x0F
            p++
            fun lengthOf(): Int {
                if (n != 0x0F) return n
                val ib = b[p].toInt() and 0xFF
                val sz = 1 shl (ib and 0x0F)
                val v = be(b, p + 1, sz).toInt(); p += 1 + sz; return v
            }
            val r: Any? = when (kind) {
                0x0 -> when (n) { 8 -> false; 9 -> true; else -> null }
                0x1 -> be(b, p, 1 shl n)
                0x2 -> if (n == 2) java.lang.Float.intBitsToFloat(be(b, p, 4).toInt()).toDouble() else java.lang.Double.longBitsToDouble(be(b, p, 8))
                0x4 -> { val l = lengthOf(); if (l < 0 || p + l > t) null else b.copyOfRange(p, p + l) }
                0x5 -> { val l = lengthOf(); if (l < 0 || p + l > t) null else String(b, p, l, Charsets.ISO_8859_1) }
                0x6 -> { val l = lengthOf(); if (l < 0 || p + l * 2 > t) null else String(b, p, l * 2, Charsets.UTF_16BE) }
                0x8 -> Uid(be(b, p, n + 1).toInt())
                0xA -> {
                    val l = lengthOf(); if (l < 0 || l > 100000 || p + l.toLong() * refSize > t) null
                    else List(l) { k -> obj(be(b, p + k * refSize, refSize).toInt(), depth + 1) }
                }
                0xD -> {
                    val l = lengthOf(); if (l < 0 || l > 100000 || p + 2L * l * refSize > t) null
                    else {
                        val m2 = LinkedHashMap<String, Any?>()
                        for (k in 0 until l) {
                            val key = obj(be(b, p + k * refSize, refSize).toInt(), depth + 1)
                            val v = obj(be(b, p + (l + k) * refSize, refSize).toInt(), depth + 1)
                            if (key is String) m2[key] = v
                        }
                        m2
                    }
                }
                else -> null
            }
            cache[i] = r
            return r
        }
        return obj(top, 0)
    }

    private fun be(b: ByteArray, p: Int, n: Int): Long {
        if (p < 0 || p + n > b.size) throw IOException("Damaged property list")
        var v = 0L
        for (i in 0 until n) v = (v shl 8) or (b[p + i].toLong() and 0xFF)
        return v
    }
}

/**
 * Reader for Procreate `.brush` and `.brushset` files (zip archives holding, per brush, a Shape picture, a Grain
 * picture and a Brush.archive property list). The zip is read from a file one brush at a time, so large brush sets do
 * not need to fit in memory. File names are matched loosely (any picture whose name contains "shape" or "grain"), and a
 * brush that has no pictures of its own (it uses Procreate's built-in shapes) is still reported, with its name.
 */
object ProcreateReader {
    private const val MAX_ENTRY = 40L * 1024 * 1024
    private const val MAX_BRUSHES = 400

    private fun isImage(leaf: String): Boolean { val l = leaf.lowercase(); return l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") }
    private fun skip(name: String): Boolean {
        val l = name.lowercase()
        return l.contains("__macosx") || l.contains("quicklook/") || l.contains("/reset/") || l.contains("/signature/") || l.endsWith(".ds_store") || name.substringAfterLast('/').startsWith("._")
    }
    private fun dirOf(name: String) = name.substringBeforeLast('/', "")

    /** Names of the pictures / archive inside one brush folder -> a brush (or null when the folder holds nothing useful). */
    private fun build(names: List<String>, read: (String) -> ByteArray?): ProcreateBrush? {
        val leaf = { n: String -> n.substringAfterLast('/') }
        val images = names.filter { isImage(leaf(it)) }
        val shape = images.firstOrNull { leaf(it) == "Shape.png" } ?: images.firstOrNull { leaf(it).lowercase().contains("shape") }
        val grain = images.firstOrNull { leaf(it) == "Grain.png" } ?: images.firstOrNull { leaf(it).lowercase().contains("grain") }
        val arch = names.firstOrNull { leaf(it) == "Brush.archive" } ?: names.firstOrNull { leaf(it).lowercase().endsWith(".archive") }
        val info = arch?.let { read(it) }?.let { archiveInfo(it) }
        val name = (info?.get("name") as? String)?.takeIf { it.isNotBlank() && it != "\$null" }?.trim()?.take(40)
        if (shape == null && grain == null && arch == null) return null
        return ProcreateBrush(name, shape?.let { read(it) }, grain?.let { read(it) }, info)
    }

    /**
     * Read every brush in [file], calling [handler] for each. [diag] receives some of the file names (for error
     * messages). Returns the number of brushes found.
     */
    fun scan(file: java.io.File, diag: MutableList<String>, handler: (ProcreateBrush) -> Unit): Int {
        var count = 0
        try {
            java.util.zip.ZipFile(file).use { z ->
                val groups = LinkedHashMap<String, MutableList<java.util.zip.ZipEntry>>()
                val en = z.entries()
                var n = 0
                while (en.hasMoreElements() && n++ < 100000) {
                    val e = en.nextElement()
                    if (e.isDirectory) continue
                    if (diag.size < 40) diag.add(e.name)
                    if (skip(e.name)) continue
                    val leaf = e.name.substringAfterLast('/')
                    if (isImage(leaf) || leaf == "Brush.archive" || leaf.lowercase().endsWith(".archive")) groups.getOrPut(dirOf(e.name)) { ArrayList() }.add(e)
                }
                for ((_, es) in groups) {
                    if (count >= MAX_BRUSHES) break
                    val byName = es.associateBy { it.name }
                    val b = build(es.map { it.name }) { nm ->
                        val e = byName[nm]
                        if (e == null || e.size > MAX_ENTRY) null else z.getInputStream(e).use { it.readBytes() }
                    }
                    if (b != null) { handler(b); count++ }
                }
            }
            if (count > 0) return count
        } catch (e: java.util.zip.ZipException) {
        } catch (e: IOException) { }
        // fallback: walk the archive from the start (works for zips whose directory cannot be read)
        count = 0
        try {
            ZipInputStream(java.io.BufferedInputStream(java.io.FileInputStream(file), 65536)).use { z ->
                var curDir: String? = null
                var cur = LinkedHashMap<String, ByteArray>()
                fun flush() {
                    if (cur.isEmpty() || count >= MAX_BRUSHES) { cur = LinkedHashMap(); return }
                    val b = build(cur.keys.toList()) { cur[it] }
                    if (b != null) { handler(b); count++ }
                    cur = LinkedHashMap()
                }
                var e = z.nextEntry
                var n = 0
                while (e != null && n++ < 100000) {
                    val name = e.name
                    if (!e.isDirectory && !skip(name)) {
                        val leaf = name.substringAfterLast('/')
                        if (isImage(leaf) || leaf == "Brush.archive" || leaf.lowercase().endsWith(".archive")) {
                            val d = dirOf(name)
                            if (d != curDir) { flush(); curDir = d }
                            val buf = java.io.ByteArrayOutputStream()
                            val tmp = ByteArray(16384)
                            var tooBig = false
                            while (true) {
                                val r = z.read(tmp); if (r < 0) break
                                if (!tooBig) { buf.write(tmp, 0, r); if (buf.size() > MAX_ENTRY) { tooBig = true; buf.reset() } }
                            }
                            if (!tooBig) cur[name] = buf.toByteArray()
                        }
                    }
                    e = z.nextEntry
                }
                flush()
            }
        } catch (e: java.util.zip.ZipException) { throw IOException("This is not a valid Procreate brush file")
        } catch (e: IOException) { if (count == 0) throw e }
        return count
    }

    /** The plain values (numbers, flags, text) of the brush object stored in an NSKeyedArchiver property list. */
    fun archiveInfo(b: ByteArray): Map<String, Any?>? = try {
        val root = Bplist.parse(b) as? Map<*, *>
        val objs = root?.get("\$objects") as? List<*>
        val top = (root?.get("\$top") as? Map<*, *>)?.get("root") as? Bplist.Uid
        val rd = if (objs != null && top != null) objs.getOrNull(top.v) as? Map<*, *> else null
        if (rd == null) null else {
            val out = HashMap<String, Any?>()
            for ((k, v) in rd) {
                if (k !is String) continue
                val x = if (v is Bplist.Uid) objs?.getOrNull(v.v) else v
                if (x is Number || x is Boolean || x is String) out[k] = x
            }
            out
        }
    } catch (e: Exception) { null }
}
