package com.topz.studio.color

import java.net.URLDecoder
import java.net.URLEncoder

/** One colour of a palette. [color] is opaque 0xFFRRGGBB; [name] may be empty (the HEX is shown then). */
data class Swatch(val name: String, val color: Int) {
    val label: String get() = name.ifEmpty { ColorMath.toHex(color) }
}

/** A named list of swatches. Immutable: every change makes a new palette, which keeps undo and saving simple. */
data class ColorPalette(val name: String, val swatches: List<Swatch> = emptyList())

enum class SortBy(val label: String) { NAME("Name"), HUE("Hue"), LIGHTNESS("Lightness"), SATURATION("Saturation") }

object PaletteOps {
    private fun opaque(c: Int) = ColorMath.rgb(ColorMath.r(c), ColorMath.g(c), ColorMath.b(c))

    fun add(p: ColorPalette, color: Int, name: String = ""): ColorPalette = p.copy(swatches = p.swatches + Swatch(name, opaque(color)))
    fun addAll(p: ColorPalette, colors: List<Int>): ColorPalette = p.copy(swatches = p.swatches + colors.map { Swatch("", opaque(it)) })
    fun remove(p: ColorPalette, i: Int): ColorPalette = if (i in p.swatches.indices) p.copy(swatches = p.swatches.filterIndexed { k, _ -> k != i }) else p
    fun replace(p: ColorPalette, i: Int, s: Swatch): ColorPalette =
        if (i in p.swatches.indices) p.copy(swatches = p.swatches.mapIndexed { k, x -> if (k == i) Swatch(s.name, opaque(s.color)) else x }) else p
    fun duplicate(p: ColorPalette, i: Int): ColorPalette =
        if (i in p.swatches.indices) p.copy(swatches = p.swatches.toMutableList().also { it.add(i + 1, p.swatches[i]) }) else p

    /** Move swatch [from] so that it ends up at position [to]. */
    fun move(p: ColorPalette, from: Int, to: Int): ColorPalette {
        if (from !in p.swatches.indices || to !in p.swatches.indices || from == to) return p
        val l = p.swatches.toMutableList(); val s = l.removeAt(from); l.add(to, s); return p.copy(swatches = l)
    }

    fun sort(p: ColorPalette, by: SortBy): ColorPalette = p.copy(swatches = when (by) {
        SortBy.NAME -> p.swatches.sortedBy { it.label.lowercase() }
        SortBy.HUE -> p.swatches.sortedWith(compareBy({ hueKey(it.color) }, { -ColorMath.toHsl(it.color)[2] }))
        SortBy.LIGHTNESS -> p.swatches.sortedBy { ColorMath.toHsl(it.color)[2] }
        SortBy.SATURATION -> p.swatches.sortedByDescending { ColorMath.toHsv(it.color)[1] }
    })

    /** Greys (no hue) come first, then the colours around the wheel. */
    private fun hueKey(c: Int): Float { val h = ColorMath.toHsv(c); return if (h[1] < 0.08f) -1f else h[0] }

    /** Positions of the swatches whose name or HEX contains [q] (case ignored); everything when [q] is empty. */
    fun search(p: ColorPalette, q: String): List<Int> {
        val t = q.trim().removePrefix("#").lowercase()
        if (t.isEmpty()) return p.swatches.indices.toList()
        return p.swatches.indices.filter { val s = p.swatches[it]; s.name.lowercase().contains(t) || ColorMath.toHex(s.color).removePrefix("#").lowercase().contains(t) }
    }

    fun uniqueName(list: List<ColorPalette>, wanted: String): String {
        val base = wanted.trim().ifEmpty { "Palette" }
        if (list.none { it.name == base }) return base
        var n = 2
        while (list.any { it.name == "$base $n" }) n++
        return "$base $n"
    }
}

/** Saves all palettes of a project as text: `P<TAB>name` starts a palette, `S<TAB>#RRGGBB<TAB>name` adds a swatch to it. */
object PaletteStore {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = try { URLDecoder.decode(s, "UTF-8") } catch (e: Exception) { s }

    fun encode(list: List<ColorPalette>): String = buildString {
        for (p in list) {
            append("P\t").append(enc(p.name)).append('\n')
            for (s in p.swatches) append("S\t").append(ColorMath.toHex(s.color)).append('\t').append(enc(s.name)).append('\n')
        }
    }

