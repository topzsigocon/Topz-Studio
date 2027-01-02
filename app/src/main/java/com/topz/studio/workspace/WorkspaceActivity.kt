package com.topz.studio.workspace

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.topz.studio.document.ImageIO
import com.topz.studio.document.PsdFile
import com.topz.studio.document.TopzFile
import com.topz.studio.drawing.Adjust
import com.topz.studio.drawing.AdjustOp
import com.topz.studio.drawing.AdjustSession
import com.topz.studio.drawing.ActionStep
import com.topz.studio.drawing.ActionSteps
import com.topz.studio.drawing.Blends
import com.topz.studio.drawing.Brush
import com.topz.studio.drawing.BrushGroups
import com.topz.studio.drawing.BrushLibrary
import com.topz.studio.drawing.BrushPreview
import com.topz.studio.drawing.BrushImporter
import com.topz.studio.drawing.Fx
import com.topz.studio.drawing.FxSpec
import com.topz.studio.drawing.GrainKind
import com.topz.studio.drawing.Retouch
import com.topz.studio.drawing.MaskInit
import com.topz.studio.drawing.TipStore
import com.topz.studio.drawing.Selection
import com.topz.studio.drawing.PaintDocument
import com.topz.studio.drawing.PaintLayer
import com.topz.studio.drawing.VBMath
import com.topz.studio.drawing.VBPreview
import com.topz.studio.drawing.VStroke
import com.topz.studio.vector.ColorWheelView
import com.topz.studio.vector.CreateAny
import com.topz.studio.vector.FlowLayout
import com.topz.studio.vector.IconView
import com.topz.studio.vector.MainActivity
import com.topz.studio.vector.Export
import com.topz.studio.vector.Fonts
import com.topz.studio.vector.SvgImport
import com.topz.studio.vector.VectorBridge
import com.topz.studio.drawing.UnifiedExport
import com.topz.studio.vector.R
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Topz Studio workspace. Layout follows the familiar mobile-painting arrangement:
 * top bar (menu, undo / redo), canvas, quick size / opacity sliders and a bottom tool bar
 * (brush, eraser, fill, picker, move, colour, layers). Layers dock on the right in landscape
 * and slide up as a sheet in portrait.
 */
class WorkspaceActivity : AppCompatActivity() {
    private lateinit var pv: PaintView
    private lateinit var autosaveFile: File
    private val toolBtns = LinkedHashMap<Tool, LinearLayout>()
    private var undoBtn: View? = null
    private var redoBtn: View? = null
    private var colorBtn: View? = null
    private var guidesBtn: View? = null
    private var quickHolder: LinearLayout? = null
    private var layersOpen: Boolean? = null     // null = default for the orientation
    private var layersPanelBacking: LinearLayout? = null
    private val layersPanel: LinearLayout get() = layersPanelBacking ?: buildLayersPanel().also { Lang.view(it); layersPanelBacking = it }
    private lateinit var layerList: LinearLayout
    private lateinit var layerProps: LinearLayout

    private var currentUri: Uri? = null
    @Volatile private var changed = false
    private val saving = AtomicBoolean(false)
    private val handler = Handler(Looper.getMainLooper())
    private val timelapse by lazy { Timelapse(java.io.File(filesDir, "timelapse")) }
    private var tlSeconds = 12
    private val tlTask = Runnable { if (timelapse.enabled) timelapse.add(pv.thumb(480)) }
    /** Ask for a frame of the time-lapse; at most one every 0.7 s, taken after the change has been drawn. */
    private fun timelapseTick() { if (timelapse.enabled && !handler.hasCallbacks(tlTask)) handler.postDelayed(tlTask, 700) }
    private val autosaveTask = Runnable { autosave() }
    private var exportFmt = ImageIO.Format.PNG
    private val prefs by lazy { getSharedPreferences("topz", MODE_PRIVATE) }

