package com.topz.studio.vector

/** Pure rules for importing fonts, alone or from a .zip font pack (no Android classes, unit tested on a JVM). */
object FontPack {
    const val MAX_ENTRIES = 3000
    const val MAX_FONT_BYTES = 60L * 1024 * 1024

    /**
     * The name a font file is stored under, or null when the entry is not a usable font file: folders, `__MACOSX`
     * resource forks, hidden files and every other file type. Only the last path part is kept, so a crafted
     * entry such as `../../x.ttf` can never leave the fonts folder.
     */
    fun fontName(entry: String): String? {
        val path = entry.replace('\\', '/')
        if (path.endsWith("/")) return null
        val parts = path.split('/')
        if (parts.any { it == "__MACOSX" }) return null
        val base = parts.last()
        if (base.startsWith(".")) return null
        val dot = base.lastIndexOf('.')
        if (dot <= 0) return null
        val ext = base.substring(dot).lowercase()
        if (ext != ".ttf" && ext != ".otf") return null
        val stem = base.substring(0, dot).replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.').take(100)
        return if (stem.isEmpty()) null else stem + base.substring(dot)
    }

    /** True for a zip file: by name, or by the `PK\u0003\u0004` signature. */
    fun isZip(name: String?, head: ByteArray): Boolean =
        name?.endsWith(".zip", true) == true || (head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte() && head[3] == 4.toByte())

    /** True when the first four bytes are those of a TrueType / OpenType font (collections are not used). */
    fun looksLikeFont(head: ByteArray): Boolean {
        if (head.size < 4) return false
        val tag = String(head, 0, 4, Charsets.ISO_8859_1)
        return tag == "OTTO" || tag == "true" || (head[0] == 0.toByte() && head[1] == 1.toByte() && head[2] == 0.toByte() && head[3] == 0.toByte())
    }

    /** What the picker shows for a stored name: builtin names as they are, files without the extension. */
    fun display(name: String): String = if (name.endsWith(".ttf", true) || name.endsWith(".otf", true)) name.substring(0, name.length - 4) else name

    /** First non-empty line of [text] (at most 40 characters), or the sample sentence. */
    fun sample(text: String): String = text.lines().firstOrNull { it.isNotBlank() }?.trim()?.take(40) ?: "The quick brown fox 123"
}
