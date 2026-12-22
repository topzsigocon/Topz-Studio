package com.topz.studio.vecedit

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.*

class LayoutTest {
    private fun ck(name: String, ok: Boolean) { assertTrue(name, ok) }
    private fun near(a: Float, b: Float, e: Float = 1e-3f) = abs(a - b) <= e
    @Test fun smartGuidesAlignDimensionConnector() {
    // ---- smart guides ----
    val other = Box(100f, 100f, 140f, 120f)
    val m1 = Box(30f, 50f, 60f, 70f)
    val none = SmartGuides.snap(m1, listOf(other), 3f)
    ck("far away: no snap", none.dx == 0f && none.dy == 0f && none.lines.isEmpty())
    val m2 = Box(62f, 98f, 92f, 118f)   // right edge 92 vs other.left 100 (8 away), top 98 vs 100 (2 away)
    val s2 = SmartGuides.snap(m2, listOf(other), 3f)
    ck("snaps y only when x is out of range", near(s2.dx, 0f) && near(s2.dy, 2f))
    ck("horizontal guides at top, centre and bottom (same heights), none vertical", s2.lines.size == 3 && s2.lines.all { !it.vertical } && s2.lines.any { near(it.pos, 100f) })
    val m3 = Box(98f, 130f, 128f, 150f)  // left 98 vs 100 (2), centre 113 vs 120 (7)...
    val s3 = SmartGuides.snap(m3, listOf(other), 3f)
    ck("snaps left edges", near(s3.dx, 2f) && s3.lines.any { it.vertical && near(it.pos, 100f) })
    val m4 = Box(105f, 130f, 135f, 150f)  // centre 120 == other centre 120
    val s4 = SmartGuides.snap(m4, listOf(other), 3f)
    ck("centre to centre no move + guide", near(s4.dx, 0f) && s4.lines.any { it.vertical && near(it.pos, 120f) })
    ck("guide spans both objects", s4.lines.first { it.vertical }.let { near(it.from, 100f) && near(it.to, 150f) })
    val s5 = SmartGuides.snap(Box(99f, 99f, 119f, 109f), listOf(other, Box(101.5f, 10f, 130f, 20f)), 3f)
    ck("nearest candidate wins (1 beats 2.5)", near(s5.dx, 1f))
    ck("no others -> nothing", SmartGuides.snap(m1, emptyList(), 3f).lines.isEmpty())
    val s6 = SmartGuides.snap(Box(99.5f, 0f, 115f, 5f), listOf(other, Box(100f, 200f, 150f, 210f)), 3f)
    ck("same x from two objects merges into one line spanning all", s6.lines.count { it.vertical && near(it.pos, 100f) } == 1 && s6.lines.first { it.vertical && near(it.pos, 100f) }.let { near(it.from, 0f) && near(it.to, 210f) })

    // ---- align to key ----
    val us = listOf(Box(0f, 0f, 10f, 10f), Box(30f, 5f, 50f, 25f), Box(100f, 40f, 105f, 60f))
    val ak = Layout.alignToKey(0, us, 1)
    ck("left to key: key stays", ak[1][0] == 0f && ak[1][1] == 0f)
    ck("left to key moves others", near(ak[0][0], 30f) && near(ak[2][0], -70f) && ak.all { it[1] == 0f })
    val ac = Layout.alignToKey(1, us, 2); ck("centre h to key", near(ac[0][0], 102.5f - 5f) && near(ac[1][0], 102.5f - 40f))
    val ar = Layout.alignToKey(2, us, 0); ck("right to key", near(ar[1][0], 10f - 50f) && near(ar[2][0], 10f - 105f))
    val at = Layout.alignToKey(3, us, 1); ck("top to key", near(at[0][1], 5f) && near(at[2][1], -35f) && at[0][0] == 0f)
    val acv = Layout.alignToKey(4, us, 1); ck("centre v to key", near(acv[0][1], 15f - 5f))
    val ab = Layout.alignToKey(5, us, 1); ck("bottom to key", near(ab[0][1], 15f) && near(ab[2][1], -35f))
    ck("bad key = no move", Layout.alignToKey(0, us, 9).all { it[0] == 0f && it[1] == 0f })
    // after applying, the aligned edges really coincide
    val moved = us.mapIndexed { i, r -> r.moved(ak[i][0], ak[i][1]) }
    ck("all lefts equal after align", moved.all { near(it.l, 30f) })

    // ---- distribute spacing ----
    val row = listOf(Box(0f, 0f, 10f, 10f), Box(40f, 0f, 60f, 10f), Box(100f, 0f, 130f, 10f))
    val d1 = Layout.distributeSpacing(row, 5f, true, -1)
    val placed = row.mapIndexed { i, r -> r.moved(d1[i][0], d1[i][1]) }
    ck("first stays, gaps are 5", d1[0][0] == 0f && near(placed[1].l - placed[0].r, 5f) && near(placed[2].l - placed[1].r, 5f))
    val d2 = Layout.distributeSpacing(row, 5f, true, 1)
    val p2 = row.mapIndexed { i, r -> r.moved(d2[i][0], d2[i][1]) }
    ck("key in the middle stays, both sides gap 5", d2[1][0] == 0f && near(p2[1].l - p2[0].r, 5f) && near(p2[2].l - p2[1].r, 5f))
    val col = listOf(Box(0f, 50f, 10f, 60f), Box(0f, 0f, 10f, 20f))
    val d3 = Layout.distributeSpacing(col, 2f, false, -1)   // order by position: the one at y=0 first
    ck("vertical, order by position", d3[1][1] == 0f && near(50f + d3[0][1], 22f))
    ck("single unit unchanged", Layout.distributeSpacing(listOf(row[0]), 5f, true, 0)[0][0] == 0f)
    val d4 = Layout.distributeSpacing(listOf(Box(0f, 0f, 10f, 10f), Box(5f, 0f, 15f, 10f)), 0f, true, -1)
    ck("overlapping objects become touching", near(5f + d4[1][0], 10f))

    // ---- cycle ----
    ck("cycle next/prev/wrap", Layout.cycle(5, 2, 1) == 3 && Layout.cycle(5, 2, -1) == 1 && Layout.cycle(5, 4, 1) == 0 && Layout.cycle(5, 0, -1) == 4)
    ck("cycle from nothing", Layout.cycle(5, -1, 1) == 0 && Layout.cycle(5, -1, -1) == 4 && Layout.cycle(0, -1, 1) == -1)
    ck("cycle one object", Layout.cycle(1, 0, 1) == 0)

    // ---- dimension ----
    val dm = Dimension.build(0f, 0f, 30f, 40f, 6f)!!
    ck("length 50", near(dm.length, 50f))
    ck("5 lines", dm.lines.size == 5)
    val dl = dm.lines[0]; ck("dimension line parallel to AB and as long", near(hypot(dl[2]-dl[0], dl[3]-dl[1]), 50f) && near((dl[2]-dl[0])*40f - (dl[3]-dl[1])*30f, 0f, 1e-2f))
    ck("dimension line offset by 6", near(abs((dl[0]-0f)*(-0.8f) + (dl[1]-0f)*0.6f), 6f, 1e-2f))
    ck("extension line starts on the point", near(dm.lines[1][0], 0f) && near(dm.lines[1][1], 0f) && near(dm.lines[2][0], 30f) && near(dm.lines[2][1], 40f))
    ck("extension overshoots the dimension line", hypot(dm.lines[1][2]-dm.lines[1][0], dm.lines[1][3]-dm.lines[1][1]) > 6f)
    ck("angle in (-90,90]", dm.angle > -90f && dm.angle <= 90f && near(dm.angle, 53.130f, 0.01f))
    val dr = Dimension.build(30f, 40f, 0f, 0f, 6f)!!   // reversed direction must not give upside-down text
    ck("reversed keeps readable angle", near(dr.angle, 53.130f, 0.01f))
    val dh = Dimension.build(0f, 0f, 20f, 0f, 5f)!!
    ck("horizontal label above the dimension line (smaller y than the line when side is +n)", near(dh.angle, 0f) && near(dh.labelX, 10f) )
    ck("label sits next to the line", abs(dh.labelY - dh.lines[0][1]) < 2f)
    val dn = Dimension.build(0f, 0f, 20f, 0f, -5f)!!
    ck("negative offset is the other side", near(dn.lines[0][1], -5f) && near(dh.lines[0][1], 5f))
    ck("zero length -> null", Dimension.build(1f, 1f, 1f, 1f, 5f) == null)
    val dv = Dimension.build(0f, 0f, 0f, -20f, 5f)!!; ck("vertical angle 90", near(dv.angle, 90f))

    // ---- connector ----
    val a = Box(0f, 0f, 20f, 20f); val b = Box(60f, 40f, 80f, 60f); val c = Box(5f, 70f, 25f, 90f)
    val s1 = Connector.route(a, b, false); ck("diagonal, far apart horizontally: straight from a.right to b.left", s1.size == 4 && near(s1[0], 20f) && near(s1[2], 60f) && near(s1[1], 10f) && near(s1[3], 50f))
    val e1 = Connector.route(a, b, true); ck("elbow has 4 points with a vertical middle leg", e1.size == 8 && near(e1[2], 40f) && near(e1[4], 40f) && near(e1[3], 10f) && near(e1[5], 50f))
    val e2 = Connector.route(a, c, true); ck("stacked: vertical route from a.bottom to c.top", e2.size == 8 && near(e2[1], 20f) && near(e2[7], 70f) && near(e2[3], 45f))
    val s2c = Connector.route(a, Box(0f, 70f, 20f, 90f), true); ck("aligned objects: elbow collapses to a straight line", s2c.size == 4)
    val ov = Connector.route(Box(0f, 0f, 20f, 20f), Box(10f, 10f, 30f, 30f), true); ck("overlapping: centre to centre", ov.size == 4 && near(ov[0], 10f) && near(ov[2], 20f))
    val back = Connector.route(b, a, false); ck("reverse direction starts at b.left", near(back[0], 60f) && near(back[2], 20f))

        }
}