    private val saveAsLauncher = registerForActivityResult(CreateAny()) { uri -> if (uri != null) { currentUri = uri; saveTo(uri) } }
    private val openLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) openFrom(uri) }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importFrom(uri) }
    private val exportLauncher = registerForActivityResult(CreateAny()) { uri -> if (uri != null) exportTo(uri) }
    private var folderCb: ((Uri) -> Unit)? = null
    private val folderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) folderCb?.invoke(uri) }
    private var fileCb: ((Uri) -> Unit)? = null
    private val actionFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) fileCb?.invoke(uri) }
    private val actions: ActionsUi by lazy {
        ActionsUi(object : ActionsHost {
            override val activity: android.app.Activity get() = this@WorkspaceActivity
            override fun doc() = pv.doc
            override fun maskEditing() = pv.maskEditing()
            override fun layerChanged() { pv.redraw(); pv.refresh(null); refreshLayers(); updateUndoState(); markChanged() }
            override fun setBusy(b: Boolean) { pv.busy = b }
            override fun pickFolder(cb: (Uri) -> Unit) { folderCb = cb; folderLauncher.launch(null) }
            override fun pickFile(cb: (Uri) -> Unit) { fileCb = cb; actionFileLauncher.launch(arrayOf("*/*")) }
        })
    }
    private val subject: SubjectUi by lazy { SubjectUi(this, pv) { cb -> fileCb = cb; actionFileLauncher.launch(arrayOf("*/*")) } }
    private val brushImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importBrushes(uri) }
    private val brushExportLauncher = registerForActivityResult(CreateAny()) { uri -> if (uri != null) exportBrushes(uri) }
    private val mp4ExportLauncher = registerForActivityResult(CreateAny()) { uri -> if (uri != null) exportMp4(uri) }
    private val gifExportLauncher = registerForActivityResult(CreateAny()) { uri -> if (uri != null) exportGif(uri) }
    private val psdExportLauncher = registerForActivityResult(CreateAny()) { uri -> if (uri != null) exportPsd(uri) }
    private val svgImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importSvg(uri) }
    private var vecKind = "svg"
    private val vecExportLauncher = registerForActivityResult(CreateAny()) { uri -> if (uri != null) exportVector(uri) }
    private var imagePick: ((Uri) -> Unit)? = null
    private val brushImageLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) imagePick?.invoke(uri) }
    private val brushFile by lazy { File(filesDir, "brushes.json") }

    // ---- original flat icons (24x24 grid, see IconView) ----
    private object Ic {
        const val BRUSH = "M5 19c1.5 0 2.5-1 2.5-2.5L9 15l2 2-1.5 1.5C8.5 20 7 20 5 19z|~M11 15l7-9 2 2-9 7z"
        const val ERASER = "M5 14l8-8 6 6-6 6H8z|M13 18h7"
        const val FILL = "~M5 12l7-7 7 7-7 7z|M5 12l7-7 7 7-7 7z|M19.5 15c1 1.4 1.8 2.4 1.8 3.4a1.8 1.8 0 0 1-3.6 0c0-1 .8-2 1.8-3.4z"
        const val PICKER = "M15 4l5 5-2 2-5-5z|M13 8l-8 8v3h3l8-8"
        const val RETOUCH = "M9 3h6v6l2.5 3.5V15h-11v-2.5L9 9z|M5 18h14v3H5z"
        const val SMUDGE = "M4 18c3-1 4-4 6-7l3-4 4 4-4 3c-3 2-6 3-9 4z|M15 18h5"
        const val TRANSFORM = "M12 3v18|M3 12h18|M8 7l4-4 4 4|M8 17l4 4 4-4|M7 8l-4 4 4 4|M17 8l4 4-4 4"
        const val SELECT = "M5 5h4|M15 5h4|M19 9v4|M19 15v4|M15 19h4|M9 19H5|M5 15v-4|M5 9V5"
        const val HAND = "M6 13V8|M9.5 12V5|M13 12V6|M16.5 13V9|M6 13c0 5 2 8 6 8s6-3 6-8"
        const val UNDO = "M9 8L4 12l5 4|M4 12h9c4 0 6 2 6 5s-2 4-5 4h-2"
        const val REDO = "M15 8l5 4-5 4|M20 12h-9c-4 0-6 2-6 5s2 4 5 4h2"
        const val LAYERS = "M12 4l9 5-9 5-9-5z|M3 14l9 5 9-5"
        const val VECTOR = "~M12 3l5 9-5 9-7-9z|M12 3v9|@M11 11h2v2h-2z"
        const val MENU = "M4 6h16|M4 12h16|M4 18h10"
        const val CLOSE = "M6 6l12 12|M18 6L6 18"
        const val EYE = "M2 12c3-6 7-7 10-7s7 1 10 7c-3 6-7 7-10 7S5 18 2 12z|@M11 11h2v2h-2z"
        const val GUIDES = "M4 4h16v16H4z|M4 9.3h16|M4 14.7h16|M9.3 4v16|M14.7 4v16"
        const val LOCK = "M6 11h12v9H6z|M8 11V8c0-3 8-3 8 0v3"
    }

    private val palette = intArrayOf(
        0xFF111111.toInt(), 0xFFFFFFFF.toInt(), 0xFF7A7F8C.toInt(), 0xFFD4AF37.toInt(), 0xFFE5B94C.toInt(),
        0xFFE53935.toInt(), 0xFFFB8C00.toInt(), 0xFFFDD835.toInt(), 0xFF43A047.toInt(), 0xFF1E88E5.toInt(),
        0xFF071629.toInt(), 0xFF8E24AA.toInt()
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        Theme.load(this); Lang.load(this); setTheme(Theme.activityStyle())
        super.onCreate(savedInstanceState)
        Theme.applyBars(this)
        autosaveFile = File(filesDir, "autosave.topz")
        Fonts.init(filesDir)
        TipStore.dir = File(filesDir, "tips")
        try { BrushLibrary.loadUser(brushFile) } catch (e: Exception) { }
        pv = PaintView(this)
        pv.onColorPicked = { c -> setColor(c) }
        timelapse.enabled = getSharedPreferences("topz_timelapse", MODE_PRIVATE).getBoolean("on", true)
        timelapse.resume()
        pv.onDocChanged = { markChanged(); refreshLayers(); updateUndoState(); timelapseTick() }
        pv.onMessage = { m -> Toast.makeText(this, Lang.tr(m), Toast.LENGTH_SHORT).show() }
        build()
        loadSettings()
        loadGuides()
        restoreAutosave()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        layersOpen = null
        build()
    }

    override fun onResume() {
        super.onResume()
        finishVectorEdit()
    }

    override fun onStop() {
        super.onStop()
        pv.stopReplay()          // never leave the drawing half way back in its history
        pv.endTransform(true)
        handler.removeCallbacks(autosaveTask)
        autosave()
    }

    override fun onDestroy() {
        handler.removeCallbacks(autosaveTask)
        super.onDestroy()
    }

    // ---- helpers ----
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun lp(w: Int, h: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, h, wt)
    private fun mlp(l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
        ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.setMargins(l, t, r, b) }
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun rounded(color: Int, r: Int = 10) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun msg(m: String) = runOnUiThread { Toast.makeText(this, Lang.tr(m), Toast.LENGTH_SHORT).show() }
    private fun longMsg(m: String) = runOnUiThread { Toast.makeText(this, Lang.tr(m), Toast.LENGTH_LONG).show() }

    private fun iconBtn(path: String, click: () -> Unit): FrameLayout = FrameLayout(this).apply {
        addView(IconView(context, path), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        setOnClickListener { click() }
    }

    private fun chip(text: String, click: () -> Unit): TextView = TextView(this).apply {
        this.text = text; textSize = 12f; setTextColor(Theme.METAL)
        background = rounded(Theme.MED_GRAY, 8)
        minHeight = dp(40); gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(6), dp(10), dp(6))
        setOnClickListener { click() }
    }

    private fun toggle(label: String, get: () -> Boolean, set: (Boolean) -> Unit): TextView {
        lateinit var t: TextView
        fun upd() { t.text = "$label: ${if (get()) "on" else "off"}" }
        t = chip("") { set(!get()); upd() }
        upd()
        return t
    }

    private fun slider(
        label: String, min: Int, max: Int, value: Int,
        onStart: () -> Unit = {}, onStop: () -> Unit = {}, onChange: (Int) -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val t = TextView(this).apply { text = "$label $value"; setTextColor(Theme.WHITE); textSize = 11f }
        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            progressTintList = ColorStateList.valueOf(Theme.METAL)
            thumbTintList = ColorStateList.valueOf(Theme.METAL)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + min
                    t.text = "$label $v"
                    if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(s: SeekBar?) { onStart() }
                override fun onStopTrackingTouch(s: SeekBar?) { onStop() }
            })
        }
        row.addView(t, lp(dp(96), WRAP))
        row.addView(sb, lp(0, WRAP, 1f))
        return row
    }

    private fun setColor(c: Int) { pv.color = c; updateColorBtn() }

    // ---- layout ----
    private fun build() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        (pv.parent as? ViewGroup)?.removeView(pv)
        (layersPanel.parent as? ViewGroup)?.removeView(layersPanel)
        toolBtns.clear()
        val open = layersOpen ?: land
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.BLACK) }
        root.addView(topBar(), lp(MATCH, WRAP))
        root.addView(View(this).apply { setBackgroundColor(Theme.GOLD) }, lp(MATCH, dp(2)))
        if (land) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(pv, lp(0, MATCH, 1f))
            row.addView(layersPanel, lp(dp(260), MATCH))
            layersPanel.visibility = if (open) View.VISIBLE else View.GONE
            root.addView(row, lp(MATCH, 0, 1f))
        } else {
            val frame = FrameLayout(this)
            frame.addView(pv, FrameLayout.LayoutParams(MATCH, MATCH))
            frame.addView(layersPanel, FrameLayout.LayoutParams(MATCH, dp(330), Gravity.BOTTOM))
            layersPanel.visibility = if (open) View.VISIBLE else View.GONE
            root.addView(frame, lp(MATCH, 0, 1f))
        }
        val qh = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.DEEP_NAVY) }
        quickHolder = qh
        root.addView(qh, lp(MATCH, WRAP))
        root.addView(View(this).apply { setBackgroundColor(Theme.GOLD) }, lp(MATCH, dp(1)))
        root.addView(toolBar(), lp(MATCH, dp(60)))
        setContentView(root)
        Lang.view(root)
        refreshQuick(); refreshToolStates(); refreshLayers(); updateUndoState(); updateColorBtn()
    }

    private fun topBar(): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Theme.DARK_BLUE); setPadding(dp(4), 0, dp(4), 0)
        }
        bar.addView(iconBtn(Ic.MENU) { fileMenu() }, lp(dp(44), dp(44)))
        bar.addView(TextView(this).apply {
            text = "Topz Studio"; setTextColor(Theme.METAL); textSize = 16f
            setTypeface(typeface, Typeface.BOLD); setPadding(dp(6), 0, 0, 0)
        }, lp(0, WRAP, 1f))
        bar.addView(iconBtn(Ic.LAYERS) { toggleLayers() }, lp(dp(44), dp(44)))
        undoBtn = iconBtn(Ic.UNDO) { pv.undo() }.also { bar.addView(it, lp(dp(44), dp(44))) }
        redoBtn = iconBtn(Ic.REDO) { pv.redo() }.also { bar.addView(it, lp(dp(44), dp(44))) }
        guidesBtn = iconBtn(Ic.GUIDES) { guidesDialog() }.also {
            it.setOnLongClickListener { msg("Guides: " + pv.guides.summary()); true }
            bar.addView(it, lp(dp(44), dp(44)))
        }
        updateGuidesBtn()
        bar.addView(iconBtn(Ic.VECTOR) { startActivity(Intent(this, MainActivity::class.java)) }, lp(dp(44), dp(44)))
        wrap.addView(bar, lp(MATCH, dp(48)))
        wrap.addView(View(this).apply { setBackgroundColor(0x55D4AF37) }, lp(MATCH, dp(1)))
        return wrap
    }

    private fun toolBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Theme.DARK_BLUE); setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        fun label(text: String) = TextView(this).apply {
            this.text = text; textSize = 10f; gravity = Gravity.CENTER; setTextColor(Theme.WHITE); maxLines = 1
        }
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun tool(icon: String, text: String, t: Tool) {
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            col.addView(IconView(this, icon), lp(dp(24), dp(24)))
            col.addView(label(text), lp(WRAP, WRAP))
            col.setOnClickListener {
                if (pv.tool == t && (t == Tool.BRUSH || t == Tool.SMUDGE)) brushLibraryDialog()
                else {
                    if (pv.tool == Tool.TRANSFORM && t != Tool.TRANSFORM) pv.endTransform(true)
                    pv.tool = t
                    if (t == Tool.TRANSFORM && !pv.beginTransform()) pv.tool = Tool.BRUSH
                    refreshToolStates(); refreshQuick()
                }
            }
            toolBtns[t] = col
            tools.addView(col, lp(dp(54), MATCH).also { it.setMargins(dp(2), 0, dp(2), 0) })
        }
        tool(Ic.BRUSH, "Brush", Tool.BRUSH)
        tool(Ic.SMUDGE, "Smudge", Tool.SMUDGE)
        tool(Ic.RETOUCH, "Retouch", Tool.RETOUCH)
        tool(Ic.ERASER, "Eraser", Tool.ERASER)
        tool(Ic.FILL, "Fill", Tool.FILL)
        tool(Ic.SELECT, "Select", Tool.SELECT)
        tool(Ic.PICKER, "Pick", Tool.PICKER)
        tool(Ic.HAND, "Move", Tool.HAND)
        tool(Ic.TRANSFORM, "Transform", Tool.TRANSFORM)
        val sc = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(dp(28)); overScrollMode = View.OVER_SCROLL_NEVER
            addView(tools)
        }
        // a short nudge on start so it is clear that the tool row scrolls (Select, Pick, Move, Transform are off to the right)
        sc.postDelayed({ sc.smoothScrollBy(dp(140), 0); sc.postDelayed({ sc.smoothScrollBy(-dp(140), 0) }, 900) }, 800)
        bar.addView(sc, lp(0, MATCH, 1f))
        val cw = FrameLayout(this)
        val dot = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(pv.color); setStroke(dp(3), Theme.GOLD) }
        }
        cw.addView(dot, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
        cw.setOnClickListener { quickColor.show(cw) }
        colorBtn = dot
        bar.addView(cw, lp(dp(56), MATCH))
        return bar
    }

    private fun refreshQuick() {
        val h = quickHolder ?: return
        h.removeAllViews()
        h.addView(contextBar(), lp(MATCH, WRAP))
        Lang.view(h)
    }

    private fun contextBar(): View {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(2), dp(12), dp(2))
        }
        fun hint(text: String) { col.addView(TextView(this).apply { this.text = text; setTextColor(Theme.WHITE); textSize = 12f; setPadding(0, dp(10), 0, dp(10)) }) }
        if (pv.maskEditing() && (pv.tool == Tool.BRUSH || pv.tool == Tool.ERASER || pv.tool == Tool.SMUDGE || pv.tool == Tool.FILL))
            col.addView(TextView(this).apply { text = "Editing the layer MASK: brush shows, eraser hides"; setTextColor(Theme.GOLD); textSize = 12f; setPadding(0, dp(4), 0, 0) })
        when (pv.tool) {
            Tool.BRUSH, Tool.ERASER, Tool.SMUDGE -> {
                val b = pv.brush
                val size = slider("Size", 1, 300, b.size.roundToInt().coerceIn(1, 300)) { b.size = it.toFloat() }
                val opacity = slider(if (pv.tool == Tool.SMUDGE) "Strength" else "Opacity", 1, 100, (b.opacity * 100).roundToInt().coerceIn(1, 100)) { b.opacity = it / 100f }
                if (land) {
                    val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    r.addView(size, lp(0, WRAP, 1f)); r.addView(View(this), lp(dp(16), 1)); r.addView(opacity, lp(0, WRAP, 1f))
                    col.addView(r, lp(MATCH, WRAP))
                } else {
                    col.addView(size, lp(MATCH, WRAP)); col.addView(opacity, lp(MATCH, WRAP))
                }
                // the Guides switch now lives in the top bar (grid icon); only the ruler chips stay here
                if (pv.guides.ruler != com.topz.studio.guide.RulerType.OFF) {
                    val gr = FlowLayout(this)
                    gr.addView(chip("Edit ruler: " + if (pv.rulerEdit) "on" else "off") { pv.rulerEdit = !pv.rulerEdit; refreshQuick() }, mlp(0, dp(4), dp(6), dp(4)))
                    gr.addView(chip("Reset ruler") { pv.resetRuler() }, mlp(0, dp(4), dp(6), dp(4)))
                    col.addView(gr, lp(MATCH, WRAP))
                }
            }
            Tool.FILL -> {
                col.addView(slider("Tolerance", 0, 128, pv.fillTolerance) { pv.fillTolerance = it }, lp(MATCH, WRAP))
                fillOptions(col)
                hint("Tip: put colours on a layer below your line art, mark the line art as Reference (layer options), set Sample to Reference layer and Expand to 1-2 px.")
            }
            Tool.RETOUCH -> {
                val b = pv.brush
                col.addView(slider("Size", 1, 300, b.size.roundToInt().coerceIn(1, 300)) { b.size = it.toFloat() }, lp(MATCH, WRAP))
                col.addView(slider(if (pv.retouchMode == Retouch.CLONE || pv.retouchMode == Retouch.HEAL || pv.retouchMode == Retouch.SPOT) "Opacity" else "Strength", 1, 100, (b.opacity * 100).roundToInt().coerceIn(1, 100)) { b.opacity = it / 100f }, lp(MATCH, WRAP))
                col.addView(slider("Softness", 0, 100, ((1f - b.hardness) * 100).roundToInt().coerceIn(0, 100)) { b.hardness = 1f - it / 100f }, lp(MATCH, WRAP))
                val modes = FlowLayout(this)
                for (m in Retouch.MODES) {
                    val on = m == pv.retouchMode
                    modes.addView(chip(Retouch.name(m)) { pv.retouchMode = m; pv.settingSource = false; refreshQuick() }
                        .apply { if (on) { setTextColor(Theme.ON_GOLD); background = rounded(Theme.GOLD, 8) } }, mlp(0, dp(4), dp(6), dp(4)))
                }
                col.addView(modes, lp(MATCH, WRAP))
                if (pv.retouchMode == Retouch.SPOT) {
                    hint("Paint over the spot (a blemish, dust, a wire) a little bigger than it is, then lift your finger: the app looks nearby for the best matching place and heals the spot with its texture. Use a selection to limit it.")
                } else if (pv.retouchMode == Retouch.CLONE || pv.retouchMode == Retouch.HEAL) {
                    val r = FlowLayout(this)
                    r.addView(chip(if (pv.settingSource) "Tap the picture to set the source…" else if (pv.cloneSrc == null) "Set source" else "Set new source") {
                        pv.settingSource = !pv.settingSource; refreshQuick()
                    }.apply { if (pv.settingSource) { setTextColor(Theme.ON_GOLD); background = rounded(Theme.GOLD, 8) } }, mlp(0, dp(4), dp(6), dp(4)))
                    if (pv.cloneSrc != null) r.addView(chip("Clear source") { pv.clearCloneSource(); refreshQuick() }, mlp(0, dp(4), dp(6), dp(4)))
                    col.addView(r, lp(MATCH, WRAP))
                    hint(if (pv.retouchMode == Retouch.HEAL) "Tap 'Set source', tap a clean spot to copy from, then paint over the blemish and lift your finger: the texture comes from the source, the colour and light from around the blemish. The distance stays the same for the next strokes."
                        else "Tap 'Set source', tap the spot to copy from, then paint where the copy should go. The distance stays the same for the next strokes. It copies from the same layer.")
                } else hint("Paint over the area. The effect builds up with every pass. Use a selection to limit it.")
            }
            Tool.SELECT -> selectBar(col)
            Tool.PICKER -> hint("Touch the canvas to pick a colour")
            Tool.TRANSFORM -> transformBar(col)
            Tool.HAND -> {
                val row = FlowLayout(this)
                row.addView(chip("Rotate 90°") { pv.rotate90() }, mlp(0, dp(4), dp(6), dp(4)))
                row.addView(chip("Mirror") { pv.mirrorView() }, mlp(0, dp(4), dp(6), dp(4)))
                row.addView(chip("Reset view") { pv.resetView() }, mlp(0, dp(4), dp(6), dp(4)))
                row.addView(chip("Twist to rotate: " + if (pv.rotateGesture) "on" else "off") { pv.rotateGesture = !pv.rotateGesture; refreshQuick() }, mlp(0, dp(4), dp(6), dp(4)))
                col.addView(row, lp(MATCH, WRAP))
                hint("Drag to move, pinch to zoom, twist two fingers to rotate. Only the view changes, not your picture.")
            }
        }
        return col
    }

    private fun refreshToolStates() {
        for ((t, v) in toolBtns) {
            val sel = t == pv.tool
            v.background = rounded(if (sel) Theme.GOLD else Theme.DARK_BLUE, 12)
            (v.getChildAt(0) as? IconView)?.let { it.isSelected = sel; it.invalidate() }
            (v.getChildAt(1) as? TextView)?.setTextColor(if (sel) Theme.ON_GOLD else Theme.WHITE)
        }
    }

    private fun updateUndoState() {
        undoBtn?.alpha = if (pv.doc.history.canUndo) 1f else 0.35f
        redoBtn?.alpha = if (pv.doc.history.canRedo) 1f else 0.35f
    }

    private fun updateColorBtn() {
        (colorBtn?.background as? GradientDrawable)?.setColor(pv.color)
        if (quickColorReady) quickColor.refresh()
    }
    private var quickColorReady = false

    private fun toggleLayers() {
        pv.endTransform(true)
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val cur = layersOpen ?: land
        layersOpen = !cur
        layersPanel.visibility = if (!cur) View.VISIBLE else View.GONE
    }

    // ---- layers panel ----
    private fun buildLayersPanel(): LinearLayout {
        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.DARK_GRAY); setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply { text = "Layers"; setTextColor(Theme.METAL); textSize = 15f }, lp(0, WRAP, 1f))
        head.addView(iconBtn(Ic.CLOSE) { toggleLayers() }, lp(dp(40), dp(40)))
        p.addView(head, lp(MATCH, WRAP))
        layerList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        p.addView(ScrollView(this).apply { addView(layerList) }, lp(MATCH, 0, 1f))
        layerProps = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        p.addView(layerProps, lp(MATCH, WRAP))
        val actions = FlowLayout(this)
        fun act(text: String, f: () -> Boolean, fail: String) =
            actions.addView(chip(text) { if (f()) afterLayerEdit() else msg(fail) }, mlp(0, dp(4), dp(6), 0))
        act("+ Add", { pv.doc.addLayer() }, "Layer limit reached for this canvas size")
        act("+ Vector", { pv.doc.addVectorLayer() }, "Layer limit reached for this canvas size")
        act("+ Vector brush", { pv.doc.addVectorBrushLayer().also { ok -> if (ok) msg("Draw with the brush or the eraser: every stroke is kept as a path you can edit later") } }, "Layer limit reached for this canvas size")
        act("Duplicate", { pv.doc.duplicateLayer() }, "Layer limit reached for this canvas size")
        act("Delete", { pv.doc.deleteLayer() }, "A document needs at least one layer")
        act("Merge down", { pv.doc.mergeDown() }, "Cannot merge here (nothing below, layer hidden, or the layer below is a vector layer or has a mask: rasterize it or apply its mask first)")
        act("Up", { pv.doc.moveLayer(1) }, "Already on top")
        act("Down", { pv.doc.moveLayer(-1) }, "Already at the bottom")
        p.addView(actions, lp(MATCH, WRAP))
        return p
    }

    private fun afterLayerEdit() { pv.redraw(); refreshLayers(); updateUndoState(); markChanged() }

    private fun refreshLayers() {
        layersPanel // make sure the panel (and its lists) exist
        val d = pv.doc
        layerList.removeAllViews()
        for (i in d.layers.indices.reversed()) {
            val l = d.layers[i]
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = rounded(if (i == d.active) Theme.MED_GRAY else Theme.DARK_GRAY, 8)
            }
            val th = ImageView(this).apply {
                setBackgroundColor(Theme.MED_GRAY)
                val tw = 120; val thh = max(1, 120 * l.h / l.w)
                setImageBitmap(Bitmap.createScaledBitmap(l.bmp, tw, thh, true))
            }
            th.setOnClickListener { d.active = i; pv.editMask = false; refreshLayers(); refreshQuick() }
            row.addView(th, lp(dp(40), dp(40)))
            val mk = l.mask
            if (mk != null) {
                val editing = i == d.active && pv.maskEditing()
                val mt = ImageView(this).apply {
                    setBackgroundColor(Theme.BLACK); setPadding(dp(2), dp(2), dp(2), dp(2))
                    setImageBitmap(Bitmap.createScaledBitmap(mk, 120, max(1, 120 * l.h / l.w), true))
                    setOnClickListener { d.active = i; pv.editMask = true; refreshLayers(); refreshQuick() }
                }
                row.addView(FrameLayout(this).apply {
                    setPadding(dp(2), dp(2), dp(2), dp(2)); background = rounded(if (editing) Theme.GOLD else Theme.MED_GRAY, 4)
                    addView(mt, FrameLayout.LayoutParams(dp(32), dp(32)))
                }, lp(dp(38), dp(38)).also { it.setMargins(dp(4), 0, 0, 0) })
            }
            row.addView(TextView(this).apply {
                text = (if (l.clip) "↳ " else "") + (if (l.vec != null) "◆ " else if (l.vb != null) "◇ " else "") + (if (l.reference) "★ " else "") + l.name; tag = "user"; setTextColor(Theme.WHITE); textSize = 13f; setPadding(dp(8), 0, dp(4), 0)
                setOnClickListener { d.active = i; pv.editMask = false; refreshLayers(); refreshQuick() }
                setOnLongClickListener { renameDialog(l); true }
            }, lp(0, WRAP, 1f))
            row.addView(iconBtn(Ic.EYE) { editLayer(l) { visible = !visible } }.apply { alpha = if (l.visible) 1f else 0.3f }, lp(dp(34), dp(34)))
            row.addView(iconBtn(Ic.LOCK) { editLayer(l) { locked = !locked } }.apply { alpha = if (l.locked) 1f else 0.3f }, lp(dp(34), dp(34)))
            layerList.addView(row, lp(MATCH, WRAP).also { it.setMargins(0, dp(3), 0, 0) })
        }
        refreshProps()
        Lang.view(layerList); Lang.view(layerProps)
    }

    // ---- live (non-destructive) adjustments ----
    private fun fxSet(l: PaintLayer, list: List<FxSpec>) { val b = l.state(); l.fx = list; pv.doc.pushProp(l, b); afterLayerEdit() }

    private fun fxDialog(l: PaintLayer) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0) }
        var dlg: AlertDialog? = null
        fun next(f: () -> Unit) { dlg?.dismiss(); f() }
        col.addView(TextView(this).apply {
            text = if (l.fx.isEmpty()) "Live adjustments change how this layer looks without touching its pixels. Edit, switch off, reorder or remove them any time."
                   else "Applied from the first to the last. Tap one to edit it."
            setTextColor(Theme.METAL); textSize = 12f; setPadding(0, 0, 0, dp(8))
        })
        l.fx.forEachIndexed { i, s -> col.addView(chip(Fx.label(s)) { next { fxEdit(l, i) } }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) }) }
        col.addView(chip("＋ Add adjustment…") { next { fxAddMenu(l) } }, lp(MATCH, WRAP).also { it.setMargins(0, dp(8), 0, dp(2)) })
        if (Fx.active(l.fx)) col.addView(chip("Apply to the layer pixels (permanent)") {
            next {
                when {
                    l.isVector -> msg("Rasterize the vector layer first")
                    l.locked -> msg("The layer is locked")
                    pv.doc.bakeFx(l) -> afterLayerEdit()
                }
            }
        }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        if (l.fx.isNotEmpty()) col.addView(chip("Remove all adjustments") { next { fxSet(l, emptyList()) } }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        dlg = dialog().setTitle("Adjustments - ${l.name}").setView(ScrollView(this).apply { addView(col) }).setPositiveButton("Done", null).show()
    }

    private fun fxAddMenu(l: PaintLayer) {
        val names = Fx.TYPES.map { Fx.name(it) }.toTypedArray()
        dialog().setTitle("Add adjustment").setItems(names) { _, which ->
            val b = l.state(); l.fx = l.fx + Fx.default(Fx.TYPES[which]); pv.doc.pushProp(l, b); afterLayerEdit()
            fxEdit(l, l.fx.lastIndex)
        }.setNegativeButton("Cancel") { _, _ -> fxDialog(l) }.show()
    }

    private fun fxEdit(l: PaintLayer, idx: Int) {
        val spec0 = l.fx.getOrNull(idx) ?: return
        val defs = Fx.params(spec0.type) ?: return
        val before = l.state()
        var cur = spec0
        fun put(s: FxSpec) { cur = s; l.fx = l.fx.toMutableList().also { it[idx] = s }; pv.redraw() }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0) }
        if (defs.isEmpty()) col.addView(TextView(this).apply { text = "No settings."; setTextColor(Theme.METAL); textSize = 12f })
        defs.forEachIndexed { k, pr ->
            col.addView(slider(pr.name, pr.lo, pr.hi, cur.p[k]) { v -> put(cur.copy(p = cur.p.toMutableList().also { it[k] = v })) }, lp(MATCH, WRAP))
        }
        col.addView(CheckBox(this).apply { text = "Enabled"; isChecked = cur.on; setTextColor(Theme.WHITE); setOnCheckedChangeListener { _, v -> put(cur.copy(on = v)) } })
        var dlg: AlertDialog? = null
        fun finish(then: () -> Unit) { pv.doc.pushProp(l, before); dlg?.dismiss(); afterLayerEdit(); then() }
        val row = FlowLayout(this)
        if (idx > 0) row.addView(chip("Earlier") { finish { val m = l.fx.toMutableList(); java.util.Collections.swap(m, idx, idx - 1); fxSet(l, m); fxDialog(l) } }, mlp(0, dp(4), dp(6), 0))
        if (idx < l.fx.lastIndex) row.addView(chip("Later") { finish { val m = l.fx.toMutableList(); java.util.Collections.swap(m, idx, idx + 1); fxSet(l, m); fxDialog(l) } }, mlp(0, dp(4), dp(6), 0))
        row.addView(chip("Remove") { dlg?.dismiss(); l.fx = before.fx; fxSet(l, before.fx.filterIndexed { i, _ -> i != idx }); fxDialog(l) }, mlp(0, dp(4), dp(6), 0))
        col.addView(row, lp(MATCH, WRAP))
        dlg = dialog().setTitle(Fx.name(spec0.type)).setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton("OK") { _, _ -> pv.doc.pushProp(l, before); afterLayerEdit(); fxDialog(l) }
            .setNegativeButton("Cancel") { _, _ -> l.restore(before); pv.redraw(); afterLayerEdit(); fxDialog(l) }
            .setOnCancelListener { l.restore(before); pv.redraw(); afterLayerEdit() }
            .show()
    }

    private fun refreshProps() {
        layerProps.removeAllViews()
        val d = pv.doc; val l = d.activeLayer()
        var before = l.state()
        layerProps.addView(slider("Opacity", 0, 100, (l.opacity * 100).roundToInt(),
            onStart = { before = l.state() },
            onStop = { d.pushProp(l, before); updateUndoState(); markChanged() }) {
            l.opacity = it / 100f; pv.redraw()
        }, lp(MATCH, WRAP))
        val row = FlowLayout(this)
        row.addView(chip("Blend: ${Blends.nameOf(l.blend)}") { blendDialog(l) }, mlp(0, dp(4), dp(6), 0))
        row.addView(chip("Clip to below: ${if (l.clip) "on" else "off"}") {
            if (d.active == 0) msg("The bottom layer has nothing below it to clip to") else editLayer(l) { clip = !clip }
        }, mlp(0, dp(4), dp(6), 0))
        row.addView(chip("Alpha lock: ${if (l.alphaLock) "on" else "off"}") { editLayer(l) { alphaLock = !alphaLock } }, mlp(0, dp(4), dp(6), 0))
        row.addView(chip("Reference: ${if (l.reference) "on" else "off"}") { d.setReference(if (l.reference) null else l); afterLayerEdit() }, mlp(0, dp(4), dp(6), 0))
        if (l.mask == null) {
            row.addView(chip("Add mask…") { maskAddDialog(l) }, mlp(0, dp(4), dp(6), 0))
        } else {
            val on = pv.maskEditing()
            row.addView(chip(if (on) "Painting: MASK" else "Painting: layer") { pv.editMask = !pv.editMask; refreshLayers(); refreshQuick() }
                .apply { if (on) { setTextColor(Theme.ON_GOLD); background = rounded(Theme.GOLD, 8) } }, mlp(0, dp(4), dp(6), 0))
            row.addView(chip("Mask…") { maskMenu(l) }, mlp(0, dp(4), dp(6), 0))
        }
        row.addView(chip(if (l.fx.isEmpty()) "Adjustments…" else "Adjustments (${l.fx.size})…") { fxDialog(l) }, mlp(0, dp(4), dp(6), 0))
        if (l.vec != null) {
            row.addView(chip("Edit vector") { editVector() }.apply { setTextColor(Theme.ON_GOLD); background = rounded(Theme.GOLD, 8) }, mlp(0, dp(4), dp(6), 0))
            row.addView(chip("Rasterize") {
                dialog().setTitle("Rasterize this vector layer?")
                    .setMessage("It becomes a normal painted layer you can paint on. It can no longer be edited as vector (you can undo this).")
                    .setPositiveButton("Rasterize") { _, _ -> if (pv.doc.rasterize(l)) afterLayerEdit() }
                    .setNegativeButton("Cancel", null).show()
            }, mlp(0, dp(4), dp(6), 0))
        }
        if (l.vb != null) {
            row.addView(chip("Edit strokes…") { vbEditDialog(l) }.apply { setTextColor(Theme.ON_GOLD); background = rounded(Theme.GOLD, 8) }, mlp(0, dp(4), dp(6), 0))
            row.addView(chip(if (pv.vbDelete) "Delete stroke: ON" else "Delete stroke: tap") {
                pv.vbDelete = !pv.vbDelete
                if (pv.vbDelete) msg("Tap a stroke to delete it. Tap this button again to stop")
                refreshLayers()
            }.apply { if (pv.vbDelete) { setTextColor(Theme.ON_GOLD); background = rounded(Theme.GOLD, 8) } }, mlp(0, dp(4), dp(6), 0))
            row.addView(chip("Rasterize") {
                dialog().setTitle("Rasterize this vector brush layer?")
                    .setMessage("It becomes a normal painted layer: the pixels stay, but the strokes can no longer be moved, resized, recoloured or deleted one by one (you can undo this).")
                    .setPositiveButton("Rasterize") { _, _ -> pv.vbDelete = false; if (pv.doc.vbRasterize(l)) afterLayerEdit() }
                    .setNegativeButton("Cancel", null).show()
            }, mlp(0, dp(4), dp(6), 0))
        } else pv.vbDelete = false
        layerProps.addView(row, lp(MATCH, WRAP))
    }

    // ---- vector brush layers ----
    /**
     * Edit all strokes of a vector brush layer with a live preview: size, rotation, position, line thickness, colour and brush.
     * The dialog sits at the bottom without dimming and fades while a slider is dragged, so the canvas stays visible.
     */
    private fun vbEditDialog(l: PaintLayer) {
        val vb = l.vb ?: return
        when {
            l.locked -> { msg("The layer is locked"); return }
            !l.visible -> { msg("The active layer is hidden"); return }
            vb.strokes.isEmpty() -> { msg("This layer has no strokes yet: draw on it with the brush"); return }
        }
        pv.vbDelete = false
        val base = ArrayList(vb.strokes)
        val session = VBPreview(pv.doc, l)
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor()
        var sc = 100; var rot = 0; var mx = 0; var my = 0; var th = 100; var useColor = false; var useBrush = false
        var gen = 0; var done = false
        var dlg: AlertDialog? = null
        var warned = false

        fun build(): List<VStroke>? {
            var list: List<VStroke> = base
            if (sc != 100 || rot != 0 || mx != 0 || my != 0) list = VBMath.transformAll(list, sc / 100f, rot.toFloat(), mx.toFloat(), my.toFloat()) ?: return null
            if (th != 100) list = VBMath.scaleSizes(list, th / 100f)
            if (useColor) list = VBMath.recolor(list, pv.color)
            if (useBrush) list = VBMath.restyle(list, pv.brush)
            return list
        }
        // Fast previews while a slider is dragged; the exact render (all strokes at full size) runs when it is released.
        val box = VBMath.bounds(base)
        val pivX = if (box != null) (box[0] + box[2]) / 2f else 0f; val pivY = if (box != null) (box[1] + box[3]) / 2f else 0f
        val lowK = (1024f / maxOf(pv.doc.w, pv.doc.h)).coerceAtMost(1f)
        var shownGen = 0
        fun request(exact: Boolean) {
            val list = build()
            if (list == null) { if (!warned) { warned = true; msg("Strokes drawn with symmetry cannot be rotated (size and move work)") }; return }
            val geometryOnly = th == 100 && !useColor && !useBrush
            val m = android.graphics.Matrix().apply {
                postTranslate(-pivX, -pivY); postScale(sc / 100f, sc / 100f); postRotate(rot.toFloat()); postTranslate(pivX + mx, pivY + my)
            }
            val g = ++gen
            exec.execute {
                if (g != gen || done) return@execute
                try {
                    // a quick preview is finished and shown even if the slider has moved on (otherwise nothing would show while dragging);
                    // only the exact render gives up when a newer request arrives
                    val stop = { done || (exact && g != gen) }
                    val bmp = when {
                        !exact && geometryOnly -> session.computeMatrix(m)
                        !exact && lowK < 0.9f -> session.computeScaled(list, lowK, stop)
                        else -> session.compute(list, stop)
                    } ?: return@execute
                    val latch = java.util.concurrent.CountDownLatch(1)
                    runOnUiThread { try { if (g > shownGen && !done) { shownGen = g; session.show(bmp); pv.refresh(null) } } finally { latch.countDown() } }
                    latch.await(600, java.util.concurrent.TimeUnit.MILLISECONDS)   // the next render must not reuse the bitmap that is being put on screen
                } catch (e: OutOfMemoryError) {
                    runOnUiThread { msg("Not enough memory for the preview") }
                }
            }
        }
        fun cancelIt() {
            if (done) return
            done = true; gen++
            exec.shutdownNow()
            session.cancel(); pv.refresh(null)
        }
        fun applyIt() {
            if (done) return
            val list = build()
            if (list == null) { msg("Strokes drawn with symmetry cannot be rotated (size and move work)"); cancelIt(); return }
            done = true; gen++
            pv.busy = true
            msg("Applying…")
            exec.execute {
                try {
                    val bmp = session.compute(list) { false }!!
                    runOnUiThread {
                        session.show(bmp); session.commit(list)
                        pv.refresh(null); pv.busy = false
                        refreshLayers(); updateUndoState(); markChanged()
                    }
                } catch (e: Throwable) {
                    runOnUiThread { session.cancel(); pv.refresh(null); pv.busy = false; msg(if (e is OutOfMemoryError) "Not enough memory" else "Could not apply") }
                } finally { exec.shutdown() }
            }
        }

        val fadeDown = { dlg?.window?.decorView?.animate()?.alpha(0.12f)?.setDuration(80)?.start(); Unit }
        val fadeUp = { dlg?.window?.decorView?.animate()?.alpha(1f)?.setDuration(120)?.start(); Unit }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(8)) }
        fun sl(label: String, min: Int, max: Int, init: Int, set: (Int) -> Unit) =
            col.addView(slider(label, min, max, init, onStart = { fadeDown() }, onStop = { fadeUp(); request(true) }) { set(it); request(false) }, lp(MATCH, WRAP))
        sl("Size %", 25, 400, 100) { sc = it }
        sl("Thickness %", 20, 400, 100) { th = it }
        sl("Rotate °", -180, 180, 0) { rot = it }
        sl("Move X", -pv.doc.w / 2, pv.doc.w / 2, 0) { mx = it }
        sl("Move Y", -pv.doc.h / 2, pv.doc.h / 2, 0) { my = it }
        col.addView(CheckBox(this).apply { text = "Use the current colour for all strokes"; setTextColor(Theme.WHITE); textSize = 12f
            setOnCheckedChangeListener { _, c -> useColor = c; request(true) } }, lp(MATCH, WRAP))
        col.addView(CheckBox(this).apply { text = "Use the current brush for all strokes"; setTextColor(Theme.WHITE); textSize = 12f
            setOnCheckedChangeListener { _, c -> useBrush = c; request(true) } }, lp(MATCH, WRAP))
        val d = dialog().setTitle("Edit strokes").setView(col)
            .setPositiveButton("Apply") { _, _ -> applyIt() }
            .setNegativeButton("Cancel") { _, _ -> cancelIt() }
            .setOnCancelListener { cancelIt() }
            .create()
        dlg = d
        d.setCanceledOnTouchOutside(false)
        d.show()
        d.window?.let { w -> w.setGravity(Gravity.BOTTOM); w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) }
    }

    // ---- layer masks ----
    private fun maskAddDialog(l: PaintLayer) {
        val sel = pv.doc.selection.active
        val items = arrayOf("Reveal all (white: everything shows)", "Hide all (black: paint to reveal)", if (sel) "From selection (selected area shows)" else "From selection (nothing is selected)")
        dialog().setTitle("Add a layer mask").setItems(items) { _, i ->
            val init = when (i) { 0 -> MaskInit.REVEAL; 1 -> MaskInit.HIDE; else -> MaskInit.SELECTION }
            if (i == 2 && !sel) { msg("Select an area first"); return@setItems }
            try {
                if (pv.doc.addMask(l, init)) { pv.editMask = true; afterLayerEdit(); refreshQuick(); msg("Mask added: paint white to show, use the eraser to hide") }
            } catch (e: OutOfMemoryError) { msg("Not enough memory to add a mask") }
        }.show()
    }

    private fun maskMenu(l: PaintLayer) {
        val items = arrayOf("Invert mask", "Reveal all", "Hide all", "Apply mask to the layer", "Delete mask")
        dialog().setTitle("Layer mask").setItems(items) { _, i ->
            try {
                val ok = when (i) {
                    0 -> pv.doc.invertMask(l)
                    1 -> pv.doc.fillMask(l, true)
                    2 -> pv.doc.fillMask(l, false)
                    3 -> { if (l.isVector) { msg("Rasterize the vector layer first"); return@setItems }; pv.doc.applyMask(l) }
                    else -> pv.doc.deleteMask(l)
                }
                if (ok) { if (pv.doc.activeLayer().mask == null) pv.editMask = false; afterLayerEdit(); refreshQuick() }
            } catch (e: OutOfMemoryError) { msg("Not enough memory") }
        }.show()
    }

    // ---- vector layers ----
    private fun editVector() {
        val l = pv.doc.activeLayer(); val v = l.vec ?: return
        VectorBridge.doc = v
        VectorBridge.beforeJson = v.toJson().toString()
        VectorBridge.layer = l
        VectorBridge.layerIndex = pv.doc.layers.indexOf(l)
        startActivity(Intent(this, MainActivity::class.java).putExtra("layerMode", true))
    }

    /** Called when the workspace is back in front: pick up what the vector editor changed. */
    private fun finishVectorEdit() {
        // After the system restarted the app the layer object is gone: find it again by its position.
        val l = (VectorBridge.layer as? PaintLayer)
            ?: (if (VectorBridge.doc != null) pv.doc.layers.getOrNull(VectorBridge.layerIndex)?.takeIf { it.vec != null } else null)
        if (l == null) { if (VectorBridge.doc != null) VectorBridge.clear(); return }
        val edited = VectorBridge.doc
        val before = VectorBridge.beforeJson
        VectorBridge.clear()
        try { java.io.File(filesDir, VectorBridge.FILE).delete() } catch (e: Throwable) { }
        if (edited != null) l.vec = edited
        if (pv.doc.layers.contains(l) && pv.doc.commitVectorEdit(l, before)) {
            pv.redraw(); refreshLayers(); updateUndoState(); markChanged()
        }
    }

    private fun importSvg(uri: Uri) {
        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Cannot open the file")
                if (bytes.size > 40 * 1024 * 1024) throw IOException("SVG file is too large")
                val objs = SvgImport.parse(String(bytes, Charsets.UTF_8), 0)
                if (objs.isEmpty()) throw IOException("No importable shapes (text, images, clips and <use> are skipped)")
                runOnUiThread {
                    val name = "SVG"
                    if (pv.doc.addVectorLayer(objs, name)) { pv.redraw(); refreshLayers(); updateUndoState(); markChanged(); msg("Imported ${objs.size} shapes as a vector layer") }
                    else msg("Layer limit reached for this canvas size")
                }
            } catch (e: OutOfMemoryError) {
                msg("Not enough memory to import this SVG")
            } catch (e: Exception) {
                msg("SVG import failed: ${e.message}")
            }
        }.start()
    }

    // ---- time-lapse ----
    private fun timelapseDialog() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0) }
        var dlg: AlertDialog? = null
        col.addView(CheckBox(this).apply {
            text = "Record while I draw"; isChecked = timelapse.enabled; setTextColor(Theme.WHITE)
            setOnCheckedChangeListener { _, v ->
                timelapse.enabled = v
                getSharedPreferences("topz_timelapse", MODE_PRIVATE).edit().putBoolean("on", v).apply()
                if (v) timelapseTick()
            }
        })
        col.addView(TextView(this).apply {
            text = "This recording: ${timelapse.frames} frame(s). Small pictures of the canvas are kept on this device only; the app keeps the last 3 recordings. Export makes an animated GIF or an MP4 video."
            setTextColor(Theme.METAL); textSize = 12f; setPadding(0, dp(6), 0, dp(8))
        })
        fun export(sec: Int) { if (timelapse.frames < 2) { msg("Draw a little more first: there are not enough frames yet"); return }; tlSeconds = sec; dlg?.dismiss(); gifExportLauncher.launch("topz-timelapse.gif" to "image/gif") }
        col.addView(chip("Export GIF - short (about 6 s)") { export(6) }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        col.addView(chip("Export GIF - standard (about 12 s)") { export(12) }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        col.addView(chip("Export GIF - long (about 25 s)") { export(25) }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        fun exportVideo(sec: Int) { if (timelapse.frames < 2) { msg("Draw a little more first: there are not enough frames yet"); return }; tlSeconds = sec; dlg?.dismiss(); mp4ExportLauncher.launch("topz-timelapse.mp4" to "video/mp4") }
        col.addView(chip("Export MP4 video - short (about 6 s)") { exportVideo(6) }, lp(MATCH, WRAP).also { it.setMargins(0, dp(10), 0, dp(2)) })
        col.addView(chip("Export MP4 video - standard (about 12 s)") { exportVideo(12) }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        col.addView(chip("Export MP4 video - long (about 25 s)") { exportVideo(25) }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        fun replay(sec: Int) {
            dlg?.dismiss()
            val steps = pv.replaySteps()
            var panel: AlertDialog? = null
            val ok = pv.startReplay(sec * 1000L) { panel?.dismiss() }
            if (!ok) return
            val pd = dialog().setTitle("Replaying your drawing").setMessage("$steps step(s) from the undo history. Nothing changes: the drawing ends exactly as it is now.")
                .setCancelable(false).setNegativeButton("Stop") { _, _ -> pv.stopReplay() }.create()
            panel = pd
            pd.show()
            pd.window?.let { w -> w.setGravity(Gravity.BOTTOM); w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) }
            if (!pv.replaying) pd.dismiss()
        }
        col.addView(TextView(this).apply {
            text = "Replay: watch your drawing being made again, step by step, from the undo history (only the steps the history still holds)."
            setTextColor(Theme.METAL); textSize = 12f; setPadding(0, dp(12), 0, dp(4))
        })
        col.addView(chip("Replay - fast (about 10 s)") { replay(10) }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        col.addView(chip("Replay - normal (about 30 s)") { replay(30) }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        col.addView(chip("Replay - slow (about 60 s)") { replay(60) }, lp(MATCH, WRAP).also { it.setMargins(0, dp(2), 0, dp(2)) })
        col.addView(chip("Clear this recording") { dlg?.dismiss(); timelapse.clearCurrent(); msg("Recording cleared") }, lp(MATCH, WRAP).also { it.setMargins(0, dp(10), 0, dp(2)) })
        dlg = dialog().setTitle("Time-lapse").setView(ScrollView(this).apply { addView(col) }).setPositiveButton("Done", null).show()
    }

    private fun exportGif(uri: Uri) {
        msg("Making the GIF…")
        val sec = tlSeconds
        Thread {
            try {
                val os = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
                val n = BufferedOutputStream(os, 65536).use { timelapse.exportGif(it, sec) }
                msg(if (n > 0) "Exported the time-lapse ($n frames)" else "Nothing to export yet")
            } catch (e: OutOfMemoryError) {
                msg("Not enough memory to export")
            } catch (e: Exception) {
                msg("Export failed: ${e.message}")
            }
        }.start()
    }

    private fun exportMp4(uri: Uri) {
        msg("Making the video…")
        val sec = tlSeconds
        Thread {
            try {
                val pfd = contentResolver.openFileDescriptor(uri, "rw") ?: throw IOException("Cannot open the file")
                val n = pfd.use { timelapse.exportMp4(it.fileDescriptor, sec) }
                msg(if (n > 0) "Exported the video ($n frames)" else "Nothing to export yet")
            } catch (e: OutOfMemoryError) {
                msg("Not enough memory to export")
            } catch (e: Exception) {
                msg("Video export failed: ${e.message ?: e.javaClass.simpleName}. The GIF export still works.")
            }
        }.start()
    }

    private fun exportPsd(uri: Uri) {
        val snap = try { pv.doc.snapshot() } catch (e: OutOfMemoryError) { msg("Not enough memory to export"); return }
        val comp = try { pv.snapshot() } catch (e: OutOfMemoryError) { snap.release(); msg("Not enough memory to export"); return }
        Thread {
            try {
                val os = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
                BufferedOutputStream(os, 65536).use { PsdFile.write(snap, comp, it) }
                msg("Exported PSD with ${snap.layers.size} layer(s)")
            } catch (e: OutOfMemoryError) {
                msg("Not enough memory to export")
            } catch (e: Exception) {
                msg("Export failed: ${e.message}")
            } finally {
                snap.release(); comp.recycle()
            }
        }.start()
    }

    private fun exportVector(uri: Uri) {
        val snap = try { pv.doc.snapshot() } catch (e: OutOfMemoryError) { msg("Not enough memory to export"); return }
        val kind = vecKind
        Thread {
            try {
                val vd = UnifiedExport.toVecDoc(snap)
                val os = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
                BufferedOutputStream(os, 65536).use {
                    if (kind == "pdf") Export.pdf(vd, it) else it.write(Export.svg(vd).toByteArray(Charsets.UTF_8))
                }
                msg("Exported ${kind.uppercase()}")
            } catch (e: OutOfMemoryError) {
                msg("Not enough memory to export")
            } catch (e: Exception) {
                msg("Export failed: ${e.message}")
            } finally {
                snap.release()
            }
        }.start()
    }

    private fun editLayer(l: PaintLayer, edit: PaintLayer.() -> Unit) {
        val before = l.state()
        l.edit()
        pv.doc.pushProp(l, before)
        afterLayerEdit()
    }

    // ---- dialogs ----
    private fun dialog(): AlertDialog.Builder = TrBuilder(this, Theme.dialogStyle())

    private fun renameDialog(l: PaintLayer) {
        val et = EditText(this).apply { setText(l.name); setTextColor(Theme.WHITE); setSingleLine() }
        dialog().setTitle("Layer name").setView(et)
            .setPositiveButton("OK") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotEmpty()) editLayer(l) { name = n }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun blendDialog(l: PaintLayer) {
        dialog().setTitle("Blend mode")
            .setItems(Blends.all.map { it.first }.toTypedArray()) { _, i -> editLayer(l) { blend = Blends.all[i].second } }
            .show()
    }

    private fun transformBar(col: LinearLayout) {
        val t = pv.transform
        if (t == null) { col.addView(TextView(this).apply { text = "Nothing is being transformed"; setTextColor(Theme.WHITE); textSize = 12f; setPadding(0, dp(10), 0, dp(10)) }); return }
        fun leave(apply: Boolean) { pv.endTransform(apply); pv.tool = Tool.BRUSH; refreshToolStates(); refreshQuick(); updateUndoState(); if (apply) markChanged() }
        val row = FlowLayout(this)
        fun add(v: View) = row.addView(v, mlp(0, dp(4), dp(6), dp(4)))
        add(chip("✓ Apply") { leave(true) }.apply { setTextColor(Theme.ON_GOLD); background = rounded(Theme.GOLD, 8) })
        add(chip("✕ Cancel") { leave(false) })
        add(chip("Flip ↔") { t.flipH = !t.flipH; pv.invalidate() })
        add(chip("Flip ↕") { t.flipV = !t.flipV; pv.invalidate() })
        add(chip("Rotate 90°") {
            var r = t.rot + 90f
            while (r > 180f) r -= 360f
            t.rot = r; pv.invalidate(); refreshQuick()
        })
        add(chip("Reset") { t.tx = 0f; t.ty = 0f; t.scale = 1f; t.rot = 0f; t.flipH = false; t.flipV = false; pv.invalidate(); refreshQuick() })
        col.addView(row, lp(MATCH, WRAP))
        col.addView(slider("Scale %", 10, 400, (t.scale * 100).roundToInt().coerceIn(10, 400)) { t.scale = it / 100f; pv.invalidate() }, lp(MATCH, WRAP))
        col.addView(slider("Rotate °", -180, 180, t.rot.roundToInt().coerceIn(-180, 180)) { t.rot = it.toFloat(); pv.invalidate() }, lp(MATCH, WRAP))
        col.addView(TextView(this).apply {
            text = if (t.hadSelection) "Drag to move the selected pixels." else "Drag to move the whole layer."
            setTextColor(Theme.METAL); textSize = 11f
        })
    }

    private class AdjParam(val label: String, val min: Int, val max: Int, val init: Int)

    private fun adjustMenu() {
        pv.endTransform(true)
        val names = arrayOf("Brightness / Contrast", "Hue / Saturation / Lightness", "Levels", "Curves", "Invert", "Blur", "Sharpen")
        dialog().setTitle(if (pv.doc.selection.active) "Adjust (selected area only)" else "Adjust the active layer").setItems(names) { _, i ->
            when (i) {
                0 -> runAdjust("Brightness / Contrast", listOf(AdjParam("Brightness", -100, 100, 0), AdjParam("Contrast", -100, 100, 0)), step = { v -> ActionStep(ActionSteps.BC, listOf(v[0], v[1])) }) { v ->
                    AdjustOp.Pixel(Adjust.brightnessContrast(v[0], v[1]))
                }
                1 -> runAdjust("Hue / Saturation / Lightness", listOf(AdjParam("Hue", -180, 180, 0), AdjParam("Saturation", -100, 100, 0), AdjParam("Lightness", -100, 100, 0)), step = { v -> ActionStep(ActionSteps.HSL, listOf(v[0], v[1], v[2])) }) { v ->
                    AdjustOp.Pixel(Adjust.hsl(v[0], v[1], v[2]))
                }
                2 -> runAdjust("Levels", listOf(AdjParam("Black", 0, 254, 0), AdjParam("White", 1, 255, 255), AdjParam("Gamma %", 10, 300, 100)), step = { v -> ActionStep(ActionSteps.LEVELS, listOf(v[0], v[1], v[2])) }) { v ->
                    AdjustOp.Pixel(Adjust.levels(v[0], v[1], v[2]))
                }
                3 -> curvesAdjust()
                4 -> runAdjust("Invert colours", emptyList(), step = { ActionStep(ActionSteps.INVERT) }) { AdjustOp.Pixel(Adjust.invert()) }
                5 -> runAdjust("Blur", listOf(AdjParam("Radius", 1, 100, 8)), step = { v -> ActionStep(ActionSteps.BLUR, listOf(v[0])) }) { v -> AdjustOp.Blur(v[0], false, 0f) }
                else -> runAdjust("Sharpen", listOf(AdjParam("Radius", 1, 50, 4), AdjParam("Amount %", 10, 300, 100)), step = { v -> ActionStep(ActionSteps.SHARPEN, listOf(v[0], v[1])) }) { v -> AdjustOp.Blur(v[0], true, v[1] / 100f) }
            }
        }.show()
    }

    /**
     * Live-preview an adjustment on the active layer. While a slider is being dragged the dialog fades almost
     * completely so the picture can be seen. The work runs on a background thread; Apply keeps the result as
     * one undo step, Cancel restores the layer.
     */
    private fun curvesAdjust() {
        val cv = CurveView(this)
        runAdjust("Curves", emptyList(), extra = { fade, changed ->
            cv.onTouch = { down -> fade(down) }
            cv.onChange = { changed() }
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val chans = arrayOf("RGB", "Red", "Green", "Blue")
            val chips = ArrayList<TextView>()
            fun mark() { chips.forEachIndexed { i, c -> c.setTextColor(if (i == cv.channel) Theme.ON_GOLD else Theme.WHITE); c.background = rounded(if (i == cv.channel) Theme.GOLD else Theme.MED_GRAY, 8) } }
            val row = FlowLayout(this)
            chans.forEachIndexed { i, n -> row.addView(chip(n) { cv.channel = i; mark() }.also { chips.add(it) }, mlp(0, dp(4), dp(6), 0)) }
            row.addView(chip("Reset") { cv.reset() }, mlp(0, dp(4), dp(6), 0))
            mark()
            box.addView(row, lp(MATCH, WRAP))
            box.addView(cv, lp(MATCH, WRAP).also { it.setMargins(0, dp(6), 0, 0) })
            box.addView(TextView(this).apply { text = "Touch to add a point, drag to bend. Drag a point out of the box to remove it."; setTextColor(Theme.METAL); textSize = 11f })
            box
        }, step = { ActionSteps.curves(cv.luts().toList()) }) { _ ->
            val ls = cv.luts()
            AdjustOp.Pixel(Adjust.curves(ls[0], ls[1], ls[2], ls[3]))
        }
    }

    private fun runAdjust(title: String, params: List<AdjParam>, extra: ((fade: (Boolean) -> Unit, changed: () -> Unit) -> View)? = null, step: ((IntArray) -> ActionStep)? = null, make: (IntArray) -> AdjustOp) {
        val l = pv.doc.activeLayer()
        val why = when {
            pv.maskEditing() -> "You are editing the mask: tap the layer thumbnail first to adjust the layer"
            l.isVector -> "Rasterize the vector layer first"
            !l.visible -> "The active layer is hidden"
            l.locked -> "The active layer is locked"
            else -> null
        }
        if (why != null) { msg(why); return }
        if ((title == "Blur" || title == "Sharpen") && l.alphaLock) { msg("Turn alpha lock off to use this filter"); return }
        val session = try { AdjustSession(pv.doc, l) } catch (e: OutOfMemoryError) { msg("Not enough memory"); return }
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor()
        val values = IntArray(params.size) { params[it].init }
        var gen = 0
        var done = false
        var dlg: AlertDialog? = null

        fun request() {
            val g = ++gen
            val op = make(values)
            exec.execute {
                if (g != gen || done) return@execute
                try {
                    val r = session.compute(op, true)
                    runOnUiThread { if (g == gen && !done) { session.show(r); pv.refresh(null) } }
                } catch (e: OutOfMemoryError) {
                    runOnUiThread { msg("Not enough memory for the preview") }
                } catch (e: IllegalStateException) {
                    runOnUiThread { msg(e.message ?: "Could not preview") }
                }
            }
        }
        fun cancelIt() {
            if (done) return
            done = true; gen++
            exec.shutdownNow()
            session.cancel(); pv.refresh(null)
        }
        fun applyIt() {
            if (done) return
            done = true; gen++
            val op = make(values)
            pv.busy = true
            msg("Applying…")
            exec.execute {
                try {
                    val r = session.compute(op, false)
                    runOnUiThread {
                        session.show(r)
                        val e = session.commit()
                        if (e != null) { pv.doc.history.push(e); updateUndoState(); markChanged(); step?.let { actions.recordStep(it(values)) } }
                        pv.refresh(null); pv.busy = false
                    }
                } catch (e: Throwable) {
                    runOnUiThread { session.cancel(); pv.refresh(null); pv.busy = false; msg(if (e is OutOfMemoryError) "Not enough memory" else (e.message ?: "Could not apply")) }
                } finally {
                    exec.shutdown()
                }
            }
        }

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(8)) }
        params.forEachIndexed { i, p ->
            col.addView(slider(p.label, p.min, p.max, p.init,
                onStart = { dlg?.window?.decorView?.animate()?.alpha(0.12f)?.setDuration(80)?.start() },
                onStop = { dlg?.window?.decorView?.animate()?.alpha(1f)?.setDuration(120)?.start() }) { values[i] = it; request() }, lp(MATCH, WRAP))
        }
        extra?.let { ex ->
            col.addView(ex({ down -> dlg?.window?.decorView?.animate()?.alpha(if (down) 0.12f else 1f)?.setDuration(if (down) 80 else 120)?.start() }, { request() }), lp(MATCH, WRAP))
        }
        if (pv.doc.selection.active) col.addView(TextView(this).apply { text = "Only the selected area is changed."; setTextColor(Theme.METAL); textSize = 12f })
        dlg = dialog().setTitle(title).setView(col)
            .setPositiveButton("Apply") { _, _ -> applyIt() }
            .setNegativeButton("Cancel") { _, _ -> cancelIt() }
            .setOnCancelListener { cancelIt() }
            .create()
        dlg.window?.setDimAmount(0f)
        dlg.window?.setGravity(Gravity.BOTTOM)
        dlg.show()
        request()
    }

    private fun selectBar(col: LinearLayout) {
        val row = FlowLayout(this)
        fun add(v: View) = row.addView(v, mlp(0, dp(4), dp(6), dp(4)))
        add(chip("Shape: " + when (pv.selShape) {
            SelShape.RECT -> "Rectangle"; SelShape.ELLIPSE -> "Ellipse"; SelShape.LASSO -> "Lasso"; SelShape.WAND -> "Wand"
        }) {
            val all = SelShape.values()
            pv.selShape = all[(pv.selShape.ordinal + 1) % all.size]; refreshQuick()
        })
        add(chip("Mode: " + when (pv.selMode) {
            Selection.Mode.REPLACE -> "New"; Selection.Mode.ADD -> "Add"; Selection.Mode.SUBTRACT -> "Subtract"
        }) {
            val all = Selection.Mode.values()
            pv.selMode = all[(pv.selMode.ordinal + 1) % all.size]; refreshQuick()
        })
        add(chip("All") { pv.selectAll() })
        add(chip("None") { pv.selectNone() })
        add(chip("Invert") { pv.invertSelection() })
        add(chip("Select subject") { subject.start() })
        if (subject.hasResult) add(chip("Refine subject…") { subject.refine() })
        add(chip("Clear pixels") { pv.clearSelected() })
        col.addView(row, lp(MATCH, WRAP))
        if (pv.selShape == SelShape.WAND) {
            col.addView(slider("Tolerance", 0, 128, pv.fillTolerance) { pv.fillTolerance = it }, lp(MATCH, WRAP))
            fillOptions(col)
        }
    }

    /** Sample source and expand for the fill bucket and the magic wand. */
    private fun fillOptions(col: LinearLayout) {
        val row = FlowLayout(this)
        val samples = FillSample.values()
        row.addView(chip("Sample: " + samples[pv.fillSample.ordinal].label) {
            pv.fillSample = samples[(pv.fillSample.ordinal + 1) % samples.size]; refreshQuick()
        }, mlp(0, dp(4), dp(6), dp(4)))
        val ex = listOf(0, 1, 2, 3, 4, 6, 8)
        row.addView(chip("Expand: " + pv.fillExpand + " px") {
            pv.fillExpand = ex[(ex.indexOf(pv.fillExpand).coerceAtLeast(0) + 1) % ex.size]; refreshQuick()
        }, mlp(0, dp(4), dp(6), dp(4)))
        col.addView(row, lp(MATCH, WRAP))
    }

    private fun saveBrushes() {
        try { BrushLibrary.saveUser(brushFile) } catch (e: Exception) { msg("Could not save your brushes: ${e.message}") }
    }

    private fun useBrush(b: Brush) {
        pv.brush = b.copy(builtIn = false)
        pv.tool = if (b.smudge) Tool.SMUDGE else Tool.BRUSH
        refreshToolStates(); refreshQuick()
    }

    private fun nameDialog(title: String, initial: String, ok: (String) -> Unit) {
        val et = EditText(this).apply { setText(initial); setTextColor(Theme.WHITE); setSingleLine() }
        dialog().setTitle(title).setView(et)
            .setPositiveButton("OK") { _, _ -> val n = et.text.toString().trim(); if (n.isNotEmpty()) ok(n.take(40)) }
            .setNegativeButton("Cancel", null).show()
    }

    /** The brush library shows one group at a time (there is no "All" list: it made the app slow with many brushes). */
    private var libCategory = ""
    private var libLimit = 24
    private var libLastCat = ""
    private fun firstCategory() = BrushLibrary.builtInCategories.firstOrNull() ?: BrushGroups.DEFAULT
    /** Group being exported by the next export (null = all custom brushes). */
    private var exportGroup: String? = null

    private fun isUserGroup(c: String) = BrushLibrary.userGroups().any { it.equals(c, true) }

    /** Pick a group (or create one) and run [done] with its name. */
    private fun groupPicker(title: String, current: String?, done: (String) -> Unit) {
        val groups = BrushLibrary.userGroups()
        val items = (groups.map { it + " (" + BrushLibrary.brushesIn(it).size + ")" + if (it.equals(current, true)) "  ✓" else "" } + "＋ New group…").toTypedArray()
        dialog().setTitle(title).setItems(items) { _, i ->
            if (i < groups.size) done(groups[i])
            else nameDialog("New group", "") { n ->
                val err = BrushLibrary.addGroup(n)
                if (err != null) msg(err) else { saveBrushes(); done(BrushGroups.clean(n)) }
            }
        }.show()
    }

    private fun brushLibraryDialog() {
        var dlg: AlertDialog? = null
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8)) }
        col.addView(TextView(this).apply { text = "Current: ${pv.brush.name}"; setTextColor(Theme.METAL); textSize = 13f })
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val manage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun fill() {
            list.removeAllViews()
            if (libCategory.isEmpty() || (BrushLibrary.categories.none { it == libCategory } && !isUserGroup(libCategory))) libCategory = firstCategory()
            if (libLastCat != libCategory) { libLastCat = libCategory; libLimit = 24 }
            val all = BrushLibrary.presets.filter { it.category.equals(libCategory, true) }
            val shown = all.take(libLimit)
            manage.removeAllViews()
            if (isUserGroup(libCategory)) {
                val g = libCategory
                manage.addView(TextView(this).apply { text = "Group: ${g.replace('_', ' ')} — ${BrushLibrary.brushesIn(g).size} brush(es)"; setTextColor(Theme.METAL); textSize = 12f }, lp(MATCH, WRAP))
                val mrow = FlowLayout(this)
                if (!g.equals(BrushGroups.DEFAULT, true)) {
                    mrow.addView(chip("Rename group") {
                        nameDialog("Rename group", g) { n ->
                            val err = BrushLibrary.renameGroup(g, n)
                            if (err != null) msg(err) else { libCategory = BrushGroups.clean(n); saveBrushes(); dlg?.dismiss(); brushLibraryDialog() }
                        }
                    }, mlp(0, dp(4), dp(6), 0))
                    mrow.addView(chip("Delete group") {
                        val n = BrushLibrary.brushesIn(g).size
                        if (n == 0) { BrushLibrary.deleteGroup(g, false); libCategory = firstCategory(); saveBrushes(); dlg?.dismiss(); brushLibraryDialog() }
                        else dialog().setTitle("Delete \"$g\"?").setMessage("The group has $n brush(es).")
                            .setPositiveButton("Move to Custom") { _, _ -> BrushLibrary.deleteGroup(g, false); libCategory = firstCategory(); saveBrushes(); dlg?.dismiss(); brushLibraryDialog() }
                            .setNeutralButton("Delete brushes too") { _, _ -> BrushLibrary.deleteGroup(g, true); libCategory = firstCategory(); saveBrushes(); dlg?.dismiss(); brushLibraryDialog() }
                            .setNegativeButton("Cancel", null).show()
                    }, mlp(0, dp(4), dp(6), 0))
                }
                mrow.addView(chip("Export group…") {
                    if (BrushLibrary.brushesIn(g).isEmpty()) msg("This group is empty")
                    else { exportGroup = g; dlg?.dismiss(); brushExportLauncher.launch("topz-" + g.replace(Regex("[^A-Za-z0-9_-]+"), "_") + ".topzbrush" to "application/octet-stream") }
                }, mlp(0, dp(4), dp(6), 0))
                manage.addView(mrow, lp(MATCH, WRAP))
            }
            if (shown.isEmpty()) list.addView(TextView(this).apply { text = "No brushes here"; setTextColor(Theme.WHITE); setPadding(0, dp(12), 0, dp(12)) })
            for (b in shown) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = rounded(Theme.DARK_GRAY, 8); setPadding(dp(6), dp(4), dp(6), dp(4))
                }
                val prev = ImageView(this).apply {
                    setBackgroundColor(0xFFF5F5F5.toInt())
                    try { setImageBitmap(BrushPreview.render(b, 240, 60, 0xFF111111.toInt())) } catch (e: Exception) { }
                }
                row.addView(prev, lp(dp(120), dp(36)))
                row.addView(TextView(this).apply {
                    text = b.name + if (!b.builtIn) " ★" else ""
                    tag = "user"; setTextColor(Theme.WHITE); textSize = 13f; setPadding(dp(10), 0, 0, 0)
                }, lp(0, WRAP, 1f))
                if (!b.builtIn) row.addView(chip("Move") {
                    groupPicker("Move \"${b.name}\" to", b.category) { g -> BrushLibrary.moveToGroup(b, g); saveBrushes(); dlg?.dismiss(); brushLibraryDialog() }
                }, mlp(dp(6), 0, 0, 0))
                row.addView(chip("Tune") { useBrush(b); dlg?.dismiss(); brushEditor() }, mlp(dp(6), 0, 0, 0))
                row.setOnClickListener { useBrush(b); dlg?.dismiss() }
                if (!b.builtIn) row.setOnLongClickListener { customBrushMenu(b) { dlg?.dismiss(); brushLibraryDialog() }; true }
                else row.setOnLongClickListener {
                    dialog().setTitle(b.name).setItems(arrayOf("Duplicate to Custom")) { _, _ ->
                        val c = BrushLibrary.duplicate(b); saveBrushes(); msg("Created \"${c.name}\""); dlg?.dismiss(); brushLibraryDialog()
                    }.show(); true
                }
                list.addView(row, lp(MATCH, WRAP).also { it.setMargins(0, dp(3), 0, 0) })
            }
            if (all.size > shown.size) list.addView(chip("Show 24 more (" + (all.size - shown.size) + " left)") { libLimit += 24; fill() }, lp(WRAP, WRAP).also { it.setMargins(0, dp(8), 0, 0) })
        }
        // Categories: one scrolling row for the built-in ones (+ Custom), and one button for all the imported / own groups,
        // so a long list of imported sets no longer pushes the brushes off the screen.
        val tabViews = LinkedHashMap<String, TextView>()
        val others = BrushLibrary.userGroups().filter { !it.equals(BrushGroups.DEFAULT, true) }
        val groupBtn = chip("") { }
        fun groupLabel() = if (others.any { it.equals(libCategory, true) }) "Group: " + libCategory.replace('_', ' ') + " ▾" else "Imported sets and my groups (" + others.size + ") ▾"
        fun markTabs() {
            for ((k, v) in tabViews) {
                val on = k.equals(libCategory, true)
                v.setTextColor(if (on) Theme.ON_GOLD else Theme.METAL); v.background = rounded(if (on) Theme.GOLD else Theme.MED_GRAY, 8)
            }
            val g = others.any { it.equals(libCategory, true) }
            groupBtn.text = Lang.tr(groupLabel())
            groupBtn.setTextColor(if (g) Theme.ON_GOLD else Theme.METAL); groupBtn.background = rounded(if (g) Theme.GOLD else Theme.MED_GRAY, 8)
        }
        val scrollRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val builtTabs = BrushLibrary.builtInCategories + BrushLibrary.userGroups().filter { it.equals(BrushGroups.DEFAULT, true) }
        for (c in builtTabs) {
            val label = if (isUserGroup(c)) c + " (" + BrushLibrary.brushesIn(c).size + ")" else c
            val v = chip(label) { libCategory = c; fill(); markTabs() }
            tabViews[c] = v
            scrollRow.addView(v, mlp(0, dp(4), dp(6), 0))
        }
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength(dp(28)); overScrollMode = View.OVER_SCROLL_NEVER
            addView(scrollRow)
        }, lp(MATCH, WRAP))
        if (others.isNotEmpty()) {
            groupBtn.setOnClickListener {
                val names = others.map { it.replace('_', ' ') + " (" + BrushLibrary.brushesIn(it).size + ")" }.toTypedArray()
                dialog().setTitle("Brush groups").setItems(names) { _, i -> libCategory = others[i]; fill(); markTabs() }.setNegativeButton("Cancel", null).show()
            }
            col.addView(groupBtn, lp(MATCH, WRAP).also { it.setMargins(0, dp(6), 0, 0) })
        }
        markTabs()
        col.addView(manage, lp(MATCH, WRAP))
        col.addView(list, lp(MATCH, WRAP).also { it.setMargins(0, dp(8), 0, 0) })
        val acts = FlowLayout(this)
        acts.addView(chip("New brush…") {
            nameDialog("New brush", "My brush") { n ->
                val g = if (isUserGroup(libCategory)) libCategory else BrushGroups.DEFAULT
                // a plain round brush to build on; the editor opens at once and keeps the changes in this library entry
                val nb = BrushLibrary.addUser(Brush(name = n, category = g, size = 12f, hardness = 0.9f, spacing = 0.06f, smoothing = 0.2f))
                saveBrushes(); useBrush(nb); newBrushRef = nb
                dlg?.dismiss(); brushEditor()
            }
        }, mlp(0, dp(10), dp(6), 0))
        acts.addView(chip("Edit current") { dlg?.dismiss(); brushEditor() }, mlp(0, dp(10), dp(6), 0))
        acts.addView(chip("Save current as…") {
            nameDialog("Save brush as", pv.brush.name) { n ->
                val g = if (isUserGroup(libCategory)) libCategory else BrushGroups.DEFAULT
                BrushLibrary.addUser(pv.brush.copy(name = n, category = g)); saveBrushes()
                msg("Saved to $g"); dlg?.dismiss(); brushLibraryDialog()
            }
        }, mlp(0, dp(10), dp(6), 0))
        acts.addView(chip("New group…") {
            nameDialog("New group", "") { n ->
                val err = BrushLibrary.addGroup(n)
                if (err != null) msg(err) else { libCategory = BrushGroups.clean(n); saveBrushes(); dlg?.dismiss(); brushLibraryDialog() }
            }
        }, mlp(0, dp(10), dp(6), 0))
        acts.addView(chip("Import…") { dlg?.dismiss(); brushImportLauncher.launch(arrayOf("*/*")) }, mlp(0, dp(10), dp(6), 0))
        acts.addView(chip("Export custom…") {
            if (BrushLibrary.user.isEmpty()) msg("You have no custom brushes yet")
            else { exportGroup = null; dlg?.dismiss(); brushExportLauncher.launch("topz-brushes.topzbrush" to "application/octet-stream") }
        }, mlp(0, dp(10), dp(6), 0))
        col.addView(acts, lp(MATCH, WRAP))
        fill()
        dlg = dialog().setTitle("Brush library").setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton("Close", null).create()
        dlg.show()
    }

    private fun customBrushMenu(b: Brush, after: () -> Unit) {
        dialog().setTitle(b.name).setItems(arrayOf("Rename", "Duplicate", "Move to group…", "Delete")) { _, i ->
            when (i) {
                0 -> nameDialog("Brush name", b.name) { n -> b.name = BrushLibrary.uniqueName(n); saveBrushes(); after() }
                1 -> { val c = BrushLibrary.duplicate(b); c.category = b.category; saveBrushes(); after() }
                2 -> groupPicker("Move to", b.category) { g -> BrushLibrary.moveToGroup(b, g); saveBrushes(); after() }
                else -> { BrushLibrary.delete(b); saveBrushes(); after() }
            }
        }.show()
    }

    /**
     * Brush editor: the preview and the "tuner" are pinned at the top, every setting below is its own button.
     * Tap a button to tune that setting (slider, -, +, Reset); the preview redraws while you slide.
     */
    private fun brushEditor() {
        val b = pv.brush
        class Setting(val label: String, val lo: Int, val hi: Int, val get: () -> Int, val set: (Int) -> Unit, val unit: String = "") {
            val start = get()
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(4)) }
        val prev = ImageView(this).apply { setBackgroundColor(0xFFF5F5F5.toInt()) }
        fun upd() { try { prev.setImageBitmap(BrushPreview.render(b, 360, 90, pv.color or 0xFF000000.toInt())) } catch (e: Exception) { } }
        root.addView(TextView(this).apply { text = "Editing: ${b.name}"; setTextColor(Theme.METAL); textSize = 13f })
        root.addView(prev, lp(MATCH, dp(72)).also { it.setMargins(0, dp(6), 0, dp(4)) })
        val tuner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = rounded(Theme.DARK_GRAY, 8); setPadding(dp(8), dp(6), dp(8), dp(6)) }
        root.addView(tuner, lp(MATCH, WRAP).also { it.setMargins(0, 0, 0, dp(4)) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(col) }, lp(MATCH, (resources.displayMetrics.heightPixels * 0.34f).toInt()))

        val chips = ArrayList<Pair<Setting, TextView>>()
        var selected: Setting? = null
        fun styleChips() {
            for ((st, c) in chips) {
                val on = st === selected
                c.text = "${st.label}  ${st.get()}${st.unit}"
                c.setTextColor(if (on) Theme.ON_GOLD else Theme.WHITE)
                c.background = rounded(if (on) Theme.GOLD else Theme.MED_GRAY, 8)
            }
        }
        fun select(st: Setting?) {
            selected = st
            tuner.removeAllViews()
            if (st == null) {
                tuner.addView(TextView(this).apply { text = "Tap a setting below to tune it. The preview updates while you slide."; setTextColor(Theme.METAL); textSize = 12f })
            } else {
                tuner.addView(slider(st.label, st.lo, st.hi, st.get().coerceIn(st.lo, st.hi)) { v -> st.set(v); upd(); styleChips() }, lp(MATCH, WRAP))
                val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                fun step(d: Int) { st.set((st.get() + d).coerceIn(st.lo, st.hi)); upd(); select(st) }
                bar.addView(chip("  -  ") { step(-1) }, mlp(0, dp(4), dp(8), 0))
                bar.addView(chip("  +  ") { step(1) }, mlp(0, dp(4), dp(8), 0))
                bar.addView(chip("Reset") { st.set(st.start); upd(); select(st) }, mlp(0, dp(4), dp(8), 0))
                tuner.addView(bar, lp(WRAP, WRAP))
            }
            styleChips()
        }
        fun num(label: String, lo: Int, hi: Int, get: () -> Int, set: (Int) -> Unit, unit: String = "") = Setting(label, lo, hi, get, set, unit)
        fun pct(label: String, get: () -> Float, set: (Float) -> Unit, lo: Int = 0, hi: Int = 100) =
            Setting(label, lo, hi, { (get() * 100).roundToInt() }, { v -> set(v / 100f) }, "%")
        fun tg(label: String, get: () -> Boolean, set: (Boolean) -> Unit) = toggle(label, get, { v -> set(v); upd() })
        fun group(title: String, vararg items: Any) {
            col.addView(TextView(this).apply {
                text = title; setTextColor(Theme.GOLD); textSize = 12f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(10), 0, dp(2))
            })
            val f = FlowLayout(this)
            for (x in items) {
                val v: View = when (x) {
                    is Setting -> chip("") { select(x) }.also { chips.add(x to it) }
                    is View -> x
                    else -> continue
                }
                f.addView(v, mlp(0, dp(6), dp(6), 0))
            }
            col.addView(f, lp(MATCH, WRAP))
        }

        // custom tip / grain pictures
        var tipSrc: Bitmap? = null; var tipMode = TipStore.Mode.DARK; var tipInv = false
        var grSrc: Bitmap? = null; var grMode = TipStore.Mode.DARK; var grInv = false
        fun modeName(m: TipStore.Mode) = when (m) { TipStore.Mode.DARK -> "dark ink"; TipStore.Mode.LIGHT -> "light areas"; TipStore.Mode.ALPHA -> "transparency" }
        fun nextMode(m: TipStore.Mode) = when (m) { TipStore.Mode.DARK -> TipStore.Mode.LIGHT; TipStore.Mode.LIGHT -> TipStore.Mode.ALPHA; TipStore.Mode.ALPHA -> TipStore.Mode.DARK }
        lateinit var tipInfo: TextView
        lateinit var tipModeChip: TextView
        lateinit var gb: TextView
        lateinit var grModeChip: TextView
        fun applyTip() {
            val src = tipSrc ?: return
            try { b.tipId = TipStore.put(TipStore.convert(src, tipMode, tipInv, TipStore.MAX_TIP, true)) }
            catch (e: Exception) { msg("Could not use this picture: ${e.message}") }
            upd()
        }
        fun applyGrain() {
            val src = grSrc ?: return
            try {
                b.grainId = TipStore.put(TipStore.convertGrain(src, grMode, grInv))
                b.grain = GrainKind.CUSTOM; gb.text = "Texture: custom"
            } catch (e: Exception) { msg("Could not use this picture: ${e.message}") }
            upd()
        }
        fun pickPicture(done: (Bitmap) -> Unit) {
            imagePick = { uri ->
                Thread {
                    try {
                        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Cannot open the file")
                        if (bytes.size > 40 * 1024 * 1024) throw IOException("Picture is too large")
                        val bmp = ImageIO.decode(bytes, 512) ?: throw IOException("Unsupported picture")
                        runOnUiThread { done(bmp) }
                    } catch (e: Exception) { msg("Could not open the picture: ${e.message}") }
                }.start()
            }
            brushImageLauncher.launch(arrayOf("image/*"))
        }
        tipInfo = TextView(this).apply { setTextColor(Theme.METAL); textSize = 12f; text = if (b.tipId != null) "Custom tip active" else "Round tip" }
        tipModeChip = chip("Use: ${modeName(tipMode)}") { tipMode = nextMode(tipMode); tipModeChip.text = "Use: ${modeName(tipMode)}"; applyTip() }
        gb = chip("Texture: ${b.grain.name.lowercase()}") {
            val all = GrainKind.values()
            var n = (b.grain.ordinal + 1) % all.size
            if (all[n] == GrainKind.CUSTOM && b.grainId == null) n = (n + 1) % all.size
            b.grain = all[n]; gb.text = "Texture: ${b.grain.name.lowercase()}"; upd()
        }
        grModeChip = chip("Use: ${modeName(grMode)}") { grMode = nextMode(grMode); grModeChip.text = "Use: ${modeName(grMode)}"; applyGrain() }

        group("STROKE",
            num("Size", 1, 500, { b.size.roundToInt() }, { v -> b.size = v.toFloat() }, " px"),
            pct("Opacity", { b.opacity }, { v -> b.opacity = v }, 1),
            pct("Flow", { b.flow }, { v -> b.flow = v }, 1),
            pct("Spacing", { b.spacing }, { v -> b.spacing = v }, 1, 300),
            pct("Smooth", { b.smoothing }, { v -> b.smoothing = v }, 0, 92),
            pct("Streamline", { b.streamline }, { v -> b.streamline = v }, 0, 90),
            pct("Taper start", { b.taperStart }, { v -> b.taperStart = v }),
            pct("Taper end", { b.taperEnd }, { v -> b.taperEnd = v }))
        group("TIP (shape from a picture)",
            chip("Pick tip picture…") { pickPicture { bmp -> tipSrc = bmp; applyTip(); tipInfo.text = "Custom tip active" } },
            tipModeChip,
            tg("Invert", { tipInv }, { v -> tipInv = v; applyTip() }),
            chip("Round tip") { b.tipId = null; tipSrc = null; tipInfo.text = "Round tip"; upd() })
        col.addView(tipInfo)
        group("SHAPE",
            pct("Hardness", { b.hardness }, { v -> b.hardness = v }),
            pct("Roundness", { b.roundness }, { v -> b.roundness = v }, 5),
            num("Angle", -180, 180, { b.angle.roundToInt() }, { v -> b.angle = v.toFloat() }, "°"),
            pct("Scatter", { b.scatter }, { v -> b.scatter = v }, 0, 200),
            pct("Size jitter", { b.sizeJitter }, { v -> b.sizeJitter = v }),
            pct("Angle jitter", { b.angleJitter }, { v -> b.angleJitter = v }),
            pct("Opacity jitter", { b.opacityJitter }, { v -> b.opacityJitter = v }),
            tg("Follow stroke", { b.angleFollow }, { v -> b.angleFollow = v }),
            tg("Pixel", { b.pixel }, { v -> b.pixel = v }))
        group("GRAIN",
            gb,
            tg("Random offset", { b.grainRandom }, { v -> b.grainRandom = v }),
            pct("Depth", { b.grainStrength }, { v -> b.grainStrength = v }),
            num("Scale", 25, 800, { (b.grainScale * 100).roundToInt() }, { v -> b.grainScale = v / 100f }, "%"),
            num("Grain angle", -180, 180, { b.grainAngle.roundToInt() }, { v -> b.grainAngle = v.toFloat() }, "°"),
            chip("Pick grain picture…") { pickPicture { bmp -> grSrc = bmp; applyGrain(); if (b.grainStrength < 0.3f) b.grainStrength = 0.7f; upd(); styleChips() } },
            grModeChip,
            tg("Invert", { grInv }, { v -> grInv = v; applyGrain() }))
        group("DYNAMICS (pressure / stylus)",
            tg("Pressure size", { b.pressureSize }, { v -> b.pressureSize = v }),
            tg("Pressure opacity", { b.pressureOpacity }, { v -> b.pressureOpacity = v }),
            pct("Min size", { b.minSize }, { v -> b.minSize = v }),
            num("Pressure curve", 30, 300, { (b.pressureCurve * 100).roundToInt() }, { v -> b.pressureCurve = v / 100f }, "%"),
            pct("Tilt", { b.tilt }, { v -> b.tilt = v }))
        group("WET",
            pct("Colour mix", { b.mix }, { v -> b.mix = v }))

        select(null)
        upd()
        dialog().setTitle("Brush settings").setView(root)
            .setPositiveButton("OK", null)
            .setNeutralButton("Save as…") { _, _ ->
                nameDialog("Save brush as", b.name) { n ->
                    BrushLibrary.addUser(b.copy(name = n, category = "Custom")); saveBrushes(); msg("Saved to Custom")
                }
            }
            .setOnDismissListener {
                // a brush made with "New brush…": keep what was changed in its library entry
                newBrushRef?.let { r ->
                    val i = BrushLibrary.user.indexOfFirst { it === r }
                    if (i >= 0) { BrushLibrary.user[i] = pv.brush.copy(name = r.name, category = r.category, builtIn = false, eraser = false); saveBrushes() }
                }
                newBrushRef = null
                refreshQuick()
            }
            .show()
    }

    /** The library entry of a brush that was just made with "New brush…" (its editor saves into it when closed). */
    private var newBrushRef: Brush? = null

    private fun importBrushes(uri: Uri) {
        Thread {
            var tmp: File? = null
            try {
                val base = (uri.lastPathSegment ?: "Imported").substringAfterLast('/').substringAfterLast(':').substringBeforeLast('.').ifBlank { "Imported" }
                var note = ""
                var fromForeign = true
                val list: List<Brush> = contentResolver.openInputStream(uri)?.use { ins ->
                    val bi = BufferedInputStream(ins, 65536)
                    bi.mark(16)
                    val head = ByteArray(16); var n = 0
                    while (n < 16) { val r = bi.read(head, n, 16 - n); if (r < 0) break; n += r }
                    bi.reset()
                    if (n >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
                        // Procreate: copy to a temporary file so a big brush set never has to fit in memory
                        val f = File(cacheDir, "brush-import.zip"); tmp = f
                        var total = 0L
                        f.outputStream().use { o ->
                            val buf = ByteArray(65536)
                            while (true) { val r = bi.read(buf); if (r < 0) break; total += r; if (total > 1_500_000_000L) throw IOException("File is too large"); o.write(buf, 0, r) }
                        }
                        val res = BrushImporter.fromProcreate(f, base)
                        note = res.note
                        res.brushes
                    } else {
                        val bytes = bi.readBytes()
                        if (bytes.size > 80 * 1024 * 1024) throw IOException("File is too large")
                        when (BrushImporter.sniff(bytes)) {
                            BrushImporter.Kind.TOPZ -> { fromForeign = false; BrushLibrary.fromJson(String(bytes, Charsets.UTF_8)) }
                            BrushImporter.Kind.ABR -> BrushImporter.fromAbr(bytes, base)
                            BrushImporter.Kind.PROCREATE -> emptyList()
                        }
                    }
                } ?: throw IOException("Cannot open the file")
                runOnUiThread {
                    // Procreate / ABR sets get their own group named after the file; Topz files keep their groups
                    val foreign = list.isNotEmpty() && list.all { it.category.equals("Custom", true) || BrushLibrary.categories.any { c -> c.equals(it.category, true) } } && fromForeign
                    var where = "Custom"
                    val toAdd = if (foreign) {
                        where = BrushGroups.unique(base, BrushLibrary.userGroups(), BrushLibrary.categories)
                        BrushLibrary.groups.add(where)
                        list.map { it.copy(category = where) }
                    } else BrushLibrary.adoptGroups(list)
                    for (b in toAdd) BrushLibrary.addUser(b)
                    saveBrushes()
                    longMsg(if (list.isEmpty()) "No brushes found in this file" else "Imported ${list.size} brush(es) into " + (if (foreign) "group \"$where\"" else "your groups") + if (note.isNotEmpty()) ". Note: $note" else "")
                }
            } catch (e: OutOfMemoryError) {
                longMsg("Not enough memory to import this brush file")
            } catch (e: Exception) {
                longMsg("Import failed: ${e.message}")
            } finally {
                tmp?.delete()
            }
        }.start()
    }

    private fun exportBrushes(uri: Uri) {
        val g = exportGroup; exportGroup = null
        val text = if (g == null) BrushLibrary.toJson(BrushLibrary.user.toList(), true, BrushLibrary.groups.toList())
                   else BrushLibrary.toJson(BrushLibrary.brushesIn(g), true, listOf(g))
        Thread {
            try {
                val os = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
                os.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                msg(if (g == null) "Exported custom brushes" else "Exported group \"$g\"")
            } catch (e: Exception) {
                msg("Export failed: ${e.message}")
            }
        }.start()
    }

    private fun recentColors(): List<Int> =
        (prefs.getString("recent", "") ?: "").split(",").mapNotNull { it.toLongOrNull(16)?.toInt() }.take(12)

    private fun rememberColor(c: Int) {
        val l = listOf(c) + recentColors().filter { it != c }
        prefs.edit().putString("recent", l.take(12).joinToString(",") { Integer.toHexString(it) }).apply()
    }

    /** The second ("back") colour: swapped with the front colour in the colour picker. Kept between sessions. */
    private var bgColor: Int = 0xFFFFFFFF.toInt()

    private val colorHost: ColorHost by lazy {
        bgColor = try { prefs.getString("bg_color", null)?.toLong(16)?.toInt() ?: bgColor } catch (e: Exception) { bgColor }
        object : ColorHost {
            override val activity: android.app.Activity get() = this@WorkspaceActivity
            override fun fg() = pv.color
            override fun setFg(c: Int) { setColor(c) }
            override fun bg() = bgColor
            override fun setBg(c: Int) { bgColor = c; prefs.edit().putString("bg_color", java.lang.Long.toHexString(c.toLong() and 0xFFFFFFFFL)).apply() }
            override fun recent() = recentColors()
            override fun remember(c: Int) { rememberColor(c) }
            override fun basics() = palette.toList()
            override fun palettes() = pv.doc.palettes
            override fun setPalettes(l: List<com.topz.studio.color.ColorPalette>) { pv.doc.palettes = l; markChanged() }
            override fun pictureColors(n: Int): List<Int> {
                val full = pv.snapshot()
                try {
                    val sc = max(1, max(full.width, full.height) / 200)
                    val small = Bitmap.createScaledBitmap(full, max(1, full.width / sc), max(1, full.height / sc), true)
                    val px = IntArray(small.width * small.height); small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
                    if (small !== full) small.recycle()
                    return com.topz.studio.vecedit.ColorQuant.quantize(px, n).palette.toList()
                } finally { full.recycle() }
            }
            override fun pickFile(cb: (Uri) -> Unit) { fileCb = cb; actionFileLauncher.launch(arrayOf("*/*")) }
            override fun pickFromCanvas() { pv.tool = Tool.PICKER; refreshToolStates(); refreshQuick(); msg("Touch the canvas to pick a colour") }
        }
    }

    private val colorPicker: ColorPickerUi by lazy { ColorPickerUi(colorHost) }

    private fun colorDialog() { colorPicker.show() }

    /** Small colour card beside the colour button (does not dim or block the canvas). */
    private val quickColor: QuickColorUi by lazy {
        quickColorReady = true
        QuickColorUi(colorHost) { colorDialog() }
    }

    // ---- file menu ----
    private fun fileMenu() {
        pv.endTransform(true)
        val items = arrayOf(
            "New canvas…", "Open project (.topz or .psd)…", "Save", "Save as…", "Export…", "Import…",
            "Adjustments (colour, blur, sharpen)…", actions.statusLabel() ?: "Actions (record, play, folder)…", "Time-lapse recording…", "Fit canvas to screen", "Settings…"
        )
        dialog().setTitle("Topz Studio").setItems(items) { _, i ->
            when (i) {
                0 -> newCanvasDialog()
                1 -> openLauncher.launch(arrayOf("*/*"))
                2 -> { val u = currentUri; if (u != null) saveTo(u) else saveAsLauncher.launch("drawing.topz" to "application/octet-stream") }
                3 -> saveAsLauncher.launch("drawing.topz" to "application/octet-stream")
                4 -> exportMenu()
                5 -> importMenu()
                6 -> adjustMenu()
                7 -> actions.show()
                8 -> timelapseDialog()
                9 -> pv.fit()
                else -> settingsDialog()
            }
        }.show()
    }

    private fun exportMenu() {
        val items = arrayOf("Export image (PNG / JPEG / WebP)…", "Export SVG (vector layers stay vector)…", "Export PDF…", "Export PSD (Photoshop, with layers)…")
        dialog().setTitle("Export").setItems(items) { _, i ->
            when (i) {
                0 -> exportDialog()
                1 -> { vecKind = "svg"; vecExportLauncher.launch("topz-drawing.svg" to "image/svg+xml") }
                2 -> { vecKind = "pdf"; vecExportLauncher.launch("topz-drawing.pdf" to "application/pdf") }
                else -> psdExportLauncher.launch("topz-drawing.psd" to "image/vnd.adobe.photoshop")
            }
        }.show()
    }

    private fun importMenu() {
        dialog().setTitle("Import").setItems(arrayOf("Import image as layer…", "Import SVG as vector layer…")) { _, i ->
            if (i == 0) importLauncher.launch(arrayOf("image/*")) else svgImportLauncher.launch(arrayOf("*/*"))
        }.show()
    }

    // ---- drawing guides (symmetry + grid) ----
    private fun loadGuides() {
        val keys = listOf("sym", "segments", "grid", "gridSpacing", "show", "ruler")
        pv.guides = com.topz.studio.guide.DrawingGuides.fromMap(keys.associateWith { prefs.getString("guide_$it", null) })
        updateGuidesBtn()
    }

    private fun saveGuides() {
        val e = prefs.edit(); for ((k, v) in pv.guides.toMap()) e.putString("guide_$k", v); e.apply()
        pv.guides = pv.guides   // redraw and rebuild the grid
        updateGuidesBtn()
        refreshQuick()
    }

    /** The top-bar Guides icon shows a soft gold plate while any guide (symmetry, grid, ruler) is on. */
    private fun updateGuidesBtn() {
        val on = pv.guides.summary() != "Off"
        guidesBtn?.background = if (on) rounded(Theme.MED_GRAY, 8) else null
    }

    private fun guidesDialog() {
        var dlg: AlertDialog? = null
        val g = pv.guides
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(8)) }
        fun section(t: String) = col.addView(TextView(this).apply {
            text = t; setTextColor(Theme.METAL); textSize = 12f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(14), 0, dp(4))
        })
        fun note(t: String) = col.addView(TextView(this).apply { text = t; setTextColor(Theme.MUTED); textSize = 11f; setPadding(0, dp(2), 0, 0) })
        fun choice(label: String, opts: List<String>, sel: Int, pick: (Int) -> Unit) {
            col.addView(TextView(this).apply { text = label; setTextColor(Theme.WHITE); textSize = 13f; setPadding(0, dp(8), 0, dp(2)) })
            val row = FlowLayout(this); val chips = ArrayList<TextView>()
            fun mark(sel: Int) = chips.forEachIndexed { i, c ->
                c.setTextColor(if (i == sel) Theme.ON_GOLD else Theme.METAL); c.background = rounded(if (i == sel) Theme.GOLD else Theme.MED_GRAY, 8)
            }
            opts.forEachIndexed { i, o -> chips.add(chip(o) { mark(i); pick(i) }); row.addView(chips[i], mlp(0, dp(4), dp(6), 0)) }
            mark(sel); col.addView(row, lp(MATCH, WRAP))
        }
        section("Symmetry")
        val modes = com.topz.studio.guide.SymMode.values()
        choice("Mode", modes.map { it.label }, modes.indexOf(g.sym)) { i -> g.sym = modes[i]; saveGuides(); dlg?.dismiss(); guidesDialog() }
        if (g.sym == com.topz.studio.guide.SymMode.RADIAL || g.sym == com.topz.studio.guide.SymMode.KALEIDO) {
            val segs = (com.topz.studio.guide.Symmetry.MIN_SEGMENTS..com.topz.studio.guide.Symmetry.MAX_SEGMENTS).toList()
            choice("Segments", segs.map { it.toString() }, segs.indexOf(g.segments).coerceAtLeast(0)) { i -> g.segments = segs[i]; saveGuides() }
        }
        note("The brush and eraser paint mirrored or rotated copies around the middle of the canvas. Smudge is not mirrored.")
        section("Grid")
        val types = com.topz.studio.guide.GridType.values()
        choice("Type", types.map { it.label }, types.indexOf(g.grid)) { i -> g.grid = types[i]; saveGuides() }
        val sp = com.topz.studio.guide.DrawingGuides.SPACINGS
        choice("Spacing (px)", sp.map { it.toString() }, sp.indexOf(g.gridSpacing).coerceAtLeast(0)) { i -> g.gridSpacing = sp[i]; saveGuides() }
        section("Ruler")
        val rts = com.topz.studio.guide.RulerType.values()
        choice("Type", rts.map { it.label }, rts.indexOf(g.ruler)) { i ->
            g.ruler = rts[i]; saveGuides(); pv.rulerEdit = rts[i] != com.topz.studio.guide.RulerType.OFF; refreshQuick(); dlg?.dismiss()
            if (rts[i] != com.topz.studio.guide.RulerType.OFF) msg("Drag the ruler or its handles to place it, then switch Edit ruler off and draw near it")
        }
        note("A stroke that starts close to the ruler is held to it: a straight line, a circle or an ellipse. Strokes that start elsewhere are free. Works with the brush, eraser and smudge, and together with symmetry.")
        section("Display")
        choice("Show guide lines", listOf("Yes", "No"), if (g.showLines) 0 else 1) { i -> g.showLines = i == 0; saveGuides() }
        note("Guide lines are only a help on screen: they are not painted and not exported. Symmetry still works when they are hidden.")
        dlg = dialog().setTitle("Drawing guides").setView(ScrollView(this).apply { addView(col) })
            .setNeutralButton("Turn all off") { _, _ -> g.sym = com.topz.studio.guide.SymMode.OFF; g.grid = com.topz.studio.guide.GridType.OFF; g.ruler = com.topz.studio.guide.RulerType.OFF; saveGuides() }
            .setPositiveButton("Close", null).create()
        dlg.show()
    }

    // ---- settings ----
    private val settings = com.topz.studio.settings.AppSettings()

    private fun loadSettings() {
        val loaded = com.topz.studio.settings.AppSettings.fromMap(com.topz.studio.settings.AppSettings.KEYS.associateWith { prefs.getString("set_$it", null) })
        settings.copyFrom(loaded)
        applySettings()
    }

    private fun saveSettings() {
        val e = prefs.edit(); for ((k, v) in settings.toMap()) e.putString("set_$k", v); e.apply()
        applySettings()
    }

    private fun applySettings() {
        pv.stylusOnly = settings.stylusOnly; pv.palmMs = settings.palmMs.toLong()
        pv.twoTapAction = settings.twoTap; pv.threeTapAction = settings.threeTap; pv.longPressAction = settings.longPress
        pv.stabiliser = settings.stabiliser; pv.quickShapeMs = settings.quickShapeMs
    }

    private fun applyAppearance(m: com.topz.studio.theme.ThemePalette.Mode) {
        Theme.set(this, m); setTheme(Theme.activityStyle()); Theme.applyBars(this)
        layersPanelBacking = null; build()
    }

    private fun applyLanguage(l: com.topz.studio.i18n.I18n.Lang) { Lang.set(this, l); layersPanelBacking = null; build() }

    /** One screen for everything that can be set, in sections. */
    private fun settingsDialog() {
        var dlg: AlertDialog? = null
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(8)) }
        fun section(t: String) = col.addView(TextView(this).apply {
            text = t; setTextColor(Theme.METAL); textSize = 12f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(16), 0, dp(4))
        })
        fun note(t: String) = col.addView(TextView(this).apply { text = t; setTextColor(Theme.MUTED); textSize = 11f; setPadding(0, dp(2), 0, 0) })
        fun choice(label: String, opts: List<String>, sel: Int, pick: (Int) -> Unit) {
            col.addView(TextView(this).apply { text = label; setTextColor(Theme.WHITE); textSize = 13f; setPadding(0, dp(8), 0, dp(2)) })
            val row = FlowLayout(this); val chips = ArrayList<TextView>()
            fun mark(sel: Int) = chips.forEachIndexed { i, c ->
                c.setTextColor(if (i == sel) Theme.ON_GOLD else Theme.METAL); c.background = rounded(if (i == sel) Theme.GOLD else Theme.MED_GRAY, 8)
            }
            opts.forEachIndexed { i, o -> chips.add(chip(o) { mark(i); pick(i) }); row.addView(chips[i], mlp(0, dp(4), dp(6), 0)) }
            mark(sel); col.addView(row, lp(MATCH, WRAP))
        }
        section("Appearance")
        val modes = com.topz.studio.theme.ThemePalette.Mode.values()
        choice("Theme", modes.map { it.label }, modes.indexOf(Theme.mode)) { i -> dlg?.dismiss(); applyAppearance(modes[i]); settingsDialog() }
        val langs = com.topz.studio.i18n.I18n.Lang.values()
        choice("Language", langs.map { it.label }, langs.indexOf(Lang.current)) { i -> dlg?.dismiss(); applyLanguage(langs[i]); settingsDialog() }
        section("Stylus & touch")
        choice("Stylus only (fingers do not paint)", listOf("Off", "On"), if (settings.stylusOnly) 1 else 0) { i -> settings.stylusOnly = i == 1; saveSettings() }
        val po = com.topz.studio.settings.AppSettings.PALM_OPTIONS
        choice("Ignore fingers after the pen is used", po.map { settings.palmLabel(it) }, po.indexOf(settings.palmMs).coerceAtLeast(0)) { i -> settings.palmMs = po[i]; saveSettings() }
        section("Gestures")
        val tapA = com.topz.studio.settings.AppSettings.TAP_ACTIONS
        choice("Two-finger tap", tapA.map { it.label }, tapA.indexOf(settings.twoTap).coerceAtLeast(0)) { i -> settings.twoTap = tapA[i]; saveSettings() }
        choice("Three-finger tap", tapA.map { it.label }, tapA.indexOf(settings.threeTap).coerceAtLeast(0)) { i -> settings.threeTap = tapA[i]; saveSettings() }
        val holdA = com.topz.studio.settings.AppSettings.HOLD_ACTIONS
        choice("Hold one finger still (brush tool)", holdA.map { it.label }, holdA.indexOf(settings.longPress).coerceAtLeast(0)) { i -> settings.longPress = holdA[i]; saveSettings() }
        note("Taps work with the brush, eraser, smudge and hand tools. A tap is quick and the fingers do not move.")
        section("Drawing")
        val so = com.topz.studio.settings.AppSettings.STABILISER_OPTIONS
        choice("Stabiliser (smoother lines)", so.map { settings.stabiliserLabel(it) }, so.indexOf(settings.stabiliser).coerceAtLeast(0)) { i -> settings.stabiliser = so[i]; saveSettings() }
        note("Applies to every brush. A brush's own smoothing is used when it is already higher.")
        val qo = com.topz.studio.settings.AppSettings.QUICKSHAPE_OPTIONS
        choice("Hold to snap to a shape (QuickShape)", qo.map { settings.quickShapeLabel(it) }, qo.indexOf(settings.quickShapeMs).coerceAtLeast(0)) { i -> settings.quickShapeMs = qo[i]; saveSettings() }
        note("Draw a line, circle, ellipse, rectangle or triangle and keep the pen still at the end: it becomes a perfect shape. Touch a second finger while holding to keep it even (45° line, circle, square). Works with the brush and eraser.")
        section("Files & backup")
        val ao = com.topz.studio.settings.AppSettings.AUTOSAVE_OPTIONS
        choice("Autosave after a change", ao.map { settings.autosaveLabel(it) }, ao.indexOf(settings.autosaveSec).coerceAtLeast(0)) { i -> settings.autosaveSec = ao[i]; saveSettings() }
        note("Your drawing is always saved when you leave the app.")
        section("About")
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
        col.addView(TextView(this).apply { text = "Topz Studio  v$ver"; setTextColor(Theme.WHITE); textSize = 13f })
        note("Works fully offline. The app has no internet permission, so nothing leaves your device.")
        dlg = dialog().setTitle("Settings").setView(ScrollView(this).apply { addView(col) }).setPositiveButton("Close", null).create()
        dlg.show()
    }

    private fun exportDialog() {
        val fm = ImageIO.Format.values()
        dialog().setTitle("Export image").setItems(fm.map { it.label }.toTypedArray()) { _, i ->
            exportFmt = fm[i]
            exportLauncher.launch("topz-drawing.${fm[i].ext}" to fm[i].mime)
        }.show()
    }

    private fun newCanvasDialog() {
        val items = arrayOf("1080 × 1920 (portrait)", "1920 × 1080 (landscape)", "2048 × 2048", "3000 × 3000", "Custom…")
        dialog().setTitle("New canvas (closes the current drawing)").setItems(items) { _, i ->
            when (i) {
                0 -> createDoc(1080, 1920)
                1 -> createDoc(1920, 1080)
                2 -> createDoc(2048, 2048)
                3 -> createDoc(3000, 3000)
                else -> customCanvasDialog()
            }
        }.show()
    }

    private fun customCanvasDialog() {
        fun field(hint: String) = EditText(this).apply {
            this.hint = hint; inputType = InputType.TYPE_CLASS_NUMBER; setTextColor(Theme.WHITE); setHintTextColor(Theme.HINT)
        }
        val w = field("Width (px)"); val h = field("Height (px)")
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), 0) }
        col.addView(w); col.addView(h)
        dialog().setTitle("Custom canvas (64–8192 px)").setView(col)
            .setPositiveButton("Create") { _, _ ->
                createDoc(w.text.toString().toIntOrNull() ?: 0, h.text.toString().toIntOrNull() ?: 0)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun createDoc(w: Int, h: Int) {
        if (w !in 64..8192 || h !in 64..8192) { msg("Size must be between 64 and 8192 px"); return }
        if (w.toLong() * h * 4 * 3 > Runtime.getRuntime().maxMemory() * 7 / 10) { msg("Not enough memory for that canvas size"); return }
        try {
            pv.setDocument(PaintDocument(w, h)); timelapse.startSession(); timelapseTick()
            currentUri = null
            refreshLayers(); updateUndoState(); markChanged()
        } catch (e: OutOfMemoryError) {
            msg("Out of memory — try a smaller canvas")
        }
    }

    // ---- files: save / open / export / import ----
    private fun saveTo(uri: Uri) {
        val snap = try { pv.doc.snapshot() } catch (e: OutOfMemoryError) { msg("Not enough memory to save"); return }
        Thread {
            try {
                val os = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
                BufferedOutputStream(os, 65536).use { TopzFile.write(snap, it) }
                msg("Saved")
            } catch (e: Exception) {
                currentUri = null
                msg("Save failed: ${e.message}. Try Save as…")
            } finally {
                snap.release()
            }
        }.start()
    }

    private fun openFrom(uri: Uri) {
        Thread {
            try {
                var psd = false
                val d = contentResolver.openInputStream(uri)?.use { ins ->
                    val bi = BufferedInputStream(ins, 65536)
                    bi.mark(8)
                    val head = ByteArray(4); var n = 0
                    while (n < 4) { val r = bi.read(head, n, 4 - n); if (r < 0) break; n += r }
                    bi.reset()
                    if (PsdFile.isPsd(head)) { psd = true; PsdFile.read(bi) } else TopzFile.read(bi)
                } ?: throw IOException("Cannot open the file")
                runOnUiThread {
                    pv.setDocument(d); currentUri = if (psd) null else uri; timelapse.startSession(); timelapseTick()
                    refreshLayers(); updateUndoState(); markChanged()
                    msg("Opened")
                }
            } catch (e: OutOfMemoryError) {
                msg("Not enough memory to open this file")
            } catch (e: Exception) {
                msg("Could not open: ${e.message}")
            }
        }.start()
    }

    private fun exportTo(uri: Uri) {
        val bmp = pv.snapshot()
        val f = exportFmt
        Thread {
            try {
                val os = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
                BufferedOutputStream(os, 65536).use { ImageIO.export(bmp, f, it) }
                msg("Exported ${f.label}")
            } catch (e: Exception) {
                msg("Export failed: ${e.message}")
            } finally {
                bmp.recycle()
            }
        }.start()
    }

    private fun importFrom(uri: Uri) {
        val side = max(pv.doc.w, pv.doc.h)
        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Cannot open the file")
                if (bytes.size > 120 * 1024 * 1024) throw IOException("Image file is too large")
                val bmp = ImageIO.decode(bytes, side) ?: throw IOException("Unsupported image")
                runOnUiThread {
                    val ok = pv.doc.addImageLayer(bmp, "Image")
                    bmp.recycle()
                    if (ok) { pv.redraw(); refreshLayers(); updateUndoState(); markChanged() }
                    else msg("Layer limit reached for this canvas size")
                }
            } catch (e: OutOfMemoryError) {
                msg("Not enough memory to import this image")
            } catch (e: Exception) {
                msg("Import failed: ${e.message}")
            }
        }.start()
    }

    // ---- autosave / crash recovery ----
    private fun markChanged() {
        changed = true
        handler.removeCallbacks(autosaveTask)
        if (settings.autosaveSec > 0) handler.postDelayed(autosaveTask, settings.autosaveSec * 1000L)
    }

    private fun autosave() {
        if (pv.transform != null || pv.replaying || !changed || !saving.compareAndSet(false, true)) return
        val snap = try { pv.doc.snapshot() } catch (e: OutOfMemoryError) { saving.set(false); return }
        changed = false
        val target = autosaveFile
        Thread {
            try {
                val tmp = File(target.parentFile, "autosave.tmp")
                FileOutputStream(tmp).use { fos ->
                    val bos = BufferedOutputStream(fos, 65536)
                    TopzFile.write(snap, bos)
                    bos.flush()
                    fos.fd.sync()
                }
                if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
            } catch (e: Exception) {
                changed = true
            } finally {
                snap.release()
                saving.set(false)
            }
        }.start()
    }

    private fun restoreAutosave() {
        val f = autosaveFile
        if (!f.exists()) return
        Thread {
            try {
                val d = FileInputStream(f).use { TopzFile.read(BufferedInputStream(it, 65536)) }
                runOnUiThread {
                    if (isDestroyed || changed) d.release()
                    else { pv.setDocument(d); refreshLayers(); updateUndoState(); msg("Restored your last drawing") }
                }
            } catch (e: OutOfMemoryError) {
                msg("Not enough memory to restore the last drawing")
            } catch (e: Exception) {
                f.renameTo(File(f.parentFile, "autosave.damaged"))
                msg("The saved drawing could not be restored: ${e.message}")
            }
        }.start()
    }
}
