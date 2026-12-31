package com.topz.studio.color

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ColorMathTest {
    private fun grid(): List<Int> {
        val l = ArrayList<Int>()
        for (r in 0..255 step 51) for (g in 0..255 step 51) for (b in 0..255 step 51) l.add(ColorMath.rgb(r, g, b))
        l.add(ColorMath.rgb(1, 2, 3)); l.add(ColorMath.rgb(254, 253, 252)); l.add(ColorMath.rgb(200, 100, 100)); l.add(ColorMath.rgb(37, 99, 201))
        return l
    }
    private fun near(a: Int, b: Int, tol: Int = 1) =
        abs(ColorMath.r(a) - ColorMath.r(b)) <= tol && abs(ColorMath.g(a) - ColorMath.g(b)) <= tol && abs(ColorMath.b(a) - ColorMath.b(b)) <= tol

    @Test fun hsvRoundTrip() { for (c in grid()) { val h = ColorMath.toHsv(c); assertTrue("hsv ${ColorMath.toHex(c)}", near(c, ColorMath.fromHsv(h[0], h[1], h[2]))) } }
    @Test fun hslRoundTrip() { for (c in grid()) { val h = ColorMath.toHsl(c); assertTrue("hsl ${ColorMath.toHex(c)}", near(c, ColorMath.fromHsl(h[0], h[1], h[2]))) } }
    @Test fun cmykRoundTrip() { for (c in grid()) { val k = ColorMath.toCmyk(c); assertTrue("cmyk ${ColorMath.toHex(c)}", near(c, ColorMath.fromCmyk(k[0], k[1], k[2], k[3]))) } }

    @Test fun knownValues() {
        val red = ColorMath.rgb(255, 0, 0)
        val hsv = ColorMath.toHsv(red); assertTrue("red hsv", hsv[0] == 0f && hsv[1] == 1f && hsv[2] == 1f)
        val green = ColorMath.toHsl(ColorMath.rgb(0, 255, 0)); assertTrue("green hsl", abs(green[0] - 120f) < 0.01f && green[1] == 1f && abs(green[2] - 0.5f) < 0.001f)
        val blue = ColorMath.toHsv(ColorMath.rgb(0, 0, 255)); assertTrue("blue hue", abs(blue[0] - 240f) < 0.01f)
        val k = ColorMath.toCmyk(ColorMath.rgb(0, 0, 0)); assertTrue("black cmyk", k[3] == 1f && k[0] == 0f)
        val w = ColorMath.toCmyk(ColorMath.rgb(255, 255, 255)); assertTrue("white cmyk", w.all { it == 0f })
        val grey = ColorMath.toHsv(ColorMath.rgb(128, 128, 128)); assertTrue("grey has no saturation", grey[1] == 0f)
    }

    @Test fun hexParseAndFormat() {
        assertTrue("format", ColorMath.toHex(ColorMath.rgb(212, 175, 55)) == "#D4AF37")
        assertTrue("format alpha", ColorMath.toHex(ColorMath.rgb(1, 2, 3, 128), true) == "#01020380")
        assertTrue("6", ColorMath.parseHex("#d4af37") == ColorMath.rgb(212, 175, 55))
        assertTrue("no hash", ColorMath.parseHex("D4AF37") == ColorMath.rgb(212, 175, 55))
        assertTrue("3", ColorMath.parseHex("#f80") == ColorMath.rgb(255, 136, 0))
        assertTrue("8", ColorMath.parseHex("#01020380") == ColorMath.rgb(1, 2, 3, 128))
        assertTrue("spaces", ColorMath.parseHex("  #000 ") == ColorMath.rgb(0, 0, 0))
        for (bad in listOf("", "#", "#12", "#12345", "#GGGGGG", "red", "#1234567")) assertTrue("bad '$bad'", ColorMath.parseHex(bad) == null)
        for (c in grid()) assertTrue("hex round trip", ColorMath.parseHex(ColorMath.toHex(c)) == c)
    }

    @Test fun harmonyTurnsTheHue() {
        val base = ColorMath.fromHsv(30f, 0.8f, 0.9f)
        val comp = ColorMath.harmony(base, ColorMath.Harmony.COMPLEMENTARY)
        assertTrue("two", comp.size == 2 && comp[0] == base)
        assertTrue("opposite hue", abs(ColorMath.toHsv(comp[1])[0] - 210f) < 1.5f)
        val tri = ColorMath.harmony(base, ColorMath.Harmony.TRIADIC)
        assertTrue("triad", tri.size == 3 && abs(ColorMath.toHsv(tri[1])[0] - 150f) < 1.5f && abs(ColorMath.toHsv(tri[2])[0] - 270f) < 1.5f)
        val an = ColorMath.harmony(base, ColorMath.Harmony.ANALOGOUS)
        assertTrue("analogous wraps below zero", abs(ColorMath.toHsv(an[0])[0] - 0f) < 1.5f || abs(ColorMath.toHsv(an[0])[0] - 360f) < 1.5f)
        assertTrue("square has four", ColorMath.harmony(base, ColorMath.Harmony.TETRADIC).size == 4)
        val s = ColorMath.toHsv(comp[1]); assertTrue("keeps saturation and value", abs(s[1] - 0.8f) < 0.02f && abs(s[2] - 0.9f) < 0.02f)
    }

    @Test fun rampsAndBlend() {
        val c = ColorMath.rgb(200, 40, 40)
        val t = ColorMath.tints(c, 5); assertTrue("tints", t.size == 5 && t.first() == c && t.last() == ColorMath.rgb(255, 255, 255))
        val s = ColorMath.shades(c, 5); assertTrue("shades", s.size == 5 && s.first() == c && s.last() == ColorMath.rgb(0, 0, 0))
        val b = ColorMath.blend(ColorMath.rgb(0, 0, 0), ColorMath.rgb(255, 255, 255), 3); assertTrue("middle", near(b[1], ColorMath.rgb(128, 128, 128)))
        assertTrue("min two steps", ColorMath.blend(c, c, 1).size == 2)
        val m = ColorMath.monochrome(c, 6); assertTrue("mono", m.size == 6)
        for (x in m) assertTrue("mono hue", abs(ColorMath.toHsl(x)[0] - ColorMath.toHsl(c)[0]) < 2f)
        val l = m.map { ColorMath.toHsl(it)[2] }; assertTrue("mono dark to light", l.zipWithNext().all { it.first < it.second })
        val a = ColorMath.tints(ColorMath.rgb(10, 20, 30, 100), 3); assertTrue("alpha kept", a.all { ColorMath.a(it) == 100 })
    }

    @Test fun contrastRatios() {
        val black = ColorMath.rgb(0, 0, 0); val white = ColorMath.rgb(255, 255, 255)
        assertTrue("21", abs(ColorMath.contrast(black, white) - 21.0) < 0.01)
        assertTrue("same", abs(ColorMath.contrast(white, white) - 1.0) < 1e-9)
        assertTrue("symmetric", ColorMath.contrast(black, white) == ColorMath.contrast(white, black))
        assertTrue("dark bg gets white", ColorMath.readableOn(ColorMath.rgb(10, 20, 60)) == ColorMath.rgb(255, 255, 255))
        assertTrue("light bg gets black", ColorMath.readableOn(ColorMath.rgb(250, 240, 200)) == ColorMath.rgb(0, 0, 0))
    }

    @Test fun standardGridIsTidy() {
        val g = ColorMath.standardGrid()
        assertTrue("seven rows of twelve", g.size == 7 && g.all { it.size == 12 })
        assertTrue("greys from white to black", g[0].first() == ColorMath.rgb(255, 255, 255) && g[0].last() == ColorMath.rgb(0, 0, 0))
        assertTrue("pure row starts with red", g[3][0] == ColorMath.rgb(255, 0, 0) && g[3][4] == ColorMath.rgb(0, 255, 0) || g[3][4] == ColorMath.rgb(0, 255, 0))
        assertTrue("many distinct colours", g.flatten().toSet().size >= 70)
        assertTrue("all opaque", g.flatten().all { ColorMath.a(it) == 255 })
    }
}
