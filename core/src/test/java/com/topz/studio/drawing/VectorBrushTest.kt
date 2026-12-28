package com.topz.studio.drawing

import com.topz.studio.guide.SymMode
import com.topz.studio.guide.Symmetry
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorBrushTest {
    private fun brush(size: Float = 10f) = Brush(name = "t", size = size)
    /** A stroke along the given (x, y) points with pressure 1 and no tilt. */
    private fun stroke(vararg xy: Float, size: Float = 10f, sym: Symmetry? = null, eraser: Boolean = false): VStroke {
        val n = xy.size / 2
        val p = FloatArray(n * 5)
        for (i in 0 until n) { p[i * 5] = xy[i * 2]; p[i * 5 + 1] = xy[i * 2 + 1]; p[i * 5 + 2] = 1f }
        return VStroke(brush(size), 0xFF112233.toInt(), eraser, p, 7L, sym)
    }
    private fun near(a: Float, b: Float, e: Float = 0.001f) = Math.abs(a - b) <= e

    @Test fun boundsOfStrokes() {
        assertTrue("empty", VBMath.bounds(emptyList()) == null)
        val b = VBMath.bounds(listOf(stroke(10f, 20f, 30f, 5f), stroke(-4f, 50f, 0f, 0f)))!!
        assertTrue("bounds ${b.toList()}", b[0] == -4f && b[1] == 0f && b[2] == 30f && b[3] == 50f)
    }

    @Test fun scaleAndMove() {
        val s = stroke(0f, 0f, 10f, 0f)                       // middle is (5, 0)
        val r = VBMath.transformAll(listOf(s), 2f, 0f, 3f, 4f)!![0]
        // scaled about (5, 0): x 0 -> -5, 10 -> 15; then moved by (3, 4)
        assertTrue("x0 ${r.pts[0]}", near(r.pts[0], -2f)); assertTrue("y0 ${r.pts[1]}", near(r.pts[1], 4f))
        assertTrue("x1 ${r.pts[5]}", near(r.pts[5], 18f)); assertTrue("y1 ${r.pts[6]}", near(r.pts[6], 4f))
        assertTrue("size doubles", r.brush.size == 20f)
        assertTrue("pressure kept", r.pts[2] == 1f && r.pts[7] == 1f)
        assertTrue("original untouched", s.pts[0] == 0f && s.brush.size == 10f)
    }

    @Test fun rotation() {
        val s = stroke(0f, 0f, 10f, 0f)
        val r = VBMath.transformAll(listOf(s), 1f, 90f, 0f, 0f)!![0]
        // rotated 90 degrees about (5, 0): (0,0) -> (5,-5), (10,0) -> (5,5)
        assertTrue("p0 ${r.pts[0]},${r.pts[1]}", near(r.pts[0], 5f) && near(r.pts[1], -5f))
        assertTrue("p1 ${r.pts[5]},${r.pts[6]}", near(r.pts[5], 5f) && near(r.pts[6], 5f))
        assertTrue("tip angle turns with it", near(r.brush.angle, 90f))
        assertTrue("azimuth turns", near(r.pts[4], (Math.PI / 2).toFloat()))
    }

    @Test fun sizeIsClamped() {
        val s = stroke(0f, 0f, 1f, 1f, size = 600f)
        assertTrue("max", VBMath.scaleSizes(listOf(s), 5f)[0].brush.size == 1000f)
        assertTrue("min", VBMath.scaleSizes(listOf(stroke(0f, 0f, 1f, 1f, size = 2f)), 0.1f)[0].brush.size == 1f)
    }

    @Test fun symmetryStrokes() {
        val sy = Symmetry(SymMode.MIRROR_V, 50f, 50f)
        val s = stroke(10f, 10f, 20f, 20f, sym = sy)
        assertTrue("rotation refused", VBMath.transformAll(listOf(s), 1f, 30f, 0f, 0f) == null)
        val r = VBMath.transformAll(listOf(s), 2f, 0f, 10f, 0f)!![0]
        // pivot (15, 15): the centre (50, 50) goes to 15 + 35 * 2 + 10 = 95 and 15 + 35 * 2 = 85
        assertTrue("centre moves with the strokes ${r.sym?.cx},${r.sym?.cy}", r.sym != null && near(r.sym!!.cx, 95f) && near(r.sym!!.cy, 85f) && r.sym!!.mode == SymMode.MIRROR_V)
    }

    @Test fun recolourAndRestyle() {
        val a = stroke(0f, 0f, 5f, 5f, size = 8f); val e = stroke(0f, 0f, 5f, 5f, size = 20f, eraser = true)
        val c = VBMath.recolor(listOf(a, e), 0x00FF0000)
        assertTrue("colour set, opaque", c[0].color == 0xFFFF0000.toInt())
        assertTrue("eraser unchanged", c[1] === e)
        val st = VBMath.restyle(listOf(a, e), brush(99f).copy(name = "other", hardness = 0.1f))
        assertTrue("size kept ${st[0].brush.size}", st[0].brush.size == 8f && st[1].brush.size == 20f)
        assertTrue("new brush", st[0].brush.hardness == 0.1f && st[0].brush.name == "other")
        assertTrue("eraser flag kept", !st[0].eraser && st[1].eraser)
        assertTrue("points shared", st[0].pts === a.pts)
    }

    @Test fun hitTesting() {
        val bottom = stroke(0f, 0f, 100f, 0f, size = 10f); val top = stroke(50f, -40f, 50f, 40f, size = 10f)
        val list = listOf(bottom, top)
        assertTrue("distance to segment", near(VBMath.distance(bottom, 30f, 7f), 7f))
        assertTrue("beyond the end", near(VBMath.distance(bottom, 103f, 4f), 5f))
        assertTrue("crossing: topmost wins", VBMath.hit(list, 50f, 1f, 0f) == 1)
        assertTrue("only the bottom one", VBMath.hit(list, 10f, 3f, 0f) == 0)
        assertTrue("outside", VBMath.hit(list, 10f, 30f, 2f) == -1)
        assertTrue("tolerance helps", VBMath.hit(list, 10f, 9f, 6f) == 0 && VBMath.hit(list, 10f, 9f, 0f) == -1)
        val dot = VStroke(brush(4f), 0, false, floatArrayOf(5f, 5f, 1f, 0f, 0f), 1L, null)
        assertTrue("single sample", near(VBMath.distance(dot, 8f, 9f), 5f))
    }

    @Test fun packing() {
        val p = floatArrayOf(1.5f, -2.25f, 0.5f, 0f, 3.14159f, 1000f, 2000f, 1f, 0.3f, -1f)
        val d = VBMath.decode(VBMath.encode(p))
        assertTrue("round trip", d != null && d.contentEquals(p))
        assertTrue("garbage", VBMath.decode("not base64 !!") == null)
        assertTrue("empty", VBMath.decode("") == null)
        assertTrue("partial sample", VBMath.decode(java.util.Base64.getEncoder().encodeToString(ByteArray(12))) == null)
        val bad = floatArrayOf(Float.NaN, 0f, 0f, 0f, 0f)
        assertTrue("NaN rejected", VBMath.decode(VBMath.encode(bad)) == null)
    }

    @Test fun smallerCanvas() {
        val s = stroke(100f, 40f, 300f, 80f, size = 20f, sym = Symmetry(SymMode.MIRROR_V, 200f, 100f))
        val r = VBMath.scaleCanvas(listOf(s), 0.25f)[0]
        assertTrue("points ${r.pts.toList()}", near(r.pts[0], 25f) && near(r.pts[1], 10f) && near(r.pts[5], 75f) && near(r.pts[6], 20f))
        assertTrue("size", near(r.brush.size, 5f))
        assertTrue("pressure kept", r.pts[2] == 1f)
        assertTrue("symmetry centre", near(r.sym!!.cx, 50f) && near(r.sym!!.cy, 25f))
        assertTrue("tiny brushes keep a minimum", VBMath.scaleCanvas(listOf(stroke(0f, 0f, 1f, 1f, size = 1f)), 0.1f)[0].brush.size == 0.3f)
        assertTrue("original untouched", s.pts[0] == 100f && s.brush.size == 20f)
    }

    @Test fun layerHoldsCopies() {
        val vb = VBrush(); vb.strokes.add(stroke(0f, 0f, 1f, 1f))
        val c = vb.copy(); c.strokes.clear()
        assertTrue("copy is independent", vb.strokes.size == 1 && c.strokes.isEmpty())
        assertTrue("bytes", vb.bytes > 0)
    }
}
