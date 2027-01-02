package com.topz.studio.drawing

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Healing on plain ARGB pixels (not premultiplied). The texture of a source patch is copied over a blemish and its
 * colour and brightness are made to follow the surroundings of the blemish (the difference between the picture and the
 * source is spread smoothly inside the marked area, the "membrane" / Poisson way). Pure Kotlin, tested on the JVM.
 */
object Heal {
    private fun a(c: Int) = c ushr 24
    private fun rr(c: Int) = (c shr 16) and 255
    private fun gg(c: Int) = (c shr 8) and 255
    private fun bb(c: Int) = c and 255

    /**
     * [dst] is the region of the picture (w x h), [src] the source pixels lined up with it, [mask] 0..1 the marked
     * area (0 = leave alone; the pixels with 0 around the marked area give the colours to match).
     * Returns the healed region, or null when nothing is marked or the whole region is marked (nothing to match).
     */
    fun heal(dst: IntArray, src: IntArray, mask: FloatArray, w: Int, h: Int, iters: Int = 300): IntArray? {
        require(dst.size >= w * h && src.size >= w * h && mask.size >= w * h)
        var any = false; var allMarked = true
        for (i in 0 until w * h) { if (mask[i] > 0.001f) any = true else allMarked = false }
        if (!any || allMarked) return null
        val f = max(1, ceil(max(w, h) / 96.0).toInt())
        val cw = (w + f - 1) / f; val chh = (h + f - 1) / f
        val n = cw * chh
        val known = BooleanArray(n)
        val d = Array(3) { FloatArray(n) }
        val cnt = IntArray(n); val unk = IntArray(n)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; val k = (y / f) * cw + (x / f)
            cnt[k]++
            if (mask[i] > 0.001f) { unk[k]++; continue }
            d[0][k] += (rr(dst[i]) - rr(src[i])).toFloat(); d[1][k] += (gg(dst[i]) - gg(src[i])).toFloat(); d[2][k] += (bb(dst[i]) - bb(src[i])).toFloat()
        }
        // a cell is a boundary value only when no pixel of it is marked
        val sum = FloatArray(3); var nk = 0
        for (k in 0 until n) {
            if (unk[k] == 0) { known[k] = true; for (c in 0 until 3) { d[c][k] = d[c][k] / cnt[k].toFloat(); sum[c] = sum[c] + d[c][k] }; nk++ }
            else for (c in 0 until 3) d[c][k] = 0f
        }
        if (nk == 0) return null
        for (k in 0 until n) if (!known[k]) for (c in 0 until 3) d[c][k] = sum[c] / nk
        // successive over-relaxation of the Laplace equation inside the marked cells
        val omega = 1.85f
        for (it in 0 until iters) {
            var change = 0f
            for (cy in 0 until chh) for (cx in 0 until cw) {
                val k = cy * cw + cx
                if (known[k]) continue
                var m = 0
                for (c in 0 until 3) {
                    var s = 0f; m = 0
                    if (cx > 0) { s += d[c][k - 1]; m++ }
                    if (cx < cw - 1) { s += d[c][k + 1]; m++ }
                    if (cy > 0) { s += d[c][k - cw]; m++ }
                    if (cy < chh - 1) { s += d[c][k + cw]; m++ }
                    if (m == 0) continue
                    val nv = d[c][k] + omega * (s / m - d[c][k])
                    change = max(change, abs(nv - d[c][k]))
                    d[c][k] = nv
                }
            }
            if (change < 0.02f) break
        }
        val out = dst.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val m = mask[i]
            if (m <= 0.001f) continue
            // bilinear read of the smooth difference at the pixel centre
            val u = ((x + 0.5f) / f - 0.5f).coerceIn(0f, (cw - 1).toFloat()); val v = ((y + 0.5f) / f - 0.5f).coerceIn(0f, (chh - 1).toFloat())
            val u0 = u.toInt(); val v0 = v.toInt(); val u1 = min(cw - 1, u0 + 1); val v1 = min(chh - 1, v0 + 1)
            val fu = u - u0; val fv = v - v0
            fun at(c: Int): Float {
                val t = d[c][v0 * cw + u0] * (1 - fu) + d[c][v0 * cw + u1] * fu
                val b = d[c][v1 * cw + u0] * (1 - fu) + d[c][v1 * cw + u1] * fu
                return t * (1 - fv) + b * fv
            }
            val mm = m.coerceIn(0f, 1f)
            val s = src[i]; val o = dst[i]
            val r = rr(s) + at(0); val g = gg(s) + at(1); val b = bb(s) + at(2)
            val nr = (rr(o) * (1 - mm) + r * mm).roundToInt().coerceIn(0, 255)
            val ng = (gg(o) * (1 - mm) + g * mm).roundToInt().coerceIn(0, 255)
            val nb = (bb(o) * (1 - mm) + b * mm).roundToInt().coerceIn(0, 255)
            val na = (a(o) * (1 - mm) + a(s) * mm).roundToInt().coerceIn(0, 255)
            out[i] = (na shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
        return out
    }

    /** Source offsets to try around a marked area of size [ext]: 12 directions at 1, 1.4, 2 and 3 times that size. */
    fun candidates(ext: Int): List<IntArray> {
        val l = ArrayList<IntArray>()
        for (k in doubleArrayOf(1.0, 1.4, 2.0, 3.0)) for (a in 0 until 12) {
            val ang = a * Math.PI / 6
            l.add(intArrayOf((cos(ang) * k * ext).roundToInt(), (sin(ang) * k * ext).roundToInt()))
        }
        return l
    }

    /**
     * Picks the source for a spot heal: the offset (dx, dy) whose picture around the marked area looks most like the
     * picture around the blemish. [px] is the whole layer (W x H); the region (w x h) sits at ([ox], [oy]); [mask] 0..1
     * inside the region (the pixels with 0 form the ring that is compared). Null when no offset keeps the region inside.
     */
    fun pickSource(px: IntArray, W: Int, H: Int, mask: FloatArray, ox: Int, oy: Int, w: Int, h: Int, cands: List<IntArray>): IntArray? {
        val ring = ArrayList<Int>()
        for (i in 0 until w * h) if (mask[i] <= 0.001f) ring.add(i)
        if (ring.isEmpty()) return null
        val step = max(1, ring.size / 2500)
        var best: IntArray? = null; var bestScore = Double.MAX_VALUE
        for (c in cands) {
            val dx = c[0]; val dy = c[1]
            if (ox + dx < 0 || oy + dy < 0 || ox + dx + w > W || oy + dy + h > H) continue
            var s = 0.0; var n = 0
            var j = 0
            while (j < ring.size) {
                val i = ring[j]; val x = ox + i % w; val y = oy + i / w
                val p = px[y * W + x]; val q = px[(y + dy) * W + x + dx]
                val er = rr(p) - rr(q); val eg = gg(p) - gg(q); val eb = bb(p) - bb(q)
                s += (er * er + eg * eg + eb * eb).toDouble(); n++
                j += step
            }
            val dist = kotlin.math.sqrt((dx * dx + dy * dy).toDouble())
            val score = s / n * (1.0 + 0.1 * dist / max(w, h))
            if (score < bestScore) { bestScore = score; best = c }
        }
        return best
    }
}
