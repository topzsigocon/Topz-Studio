package com.topz.studio.drawing

import org.junit.Assert.assertTrue
import org.junit.Test

class ActionsTest {
    private fun grid(w: Int, h: Int) = IntArray(w * h) { i -> (0xFF shl 24) or ((i * 7) and 255 shl 16) or ((i * 13) and 255 shl 8) or ((i * 29) and 255) }

    @Test fun stepEncodeDecodeRoundTrip() {
        val steps = listOf(ActionStep(ActionSteps.BC, listOf(20, -10)), ActionStep(ActionSteps.INVERT), ActionStep(ActionSteps.SHARPEN, listOf(4, 150)),
            ActionSteps.curves(listOf(IntArray(256) { it }, IntArray(256) { it }, IntArray(256) { 255 - it }, IntArray(256) { it })))
        for (s in steps) assertTrue("round trip ${s.type}", ActionStep.decode(s.encode()) == s)
    }

    @Test fun badStepsAreRejected() {
        assertTrue("unknown type", ActionStep.decode("NOPE|1") == null)
        assertTrue("wrong count", ActionStep.decode("BC|1") == null)
        assertTrue("not a number", ActionStep.decode("BC|1,x") == null)
        assertTrue("no bar", ActionStep.decode("BC") == null)
    }

    @Test fun storeRoundTripWithOddNames() {
        val a = Action("Sunny / warm\ttab; \"quote\" ñ", mutableListOf(ActionStep(ActionSteps.HSL, listOf(5, 10, -3)), ActionStep(ActionSteps.FLIPH)))
        val b = Action("Empty")
        val back = ActionStore.decode(ActionStore.encode(listOf(a, b)))
        assertTrue("two actions", back.size == 2)
        assertTrue("name kept", back[0].name == a.name)
        assertTrue("steps kept", back[0].steps == a.steps)
        assertTrue("empty kept", back[1].name == "Empty" && back[1].steps.isEmpty())
        assertTrue("garbage ignored", ActionStore.decode("\n\nx\nbroken\tNOPE|1;BC|1,2\n").single().steps.size == 1)
    }

    @Test fun uniqueNames() {
        val l = listOf(Action("A"), Action("A 2"))
        assertTrue("new", ActionStore.uniqueName(l, "B") == "B")
        assertTrue("clash", ActionStore.uniqueName(l, "A") == "A 3")
        assertTrue("blank", ActionStore.uniqueName(emptyList(), "  ") == "Action")
    }

    @Test fun colourStepsMatchDirectAdjust() {
        val px = grid(8, 6); val want = px.copyOf()
        val m = Adjust.brightnessContrast(30, 20); for (i in want.indices) want[i] = m.map(want[i])
        val out = ActionRunner.run(listOf(ActionStep(ActionSteps.BC, listOf(30, 20))), px, 8, 6, null, geometry = false)
        assertTrue("same pixels", out.px.contentEquals(want))
        assertTrue("nothing skipped", out.skipped == 0)
    }

    @Test fun invertTwiceIsIdentity() {
        val px = grid(5, 5); val orig = px.copyOf()
        val s = ActionStep(ActionSteps.INVERT)
        ActionRunner.run(listOf(s, s), px, 5, 5, null, false)
        assertTrue("identity", px.contentEquals(orig))
    }

    @Test fun selectionCoverageLimitsColourSteps() {
        val px = grid(4, 1); val orig = px.copyOf()
        val cov = byteArrayOf(0, 0, 255.toByte(), 255.toByte())
        ActionRunner.run(listOf(ActionStep(ActionSteps.INVERT)), px, 4, 1, cov, false)
        assertTrue("outside kept", px[0] == orig[0] && px[1] == orig[1])
        assertTrue("inside changed", px[2] != orig[2] && px[3] != orig[3])
    }

    @Test fun flipsAndRotation() {
        val w = 5; val h = 3; val px = grid(w, h); val orig = px.copyOf()
        ActionRunner.run(listOf(ActionStep(ActionSteps.FLIPH), ActionStep(ActionSteps.FLIPH)), px, w, h, null, true)
        assertTrue("flipH twice", px.contentEquals(orig))
        ActionRunner.run(listOf(ActionStep(ActionSteps.FLIPV), ActionStep(ActionSteps.FLIPV)), px, w, h, null, true)
        assertTrue("flipV twice", px.contentEquals(orig))
        val r = ActionStep(ActionSteps.ROT90)
        val out = ActionRunner.run(listOf(r), px, w, h, null, true)
        assertTrue("size swapped", out.w == h && out.h == w)
        assertTrue("top-left goes to top-right", out.px[0 * out.w + (out.w - 1)] == orig[0])
        val four = ActionRunner.run(listOf(r, r, r, r), orig.copyOf(), w, h, null, true)
        assertTrue("four turns", four.w == w && four.h == h && four.px.contentEquals(orig))
    }

