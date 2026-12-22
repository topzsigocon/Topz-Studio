package com.topz.studio.i18n

/**
 * Runtime translation of the app's English interface text. English is the source language: the code keeps its
 * English strings and [tr] looks them up in a dictionary for the chosen language. Strings without an entry stay
 * English, so a missing translation never breaks the UI. Pure Kotlin (no Android classes).
 */
object I18n {
    enum class Lang(val key: String, val label: String, val asset: String?) {
        EN("en", "English", null), FIL("fil", "Filipino", "lang/fil.tsv");
        companion object { fun fromKey(k: String?): Lang = values().firstOrNull { it.key == k } ?: EN }
    }

    @Volatile var lang: Lang = Lang.EN; private set
    @Volatile private var dict: Map<String, String> = emptyMap()
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Dictionary text: one "English<TAB>Translation" per line; blank lines and lines starting with # are ignored. */
    fun parse(tsv: String): Map<String, String> {
        val m = HashMap<String, String>()
        for (raw in tsv.lineSequence()) {
            val line = raw.trimEnd('\r')
            if (line.isBlank() || line.startsWith("#")) continue
            val i = line.indexOf('\t'); if (i <= 0) continue
            val k = line.substring(0, i); val v = line.substring(i + 1).trim()
            if (v.isNotEmpty()) m[k] = v
        }
        return m
    }

    fun use(l: Lang, tsv: String?) {
        lang = l; cache.clear()
        dict = if (l == Lang.EN || tsv == null) emptyMap() else parse(tsv)
        if (dict.isEmpty()) lang = Lang.EN
    }

    fun tr(s: String): String {
        if (lang == Lang.EN || s.isEmpty() || dict.isEmpty()) return s
        cache[s]?.let { return it }
        val r = lookup(s); if (cache.size < 5000) cache[s] = r
        return r
    }

    private fun lookup(s: String): String {
        dict[s]?.let { return it }
        // leading symbols / spaces ("✓  Done", "＋ Add"): translate the rest
        var lead = 0
        while (lead < s.length && !s[lead].isLetter()) lead++
        if (lead in 1 until s.length) { val t = lookup(s.substring(lead)); if (t != s.substring(lead)) return s.substring(0, lead) + t }
        // trailing "…" or ":" kept outside
        for (suf in listOf("…", ":", ": ")) if (s.endsWith(suf) && s.length > suf.length) {
            val base = s.dropLast(suf.length); val t = lookup(base); if (t != base) return t + suf
        }
        // "Label: value" — translate the label only, never the value (it may be a user's own name)
        val c = s.indexOf(": ")
        if (c > 0) { val label = s.substring(0, c); val t = dict[label]; if (t != null) return t + s.substring(c) }
        return s
    }
}
