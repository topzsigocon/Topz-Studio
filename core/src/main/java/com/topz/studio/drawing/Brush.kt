package com.topz.studio.drawing

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

enum class GrainKind { NONE, PAPER, CHARCOAL, CANVAS, CRAYON, WATER, CUSTOM }

/**
 * Brush parameters. size is the diameter in canvas pixels; fractions are 0..1.
 * opacity caps the whole stroke (overlaps do not add up), flow is the strength of each dab.
 */
data class Brush(
    var name: String,
    var category: String = "Custom",
    var size: Float = 12f,
    var opacity: Float = 1f,
    var flow: Float = 1f,
    var hardness: Float = 0.8f,
    var spacing: Float = 0.1f,           // fraction of the diameter between two dabs
    var roundness: Float = 1f,           // 1 = round, smaller = flat / calligraphic
    var angle: Float = 0f,               // degrees
    var angleFollow: Boolean = false,    // rotate the tip with the stroke direction
    var scatter: Float = 0f,             // random offset, fraction of the diameter
    var sizeJitter: Float = 0f,
    var pressureSize: Boolean = true,
    var pressureOpacity: Boolean = false,
    var minSize: Float = 0.2f,           // size at zero pressure, fraction of `size`
    var tilt: Float = 0f,                // 0..1 how strongly stylus tilt shades / widens the tip
    var smoothing: Float = 0.2f,         // stabilization: 0 = raw input, 0.92 = very smooth
    var streamline: Float = 0f,          // smooths pressure / tilt changes along the stroke
    var grain: GrainKind = GrainKind.NONE,
    var grainStrength: Float = 0.6f,
    var grainScale: Float = 1f,
    var mix: Float = 0f,                 // colour pickup from the canvas (wet mixing)
    var grainAngle: Float = 0f,          // rotation of the grain texture, degrees
    var grainRandom: Boolean = false,    // new random grain offset for every stroke
    var pressureCurve: Float = 1f,       // <1 = soft (light pressure already strong), >1 = firm
    var taperStart: Float = 0f,          // 0..1 how long the stroke takes to grow to full size
    var taperEnd: Float = 0f,            // 0..1 how long the stroke takes to shrink at its end
    var angleJitter: Float = 0f,         // 0..1 random tip rotation (1 = +-180 degrees)
    var opacityJitter: Float = 0f,       // 0..1 random strength per dab
    var tipId: String? = null,           // custom tip image (TipStore); null = round tip
    var grainId: String? = null,         // custom grain image used when grain == CUSTOM
    var smudge: Boolean = false,
    var pixel: Boolean = false,
    var eraser: Boolean = false,
    var retouch: Int = 0,                // Retouch mode (dodge, burn, sponge, blur, sharpen, clone); set by the Retouch tool, never saved
    var builtIn: Boolean = false
)

/** Built-in presets plus the user's own brushes (persisted as JSON, importable / exportable). */
object BrushLibrary {
    val categories = listOf("Pencil", "Pen", "Ink", "Calligraphy", "Airbrush", "Marker", "Paint", "Watercolor", "Texture", "Smudge", "Custom")

