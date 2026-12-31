package com.topz.studio.color

import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSpacesTest {
    private fun near(a: Int, b: Int, tol: Int = 1) = Math.abs(a - b) <= tol

    @Test fun whiteAndBlackStayInEverySpace() {
        for (s in Space.values()) {
            val w = ColorSpaces.bytes(ColorSpaces.fromSrgb(0xFFFFFF, s))
            val k = ColorSpaces.bytes(ColorSpaces.fromSrgb(0x000000, s))
            assertTrue("white " + s, w.all { it == 255 })
            assertTrue("black " + s, k.all { it == 0 })
        }
    }

    @Test fun srgbToSrgbIsIdentity() {
        val v = ColorSpaces.bytes(ColorSpaces.fromSrgb(0x336699, Space.SRGB))
        assertTrue("same", v[0] == 0x33 && v[1] == 0x66 && v[2] == 0x99)
    }

    @Test fun srgbRedInDisplayP3() {
        val v = ColorSpaces.bytes(ColorSpaces.fromSrgb(0xFF0000, Space.DISPLAY_P3))
        assertTrue("p3 red " + v.toList(), near(v[0], 234, 2) && near(v[1], 51, 2) && near(v[2], 35, 2))
    }

    @Test fun roundTripKeepsSrgbColours() {
        val cs = intArrayOf(0x336699, 0xFFCC00, 0x123456, 0xABCDEF, 0x808080, 0xE04020)
        for (s in Space.values()) for (c in cs) {
            val inS = ColorSpaces.bytes(ColorSpaces.fromSrgb(c, s))
            val back = ColorSpaces.toSrgb(inS[0], inS[1], inS[2], s)
            assertTrue("rt " + s + " " + Integer.toHexString(c), near(ColorMath.r(back.color), ColorMath.r(c), 3) && near(ColorMath.g(back.color), ColorMath.g(c), 3) && near(ColorMath.b(back.color), ColorMath.b(c), 3))
            assertTrue("inside " + s, back.inGamut)
        }
    }

    @Test fun pureWideGreenIsOutsideSrgb() {
        for (s in listOf(Space.DISPLAY_P3, Space.ADOBE_RGB, Space.REC2020)) {
            val r = ColorSpaces.toSrgb(0, 255, 0, s)
            assertTrue("out " + s, !r.inGamut)
            assertTrue("clipped green " + s, ColorMath.g(r.color) == 255 && ColorMath.r(r.color) < 10)
        }
    }

    @Test fun srgbColoursNeverLeaveWiderGamuts() {
        val cs = intArrayOf(0xFF0000, 0x00FF00, 0x0000FF, 0x00FFFF, 0xFF00FF, 0xFFFF00)
        for (s in Space.values()) for (c in cs) assertTrue("in " + s, ColorSpaces.inGamut(ColorSpaces.fromSrgb(c, s)))
    }

    @Test fun sameSpaceTypedColourIsExact() {
        val r = ColorSpaces.toSrgb(10, 200, 90, Space.SRGB)
        assertTrue("exact", r.inGamut && ColorMath.r(r.color) == 10 && ColorMath.g(r.color) == 200 && ColorMath.b(r.color) == 90)
    }

    @Test fun gplHeaderNamesTheSpace() {
        val p = ColorPalette("T", listOf(Swatch("a", ColorMath.rgb(255, 0, 0))))
        val t = PaletteIO.toGpl(p, Space.DISPLAY_P3)
        assertTrue("note", t.contains("Colour space: Display P3"))
        assertTrue("values", t.contains("234") && t.contains("51"))
        assertTrue("srgb default", !PaletteIO.toGpl(p).contains("Colour space"))
    }
}
