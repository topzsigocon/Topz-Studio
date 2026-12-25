package com.topz.studio.drawing

import org.junit.Assert.assertTrue
import org.junit.Test

class RetouchTest {
    private val W = 21; private val H = 21
    private fun solid(c: Int) = IntArray(W * H) { c }
    private fun rr(c: Int) = (c shr 16) and 255; private fun gg(c: Int) = (c shr 8) and 255; private fun bb(c: Int) = c and 255
    private fun at(px: IntArray, x: Int, y: Int) = px[y * W + x]
    private val GREY = 0xFF808080.toInt()

    @Test fun weightFalloff() {
        assertTrue("centre", Retouch.weight(0f, 10f, 0.5f) == 1f)
        assertTrue("outside", Retouch.weight(10f, 10f, 0.5f) == 0f && Retouch.weight(15f, 10f, 0.5f) == 0f)
        assertTrue("core is full", Retouch.weight(4f, 10f, 0.5f) == 1f)
        val a = Retouch.weight(6f, 10f, 0.5f); val b = Retouch.weight(8f, 10f, 0.5f)
        assertTrue("falls off: $a $b", a in 0f..1f && b < a && b > 0f)
        assertTrue("soft brush has no hard core", Retouch.weight(5f, 10f, 0f) < 1f)
        assertTrue("zero radius", Retouch.weight(0f, 0f, 0.5f) == 0f)
    }

    @Test fun dodgeBurnSponge() {
        val d = solid(GREY); Retouch.apply(Retouch.DODGE, d, W, H, 10.5f, 10.5f, 8f, 0.5f, 1f)
        assertTrue("dodge lightens centre", rr(at(d, 10, 10)) > 0xB0 && at(d, 0, 0) == GREY)
        val b = solid(GREY); Retouch.apply(Retouch.BURN, b, W, H, 10.5f, 10.5f, 8f, 0.5f, 1f)
        assertTrue("burn darkens centre", rr(at(b, 10, 10)) < 0x60 && at(b, 20, 20) == GREY)
        val half = solid(GREY); Retouch.apply(Retouch.DODGE, half, W, H, 10.5f, 10.5f, 8f, 0.5f, 0.5f)
        assertTrue("strength scales", rr(at(half, 10, 10)) in (0x81)..(rr(at(d, 10, 10)) - 1))
        val clear = solid(0x00000000); Retouch.apply(Retouch.DODGE, clear, W, H, 10.5f, 10.5f, 8f, 0.5f, 1f)
        assertTrue("transparent pixels untouched", clear.all { it == 0 })
        val red = solid(0xFFC04040.toInt())
        val sat = red.copyOf(); Retouch.apply(Retouch.SATURATE, sat, W, H, 10.5f, 10.5f, 8f, 0.5f, 1f)
        val des = red.copyOf(); Retouch.apply(Retouch.DESATURATE, des, W, H, 10.5f, 10.5f, 8f, 0.5f, 1f)
        val c0 = at(red, 10, 10); val c1 = at(sat, 10, 10); val c2 = at(des, 10, 10)
        assertTrue("saturate spreads channels", (rr(c1) - bb(c1)) > (rr(c0) - bb(c0)))
        assertTrue("desaturate gives grey", rr(c2) == gg(c2) && gg(c2) == bb(c2))
        assertTrue("alpha kept", (at(sat, 10, 10) ushr 24) == 255)
    }

    @Test fun selectionLimitsTheEffect() {
        val none = IntArray(W * H)                       // alpha 0 everywhere = nothing selected
        val a = solid(GREY); Retouch.apply(Retouch.BURN, a, W, H, 10.5f, 10.5f, 8f, 0.5f, 1f, sel = none)
        assertTrue("nothing selected, nothing changes", a.all { it == GREY })
        val all = IntArray(W * H) { 0xFF000000.toInt() }
        for (x in 0 until W) for (y in 0 until H) if (x < 10) all[y * W + x] = 0
        val b = solid(GREY); Retouch.apply(Retouch.BURN, b, W, H, 10.5f, 10.5f, 8f, 0.9f, 1f, sel = all)
        assertTrue("left half protected", at(b, 8, 10) == GREY && rr(at(b, 12, 10)) < 0x60)
    }