    val builtIn: List<Brush> = listOf(
        Brush("Pencil", "Pencil", size = 5f, opacity = 0.95f, flow = 0.9f, hardness = 0.85f, spacing = 0.05f, minSize = 0.35f,
            smoothing = 0.12f, tilt = 0.6f, pressureOpacity = true, grain = GrainKind.PAPER, grainStrength = 0.5f),
        Brush("Graphite", "Pencil", size = 9f, opacity = 0.85f, flow = 0.6f, hardness = 0.6f, spacing = 0.05f, minSize = 0.4f,
            smoothing = 0.1f, tilt = 1f, pressureOpacity = true, grain = GrainKind.PAPER, grainStrength = 0.75f),
        Brush("Technical Pen", "Pen", size = 4f, hardness = 1f, spacing = 0.04f, pressureSize = false, smoothing = 0.5f),
        Brush("Ink Pen", "Pen", size = 10f, hardness = 1f, spacing = 0.04f, minSize = 0.15f, smoothing = 0.45f, streamline = 0.5f, taperStart = 0.1f, taperEnd = 0.15f),
        Brush("Calligraphy", "Pen", size = 22f, hardness = 1f, spacing = 0.03f, roundness = 0.22f, angle = 40f,
            minSize = 0.6f, smoothing = 0.4f, streamline = 0.4f),
        Brush("Soft Airbrush", "Airbrush", size = 90f, flow = 0.12f, hardness = 0f, spacing = 0.06f, pressureSize = false,
            pressureOpacity = true, smoothing = 0.25f),
        Brush("Hard Airbrush", "Airbrush", size = 60f, flow = 0.25f, hardness = 0.85f, spacing = 0.05f, pressureSize = false,
            pressureOpacity = true, smoothing = 0.25f),
        Brush("Marker", "Marker", size = 28f, opacity = 0.8f, hardness = 0.95f, spacing = 0.08f, roundness = 0.6f, angle = 30f,
            pressureSize = false, smoothing = 0.25f),
        Brush("Acrylic", "Paint", size = 30f, hardness = 0.9f, spacing = 0.08f, minSize = 0.5f, smoothing = 0.25f,
            grain = GrainKind.CANVAS, grainStrength = 0.25f, grainScale = 1.5f, mix = 0.08f),
        Brush("Oil Paint", "Paint", size = 40f, hardness = 0.75f, spacing = 0.06f, roundness = 0.8f, angleFollow = true,
            minSize = 0.6f, smoothing = 0.3f, streamline = 0.3f, grain = GrainKind.CANVAS, grainStrength = 0.35f, grainScale = 1.5f, mix = 0.35f),
        Brush("Watercolor", "Paint", size = 50f, opacity = 0.6f, flow = 0.25f, hardness = 0.3f, spacing = 0.06f, minSize = 0.6f,
            pressureOpacity = true, smoothing = 0.3f, grain = GrainKind.WATER, grainStrength = 0.5f, grainScale = 3f, mix = 0.1f),
        Brush("Gouache", "Paint", size = 34f, opacity = 0.95f, hardness = 0.85f, spacing = 0.07f, minSize = 0.5f, smoothing = 0.25f,
            grain = GrainKind.PAPER, grainStrength = 0.25f, mix = 0.05f),
        Brush("Charcoal", "Texture", size = 24f, opacity = 0.9f, flow = 0.7f, hardness = 0.5f, spacing = 0.06f, minSize = 0.4f,
            tilt = 0.8f, pressureOpacity = true, grain = GrainKind.CHARCOAL, grainStrength = 0.85f),
        Brush("Crayon", "Texture", size = 18f, flow = 0.85f, hardness = 0.7f, spacing = 0.06f, minSize = 0.5f, pressureOpacity = true,
            grain = GrainKind.CRAYON, grainStrength = 0.8f, grainScale = 1.2f),
        Brush("Texture Brush", "Texture", size = 60f, hardness = 0.6f, spacing = 0.12f, scatter = 0.15f, sizeJitter = 0.2f,
            pressureSize = false, grain = GrainKind.CANVAS, grainStrength = 0.9f, grainScale = 2f),
        Brush("Pixel Brush", "Pen", size = 8f, hardness = 1f, spacing = 0.35f, pressureSize = false, smoothing = 0f, pixel = true),
        Brush("Smudge", "Smudge", size = 40f, opacity = 0.7f, hardness = 0.4f, spacing = 0.05f, minSize = 0.5f, smoothing = 0.2f, smudge = true),
        Brush("Soft Smudge", "Smudge", size = 80f, opacity = 0.5f, hardness = 0f, spacing = 0.05f, pressureSize = false, smoothing = 0.3f, smudge = true)
    ).plus(extraPresets()).map { it.copy(builtIn = true) }

