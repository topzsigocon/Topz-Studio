package com.topz.studio.workspace

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.core.view.WindowCompat
import com.topz.studio.theme.Palette
import com.topz.studio.theme.ThemePalette
import com.topz.studio.vector.R

/**
 * Current appearance (Day / Night / Follow system). The colour names are roles, not literal colours:
 * BLACK = app background, DARK_BLUE = bars, DEEP_NAVY = quick bar, DARK_GRAY = panels, MED_GRAY = buttons,
 * WHITE = text, METAL = gold text, GOLD = gold fill, ON_GOLD = text that sits on a gold fill.
 */
object Theme {
    var mode = ThemePalette.Mode.DAY; private set
    var isNight = false; private set
    private var p: Palette = ThemePalette.DAY

    /** Read the saved mode and work out Day / Night. Call at the start of every activity. */
    fun load(ctx: Context) {
        mode = ThemePalette.Mode.fromKey(try { ctx.getSharedPreferences("topz_theme", Context.MODE_PRIVATE).getString("mode", "day") } catch (e: Exception) { "day" })
        resolve(ctx)
    }

    fun set(ctx: Context, m: ThemePalette.Mode) {
        mode = m
        try { ctx.getSharedPreferences("topz_theme", Context.MODE_PRIVATE).edit().putString("mode", m.key).apply() } catch (e: Exception) { }
        resolve(ctx)
    }

    private fun resolve(ctx: Context) {
        isNight = when (mode) {
            ThemePalette.Mode.DAY -> false
            ThemePalette.Mode.NIGHT -> true
            ThemePalette.Mode.SYSTEM -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        p = ThemePalette.pick(isNight)
    }

    val BLACK get() = p.bg
    val DARK_BLUE get() = p.bar
    val DEEP_NAVY get() = p.barAlt
    val DARK_GRAY get() = p.panel
    val MED_GRAY get() = p.chip
    val WHITE get() = p.text
    val MUTED get() = p.textMuted
    val METAL get() = p.accentText
    val GOLD get() = p.accent
    val ON_GOLD get() = p.onAccent
    val BACKDROP get() = p.backdrop
    val CANVAS_BG get() = p.canvasBg
    val FLOAT_BG get() = p.floatBg
    val FLOAT_STROKE get() = p.floatStroke
    val OVERLAY get() = p.overlay
    val OVERLAY2 get() = p.overlay2
    val OUTLINE get() = p.outline
    val ICON get() = p.icon
    val ICON_ACCENT get() = p.iconAccent
    val HINT get() = p.hint
    val RULER_BG get() = p.rulerBg
    val RULER_CORNER get() = p.rulerCorner
    val RULER_INK get() = p.rulerInk
    val INK = 0xFF111111.toInt()

    fun dialogStyle() = if (isNight) R.style.AppDialog else R.style.AppDialogDay
    fun activityStyle() = if (isNight) R.style.AppTheme else R.style.AppThemeDay

    /** Status / navigation bar colours and icon tint for the current appearance. */
    fun applyBars(a: Activity) {
        val w = a.window
        w.statusBarColor = DARK_BLUE; w.navigationBarColor = DARK_BLUE
        val c = WindowCompat.getInsetsController(w, w.decorView)
        c.isAppearanceLightStatusBars = !isNight; c.isAppearanceLightNavigationBars = !isNight
    }
}
