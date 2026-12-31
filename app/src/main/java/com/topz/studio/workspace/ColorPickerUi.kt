package com.topz.studio.workspace

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.topz.studio.color.ColorMath
import com.topz.studio.vector.ColorWheelView
import com.topz.studio.vector.FlowLayout
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What the colour picker needs from the painting screen. */
interface ColorHost {
    val activity: Activity
    fun fg(): Int
    fun setFg(c: Int)
    fun bg(): Int
    fun setBg(c: Int)
    fun recent(): List<Int>
    fun remember(c: Int)
    fun basics(): List<Int>
    /** Close the picker and let the user touch the canvas to take a colour from it. */
    fun pickFromCanvas()
}

/** A square of saturation (across) and brightness (down) for one hue, with a hue bar below it. */
@SuppressLint("ViewConstructor")
class SvSquareView(ctx: Context) : View(ctx) {
    private var h = 0f; private var s = 0f; private var v = 1f
    var onChange: (Int) -> Unit = {}
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = 0xFFFFFFFF.toInt() }
    private val ring2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; color = 0xFF000000.toInt() }
    private var barTop = 0f; private var barH = 0f
    private var drag = 0   // 1 square, 2 hue bar

    fun color(): Int = ColorMath.fromHsv(h, s, v)
    /** Set from outside (keeps the hue while the colour is grey or black, where the hue cannot be read from the colour). */
    fun setColor(c: Int) {
        val x = ColorMath.toHsv(c)
        if (x[1] > 0f && x[2] > 0f) h = x[0]
        if (x[2] > 0f) s = x[1] else s = 0f
        v = x[2]; invalidate()
    }

    override fun onSizeChanged(w: Int, hh: Int, ow: Int, oh: Int) { barH = hh * 0.12f; barTop = hh - barH }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val sqH = barTop - 10f
        p.shader = LinearGradient(0f, 0f, w, 0f, 0xFFFFFFFF.toInt(), ColorMath.fromHsv(h, 1f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, sqH, p)
        p.shader = LinearGradient(0f, 0f, 0f, sqH, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, sqH, p)
        p.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(), 0xFF00FFFF.toInt(), 0xFF0000FF.toInt(), 0xFFFF00FF.toInt(), 0xFFFF0000.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, barTop, w, barTop + barH, p)
        p.shader = null
        val kx = s * w; val ky = (1f - v) * sqH
        c.drawCircle(kx, ky, 13f, ring2); c.drawCircle(kx, ky, 13f, ring)
        val hx = h / 360f * w
        c.drawRect(hx - 4f, barTop - 3f, hx + 4f, barTop + barH + 3f, ring2); c.drawRect(hx - 4f, barTop - 3f, hx + 4f, barTop + barH + 3f, ring)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val w = max(width.toFloat(), 1f); val sqH = barTop - 10f
        if (e.actionMasked == MotionEvent.ACTION_DOWN) drag = if (e.y >= barTop - 8f) 2 else 1
        if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(true)
            if (drag == 2) h = (e.x / w).coerceIn(0f, 1f) * 360f
            else { s = (e.x / w).coerceIn(0f, 1f); v = 1f - (e.y / max(sqH, 1f)).coerceIn(0f, 1f) }
            invalidate(); onChange(color())
        }
        return true
    }
}

/**
 * The painting colour picker: wheel, square, sliders (RGB, HSL, HSB, CMYK) and swatches (recent, basics, harmony, tints, shades),
 * HEX entry, foreground and background colours with swap, a before / now comparison and a contrast reading.
 * It sits at the bottom without dimming the canvas, so the colour can be judged on the picture while it is changed.
 */
class ColorPickerUi(private val h: ColorHost) {
    private val ctx get() = h.activity
    private fun dp(n: Int) = (n * ctx.resources.displayMetrics.density).toInt()
    private fun box(c: Int, r: Int = 8) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun txt(t: String, size: Float = 12f, color: Int = Theme.WHITE) = TextView(ctx).apply { text = Lang.tr(t); textSize = size; setTextColor(color) }

    private var editBg = false
    private var cur = 0
    private var oldFg = 0; private var oldBg = 0

    private lateinit var fgBox: View; private lateinit var bgBox: View; private lateinit var beforeBox: View
    private lateinit var hex: EditText; private lateinit var info: TextView
    private lateinit var wheel: ColorWheelView; private lateinit var bright: SeekBar
    private lateinit var square: SvSquareView
    private lateinit var swatchPage: LinearLayout
    private var sliderRows: List<Triple<TextView, SeekBar, Int>> = emptyList()
    private var mode = 0
    private var work = FloatArray(4)
    private var updatingHex = false
    private var page = 0
    private val pages = ArrayList<View>()
    private var harmonyKind = ColorMath.Harmony.COMPLEMENTARY

