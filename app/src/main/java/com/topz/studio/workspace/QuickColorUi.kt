package com.topz.studio.workspace

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import com.topz.studio.color.ColorPalette
import com.topz.studio.color.PalettePresets
import com.topz.studio.vector.FlowLayout
import com.topz.studio.vector.dp

/**
 * A small colour card that opens beside the colour button. It does not dim or block the canvas: the user can keep
 * drawing while it is open. Recent colours, swatches of a palette, front/back colours, a quick mixer, the eyedropper
 * and a button to the full picker.
 */
class QuickColorUi(private val host: ColorHost, private val openFull: () -> Unit) {
    private val ctx get() = host.activity
    private var popup: PopupWindow? = null
    private var square: SvSquareView? = null
    private var recentRow: LinearLayout? = null
    private var fgDot: View? = null
    private var bgDot: View? = null
    private var swatchBox: LinearLayout? = null
    private var palIndex = 0
    private var editBg = false
    private var quiet = false   // while we set the square ourselves, do not treat it as user input

    val isOpen get() = popup?.isShowing == true

    private fun box(c: Int, r: Int = 6, stroke: Int = 0) = GradientDrawable().apply {
        setColor(c); cornerRadius = ctx.dp(r).toFloat(); if (stroke != 0) setStroke(ctx.dp(2), stroke)
    }

    private fun txt(t: String, size: Float = 11f, color: Int = Theme.WHITE) =
        TextView(ctx).apply { text = Lang.tr(t); textSize = size; setTextColor(color) }

    private fun chip(t: String, onTap: () -> Unit) = txt(t, 12f).apply {
        gravity = Gravity.CENTER; minHeight = ctx.dp(36); setPadding(ctx.dp(10), ctx.dp(4), ctx.dp(10), ctx.dp(4))
        background = box(Theme.MED_GRAY, 8); setOnClickListener { onTap() }
    }

    private fun allPalettes(): List<ColorPalette> {
        val mine = host.palettes().filter { it.swatches.isNotEmpty() }
        return mine + PalettePresets.all
    }

