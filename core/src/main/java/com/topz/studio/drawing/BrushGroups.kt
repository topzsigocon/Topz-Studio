package com.topz.studio.drawing

/** Naming rules for custom brush groups (pure logic, no Android classes). */
object BrushGroups {
    const val DEFAULT = "Custom"
    const val MAX_NAME = 24

    /** Trim, collapse spaces, drop control characters and limit the length. */
    fun clean(name: String): String =
        name.filter { it.code >= 32 && it.code != 127 }.trim().replace(Regex("\\s+"), " ").take(MAX_NAME).trim()

    /**
     * Returns why [name] cannot be used as a group name, or null when it is fine. [existing] are the current user
     * groups; [builtin] are the built-in category names (they are reserved). [renaming] is the group being renamed
     * (its own name is allowed, also with another capitalisation).
     */
    fun check(name: String, existing: Collection<String>, builtin: Collection<String>, renaming: String? = null): String? {
        val n = clean(name)
        if (n.isEmpty()) return "Give the group a name"
        if (builtin.any { it.equals(n, true) && !it.equals(DEFAULT, true) }) return "\"$n\" is the name of a built-in category"
        if (existing.any { it.equals(n, true) && (renaming == null || !it.equals(renaming, true)) }) return "A group named \"$n\" already exists"
        if (n.equals(DEFAULT, true) && (renaming == null || !renaming.equals(DEFAULT, true))) return "\"$DEFAULT\" already exists"
        return null
    }

    /** A free name based on [base] ("Name", "Name 2", ...). */
    fun unique(base: String, existing: Collection<String>, builtin: Collection<String>): String {
        val b = clean(base).ifEmpty { "Group" }
        var cand = b
        var i = 2
        while (check(cand, existing, builtin) != null) {
            val suffix = " $i"
            cand = b.take(MAX_NAME - suffix.length).trim() + suffix
            i++
            if (i > 999) break
        }
        return cand
    }

    /** The group a brush category belongs to: built-in category names (other than Custom) fold into Custom. */
    fun groupFor(category: String, builtin: Collection<String>): String {
        val c = clean(category)
        if (c.isEmpty()) return DEFAULT
        if (builtin.any { it.equals(c, true) && !it.equals(DEFAULT, true) }) return DEFAULT
        return c
    }

    /** Display order: Custom first, then the other groups in the order they were created, without duplicates. */
    fun ordered(groups: Collection<String>): List<String> {
        val out = ArrayList<String>()
        out.add(DEFAULT)
        for (g in groups) if (out.none { it.equals(g, true) }) out.add(g)
        return out
    }
}