    private val modes = listOf("RGB", "HSL", "HSB", "CMYK")
    private val chans = listOf(
        listOf("R" to 255, "G" to 255, "B" to 255),
        listOf("H" to 360, "S" to 100, "L" to 100),
        listOf("H" to 360, "S" to 100, "B" to 100),
        listOf("C" to 100, "M" to 100, "Y" to 100, "K" to 100)
    )

    fun show() {
        oldFg = h.fg(); oldBg = h.bg(); editBg = false; cur = oldFg; mode = 0; page = 0
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(6), dp(14), dp(6)) }

        // header: before / foreground / background / swap / HEX
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        beforeBox = View(ctx); fgBox = View(ctx); bgBox = View(ctx)
        beforeBox.setOnClickListener { set(if (editBg) oldBg else oldFg, null) }
        fgBox.setOnClickListener { editBg = false; cur = h.fg(); set(cur, null, force = true) }
        bgBox.setOnClickListener { editBg = true; cur = h.bg(); set(cur, null, force = true) }
        head.addView(column("Before", beforeBox), LinearLayout.LayoutParams(dp(44), WRAP))
        head.addView(column("Front", fgBox), LinearLayout.LayoutParams(dp(54), WRAP).also { it.leftMargin = dp(8) })
        head.addView(column("Back", bgBox), LinearLayout.LayoutParams(dp(54), WRAP).also { it.leftMargin = dp(6) })
        head.addView(txt("⇄", 22f, Theme.METAL).apply { gravity = Gravity.CENTER; setPadding(dp(10), 0, dp(10), 0); setOnClickListener {
            val a = h.fg(); val b = h.bg(); h.setFg(b); h.setBg(a); cur = if (editBg) h.bg() else h.fg(); set(cur, null, force = true)
        } }, LinearLayout.LayoutParams(WRAP, dp(44)))
        hex = EditText(ctx).apply {
            setSingleLine(); setTextColor(Theme.WHITE); textSize = 14f; hint = "#RRGGBB"; setHintTextColor(Theme.MUTED)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (updatingHex) return
                    val c = ColorMath.parseHex(s?.toString() ?: "") ?: return
                    val opaque = ColorMath.rgb(ColorMath.r(c), ColorMath.g(c), ColorMath.b(c))
                    if (opaque != (cur or 0xFF000000.toInt())) set(opaque, hex)
                }
            })
        }
        head.addView(hex, LinearLayout.LayoutParams(0, WRAP, 1f))
        col.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
        info = txt("", 11f, Theme.MUTED).apply { setPadding(0, dp(4), 0, dp(2)) }
        col.addView(info)

        // tabs
        val tabs = FlowLayout(ctx); val tabViews = ArrayList<TextView>()
        fun tab(label: String, i: Int) {
            val t = TextView(ctx).apply {
                text = Lang.tr(label); textSize = 12f; minHeight = dp(40); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener { page = i; showPage(tabViews) }
            }
            tabViews.add(t); tabs.addView(t, ViewGroup.MarginLayoutParams(WRAP, WRAP).also { it.setMargins(0, dp(2), dp(6), dp(2)) })
        }
        tab("Wheel", 0); tab("Square", 1); tab("Sliders", 2); tab("Swatches", 3)
        col.addView(tabs, LinearLayout.LayoutParams(MATCH, WRAP))

        // page 0: wheel + brightness
        wheel = ColorWheelView(ctx).apply { setColor(cur); onChange = { c -> set(c, wheel) } }
        bright = SeekBar(ctx).apply {
            max = 100; progressTintList = ColorStateList.valueOf(Theme.METAL); thumbTintList = ColorStateList.valueOf(Theme.METAL)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) wheel.setValue(p / 100f) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        val p0 = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        p0.addView(wheel, LinearLayout.LayoutParams(MATCH, dp(200)))
        p0.addView(txt("Brightness", 11f, Theme.MUTED)); p0.addView(bright)
        // page 1: square
        square = SvSquareView(ctx).apply { setColor(cur); onChange = { c -> set(c, square) } }
        val p1 = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        p1.addView(square, LinearLayout.LayoutParams(MATCH, dp(220)))
        // page 2: sliders
        val p2 = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val modeRow = FlowLayout(ctx); val modeViews = ArrayList<TextView>()
        val sl = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun markModes() = modeViews.forEachIndexed { i, t -> val on = i == mode; t.setTextColor(if (on) Theme.ON_GOLD else Theme.METAL); t.background = box(if (on) Theme.GOLD else Theme.MED_GRAY) }
        modes.forEachIndexed { i, m ->
            modeViews.add(TextView(ctx).apply {
                text = m; textSize = 12f; minHeight = dp(36); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(4))
                setOnClickListener { mode = i; markModes(); buildSliders(sl) }
            }.also { modeRow.addView(it, ViewGroup.MarginLayoutParams(WRAP, WRAP).also { lp -> lp.setMargins(0, dp(4), dp(6), dp(4)) }) })
        }
        markModes(); p2.addView(modeRow); p2.addView(sl); buildSliders(sl)
        // page 3: swatches
        swatchPage = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        pages.clear(); pages.addAll(listOf(p0, p1, p2, swatchPage))
        val body = FrameLayout(ctx); pages.forEach { body.addView(it, FrameLayout.LayoutParams(MATCH, WRAP)) }
        col.addView(body, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(TextView(ctx).apply {
            text = Lang.tr("◉ Pick from the canvas"); textSize = 12f; setTextColor(Theme.METAL); background = box(Theme.MED_GRAY); minHeight = dp(40)
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(6), dp(12), dp(6)); setOnClickListener { dialog?.dismiss(); h.pickFromCanvas() }
        }, LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = dp(8) })

        showPage(tabViews); set(cur, null, force = true)
        val d = trBuilder(ctx).setTitle("Colour").setView(ScrollView(ctx).apply { addView(col) })
            .setPositiveButton("OK") { _, _ -> h.remember(h.fg()); if (h.bg() != oldBg) h.remember(h.bg()) }
            .setNegativeButton("Cancel") { _, _ -> h.setFg(oldFg); h.setBg(oldBg) }
            .setOnCancelListener { h.setFg(oldFg); h.setBg(oldBg) }
            .create()
        dialog = d
        d.show()
        d.window?.let { w -> w.setGravity(Gravity.BOTTOM); w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) }
    }

    private var dialog: androidx.appcompat.app.AlertDialog? = null
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun column(label: String, v: View): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        addView(txt(label, 10f, Theme.MUTED)); addView(v, LinearLayout.LayoutParams(dp(40), dp(36)))
    }

    private fun showPage(tabViews: List<TextView>) {
        pages.forEachIndexed { i, v -> v.visibility = if (i == page) View.VISIBLE else View.GONE }
        tabViews.forEachIndexed { i, t -> val on = i == page; t.setTextColor(if (on) Theme.ON_GOLD else Theme.METAL); t.background = box(if (on) Theme.GOLD else Theme.MED_GRAY) }
        if (page == 3) buildSwatches()
    }

    private fun loadWork(c: Int) {
        work = when (mode) {
            0 -> floatArrayOf(ColorMath.r(c).toFloat(), ColorMath.g(c).toFloat(), ColorMath.b(c).toFloat(), 0f)
            1 -> ColorMath.toHsl(c).let { floatArrayOf(it[0], it[1] * 100f, it[2] * 100f, 0f) }
            2 -> ColorMath.toHsv(c).let { floatArrayOf(it[0], it[1] * 100f, it[2] * 100f, 0f) }
            else -> ColorMath.toCmyk(c).let { floatArrayOf(it[0] * 100f, it[1] * 100f, it[2] * 100f, it[3] * 100f) }
        }
    }

    private fun fromWork(): Int = when (mode) {
        0 -> ColorMath.rgb(work[0].roundToInt(), work[1].roundToInt(), work[2].roundToInt())
        1 -> ColorMath.fromHsl(work[0], work[1] / 100f, work[2] / 100f)
        2 -> ColorMath.fromHsv(work[0], work[1] / 100f, work[2] / 100f)
        else -> ColorMath.fromCmyk(work[0] / 100f, work[1] / 100f, work[2] / 100f, work[3] / 100f)
    }

    private fun buildSliders(into: LinearLayout) {
        into.removeAllViews(); loadWork(cur)
        val rows = ArrayList<Triple<TextView, SeekBar, Int>>()
        chans[mode].forEachIndexed { i, (name, mx) ->
            val label = txt("$name ${work[i].roundToInt()}", 12f).apply { minWidth = dp(64) }
            val sb = SeekBar(ctx).apply {
                max = mx; progress = work[i].roundToInt().coerceIn(0, mx)
                progressTintList = ColorStateList.valueOf(Theme.METAL); thumbTintList = ColorStateList.valueOf(Theme.METAL)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                        if (!u) return
                        work[i] = p.toFloat(); label.text = "$name $p"
                        set(fromWork(), sliderTag, keepWork = true)
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; addView(label); addView(sb, LinearLayout.LayoutParams(0, WRAP, 1f)) }
            into.addView(row); rows.add(Triple(label, sb, mx))
        }
        sliderRows = rows
    }

    private val sliderTag = Any()

    private fun refreshSliders() {
        chans[mode].forEachIndexed { i, (name, _) ->
            val (label, sb, mx) = sliderRows.getOrNull(i) ?: return@forEachIndexed
            sb.progress = work[i].roundToInt().coerceIn(0, mx); label.text = "$name ${work[i].roundToInt()}"
        }
    }

    /** One place that changes the colour: updates the app colour and every control except the one it came from. */
    private fun set(c: Int, from: Any?, force: Boolean = false, keepWork: Boolean = false) {
        cur = ColorMath.rgb(ColorMath.r(c), ColorMath.g(c), ColorMath.b(c))
        if (editBg) h.setBg(cur) else h.setFg(cur)
        if (from !== wheel) { wheel.setColor(cur); bright.progress = (wheel.value * 100f).roundToInt() } else bright.progress = (wheel.value * 100f).roundToInt()
        if (from !== square) square.setColor(cur)
        if (!keepWork) { loadWork(cur); refreshSliders() }
        if (from !== hex) { updatingHex = true; val t = ColorMath.toHex(cur); if (hex.text.toString() != t) hex.setText(t); updatingHex = false }
        beforeBox.background = box(if (editBg) oldBg else oldFg, 6)
        fgBox.background = GradientDrawable().apply { setColor(h.fg()); cornerRadius = dp(6).toFloat(); setStroke(dp(if (!editBg) 3 else 1), if (!editBg) Theme.GOLD else Theme.MUTED) }
        bgBox.background = GradientDrawable().apply { setColor(h.bg()); cornerRadius = dp(6).toFloat(); setStroke(dp(if (editBg) 3 else 1), if (editBg) Theme.GOLD else Theme.MUTED) }
        val cr = ColorMath.contrast(h.fg(), h.bg())
        val verdict = when { cr >= 7.0 -> "very readable (AAA)"; cr >= 4.5 -> "readable (AA)"; cr >= 3.0 -> "large text only"; else -> "low contrast" }
        info.text = "${Lang.tr(if (editBg) "Editing: Back" else "Editing: Front")}  ·  ${Lang.tr("Contrast front / back")} ${"%.1f".format(cr)} : 1 – ${Lang.tr(verdict)}"
        if (page == 3 && from !== swatchTag) buildSwatches()
    }

    private val swatchTag = Any()

    private fun swatchRow(title: String, colors: List<Int>) {
        if (colors.isEmpty()) return
        swatchPage.addView(txt(title, 11f, Theme.MUTED).apply { setPadding(0, dp(8), 0, dp(2)) })
        val f = FlowLayout(ctx)
        for (c in colors) f.addView(View(ctx).apply {
            background = GradientDrawable().apply { setColor(c); cornerRadius = dp(8).toFloat(); setStroke(dp(1), 0x55808080) }
            contentDescription = ColorMath.toHex(c)
            setOnClickListener { set(c, swatchTag) }
        }, ViewGroup.MarginLayoutParams(dp(36), dp(36)).also { it.setMargins(0, dp(4), dp(6), 0) })
        swatchPage.addView(f)
    }

    private fun buildSwatches() {
        swatchPage.removeAllViews()
        swatchRow("Recent", h.recent())
        swatchRow("Basics", h.basics())
        // harmony
        swatchPage.addView(txt("Harmony of the current colour", 11f, Theme.MUTED).apply { setPadding(0, dp(10), 0, dp(2)) })
        val kinds = FlowLayout(ctx)
        for (k in ColorMath.Harmony.values()) kinds.addView(TextView(ctx).apply {
            text = Lang.tr(k.label); textSize = 11f; minHeight = dp(34); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(4), dp(10), dp(4))
            val on = k == harmonyKind; setTextColor(if (on) Theme.ON_GOLD else Theme.METAL); background = box(if (on) Theme.GOLD else Theme.MED_GRAY, 8)
            setOnClickListener { harmonyKind = k; buildSwatches() }
        }, ViewGroup.MarginLayoutParams(WRAP, WRAP).also { it.setMargins(0, dp(2), dp(6), dp(2)) })
        swatchPage.addView(kinds)
        val hr = FlowLayout(ctx)
        for (c in ColorMath.harmony(cur, harmonyKind)) hr.addView(View(ctx).apply {
            background = GradientDrawable().apply { setColor(c); cornerRadius = dp(8).toFloat(); setStroke(dp(1), 0x55808080) }
            contentDescription = ColorMath.toHex(c); setOnClickListener { set(c, swatchTag) }
        }, ViewGroup.MarginLayoutParams(dp(44), dp(44)).also { it.setMargins(0, dp(4), dp(6), 0) })
        swatchPage.addView(hr)
        swatchRow("Tints (towards white)", ColorMath.tints(cur, 7))
        swatchRow("Shades (towards black)", ColorMath.shades(cur, 7))
        swatchRow("Same colour, dark to light", ColorMath.monochrome(cur, 7))
    }
}
