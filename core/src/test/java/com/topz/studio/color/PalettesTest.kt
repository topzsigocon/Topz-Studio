package com.topz.studio.color

import org.junit.Assert.assertTrue
import org.junit.Test

class PalettesTest {
    private fun pal() = ColorPalette("Warm", listOf(
        Swatch("Sun", ColorMath.rgb(255, 200, 0)), Swatch("", ColorMath.rgb(20, 20, 20)),
        Swatch("Sky", ColorMath.rgb(40, 120, 255)), Swatch("Rose", ColorMath.rgb(255, 60, 100)), Swatch("", ColorMath.rgb(240, 240, 240))))

    @Test fun storeRoundTripWithOddNames() {
        val a = ColorPalette("Sunny / warm\t\"1\" ñ", listOf(Swatch("A b;c\n", ColorMath.rgb(1, 2, 3)), Swatch("", ColorMath.rgb(255, 255, 255))))
        val back = PaletteStore.decode(PaletteStore.encode(listOf(a, ColorPalette("Empty"), pal())))
        assertTrue("three", back.size == 3)
        assertTrue("same", back[0] == a && back[1] == ColorPalette("Empty") && back[2] == pal())
        assertTrue("garbage ignored", PaletteStore.decode("S\t#FF0000\tx\nP\tok\nS\tnope\tx\nS\t#00FF00\tg\nXX\n").single().swatches.size == 1)
        assertTrue("empty text", PaletteStore.decode("").isEmpty())
    }

    @Test fun gplRoundTripAndForeignFile() {
        val p = pal(); val text = PaletteIO.toGpl(p)
        assertTrue("header", text.startsWith("GIMP Palette\nName: Warm"))
        val back = PaletteIO.parseGpl(text)!!
        assertTrue("name", back.name == "Warm")
        assertTrue("colours kept", back.swatches.map { it.color } == p.swatches.map { it.color })
        assertTrue("names kept, hex-named become empty", back.swatches.map { it.name } == listOf("Sun", "", "Sky", "Rose", ""))
        val foreign = "GIMP Palette\nName: Test\nColumns: 4\n# a comment\n255   0   0 Red\n  0 255   0\tGreen Light\n300 0 0 Bad\nnot a colour\n0 0 255\n"
        val f = PaletteIO.parseGpl(foreign)!!
        assertTrue("three good", f.swatches.size == 3 && f.name == "Test")
        assertTrue("name with spaces", f.swatches[1].name == "Green Light")
        assertTrue("not gpl", PaletteIO.parseGpl("hello") == null)
        assertTrue("no colours", PaletteIO.parseGpl("GIMP Palette\nName: x\n#\n") == null)
    }

    @Test fun hexListAndParseAny() {
        val h = PaletteIO.parseHexList("#FF0000, 00ff00\n#00F ; nonsense  #ff0000 12345", "List")!!
        assertTrue("three distinct", h.swatches.size == 3 && h.name == "List")
        assertTrue("colours", h.swatches.map { it.color } == listOf(ColorMath.rgb(255, 0, 0), ColorMath.rgb(0, 255, 0), ColorMath.rgb(0, 0, 255)))
        assertTrue("none", PaletteIO.parseHexList("hello world") == null)
        assertTrue("any gpl", PaletteIO.parseAny("x.gpl", PaletteIO.toGpl(pal())).single().name == "Warm")
        assertTrue("any topz", PaletteIO.parseAny("x.topzpal", PaletteStore.encode(listOf(pal(), pal().copy(name = "B")))).size == 2)
        assertTrue("any hex uses file name", PaletteIO.parseAny("Brand.txt", "#112233 #445566").single().name == "Brand")
        assertTrue("any junk", PaletteIO.parseAny("a.txt", "xyz").isEmpty())
        assertTrue("bom", PaletteIO.parseAny("a.gpl", "\uFEFF" + PaletteIO.toGpl(pal())).size == 1)
    }

    @Test fun editing() {
        var p = pal()
        p = PaletteOps.add(p, ColorMath.rgb(1, 1, 1, 77), "New"); assertTrue("add opaque", p.swatches.last().color == ColorMath.rgb(1, 1, 1) && p.swatches.size == 6)
        p = PaletteOps.remove(p, 0); assertTrue("remove", p.swatches.size == 5 && p.swatches[0].name == "")
        assertTrue("remove out of range", PaletteOps.remove(p, 99) == p)
        p = PaletteOps.replace(p, 0, Swatch("Dark", ColorMath.rgb(5, 5, 5))); assertTrue("replace", p.swatches[0].name == "Dark")
        p = PaletteOps.duplicate(p, 0); assertTrue("duplicate next to it", p.swatches[0] == p.swatches[1] && p.swatches.size == 6)
        val moved = PaletteOps.move(p, 0, 3); assertTrue("move", moved.swatches[3] == p.swatches[0] && moved.swatches.size == p.swatches.size)
        assertTrue("move bad", PaletteOps.move(p, 0, 50) == p && PaletteOps.move(p, 2, 2) == p)
        assertTrue("addAll", PaletteOps.addAll(ColorPalette("x"), listOf(1, 2)).swatches.size == 2)
    }

    @Test fun sortingAndSearch() {
        val byName = PaletteOps.sort(pal(), SortBy.NAME).swatches.map { it.label }
        assertTrue("name", byName == byName.sortedBy { it.lowercase() })
        val light = PaletteOps.sort(pal(), SortBy.LIGHTNESS).swatches.map { ColorMath.toHsl(it.color)[2] }
        assertTrue("lightness", light == light.sorted())
        val hue = PaletteOps.sort(pal(), SortBy.HUE).swatches
        assertTrue("greys first", ColorMath.toHsv(hue[0].color)[1] < 0.08f && ColorMath.toHsv(hue[1].color)[1] < 0.08f)
        assertTrue("sort keeps all", PaletteOps.sort(pal(), SortBy.SATURATION).swatches.toSet() == pal().swatches.toSet())
        assertTrue("search name", PaletteOps.search(pal(), "sk") == listOf(2))
        assertTrue("search hex", PaletteOps.search(pal(), "#141414") == listOf(1))
        assertTrue("search all", PaletteOps.search(pal(), "  ").size == 5)
        assertTrue("search none", PaletteOps.search(pal(), "zzz").isEmpty())
    }

    @Test fun namesAndPresets() {
        val l = listOf(ColorPalette("A"), ColorPalette("A 2"))
        assertTrue("clash", PaletteOps.uniqueName(l, "A") == "A 3" && PaletteOps.uniqueName(l, "B") == "B" && PaletteOps.uniqueName(emptyList(), " ") == "Palette")
        assertTrue("presets", PalettePresets.all.size >= 6 && PalettePresets.all.all { it.swatches.size >= 7 })
        assertTrue("preset names unique", PalettePresets.all.map { it.name }.toSet().size == PalettePresets.all.size)
        assertTrue("preset survives saving", PaletteStore.decode(PaletteStore.encode(PalettePresets.all)) == PalettePresets.all)
    }
}
