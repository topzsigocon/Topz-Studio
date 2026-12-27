package com.topz.studio.vector

import android.content.ContentResolver
import android.graphics.Typeface
import android.net.Uri
import android.util.Base64
import java.io.File

/** Built-in font families plus .ttf / .otf files the user imports (copied into the app's private storage, fully offline). */
object Fonts {
    val BUILTIN = listOf("sans", "serif", "mono", "cursive", "casual")
    private var dir: File? = null
    private val cache = HashMap<String, Typeface>()

    fun init(filesDir: File) { dir = File(filesDir, "fonts").also { it.mkdirs() } }

    /** Names offered in the text dialog. */
    fun all(): List<String> = BUILTIN + (dir?.listFiles()?.map { it.name }?.sorted() ?: emptyList())

    private fun base(name: String): Typeface = cache.getOrPut(name) {
        when (name) {
            "", "sans" -> Typeface.SANS_SERIF
            "serif" -> Typeface.SERIF
            "mono" -> Typeface.MONOSPACE
            "cursive" -> Typeface.create("cursive", Typeface.NORMAL)
            "casual" -> Typeface.create("casual", Typeface.NORMAL)
            else -> try { val f = File(dir, name); if (f.exists()) Typeface.createFromFile(f) else Typeface.SANS_SERIF } catch (e: Exception) { Typeface.SANS_SERIF }
        }
    }

    fun typeface(name: String, bold: Boolean, italic: Boolean): Typeface {
        val style = when { bold && italic -> Typeface.BOLD_ITALIC; bold -> Typeface.BOLD; italic -> Typeface.ITALIC; else -> Typeface.NORMAL }
        return Typeface.create(base(name), style)
    }

    fun isCustom(name: String) = name.isNotEmpty() && name !in BUILTIN

    fun cssFamily(name: String): String = when (name) {
        "", "sans" -> "sans-serif"; "serif" -> "serif"; "mono" -> "monospace"; "cursive" -> "cursive"; "casual" -> "fantasy"
        else -> "'" + name.substringBeforeLast('.').replace("'", "") + "', sans-serif"
    }

    fun fontData(name: String): String? { val f = File(dir, name); return if (f.exists()) Base64.encodeToString(f.readBytes(), Base64.NO_WRAP) else null }
    fun mime(name: String) = if (name.endsWith(".otf", true)) "font/otf" else "font/ttf"

    /** Result of an import: stored names, and how many files were not usable. */
    class ImportResult(val added: List<String>, val skipped: Int)

    /** Write one font to private storage; the name is returned when the file is a real, loadable font. */
    private fun store(src: java.io.InputStream, name: String): String? {
        val d = dir ?: return null
        val f = File(d, name)
        return try {
            var total = 0L
            f.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = src.read(buf); if (n < 0) break
                    total += n
                    if (total > FontPack.MAX_FONT_BYTES) throw IllegalStateException("too large")
                    out.write(buf, 0, n)
                }
            }
            if (total < 100) throw IllegalStateException("empty")
            val head = ByteArray(4); f.inputStream().use { it.read(head) }
            if (!FontPack.looksLikeFont(head)) throw IllegalStateException("not a font")
            Typeface.createFromFile(f); cache.remove(name); name
        } catch (e: Exception) { f.delete(); null }
    }

    /** Import a single .ttf / .otf file, or every font inside a .zip font pack. Blocking: call it off the UI thread. */
    fun importAny(cr: ContentResolver, uri: Uri, displayName: String?): ImportResult {
        val added = ArrayList<String>(); var skipped = 0
        try {
            val raw = cr.openInputStream(uri) ?: return ImportResult(added, 1)
            raw.use {
                val inp = java.io.BufferedInputStream(it)
                inp.mark(8)
                val head = ByteArray(4); val n = inp.read(head).coerceAtLeast(0)
                inp.reset()
                if (FontPack.isZip(displayName, head.copyOf(n))) {
                    val z = java.util.zip.ZipInputStream(inp)
                    var entries = 0
                    while (true) {
                        val e = z.nextEntry ?: break
                        if (++entries > FontPack.MAX_ENTRIES) { skipped++; break }
                        val name = FontPack.fontName(e.name) ?: continue
                        val ok = store(z, name)
                        if (ok != null) { if (ok !in added) added.add(ok) } else skipped++
                    }
                } else {
                    val shown = displayName ?: "font.ttf"
                    val name = FontPack.fontName(shown) ?: FontPack.fontName("$shown.ttf") ?: "font.ttf"
                    val ok = store(inp, name)
                    if (ok != null) added.add(ok) else skipped++
                }
            }
        } catch (e: Exception) { skipped++ }
        return ImportResult(added, skipped)
    }

    /** Remove an imported font. Text that used it falls back to the default font. */
    fun delete(name: String): Boolean {
        if (!isCustom(name)) return false
        cache.remove(name)
        return File(dir, name).delete()
    }
}
