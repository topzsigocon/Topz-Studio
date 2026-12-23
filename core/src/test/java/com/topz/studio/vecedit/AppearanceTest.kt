package com.topz.studio.vecedit

import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    private fun names(l: List<AppItem>) = l.joinToString(",") { "${it.color}${if (it.below) "b" else "a"}" }

    @Test fun orderAndMove() {
        val a = AppItem(true, 1, 1f, 1f, true); val b = AppItem(false, 2, 0f, 1f, true)
        val c = AppItem(true, 3); val d = AppItem(true, 4)
        val l = mutableListOf(a, b, c, d)
        assertTrue("below", Appearance.below(l).map { it.color } == listOf(1, 2))
        assertTrue("above", Appearance.above(l).map { it.color } == listOf(3, 4))
        // move within the above group
        assertTrue("moved", Appearance.move(l, l.indexOf(c), true))
        assertTrue("c over d: " + names(l), Appearance.above(l).map { it.color } == listOf(4, 3))
        assertTrue("top stays", !Appearance.move(l, l.indexOf(c), true))
        // bottom of the above group crosses to the below group, on top of it
        assertTrue("cross down", Appearance.move(l, l.indexOf(d), false))
        assertTrue("d below: " + names(l), d.below && Appearance.below(l).map { it.color } == listOf(1, 2, 4))
        // top of the below group crosses up to the above group
        assertTrue("cross up", Appearance.move(l, l.indexOf(d), true))
        assertTrue("d above again: " + names(l), !d.below && Appearance.above(l).first() === d)
        assertTrue("bad index", !Appearance.move(l, 99, true))
        val bottom = Appearance.below(l).first()
        assertTrue("bottom stays", !Appearance.move(l, l.indexOf(bottom), false))
    }

    @Test fun copyIsDeep() {
        val a = AppItem(true, 5, 2f, 0.5f, true); val b = a.copy(); b.color = 9; b.below = false
        assertTrue("independent", a.color == 5 && a.below && b.color == 9 && !b.below && b.width == 2f && b.alpha == 0.5f)
        assertTrue("label", Appearance.label(a) == "Stroke 2.0 (below)" && Appearance.label(AppItem(false, 1)) == "Fill")
    }
}
