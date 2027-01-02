package com.topz.studio.drawing

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Retouching dabs on plain ARGB pixels (not premultiplied): dodge, burn, sponge, blur, sharpen and clone.
 * One call changes one round dab inside a small region; the brush engine reads the region from the layer,
 * calls [apply] and writes it back. Pure Kotlin, so it is tested on the JVM.
 */
object Retouch {
    const val NONE = 0; const val DODGE = 1; const val BURN = 2; const val SATURATE = 3; const val DESATURATE = 4
    const val BLUR = 5; const val SHARPEN = 6; const val CLONE = 7
    /** Healing modes work on a whole stroke when the finger lifts (see [Heal]), not dab by dab. */
    const val HEAL = 8; const val SPOT = 9
    val MODES = intArrayOf(CLONE, HEAL, SPOT, DODGE, BURN, SATURATE, DESATURATE, BLUR, SHARPEN)

    fun name(m: Int) = when (m) {
        DODGE -> "Dodge (lighten)"; BURN -> "Burn (darken)"; SATURATE -> "Sponge: saturate"; DESATURATE -> "Sponge: desaturate"
        BLUR -> "Blur"; SHARPEN -> "Sharpen"; CLONE -> "Clone stamp"; HEAL -> "Healing brush"; SPOT -> "Spot heal"; else -> "?"
    }

    /** 1 in the hard core, falling smoothly to 0 at the edge of the dab. */
    fun weight(dist: Float, r: Float, hardness: Float): Float {
        if (r <= 0f) return 0f
        val t = dist / r
        if (t >= 1f) return 0f
        val h = hardness.coerceIn(0f, 0.98f)
        if (t <= h) return 1f
        val u = ((t - h) / (1f - h)).coerceIn(0f, 1f)
        return 1f - u * u * (3f - 2f * u)
    }

    private fun a(c: Int) = c ushr 24
    private fun rr(c: Int) = (c shr 16) and 255
    private fun gg(c: Int) = (c shr 8) and 255
    private fun bb(c: Int) = c and 255
    private fun pack(al: Int, r: Float, g: Float, b: Float) =
        (al.coerceIn(0, 255) shl 24) or (r.roundToInt().coerceIn(0, 255) shl 16) or (g.roundToInt().coerceIn(0, 255) shl 8) or b.roundToInt().coerceIn(0, 255)
    private fun lerp(x: Float, y: Float, t: Float) = x + (y - x) * t

    /** Box blur of an ARGB region (alpha-weighted, edges clamped), radius [rad] pixels. */
    fun boxBlur(px: IntArray, w: Int, h: Int, rad: Int): IntArray {
        if (rad <= 0 || w <= 0 || h <= 0) return px.copyOf()
        val n = w * h
        val ch = Array(4) { FloatArray(n) }          // premultiplied r, g, b and alpha
        for (i in 0 until n) { val c = px[i]; val al = a(c) / 255f; ch[0][i] = rr(c) * al; ch[1][i] = gg(c) * al; ch[2][i] = bb(c) * al; ch[3][i] = al }
        val tmp = FloatArray(n)
        for (k in 0 until 4) {
            val s = ch[k]
            for (y in 0 until h) {                    // horizontal
                var sum = 0f
                for (x in -rad..rad) sum += s[y * w + x.coerceIn(0, w - 1)]
                for (x in 0 until w) {
                    tmp[y * w + x] = sum / (2 * rad + 1)
                    sum += s[y * w + (x + rad + 1).coerceIn(0, w - 1)] - s[y * w + (x - rad).coerceIn(0, w - 1)]
                }
            }
            for (x in 0 until w) {                    // vertical
                var sum = 0f
                for (y in -rad..rad) sum += tmp[y.coerceIn(0, h - 1) * w + x]
                for (y in 0 until h) {
                    s[y * w + x] = sum / (2 * rad + 1)
                    sum += tmp[(y + rad + 1).coerceIn(0, h - 1) * w + x] - tmp[(y - rad).coerceIn(0, h - 1) * w + x]
                }
            }
        }
        return IntArray(n) { i ->
            val al = ch[3][i]
            if (al <= 0.0005f) 0 else pack((al * 255f).roundToInt(), ch[0][i] / al, ch[1][i] / al, ch[2][i] / al)
        }
    }

