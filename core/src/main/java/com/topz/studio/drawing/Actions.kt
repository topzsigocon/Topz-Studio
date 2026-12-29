package com.topz.studio.drawing

import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One recorded step of an Action: a type and whole-number settings, e.g. Blur radius 8 or Brightness 20 / Contrast -10.
 * Steps are plain data so that an Action can be saved, edited, replayed on the active layer, on every layer or on a
 * whole folder of pictures.
 */
data class ActionStep(val type: String, val p: List<Int> = emptyList()) {
    fun encode() = type + "|" + p.joinToString(",")

    /** Needs the whole picture (changes its size or orientation), so it is not used on a single layer. */
    val geometric: Boolean get() = type == ActionSteps.ROT90 || type == ActionSteps.RESIZE
    /** Moves pixels of the whole layer (ignores a selection). */
    val moves: Boolean get() = type == ActionSteps.FLIPH || type == ActionSteps.FLIPV

    fun label(): String = when (type) {
        ActionSteps.BC -> "Brightness ${sg(p, 0)} / Contrast ${sg(p, 1)}"
        ActionSteps.HSL -> "Hue ${sg(p, 0)} / Saturation ${sg(p, 1)} / Lightness ${sg(p, 2)}"
        ActionSteps.LEVELS -> "Levels black ${g(p, 0)}, white ${g(p, 1)}, gamma ${g(p, 2)} %"
        ActionSteps.CURVES -> "Curves"
        ActionSteps.INVERT -> "Invert colours"
        ActionSteps.BLUR -> "Blur radius ${g(p, 0)}"
        ActionSteps.SHARPEN -> "Sharpen radius ${g(p, 0)}, amount ${g(p, 1)} %"
        ActionSteps.FLIPH -> "Flip left-right"
        ActionSteps.FLIPV -> "Flip top-bottom"
        ActionSteps.ROT90 -> "Rotate 90° clockwise"
        ActionSteps.RESIZE -> "Fit within ${g(p, 0)} px (never enlarges)"
        else -> type
    }

    private fun g(l: List<Int>, i: Int) = l.getOrElse(i) { 0 }
    private fun sg(l: List<Int>, i: Int) = g(l, i).let { if (it > 0) "+$it" else "$it" }

    companion object {
        fun decode(s: String): ActionStep? {
            val b = s.indexOf('|'); if (b <= 0) return null
            val t = s.substring(0, b)
            if (t !in ActionSteps.ALL) return null
            val rest = s.substring(b + 1)
            val p = if (rest.isEmpty()) emptyList() else rest.split(',').map { it.trim().toIntOrNull() ?: return null }
            if (p.size != ActionSteps.paramCount(t)) return null
            return ActionStep(t, p)
        }
    }
}

object ActionSteps {
    const val BC = "BC"; const val HSL = "HSL"; const val LEVELS = "LEVELS"; const val CURVES = "CURVES"
    const val INVERT = "INVERT"; const val BLUR = "BLUR"; const val SHARPEN = "SHARPEN"
    const val FLIPH = "FLIPH"; const val FLIPV = "FLIPV"; const val ROT90 = "ROT90"; const val RESIZE = "RESIZE"
    val ALL = setOf(BC, HSL, LEVELS, CURVES, INVERT, BLUR, SHARPEN, FLIPH, FLIPV, ROT90, RESIZE)

    fun paramCount(t: String) = when (t) {
        BC -> 2; HSL -> 3; LEVELS -> 3; CURVES -> 1024; BLUR -> 1; SHARPEN -> 2; RESIZE -> 1; else -> 0
    }

    fun curves(l: List<IntArray>) = ActionStep(CURVES, l.flatMap { it.toList() })

    /** One editable setting of a step: its name and allowed range. Curves have none (they are drawn, not typed). */
    class Spec(val label: String, val min: Int, val max: Int)

    fun specs(t: String): List<Spec> = when (t) {
        BC -> listOf(Spec("Brightness", -100, 100), Spec("Contrast", -100, 100))
        HSL -> listOf(Spec("Hue", -180, 180), Spec("Saturation", -100, 100), Spec("Lightness", -100, 100))
        LEVELS -> listOf(Spec("Black", 0, 254), Spec("White", 1, 255), Spec("Gamma %", 10, 300))
        BLUR -> listOf(Spec("Radius", 1, 100))
        SHARPEN -> listOf(Spec("Radius", 1, 50), Spec("Amount %", 10, 300))
        RESIZE -> listOf(Spec("Longest side (px)", 16, 20000))
        else -> emptyList()
    }