    fun decode(text: String): List<ColorPalette> {
        val out = ArrayList<ColorPalette>(); var name: String? = null; var cur = ArrayList<Swatch>()
        fun close() { name?.let { out.add(ColorPalette(it, cur)) }; cur = ArrayList() }
        for (line in text.split('\n')) {
            val f = line.trimEnd('\r').split('\t')
            if (f.isEmpty()) continue
            when (f[0]) {
                "P" -> { close(); name = dec(f.getOrElse(1) { "" }).ifBlank { "Palette" } }
                "S" -> if (name != null) { val c = ColorMath.parseHex(f.getOrElse(1) { "" }); if (c != null) cur.add(Swatch(dec(f.getOrElse(2) { "" }), ColorMath.rgb(ColorMath.r(c), ColorMath.g(c), ColorMath.b(c)))) }
            }
        }
        close()
        return out
    }
}

/** Palette files from other programs: GIMP `.gpl` and plain lists of HEX colours. */
object PaletteIO {
    /** [space] other than sRGB writes every value converted to that space and says so in a comment line (GIMP ignores "#" lines). */
    fun toGpl(p: ColorPalette, space: Space = Space.SRGB): String = buildString {
        append("GIMP Palette\nName: ").append(p.name.replace('\n', ' ')).append("\nColumns: 8\n#\n")
        if (space != Space.SRGB) append("# Colour space: ").append(space.label).append(" (values converted from sRGB)\n")
        for (s in p.swatches) {
            val v = if (space == Space.SRGB) intArrayOf(ColorMath.r(s.color), ColorMath.g(s.color), ColorMath.b(s.color)) else ColorSpaces.bytes(ColorSpaces.fromSrgb(s.color, space))
            append("%3d %3d %3d".format(v[0], v[1], v[2])).append('\t')
            append(s.label.replace('\n', ' ')).append('\n')
        }
    }

    fun parseGpl(text: String, fallbackName: String = "Imported"): ColorPalette? {
        val lines = text.split('\n').map { it.trimEnd('\r') }
        if (lines.firstOrNull()?.trim()?.startsWith("GIMP Palette") != true) return null
        var name = fallbackName; val sw = ArrayList<Swatch>()
        for (raw in lines.drop(1)) {
            val l = raw.trim()
            if (l.isEmpty() || l.startsWith("#")) continue
            if (l.startsWith("Name:")) { name = l.removePrefix("Name:").trim().ifEmpty { fallbackName }; continue }
            if (l.startsWith("Columns:")) continue
            val parts = l.split(Regex("\\s+"), 4)
            if (parts.size < 3) continue
            val r = parts[0].toIntOrNull(); val g = parts[1].toIntOrNull(); val b = parts[2].toIntOrNull()
            if (r == null || g == null || b == null || r !in 0..255 || g !in 0..255 || b !in 0..255) continue
            val nm = parts.getOrElse(3) { "" }.trim()
            val c = ColorMath.rgb(r, g, b)
            sw.add(Swatch(if (nm.equals(ColorMath.toHex(c), true)) "" else nm, c))
        }
        return if (sw.isEmpty()) null else ColorPalette(name, sw)
    }

    /** Any text that holds HEX colours separated by spaces, commas or lines ("#FF8800 Orange" style names are ignored). */
    fun parseHexList(text: String, name: String = "Imported"): ColorPalette? {
        val sw = ArrayList<Swatch>()
        for (tok in text.split(Regex("[\\s,;]+"))) {
            if (tok.isEmpty()) continue
            val t = tok.removePrefix("#")
            if (t.length != 6 && t.length != 3 && t.length != 8) continue
            val c = ColorMath.parseHex(tok) ?: continue
            sw.add(Swatch("", ColorMath.rgb(ColorMath.r(c), ColorMath.g(c), ColorMath.b(c))))
        }
        return if (sw.isEmpty()) null else ColorPalette(name, sw.distinctBy { it.color })
    }

    /** Works out what a file holds: GIMP palette, Topz palette file or a HEX list. */
    fun parseAny(fileName: String, text: String): List<ColorPalette> {
        val base = fileName.substringBeforeLast('.', fileName).ifBlank { "Imported" }
        val t = text.trimStart('\uFEFF')
        parseGpl(t, base)?.let { return listOf(it) }
        if (t.startsWith("P\t")) PaletteStore.decode(t).let { if (it.isNotEmpty()) return it }
        return parseHexList(t, base)?.let { listOf(it) } ?: emptyList()
    }
}