    /**
     * Original presets modelled on the kinds of brushes found in sketching / painting apps (pencil grades, pens, inks,
     * nibs, airbrushes, markers, paint, wet media, dry media, blenders). They are Topz Studio's own settings, not copies
     * of any other app's brush files; every value can be tuned in the brush editor.
     */
    private fun extraPresets(): List<Brush> = listOf(
        // pencils
        Brush("HB Pencil", "Pencil", size = 4f, opacity = 0.9f, flow = 0.85f, hardness = 0.9f, spacing = 0.05f, minSize = 0.4f, smoothing = 0.1f, tilt = 0.5f, pressureOpacity = true, grain = GrainKind.PAPER, grainStrength = 0.45f),
        Brush("2B Pencil", "Pencil", size = 6f, opacity = 0.9f, flow = 0.8f, hardness = 0.8f, spacing = 0.05f, minSize = 0.4f, smoothing = 0.1f, tilt = 0.7f, pressureOpacity = true, grain = GrainKind.PAPER, grainStrength = 0.55f),
        Brush("6B Soft Pencil", "Pencil", size = 12f, opacity = 0.8f, flow = 0.55f, hardness = 0.5f, spacing = 0.05f, minSize = 0.4f, smoothing = 0.1f, tilt = 1f, pressureOpacity = true, grain = GrainKind.PAPER, grainStrength = 0.7f),
        Brush("Mechanical Pencil", "Pencil", size = 2.5f, flow = 0.9f, hardness = 1f, spacing = 0.05f, pressureSize = false, pressureOpacity = true, smoothing = 0.15f, grain = GrainKind.PAPER, grainStrength = 0.25f),
        Brush("Colored Pencil", "Pencil", size = 7f, opacity = 0.85f, flow = 0.6f, hardness = 0.7f, spacing = 0.05f, minSize = 0.5f, tilt = 0.6f, pressureOpacity = true, grain = GrainKind.PAPER, grainStrength = 0.65f, grainScale = 1.2f),
        Brush("Sketch Pencil", "Pencil", size = 20f, opacity = 0.7f, flow = 0.5f, hardness = 0.55f, spacing = 0.05f, roundness = 0.45f, angle = -30f, minSize = 0.5f, tilt = 1f, pressureOpacity = true, grain = GrainKind.PAPER, grainStrength = 0.7f),
        // pens
        Brush("Fine Liner", "Pen", size = 2.5f, hardness = 1f, spacing = 0.04f, pressureSize = false, smoothing = 0.5f),
        Brush("Felt Tip Pen", "Pen", size = 8f, hardness = 0.92f, spacing = 0.05f, pressureSize = false, smoothing = 0.4f),
        Brush("Mapping Pen", "Pen", size = 3f, hardness = 1f, spacing = 0.04f, minSize = 0.5f, smoothing = 0.55f, streamline = 0.3f),
        Brush("Monoline", "Pen", size = 6f, hardness = 1f, spacing = 0.03f, pressureSize = false, smoothing = 0.6f),
        // inks
        Brush("G-Pen", "Ink", size = 12f, hardness = 1f, spacing = 0.04f, minSize = 0.1f, pressureCurve = 1.4f, smoothing = 0.45f, streamline = 0.5f, taperStart = 0.1f, taperEnd = 0.25f),
        Brush("Studio Pen", "Ink", size = 9f, hardness = 1f, spacing = 0.04f, minSize = 0.2f, smoothing = 0.4f, streamline = 0.4f, taperStart = 0.06f, taperEnd = 0.1f),
        Brush("Dip Pen", "Ink", size = 8f, hardness = 1f, spacing = 0.04f, minSize = 0.05f, pressureCurve = 1.8f, smoothing = 0.4f, streamline = 0.5f, taperStart = 0.05f, taperEnd = 0.12f),
        Brush("Brush Pen", "Ink", size = 20f, hardness = 0.95f, spacing = 0.04f, minSize = 0.08f, pressureCurve = 1.2f, smoothing = 0.5f, streamline = 0.6f, taperStart = 0.15f, taperEnd = 0.3f),
        Brush("Dry Ink", "Ink", size = 12f, hardness = 1f, spacing = 0.04f, minSize = 0.25f, smoothing = 0.35f, grain = GrainKind.CRAYON, grainStrength = 0.6f, grainScale = 0.8f),
        Brush("Ink Wash", "Ink", size = 40f, opacity = 0.6f, flow = 0.3f, hardness = 0.7f, spacing = 0.06f, minSize = 0.5f, pressureOpacity = true, smoothing = 0.3f, grain = GrainKind.WATER, grainStrength = 0.35f, grainScale = 2f, mix = 0.05f),
        // calligraphy
        Brush("Chisel Nib", "Calligraphy", size = 18f, hardness = 1f, spacing = 0.03f, roundness = 0.2f, angle = 45f, minSize = 0.6f, smoothing = 0.4f, streamline = 0.4f),
        Brush("Broad Nib", "Calligraphy", size = 26f, hardness = 1f, spacing = 0.03f, roundness = 0.12f, angle = 30f, minSize = 0.7f, smoothing = 0.4f, streamline = 0.4f),
        Brush("Italic Pen", "Calligraphy", size = 12f, hardness = 1f, spacing = 0.03f, roundness = 0.3f, angle = 20f, minSize = 0.7f, smoothing = 0.4f, streamline = 0.4f),
        Brush("Flat Lettering", "Calligraphy", size = 30f, hardness = 0.95f, spacing = 0.04f, roundness = 0.15f, angle = 0f, pressureSize = false, smoothing = 0.45f),
        // airbrushes
        Brush("Medium Airbrush", "Airbrush", size = 70f, flow = 0.2f, hardness = 0.35f, spacing = 0.06f, pressureSize = false, pressureOpacity = true, smoothing = 0.25f),
        Brush("Soft Round", "Airbrush", size = 50f, flow = 0.35f, hardness = 0.2f, spacing = 0.06f, pressureSize = false, smoothing = 0.25f),
        Brush("Soft Glow", "Airbrush", size = 140f, opacity = 0.6f, flow = 0.08f, hardness = 0f, spacing = 0.06f, pressureSize = false, pressureOpacity = true, smoothing = 0.3f),
        Brush("Spray Paint", "Airbrush", size = 90f, flow = 0.35f, hardness = 0.1f, spacing = 0.06f, pressureSize = false, smoothing = 0.25f, grain = GrainKind.CHARCOAL, grainStrength = 0.8f, grainScale = 0.5f),
        Brush("Splatter", "Airbrush", size = 10f, hardness = 1f, spacing = 0.9f, scatter = 2f, sizeJitter = 0.7f, pressureSize = false, smoothing = 0.1f),
        Brush("Stipple", "Airbrush", size = 24f, hardness = 1f, spacing = 1f, scatter = 0.8f, sizeJitter = 0.6f, opacityJitter = 0.4f, pressureSize = false, smoothing = 0.1f),
        // markers
        Brush("Bold Marker", "Marker", size = 34f, opacity = 0.85f, hardness = 0.95f, spacing = 0.08f, roundness = 0.9f, pressureSize = false, smoothing = 0.25f),
        Brush("Chisel Marker", "Marker", size = 26f, opacity = 0.85f, hardness = 0.95f, spacing = 0.06f, roundness = 0.35f, angle = 35f, pressureSize = false, smoothing = 0.25f),
        Brush("Highlighter", "Marker", size = 30f, opacity = 0.45f, hardness = 1f, spacing = 0.05f, roundness = 0.4f, pressureSize = false, smoothing = 0.3f),
        Brush("Alcohol Marker", "Marker", size = 22f, opacity = 0.75f, flow = 0.6f, hardness = 0.9f, spacing = 0.06f, pressureSize = false, smoothing = 0.25f, mix = 0.08f),
        // paint
        Brush("Flat Brush", "Paint", size = 36f, hardness = 0.85f, spacing = 0.06f, roundness = 0.3f, minSize = 0.6f, smoothing = 0.3f, grain = GrainKind.CANVAS, grainStrength = 0.2f, grainScale = 1.5f, mix = 0.15f),
        Brush("Round Brush", "Paint", size = 30f, hardness = 0.7f, spacing = 0.06f, minSize = 0.3f, smoothing = 0.3f, grain = GrainKind.CANVAS, grainStrength = 0.15f, grainScale = 1.5f, mix = 0.2f),
        Brush("Palette Knife", "Paint", size = 40f, hardness = 1f, spacing = 0.04f, roundness = 0.12f, angleFollow = true, pressureSize = false, smoothing = 0.3f, mix = 0.5f),
        Brush("Impasto", "Paint", size = 44f, hardness = 0.8f, spacing = 0.06f, roundness = 0.7f, angleFollow = true, minSize = 0.6f, smoothing = 0.3f, grain = GrainKind.CANVAS, grainStrength = 0.5f, grainScale = 1.8f, mix = 0.3f),
        Brush("Dry Brush", "Paint", size = 40f, flow = 0.8f, hardness = 0.7f, spacing = 0.04f, roundness = 0.5f, angleFollow = true, minSize = 0.6f, smoothing = 0.3f, grain = GrainKind.CRAYON, grainStrength = 0.85f),
        Brush("Bristle Brush", "Paint", size = 32f, hardness = 0.8f, spacing = 0.05f, roundness = 0.8f, angleFollow = true, minSize = 0.6f, smoothing = 0.3f, grain = GrainKind.CRAYON, grainStrength = 0.7f, grainScale = 0.6f, mix = 0.2f),
        // wet media
        Brush("Wet Wash", "Watercolor", size = 90f, opacity = 0.35f, flow = 0.2f, hardness = 0f, spacing = 0.06f, pressureSize = false, pressureOpacity = true, smoothing = 0.3f, grain = GrainKind.WATER, grainStrength = 0.4f, grainScale = 3f, mix = 0.1f),
        Brush("Dry Watercolor", "Watercolor", size = 40f, opacity = 0.5f, flow = 0.35f, hardness = 0.4f, spacing = 0.06f, minSize = 0.6f, pressureOpacity = true, smoothing = 0.3f, grain = GrainKind.PAPER, grainStrength = 0.7f, grainScale = 1.5f),
        Brush("Watercolor Pen", "Watercolor", size = 14f, opacity = 0.7f, flow = 0.5f, hardness = 0.8f, spacing = 0.05f, minSize = 0.5f, pressureOpacity = true, smoothing = 0.3f, grain = GrainKind.WATER, grainStrength = 0.3f, grainScale = 2f),
        // dry media
        Brush("Chalk", "Texture", size = 26f, opacity = 0.9f, flow = 0.8f, hardness = 0.6f, spacing = 0.06f, minSize = 0.5f, tilt = 0.6f, pressureOpacity = true, grain = GrainKind.CHARCOAL, grainStrength = 0.75f, grainScale = 0.9f),
        Brush("Soft Pastel", "Texture", size = 36f, flow = 0.6f, hardness = 0.4f, spacing = 0.06f, minSize = 0.5f, tilt = 0.8f, pressureOpacity = true, grain = GrainKind.PAPER, grainStrength = 0.75f, grainScale = 1.3f),
        Brush("Oil Pastel", "Texture", size = 22f, hardness = 0.7f, spacing = 0.06f, minSize = 0.5f, pressureOpacity = true, grain = GrainKind.CRAYON, grainStrength = 0.6f, mix = 0.15f),
        Brush("Soft Charcoal", "Texture", size = 40f, opacity = 0.8f, flow = 0.45f, hardness = 0.3f, spacing = 0.06f, minSize = 0.4f, tilt = 1f, pressureOpacity = true, grain = GrainKind.CHARCOAL, grainStrength = 0.7f),
        Brush("Canvas Texture", "Texture", size = 80f, opacity = 0.6f, hardness = 0.5f, spacing = 0.1f, pressureSize = false, grain = GrainKind.CANVAS, grainStrength = 1f, grainScale = 1.5f),
        Brush("Paper Grain", "Texture", size = 50f, flow = 0.5f, hardness = 0.5f, spacing = 0.08f, pressureSize = false, grain = GrainKind.PAPER, grainStrength = 0.9f, grainScale = 2f),
        // blenders
        Brush("Finger", "Smudge", size = 30f, opacity = 0.8f, hardness = 0.6f, spacing = 0.05f, minSize = 0.5f, smoothing = 0.2f, smudge = true),
        Brush("Blender", "Smudge", size = 70f, opacity = 0.6f, hardness = 0.15f, spacing = 0.05f, pressureSize = false, smoothing = 0.3f, smudge = true)
    )

