package com.topz.studio.settings

import com.topz.studio.gesture.GestureAction

/** User settings that are plain values (pure Kotlin, so parsing and limits can be tested on a JVM). */
class AppSettings(
    var stylusOnly: Boolean = false,
    var palmMs: Int = 2500,        // ignore finger touches this long after the pen was used (0 = off)
    var autosaveSec: Int = 20,     // autosave this long after the last change (0 = only when leaving the app)
    var twoTap: GestureAction = GestureAction.UNDO,        // two-finger tap
    var threeTap: GestureAction = GestureAction.REDO,      // three-finger tap
    var longPress: GestureAction = GestureAction.PICKER,   // hold one finger still
    var stabiliser: Int = 0,       // extra stroke smoothing in percent, applied when higher than the brush's own (0 = brush only)
    var quickShapeMs: Int = 650    // hold still at the end of a stroke this long to snap it to a shape (0 = off)
) {
    companion object {
        val PALM_OPTIONS = listOf(0, 1500, 2500, 4000)
        val AUTOSAVE_OPTIONS = listOf(0, 10, 20, 60)
        val STABILISER_OPTIONS = listOf(0, 20, 40, 60, 80)
        val QUICKSHAPE_OPTIONS = listOf(0, 450, 650, 900)
        /** Gestures that make sense for each trigger. */
        val TAP_ACTIONS = listOf(GestureAction.NONE, GestureAction.UNDO, GestureAction.REDO)
        val HOLD_ACTIONS = listOf(GestureAction.NONE, GestureAction.PICKER)

        /** Smoothing for a stroke: the brush's own, or the stabiliser percent when that is higher. Capped at the engine's limit. */
        fun smoothing(brushSmoothing: Float, stabiliser: Int): Float = maxOf(brushSmoothing, stabiliser / 100f).coerceIn(0f, 0.92f)

        private fun nearest(v: Int, options: List<Int>): Int = options.minByOrNull { Math.abs(it - v) } ?: options.first()

        private fun action(k: String?, allowed: List<GestureAction>, d: GestureAction): GestureAction {
            val a = GestureAction.fromKey(k, d)
            return if (a in allowed) a else d
        }

        /** Build from stored text values; anything missing or damaged falls back to the default. */
        fun fromMap(m: Map<String, String?>): AppSettings {
            val d = AppSettings()
            return AppSettings(
                stylusOnly = m["stylusOnly"]?.trim()?.lowercase()?.let { it == "true" || it == "1" } ?: d.stylusOnly,
                palmMs = m["palmMs"]?.trim()?.toIntOrNull()?.let { nearest(it, PALM_OPTIONS) } ?: d.palmMs,
                autosaveSec = m["autosaveSec"]?.trim()?.toIntOrNull()?.let { nearest(it, AUTOSAVE_OPTIONS) } ?: d.autosaveSec,
                twoTap = action(m["twoTap"], TAP_ACTIONS, d.twoTap),
                threeTap = action(m["threeTap"], TAP_ACTIONS, d.threeTap),
                longPress = action(m["longPress"], HOLD_ACTIONS, d.longPress),
                stabiliser = m["stabiliser"]?.trim()?.toIntOrNull()?.let { nearest(it, STABILISER_OPTIONS) } ?: d.stabiliser,
                quickShapeMs = m["quickShapeMs"]?.trim()?.toIntOrNull()?.let { nearest(it, QUICKSHAPE_OPTIONS) } ?: d.quickShapeMs
            )
        }

        /** Keys stored in preferences, in one place so loading and saving cannot drift apart. */
        val KEYS = listOf("stylusOnly", "palmMs", "autosaveSec", "twoTap", "threeTap", "longPress", "stabiliser", "quickShapeMs")
    }

    fun toMap(): Map<String, String> = mapOf(
        "stylusOnly" to stylusOnly.toString(), "palmMs" to palmMs.toString(), "autosaveSec" to autosaveSec.toString(),
        "twoTap" to twoTap.key, "threeTap" to threeTap.key, "longPress" to longPress.key, "stabiliser" to stabiliser.toString(),
        "quickShapeMs" to quickShapeMs.toString()
    )

    fun copyFrom(o: AppSettings) {
        stylusOnly = o.stylusOnly; palmMs = o.palmMs; autosaveSec = o.autosaveSec
        twoTap = o.twoTap; threeTap = o.threeTap; longPress = o.longPress; stabiliser = o.stabiliser; quickShapeMs = o.quickShapeMs
    }

    /** Short labels for the option buttons. */
    fun palmLabel(v: Int) = if (v == 0) "Off" else "${v / 1000.0} s".replace(".0 s", " s")
    fun autosaveLabel(v: Int) = if (v == 0) "On exit only" else "$v s"
    fun quickShapeLabel(v: Int) = if (v == 0) "Off" else "${v / 1000.0} s"
    fun stabiliserLabel(v: Int) = if (v == 0) "Brush only" else "$v%"

    /** Smoothing to use for a stroke: the brush's own, or the stabiliser setting when that is higher. Capped at the engine's limit. */
    fun effectiveSmoothing(brushSmoothing: Float): Float = smoothing(brushSmoothing, stabiliser)
}