    /** [s] with its numbers forced into the allowed ranges (Levels white stays above black). */
    fun clamped(s: ActionStep): ActionStep {
        val sp = specs(s.type)
        if (sp.isEmpty() || sp.size != s.p.size) return s
        val v = s.p.mapIndexed { i, x -> x.coerceIn(sp[i].min, sp[i].max) }.toMutableList()
        if (s.type == LEVELS && v[1] <= v[0]) v[1] = (v[0] + 1).coerceAtMost(255)
        return ActionStep(s.type, v)
    }
}

/** Ready-made actions the user can add to their own list. */
object ReadyActions {
    val all: List<Action> = listOf(
        Action("Black and white", mutableListOf(ActionStep(ActionSteps.HSL, listOf(0, -100, 0)))),
        Action("Vivid colours", mutableListOf(ActionStep(ActionSteps.HSL, listOf(0, 25, 0)), ActionStep(ActionSteps.BC, listOf(0, 15)))),
        Action("Soft and light", mutableListOf(ActionStep(ActionSteps.BLUR, listOf(3)), ActionStep(ActionSteps.BC, listOf(10, -5)))),
        Action("Sharpen photo", mutableListOf(ActionStep(ActionSteps.SHARPEN, listOf(2, 80)))),
        Action("Web size 1600 px", mutableListOf(ActionStep(ActionSteps.RESIZE, listOf(1600)), ActionStep(ActionSteps.SHARPEN, listOf(1, 60)))),
        Action("Small 800 px", mutableListOf(ActionStep(ActionSteps.RESIZE, listOf(800)), ActionStep(ActionSteps.SHARPEN, listOf(1, 50)))),
        Action("Negative", mutableListOf(ActionStep(ActionSteps.INVERT))),
        Action("Mirror", mutableListOf(ActionStep(ActionSteps.FLIPH)))
    )
}

/** A named list of steps. */
class Action(var name: String, val steps: MutableList<ActionStep> = ArrayList()) {
    fun copy(newName: String) = Action(newName, steps.toMutableList())
}

/** File names the folder batch has already produced ("..._edited.png"). */
fun isEditedName(name: String): Boolean = name.substringBeforeLast('.', name).lowercase().endsWith("_edited")

/** Saves Actions as text: one line per Action, `name<TAB>step;step;…` with the name URL-encoded. */
object ActionStore {
    fun encode(list: List<Action>): String =
        list.joinToString("\n") { URLEncoder.encode(it.name, "UTF-8") + "\t" + it.steps.joinToString(";") { s -> s.encode() } }

    fun decode(text: String): List<Action> {
        val out = ArrayList<Action>()
        for (line in text.split('\n')) {
            if (line.isBlank()) continue
            val tab = line.indexOf('\t'); if (tab < 0) continue
            val name = try { URLDecoder.decode(line.substring(0, tab), "UTF-8") } catch (e: Exception) { continue }
            val a = Action(name.ifBlank { "Action" })
            val body = line.substring(tab + 1)
            if (body.isNotEmpty()) body.split(';').forEach { ActionStep.decode(it)?.let { s -> a.steps.add(s) } }
            out.add(a)
        }
        return out
    }

    /** A name that no other Action uses. */
    fun uniqueName(list: List<Action>, wanted: String): String {
        val base = wanted.trim().ifEmpty { "Action" }
        if (list.none { it.name == base }) return base
        var n = 2
        while (list.any { it.name == "$base $n" }) n++
        return "$base $n"
    }
}

/** Plays steps on non-premultiplied ARGB pixels. Pure: no Android classes. */
object ActionRunner {
    class Out(val px: IntArray, val w: Int, val h: Int, val skipped: Int)