    val user = ArrayList<Brush>()

    /** Groups the user created (may be empty). "Custom" always exists and is not listed here. */
    val groups = ArrayList<String>()

    /** Built-in category names, without "Custom". */
    val builtInCategories: List<String> get() = categories.filter { it != BrushGroups.DEFAULT }

    /** All user groups in display order: Custom first, then created groups, then groups only found on brushes. */
    fun userGroups(): List<String> = BrushGroups.ordered(groups + user.map { it.category })

    fun brushesIn(group: String): List<Brush> = user.filter { it.category.equals(group, true) }

    /** Create a group. Returns an error message, or null when it was created. */
    fun addGroup(name: String): String? {
        val err = BrushGroups.check(name, userGroups(), categories)
        if (err != null) return err
        groups.add(BrushGroups.clean(name))
        return null
    }

    fun renameGroup(old: String, name: String): String? {
        if (old.equals(BrushGroups.DEFAULT, true)) return "The Custom group cannot be renamed"
        val err = BrushGroups.check(name, userGroups(), categories, old)
        if (err != null) return err
        val n = BrushGroups.clean(name)
        val i = groups.indexOfFirst { it.equals(old, true) }
        if (i >= 0) groups[i] = n else groups.add(n)
        for (b in user) if (b.category.equals(old, true)) b.category = n
        return null
    }