    @Test fun layerModeSkipsPictureSizeSteps() {
        val px = grid(6, 4); val orig = px.copyOf()
        val out = ActionRunner.run(listOf(ActionStep(ActionSteps.ROT90), ActionStep(ActionSteps.RESIZE, listOf(2))), px, 6, 4, null, false)
        assertTrue("skipped 2", out.skipped == 2)
        assertTrue("untouched", out.w == 6 && out.h == 4 && out.px.contentEquals(orig))
        val withSel = ActionRunner.run(listOf(ActionStep(ActionSteps.FLIPH)), px, 6, 4, ByteArray(24) { 255.toByte() }, false)
        assertTrue("flip skipped under a selection", withSel.skipped == 1 && withSel.px.contentEquals(orig))
    }

    @Test fun resizeFitsAndNeverEnlarges() {
        val px = IntArray(400 * 200) { 0xFF3366CC.toInt() }
        val out = ActionRunner.run(listOf(ActionStep(ActionSteps.RESIZE, listOf(100))), px, 400, 200, null, true)
        assertTrue("100 x 50", out.w == 100 && out.h == 50)
        assertTrue("flat colour kept", out.px.all { it == 0xFF3366CC.toInt() })
        val small = ActionRunner.run(listOf(ActionStep(ActionSteps.RESIZE, listOf(1000))), IntArray(10 * 10), 10, 10, null, true)
        assertTrue("not enlarged", small.w == 10 && small.h == 10)
        val t = IntArray(8 * 8)   // fully transparent stays transparent
        assertTrue("transparent", ActionRunner.shrink(t, 8, 8, 2, 2).all { it == 0 })
    }

    @Test fun blurKeepsFlatAreasAndSelectionLimitsIt() {
        val flat = IntArray(30 * 30) { 0xFF808080.toInt() }
        ActionRunner.run(listOf(ActionStep(ActionSteps.BLUR, listOf(5))), flat, 30, 30, null, false)
        assertTrue("flat stays flat", flat.all { (it and 0xFFFFFF) == 0x808080 && (it ushr 24) == 255 })
        val px = grid(30, 30); val orig = px.copyOf()
        ActionRunner.run(listOf(ActionStep(ActionSteps.BLUR, listOf(4))), px, 30, 30, ByteArray(900), false)
        assertTrue("zero coverage untouched", px.contentEquals(orig))
    }

    @Test fun curvesStepMatchesAdjustCurves() {
        val id = IntArray(256) { it }; val inv = IntArray(256) { 255 - it }
        val px = grid(4, 4); val want = px.copyOf(); val m = Adjust.curves(inv, id, id, id)
        for (i in want.indices) want[i] = m.map(want[i])
        ActionRunner.run(listOf(ActionSteps.curves(listOf(inv, id, id, id))), px, 4, 4, null, false)
        assertTrue("curves", px.contentEquals(want))
    }

    @Test fun readyActionsAreValidAndSurviveSaving() {
        val back = ActionStore.decode(ActionStore.encode(ReadyActions.all))
        assertTrue("same count", back.size == ReadyActions.all.size)
        for ((i, a) in ReadyActions.all.withIndex()) {
            assertTrue("steps kept ${a.name}", back[i].steps == a.steps && a.steps.isNotEmpty())
            for (st in a.steps) assertTrue("in range ${a.name}", ActionSteps.clamped(st) == st)
        }
        assertTrue("names unique", ReadyActions.all.map { it.name }.toSet().size == ReadyActions.all.size)
    }

    @Test fun specsMatchParameterCountsAndClamp() {
        for (t in ActionSteps.ALL) {
            val n = ActionSteps.specs(t).size
            assertTrue("spec count $t", n == 0 || n == ActionSteps.paramCount(t))
        }
        assertTrue("clamp high", ActionSteps.clamped(ActionStep(ActionSteps.BLUR, listOf(500))).p == listOf(100))
        assertTrue("clamp low", ActionSteps.clamped(ActionStep(ActionSteps.BC, listOf(-300, 7))).p == listOf(-100, 7))
        assertTrue("levels white above black", ActionSteps.clamped(ActionStep(ActionSteps.LEVELS, listOf(100, 50, 100))).p == listOf(100, 101, 100))
        val inv = ActionStep(ActionSteps.INVERT)
        assertTrue("no params untouched", ActionSteps.clamped(inv) == inv)
    }

    @Test fun editedNamesAreRecognised() {
        assertTrue("png", isEditedName("IMG_1_edited.png"))
        assertTrue("case", isEditedName("a_EDITED.JPG"))
        assertTrue("no extension", isEditedName("x_edited"))
        assertTrue("plain", !isEditedName("IMG_1.png"))
        assertTrue("word inside", !isEditedName("edited_photo.png"))
    }
}
