package com.topz.studio.drawing

import org.junit.Assert.assertTrue
import org.junit.Test

class FxTest {
    private val RED = 0xFFFF0000.toInt(); private val GREY = 0xFF808080.toInt(); private val BLACK = 0xFF000000.toInt(); private val WHITE = 0xFFFFFFFF.toInt()
    private fun one(vararg s: FxSpec, c: Int): Int { val px = intArrayOf(c); Fx.apply(s.toList(), px); return px[0] }
    private fun rr(c: Int) = (c shr 16) and 255; private fun gg(c: Int) = (c shr 8) and 255; private fun bb(c: Int) = c and 255

    @Test fun defaultsAreIdentityWhereExpected() {
        for (t in intArrayOf(Fx.BRIGHT_CONTRAST, Fx.LEVELS, Fx.HUE_SAT, Fx.TEMPERATURE, Fx.VIBRANCE)) {
            val s = Fx.default(t); val c = 0xFF336699.toInt()
            assertTrue("type $t default keeps the colour", one(s, c = c) == c)
        }
        assertTrue("all types known", Fx.TYPES.all { Fx.params(it) != null } && Fx.params(99) == null)
    }

    @Test fun eachAdjustmentDoesWhatItSays() {
        assertTrue("brighter", rr(one(FxSpec(Fx.BRIGHT_CONTRAST, listOf(50, 0)), c = GREY)) > 0x80)
        assertTrue("darker", rr(one(FxSpec(Fx.BRIGHT_CONTRAST, listOf(-50, 0)), c = GREY)) < 0x80)
        assertTrue("levels white 128 maps 128 to 255", rr(one(FxSpec(Fx.LEVELS, listOf(0, 128, 100)), c = GREY)) == 255)
        val inv = FxSpec(Fx.INVERT, emptyList())
        assertTrue("invert red", one(inv, c = RED) == 0xFF00FFFF.toInt() && one(inv, inv, c = RED) == RED)
        val gray = one(FxSpec(Fx.GRAYSCALE, listOf(100)), c = RED)
        assertTrue("grayscale equal channels", rr(gray) == gg(gray) && gg(gray) == bb(gray) && rr(gray) in 70..80)
        assertTrue("grayscale 0 keeps", one(FxSpec(Fx.GRAYSCALE, listOf(0)), c = RED) == RED)
        val sep = one(FxSpec(Fx.SEPIA, listOf(100)), c = GREY)
        assertTrue("sepia warm: r>g>b", rr(sep) > gg(sep) && gg(sep) > bb(sep))
        val post = one(FxSpec(Fx.POSTERIZE, listOf(2)), c = 0xFF905030.toInt())
        assertTrue("posterize 2 levels", listOf(rr(post), gg(post), bb(post)).all { it == 0 || it == 255 })
        assertTrue("threshold", one(FxSpec(Fx.THRESHOLD, listOf(100)), c = GREY) == WHITE && one(FxSpec(Fx.THRESHOLD, listOf(200)), c = GREY) == BLACK)
        val warm = one(FxSpec(Fx.TEMPERATURE, listOf(50)), c = GREY); val cool = one(FxSpec(Fx.TEMPERATURE, listOf(-50)), c = GREY)
        assertTrue("warm / cool", rr(warm) > 0x80 && bb(warm) < 0x80 && rr(cool) < 0x80 && bb(cool) > 0x80)
        val hue = one(FxSpec(Fx.HUE_SAT, listOf(180, 0, 0)), c = RED)
        assertTrue("hue 180 turns red into cyan", rr(hue) < 5 && gg(hue) > 250 && bb(hue) > 250)
        val dull = 0xFF907060.toInt()
        val dv = one(FxSpec(Fx.VIBRANCE, listOf(100)), c = dull); val vv = one(FxSpec(Fx.VIBRANCE, listOf(100)), c = RED)
        assertTrue("vibrance lifts the dull colour more than the vivid one", (rr(dv) - bb(dv)) > (rr(dull) - bb(dull)) + 20 && vv == RED)
    }

    @Test fun stackOrderAlphaAndOff() {
        val a = FxSpec(Fx.THRESHOLD, listOf(100)); val inv = FxSpec(Fx.INVERT, emptyList())
        assertTrue("order matters", one(a, inv, c = GREY) != one(inv, a, c = GREY))
        assertTrue("threshold then invert", one(a, inv, c = GREY) == BLACK)
        assertTrue("off is skipped", one(a.copy(on = false), c = GREY) == GREY && !Fx.active(listOf(a.copy(on = false))) && Fx.active(listOf(a)))
        val half = 0x80FF0000.toInt()
        assertTrue("alpha kept", (one(inv, c = half) ushr 24) == 0x80)
        val px = intArrayOf(0x00123456, RED); Fx.apply(listOf(inv), px)
        assertTrue("transparent pixels untouched", px[0] == 0x00123456 && px[1] == 0xFF00FFFF.toInt())
        val e = intArrayOf(GREY); Fx.apply(emptyList(), e); assertTrue("empty stack", e[0] == GREY)
    }

    @Test fun encodeDecode() {
        val s = FxSpec(Fx.LEVELS, listOf(10, 200, 150), false)
        assertTrue("round trip", FxSpec.decode(s.encode()) == s)
        assertTrue("invert round trip", FxSpec.decode(FxSpec(Fx.INVERT, emptyList()).encode()) == FxSpec(Fx.INVERT, emptyList()))
        assertTrue("garbage", FxSpec.decode("") == null && FxSpec.decode("abc") == null && FxSpec.decode("99|1|1") == null && FxSpec.decode("x|1|1") == null)
        val c = FxSpec.decode("0|500,-500|1")!!
        assertTrue("clamped: ${c.p}", c.p == listOf(100, -100))
        val m = FxSpec.decode("1|5|1")!!
        assertTrue("missing params filled with defaults: ${m.p}", m.p == listOf(5, 255, 100))
        assertTrue("label", Fx.label(s) == "(off) Levels  (10, 200, 150)" && Fx.label(FxSpec(Fx.INVERT, emptyList())) == "Invert")
    }
}