    /** Delete a group. Its brushes move to Custom, or are deleted too when [deleteBrushes] is true. */
    fun deleteGroup(group: String, deleteBrushes: Boolean): Boolean {
        if (group.equals(BrushGroups.DEFAULT, true)) return false
        groups.removeAll { it.equals(group, true) }
        if (deleteBrushes) user.removeAll { it.category.equals(group, true) }
        else for (b in user) if (b.category.equals(group, true)) b.category = BrushGroups.DEFAULT
        return true
    }

    fun moveToGroup(b: Brush, group: String) {
        if (b.builtIn) return
        if (userGroups().none { it.equals(group, true) }) groups.add(BrushGroups.clean(group))
        b.category = userGroups().first { it.equals(group, true) }
    }

    /** Keep brushes of a loaded / imported list in valid groups and register their groups. */
    fun adoptGroups(list: List<Brush>): List<Brush> = list.map { b ->
        val g = BrushGroups.groupFor(b.category, categories)
        if (g != BrushGroups.DEFAULT && groups.none { it.equals(g, true) }) groups.add(g)
        b.copy(category = if (g.equals(BrushGroups.DEFAULT, true)) BrushGroups.DEFAULT else groups.first { it.equals(g, true) })
    }

    val presets: List<Brush> get() = builtIn + user