/** A few ready palettes to start from. */
object PalettePresets {
    private fun p(name: String, vararg hex: String) = ColorPalette(name, hex.map { Swatch("", ColorMath.parseHex(it)!!) })
    val all: List<ColorPalette> = listOf(
        p("Topz gold and navy", "#071629", "#0B192C", "#171B24", "#343A46", "#D4AF37", "#E5B94C", "#F5F5F5", "#080A0F"),
        p("Skin tones", "#FFE0D0", "#F5CBA7", "#E0AC82", "#C68642", "#A0693E", "#8D5524", "#6B4226", "#4A2C17"),
        p("Pastel", "#FFD1DC", "#FFDFBA", "#FFFFBA", "#BAFFC9", "#BAE1FF", "#D5BAFF", "#F3C6E8", "#C9E4DE"),
        p("Earth", "#3B2F2F", "#6B4F3A", "#8C6A4A", "#B08968", "#CBB594", "#7A8450", "#4F5D3A", "#A3623A"),
        p("Neon", "#FF073A", "#FF6EC7", "#FFFF33", "#39FF14", "#0FF0FC", "#1F51FF", "#BC13FE", "#FF8C00"),
        p("Greys", "#000000", "#202020", "#404040", "#606060", "#808080", "#A0A0A0", "#C0C0C0", "#E0E0E0", "#FFFFFF"),
        p("Rainbow", "#E53935", "#FB8C00", "#FDD835", "#43A047", "#1E88E5", "#3949AB", "#8E24AA"),
        p("Material", "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5", "#2196F3", "#03A9F4", "#00BCD4", "#009688", "#4CAF50", "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107", "#FF9800", "#FF5722", "#795548", "#9E9E9E", "#607D8B"),
        p("Flat UI", "#1ABC9C", "#2ECC71", "#3498DB", "#9B59B6", "#34495E", "#16A085", "#27AE60", "#2980B9", "#8E44AD", "#2C3E50", "#F1C40F", "#E67E22", "#E74C3C", "#ECF0F1", "#95A5A6", "#F39C12", "#D35400", "#C0392B", "#BDC3C7", "#7F8C8D"),
        p("Vintage", "#264653", "#2A9D8F", "#E9C46A", "#F4A261", "#E76F51", "#8D6E63", "#D7C4A3", "#5C4B51"),
        p("Retro 70s", "#7F4F24", "#B5651D", "#DDA15E", "#BC6C25", "#FEFAE0", "#606C38", "#283618", "#9C6644"),
        p("Sunset", "#2B1055", "#5B2A86", "#9B3F8E", "#D6477F", "#FF6B6B", "#FF8E53", "#FFB347", "#FFD98E"),
        p("Ocean", "#03045E", "#023E8A", "#0077B6", "#0096C7", "#00B4D8", "#48CAE4", "#90E0EF", "#CAF0F8"),
        p("Forest", "#0B2B1A", "#1B4332", "#2D6A4F", "#40916C", "#52B788", "#74C69D", "#95D5B2", "#D8F3DC"),
        p("Autumn", "#5E1B0B", "#9A3412", "#C2410C", "#EA580C", "#F59E0B", "#FBBF24", "#A16207", "#713F12"),
        p("Watercolour", "#A8DADC", "#F1FAEE", "#E5989B", "#B5838D", "#FFCDB2", "#CDB4DB", "#BDE0FE", "#FFAFCC"),
        p("Cyberpunk", "#0D0221", "#261447", "#540D6E", "#F706CF", "#FF2A6D", "#05D9E8", "#01FFC3", "#FFD319"),
        p("Candy", "#FF6F91", "#FF9671", "#FFC75F", "#F9F871", "#A0E7E5", "#B4F8C8", "#FBE7C6", "#C34A9B"),
        p("Coffee", "#2C1810", "#4B2E1E", "#6F4E37", "#8B5E3C", "#A9835A", "#C8A77E", "#E3CFAA", "#F5EBDA"),
        p("Cool greys", "#0F172A", "#1E293B", "#334155", "#475569", "#64748B", "#94A3B8", "#CBD5E1", "#F1F5F9"),
        p("Warm greys", "#1C1917", "#292524", "#44403C", "#57534E", "#78716C", "#A8A29E", "#D6D3D1", "#F5F5F4")
    )
}
