package com.topz.studio.vecedit

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.*

class ColorOpsTest {
    private fun ck(name: String, ok: Boolean) { assertTrue(name, ok) }
    @Test fun hsvShiftGrayInvertDistinctRetarget() {
    val red = 0xFFFF0000.toInt(); val green = 0xFF00FF00.toInt(); val blue = 0xFF0000FF.toInt()
    ck("hsv of red", ColorOps.hsv(red).let { abs(it[0]) < 1e-3f && it[1] == 1f && it[2] == 1f })
    ck("hsv of green hue 120", abs(ColorOps.hsv(green)[0] - 120f) < 1e-3f)
    ck("hsv of blue hue 240", abs(ColorOps.hsv(blue)[0] - 240f) < 1e-3f)
    ck("hsv of grey s=0", ColorOps.hsv(0xFF808080.toInt()).let { it[1] == 0f && abs(it[2] - 128f / 255f) < 1e-3f })
    ck("hsv of black", ColorOps.hsv(0xFF000000.toInt()).let { it[1] == 0f && it[2] == 0f })
    // round trip over a coarse grid of the whole RGB cube
    var bad = 0
    for (r in 0..255 step 15) for (g in 0..255 step 15) for (b in 0..255 step 15) {
        val c = (0xFF shl 24) or (r shl 16) or (g shl 8) or b; val p = ColorOps.hsv(c); val back = ColorOps.fromHsv(p[0], p[1], p[2], 255)
        if (back != c) bad++
    }
    ck("rgb -> hsv -> rgb round trip exact on a 17^3 grid ($bad off)", bad == 0)
    ck("hue +120 turns red into green", ColorOps.shift(red, 120f, 0f, 0f) == green)
    ck("hue +240 turns red into blue", ColorOps.shift(red, 240f, 0f, 0f) == blue)
    ck("hue -120 turns red into blue", ColorOps.shift(red, -120f, 0f, 0f) == blue)
    ck("hue +360 is no change", ColorOps.shift(0xFF3A86FF.toInt(), 360f, 0f, 0f) == 0xFF3A86FF.toInt())
    ck("saturation -1 gives grey", ColorOps.shift(0xFF3A86FF.toInt(), 0f, -1f, 0f).let { (it shr 16 and 255) == (it shr 8 and 255) && (it shr 8 and 255) == (it and 255) })
    ck("brightness -1 gives black", ColorOps.shift(0xFF3A86FF.toInt(), 0f, 0f, -1f) == 0xFF000000.toInt())
    ck("brightness +1 gives full value", ColorOps.hsv(ColorOps.shift(0xFF204060.toInt(), 0f, 0f, 1f))[2] == 1f)
    ck("grey has no hue to shift", ColorOps.shift(0xFF808080.toInt(), 90f, 0f, 0f) == 0xFF808080.toInt())
    ck("alpha kept by shift", ColorOps.shift(0x80FF0000.toInt(), 120f, 0f, 0f) == 0x8000FF00.toInt())
    ck("gray of white / black", ColorOps.gray(0xFFFFFFFF.toInt()) == 0xFFFFFFFF.toInt() && ColorOps.gray(0xFF000000.toInt()) == 0xFF000000.toInt())
    ck("gray of red is 76", ColorOps.gray(red) == 0xFF4C4C4C.toInt())
    ck("gray keeps alpha", ColorOps.gray(0x40FF0000.toInt()) ushr 24 == 0x40)
    ck("invert", ColorOps.invert(0xFF102030.toInt()) == 0xFFEFDFCF.toInt() && ColorOps.invert(ColorOps.invert(0x80123456.toInt())) == 0x80123456.toInt())
    ck("invert keeps alpha", ColorOps.invert(0x40000000) ushr 24 == 0x40)
    ck("distinct: most used first, capped", ColorOps.distinct(listOf(1, 2, 2, 3, 3, 3), 2) == listOf(3, 2))
    ck("distinct: empty", ColorOps.distinct(emptyList(), 5).isEmpty())
    ck("distinct: ties keep first-seen order", ColorOps.distinct(listOf(7, 8, 9), 5) == listOf(7, 8, 9))
    // retarget
    val a = 0xFF111111.toInt(); val b = 0xFF222222.toInt()
    ck("follows when tied and unchanged", ColorOps.retarget(a, 5, 5, a, b) == (b to 5))
    ck("tie dropped when recoloured since", ColorOps.retarget(0xFF999999.toInt(), 5, 5, a, b) == (0xFF999999.toInt() to 0))
    ck("other swatch untouched", ColorOps.retarget(a, 6, 5, a, b) == (a to 6))
    ck("untied untouched", ColorOps.retarget(a, 0, 5, a, b) == (a to 0))
    ck("no fill stays no fill but loses the tie", ColorOps.retarget(null, 5, 5, a, b) == (null to 0))
        }
}