    /**
     * Applies one dab centred at ([cx], [cy]) (region coordinates) with radius [r] to [px] (w x h), in place.
     * [strength] 0..1; [sel] is an optional selection mask in the same region (its alpha limits the effect);
     * [clone] is the source pixels for [CLONE], already offset to line up with the region (null = nothing copied);
     * [alphaLock] keeps every pixel's alpha.
     */
    fun apply(mode: Int, px: IntArray, w: Int, h: Int, cx: Float, cy: Float, r: Float, hardness: Float, strength: Float,
              sel: IntArray? = null, clone: IntArray? = null, alphaLock: Boolean = false) {
        if (mode == NONE || r <= 0f || strength <= 0f) return
        val blurred = when (mode) {
            BLUR -> boxBlur(px, w, h, (r * 0.18f).roundToInt().coerceIn(1, 12))
            SHARPEN -> boxBlur(px, w, h, (r * 0.08f).roundToInt().coerceIn(1, 4))
            else -> null
        }
        val x0 = max(0, (cx - r).toInt()); val x1 = min(w - 1, (cx + r).toInt() + 1)
        val y0 = max(0, (cy - r).toInt()); val y1 = min(h - 1, (cy + r).toInt() + 1)
        for (y in y0..y1) for (x in x0..x1) {
            val i = y * w + x
            val dx = x + 0.5f - cx; val dy = y + 0.5f - cy
            var t = weight(kotlin.math.sqrt(dx * dx + dy * dy), r, hardness) * strength
            if (sel != null) t *= (sel[i] ushr 24) / 255f
            if (t <= 0.003f) continue
            val c = px[i]; val al = a(c)
            val r0 = rr(c).toFloat(); val g0 = gg(c).toFloat(); val b0 = bb(c).toFloat()
            when (mode) {
                DODGE -> if (al > 0) px[i] = pack(al, lerp(r0, r0 + (255f - r0) * 0.6f, t), lerp(g0, g0 + (255f - g0) * 0.6f, t), lerp(b0, b0 + (255f - b0) * 0.6f, t))
                BURN -> if (al > 0) px[i] = pack(al, lerp(r0, r0 * 0.4f, t), lerp(g0, g0 * 0.4f, t), lerp(b0, b0 * 0.4f, t))
                SATURATE, DESATURATE -> if (al > 0) {
                    val y = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                    val k = if (mode == SATURATE) 1.8f else 0f
                    px[i] = pack(al, lerp(r0, y + (r0 - y) * k, t), lerp(g0, y + (g0 - y) * k, t), lerp(b0, y + (b0 - y) * k, t))
                }
                BLUR -> blurred?.let { bl ->
                    val tc = bl[i]; val ta = a(tc)
                    val na = if (alphaLock) al else lerp(al.toFloat(), ta.toFloat(), t).roundToInt()
                    if (alphaLock && al == 0) return@let
                    // mix in premultiplied space so transparent pixels do not drag black into the colour
                    val wa = al * (1f - t); val wb = ta * t; val sum = wa + wb
                    if (sum <= 0f) { px[i] = pack(na, r0, g0, b0) }
                    else px[i] = pack(na, (r0 * wa + rr(tc) * wb) / sum, (g0 * wa + gg(tc) * wb) / sum, (b0 * wa + bb(tc) * wb) / sum)
                }
                SHARPEN -> blurred?.let { bl ->
                    if (al > 0) { val tc = bl[i]; val k = 1.5f
                        px[i] = pack(al, lerp(r0, r0 + (r0 - rr(tc)) * k, t), lerp(g0, g0 + (g0 - gg(tc)) * k, t), lerp(b0, b0 + (b0 - bb(tc)) * k, t)) }
                }
                CLONE -> clone?.let { cl ->
                    val s = cl[i]; val sa = a(s) / 255f * t
                    if (sa <= 0f) return@let
                    if (alphaLock) { if (al > 0) px[i] = pack(al, lerp(r0, rr(s).toFloat(), sa), lerp(g0, gg(s).toFloat(), sa), lerp(b0, bb(s).toFloat(), sa)) }
                    else {
                        val da = al / 255f; val oa = sa + da * (1f - sa)
                        px[i] = pack((oa * 255f).roundToInt(), (rr(s) * sa + r0 * da * (1f - sa)) / oa, (gg(s) * sa + g0 * da * (1f - sa)) / oa, (bb(s) * sa + b0 * da * (1f - sa)) / oa)
                    }
                }
            }
        }
    }
}