    fun uniqueName(base: String): String {
        val names = presets.map { it.name }.toSet()
        if (base !in names) return base
        var i = 2
        while ("$base $i" in names) i++
        return "$base $i"
    }

    fun addUser(b: Brush): Brush {
        val c = b.copy(name = uniqueName(b.name), builtIn = false, eraser = false)
        user.add(c)
        return c
    }

    fun duplicate(b: Brush): Brush {
        val cat = if (b.builtIn) "Custom" else b.category
        return addUser(b.copy(name = b.name + " copy", category = cat))
    }

    fun delete(b: Brush): Boolean = user.removeAll { it === b }

    // ---- JSON (library file and .topzbrush exchange files share the same format) ----

    private fun toJson(b: Brush): JSONObject = JSONObject()
        .put("name", b.name).put("category", b.category).put("size", b.size.toDouble()).put("opacity", b.opacity.toDouble())
        .put("flow", b.flow.toDouble()).put("hardness", b.hardness.toDouble()).put("spacing", b.spacing.toDouble())
        .put("roundness", b.roundness.toDouble()).put("angle", b.angle.toDouble()).put("angleFollow", b.angleFollow)
        .put("scatter", b.scatter.toDouble()).put("sizeJitter", b.sizeJitter.toDouble())
        .put("pressureSize", b.pressureSize).put("pressureOpacity", b.pressureOpacity).put("minSize", b.minSize.toDouble())
        .put("tilt", b.tilt.toDouble()).put("smoothing", b.smoothing.toDouble()).put("streamline", b.streamline.toDouble())
        .put("grain", b.grain.name).put("grainStrength", b.grainStrength.toDouble()).put("grainScale", b.grainScale.toDouble())
        .put("mix", b.mix.toDouble()).put("smudge", b.smudge).put("pixel", b.pixel)
        .put("grainAngle", b.grainAngle.toDouble()).put("grainRandom", b.grainRandom).put("pressureCurve", b.pressureCurve.toDouble())
        .put("taperStart", b.taperStart.toDouble()).put("taperEnd", b.taperEnd.toDouble()).put("angleJitter", b.angleJitter.toDouble()).put("opacityJitter", b.opacityJitter.toDouble())
        .also { o -> if (b.tipId != null) o.put("tipId", b.tipId); if (b.grainId != null) o.put("grainId", b.grainId) }

