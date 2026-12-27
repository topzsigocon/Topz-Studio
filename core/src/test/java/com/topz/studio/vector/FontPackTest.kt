package com.topz.studio.vector

import org.junit.Assert.assertTrue
import org.junit.Test

class FontPackTest {
    @Test fun namesAreSafe() {
        assertTrue("folder entry", FontPack.fontName("Fonts/Bold/") == null)
        assertTrue("nested", FontPack.fontName("Fonts/Bold/Roboto-Bold.ttf") == "Roboto-Bold.ttf")
        assertTrue("traversal", FontPack.fontName("../../evil.ttf") == "evil.ttf")
        assertTrue("windows path", FontPack.fontName("C:\\x\\y.otf") == "y.otf")
        assertTrue("macos fork", FontPack.fontName("__MACOSX/Fonts/._a.ttf") == null)
        assertTrue("hidden", FontPack.fontName("Fonts/.hidden.ttf") == null)
        assertTrue("other type", FontPack.fontName("Fonts/readme.txt") == null && FontPack.fontName("license") == null)
        assertTrue("only extension", FontPack.fontName(".ttf") == null && FontPack.fontName("dir/.otf") == null)
        assertTrue("spaces and brackets", FontPack.fontName("my font (1).otf") == "my_font__1_.otf")
        assertTrue("upper case extension kept", FontPack.fontName("A.TTF") == "A.TTF")
        assertTrue("long names are cut, extension kept", FontPack.fontName("x".repeat(300) + ".ttf")!!.length == 104)
        assertTrue("underscore name", FontPack.fontName("a/_.ttf") == "_.ttf")
    }

    @Test fun zipDetection() {
        val pk = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4)
        assertTrue("by signature", FontPack.isZip("pack", pk))
        assertTrue("by name", FontPack.isZip("Fonts.ZIP", ByteArray(0)))
        assertTrue("a font is not a zip", !FontPack.isZip("a.ttf", byteArrayOf(0, 1, 0, 0)))
        assertTrue("short header", !FontPack.isZip(null, byteArrayOf('P'.code.toByte())))
    }

    @Test fun fontHeaders() {
        assertTrue("truetype", FontPack.looksLikeFont(byteArrayOf(0, 1, 0, 0, 9)))
        assertTrue("opentype", FontPack.looksLikeFont("OTTO....".toByteArray()))
        assertTrue("apple truetype", FontPack.looksLikeFont("true....".toByteArray()))
        assertTrue("html", !FontPack.looksLikeFont("<htm".toByteArray()))
        assertTrue("zip", !FontPack.looksLikeFont(byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4)))
        assertTrue("short", !FontPack.looksLikeFont(byteArrayOf(0, 1)))
    }

    @Test fun displayAndSample() {
        assertTrue("display", FontPack.display("Roboto-Bold.ttf") == "Roboto-Bold" && FontPack.display("serif") == "serif" && FontPack.display("A.OTF") == "A")
        assertTrue("empty sample", FontPack.sample("") == "The quick brown fox 123" && FontPack.sample("\n  \n") == "The quick brown fox 123")
        assertTrue("first line", FontPack.sample("\n Hello world \nsecond") == "Hello world")
        assertTrue("cut", FontPack.sample("y".repeat(80)).length == 40)
    }
}