    private fun dot(c: Int, size: Int, selected: Boolean, onTap: () -> Unit) = View(ctx).apply {
        background = box(c, 6, if (selected) Theme.GOLD else Theme.MED_GRAY)
        layoutParams = ViewGroup.MarginLayoutParams(ctx.dp(size), ctx.dp(size)).apply { setMargins(ctx.dp(2), ctx.dp(2), ctx.dp(2), ctx.dp(2)) }
        setOnClickListener { onTap() }
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingRemember: Runnable? = null

    /** [final] = a tap on a swatch (remember at once); a drag on the mixer is remembered only when it stops. */
    private fun apply(c: Int, final: Boolean = true) {
        val col = c or 0xFF000000.toInt()
        pendingRemember?.let { handler.removeCallbacks(it) }; pendingRemember = null
        if (editBg) host.setBg(col)
        else {
            host.setFg(col)
            if (final) host.remember(col)
            else { val r = Runnable { host.remember(col); pendingRemember = null; refreshRecent() }; pendingRemember = r; handler.postDelayed(r, 700) }
        }
        if (final) refresh() else refreshLight()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(anchor: View) {
        if (isOpen) { dismiss(); return }
        val w = minOf(ctx.resources.displayMetrics.widthPixels - ctx.dp(16), ctx.dp(280))
        val mm = ViewGroup.LayoutParams.MATCH_PARENT; val wc = ViewGroup.LayoutParams.WRAP_CONTENT
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(10), ctx.dp(8), ctx.dp(10), ctx.dp(10))
            background = box(Theme.DARK_GRAY, 12, Theme.GOLD)
        }
        // two parts: swatches (recent + palette) and mix (square + hue bar)
        val pageSw = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val pageMix = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val tabSw = chip("Swatches") { }
        val tabMix = chip("Mix") { }
        fun showPage(mix: Boolean) {
            pageSw.visibility = if (mix) View.GONE else View.VISIBLE
            pageMix.visibility = if (mix) View.VISIBLE else View.GONE
            tabSw.background = box(if (mix) Theme.MED_GRAY else Theme.GOLD, 8); tabSw.setTextColor(if (mix) Theme.WHITE else Theme.ON_GOLD)
            tabMix.background = box(if (mix) Theme.GOLD else Theme.MED_GRAY, 8); tabMix.setTextColor(if (mix) Theme.ON_GOLD else Theme.WHITE)
        }
        tabSw.setOnClickListener { showPage(false) }
        tabMix.setOnClickListener { showPage(true) }
        // header: tabs + close
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(tabSw); head.addView(tabMix, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = ctx.dp(6) })
        head.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        head.addView(chip("✕") { dismiss() })
        col.addView(head)
        // front / back
        val fb = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fb.addView(txt("Front"))
        val f = dot(host.fg(), 34, true) { editBg = false; refresh() }; fgDot = f; fb.addView(f)
        fb.addView(txt("Back"))
        val b = dot(host.bg(), 34, false) { editBg = true; refresh() }; bgDot = b; fb.addView(b)
        fb.addView(chip("⇄") { val a = host.fg(); host.setFg(host.bg()); host.setBg(a); refresh() })
        fb.addView(chip("◉") { dismiss(); host.pickFromCanvas() })
        col.addView(fb)
        // page 1: recent + palette
        pageSw.addView(txt("Recent colours", 11f, Theme.MUTED))
        val rr = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        recentRow = rr
        pageSw.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(rr) })
        val pals = allPalettes()
        if (palIndex >= pals.size) palIndex = 0
        val nameView = txt(pals[palIndex].name, 11f, Theme.MUTED)
        val head2 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head2.addView(chip("◀") { palIndex = (palIndex - 1 + allPalettes().size) % allPalettes().size; fillSwatches(nameView) })
        head2.addView(nameView.apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, wc, 1f))
        head2.addView(chip("▶") { palIndex = (palIndex + 1) % allPalettes().size; fillSwatches(nameView) })
        pageSw.addView(head2)
        val sw = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        swatchBox = sw
        pageSw.addView(android.widget.ScrollView(ctx).apply { addView(sw) }, LinearLayout.LayoutParams(mm, ctx.dp(110)))
        // page 2: mixer
        val sq = SvSquareView(ctx).apply { setColor(host.fg()); onChange = { c -> if (!quiet) apply(c, false) } }
        square = sq
        pageMix.addView(sq, LinearLayout.LayoutParams(mm, ctx.dp(170)))
        col.addView(pageSw); col.addView(pageMix)
        col.addView(chip("Full picker…") { dismiss(); openFull() }, LinearLayout.LayoutParams(mm, wc).apply { topMargin = ctx.dp(6) })

        fillSwatches(nameView)
        showPage(false)
        refresh()
        val pw = PopupWindow(col, w, wc, false)   // not focusable: the canvas keeps its touches
        pw.isOutsideTouchable = false
        pw.elevation = ctx.dp(8).toFloat()
        pw.setOnDismissListener { pendingRemember?.let { handler.removeCallbacks(it); it.run() }; popup = null; square = null; recentRow = null; fgDot = null; bgDot = null; swatchBox = null }
        popup = pw
        // above the colour button (it sits at the bottom of the screen), never off the screen
        val loc = IntArray(2); anchor.getLocationOnScreen(loc)
        val root = anchor.rootView
        pw.showAtLocation(root, Gravity.BOTTOM or Gravity.END, ctx.dp(8), maxOf(0, root.height - loc[1] + ctx.dp(4)))
    }

    private fun fillSwatches(nameView: TextView) {
        val sw = swatchBox ?: return
        val pals = allPalettes()
        val p = pals[palIndex.coerceIn(0, pals.size - 1)]
        nameView.text = Lang.tr(p.name)
        sw.removeAllViews()
        val flow = FlowLayout(ctx)
        p.swatches.take(120).forEach { s -> flow.addView(dot(s.color, 28, false) { apply(s.color) }) }
        sw.addView(flow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** Called when the colour changes from anywhere (picker tool, full picker, swatch). */
    fun refresh() {
        if (!isOpen) return
        fgDot?.background = box(host.fg(), 6, if (!editBg) Theme.GOLD else Theme.MED_GRAY)
        bgDot?.background = box(host.bg(), 6, if (editBg) Theme.GOLD else Theme.MED_GRAY)
        val cur = if (editBg) host.bg() else host.fg()
        quiet = true; square?.setColor(cur); quiet = false
        refreshRecent()
    }

    /** While the mixer is dragged: only the front / back dots change (the square is the thing being touched). */
    private fun refreshLight() {
        if (!isOpen) return
        fgDot?.background = box(host.fg(), 6, if (!editBg) Theme.GOLD else Theme.MED_GRAY)
        bgDot?.background = box(host.bg(), 6, if (editBg) Theme.GOLD else Theme.MED_GRAY)
    }

    private fun refreshRecent() {
        val rr = recentRow ?: return
        val cur = if (editBg) host.bg() else host.fg()
        rr.removeAllViews()
        host.recent().distinct().take(12).forEach { c -> rr.addView(dot(c, 28, c == cur) { apply(c) }) }
    }

    fun dismiss() { popup?.dismiss() }
}