    @Test fun blurAndSharpen() {
        val check = IntArray(W * H) { if ((it % W + it / W) % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val bl = check.copyOf(); Retouch.apply(Retouch.BLUR, bl, W, H, 10.5f, 10.5f, 9f, 0.9f, 1f)
        assertTrue("blur evens out the checker", kotlin.math.abs(rr(at(bl, 10, 10)) - rr(at(bl, 11, 10))) < 120 && at(bl, 0, 0) == at(check, 0, 0))
        val flat = solid(GREY); val f2 = flat.copyOf(); Retouch.apply(Retouch.BLUR, f2, W, H, 10.5f, 10.5f, 9f, 0.9f, 1f)
        assertTrue("blur of a flat colour changes nothing", f2.all { rr(it) in 0x7F..0x81 && (it ushr 24) == 255 })
        val edge = IntArray(W * H) { if (it % W < 10) 0xFF404040.toInt() else 0xFFC0C0C0.toInt() }
        val sh = edge.copyOf(); Retouch.apply(Retouch.SHARPEN, sh, W, H, 10.5f, 10.5f, 9f, 0.9f, 1f)
        assertTrue("sharpen pushes the edge apart", rr(at(sh, 9, 10)) < rr(at(edge, 9, 10)) && rr(at(sh, 10, 10)) > rr(at(edge, 10, 10)))
        val blurred = Retouch.boxBlur(solid(0xFFFF0000.toInt()), W, H, 3)
        assertTrue("box blur keeps a flat colour", blurred.all { it == 0xFFFF0000.toInt() })
        val tr = IntArray(W * H); tr[10 * W + 10] = 0xFFFFFFFF.toInt()
        val tb = Retouch.boxBlur(tr, W, H, 2)
        assertTrue("transparent surroundings stay white, not grey: ${Integer.toHexString(tb[10 * W + 9])}", rr(tb[10 * W + 9]) > 250 && (tb[10 * W + 9] ushr 24) in 1..80)
    }

    @Test fun clone() {
        val dst = solid(GREY); val src = solid(0xFF20A040.toInt())
        Retouch.apply(Retouch.CLONE, dst, W, H, 10.5f, 10.5f, 8f, 0.9f, 1f, clone = src)
        assertTrue("copies the source in the centre", at(dst, 10, 10) == 0xFF20A040.toInt() && at(dst, 0, 0) == GREY)
        val half = solid(GREY); Retouch.apply(Retouch.CLONE, half, W, H, 10.5f, 10.5f, 8f, 0.9f, 0.5f, clone = src)
        assertTrue("half strength mixes", gg(at(half, 10, 10)) in 0x90..0x98)
        val none = solid(GREY); Retouch.apply(Retouch.CLONE, none, W, H, 10.5f, 10.5f, 8f, 0.9f, 1f, clone = null)
        assertTrue("no source, no change", none.all { it == GREY })
        val empty = solid(GREY); Retouch.apply(Retouch.CLONE, empty, W, H, 10.5f, 10.5f, 8f, 0.9f, 1f, clone = solid(0))
        assertTrue("transparent source adds nothing", empty.all { it == GREY })
        val onClear = solid(0); Retouch.apply(Retouch.CLONE, onClear, W, H, 10.5f, 10.5f, 8f, 0.9f, 1f, clone = src)
        assertTrue("cloning onto transparent creates pixels", at(onClear, 10, 10) == 0xFF20A040.toInt())
        val locked = solid(0); Retouch.apply(Retouch.CLONE, locked, W, H, 10.5f, 10.5f, 8f, 0.9f, 1f, clone = src, alphaLock = true)
        assertTrue("alpha lock stops it painting on transparent", locked.all { it == 0 })
        assertTrue("modes have names", Retouch.MODES.all { Retouch.name(it) != "?" } && Retouch.name(0) == "?")
    }
}