    private fun f(o: JSONObject, k: String, def: Float, lo: Float, hi: Float): Float =
        o.optDouble(k, def.toDouble()).toFloat().let { if (it.isNaN()) def else it }.coerceIn(lo, hi)

    private fun fromJson(o: JSONObject): Brush {
        val grain = try { GrainKind.valueOf(o.optString("grain", "NONE")) } catch (e: IllegalArgumentException) { GrainKind.NONE }
        return Brush(
            name = o.optString("name", "Brush").trim().ifEmpty { "Brush" }.take(40),
            category = o.optString("category", "Custom").trim().ifEmpty { "Custom" }.take(24),
            size = f(o, "size", 12f, 1f, 1000f), opacity = f(o, "opacity", 1f, 0.01f, 1f), flow = f(o, "flow", 1f, 0.01f, 1f),
            hardness = f(o, "hardness", 0.8f, 0f, 1f), spacing = f(o, "spacing", 0.1f, 0.01f, 3f),
            roundness = f(o, "roundness", 1f, 0.05f, 1f), angle = f(o, "angle", 0f, -360f, 360f),
            angleFollow = o.optBoolean("angleFollow", false), scatter = f(o, "scatter", 0f, 0f, 2f),
            sizeJitter = f(o, "sizeJitter", 0f, 0f, 1f), pressureSize = o.optBoolean("pressureSize", true),
            pressureOpacity = o.optBoolean("pressureOpacity", false), minSize = f(o, "minSize", 0.2f, 0f, 1f),
            tilt = f(o, "tilt", 0f, 0f, 1f), smoothing = f(o, "smoothing", 0.2f, 0f, 0.92f), streamline = f(o, "streamline", 0f, 0f, 0.9f),
            grain = grain, grainStrength = f(o, "grainStrength", 0.6f, 0f, 1f), grainScale = f(o, "grainScale", 1f, 0.25f, 8f),
            mix = f(o, "mix", 0f, 0f, 1f), smudge = o.optBoolean("smudge", false), pixel = o.optBoolean("pixel", false),
            grainAngle = f(o, "grainAngle", 0f, -360f, 360f), grainRandom = o.optBoolean("grainRandom", false),
            pressureCurve = f(o, "pressureCurve", 1f, 0.3f, 3f), taperStart = f(o, "taperStart", 0f, 0f, 1f), taperEnd = f(o, "taperEnd", 0f, 0f, 1f),
            angleJitter = f(o, "angleJitter", 0f, 0f, 1f), opacityJitter = f(o, "opacityJitter", 0f, 0f, 1f),
            tipId = o.optString("tipId", "").takeIf { TipStore.validId(it) },
            grainId = o.optString("grainId", "").takeIf { TipStore.validId(it) }
        ).let { b -> if (b.grain == GrainKind.CUSTOM && b.grainId == null) b.copy(grain = GrainKind.NONE) else b }
    }

