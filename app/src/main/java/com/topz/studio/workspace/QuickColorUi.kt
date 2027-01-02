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

    private fun apply(c: Int) {
        val col = c or 0xFF000000.toInt()
        if (editBg) host.setBg(col) else { host.setFg(col); host.remember(col) }
        refresh()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(anchor: View) {
        if (isOpen) { dismiss(); return }
        val w = minOf(ctx.resources.displayMetrics.widthPixels - ctx.dp(16), ctx.dp(300))
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(10), ctx.dp(8), ctx.dp(10), ctx.dp(10))
            background = box(Theme.DARK_GRAY, 12, Theme.GOLD)
        }
        // header: title + close
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(txt("Colour", 13f, Theme.GOLD), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(chip("✕") { dismiss() })
        col.addView(head)
        // front / back
        val fb = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fb.addView(txt("Front"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val f = dot(host.fg(), 34, true) { editBg = false; refresh() }; fgDot = f; fb.addView(f)
        fb.addView(txt("Back"))
        val b = dot(host.bg(), 34, false) { editBg = true; refresh() }; bgDot = b; fb.addView(b)
        fb.addView(chip("⇄") { val a = host.fg(); host.setFg(host.bg()); host.setBg(a); refresh() })
        fb.addView(chip("◉") { dismiss(); host.pickFromCanvas() })
        col.addView(fb)
        // recent
        col.addView(txt("Recent colours", 11f, Theme.MUTED))
        val rr = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        recentRow = rr
        col.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(rr) })
        // palette
        val pals = allPalettes()
        if (palIndex >= pals.size) palIndex = 0
        val nameView = txt(pals[palIndex].name, 11f, Theme.MUTED)
        val head2 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head2.addView(chip("◀") { palIndex = (palIndex - 1 + allPalettes().size) % allPalettes().size; fillSwatches(nameView) })
        head2.addView(nameView.apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head2.addView(chip("▶") { palIndex = (palIndex + 1) % allPalettes().size; fillSwatches(nameView) })
        col.addView(head2)
        val sw = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        swatchBox = sw
        col.addView(android.widget.ScrollView(ctx).apply { addView(sw) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(96)))
        // mixer
        val sq = SvSquareView(ctx).apply { setColor(host.fg()); onChange = { c -> if (!quiet) apply(c) } }
        square = sq
        col.addView(sq, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(150)))
        col.addView(chip("Full picker…") { dismiss(); openFull() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(6) })

        fillSwatches(nameView)
        refresh()
        val pw = PopupWindow(col, w, ViewGroup.LayoutParams.WRAP_CONTENT, false)   // not focusable: the canvas keeps its touches
        pw.isOutsideTouchable = false
        pw.elevation = ctx.dp(8).toFloat()
        pw.setOnDismissListener { popup = null; square = null; recentRow = null; fgDot = null; bgDot = null; swatchBox = null }
        popup = pw
        // above the colour button (it sits at the bottom of the screen), never off the screen
        val dm = ctx.resources.displayMetrics
        col.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val loc = IntArray(2); anchor.getLocationOnScreen(loc)
        val minTop = ctx.dp(70)
        val h = minOf(col.measuredHeight, loc[1] - minTop - ctx.dp(4))
        val y = maxOf(minTop, loc[1] - h - ctx.dp(4))
        pw.height = h
        pw.showAtLocation(anchor.rootView, Gravity.TOP or Gravity.START, maxOf(ctx.dp(8), dm.widthPixels - w - ctx.dp(8)), y)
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
        val rr = recentRow ?: return
        rr.removeAllViews()
        host.recent().take(12).forEach { c -> rr.addView(dot(c, 28, c == cur) { apply(c) }) }
    }

    fun dismiss() { popup?.dismiss() }
}
