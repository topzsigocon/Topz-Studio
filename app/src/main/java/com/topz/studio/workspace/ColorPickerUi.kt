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
import com.topz.studio.color.ColorPalette
import com.topz.studio.color.ColorSpaces
import com.topz.studio.color.Space
import com.topz.studio.color.PaletteIO
import com.topz.studio.color.PaletteOps
import com.topz.studio.color.PalettePresets
import com.topz.studio.color.SortBy
import com.topz.studio.color.Swatch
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
    /** Palettes of the open project. */
    fun palettes(): List<ColorPalette>
    /** Store the changed palettes in the project (it is then marked as changed). */
    fun setPalettes(l: List<ColorPalette>)
    /** About [n] main colours of the picture. */
    fun pictureColors(n: Int): List<Int>
    fun pickFile(cb: (android.net.Uri) -> Unit)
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
    private lateinit var palettePage: LinearLayout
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
        oldFg = h.fg(); oldBg = h.bg(); editBg = false; cur = oldFg; mode = 0; page = 0; undoStack.clear(); redoStack.clear(); selected = -1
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
        tab("Wheel", 0); tab("Square", 1); tab("Sliders", 2); tab("Swatches", 3); tab("Palettes", 4); tab("Colour space", 5)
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
        palettePage = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        spacePage = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        pages.clear(); pages.addAll(listOf(p0, p1, p2, swatchPage, palettePage, spacePage))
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
        if (page == 4) buildPalettes()
        if (page == 5) buildSpace()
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
        val boxes = ArrayList<EditText>()
        chans[mode].forEachIndexed { i, (name, mx) ->
            val label = txt("$name ${work[i].roundToInt()}", 12f).apply { minWidth = dp(64) }
            // number box: type the exact value
            val box = EditText(ctx).apply {
                setSingleLine(); inputType = InputType.TYPE_CLASS_NUMBER; setTextColor(Theme.WHITE); textSize = 13f; gravity = Gravity.CENTER
                minWidth = dp(52); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                filters = arrayOf(android.text.InputFilter.LengthFilter(3))
                setText(work[i].roundToInt().toString())
            }
            boxes.add(box)
            val sb = SeekBar(ctx).apply {
                max = mx; progress = work[i].roundToInt().coerceIn(0, mx)
                progressTintList = ColorStateList.valueOf(Theme.METAL); thumbTintList = ColorStateList.valueOf(Theme.METAL)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                        if (!u) return
                        work[i] = p.toFloat(); label.text = "$name $p"
                        updatingNum = true; box.setText(p.toString()); updatingNum = false
                        set(fromWork(), sliderTag, keepWork = true)
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            box.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (updatingNum) return
                    val v = s?.toString()?.toIntOrNull() ?: return
                    val c = v.coerceIn(0, mx)
                    work[i] = c.toFloat(); updatingNum = true; sb.progress = c; label.text = "$name $c"; updatingNum = false
                    set(fromWork(), sliderTag, keepWork = true)
                }
            })
            box.setOnFocusChangeListener { _, focus -> if (!focus) { updatingNum = true; box.setText(work[i].roundToInt().coerceIn(0, mx).toString()); updatingNum = false } }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; addView(label); addView(sb, LinearLayout.LayoutParams(0, WRAP, 1f)); addView(box, LinearLayout.LayoutParams(dp(64), WRAP)) }
            into.addView(row); rows.add(Triple(label, sb, mx))
        }
        sliderRows = rows; numBoxes = boxes
    }

    private val sliderTag = Any()
    private var numBoxes: List<EditText> = emptyList()
    private var updatingNum = false

    private fun refreshSliders() {
        chans[mode].forEachIndexed { i, (name, _) ->
            val (label, sb, mx) = sliderRows.getOrNull(i) ?: return@forEachIndexed
            sb.progress = work[i].roundToInt().coerceIn(0, mx); label.text = "$name ${work[i].roundToInt()}"
            numBoxes.getOrNull(i)?.let { b -> if (!b.hasFocus()) { updatingNum = true; b.setText(work[i].roundToInt().coerceIn(0, mx).toString()); updatingNum = false } }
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
        if (page == 5 && from !== spaceTag) buildSpace()
    }

    private val swatchTag = Any()
    private val spaceTag = Any()
    private lateinit var spacePage: LinearLayout
    private var spaceSel = Space.DISPLAY_P3
    private var spaceTyped = ""
    private var spaceNote = ""
    private var spaceWarn = false

    /** Colour space page: read the current colour out in another space, or type a colour that came from one. */
    private fun buildSpace() {
        spacePage.removeAllViews()
        spacePage.addView(txt("Everything in Topz Studio is kept in sRGB. Choose a colour space to read the current colour in it, or to type a colour that came from it.", 11f, Theme.MUTED))
        val row = FlowLayout(ctx)
        Space.values().forEach { sp -> row.addView(chip(sp.label, sp == spaceSel) { spaceSel = sp; spaceNote = ""; buildSpace() }, lp2()) }
        spacePage.addView(row)
        spacePage.addView(TextView(ctx).apply { text = Lang.tr(spaceSel.label) + ": " + Lang.tr(spaceSel.note); textSize = 11f; setTextColor(Theme.MUTED) })
        spacePage.addView(txt("Current colour in this space", 12f).apply { setPadding(0, dp(10), 0, dp(2)) })
        val by = ColorSpaces.bytes(ColorSpaces.fromSrgb(cur, spaceSel))
        val rd = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        rd.addView(View(ctx).apply { background = box(cur, 6) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        rd.addView(TextView(ctx).apply { text = "  R ${by[0]}  G ${by[1]}  B ${by[2]}   ${ColorSpaces.hex(by)}"; textSize = 13f; setTextColor(Theme.WHITE) })
        spacePage.addView(rd)
        spacePage.addView(txt(if (spaceSel == Space.SRGB) "Same as the HEX at the top." else "Every sRGB colour fits inside this space, so nothing is lost. The values are what another app set to this space needs.", 11f, Theme.MUTED))
        spacePage.addView(txt("The same colour in the other colour models", 12f).apply { setPadding(0, dp(12), 0, dp(2)) })
        val hsv = ColorMath.toHsv(cur); val hsl = ColorMath.toHsl(cur); val cmyk = ColorMath.toCmyk(cur)
        fun pc(v: Float) = (v * 100f).roundToInt()
        spacePage.addView(TextView(ctx).apply {
            text = "RGB  ${ColorMath.r(cur)}, ${ColorMath.g(cur)}, ${ColorMath.b(cur)}\n" +
                "HEX  ${ColorMath.toHex(cur)}\n" +
                "HSV  H ${hsv[0].roundToInt()}°  S ${pc(hsv[1])} %  V ${pc(hsv[2])} %\n" +
                "HSL  H ${hsl[0].roundToInt()}°  S ${pc(hsl[1])} %  L ${pc(hsl[2])} %\n" +
                "CMYK  C ${pc(cmyk[0])} %  M ${pc(cmyk[1])} %  Y ${pc(cmyk[2])} %  K ${pc(cmyk[3])} %"
            textSize = 13f; setTextColor(Theme.WHITE); setTextIsSelectable(true)
        })
        spacePage.addView(txt("CMYK here is the simple screen formula, not a printer profile.", 11f, Theme.MUTED))
        spacePage.addView(txt("Type a colour from this space", 12f).apply { setPadding(0, dp(12), 0, dp(2)) })
        val et = EditText(ctx).apply {
            setSingleLine(); setTextColor(Theme.WHITE); textSize = 14f; hint = "#RRGGBB"; setHintTextColor(Theme.MUTED); setText(spaceTyped)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { spaceTyped = s?.toString() ?: "" }
            })
        }
        val er = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        er.addView(et, LinearLayout.LayoutParams(0, WRAP, 1f))
        er.addView(chip("Use as sRGB") {
            val c = ColorMath.parseHex(spaceTyped)
            if (c == null) { spaceNote = "Not a colour. Type #RRGGBB."; spaceWarn = true }
            else {
                val r = ColorSpaces.toSrgb(ColorMath.r(c), ColorMath.g(c), ColorMath.b(c), spaceSel)
                spaceWarn = !r.inGamut
                spaceNote = if (r.inGamut) "Converted to sRGB exactly." else "Outside sRGB: this colour cannot be shown by the app's working space, so the nearest sRGB colour was used (it will look duller)."
                set(r.color, spaceTag)
            }
            buildSpace()
        }, lp2())
        spacePage.addView(er)
        if (spaceNote.isNotEmpty()) spacePage.addView(txt(spaceNote, 11f, if (spaceWarn) 0xFFE8A030.toInt() else Theme.METAL).apply { setPadding(0, dp(4), 0, 0) })
        spacePage.addView(txt("Not included yet: loading ICC profile files, a true CMYK print proof, and painting in a wide space (the canvas stays sRGB). Palettes can be saved in another space from the Palettes tab (More ▾ → Save as .gpl in a colour space…).", 10f, Theme.MUTED).apply { setPadding(0, dp(12), 0, 0) })
    }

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
        swatchPage.addView(txt("Standard colours", 11f, Theme.MUTED).apply { setPadding(0, dp(10), 0, dp(2)) })
        for (r in ColorMath.standardGrid()) {
            val f = FlowLayout(ctx)
            for (c in r) f.addView(View(ctx).apply {
                background = GradientDrawable().apply { setColor(c); cornerRadius = dp(5).toFloat(); setStroke(dp(1), 0x44808080) }
                contentDescription = ColorMath.toHex(c); setOnClickListener { set(c, swatchTag) }
            }, ViewGroup.MarginLayoutParams(dp(26), dp(26)).also { it.setMargins(0, dp(2), dp(3), 0) })
            swatchPage.addView(f)
        }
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

    // ================= palettes =================
    private var palIdx = 0
    private var query = ""
    private var selected = -1
    private val undoStack = ArrayList<List<ColorPalette>>()
    private val redoStack = ArrayList<List<ColorPalette>>()

    private fun pals(): List<ColorPalette> = h.palettes()

    /** Every palette change goes through here: it is stored in the project and can be undone. */
    private fun change(l: List<ColorPalette>, pick: Int? = null) {
        if (l == pals()) return
        undoStack.add(pals()); if (undoStack.size > 40) undoStack.removeAt(0); redoStack.clear()
        h.setPalettes(l); if (pick != null) palIdx = pick
        palIdx = palIdx.coerceIn(0, max(0, l.size - 1)); selected = -1
        buildPalettes()
    }

    private fun editCurrent(f: (ColorPalette) -> ColorPalette) {
        val l = pals(); if (palIdx !in l.indices) return
        change(l.toMutableList().also { it[palIdx] = f(l[palIdx]) })
    }

    private fun ask(title: String, initial: String, ok: (String) -> Unit) {
        val et = EditText(ctx).apply { setSingleLine(); setText(initial); setSelectAllOnFocus(true); setTextColor(Theme.WHITE) }
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(et) }
        trBuilder(ctx).setTitle(title).setView(c).setPositiveButton("OK") { _, _ -> ok(et.text.toString().trim()) }.setNegativeButton("Cancel", null).show()
    }

    private fun chip(label: String, on: Boolean = false, click: () -> Unit) = TextView(ctx).apply {
        text = Lang.tr(label); textSize = 12f; minHeight = dp(36); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(4), dp(10), dp(4))
        setTextColor(if (on) Theme.ON_GOLD else Theme.METAL); background = box(if (on) Theme.GOLD else Theme.MED_GRAY, 8)
        setOnClickListener { click() }
    }

    private fun lp2() = ViewGroup.MarginLayoutParams(WRAP, WRAP).also { it.setMargins(0, dp(3), dp(6), dp(3)) }

    private fun buildPalettes() {
        palettePage.removeAllViews()
        val l = pals()
        if (palIdx !in l.indices) palIdx = 0
        // palette chips
        val names = FlowLayout(ctx)
        l.forEachIndexed { i, p -> names.addView(chip("${p.name} (${p.swatches.size})", i == palIdx) { palIdx = i; selected = -1; buildPalettes() }, lp2()) }
        names.addView(chip("＋ New palette") { ask("Name of the new palette", PaletteOps.uniqueName(l, "Palette ${l.size + 1}")) { n ->
            change(l + ColorPalette(PaletteOps.uniqueName(l, n)), pick = l.size) } }, lp2())
        palettePage.addView(names)
        if (l.isEmpty()) {
            palettePage.addView(txt("You have no palette of your own yet. Tap a colour below to use it, or tap “＋ Add” to keep a ready palette in this project. Your palettes are saved inside the project.", 12f, Theme.MUTED).apply { setPadding(0, dp(8), 0, dp(8)) })
            val r = FlowLayout(ctx)
            r.addView(chip("Import a file…") { importPalette() }, lp2()); r.addView(chip("From the picture…") { fromPictureDialog() }, lp2())
            palettePage.addView(r)
            readyPalettes(); return
        }
        val p = l[palIdx]
        // tools
        val tools = FlowLayout(ctx)
        tools.addView(chip("＋ Add this colour") { editCurrent { PaletteOps.add(it, cur) } }, lp2())
        tools.addView(chip("↶") { undoPalette() }.apply { alpha = if (undoStack.isEmpty()) 0.4f else 1f }, lp2())
        tools.addView(chip("↷") { redoPalette() }.apply { alpha = if (redoStack.isEmpty()) 0.4f else 1f }, lp2())
        tools.addView(chip("More ▾") { paletteMenu(p) }, lp2())
        palettePage.addView(tools)
        palettePage.addView(EditText(ctx).apply {
            setSingleLine(); hint = Lang.tr("Search name or #hex"); setHintTextColor(Theme.MUTED); setTextColor(Theme.WHITE); textSize = 13f; setText(query)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { val q = s?.toString() ?: ""; if (q != query) { query = q; fillGrid(grid, p) } }
            })
        })
        grid.removeAllViews(); palettePage.addView(grid); fillGrid(grid, p)
        palettePage.addView(txt("Tap a swatch to use it. Touch and hold for rename, edit, move and delete.", 10f, Theme.MUTED).apply { setPadding(0, dp(6), 0, 0) })
        readyPalettes()
    }

    /** The built-in palettes, always visible: tap a colour to use it, “＋ Add” keeps the whole palette in the project. */
    private fun readyPalettes() {
        palettePage.addView(txt("Ready-made palettes", 12f, Theme.METAL).apply { setPadding(0, dp(14), 0, dp(2)); setTypeface(typeface, android.graphics.Typeface.BOLD) })
        for (pre in PalettePresets.all) {
            val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, 0) }
            head.addView(txt("${pre.name} (${pre.swatches.size})", 11f, Theme.WHITE), LinearLayout.LayoutParams(0, WRAP, 1f))
            head.addView(chip("＋ Add") {
                val l = pals(); change(l + pre.copy(name = PaletteOps.uniqueName(l, pre.name)), pick = l.size)
                toast("Added to this project")
            })
            palettePage.addView(head)
            val f = FlowLayout(ctx)
            for (sw in pre.swatches) f.addView(View(ctx).apply {
                background = GradientDrawable().apply { setColor(sw.color); cornerRadius = dp(6).toFloat(); setStroke(dp(1), 0x55808080) }
                contentDescription = ColorMath.toHex(sw.color); setOnClickListener { set(sw.color, swatchTag) }
            }, ViewGroup.MarginLayoutParams(dp(34), dp(34)).also { it.setMargins(0, dp(3), dp(5), 0) })
            palettePage.addView(f)
        }
    }

    private val grid: FlowLayout by lazy { FlowLayout(ctx) }

    private fun fillGrid(g: FlowLayout, p: ColorPalette) {
        g.removeAllViews()
        val shown = PaletteOps.search(p, query)
        if (shown.isEmpty()) { g.addView(txt(if (p.swatches.isEmpty()) "This palette is empty. Use “＋ Add this colour”." else "Nothing matches.", 12f, Theme.MUTED)); return }
        for (i in shown) {
            val sw = p.swatches[i]
            val cell = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            cell.addView(View(ctx).apply {
                background = GradientDrawable().apply { setColor(sw.color); cornerRadius = dp(8).toFloat(); setStroke(dp(if (i == selected) 3 else 1), if (i == selected) Theme.GOLD else 0x55808080) }
            }, LinearLayout.LayoutParams(dp(44), dp(40)))
            cell.addView(TextView(ctx).apply { text = sw.label; textSize = 8f; setTextColor(Theme.MUTED); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(44), WRAP))
            cell.contentDescription = "${sw.label} ${ColorMath.toHex(sw.color)}"
            cell.setOnClickListener { selected = i; set(sw.color, swatchTag); fillGrid(g, p) }
            cell.setOnLongClickListener { swatchMenu(p, i); true }
            g.addView(cell, ViewGroup.MarginLayoutParams(WRAP, WRAP).also { it.setMargins(0, dp(4), dp(6), dp(2)) })
        }
    }

    private fun undoPalette() { if (undoStack.isEmpty()) return; redoStack.add(pals()); h.setPalettes(undoStack.removeAt(undoStack.size - 1)); selected = -1; buildPalettes() }
    private fun redoPalette() { if (redoStack.isEmpty()) return; undoStack.add(pals()); h.setPalettes(redoStack.removeAt(redoStack.size - 1)); selected = -1; buildPalettes() }

    private fun swatchMenu(p: ColorPalette, i: Int) {
        val sw = p.swatches[i]
        val items = arrayOf("Rename…", "Edit the HEX…", "Replace with the current colour", "Duplicate", "Move earlier", "Move later", "Delete")
        trBuilder(ctx).setTitle(sw.label).setItems(items) { _, k ->
            when (k) {
                0 -> ask("Name of the swatch", sw.name) { n -> editCurrent { PaletteOps.replace(it, i, Swatch(n, sw.color)) } }
                1 -> ask("HEX colour", ColorMath.toHex(sw.color)) { t -> val c = ColorMath.parseHex(t); if (c == null) toast("Not a colour: use #RRGGBB") else editCurrent { PaletteOps.replace(it, i, Swatch(sw.name, c)) } }
                2 -> editCurrent { PaletteOps.replace(it, i, Swatch(sw.name, cur)) }
                3 -> editCurrent { PaletteOps.duplicate(it, i) }
                4 -> editCurrent { PaletteOps.move(it, i, i - 1) }
                5 -> editCurrent { PaletteOps.move(it, i, i + 1) }
                else -> editCurrent { PaletteOps.remove(it, i) }
            }
        }.show()
    }

    private fun toast(m: String) = android.widget.Toast.makeText(ctx, Lang.tr(m), android.widget.Toast.LENGTH_SHORT).show()

    private fun paletteMenu(p: ColorPalette) {
        val items = arrayOf("Rename…", "Duplicate", "Sort…", "Add tints, shades or harmony of the current colour…", "Add colours from the picture…", "Add a ready palette…",
            "Import a file (.gpl, .topzpal, HEX list)…", "Save as .gpl (GIMP)…", "Save as .topzpal…", "Save as .gpl in a colour space…", "Delete this palette")
        trBuilder(ctx).setTitle(p.name).setItems(items) { _, k ->
            val l = pals()
            when (k) {
                0 -> ask("Rename palette", p.name) { n -> if (n.isNotEmpty()) change(l.toMutableList().also { it[palIdx] = p.copy(name = PaletteOps.uniqueName(l.filter { x -> x !== p }, n)) }) }
                1 -> change(l + p.copy(name = PaletteOps.uniqueName(l, p.name + " copy")), pick = l.size)
                2 -> sortDialog()
                3 -> variationDialog()
                4 -> fromPictureDialog(addToCurrent = true)
                5 -> presetDialog()
                6 -> importPalette()
                7 -> exportPalette(p, "gpl")
                8 -> exportPalette(p, "topzpal")
                9 -> trBuilder(ctx).setTitle("Colour space of the saved values").setItems(Space.values().map { it.label }.toTypedArray()) { _, i -> exportPalette(p, "gpl", Space.values()[i]) }.show()
                else -> trBuilder(ctx).setTitle("Delete “${p.name}”?").setPositiveButton("Delete") { _, _ -> change(l.filterIndexed { i, _ -> i != palIdx }) }.setNegativeButton("Cancel", null).show()
            }
        }.show()
    }

    private fun sortDialog() {
        val by = SortBy.values()
        trBuilder(ctx).setTitle("Sort by").setItems(by.map { it.label }.toTypedArray()) { _, k -> editCurrent { PaletteOps.sort(it, by[k]) } }.show()
    }

    private fun variationDialog() {
        val items = arrayOf("Tints (7, towards white)", "Shades (7, towards black)", "Dark to light (7)") + ColorMath.Harmony.values().map { "Harmony: ${it.label}" }
        trBuilder(ctx).setTitle("Add to the palette").setItems(items) { _, k ->
            val add = when (k) {
                0 -> ColorMath.tints(cur, 7); 1 -> ColorMath.shades(cur, 7); 2 -> ColorMath.monochrome(cur, 7)
                else -> ColorMath.harmony(cur, ColorMath.Harmony.values()[k - 3])
            }
            editCurrent { PaletteOps.addAll(it, add) }
        }.show()
    }

    private fun presetDialog() {
        val names = PalettePresets.all.map { "${it.name} (${it.swatches.size})" }.toTypedArray()
        val on = BooleanArray(names.size)
        trBuilder(ctx).setTitle("Add a ready palette").setMultiChoiceItems(names, on) { _, i, c -> on[i] = c }
            .setPositiveButton("Add") { _, _ ->
                var l = pals(); val first = l.size
                PalettePresets.all.forEachIndexed { i, p -> if (on[i]) l = l + p.copy(name = PaletteOps.uniqueName(l, p.name)) }
                if (l.size > first) change(l, pick = first)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun fromPictureDialog(addToCurrent: Boolean = false) {
        val counts = intArrayOf(5, 8, 12, 16)
        trBuilder(ctx).setTitle("How many colours?").setItems(counts.map { "$it" }.toTypedArray()) { _, k ->
            val cols = try { h.pictureColors(counts[k]) } catch (e: Throwable) { emptyList() }
            if (cols.isEmpty()) { toast("The picture has no colours to take"); return@setItems }
            val l = pals()
            if (addToCurrent && palIdx in l.indices) editCurrent { PaletteOps.addAll(it, cols) }
            else change(l + PaletteOps.addAll(ColorPalette(PaletteOps.uniqueName(l, "From the picture")), cols), pick = l.size)
        }.show()
    }

    private fun importPalette() {
        h.pickFile { uri ->
            try {
                var name = "Imported"
                ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) name = c.getString(0) ?: name }
                val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("cannot open")
                if (bytes.size > 4_000_000) throw IllegalStateException("file too large")
                val got = PaletteIO.parseAny(name, String(bytes, Charsets.UTF_8))
                if (got.isEmpty()) { toast("No colours found in that file"); return@pickFile }
                var l = pals(); val first = l.size
                for (g in got) l = l + g.copy(name = PaletteOps.uniqueName(l, g.name), swatches = g.swatches.take(2000))
                change(l.take(200), pick = first)
                toast("Imported ${got.size} palette${if (got.size == 1) "" else "s"}")
            } catch (e: Throwable) { toast("Could not read the file: ${e.message ?: e.javaClass.simpleName}") }
        }
    }

    /** Writes the palette as a text file into Download/Topz Studio (no picker). */
    private fun exportPalette(p: ColorPalette, ext: String, space: Space = Space.SRGB) {
        try {
            val safe = p.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "palette" }.let { if (space == Space.SRGB) it else it + " (" + space.label + ")" }
            val text = if (ext == "gpl") PaletteIO.toGpl(p, space) else com.topz.studio.color.PaletteStore.encode(listOf(p))
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "$safe.$ext")
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/Topz Studio")
            }
            val coll = android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = ctx.contentResolver.insert(coll, values) ?: throw IllegalStateException("MediaStore refused the file")
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: throw IllegalStateException("cannot write")
            android.widget.Toast.makeText(ctx, "${Lang.tr("Saved")}: Download/Topz Studio/$safe.$ext", android.widget.Toast.LENGTH_LONG).show()
        } catch (e: Throwable) { android.widget.Toast.makeText(ctx, "${Lang.tr("Could not save the file")}: ${e.message ?: e.javaClass.simpleName}", android.widget.Toast.LENGTH_LONG).show() }
    }
}