    /**
     * Runs [steps] on [px] (size [w] x [h]; changed in place when the size stays the same).
     * [cov] limits colour steps to a selection (0..255 per pixel, same size as the layer); it is only used while the size has not changed.
     * With [geometry] false (a single layer) rotate and resize steps are skipped and flips are skipped when [cov] is set; the number skipped is returned.
     */
    fun run(steps: List<ActionStep>, px: IntArray, w: Int, h: Int, cov: ByteArray?, geometry: Boolean): Out {
        var cur = px; var cw = w; var ch = h; var c = cov; var skipped = 0
        for (s in steps) {
            if (s.geometric && !geometry) { skipped++; continue }
            if (s.moves && c != null && !geometry) { skipped++; continue }
            when (s.type) {
                ActionSteps.FLIPH -> { flipH(cur, cw, ch); c = c?.let { flipBytesH(it, cw, ch) } }
                ActionSteps.FLIPV -> { flipV(cur, cw, ch); c = c?.let { flipBytesV(it, cw, ch) } }
                ActionSteps.ROT90 -> { cur = rot90(cur, cw, ch); val t = cw; cw = ch; ch = t; c = null }
                ActionSteps.RESIZE -> {
                    val side = s.p[0].coerceAtLeast(1)
                    if (max(cw, ch) > side) {
                        val f = side.toFloat() / max(cw, ch)
                        val nw = max(1, (cw * f).roundToInt()); val nh = max(1, (ch * f).roundToInt())
                        cur = shrink(cur, cw, ch, nw, nh); cw = nw; ch = nh; c = null
                    }
                }
                ActionSteps.BLUR -> {
                    if (cw.toLong() * ch > Adjust.BLUR_MAX_PIXELS) throw IllegalStateException("Picture too large for Blur / Sharpen")
                    Adjust.blurPixels(cur, cw, ch, s.p[0], false, 0f, c)
                }
                ActionSteps.SHARPEN -> {
                    if (cw.toLong() * ch > Adjust.BLUR_MAX_PIXELS) throw IllegalStateException("Picture too large for Blur / Sharpen")
                    Adjust.blurPixels(cur, cw, ch, s.p[0], true, s.p[1] / 100f, c)
                }
                else -> {
                    val m = pixelMap(s) ?: continue
                    for (i in cur.indices) {
                        val o = cur[i]
                        if ((o ushr 24) == 0) continue
                        val r = m.map(o)
                        cur[i] = if (c == null) r else Adjust.mix(o, r, c[i].toInt() and 255)
                    }
                }
            }
        }
        return Out(cur, cw, ch, skipped)
    }

    fun pixelMap(s: ActionStep): PixelMap? = when (s.type) {
        ActionSteps.BC -> Adjust.brightnessContrast(s.p[0], s.p[1])
        ActionSteps.HSL -> Adjust.hsl(s.p[0], s.p[1], s.p[2])
        ActionSteps.LEVELS -> Adjust.levels(s.p[0], s.p[1], s.p[2])
        ActionSteps.INVERT -> Adjust.invert()
        ActionSteps.CURVES -> Adjust.curves(
            IntArray(256) { s.p[it] }, IntArray(256) { s.p[256 + it] }, IntArray(256) { s.p[512 + it] }, IntArray(256) { s.p[768 + it] })
        else -> null
    }

    fun flipH(px: IntArray, w: Int, h: Int) {
        for (y in 0 until h) { var a = y * w; var b = a + w - 1; while (a < b) { val t = px[a]; px[a] = px[b]; px[b] = t; a++; b-- } }
    }

    fun flipV(px: IntArray, w: Int, h: Int) {
        for (y in 0 until h / 2) { val a = y * w; val b = (h - 1 - y) * w; for (x in 0 until w) { val t = px[a + x]; px[a + x] = px[b + x]; px[b + x] = t } }
    }

    private fun flipBytesH(c: ByteArray, w: Int, h: Int): ByteArray {
        for (y in 0 until h) { var a = y * w; var b = a + w - 1; while (a < b) { val t = c[a]; c[a] = c[b]; c[b] = t; a++; b-- } }
        return c
    }

    private fun flipBytesV(c: ByteArray, w: Int, h: Int): ByteArray {
        for (y in 0 until h / 2) { val a = y * w; val b = (h - 1 - y) * w; for (x in 0 until w) { val t = c[a + x]; c[a + x] = c[b + x]; c[b + x] = t } }
        return c
    }

    /** Clockwise quarter turn: the result is [h] wide and [w] tall. */
    fun rot90(px: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(px.size)
        for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = px[y * w + x]
        return out
    }

    /** Area-average reduction (colours weighted by alpha so transparent pixels do not darken the edges). */
    fun shrink(px: IntArray, w: Int, h: Int, nw: Int, nh: Int): IntArray {
        val out = IntArray(nw * nh)
        for (y in 0 until nh) {
            val y0 = (y.toLong() * h / nh).toInt(); val y1 = max(y0 + 1, min(h, ((y + 1).toLong() * h / nh).toInt()))
            for (x in 0 until nw) {
                val x0 = (x.toLong() * w / nw).toInt(); val x1 = max(x0 + 1, min(w, ((x + 1).toLong() * w / nw).toInt()))
                var a = 0L; var r = 0L; var g = 0L; var b = 0L; var n = 0
                for (yy in y0 until y1) for (xx in x0 until x1) {
                    val p = px[yy * w + xx]; val pa = p ushr 24
                    a += pa; r += ((p shr 16) and 255) * pa; g += ((p shr 8) and 255) * pa; b += (p and 255) * pa; n++
                }
                out[y * nw + x] = if (a == 0L) 0 else (((a + n / 2) / n).toInt() shl 24) or ((((r + a / 2) / a).toInt()) shl 16) or ((((g + a / 2) / a).toInt()) shl 8) or (((b + a / 2) / a).toInt())
            }
        }
        return out
    }
}
