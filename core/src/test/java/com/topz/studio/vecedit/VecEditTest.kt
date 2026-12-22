package com.topz.studio.vecedit

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.*

class VecEditTest {
    private fun ck(name: String, ok: Boolean) { assertTrue(name, ok) }
    private fun near(a: Float, b: Float, e: Float = 1e-3f) = abs(a - b) <= e
    private fun area(loop: FloatArray): Float { var s = 0f; val n = loop.size / 2; for (i in 0 until n) { val j = (i + 1) % n; s += loop[i*2]*loop[j*2+1] - loop[j*2]*loop[i*2+1] }; return s / 2f }
    private fun nodeOf(x: Float, y: Float) = floatArrayOf(x, y, x, y, x, y)
    @Test fun curvatureWidthAndFaces() {
    // ---------- Curvature pen ----------
    val pts = listOf(CAnchor(0f,0f), CAnchor(10f,10f), CAnchor(20f,0f))
    val h = CurvaturePen.build(pts, false)
    ck("3 anchors -> 3 nodes", h.size == 3)
    ck("anchors kept", near(h[1][0],10f) && near(h[1][1],10f))
    // collinear handles at the smooth middle anchor
    val ix = h[1][2]-h[1][0]; val iy = h[1][3]-h[1][1]; val ox = h[1][4]-h[1][0]; val oy = h[1][5]-h[1][1]
    ck("middle handles collinear", near(ix*oy - iy*ox, 0f, 1e-2f) && ix*ox + iy*oy < 0f)
    ck("middle tangent horizontal at the peak", near(h[1][3], 10f) && near(h[1][5], 10f))
    // end segment symmetric: B(0.5) is equidistant from both ends
    val m0 = CurvaturePen.point(h, 0, 0.5f)
    ck("end segment symmetric", near(hypot(m0[0]-0f, m0[1]-0f), hypot(m0[0]-10f, m0[1]-10f), 1e-2f))
    ck("first segment starts vertical", near(h[0][4], 0f, 0.05f) && h[0][5] > 3f)
    val m1 = CurvaturePen.point(h, 1, 0.5f)
    ck("last segment symmetric", near(hypot(m1[0]-10f, m1[1]-10f), hypot(m1[0]-20f, m1[1]-0f), 1e-2f))
    // two anchors stay a straight line
    val two = CurvaturePen.build(listOf(CAnchor(0f,0f), CAnchor(5f,5f)), false)
    ck("two anchors straight", two[0][4] == 0f && two[0][5] == 0f && two[1][2] == 5f)
    // corner anchor has no handles; neighbours still curve
    val cp = listOf(CAnchor(0f,0f), CAnchor(10f,10f, true), CAnchor(20f,0f), CAnchor(30f,10f))
    val hc = CurvaturePen.build(cp, false)
    ck("corner collapsed", hc[1][2]==10f && hc[1][3]==10f && hc[1][4]==10f && hc[1][5]==10f)
    ck("smooth neighbour has handles", hc[2][2] != 20f || hc[2][3] != 0f)
    // end next to a corner stays straight
    val cp2 = listOf(CAnchor(0f,0f), CAnchor(10f,10f, true), CAnchor(20f,0f))
    val hc2 = CurvaturePen.build(cp2, false)
    ck("end next to corner straight", hc2[0][4]==0f && hc2[0][5]==0f && hc2[2][2]==20f && hc2[2][3]==0f)
    // uneven spacing never overshoots outside the hull of the three points much
    val un = CurvaturePen.build(listOf(CAnchor(0f,0f), CAnchor(1f,0f), CAnchor(100f,0f), CAnchor(101f,0f)), false)
    var maxY = 0f; for (s in 0..2) for (k in 0..20) maxY = max(maxY, abs(CurvaturePen.point(un, s, k/20f)[1]))
    ck("collinear points give a straight curve", maxY < 1e-3f)
    // closed: every anchor smooth and C1
    val sq = listOf(CAnchor(0f,0f), CAnchor(10f,0f), CAnchor(10f,10f), CAnchor(0f,10f))
    val hs = CurvaturePen.build(sq, true)
    var c1 = true
    for (i in 0 until 4) { val a = hs[i]; val c = (a[2]-a[0])*(a[5]-a[1]) - (a[3]-a[1])*(a[4]-a[0]); if (abs(c) > 1e-2f) c1 = false }
    ck("closed all collinear", c1)
    val mid = CurvaturePen.point(hs, 3, 1f)   // wraps back to anchor 0
    ck("closed wraps to first anchor", near(mid[0], 0f) && near(mid[1], 0f))
    ck("empty / single safe", CurvaturePen.build(emptyList(), false).isEmpty() && CurvaturePen.build(listOf(CAnchor(1f,1f)), false).size == 1)
    val dup = CurvaturePen.build(listOf(CAnchor(0f,0f), CAnchor(0f,0f), CAnchor(5f,5f)), false)
    ck("duplicate points do not give NaN", dup.all { r -> r.all { !it.isNaN() } })
    val rev = CurvaturePen.build(listOf(CAnchor(0f,0f), CAnchor(10f,0f), CAnchor(0f,0f)), false)
    ck("full reversal no NaN", rev.all { r -> r.all { !it.isNaN() } })

    // ---------- Width profile: flatten ----------
    val line = WidthProfile.flatten(listOf(nodeOf(0f,0f), nodeOf(100f,0f)), false, 1f)!!
    ck("line flatten 2 pts", line.n == 2 && near(line.total, 100f))
    // circle via 4 bezier nodes
    val R = 50f; val k = 0.5523f * R
    val circ = listOf(
        floatArrayOf(R,0f, R,-k, R,k), floatArrayOf(0f,R, k,R, -k,R), floatArrayOf(-R,0f, -R,k, -R,-k), floatArrayOf(0f,-R, -k,-R, k,-R))
    val cl = WidthProfile.flatten(circ, true, 1f)!!
    ck("circle perimeter", abs(cl.total - 2f*PI.toFloat()*R) < 1.5f)
    ck("closed flatten has no repeated start", hypot(cl.x[0]-cl.x[cl.n-1], cl.y[0]-cl.y[cl.n-1]) > 0.5f)
    ck("single node -> null", WidthProfile.flatten(listOf(nodeOf(1f,1f)), false, 1f) == null)

    // ---------- widthAt ----------
    val e = FloatArray(0)
    ck("empty profile = base", near(WidthProfile.widthAt(0.4f, e, e, 2f, false), 2f))
    val pp = floatArrayOf(0.5f); val ww = floatArrayOf(6f)
    ck("ends stay base", near(WidthProfile.widthAt(0f, pp, ww, 2f, false), 2f) && near(WidthProfile.widthAt(1f, pp, ww, 2f, false), 2f))
    ck("point hit exact", near(WidthProfile.widthAt(0.5f, pp, ww, 2f, false), 6f))
    var mono = true; var last = 2f
    for (i in 0..50) { val v = WidthProfile.widthAt(i / 100f, pp, ww, 2f, false); if (v < last - 1e-4f || v > 6.0001f) mono = false; last = v }
    ck("monotone rise, no overshoot", mono)
    val p2 = floatArrayOf(0f, 1f); val w2 = floatArrayOf(10f, 0.5f)
    ck("taper ends exact", near(WidthProfile.widthAt(0f, p2, w2, 2f, false), 10f) && near(WidthProfile.widthAt(1f, p2, w2, 2f, false), 0.5f))
    ck("taper mid is half-way", near(WidthProfile.widthAt(0.5f, p2, w2, 2f, false), 5.25f, 0.01f))
    ck("closed single point constant", near(WidthProfile.widthAt(0.3f, pp, ww, 2f, true), 6f))
    val pc = floatArrayOf(0.2f, 0.7f); val wc = floatArrayOf(2f, 8f)
    ck("closed wraps (0.95 between 0.7 and 1.2)", WidthProfile.widthAt(0.95f, pc, wc, 2f, true) in 2f..8f && WidthProfile.widthAt(0.95f, pc, wc, 2f, true) < 8f)
    ck("closed continuous at the seam", near(WidthProfile.widthAt(0.9999f, pc, wc, 2f, true), WidthProfile.widthAt(0.0001f, pc, wc, 2f, true), 0.05f))

    // ---------- put / remove / pointNear ----------
    var (pa, wa, idx) = WidthProfile.put(e, e, 0.5f, 4f, false)
    ck("put first", pa.size == 1 && idx == 0)
    val r2 = WidthProfile.put(pa, wa, 0.2f, 3f, false); ck("sorted insert", r2.first[0] == 0.2f && r2.first[1] == 0.5f && r2.third == 0)
    val r3 = WidthProfile.put(r2.first, r2.second, 0.505f, 9f, false); ck("moves existing within 1.2%", r3.first.size == 2 && r3.second[1] == 9f && r3.third == 1)
    val r4 = WidthProfile.put(r3.first, r3.second, 0.995f, 1f, false); ck("snaps to end", r4.first.last() == 1f)
    val r5 = WidthProfile.put(r4.first, r4.second, 0.004f, 1f, false); ck("snaps to start", r5.first.first() == 0f)
    ck("pointNear finds", WidthProfile.pointNear(r3.first, 0.21f, 0.03f, false) == 0 && WidthProfile.pointNear(r3.first, 0.35f, 0.03f, false) == -1)
    ck("pointNear closed wrap", WidthProfile.pointNear(floatArrayOf(0.01f), 0.99f, 0.05f, true) == 0)
    val rm = WidthProfile.remove(r3.first, r3.second, 0); ck("remove", rm.first.size == 1 && rm.first[0] == 0.5f)

    // ---------- frame / nearest ----------
    val f0 = WidthProfile.frame(line, 0.25f)
    ck("frame position", near(f0[0], 25f) && near(f0[1], 0f))
    ck("frame left normal of +x is +y", near(f0[2], 0f) && near(f0[3], 1f))
    val nr = WidthProfile.nearest(line, 30f, 7f); ck("nearest fraction", near(nr[0], 0.3f) && near(nr[1], 7f))
    val nr2 = WidthProfile.nearest(line, -20f, 0f); ck("nearest clamps to the end", near(nr2[0], 0f) && near(nr2[1], 20f))
    val fc = WidthProfile.frame(cl, 0f); ck("closed frame start", near(fc[0], R, 0.5f) && near(fc[1], 0f, 0.5f))

    // ---------- outline ----------
    val o1 = WidthProfile.outline(line, e, e, 4f, 2, 0)
    ck("constant width butt: one loop, area = L*w", o1.size == 1 && near(abs(area(o1[0])), 400f, 0.5f))
    val o2 = WidthProfile.outline(line, e, e, 4f, 0, 0)
    val ex = 400f + PI.toFloat() * 2f * 2f
    ck("round caps add a disc", abs(abs(area(o2[0])) - ex) < 0.6f)
    val o3 = WidthProfile.outline(line, e, e, 4f, 1, 0)
    ck("square caps add w/2 each end", near(abs(area(o3[0])), 400f + 2f * 2f * 4f, 0.5f))
    val taper = WidthProfile.outline(line, floatArrayOf(0f, 1f), floatArrayOf(10f, 2f), 4f, 2, 0)
    // trapezoid area with eased width differs from linear; check against numeric integral of widthAt
    var integ = 0f; for (i in 0 until 2000) integ += WidthProfile.widthAt((i + 0.5f) / 2000f, floatArrayOf(0f, 1f), floatArrayOf(10f, 2f), 4f, false) * 100f / 2000f
    ck("taper area matches integral of width", abs(abs(area(taper[0])) - integ) < 1f)
    ck("taper width really narrows (end faces)", run { val l = taper[0]; val xs = (0 until l.size / 2).map { l[it*2] }; val ys = (0 until l.size/2).map { l[it*2+1] }; val atEnd = ys.indices.filter { xs[it] > 99f }.map { ys[it] }; (atEnd.max() - atEnd.min()) < 2.2f })
    val ring = WidthProfile.outline(cl, e, e, 6f, 0, 0)
    ck("closed gives two loops", ring.size == 2)
    val ringArea = abs(abs(area(ring[0])) - abs(area(ring[1])))
    ck("ring area ~ perimeter * width", abs(ringArea - 2f*PI.toFloat()*R*6f) < 0.01f * 2f*PI.toFloat()*R*6f + 8f)
    // bend: L shape, round join on the outside; no NaN, area close to 2 legs
    val el = WidthProfile.flatten(listOf(nodeOf(0f,0f), nodeOf(50f,0f), nodeOf(50f,50f)), false, 1f)!!
    val oe = WidthProfile.outline(el, e, e, 4f, 2, 0)
    ck("L shape no NaN", oe[0].all { !it.isNaN() })
    val polyArea = abs(area(oe[0]))
    ck("L shape area ~ legs + round corner", polyArea in (4f*100f - 8f)..(4f*100f + 8f))
    val oeB = WidthProfile.outline(el, e, e, 4f, 2, 1)
    ck("bevel join smaller than round", abs(area(oeB[0])) <= abs(area(oe[0])) + 0.01f)
    ck("degenerate line -> empty", WidthProfile.outline(WidthProfile.Line(floatArrayOf(1f,1f), floatArrayOf(1f,1f), false), e, e, 2f, 0, 0).isEmpty())

    // ---------- FaceSampler ----------
    val A = floatArrayOf(0f,0f, 10f,0f, 10f,10f, 0f,10f)
    val B = floatArrayOf(5f,5f, 15f,5f, 15f,15f, 5f,15f)
    ck("inside basic", FaceSampler.inside(A, 5f, 5f) && !FaceSampler.inside(A, 12f, 2f))
    ck("signature overlap", FaceSampler.signature(listOf(A, B), 7f, 7f) == listOf(0, 1) && FaceSampler.signature(listOf(A, B), 2f, 2f) == listOf(0) && FaceSampler.signature(listOf(A, B), 14f, 14f) == listOf(1) && FaceSampler.signature(listOf(A, B), 20f, 20f).isEmpty())
    val drag = floatArrayOf(2f,2f, 14f,14f)
    val faces = FaceSampler.touched(listOf(A, B), drag, 0.5f)
    ck("drag touches 3 faces in order", faces.map { it.sig } == listOf(listOf(0), listOf(0, 1), listOf(1)))
    ck("each face has sample points", faces.all { it.px.isNotEmpty() })
    ck("sample points belong to their face", faces.all { f -> f.px.indices.all { FaceSampler.signature(listOf(A, B), f.px[it], f.py[it]) == f.sig } })
    ck("drag outside touches nothing", FaceSampler.touched(listOf(A, B), floatArrayOf(30f,30f, 40f,40f), 0.5f).isEmpty())
    ck("single tap point", FaceSampler.touched(listOf(A, B), floatArrayOf(7f,7f), 0.5f).size == 1)
    ck("empty drag", FaceSampler.touched(listOf(A, B), FloatArray(0), 0.5f).isEmpty())
    val back = FaceSampler.touched(listOf(A, B), floatArrayOf(2f,2f, 14f,14f, 2f,2f), 0.5f)
    ck("revisiting a face does not duplicate it", back.size == 3)

        }
}