    /** [embed] adds the tip / grain images (base64 PNG) so the file works on any device. */
    fun toJson(list: List<Brush>, embed: Boolean = true, groupNames: List<String>? = null): String {
        val arr = JSONArray()
        for (b in list) arr.put(toJson(b))
        val o = JSONObject().put("format", "topzbrushes").put("version", 1).put("brushes", arr)
        if (groupNames != null) { val ga = JSONArray(); for (g in groupNames) ga.put(g); o.put("groups", ga) }
        if (embed) {
            val ids = LinkedHashSet<String>()
            for (b in list) { b.tipId?.let { ids.add(it) }; if (b.grain == GrainKind.CUSTOM) b.grainId?.let { ids.add(it) } }
            val im = JSONObject()
            for (id in ids) TipStore.bytes(id)?.let { im.put(id, android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP)) }
            if (im.length() > 0) o.put("images", im)
        }
        return o.toString(if (embed) 0 else 2)
    }

    /** Parse a brush file. Throws IOException when it is not a valid brush file. */
    fun fromJson(text: String): List<Brush> {
        try {
            val j = JSONObject(text)
            if (j.optString("format") != "topzbrushes") throw IOException("Not a Topz Studio brush file")
            val arr = j.optJSONArray("brushes") ?: throw IOException("The file has no brushes")
            if (arr.length() > 500) throw IOException("Too many brushes in one file")
            val im = j.optJSONObject("images")
            if (im != null) {
                val keys = im.keys()
                var n = 0
                while (keys.hasNext() && n < 200) {
                    val id = keys.next(); n++
                    try { TipStore.putEmbedded(id, android.util.Base64.decode(im.getString(id), android.util.Base64.DEFAULT)) } catch (e: IllegalArgumentException) { }
                }
            }
            return (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        } catch (e: org.json.JSONException) {
            throw IOException("The brush file is damaged")
        }
    }

    fun saveUser(file: File) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(toJson(user, false, groups.toList()), Charsets.UTF_8)
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    fun loadUser(file: File) {
        user.clear(); groups.clear()
        if (!file.exists()) return
        try {
            val text = file.readText(Charsets.UTF_8)
            val loaded = fromJson(text)
            // groups created by the user (including empty ones)
            val ga = try { JSONObject(text).optJSONArray("groups") } catch (e: org.json.JSONException) { null }
            if (ga != null) for (i in 0 until minOf(ga.length(), 200)) {
                val g = BrushGroups.clean(ga.optString(i, ""))
                if (g.isNotEmpty() && BrushGroups.check(g, userGroups(), categories) == null) groups.add(g)
            }
            for (b in adoptGroups(loaded.map { it.copy(builtIn = false, smudge = it.smudge) })) user.add(b)
        } catch (e: IOException) {
            file.renameTo(File(file.parentFile, file.name + ".damaged"))
        }
    }
}
