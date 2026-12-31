package com.topz.studio.vector

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.content.res.Configuration
import android.net.Uri
import android.util.AttributeSet
import android.text.TextUtils
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.PathParser
import androidx.core.view.doOnLayout
import com.topz.studio.workspace.Theme
import com.topz.studio.vecedit.ColorOps
import com.topz.studio.vecedit.SelectOps
import com.topz.studio.vecedit.AppItem
import com.topz.studio.vecedit.Appearance
import com.topz.studio.workspace.Lang
import com.topz.studio.workspace.trBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

const val GOLD = 0xFFE5B94C.toInt()
val PANEL: Int get() = Theme.FLOAT_BG
fun Context.dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()

class CreateAny : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>) =
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.second).putExtra(Intent.EXTRA_TITLE, input.first)
    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = if (resultCode == Activity.RESULT_OK) intent?.data else null
}

/** Flat vector tool icon. Parts split by '|': plain = outline, '~' = soft accent fill, '@' = solid node marker (24x24 grid). */
class IconView(ctx: Context, d: String) : View(ctx) {
    private class Part(val kind: Char, val path: Path)
    private val parts = d.split("|").map { s ->
        val k = if (s.startsWith("~")) '~' else if (s.startsWith("@")) '@' else '-'
        Part(k, try { PathParser.createPathFromPathData(if (k == '-') s else s.substring(1)) } catch (e: Exception) { Path() })
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) / 24f; c.save(); c.scale(s, s)
        val ink = if (isSelected) Theme.ON_GOLD else Theme.ICON
        val accent = if (isSelected) 0x330B192C else Theme.ICON_ACCENT
        val node = if (isSelected) Theme.ON_GOLD else Theme.METAL
        for (part in parts) when (part.kind) {
            '~' -> { p.style = Paint.Style.FILL; p.color = accent; c.drawPath(part.path, p) }
            '@' -> { p.style = Paint.Style.FILL; p.color = node; c.drawPath(part.path, p) }
            else -> { p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f; p.color = ink; c.drawPath(part.path, p) }
        }
        c.restore()
    }
}

/** Lays children out left to right and wraps onto new lines when the available width runs out (one line when width is unbounded). */
class FlowLayout(ctx: Context) : ViewGroup(ctx) {
    private var xs = IntArray(0); private var ys = IntArray(0)
    override fun checkLayoutParams(p: ViewGroup.LayoutParams?) = p is ViewGroup.MarginLayoutParams
    override fun generateDefaultLayoutParams(): ViewGroup.LayoutParams = ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    override fun generateLayoutParams(attrs: AttributeSet?): ViewGroup.LayoutParams = ViewGroup.MarginLayoutParams(context, attrs)
    override fun generateLayoutParams(p: ViewGroup.LayoutParams?): ViewGroup.LayoutParams = ViewGroup.MarginLayoutParams(p)

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else MeasureSpec.getSize(wSpec)
        xs = IntArray(childCount); ys = IntArray(childCount)
        var x = 0; var y = 0; var rowH = 0; var widest = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i); if (c.visibility == GONE) continue
            val lp = c.layoutParams as ViewGroup.MarginLayoutParams
            c.measure(getChildMeasureSpec(wSpec, 0, lp.width), if (lp.height >= 0) MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY) else MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val w = c.measuredWidth + lp.leftMargin + lp.rightMargin; val h = c.measuredHeight + lp.topMargin + lp.bottomMargin
            if (x > 0 && x + w > maxW) { widest = max(widest, x); x = 0; y += rowH; rowH = 0 }
            xs[i] = x; ys[i] = y; x += w; rowH = max(rowH, h)
        }
        widest = max(widest, x)
        setMeasuredDimension(resolveSize(widest, wSpec), resolveSize(y + rowH, hSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i); if (c.visibility == GONE) continue
            val lp = c.layoutParams as ViewGroup.MarginLayoutParams
            val cx = xs[i] + lp.leftMargin; val cy = ys[i] + lp.topMargin
            c.layout(cx, cy, cx + c.measuredWidth, cy + c.measuredHeight)
        }
    }
}

/** Scroll wrapper whose row can flip between horizontal (HorizontalScrollView) and vertical (ScrollView) layouts. */
class AdaptiveScroll(ctx: Context, private val row: LinearLayout) : FrameLayout(ctx) {
    var onOrient: (Boolean) -> Unit = {}
    private var vertical = false
    init { rebuild() }
    fun isVerticalNow() = vertical
    fun setVertical(v: Boolean) { if (v == vertical && childCount > 0) return; vertical = v; rebuild() }
    private fun rebuild() {
        (row.parent as? ViewGroup)?.removeView(row); removeAllViews()
        row.orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        row.gravity = if (vertical) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
        val sc: ViewGroup = if (vertical) ScrollView(context).also { it.isVerticalFadingEdgeEnabled = true; it.setFadingEdgeLength((28 * resources.displayMetrics.density).toInt()) } else HorizontalScrollView(context).also { it.isHorizontalScrollBarEnabled = false; it.isHorizontalFadingEdgeEnabled = true; it.setFadingEdgeLength((28 * resources.displayMetrics.density).toInt()) }
        sc.addView(row); addView(sc); onOrient(vertical)
    }
}

/**
 * A draggable, resizable panel. Drag the title bar to move (edges snap when released near them), drag the ◢ grip to resize,
 * tap the title for dock / size options (or to expand it again when collapsed), ▾ opens a flyout showing everything in the panel,
 * — collapses the panel down to its title bar (the title always stays visible).
 */
class Dockable(ctx: Context, val title: String, val content: View, closable: Boolean = true) : LinearLayout(ctx) {
    var onDropped: (Dockable) -> Unit = {}
    var onHeaderTap: (Dockable) -> Unit = {}
    var onResized: (Dockable) -> Unit = {}
    var onFlyout: (Dockable, View) -> Unit = { _, _ -> }
    var onMinimize: (Dockable) -> Unit = {}
    var collapsed = false; private set
    var minW = ctx.dp(90); var minH = ctx.dp(70)
    private var bottomBar: View? = null
    var expW = ViewGroup.LayoutParams.WRAP_CONTENT; var expH = ViewGroup.LayoutParams.WRAP_CONTENT   // size / position to return to
    var expX = 0f; var expY = 0f; var anchorR = false; var anchorB = false
    private val bg = GradientDrawable().apply { setColor(PANEL); cornerRadius = ctx.dp(10).toFloat(); setStroke(1, Theme.OUTLINE) }
    private val titleTv = TextView(ctx).apply { text = "⠿  $title"; setTextColor(Theme.METAL); textSize = 11f; setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
    private val flyBtn = TextView(ctx).apply { text = "▾"; setTextColor(Theme.METAL); textSize = 15f; setPadding(ctx.dp(10), ctx.dp(1), ctx.dp(8), ctx.dp(1)) }
    private val grip = TextView(ctx).apply { text = "◢"; setTextColor(Theme.METAL); textSize = 14f; setPadding(ctx.dp(8), ctx.dp(2), ctx.dp(8), ctx.dp(2)) }
    private val minBtn: TextView? = if (closable) TextView(ctx).apply { text = "—"; setTextColor(Theme.WHITE); textSize = 14f; setPadding(ctx.dp(8), 0, ctx.dp(4), 0) } else null
    private var lent = false; private var lentLp: ViewGroup.LayoutParams? = null; private var lentVert = false
    private var lentHidden = false

    init {
        orientation = VERTICAL; background = bg
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dp(10), ctx.dp(3), ctx.dp(6), ctx.dp(3)); setBackgroundColor(Theme.OVERLAY) }
        head.addView(titleTv, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(flyBtn); head.addView(grip); minBtn?.let { head.addView(it) }
        addView(head); addView(content)
        flyBtn.setOnClickListener { onFlyout(this@Dockable, it) }
        minBtn?.setOnClickListener { onMinimize(this@Dockable) }
        var dX = 0f; var dY = 0f; var downX = 0f; var downY = 0f
        head.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dX = x - e.rawX; dY = y - e.rawY; downX = e.rawX; downY = e.rawY; bringToFront() }
                MotionEvent.ACTION_MOVE -> { x = e.rawX + dX; y = e.rawY + dY }
                MotionEvent.ACTION_UP -> {
                    if (hypot(e.rawX - downX, e.rawY - downY) < ctx.dp(8)) { x = downX + dX; y = downY + dY; onHeaderTap(this) }
                    else { dock(); onDropped(this) }
                }
            }
            true
        }
        var sw = 0; var sh = 0; var gx = 0f; var gy = 0f
        grip.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sw = width; sh = height; gx = e.rawX; gy = e.rawY; bringToFront() }
                MotionEvent.ACTION_MOVE -> {
                    val p = parent as? View
                    val maxW = ((p?.width ?: 4000) - x).toInt(); val maxH = ((p?.height ?: 4000) - y).toInt()
                    val nw = (sw + (e.rawX - gx)).toInt().coerceIn(minW, max(minW, maxW))
                    val nh = (sh + (e.rawY - gy)).toInt().coerceIn(minH, max(minH, maxH))
                    (layoutParams as? FrameLayout.LayoutParams)?.let { lp -> lp.width = nw; lp.height = nh; layoutParams = lp }
                    fit(nw, nh)
                }
                MotionEvent.ACTION_UP -> onResized(this)
            }
            true
        }
    }

    /** Narrow column panels drop the grip and minimise button (use the title menu instead) so the title and ▾ always fit. */
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (!collapsed) {
            val wide = w >= context.dp(110); grip.visibility = if (wide) View.VISIBLE else View.GONE; minBtn?.visibility = if (wide) View.VISIBLE else View.GONE
            // very narrow column panels: only the drag handle stays in the title bar (the title menu is still one tap away)
            val narrow = w in 1 until context.dp(80)
            titleTv.text = if (narrow) "⠿" else "⠿  $title"
            flyBtn.visibility = if (w in 1 until context.dp(56)) View.GONE else View.VISIBLE
        }
    }

    /** A thin grip along the bottom edge: drag down / up to change the height, drag sideways to change the width (content follows). */
    fun enableBottomGrip(minWidth: Int, minHeight: Int) {
        minW = minWidth; minH = minHeight
        if (bottomBar != null) return
        val c = context
        val bar = FrameLayout(c).apply { setBackgroundColor(Theme.OVERLAY) }
        bar.addView(View(c).apply { background = GradientDrawable().apply { setColor(Theme.METAL); cornerRadius = c.dp(2).toFloat() } }, FrameLayout.LayoutParams(c.dp(26), c.dp(4), Gravity.CENTER))
        addView(bar, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, c.dp(18)))
        bottomBar = bar
        var sw = 0; var sh = 0; var sx = 0f; var gx = 0f; var gy = 0f; var sideways = false
        bar.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sw = width; sh = height; sx = x; gx = e.rawX; gy = e.rawY; sideways = false; bringToFront(); v.parent?.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> {
                    val p = parent as? View; val pw = p?.width ?: 4000; val ph = p?.height ?: 4000
                    val rightSide = sx + sw / 2f > pw / 2f
                    val dx = e.rawX - gx; val dy = e.rawY - gy
                    if (abs(dx) > c.dp(14)) sideways = true      // small sideways drift while pulling down does not change the width
                    var nw = if (sideways) (sw + (if (rightSide) -dx else dx)).toInt() else sw
                    val maxWide = if (rightSide) (sx + sw).toInt() else (pw - sx).toInt()
                    nw = nw.coerceIn(minW, max(minW, maxWide))
                    val nh = (sh + dy).toInt().coerceIn(minH, max(minH, (ph - y).toInt()))
                    (layoutParams as? FrameLayout.LayoutParams)?.let { lp -> lp.width = nw; lp.height = nh; layoutParams = lp }
                    if (rightSide) x = sx + sw - nw
                    fit(nw, nh)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onResized(this)
            }
            true
        }
    }

    /** Collapse to the title bar only (the title stays visible and tapping it brings the panel back) or expand again. */
    fun collapseTo(c: Boolean) {
        collapsed = c; content.visibility = if (c) View.GONE else View.VISIBLE
        titleTv.text = (if (c) "▸  " else "⠿  ") + title
        bottomBar?.visibility = if (c) View.GONE else View.VISIBLE
        flyBtn.visibility = if (c) View.GONE else View.VISIBLE
        if (c) { grip.visibility = View.GONE; minBtn?.visibility = View.GONE }
        else { val wide = width == 0 || width >= context.dp(110); grip.visibility = if (wide) View.VISIBLE else View.GONE; minBtn?.visibility = if (wide) View.VISIBLE else View.GONE }
    }

    /** Make the content follow an explicit panel size (w/h > 0) or wrap around itself. */
    fun fit(w: Int, h: Int) {
        val ww = if (w > 0) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
        content.layoutParams = if (h > 0) LayoutParams(ww, 0, 1f) else LayoutParams(ww, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    fun setPanelAlpha(a: Float) { bg.setColor((((a.coerceIn(0.2f, 1f) * 255).toInt()) shl 24) or (Theme.FLOAT_BG and 0xFFFFFF)) }

    /** Temporarily hand the panel's real content to a flyout (adaptive strips become a tall list); give it back with returnContent(). */
    fun lendContent(): View? {
        if (lent) return null
        lent = true; lentHidden = content.visibility != View.VISIBLE; content.visibility = View.VISIBLE; lentLp = content.layoutParams; removeView(content)
        (content as? AdaptiveScroll)?.let { lentVert = it.isVerticalNow(); it.setVertical(true) }
        return content
    }

    fun returnContent() {
        if (!lent) return
        lent = false
        (content.parent as? ViewGroup)?.removeView(content)
        (content as? AdaptiveScroll)?.setVertical(lentVert)
        if (lentHidden) content.visibility = View.GONE
        addView(content, 1, lentLp ?: LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    fun dock() {
        val p = parent as? View ?: return; val m = context.dp(40).toFloat()
        if (x < m) x = 0f; if (x + width > p.width - m) x = (p.width - width).toFloat().coerceAtLeast(0f)
        if (y < m) y = 0f; if (y + height > p.height - m) y = (p.height - height).toFloat().coerceAtLeast(0f)
    }
}

class MainActivity : AppCompatActivity() {
    private lateinit var cv: VecCanvas
    private lateinit var root: FrameLayout
    private lateinit var statusTv: TextView
    private val panels = LinkedHashMap<String, Dockable>()
    private val refreshers = mutableListOf<() -> Unit>()
    private var palMode = 0
    private var panelAlpha = 0.93f; private var iconDp = 30; private var appliedIcon = 0
    private var iconSizeApplier: (Int) -> Unit = {}
    private var panelsHidden = false
    private val hiddenBefore = mutableSetOf<String>()
    /** True when this editor was opened from the painting workspace to edit one vector layer. */
    private var layerMode = false

    private val createDoc = registerForActivityResult(CreateAny()) { uri ->
        if (uri != null) try {
            // The data was already made into a cache file before the picker opened, so it survives the editor being recreated or killed meanwhile.
            val src = java.io.File(cacheDir, "export_pending.bin")
            if (!src.exists() || src.length() == 0L) throw IllegalStateException("nothing was prepared to save")
            val out = contentResolver.openOutputStream(uri) ?: throw IllegalStateException("cannot open the chosen file")
            out.use { o -> src.inputStream().use { it.copyTo(o) } }
            val n = src.length(); src.delete()
            toast("Saved (${if (n >= 1024) "${n / 1024} KB" else "$n bytes"})")
        } catch (e: Throwable) { toast("Failed: ${e.message}") }
    }
    private val openProject = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) loadProject(uri) }
    private val openImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) loadImage(uri) }
    private val openMask = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) loadMask(uri) }
    private var maskArgs = floatArrayOf(1f, 0f, 10f)
    private val openSvg = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) loadSvg(uri) }
    private val openFont = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) loadFonts(uris) }

    private fun toast(s: String) = Toast.makeText(this, Lang.tr(s), Toast.LENGTH_SHORT).show()
    /** Ask for the file name first (remembered), then save. "Choose folder…" uses the system file picker instead. */
    private fun write(name: String, mime: String, w: (OutputStream) -> Unit) {
        val dot = name.lastIndexOf('.'); val ext = if (dot > 0) name.substring(dot) else ""
        val prefs = getSharedPreferences("vec_export", MODE_PRIVATE)
        val et = EditText(this).apply {
            setSingleLine(); setTextColor(Theme.WHITE); setHintTextColor(Theme.HINT)
            setText(prefs.getString("name", if (dot > 0) name.substring(0, dot) else name)); setSelectAllOnFocus(true)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        col.addView(TextView(this).apply { text = "File name (the $ext ending is added)"; setTextColor(Theme.MUTED); textSize = 11f })
        col.addView(et)
        fun clean() = et.text.toString().replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').ifEmpty { "drawing" }
        trBuilder(this).setTitle("Save as").setView(col)
            .setPositiveButton("Save") { _, _ -> val n = clean(); prefs.edit().putString("name", n).apply(); doWrite(n + ext, mime, false, w) }
            .setNeutralButton("Choose folder…") { _, _ -> val n = clean(); prefs.edit().putString("name", n).apply(); doWrite(n + ext, mime, true, w) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun doWrite(name: String, mime: String, usePicker: Boolean, w: (OutputStream) -> Unit) {
        val f = java.io.File(cacheDir, "export_pending.bin")
        try {
            toast("Preparing…")
            f.outputStream().use { w(it) }
            if (f.length() == 0L) { toast("Failed: the export is empty"); return }
        } catch (e: Throwable) { f.delete(); toast("Failed: ${e.message ?: e.javaClass.simpleName}"); return }
        if (usePicker) { createDoc.launch(name to mime); return }
        // Save straight into Pictures/Topz Studio (images) or Download/Topz Studio (everything else): no file picker, so no lost result.
        // The picker is only the fallback when this fails.
        val saved = try { saveToDevice(name, mime, f) } catch (e: Throwable) {
            try { java.io.File(filesDir, "export_error.txt").writeText(android.util.Log.getStackTraceString(e)) } catch (x: Throwable) { }
            Toast.makeText(this, "Direct save failed: ${e.javaClass.simpleName}: ${e.message}. Opening the file picker.", Toast.LENGTH_LONG).show(); null
        }
        if (saved != null) { f.delete(); Toast.makeText(this, "Saved: $saved", Toast.LENGTH_LONG).show() } else createDoc.launch(name to mime)
    }

    /** Copy [src] into the shared Pictures or Download folder through MediaStore (no permission needed on Android 10+). Returns a short description or null. */
    private fun saveToDevice(name: String, mime: String, src: java.io.File): String? {
        val dot = name.lastIndexOf('.')
        val file = name   // a name that already exists gets "(1)" added by Android
        val image = mime.startsWith("image/")
        val folder = if (image) "Pictures/Topz Studio" else "Download/Topz Studio"
        val coll = if (image) android.provider.MediaStore.Images.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
                   else android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, file)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(coll, values) ?: throw IllegalStateException("MediaStore refused the new file")
        try {
            contentResolver.openOutputStream(uri)?.use { o -> src.inputStream().use { it.copyTo(o) } } ?: throw IllegalStateException("cannot open")
            val done = android.content.ContentValues().apply { put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0) }
            contentResolver.update(uri, done, null, null)
        } catch (e: Throwable) { try { contentResolver.delete(uri, null, null) } catch (x: Throwable) { }; throw e }
        val n = src.length()
        return "$folder/$file (${if (n >= 1024) "${n / 1024} KB" else "$n bytes"})"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Theme.load(this); Lang.load(this); setTheme(Theme.activityStyle())
        super.onCreate(savedInstanceState)
        Theme.applyBars(this)
        Fonts.init(filesDir)
        val crashedBefore = java.io.File(filesDir, "crash.txt").exists()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { java.io.File(filesDir, "crash.txt").writeText(android.util.Log.getStackTraceString(e)) } catch (x: Exception) { }
            prevHandler?.uncaughtException(t, e)
        }
        layerMode = intent.getBooleanExtra("layerMode", false)
        val layerDoc = VectorBridge.doc
        var recovered: Doc? = null
        if (layerMode && layerDoc == null) {
            // The system ended the app while this editor was in the background: read back the copy kept in onPause.
            recovered = try {
                val j = JSONObject(java.io.File(filesDir, VectorBridge.FILE).readText())
                VectorBridge.beforeJson = j.getString("before"); VectorBridge.layerIndex = j.getInt("index")
                Doc.fromJson(j.getJSONObject("doc")).also { VectorBridge.doc = it }
            } catch (e: Throwable) { null }
            if (recovered == null) { finish(); return }
        }
        root = FrameLayout(this); cv = VecCanvas(this)
        root.addView(cv, FrameLayout.LayoutParams(-1, -1)); setContentView(root); Lang.view(root); restoreSettings(); if (crashedBefore) fullMode = false
        if (layerMode && layerDoc != null) { cv.loadProject(listOf(layerDoc), 0); toast(if (recovered != null) "Your vector layer was restored. Press Back when you are done." else "Editing a vector layer. Press Back when you are done.") } else restoreDoc()
        cv.onChange = { refreshers.forEach { it() } }
        cv.onText = { o, isNew -> textDialog(o, isNew) }
        addPanel("Toolbox", toolbox(), true)
        addPanel("Properties", propBar(), true)
        addPanel("Palette", palette(), true)
        addPanel("Objects", objectManager(), true)
        addPanel("Status", statusBar(), true)
        addPanel("Quick", quickBar(), false)
        cv.onStatus = { statusTv.text = it; fullStatus?.text = it }
        applyPanelPrefs()
        refreshers.add { updateFullUi() }
        cv.onTouching = { fadeFull(it) }
        root.postDelayed({ showCrashReport() }, 700)
        root.doOnLayout { cv.fit(); layoutPanels(); refreshers.forEach { it() } }
    }

    override fun onPause() {
        super.onPause(); if (::cv.isInitialized) saveUi()
        if (layerMode && ::cv.isInitialized) { VectorBridge.doc = cv.doc; keepLayerCopy() } else if (!layerMode) saveDoc()
    }

    /** A copy of the layer being edited, so it survives the system ending the app while another screen is in front. */
    private fun keepLayerCopy() {
        try {
            val j = JSONObject().put("before", VectorBridge.beforeJson).put("index", VectorBridge.layerIndex).put("doc", cv.doc.toJson())
            val tmp = java.io.File(filesDir, VectorBridge.FILE + ".tmp"); tmp.writeText(j.toString())
            val f = java.io.File(filesDir, VectorBridge.FILE); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        } catch (e: Throwable) { }
    }

    private fun autosaveFile() = java.io.File(filesDir, "autosave.vdt")

    /** Autosave the current drawing to the app's private storage (no permission needed); an empty drawing clears it. */
    private fun saveDoc() {
        if (!::cv.isInitialized) return
        try {
            val f = autosaveFile()
            if (cv.pages.size == 1 && cv.doc.objs.isEmpty()) { f.delete(); return }
            val tmp = java.io.File(filesDir, "autosave.tmp")
            tmp.writeText(cv.projectJson().toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            getSharedPreferences("vd", MODE_PRIVATE).edit().putInt("activeLayer", cv.activeLayer).apply()
        } catch (e: Throwable) { }
    }

    private fun restoreDoc() {
        val f = autosaveFile(); if (!f.exists()) return
        try {
            val (pl, pc) = Project.fromJson(JSONObject(f.readText())); cv.loadProject(pl, pc)
            cv.activeLayer = getSharedPreferences("vd", MODE_PRIVATE).getInt("activeLayer", 0).coerceIn(0, cv.doc.layers.lastIndex)
            toast("Restored your last drawing")
        } catch (e: Throwable) { f.delete() }
    }

    private fun newDrawing() {
        if (layerMode) { toast("Not available while editing a vector layer"); return }
        if (cv.pages.size == 1 && cv.doc.objs.isEmpty()) { cv.newDoc(Doc()); return }
        trBuilder(this).setTitle("New drawing?").setMessage("The current drawing will be replaced. Save it first if you need it.")
            .setPositiveButton("New") { _, _ -> cv.newDoc(Doc()) }.setNegativeButton("Cancel", null).show()
    }

    private fun colStr(c: Int?) = c?.toString() ?: "none"

    /** Persist tool settings, snapping options, default style and the panel arrangement. */
    private fun saveUi() {
        if (!::cv.isInitialized || root.width == 0) return
        val e = getSharedPreferences("vd", MODE_PRIVATE).edit(); val st = cv.style
        e.putBoolean("snapGrid", cv.snapGrid).putBoolean("snapGuides", cv.snapGuides).putBoolean("snapObjs", cv.snapObjs).putBoolean("smartGuides", cv.smartGuides)
            .putBoolean("showGrid", cv.showGrid).putBoolean("lockRatio", cv.lockRatio)
            .putInt("meshRows", cv.meshRows).putInt("meshCols", cv.meshCols).putInt("polySides", cv.polySides).putInt("starPts", cv.starPts)
            .putInt("palMode", palMode).putString("tool", cv.tool.name)
            .putInt("bg", cv.bgColor).putInt("gridc", cv.gridColor).putInt("gridA", cv.gridAlpha).putInt("guidec", cv.guideColor).putInt("selc", cv.selColor)
            .putFloat("snapR", cv.snapRadius).putBoolean("snapN", cv.snapNodes).putBoolean("snapC", cv.snapCenters).putBoolean("snapE", cv.snapEdges)
            .putBoolean("fullMode", fullMode).putBoolean("leftH", leftHanded).putBoolean("pressure", cv.pressureStroke).putInt("lassoMode", cv.lassoMode).putBoolean("rulers", cv.showRulers).putBoolean("tapG", cv.tapGestures).putFloat("hScale", cv.handleScale).putFloat("fhEps", cv.freehandEps).putInt("undoN", cv.undoLimit).putFloat("pAlpha", panelAlpha).putInt("iconDp", iconDp)
            .putString("st_fill", colStr(st.fill)).putString("st_fill2", colStr(st.fill2)).putString("st_stroke", colStr(st.stroke))
            .putFloat("st_sw", st.strokeW).putInt("st_cap", st.cap).putInt("st_join", st.join).putInt("st_dash", st.dash)
            .putBoolean("st_arrow", st.arrow).putFloat("st_alpha", st.alpha).putBoolean("st_shadow", st.shadow)
        val w = root.width.toFloat(); val h = root.height.toFloat()
        for ((n, p) in panels) {
            val vis = if (panelsHidden && n != "Quick") n !in hiddenBefore else !p.collapsed
            e.putFloat("p_${n}_x", (if (p.collapsed) p.expX else p.x) / w).putFloat("p_${n}_y", (if (p.collapsed) p.expY else p.y) / h).putBoolean("p_${n}_vis", vis)
                .putBoolean("p_${n}_vert", (p.content as? AdaptiveScroll)?.isVerticalNow() ?: false)
                .putInt("p_${n}_w", if (p.collapsed) p.expW else p.layoutParams.width).putInt("p_${n}_h", if (p.collapsed) p.expH else p.layoutParams.height)
        }
        e.putInt("ref_w", root.width).putInt("ref_h", root.height).putInt("layout_v", 2).apply()
    }

    private fun restoreSettings() {
        val sp = getSharedPreferences("vd", MODE_PRIVATE); val st = cv.style
        fun col(key: String, def: Int?): Int? = if (!sp.contains(key)) def else sp.getString(key, "none")?.toIntOrNull()
        cv.snapGrid = sp.getBoolean("snapGrid", true); cv.snapGuides = sp.getBoolean("snapGuides", true); cv.snapObjs = sp.getBoolean("snapObjs", false); cv.smartGuides = sp.getBoolean("smartGuides", true)
        cv.showGrid = sp.getBoolean("showGrid", true); cv.lockRatio = sp.getBoolean("lockRatio", true)
        cv.meshRows = sp.getInt("meshRows", 3).coerceIn(2, 8); cv.meshCols = sp.getInt("meshCols", 3).coerceIn(2, 8)
        cv.polySides = sp.getInt("polySides", 6).coerceIn(3, 30); cv.starPts = sp.getInt("starPts", 5).coerceIn(3, 30)
        palMode = sp.getInt("palMode", 0).coerceIn(0, 3)
        cv.bgColor = sp.getInt("bg", cv.bgColor); cv.gridColor = sp.getInt("gridc", cv.gridColor); cv.gridAlpha = sp.getInt("gridA", cv.gridAlpha).coerceIn(5, 100)
        cv.guideColor = sp.getInt("guidec", cv.guideColor); cv.selColor = sp.getInt("selc", cv.selColor)
        cv.snapRadius = sp.getFloat("snapR", cv.snapRadius).coerceIn(4f, 30f); cv.snapNodes = sp.getBoolean("snapN", true)
        cv.snapCenters = sp.getBoolean("snapC", false); cv.snapEdges = sp.getBoolean("snapE", false)
        fullMode = sp.getBoolean("fullMode", false); leftHanded = sp.getBoolean("leftH", false); cv.pressureStroke = sp.getBoolean("pressure", true); cv.lassoMode = sp.getInt("lassoMode", 2).coerceIn(0, 2); cv.showRulers = sp.getBoolean("rulers", true); cv.tapGestures = sp.getBoolean("tapG", true); cv.handleScale = sp.getFloat("hScale", 1f).coerceIn(0.6f, 2f); cv.freehandEps = sp.getFloat("fhEps", cv.freehandEps).coerceIn(1f, 10f); cv.undoLimit = sp.getInt("undoN", cv.undoLimit).coerceIn(10, 200)
        panelAlpha = sp.getFloat("pAlpha", panelAlpha).coerceIn(0.3f, 1f); iconDp = sp.getInt("iconDp", iconDp).coerceIn(24, 44)
        cv.applyTheme()
        st.fill = col("st_fill", st.fill); st.fill2 = col("st_fill2", null); st.stroke = col("st_stroke", st.stroke)
        st.strokeW = sp.getFloat("st_sw", st.strokeW); st.cap = sp.getInt("st_cap", 0).coerceIn(0, 2); st.join = sp.getInt("st_join", 0).coerceIn(0, 2)
        st.dash = sp.getInt("st_dash", 0).coerceIn(0, 3); st.arrow = sp.getBoolean("st_arrow", false)
        st.alpha = sp.getFloat("st_alpha", 1f); st.shadow = sp.getBoolean("st_shadow", false)
        try { cv.tool = Tool.valueOf(sp.getString("tool", "PICK") ?: "PICK") } catch (e: Exception) { }
    }

    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); root.postDelayed({ layoutPanels() }, 250) }

    private fun addPanel(name: String, content: View, closable: Boolean) {
        val d = Dockable(this, name, content, closable)
        d.onDropped = { onDropped(it) }; d.onHeaderTap = { if (it.collapsed) expand(it) else panelMenuFor(it) }
        d.onFlyout = { p, v -> showFlyout(p, v) }; d.onMinimize = { collapse(it) }
        d.onResized = { p -> p.dock(); bump(p, panels.values); reflow() }
        if (name == "Toolbox") d.enableBottomGrip(dp(28), dp(120))
        if (name == "Palette") d.enableBottomGrip(dp(28), dp(120))
        panels[name] = d
        root.addView(d, FrameLayout.LayoutParams(-2, -2))
    }

    private fun nameOf(d: Dockable) = panels.entries.firstOrNull { it.value === d }?.key ?: ""

    private fun setSize(n: String, w: Int, h: Int) {
        panels[n]?.let { p ->
            if (p.collapsed) { p.expW = w; p.expH = h; p.fit(w, h) }
            else { p.layoutParams = (p.layoutParams as FrameLayout.LayoutParams).also { it.width = w; it.height = h }; p.fit(w, h) }
        }
    }

    private fun toolboxW() = dp(iconDp + 28)

    private fun defSize(n: String, w: Int, h: Int): Pair<Int, Int> = when (n) {
        "Properties", "Status" -> w to ViewGroup.LayoutParams.WRAP_CONTENT
        "Palette" -> dp(52) to (h * 0.7f).toInt()
        "Toolbox" -> toolboxW() to (h * 0.55f).toInt()
        "Objects" -> dp(230) to (h * 0.5f).toInt()
        else -> ViewGroup.LayoutParams.WRAP_CONTENT to ViewGroup.LayoutParams.WRAP_CONTENT
    }

    /** Default arrangement: Properties top, Status bottom, Toolbox left, Palette right (vertical) - docked, so the canvas shrinks; nothing overlaps. */
    private fun layoutPanels(reset: Boolean = false) {
        val w = root.width; val h = root.height
        val sp = getSharedPreferences("vd", MODE_PRIVATE)
        panels.values.forEach { it.collapseTo(false) }
        // restore the saved arrangement if the screen size is unchanged
        if (!reset && sp.getInt("layout_v", 0) >= 2 && sp.contains("p_Toolbox_x") && abs(sp.getInt("ref_w", 0) - w) <= 2 && abs(sp.getInt("ref_h", 0) - h) <= 2) {
            for ((n, p) in panels) {
                (p.content as? AdaptiveScroll)?.setVertical(sp.getBoolean("p_${n}_vert", false))
                val d = defSize(n, w, h)
                var sw = sp.getInt("p_${n}_w", d.first); var sh = sp.getInt("p_${n}_h", d.second)
                if ((n == "Toolbox" || n == "Objects") && (sw <= 0 || sh <= 0)) { sw = d.first; sh = d.second }
                setSize(n, sw, sh)
                p.visibility = View.VISIBLE
            }
            root.postDelayed({
                for ((n, p) in panels) { p.x = sp.getFloat("p_${n}_x", 0f) * w; p.y = sp.getFloat("p_${n}_y", 0f) * h }
                resolveAll()
                for ((n, p) in panels) if (n != "Quick" && !sp.getBoolean("p_${n}_vis", true)) collapse(p)
                reflow(); if (fullMode) applyLayoutMode(); cv.postDelayed({ cv.fit() }, 80)
            }, 100)
            return
        }
        if (reset) { panelsHidden = false; hiddenBefore.clear() }
        val hideObjects = reset || !sp.contains("p_Objects_vis")
        (panels["Palette"]?.content as? AdaptiveScroll)?.setVertical(true)
        (panels["Properties"]?.content as? AdaptiveScroll)?.setVertical(false)
        (panels["Status"]?.content as? AdaptiveScroll)?.setVertical(false)
        for (n in panels.keys) { val d = defSize(n, w, h); setSize(n, d.first, d.second) }
        root.postDelayed({
            val top = panels["Properties"]?.height ?: 0; val gap = dp(6)
            panels["Properties"]?.let { it.x = 0f; it.y = 0f }
            panels["Status"]?.let { it.x = 0f; it.y = (h - it.height).toFloat() }
            panels["Toolbox"]?.let { it.x = 0f; it.y = (top + gap).toFloat() }
            panels["Palette"]?.let { it.x = (w - it.width).toFloat(); it.y = (top + gap).toFloat() }
            panels["Quick"]?.let { it.x = (w - it.width - dp(70)).toFloat(); it.y = (top + gap).toFloat() }
            panels["Objects"]?.let { it.x = (w - it.width - dp(70)).toFloat(); it.y = (top + gap + dp(50)).toFloat() }
            resolveAll(); if (hideObjects) panels["Objects"]?.let { collapse(it) }; reflow(); if (fullMode) applyLayoutMode(); cv.postDelayed({ cv.fit() }, 80)
        }, 100)
    }

    /** Which edge a panel is docked to: 0 none (floating), 1 left, 2 right, 3 top, 4 bottom. Only strip-like panels count. */
    private fun sideOf(p: Dockable): Int {
        if (p.visibility != View.VISIBLE || p.collapsed || p.width == 0 || root.width == 0) return 0
        val w = root.width.toFloat(); val h = root.height.toFloat(); val tol = 3f
        val l = p.x <= tol; val r = p.x + p.width >= w - tol; val t = p.y <= tol; val b = p.y + p.height >= h - tol
        val fw = p.width / w; val fh = p.height / h
        val vert = (l || r) && fh >= 0.45f && fw <= 0.45f
        val horiz = (t || b) && fw >= 0.45f && fh <= 0.45f
        return when {
            vert && horiz -> if (fh >= fw) (if (l) 1 else 2) else (if (t) 3 else 4)
            vert -> if (l) 1 else 2
            horiz -> if (t) 3 else 4
            else -> 0
        }
    }

    /** Resize the canvas so docked panels no longer cover it (keeps the drawing visually stationary). */
    private fun reflow() {
        var l = 0; var r = 0; var t = 0; var b = 0
        for (p in panels.values) when (sideOf(p)) { 1 -> l = max(l, p.width); 2 -> r = max(r, p.width); 3 -> t = max(t, p.height); 4 -> b = max(b, p.height) }
        val lp = cv.layoutParams as FrameLayout.LayoutParams
        if (lp.leftMargin == l && lp.rightMargin == r && lp.topMargin == t && lp.bottomMargin == b) return
        cv.panX -= (l - lp.leftMargin); cv.panY -= (t - lp.topMargin)
        lp.setMargins(l, t, r, b); cv.layoutParams = lp; cv.invalidate()
    }

    private fun rectOf(p: Dockable) = RectF(p.x, p.y, p.x + p.width, p.y + p.height)
    private fun overlap(a: RectF, b: RectF) = a.left < b.right - 1f && a.right > b.left + 1f && a.top < b.bottom - 1f && a.bottom > b.top + 1f

    /** Snap a panel flush against neighbouring panels (and align edges) when released close to them. */
    private fun magnet(d: Dockable) {
        val t = dp(14).toFloat(); val r = rectOf(d)
        for (q in panels.values) {
            if (q === d || q.visibility != View.VISIBLE) continue
            val o = rectOf(q); val vOver = r.top < o.bottom && r.bottom > o.top; val hOver = r.left < o.right && r.right > o.left
            if (vOver && abs(r.left - o.right) < t) d.x = o.right
            else if (vOver && abs(r.right - o.left) < t) d.x = o.left - d.width
            else if (abs(r.left - o.left) < t && !vOver) d.x = o.left
            if (hOver && abs(r.top - o.bottom) < t) d.y = o.bottom
            else if (hOver && abs(r.bottom - o.top) < t) d.y = o.top - d.height
            else if (abs(r.top - o.top) < t && !hOver) d.y = o.top
        }
    }

    /** If the panel overlaps another visible panel, move it to the nearest free spot (flush beside a neighbour, or anywhere free). */
    private fun bump(p: Dockable, all: Collection<Dockable>) {
        val others = all.filter { it !== p && it.visibility == View.VISIBLE }
        val w = p.width.toFloat(); val h = p.height.toFloat(); val sw = root.width.toFloat(); val sh = root.height.toFloat()
        if (w <= 0f || others.none { overlap(rectOf(p), rectOf(it)) }) return
        var bestX = p.x; var bestY = p.y; var bestD = Float.MAX_VALUE
        fun consider(x0: Float, y0: Float) {
            val x = x0.coerceIn(0f, max(0f, sw - w)); val y = y0.coerceIn(0f, max(0f, sh - h)); val r = RectF(x, y, x + w, y + h)
            if (others.none { overlap(r, rectOf(it)) }) { val d = hypot(x - p.x, y - p.y); if (d < bestD) { bestD = d; bestX = x; bestY = y } }
        }
        for (q in others) { val o = rectOf(q); consider(o.right, p.y); consider(o.left - w, p.y); consider(p.x, o.bottom); consider(p.x, o.top - h) }
        if (bestD == Float.MAX_VALUE) {
            val step = dp(16).toFloat(); var yy = 0f
            while (yy <= sh - h) { var xx = 0f; while (xx <= sw - w) { consider(xx, yy); xx += step }; yy += step }
        }
        if (bestD != Float.MAX_VALUE) { p.x = bestX; p.y = bestY }
    }

    /** Later panels in this priority order are moved out of the way of earlier ones. */
    private fun resolveAll() {
        val order = listOf("Properties", "Status", "Toolbox", "Palette", "Quick", "Objects").mapNotNull { panels[it] }
        for (i in 1 until order.size) bump(order[i], order.subList(0, i))
    }

    /** After a drop: flip adaptive panels (Properties / Palette / Status) between strip and column to suit the edge, then tidy up. */
    private fun onDropped(d: Dockable) {
        val w = root.width; val h = root.height; val tol = 3f; val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val fl = d.x <= tol; val fr = d.x + d.width >= w - tol; val ft = d.y <= tol; val fb = d.y + d.height >= h - tol
        val name = nameOf(d); val ad = d.content as? AdaptiveScroll
        val finish = {
            if (fl) d.x = 0f; if (fr) d.x = (w - d.width).toFloat(); if (ft) d.y = 0f; if (fb) d.y = (h - d.height).toFloat()
            d.dock(); magnet(d); bump(d, panels.values); reflow()
        }
        if (ad != null && (fl || fr) && !ft && !fb) {
            ad.setVertical(true); setSize(name, dp(if (name == "Properties") 150 else 60), (h * 0.7f).toInt()); d.postDelayed({ finish() }, 80)
        } else if (ad != null && (ft || fb) && !fl && !fr) {
            ad.setVertical(false); setSize(name, w, wrap); d.postDelayed({ finish() }, 80)
        } else finish()
    }

    /** side: 1 left, 2 right, 3 top, 4 bottom. */
    private fun dockTo(d: Dockable, side: Int) {
        val w = root.width; val h = root.height; val name = nameOf(d); val ad = d.content as? AdaptiveScroll; val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        if (ad != null && (side == 1 || side == 2)) { ad.setVertical(true); setSize(name, dp(if (name == "Properties") 150 else 60), (h * 0.7f).toInt()) }
        if (ad != null && (side == 3 || side == 4)) { ad.setVertical(false); setSize(name, w, wrap) }
        d.postDelayed({
            when (side) { 1 -> d.x = 0f; 2 -> d.x = (w - d.width).toFloat(); 3 -> d.y = 0f; 4 -> d.y = (h - d.height).toFloat() }
            if (ad != null && (side == 3 || side == 4)) d.x = 0f
            if (side == 1 || side == 2) d.y = d.y.coerceIn(0f, (h - d.height).toFloat().coerceAtLeast(0f))
            if (side == 3 || side == 4) d.x = d.x.coerceIn(0f, (w - d.width).toFloat().coerceAtLeast(0f))
            bump(d, panels.values); reflow()
        }, 80)
    }

    private fun resizeBy(d: Dockable, f: Float) {
        val nw = (d.width * f).toInt().coerceIn(d.minW, root.width); val nh = (d.height * f).toInt().coerceIn(d.minH, root.height)
        setSize(nameOf(d), nw, nh)
        d.postDelayed({
            d.x = d.x.coerceIn(0f, max(0f, (root.width - d.width).toFloat())); d.y = d.y.coerceIn(0f, max(0f, (root.height - d.height).toFloat()))
            bump(d, panels.values); reflow()
        }, 80)
    }

    private fun panelMenuFor(d: Dockable) {
        val name = nameOf(d)
        val items = mutableListOf<Pair<String, () -> Unit>>(
            "Dock left" to { dockTo(d, 1) }, "Dock right" to { dockTo(d, 2) }, "Dock top" to { dockTo(d, 3) }, "Dock bottom" to { dockTo(d, 4) },
            "Bigger" to { resizeBy(d, 1.25f) }, "Smaller" to { resizeBy(d, 0.8f) })
        if (name != "Quick") items.add("Collapse to title" to { collapse(d) })
        menu("$name panel", items)
    }

    /** "Hide" = collapse to the title bar, so the title stays on screen and can be tapped to bring the panel back. */
    private fun collapse(d: Dockable) {
        if (d.collapsed) return
        val lp = d.layoutParams as FrameLayout.LayoutParams
        d.anchorR = d.x + d.width >= root.width - 3f; d.anchorB = d.y + d.height >= root.height - 3f
        d.expW = lp.width; d.expH = lp.height; d.expX = d.x; d.expY = d.y
        d.collapseTo(true)
        lp.width = ViewGroup.LayoutParams.WRAP_CONTENT; lp.height = ViewGroup.LayoutParams.WRAP_CONTENT; d.layoutParams = lp
        d.postDelayed({
            d.x = if (d.anchorR) (root.width - d.width).toFloat() else d.expX
            d.y = if (d.anchorB) (root.height - d.height).toFloat() else d.expY
            bump(d, panels.values); reflow()
        }, 80)
    }

    private fun expand(d: Dockable) {
        if (!d.collapsed) return
        d.collapseTo(false); setSize(nameOf(d), d.expW, d.expH)
        d.bringToFront()
        d.postDelayed({
            d.x = if (d.anchorR) (root.width - d.width).toFloat() else d.expX
            d.y = if (d.anchorB) (root.height - d.height).toFloat() else d.expY
            d.x = d.x.coerceIn(0f, max(0f, (root.width - d.width).toFloat())); d.y = d.y.coerceIn(0f, max(0f, (root.height - d.height).toFloat()))
            bump(d, panels.values); reflow()
        }, 80)
    }

    private fun toolFlyout(dismiss: () -> Unit): View {
        val g = GridLayout(this).apply { columnCount = 4; setPadding(dp(6), dp(6), dp(6), dp(6)) }
        for (t in Tool.values()) {
            val on = cv.tool == t
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(4), dp(6), dp(4), dp(4))
                layoutParams = GridLayout.LayoutParams().apply { width = dp(70); height = ViewGroup.LayoutParams.WRAP_CONTENT; setMargins(dp(2), dp(2), dp(2), dp(2)) }
                background = GradientDrawable().apply { setColor(if (on) GOLD else Theme.OVERLAY); cornerRadius = dp(8).toFloat() }
            }
            cell.addView(IconView(this, t.icon).also { it.isSelected = on }, LinearLayout.LayoutParams(dp(30), dp(30)))
            cell.addView(TextView(this).apply { text = t.label; textSize = 9f; gravity = Gravity.CENTER; maxLines = 2; setTextColor(if (on) Theme.ON_GOLD else Theme.WHITE) }, LinearLayout.LayoutParams(-1, -2))
            cell.setOnClickListener { cv.tool = t; dismiss() }
            cell.setOnLongClickListener { dismiss(); toolOptions(t); true }
            g.addView(cell)
        }
        return ScrollView(this).apply { addView(g) }
    }

    private fun paletteFlyout(dismiss: () -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(6), dp(6), dp(6)) }
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val grid = GridLayout(this).apply { columnCount = 6 }
        fun fill(mode: Int) {
            grid.removeAllViews()
            for (c in paletteColors(mode)) {
                val v = View(this); setSwatch(v, c)
                v.layoutParams = GridLayout.LayoutParams().apply { width = dp(36); height = dp(36); setMargins(dp(3), dp(3), dp(3), dp(3)) }
                v.setOnClickListener { cv.setFill(c); dismiss() }
                v.setOnLongClickListener { cv.setStroke(c); dismiss(); true }
                grid.addView(v)
            }
        }
        listOf("RGB", "CMYK", "HSV", "Custom").forEachIndexed { i, n -> tabs.addView(chip(n) { fill(i) }) }
        fill(palMode.coerceIn(0, 3))
        box.addView(tabs); box.addView(ScrollView(this).apply { addView(grid) })
        box.addView(TextView(this).apply { text = "Tap = fill · long-press = outline"; textSize = 10f; setTextColor(Theme.MUTED); setPadding(dp(4), dp(4), dp(4), 0) })
        return box
    }

    private fun quickFlyout(dismiss: () -> Unit): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(6), dp(6), dp(6)) }
        val items = listOf<Pair<String, () -> Unit>>("☰  Menu" to { mainMenu() }, "↶  Undo" to { cv.undo() }, "↷  Redo" to { cv.redo() },
            "✓  Finish path" to { cv.finishPen() }, "⛶  Fit page" to { cv.fit() }, "◩  Collapse / show panels" to { togglePanels() }, "▤  Tidy collapsed titles" to { tidyCollapsed() }, "▦  Pages…" to { pagesMenu() })
        for ((t, a) in items) col.addView(chip(t) { dismiss(); a() })
        return col
    }

    /** ▾ on a panel: a small popup showing everything in that panel (all tool icons, all colours, all controls). */
    private fun showFlyout(d: Dockable, anchor: View) {
        val name = nameOf(d); val pop = PopupWindow(this); var lent = false
        val dismiss = { pop.dismiss() }
        val body: View = when (name) {
            "Toolbox" -> toolFlyout(dismiss)
            "Palette" -> paletteFlyout(dismiss)
            "Quick" -> quickFlyout(dismiss)
            else -> { val c = d.lendContent() ?: return; lent = true; FrameLayout(this).apply { addView(c, FrameLayout.LayoutParams(-2, -2)) } }
        }
        val holder = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(Theme.FLOAT_BG); cornerRadius = dp(10).toFloat(); setStroke(1, Theme.FLOAT_STROKE) }
            setPadding(dp(4), dp(4), dp(4), dp(4)); addView(body)
        }
        val dm = resources.displayMetrics
        holder.measure(View.MeasureSpec.makeMeasureSpec(minOf((dm.widthPixels * 0.94f).toInt(), dp(340)), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec((dm.heightPixels * 0.7f).toInt(), View.MeasureSpec.AT_MOST))
        val pw = holder.measuredWidth; val ph = holder.measuredHeight
        pop.contentView = holder; pop.width = pw; pop.height = ph
        pop.isFocusable = true; pop.isOutsideTouchable = true; pop.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        pop.setOnDismissListener { if (lent) d.returnContent() }
        val loc = IntArray(2); anchor.getLocationOnScreen(loc)
        val xoff = if (loc[0] + pw > dm.widthPixels) dm.widthPixels - pw - loc[0] else 0
        val yoff = if (loc[1] + anchor.height + ph > dm.heightPixels) -(anchor.height + ph) else 0
        pop.showAsDropDown(anchor, xoff, yoff)
    }

    /** Line the collapsed title bars up along the top of the canvas area so none hide behind or on top of another. */
    private fun tidyCollapsed() {
        val lp = cv.layoutParams as FrameLayout.LayoutParams
        val gap = dp(6); val left = lp.leftMargin + gap; val right = root.width - lp.rightMargin - gap
        var x = left.toFloat(); var y = (lp.topMargin + gap).toFloat(); var rowH = 0f
        for (p in panels.values.filter { it.collapsed }.sortedBy { it.x }) {
            if (x > left && x + p.width > right) { x = left.toFloat(); y += rowH + gap; rowH = 0f }
            p.x = x; p.y = y; p.anchorR = false; p.anchorB = false
            x += p.width + gap; rowH = max(rowH, p.height.toFloat())
        }
        for (p in panels.values.filter { it.collapsed }) bump(p, panels.values)
    }

    private fun applyPanelPrefs() { panels.values.forEach { it.setPanelAlpha(panelAlpha) }; iconSizeApplier(iconDp); appliedIcon = iconDp }

    /** Apply the live values from the Settings dialog. */
    private fun applySettings() {
        cv.applyTheme(); panels.values.forEach { it.setPanelAlpha(panelAlpha) }
        if (iconDp != appliedIcon) {
            appliedIcon = iconDp; iconSizeApplier(iconDp)
            setSize("Toolbox", toolboxW(), panels["Toolbox"]?.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT)
            root.postDelayed({ panels["Toolbox"]?.let { bump(it, panels.values) }; reflow() }, 100)
        }
    }

    private fun panelWidthDp(n: String, def: Int): Int { val w = panels[n]?.width ?: 0; return if (w > 0) (w / resources.displayMetrics.density).toInt() else def }

    /** Set a column panel's width (dp); a panel on the right edge keeps its right edge, and its content follows. */
    private fun setPanelWidthDp(n: String, wDp: Int) {
        val p = panels[n] ?: return
        if (p.collapsed || root.width <= 0) return
        val w = dp(wDp).coerceIn(p.minW, root.width); val atRight = p.x + p.width >= root.width - 3
        setSize(n, w, p.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT)
        p.postDelayed({ if (atRight) p.x = (root.width - p.width).toFloat(); p.dock(); bump(p, panels.values); reflow() }, 60)
    }

    private fun resetSettings() {
        cv.bgColor = Theme.CANVAS_BG; cv.gridColor = Color.BLACK; cv.gridAlpha = 15; cv.guideColor = 0xFF00BCD4.toInt(); cv.selColor = Theme.METAL
        cv.snapRadius = 10f; cv.snapNodes = true; cv.snapCenters = false; cv.snapEdges = false; cv.freehandEps = 2f; cv.undoLimit = 60; cv.handleScale = 1f; cv.showRulers = true; cv.tapGestures = true; cv.pressureStroke = true
        panelAlpha = 0.93f; iconDp = 30; applySettings(); setPanelWidthDp("Toolbox", 58); setPanelWidthDp("Palette", 52)
    }

    private fun settingsDialog() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        fun head(t: String) = col.addView(TextView(this).apply { text = t; setTextColor(Theme.METAL); textSize = 13f; setPadding(0, dp(14), 0, dp(4)) })
        fun colorRow(name: String, get: () -> Int, set: (Int) -> Unit) {
            val sw = View(this); setSwatch(sw, get() or (0xFF shl 24))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply { text = name }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            sw.setOnClickListener { pickColor(get() or (0xFF shl 24)) { c -> set(c); setSwatch(sw, c); applySettings() } }
            row.addView(sw, LinearLayout.LayoutParams(dp(44), dp(30))); col.addView(row)
        }
        fun slider(name: String, lo: Int, hi: Int, get: () -> Int, set: (Int) -> Unit, unit: String) {
            val tv = TextView(this).apply { text = "$name: ${get()}$unit" }
            val sb = SeekBar(this)
            sb.max = hi - lo; sb.progress = (get() - lo).coerceIn(0, hi - lo)
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { set(p + lo); tv.text = "$name: ${p + lo}$unit"; if (u) applySettings() }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
            col.addView(tv); col.addView(sb)
        }
        fun check(name: String, get: () -> Boolean, set: (Boolean) -> Unit) {
            col.addView(CheckBox(this).apply { text = name; isChecked = get(); setOnCheckedChangeListener { _, v -> set(v); applySettings() } })
        }
        head("Canvas")
        colorRow("Background", { cv.bgColor }, { cv.bgColor = it })
        colorRow("Grid", { cv.gridColor }, { cv.gridColor = it })
        colorRow("Guides", { cv.guideColor }, { cv.guideColor = it })
        colorRow("Selection & handles", { cv.selColor }, { cv.selColor = it })
        slider("Grid opacity", 5, 100, { cv.gridAlpha }, { cv.gridAlpha = it }, "%")
        slider("Touch handle size", 60, 200, { (cv.handleScale * 100).toInt() }, { cv.handleScale = it / 100f }, "%")
        head("Panels")
        slider("Panel opacity", 30, 100, { (panelAlpha * 100).toInt() }, { panelAlpha = it / 100f }, "%")
        slider("Toolbox width", 28, 100, { panelWidthDp("Toolbox", 58) }, { setPanelWidthDp("Toolbox", it) }, " dp")
        slider("Palette width", 28, 140, { panelWidthDp("Palette", 52) }, { setPanelWidthDp("Palette", it) }, " dp")
        col.addView(TextView(this).apply { text = "Icons and colour swatches follow the panel width. Drag the bar at the bottom of the Toolbox or Palette to change its height (drag sideways to change its width)."; textSize = 11f })
        head("Snapping")
        slider("Snap radius", 4, 30, { cv.snapRadius.toInt() }, { cv.snapRadius = it.toFloat() }, " px")
        check("To object nodes", { cv.snapNodes }, { cv.snapNodes = it })
        check("To object centres", { cv.snapCenters }, { cv.snapCenters = it })
        check("To object edges & corners", { cv.snapEdges }, { cv.snapEdges = it })
        col.addView(TextView(this).apply { text = "Object snapping is switched on with “Objects” in the status bar."; textSize = 11f })
        head("Layout")
        check("Full canvas layout (small buttons + popup menus)", { fullMode }, { setLayout(it) })
        check("Left-handed (mirror the buttons)", { leftHanded }, { leftHanded = it; if (fullMode) applyLayoutMode() })
        head("View & gestures")
        check("Show rulers (drag from a ruler to make a guide)", { cv.showRulers }, { cv.showRulers = it })
        check("Two-finger tap = undo, three-finger tap = redo", { cv.tapGestures }, { cv.tapGestures = it })
        check("Stylus pressure changes Freehand width", { cv.pressureStroke }, { cv.pressureStroke = it })
        head("Drawing")
        slider("Freehand smoothing", 1, 10, { cv.freehandEps.toInt() }, { cv.freehandEps = it.toFloat() }, " px")
        slider("Undo steps", 10, 200, { cv.undoLimit }, { cv.undoLimit = it }, "")
        lateinit var dlg: AlertDialog
        col.addView(Button(this).apply { text = "Reset to defaults"; setOnClickListener { resetSettings(); dlg.dismiss(); settingsDialog() } })
        dlg = trBuilder(this).setTitle("Settings").setView(ScrollView(this).apply { addView(col) }).setPositiveButton("Done", null)
            .setOnDismissListener { saveUi() }.create()
        dlg.show()
    }

    // ---------- small UI helpers ----------
    private fun chip(text: String, onClick: () -> Unit) = TextView(this).apply {
        this.text = text; setTextColor(Theme.WHITE); textSize = 12f; gravity = Gravity.CENTER
        setPadding(dp(9), dp(6), dp(9), dp(6)); minWidth = dp(34)
        background = GradientDrawable().apply { setColor(Theme.OVERLAY2); cornerRadius = dp(6).toFloat() }
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
    }
    private fun swatch(onClick: () -> Unit) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(3), dp(2), dp(3), dp(2)) }; setOnClickListener { onClick() }
    }
    private fun setSwatch(v: View, c: Int?) { v.background = GradientDrawable().apply { setColor(c ?: 0x00000000); setStroke(dp(2), if (c == null) 0xFFFF5555.toInt() else Color.WHITE); cornerRadius = dp(5).toFloat() } }
    private fun field(width: Int = 64, hint: String = "") = EditText(this).apply {
        setTextColor(Theme.WHITE); setHintTextColor(Theme.HINT); textSize = 12f; this.hint = hint; setSingleLine()
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        imeOptions = EditorInfo.IME_ACTION_DONE; layoutParams = LinearLayout.LayoutParams(dp(width), -2)
    }
    private fun hscroll(row: LinearLayout): View = AdaptiveScroll(this, row)
    private fun label(t: String) = TextView(this).apply { text = t; setTextColor(Theme.MUTED); textSize = 11f; setPadding(dp(4), 0, dp(2), 0); gravity = Gravity.CENTER_VERTICAL }
    private fun obj() = cv.sel.firstOrNull() ?: cv.style
    private fun uf() = cv.doc.uf()
    private fun fmt(v: Float) = String.format(java.util.Locale.US, "%.2f", v)
    private fun f(s: CharSequence, d: Float) = s.toString().toFloatOrNull() ?: d

    private fun menu(title: String, items: List<Pair<String, () -> Unit>>) {
        treeOpen(title, items.map { (t, a) -> MNode(t, action = a) })
    }

    private fun numDialog(title: String, labels: List<String>, defaults: List<Float>, ok: (List<Float>) -> Unit) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val fs = labels.mapIndexed { i, l -> col.addView(TextView(this).apply { text = l }); field(200).also { it.setText(fmt(defaults[i]).trimEnd('0').trimEnd('.')); col.addView(it) } }
        trBuilder(this).setTitle(title).setView(col).setPositiveButton("OK") { _, _ -> ok(fs.mapIndexed { i, e -> f(e.text, defaults[i]) }) }.setNegativeButton("Cancel", null).show()
    }

    // ---------- Toolbox ----------
    private fun toolbox(): View {
        val grid = GridLayout(this).apply { columnCount = 1; setPadding(dp(4), dp(4), dp(4), dp(4)) }
        val icons = HashMap<Tool, FrameLayout>()
        for (t in Tool.values()) {
            val cell = FrameLayout(this).apply {
                layoutParams = GridLayout.LayoutParams().apply { width = dp(46); height = dp(46); setMargins(dp(2), dp(2), dp(2), dp(2)) }
                background = GradientDrawable().apply { setColor(Theme.OVERLAY); cornerRadius = dp(8).toFloat() }
                addView(IconView(context, t.icon), FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
                setOnClickListener { cv.tool = t; toast(when (t) { Tool.MESH -> "Mesh: drag points; select a point, then drag its handles to curve edges; tap a colour to paint"; Tool.LASSO -> "Lasso: tap a region to fill it, or drag a loop (long-press the tool for modes)"; Tool.CURVATURE -> "Curvature pen: tap points, the curve follows. Tap a point to switch smooth/corner, tap the first point to close, double-tap to finish"; Tool.WIDTH -> "Width: tap the selected path to add a width point, drag it sideways to widen, tap a point to remove it"; Tool.DIMENSION -> "Dimension: drag from one point to another to measure it (long-press the tool to change the offset)"; Tool.BUILDER -> "Shape Builder: select 2 or more overlapping shapes, then drag across the parts to merge them (long-press the tool for Erase)"; else -> t.label }) }
                setOnLongClickListener { toolOptions(t); true }
            }
            icons[t] = cell; grid.addView(cell)
        }
        refreshers.add {
            for ((t, c) in icons) {
                val on = cv.tool == t; c.getChildAt(0).isSelected = on
                (c.background as GradientDrawable).setColor(if (on) GOLD else Theme.OVERLAY); c.getChildAt(0).invalidate()
            }
        }
        // the buttons and icons follow the width of the panel: narrow the panel and they shrink, widen it and they grow
        fun fitCells(w: Int) {
            val narrow = w < dp(52); val pad = if (narrow) dp(2) else dp(4); val m = if (narrow) dp(1) else dp(2)
            val cellPx = (w - 2 * pad - 2 * m).coerceAtLeast(dp(14)); val ic = (cellPx * 0.65f).toInt().coerceAtLeast(dp(10))
            grid.setPadding(pad, pad, pad, pad)
            for (cell in icons.values) {
                (cell.layoutParams as GridLayout.LayoutParams).let { it.width = cellPx; it.height = cellPx; it.setMargins(m, m, m, m) }
                (cell.getChildAt(0).layoutParams as FrameLayout.LayoutParams).let { it.width = ic; it.height = ic }
                cell.requestLayout()
            }
        }
        iconSizeApplier = { }
        var lastW = -1
        return ScrollView(this).apply {
            isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(28)); addView(grid)
            addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ -> val w = r - l; if (w > 0 && w != lastW) { lastW = w; v.post { fitCells(w) } } }
        }
    }

    private fun toolOptions(t: Tool) {
        when (t) {
            Tool.POLYGON -> numDialog("Polygon", listOf("Sides (3-30)"), listOf(cv.polySides.toFloat())) { cv.polySides = it[0].toInt().coerceIn(3, 30) }
            Tool.STAR -> numDialog("Star", listOf("Points (3-30)"), listOf(cv.starPts.toFloat())) { cv.starPts = it[0].toInt().coerceIn(3, 30) }
            Tool.BASIC -> trBuilder(this).setTitle("Basic shape").setItems(Geo.BASIC.toTypedArray()) { _, i -> cv.basicIdx = i; cv.tool = Tool.BASIC }.show()
            Tool.NODE -> menu("Node operations", listOf(
                (if (cv.nodeAddMode) "Add node by tapping the line: ON (tap to turn off)" else "Add node by tapping the line: OFF (tap to turn on)") to { cv.nodeAddMode = !cv.nodeAddMode },
                "Add node at middle of segment" to { cv.nodeAdd() }, "Delete node" to { cv.nodeDelete() }, "Break at node" to { cv.nodeBreak() }, "Join / close path" to { cv.nodeJoin() },
                "Convert to curve" to { cv.nodeToCurve() }, "Convert to line" to { cv.nodeToLine() }, "Make smooth" to { cv.nodeSmooth() }, "Make cusp" to { cv.nodeCusp() }))
            Tool.LASSO -> menu("Lasso fill", listOf("Anywhere (plain loop)" to { cv.lassoMode = 2 }, "Only inside shapes" to { cv.lassoMode = 0 }, "Only the gaps between shapes" to { cv.lassoMode = 1 }))
            Tool.TRANS -> transMenu()
            Tool.MESH -> menu("Mesh fill", listOf(
                "Mesh size…" to { numDialog("Mesh vertices", listOf("Rows (2-8)", "Columns (2-8)"), listOf(cv.meshRows.toFloat(), cv.meshCols.toFloat())) { cv.meshRows = it[0].toInt().coerceIn(2, 8); cv.meshCols = it[1].toInt().coerceIn(2, 8); cv.meshApply() } },
                "Reset point positions" to { cv.meshReset() },
                "Straighten edges (reset handles)" to { cv.meshStraighten() },
                "Remove mesh" to { cv.meshClear() }))
            Tool.PEN, Tool.BEZIER, Tool.POLYLINE, Tool.BSPLINE, Tool.CURVATURE -> cv.finishPen()
            Tool.DIMENSION -> numDialog("Dimension", listOf("Offset of the dimension line (mm, negative = other side)"), listOf(cv.dimOffset)) { cv.dimOffset = it[0] }
            Tool.WIDTH -> menu("Width profile", listOf(
                "Taper both ends" to { cv.widthPreset(0) }, "Taper the end" to { cv.widthPreset(1) }, "Taper the start" to { cv.widthPreset(2) },
                "Bulge in the middle" to { cv.widthPreset(3) }, "Back to uniform width" to { cv.widthPreset(4) }))
            Tool.BUILDER -> menu("Shape Builder", listOf(
                (if (!cv.builderErase) "Merge regions (current)" else "Merge regions") to { cv.builderErase = false },
                (if (cv.builderErase) "Erase regions (current)" else "Erase regions") to { cv.builderErase = true }))
            else -> {}
        }
    }

    // ---------- Property bar ----------
    private fun propBar(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(2), dp(6), dp(2)) }
        val fillSw = swatch { pickColor(obj().fill ?: Color.WHITE) { cv.setFill(it) } }
        val strokeSw = swatch { pickColor(obj().stroke ?: Color.BLACK) { cv.setStroke(it) } }
        val wTxt = TextView(this).apply { setTextColor(Theme.WHITE); textSize = 12f; minWidth = dp(44); gravity = Gravity.CENTER }
        val capC = chip("Cap") { val n = (obj().cap + 1) % 3; cv.style.cap = n; cv.editSel { it.cap = n } }
        val joinC = chip("Join") { val n = (obj().join + 1) % 3; cv.style.join = n; cv.editSel { it.join = n } }
        val dashC = chip("Dash") { val n = (obj().dash + 1) % 4; cv.style.dash = n; cv.editSel { it.dash = n } }
        val arrC = chip("Arrow") { val n = !obj().arrow; cv.style.arrow = n; cv.editSel { it.arrow = n } }
        val shC = chip("Shadow") { val n = !obj().shadow; cv.style.shadow = n; cv.editSel { it.shadow = n } }
        val ratC = chip("Ratio🔒") { cv.lockRatio = !cv.lockRatio; refreshers.forEach { r -> r() } }
        val gradC = chip("Gradient") {
            menu("Fill", listOf("Uniform fill" to { cv.setFill2(null) }, "Gradient end colour…" to { pickColor(obj().fill2 ?: Color.WHITE) { c -> cv.setFill2(c) } },
                "Linear ⇄ radial" to { cv.editSel { o -> if (o.fill2 == null) o.fill2 = Color.WHITE; o.gradType = if (o.gradType == 0) 1 else 0 } },
                "Middle colour…" to { pickColor(obj().fillMid ?: Color.GRAY) { c -> cv.editSel { o -> if (o.fill2 == null) o.fill2 = Color.WHITE; o.fillMid = c } } },
                "Remove middle colour" to { cv.editSel { it.fillMid = null } },
                "Gradient angle…" to { numDialog("Angle (deg)", listOf("Angle"), listOf(obj().gradAngle)) { v -> cv.editSel { o -> if (o.fill2 == null) o.fill2 = Color.WHITE; o.gradAngle = v[0] } } }))
        }
        val alpha = SeekBar(this).apply {
            max = 100; progress = 100; layoutParams = LinearLayout.LayoutParams(dp(90), -2)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) { if (user) { cv.style.alpha = p / 100f; cv.editSel(false) { it.alpha = p / 100f } } }
                override fun onStartTrackingTouch(s: SeekBar) { if (cv.sel.isNotEmpty()) cv.checkpoint() }
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        val ex = field(); val ey = field(); val ew = field(); val eh = field()
        val applyBounds = { cv.setBounds(f(ex.text, 0f) * uf(), f(ey.text, 0f) * uf(), f(ew.text, 1f) * uf(), f(eh.text, 1f) * uf()) }
        listOf(ex, ey, ew, eh).forEach { e -> e.setOnEditorActionListener { _, _, _ -> applyBounds(); e.clearFocus(); true } }
        val unitC = chip("mm") { menu("Units", listOf("mm", "cm", "in", "px").map { u -> u to { cv.doc.unit = u; cv.changed(); cv.status() } }) }
        val titles = mutableListOf<TextView>()
        fun group(title: String, vararg items: View) {
            val g = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(2), dp(10), dp(2)) }
            val t = label(title).also { it.visibility = View.GONE; titles.add(it) }
            val f = FlowLayout(this); items.forEach { f.addView(it) }
            g.addView(t); g.addView(f); row.addView(g)
        }
        group("Colour", label("Fill"), fillSw, chip("∅") { cv.setFill(null) }, label("Line"), strokeSw, chip("∅") { cv.setStroke(null) })
        group("Outline", chip("−") { cv.setStrokeW(max(0f, obj().strokeW - 0.1f)) }, wTxt, chip("+") { cv.setStrokeW(obj().strokeW + 0.1f) }, capC, joinC, dashC, arrC)
        group("Effects", gradC, shC, label("α"), alpha)
        group("Size & position", ratC, label("X"), ex, label("Y"), ey, label("W"), ew, label("H"), eh, unitC)
        refreshers.add {
            val o = obj(); setSwatch(fillSw, o.fill); setSwatch(strokeSw, o.stroke); wTxt.text = "${fmt(o.strokeW)}mm"
            capC.text = "Cap:" + arrayOf("R", "Sq", "B")[o.cap]; joinC.text = "Join:" + arrayOf("R", "Bev", "Mit")[o.join]; dashC.text = "Dash:" + arrayOf("—", "- -", "···", "-·")[o.dash]
            arrC.text = if (o.arrow) "Arrow✓" else "Arrow"; shC.text = if (o.shadow) "Shadow✓" else "Shadow"; ratC.text = if (cv.lockRatio) "Ratio🔒" else "Ratio🔓"
            alpha.progress = (o.alpha * 100).toInt(); unitC.text = cv.doc.unit
            val b = cv.selBounds()
            if (b != null) {
                val u = uf(); if (!ex.hasFocus()) ex.setText(fmt(b.left / u)); if (!ey.hasFocus()) ey.setText(fmt(b.top / u))
                if (!ew.hasFocus()) ew.setText(fmt(b.width() / u)); if (!eh.hasFocus()) eh.setText(fmt(b.height() / u))
            }
        }
        val sc = AdaptiveScroll(this, row)
        sc.onOrient = { v -> titles.forEach { it.visibility = if (v) View.VISIBLE else View.GONE } }
        return sc
    }

    // ---------- Colour picker (RGB / CMYK / HSV) & palette ----------
    private fun saveCustomColour(c: Int) {
        val sp = getSharedPreferences("vd", MODE_PRIVATE)
        sp.edit().putString("custom", (sp.getString("custom", "")!!.split(",").filter { it.isNotEmpty() } + c.toString()).joinToString(",")).apply()
    }

    /** Colour dialog: colour wheel + brightness, hex field and RGB / CMYK / HSV sliders. "+ My colours" keeps the colour in the Custom palette. */
    private fun pickColor(init: Int, cb: (Int) -> Unit) {
        var mode = 0; var cur = init or (0xFF shl 24); var updating = false
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), 0) }
        val prev = View(this); col.addView(prev, LinearLayout.LayoutParams(-1, dp(34)))
        val wheel = ColorWheelView(this); col.addView(wheel, LinearLayout.LayoutParams(dp(190), dp(190)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(6) })
        val vsb = SeekBar(this).apply { max = 100; progress = 100 }
        col.addView(label("Brightness")); col.addView(vsb)
        val hexEt = EditText(this).apply { setSingleLine(); setTextColor(Theme.WHITE); textSize = 13f; gravity = Gravity.CENTER; imeOptions = EditorInfo.IME_ACTION_DONE; hint = "#RRGGBB" }
        col.addView(hexEt)
        val bars = List(4) { SeekBar(this) }; val names = List(4) { label("") }
        bars.forEachIndexed { i, b -> col.addView(names[i]); col.addView(b) }
        fun comps(): FloatArray = when (mode) {
            0 -> floatArrayOf(Color.red(cur) / 2.55f, Color.green(cur) / 2.55f, Color.blue(cur) / 2.55f)
            1 -> { val r = Color.red(cur) / 255f; val g = Color.green(cur) / 255f; val b = Color.blue(cur) / 255f; val k = 1 - maxOf(r, g, b)
                if (k >= 1f) floatArrayOf(0f, 0f, 0f, 100f) else floatArrayOf((1 - r - k) / (1 - k) * 100, (1 - g - k) / (1 - k) * 100, (1 - b - k) / (1 - k) * 100, k * 100) }
            else -> { val h = FloatArray(3); Color.colorToHSV(cur, h); floatArrayOf(h[0] / 3.6f, h[1] * 100, h[2] * 100) }
        }
        fun show(fromWheel: Boolean = false) {
            updating = true; val c = comps(); val n = if (mode == 1) 4 else 3
            val nm = arrayOf(arrayOf("R", "G", "B", ""), arrayOf("C", "M", "Y", "K"), arrayOf("H", "S", "V", ""))[mode]
            bars.forEachIndexed { i, b -> b.visibility = if (i < n) View.VISIBLE else View.GONE; names[i].visibility = b.visibility; names[i].text = nm[i]; if (i < n) b.progress = c[i].roundToInt() }
            prev.setBackgroundColor(cur)
            if (!fromWheel) wheel.setColor(cur)
            vsb.progress = (wheel.value * 100).toInt()
            hexEt.setText(String.format("#%06X", cur and 0xFFFFFF)); updating = false
        }
        wheel.onChange = { c -> if (!updating) { cur = c or (0xFF shl 24); show(true) } }
        vsb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { if (u) wheel.setValue(p / 100f) }
            override fun onStartTrackingTouch(s: SeekBar) {}; override fun onStopTrackingTouch(s: SeekBar) {}
        })
        bars.forEach { b -> b.max = 100; b.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) {
                if (updating || !u) return; val v = bars.map { it.progress / 100f }
                cur = when (mode) { 0 -> Color.rgb((v[0] * 255).toInt(), (v[1] * 255).toInt(), (v[2] * 255).toInt())
                    1 -> Color.rgb(((1 - v[0]) * (1 - v[3]) * 255).toInt(), ((1 - v[1]) * (1 - v[3]) * 255).toInt(), ((1 - v[2]) * (1 - v[3]) * 255).toInt())
                    else -> Color.HSVToColor(floatArrayOf(v[0] * 360, v[1], v[2])) }
                prev.setBackgroundColor(cur); updating = true; wheel.setColor(cur); vsb.progress = (wheel.value * 100).toInt()
                hexEt.setText(String.format("#%06X", cur and 0xFFFFFF)); updating = false
            }
            override fun onStartTrackingTouch(s: SeekBar) {}; override fun onStopTrackingTouch(s: SeekBar) {} }) }
        hexEt.setOnEditorActionListener { _, _, _ ->
            try { cur = Color.parseColor(hexEt.text.toString().trim()) or (0xFF shl 24); show(false) } catch (e: Exception) { toast("Use #RRGGBB") }
            true
        }
        val modeBtn = Button(this).apply { text = "Sliders: RGB"; setOnClickListener { mode = (mode + 1) % 3; text = "Sliders: " + arrayOf("RGB", "CMYK", "HSV")[mode]; show() } }
        col.addView(modeBtn); show()
        trBuilder(this).setTitle("Colour").setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton("OK") { _, _ -> cb(cur) }.setNeutralButton("＋ My colours") { _, _ -> saveCustomColour(cur); cb(cur) }.setNegativeButton("Cancel", null).show()
    }

    private fun cmyk(c: Float, m: Float, y: Float, k: Float) = Color.rgb(((1 - c) * (1 - k) * 255).toInt(), ((1 - m) * (1 - k) * 255).toInt(), ((1 - y) * (1 - k) * 255).toInt())
    private fun paletteColors(mode: Int): List<Int> = when (mode) {
        0 -> listOf(0x000000, 0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0x808080, 0xC0C0C0, 0x800000, 0x808000, 0x008000, 0x800080, 0x008080, 0x000080, 0xFF8000, 0x8000FF).map { it or (0xFF shl 24) }
        1 -> { val base = listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 1f, 1f), floatArrayOf(1f, 0f, 1f), floatArrayOf(1f, 1f, 0f))
            listOf(0f, .25f, .5f, .75f, 1f).map { k -> cmyk(0f, 0f, 0f, k) } + listOf(1f, .5f, .25f).flatMap { t -> base.map { b -> cmyk(b[0] * t, b[1] * t, b[2] * t, 0f) } } }
        2 -> listOf(1f to 1f, 0.5f to 1f, 1f to 0.5f).flatMap { (s, v) -> (0 until 360 step 20).map { h -> Color.HSVToColor(floatArrayOf(h.toFloat(), s, v)) } }
        else -> getSharedPreferences("vd", MODE_PRIVATE).getString("custom", "")!!.split(",").mapNotNull { it.toIntOrNull() }
    }

    private fun palette(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(2), dp(4), dp(2)) }
        lateinit var sc: AdaptiveScroll
        var lastW = 0
        fun rebuild() {
            row.removeAllViews()
            val modeChip = chip(arrayOf("RGB", "CMYK", "HSV", "Custom")[palMode]) { palMode = (palMode + 1) % 4; rebuild() }
            val addChip = chip("＋") { val sp = getSharedPreferences("vd", MODE_PRIVATE); val cur = obj().fill ?: Color.WHITE
                sp.edit().putString("custom", (sp.getString("custom", "")!!.split(",").filter { it.isNotEmpty() } + cur.toString()).joinToString(",")).apply(); palMode = 3; rebuild() }
            if (!sc.isVerticalNow()) {
                row.layoutParams = FrameLayout.LayoutParams(-2, -2)
                row.addView(modeChip); row.addView(addChip)
                for (c in paletteColors(palMode)) row.addView(swatch { cv.setFill(c) }.also { v -> setSwatch(v, c); v.setOnLongClickListener { cv.setStroke(c); true } })
                return
            }
            // column mode: the number of columns and the size of every swatch follow the panel width
            val narrow = sc.width in 1 until dp(44); val pad = if (narrow) dp(2) else dp(4); val m = if (narrow) dp(1) else dp(2)
            row.setPadding(pad, dp(2), pad, dp(2)); row.layoutParams = FrameLayout.LayoutParams(-1, -2)
            val avail = ((if (sc.width > 0) sc.width else dp(52)) - 2 * pad).coerceAtLeast(dp(14))
            val cols = (avail / dp(40)).coerceAtLeast(1)
            val cell = (avail / cols - 2 * m).coerceAtLeast(dp(10))
            for (ch in listOf(modeChip, addChip)) { ch.minWidth = 0; ch.minimumWidth = 0; ch.textSize = if (narrow) 9f else 12f; ch.setPadding(if (narrow) 0 else dp(9), dp(5), if (narrow) 0 else dp(9), dp(5)) }
            if (avail >= dp(90)) {
                val hd = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (ch in listOf(modeChip, addChip)) hd.addView(ch, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(m, m, m, m) })
                row.addView(hd, LinearLayout.LayoutParams(-1, -2))
            } else for (ch in listOf(modeChip, addChip)) row.addView(ch, LinearLayout.LayoutParams(avail - 2 * m, -2).apply { setMargins(m, m, m, m) })
            var line: LinearLayout? = null
            paletteColors(palMode).forEachIndexed { i, c ->
                if (i % cols == 0) { line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; row.addView(line, LinearLayout.LayoutParams(-1, -2)) }
                line!!.addView(swatch { cv.setFill(c) }.also { v -> setSwatch(v, c); v.setOnLongClickListener { cv.setStroke(c); true }; v.layoutParams = LinearLayout.LayoutParams(cell, cell).apply { setMargins(m, m, m, m) } })
            }
        }
        sc = AdaptiveScroll(this, row)
        sc.onOrient = { rebuild() }
        sc.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
            val w = r - l
            if (sc.isVerticalNow() && w > 0 && w != lastW) { lastW = w; sc.post { rebuild() } }
        }
        rebuild(); return sc
    }

    // ---------- Object manager (layers + objects) ----------
    private fun objectManager(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(4), dp(6), dp(4)) }
        refreshers.add {
            col.removeAllViews()
            val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            listOf("＋Layer" to { cv.doc.layers.add(Layer("Layer ${cv.doc.layers.size + 1}")); cv.activeLayer = cv.doc.layers.lastIndex; cv.changed() },
                "▲" to { cv.order(true, true) }, "▼" to { cv.order(false, true) }, "⧉" to { cv.duplicate() }, "🗑" to { cv.deleteSel() }).forEach { (t, a) -> bar.addView(chip(t, a)) }
            col.addView(hscroll(bar))
            for (li in cv.doc.layers.indices.reversed()) {
                val l = cv.doc.layers[li]; val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                r.addView(chip(if (l.visible) "👁" else "—") { l.visible = !l.visible; cv.changed() })
                r.addView(chip(if (l.locked) "🔒" else "🔓") { l.locked = !l.locked; cv.changed() })
                r.addView(chip("α${(l.opacity * 100).toInt()}") { numDialog("Layer opacity %", listOf("0-100"), listOf(l.opacity * 100)) { v -> l.opacity = (v[0] / 100f).coerceIn(0f, 1f); cv.changed() } })
                r.addView(TextView(this).apply { text = (if (li == cv.activeLayer) "● " else "○ ") + l.name; setTextColor(if (li == cv.activeLayer) Theme.METAL else Theme.WHITE); textSize = 12f; setPadding(dp(6), dp(6), dp(6), dp(6)); setOnClickListener { cv.activeLayer = li; cv.changed() } })
                col.addView(r)
                for (i in cv.doc.objs.indices.reversed()) {
                    val o = cv.doc.objs[i]; if (o.layer != li) continue
                    val or = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), 0, 0, 0) }
                    or.addView(chip(if (o.visible) "👁" else "—") { o.visible = !o.visible; cv.changed() })
                    or.addView(chip(if (o.locked) "🔒" else "🔓") { o.locked = !o.locked; cv.changed() })
                    or.addView(TextView(this).apply {
                        text = "${o.kind.name.lowercase()} #${i + 1}${if (o.group != 0) " ▣${o.group}" else ""}${if (o.holes.isNotEmpty()) " ◌" else ""}${if (o.kind == Kind.TEXT) " “" + o.text.take(10) + "”" else ""}"
                        setTextColor(if (o in cv.sel) Theme.METAL else Theme.WHITE); textSize = 12f; setPadding(dp(6), dp(5), dp(6), dp(5))
                        setOnClickListener { if (!l.locked) cv.selectOne(o) }
                    })
                    col.addView(or)
                }
            }
        }
        return ScrollView(this).apply { addView(col) }
    }

    // ---------- Status bar with snapping toggles ----------
    private fun statusBar(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(2), dp(6), dp(2)) }
        statusTv = TextView(this).apply { setTextColor(Theme.WHITE); textSize = 11f; minWidth = dp(120) }
        fun toggle(name: String, get: () -> Boolean, set: (Boolean) -> Unit) {
            lateinit var c: TextView
            c = chip(name) { set(!get()); cv.invalidate(); refreshers.forEach { it() } }
            refreshers.add { c.setTextColor(if (get()) Theme.METAL else Theme.WHITE) }; row.addView(c)
        }
        row.addView(statusTv)
        toggle("Grid⌗", { cv.showGrid }, { cv.showGrid = it }); toggle("⊞Snap", { cv.snapGrid }, { cv.snapGrid = it })
        toggle("Guides", { cv.snapGuides }, { cv.snapGuides = it }); toggle("Objects", { cv.snapObjs }, { cv.snapObjs = it }); toggle("Smart", { cv.smartGuides }, { cv.smartGuides = it }); toggle("Isolate", { cv.isolating }, { if (it) cv.isolate() else cv.exitIsolation() }); toggle("Rulers", { cv.showRulers }, { cv.showRulers = it; cv.fit() })
        return hscroll(row)
    }

    // ---------- Quick bar (menu / undo / redo / panel toggle) ----------
    private fun quickBar(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(2), dp(4), dp(2)) }
        listOf("☰" to { mainMenu() }, "↶" to { cv.undo() }, "↷" to { cv.redo() }, "✓" to { cv.finishPen() }, "⛶" to { cv.fit() }, "◩" to { togglePanels() }).forEach { (t, a) -> row.addView(chip(t, a)) }
        val pageChip = chip("1/1") { pagesMenu() }
        row.addView(chip("◀") { cv.setPage(cv.pageIdx - 1) }); row.addView(pageChip); row.addView(chip("▶") { cv.setPage(cv.pageIdx + 1) })
        refreshers.add { pageChip.text = "${cv.pageIdx + 1}/${cv.pages.size}" }
        return row
    }

    private fun togglePanels() {
        if (!panelsHidden) { hiddenBefore.clear(); panels.forEach { (n, p) -> if (n != "Quick") { if (p.collapsed) hiddenBefore.add(n) else collapse(p) } } }
        else panels.forEach { (n, p) -> if (n != "Quick" && n !in hiddenBefore) expand(p) }
        panelsHidden = !panelsHidden; root.postDelayed({ resolveAll(); reflow() }, 150)
    }

    private fun panelMenu() {
        val names = panels.keys.filter { it != "Quick" }.toTypedArray(); val checked = BooleanArray(names.size) { !panels[names[it]]!!.collapsed }
        trBuilder(this).setTitle("Show / collapse panels").setMultiChoiceItems(names, checked) { _, i, on -> panels[names[i]]!!.let { if (on) expand(it) else collapse(it) } }
            .setNeutralButton("Tidy titles") { _, _ -> tidyCollapsed() }.setPositiveButton("Done", null).setOnDismissListener { root.postDelayed({ resolveAll(); reflow() }, 150) }.show()
    }

    // ---------- Menus ----------
    private fun mainMenu() = menu("Topz Studio", (if (layerMode) listOf<Pair<String, () -> Unit>>("✓  Done – back to painting" to { finish() }) else emptyList()) + listOf<Pair<String, () -> Unit>>(
        "File" to { fileMenu() }, "Edit" to { editMenu() }, "Arrange / Transform" to { arrangeMenu() },
        "Effects" to { effectsMenu() }, "View" to { viewMenu() }, "Pages…" to { pagesMenu() }, "Page & Grid" to { pageMenu() }, "Panels" to { panelMenu() }, "Settings…" to { settingsDialog() }, "Reset panel layout" to { layoutPanels(true) }, "Layout (classic / full canvas)…" to { layoutMenu() }))

    private fun fileMenu() = menu("File", listOf(
        "New" to { newDrawing() },
        "Open project (.vdt)…" to { openProject.launch(arrayOf("*/*")) },
        "Save project (.vdt)…" to { write("drawing.vdt", "application/json") { it.write(cv.projectJson().toString().toByteArray()) } },
        "Export SVG (this page)…" to { write("drawing.svg", "image/svg+xml") { it.write(Export.svg(cv.doc).toByteArray()) } },
        "Export PDF (all pages)…" to { write("drawing.pdf", "application/pdf") { Export.pdfPages(cv.pages, it) } },
        "Export PDF (this page only)…" to { write("page.pdf", "application/pdf") { Export.pdf(cv.doc, it) } },
        "Export all pages as ZIP of SVG…" to { write("pages.zip", "application/zip") { Export.zipSvg(cv.pages, it) } },
        "Export all pages as ZIP of PNG…" to { dpiZipMenu() },
        "Export PNG…" to { dpiMenu(false) }, "Export JPEG…" to { dpiMenu(true) },
        "Import image (reference trace)…" to { openImage.launch(arrayOf("image/*")) },
        "Import SVG…" to { openSvg.launch(arrayOf("*/*")) },
        "Export selection…" to { exportSelectionMenu() }))

    private fun dpiMenu(jpeg: Boolean, target: Doc? = null) = menu("Resolution", listOf(72, 150, 300, 600).map { dpi ->
        "$dpi DPI" to {
            val eff = Export.safeDpi(target ?: cv.doc, dpi); if (eff < dpi - 0.5f) toast("Reduced to ${eff.roundToInt()} DPI (memory limit)")
            write(if (jpeg) "drawing.jpg" else "drawing.png", if (jpeg) "image/jpeg" else "image/png") { os ->
                val b = Export.bitmap(target ?: cv.doc, eff, jpeg); b.compress(if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 95, os); b.recycle()
            }
        }
    })

    private fun editMenu() = menu("Edit", listOf(
        "Undo" to { cv.undo() }, "Redo" to { cv.redo() }, "Copy" to { cv.copySel() }, "Cut" to { cv.cutSel() }, "Paste" to { cv.paste(false) }, "Paste in place" to { cv.paste(true) }, "Styles…" to { stylesMenu() }, "Symbols…" to { symbolsMenu() }, "Appearance…" to { appearanceMenu() }, "Global colours…" to { globalsMenu() }, "Recolor…" to { recolorMenu() }, "Isolate selection" to { cv.isolate() }, "Exit isolation" to { cv.exitIsolation() },
        "Convert text to curves" to { if (!cv.textToCurves()) toast("Select a text first (text on a path can't be converted)") },
        "Import fonts (.ttf / .otf / .zip pack)…" to { openFont.launch(arrayOf("*/*")) }, "Select all" to { cv.selectAll() }, "Select…" to { selectMenu() }, "Duplicate" to { cv.duplicate() }, "Duplicate with offset…" to { duplicateOffsetDialog() }, "Select next object" to { cv.selectCycle(1) }, "Select previous object" to { cv.selectCycle(-1) }, "Delete" to { cv.deleteSel() },
        "Edit text…" to { cv.sel.firstOrNull { it.kind == Kind.TEXT }?.let { textDialog(it, false) } },
        "Warp text…" to { warpDialog() }, "Fit text to selected path" to { cv.attachTextToPath() }, "Detach text from path" to { cv.detachText() }))

    private fun arrangeMenu() = menu("Arrange / Transform", listOf(
        "Put inside shape (clip)" to { if (!cv.putInside()) toast("Select the contents plus a closed shape to use as the frame") }, "Release from shape" to { cv.releaseClip() },
        "Step and repeat…" to { stepRepeatDialog() }, "Group" to { cv.group() }, "Ungroup" to { cv.ungroup() }, "Combine (makes holes)" to { cv.combine() }, "Break apart" to { cv.breakApart() },
        "Shape operations…" to { shapeOpsMenu() }, "Align…" to { alignMenu() }, "Distribute…" to { distributeMenu() }, "Equal spacing…" to { spacingDialog() }, "Connect two objects…" to { connectMenu() },
        "Bring to front" to { cv.order(true, false) }, "Send to back" to { cv.order(false, false) },
        "Flip horizontal" to { cv.flipH() }, "Flip vertical" to { cv.flipV() }, "Rotate 90°" to { cv.rotate(90f) },
        "Rotate…" to { numDialog("Rotate", listOf("Degrees"), listOf(15f)) { cv.rotate(it[0]) } },
        "Skew…" to { numDialog("Skew", listOf("Horizontal °", "Vertical °"), listOf(15f, 0f)) { cv.skew(it[0], it[1]) } }))

    private fun effectsMenu() = menu("Effects", listOf(
        "Drop shadow on/off" to { val n = !obj().shadow; cv.style.shadow = n; cv.editSel { it.shadow = n } },
        "Trace bitmap…" to { traceDialog() },
        "Blend along path (2 shapes + 1 open path)…" to { numDialog("Blend along path", listOf("Steps", "Turn with the path = 1"), listOf(8f, 0f)) { if (!cv.blendAlongPath(it[0].toInt().coerceIn(1, 80), it[1] > 0.5f)) toast("Select two shapes and one open path (the guide)") } },
        "Contour…" to { numDialog("Contour", listOf("Offset per step (mm)", "Steps", "Outward = 1, inward = 0", "Corners: 0 round, 1 sharp, 2 bevel"), listOf(2f, 3f, 1f, 0f)) { cv.contour(it[0], it[1].toInt().coerceIn(1, 40), it[2] > 0.5f, it[3].toInt()) } },
        "Blend (select 2 shapes)…" to { numDialog("Blend", listOf("Steps"), listOf(6f)) { cv.blend(it[0].toInt().coerceIn(1, 60)) } },
        "Extrude (perspective)…" to { numDialog("Perspective extrude", listOf("Depth %", "Vanishing point X offset (mm)", "Vanishing point Y offset (mm)", "Steps"), listOf(40f, 40f, -30f, 20f)) { cv.extrudePersp(it[0], it[1], it[2], it[3].toInt().coerceIn(2, 80)) } },
        "Extrude (oblique)…" to { numDialog("Extrude", listOf("Depth (mm)", "Angle (°)", "Steps"), listOf(12f, 45f, 14f)) { cv.extrude(it[0], it[1], it[2].toInt().coerceIn(2, 60)) } },
        "Transparency ▸ (uniform = α slider)" to { transMenu() }))

    private fun pageMenu() = menu("Page & Grid", listOf(
        "A4 (210×297 mm)" to { setPage(210f, 297f) }, "A3 (297×420 mm)" to { setPage(297f, 420f) }, "Letter (215.9×279.4 mm)" to { setPage(215.9f, 279.4f) },
        "Custom size…" to { val u = uf(); numDialog("Page size (${cv.doc.unit})", listOf("Width", "Height"), listOf(cv.doc.w / u, cv.doc.h / u)) { setPage(it[0] * u, it[1] * u) } },
        "Swap orientation" to { setPage(cv.doc.h, cv.doc.w) },
        "Grid spacing…" to { val u = uf(); numDialog("Grid (${cv.doc.unit})", listOf("Spacing"), listOf(cv.doc.grid / u)) { cv.doc.grid = (it[0] * u).coerceAtLeast(0.1f); cv.invalidate() } },
        "Add vertical guide…" to { val u = uf(); numDialog("Guide X (${cv.doc.unit})", listOf("Position"), listOf(10f)) { cv.doc.vg.add(it[0] * u); cv.invalidate() } },
        "Add horizontal guide…" to { val u = uf(); numDialog("Guide Y (${cv.doc.unit})", listOf("Position"), listOf(10f)) { cv.doc.hg.add(it[0] * u); cv.invalidate() } },
        "Clear guides" to { cv.doc.vg.clear(); cv.doc.hg.clear(); cv.invalidate() }))

    private fun setPage(w: Float, h: Float) { cv.doc.w = w; cv.doc.h = h; cv.fit(); cv.changed() }

    // ---------- Text dialog ----------
    private fun textDialog(o: VObj, isNew: Boolean) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), 0) }
        val et = EditText(this).apply { setText(o.text); minLines = 2; hint = "Text" }; col.addView(et)
        val sz = field(200).also { it.setText(fmt(o.size * 72f / 25.4f)); col.addView(label("Size (pt)")); col.addView(it) }
        val kern = field(200).also { it.setText(fmt(o.spacing)); col.addView(label("Kerning / letter-spacing (em)")); col.addView(it) }
        val lead = field(200).also { it.setText(fmt(o.leading)); col.addView(label("Leading (× size)")); col.addView(it) }
        val bold = CheckBox(this).apply { text = "Bold"; isChecked = o.bold }; val ital = CheckBox(this).apply { text = "Italic"; isChecked = o.italic }
        col.addView(bold); col.addView(ital)
        val al = Spinner(this).apply { adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, listOf("Align left", "Align centre", "Align right")); setSelection(o.align) }; col.addView(al)
        var curFont = o.font.ifEmpty { "sans" }
        if (curFont !in Fonts.all()) curFont = "sans"
        val preview = TextView(this).apply { textSize = 24f; minHeight = dp(72); setPadding(dp(10), dp(8), dp(10), dp(8)); setBackgroundColor(0x22808080); setLineSpacing(0f, max(0.8f, o.leading)) }
        fun updatePreview() {
            preview.text = FontPack.sample(et.text.toString()).let { first -> if (et.text.isBlank()) first else et.text.toString() }
            preview.typeface = Fonts.typeface(curFont, bold.isChecked, ital.isChecked)
            preview.gravity = when (al.selectedItemPosition) { 1 -> Gravity.CENTER_HORIZONTAL; 2 -> Gravity.END; else -> Gravity.START }
        }
        val fontBtn = Button(this).apply { isAllCaps = false }
        fun updateFontBtn() { fontBtn.text = FontPack.display(curFont) + "  ▾"; fontBtn.typeface = Fonts.typeface(curFont, false, false) }
        updateFontBtn()
        fontBtn.setOnClickListener {
            fontPicker(curFont, FontPack.sample(et.text.toString())) { picked -> curFont = picked; updateFontBtn(); updatePreview() }
        }
        col.addView(label("Font (tap to see every font in its own style)")); col.addView(fontBtn)
        col.addView(label("Preview")); col.addView(preview)
        et.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { updatePreview() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        bold.setOnCheckedChangeListener { _, _ -> updatePreview() }; ital.setOnCheckedChangeListener { _, _ -> updatePreview() }
        al.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { updatePreview() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        updatePreview()
        val rotF = field(200).also { it.setText(fmt(o.tRot)); col.addView(label("Rotation (°)")); col.addView(it) }
        trBuilder(this).setTitle(if (isNew) "New text" else "Edit text").setView(ScrollView(this).apply { addView(col) })
            .setPositiveButton("OK") { _, _ ->
                if (!isNew) cv.checkpoint()
                o.text = et.text.toString(); o.size = f(sz.text, 12f).coerceAtLeast(1f) * 25.4f / 72f; o.spacing = f(kern.text, 0f); o.leading = f(lead.text, 1.2f)
                o.bold = bold.isChecked; o.italic = ital.isChecked; o.align = al.selectedItemPosition
                o.font = curFont; o.tRot = f(rotF.text, 0f)
                cv.commitText(o, isNew)
            }.setNegativeButton("Cancel", null).show()
    }

    // ---------- themed popup tree + full-canvas layout ----------
    private var tree: TreePopup? = null
    private fun treePopup(): TreePopup = tree ?: TreePopup(this, root).also { tree = it }
    private fun treeOpen(title: String, nodes: List<MNode>) { try { treePopup().open(title, nodes) } catch (e: Throwable) { tree = null; reportError(e) } }
    private fun treeOpenView(title: String, build: (() -> Unit) -> View, onClose: (() -> Unit)? = null) { try { treePopup().openView(title, build, onClose) } catch (e: Throwable) { tree = null; reportError(e) } }

    /** Keep the stack trace of a handled error so it can be shown (and copied) the next time the app starts. */
    private fun reportError(e: Throwable) {
        try { java.io.File(filesDir, "crash.txt").writeText(android.util.Log.getStackTraceString(e)) } catch (x: Exception) { }
        toast("Something went wrong. The details are saved - they will be shown next time the app opens.")
    }

    /** If the app crashed (or hit a handled error) last time, show the technical details with a Copy button. */
    private fun showCrashReport() {
        val f = java.io.File(filesDir, "crash.txt"); if (!f.exists()) return
        try {
            val txt = f.readText()
            val tv = TextView(this).apply { text = txt.take(6000); textSize = 10f; setTextIsSelectable(true); setTextColor(Theme.WHITE); setPadding(dp(16), dp(8), dp(16), dp(8)) }
            trBuilder(this).setTitle("The app had a problem last time")
                .setView(ScrollView(this).apply { addView(tv) })
                .setPositiveButton("Copy") { _, _ ->
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Topz Studio crash report", txt))
                    f.delete(); toast("Copied - paste it in the chat")
                }
                .setNegativeButton("Close") { _, _ -> f.delete() }.show()
        } catch (e: Exception) { f.delete() }
    }

    private var fullMode = false; private var leftHanded = false
    private val fullViews = ArrayList<View>()
    private var fullStatus: TextView? = null; private var ctxBar: LinearLayout? = null; private var hotbar: LinearLayout? = null
    private var chipFill: View? = null; private var chipLine: View? = null; private var ctxFill: View? = null; private var ctxLine: View? = null; private var ctxW: TextView? = null
    private val recentTools = arrayListOf(Tool.PICK, Tool.PEN, Tool.RECT)
    private val fadeHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun hasOptions(t: Tool) = t == Tool.POLYGON || t == Tool.STAR || t == Tool.BASIC || t == Tool.NODE || t == Tool.PEN || t == Tool.BEZIER ||
        t == Tool.POLYLINE || t == Tool.BSPLINE || t == Tool.LASSO || t == Tool.TRANS || t == Tool.MESH || t == Tool.CURVATURE || t == Tool.WIDTH || t == Tool.BUILDER || t == Tool.DIMENSION

    private fun toolNodes(): List<MNode> = Tool.values().map { t ->
        MNode(t.label, icon = t.icon, selected = cv.tool == t, action = { cv.tool = t }, more = if (hasOptions(t)) ({ toolOptions(t) }) else null)
    }

    private fun lentView(name: String): View {
        val d = panels[name]; val c = d?.lendContent()
        return if (c != null) FrameLayout(this).apply { addView(c, FrameLayout.LayoutParams(-2, -2)) } else TextView(this).apply { text = "Already open"; setTextColor(Theme.WHITE); setPadding(dp(14), dp(10), dp(14), dp(10)) }
    }

    private fun setCap(n: Int) { cv.style.cap = n; cv.editSel { it.cap = n } }
    private fun setJoin(n: Int) { cv.style.join = n; cv.editSel { it.join = n } }
    private fun setDash(n: Int) { cv.style.dash = n; cv.editSel { it.dash = n } }

    private fun widthView(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10)) }
        val tv = TextView(this).apply { setTextColor(Theme.WHITE); text = "Outline width: ${fmt(obj().strokeW)} mm" }
        val sb = SeekBar(this).apply {
            max = 200; progress = (obj().strokeW / 0.05f).toInt().coerceIn(0, 200)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { if (u) { val w = p * 0.05f; cv.style.strokeW = w; cv.editSel(false) { it.strokeW = w }; tv.text = "Outline width: ${fmt(w)} mm" } }
                override fun onStartTrackingTouch(s: SeekBar) { if (cv.sel.isNotEmpty()) cv.checkpoint() }
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        box.addView(tv); box.addView(sb); return box
    }

    private fun gradientMenu() {
        menu("Gradient", listOf("Uniform fill" to { cv.setFill2(null) },
            "Gradient end colour…" to { pickColor(obj().fill2 ?: Color.WHITE) { c -> cv.setFill2(c) } },
            "Linear ⇄ radial" to { cv.editSel { o -> if (o.fill2 == null) o.fill2 = Color.WHITE; o.gradType = if (o.gradType == 0) 1 else 0 } },
            "Middle colour…" to { pickColor(obj().fillMid ?: Color.GRAY) { c -> cv.editSel { o -> if (o.fill2 == null) o.fill2 = Color.WHITE; o.fillMid = c } } },
            "Remove middle colour" to { cv.editSel { it.fillMid = null } },
            "Gradient angle…" to { numDialog("Angle (deg)", listOf("Angle"), listOf(obj().gradAngle)) { v -> cv.editSel { o -> if (o.fill2 == null) o.fill2 = Color.WHITE; o.gradAngle = v[0] } } }))
    }

    private fun boundsDialog() {
        val b = cv.selBounds() ?: run { toast("Select something first"); return }
        val u = uf()
        numDialog("Size & position (${cv.doc.unit})", listOf("X", "Y", "Width", "Height"), listOf(b.left / u, b.top / u, b.width() / u, b.height() / u)) { cv.setBounds(it[0] * u, it[1] * u, it[2] * u, it[3] * u) }
    }

    private fun propNodes(): List<MNode> {
        fun leaf(t: String, g: String? = null, a: () -> Unit) = MNode(t, glyph = g, action = a)
        return listOf(
            leaf("Fill colour…", "■") { pickColor(obj().fill ?: Color.WHITE) { cv.setFill(it) } },
            leaf("No fill", "∅") { cv.setFill(null) },
            leaf("Outline colour…", "□") { pickColor(obj().stroke ?: Color.BLACK) { cv.setStroke(it) } },
            leaf("No outline", "∅") { cv.setStroke(null) },
            MNode("Outline width", glyph = "━", custom = { widthView() }),
            MNode("Outline style", glyph = "┄", children = { listOf(
                leaf("Cap: round") { setCap(0) }, leaf("Cap: square") { setCap(1) }, leaf("Cap: butt") { setCap(2) },
                leaf("Join: round") { setJoin(0) }, leaf("Join: bevel") { setJoin(1) }, leaf("Join: sharp") { setJoin(2) },
                leaf("Solid line") { setDash(0) }, leaf("Dashed") { setDash(1) }, leaf("Dotted") { setDash(2) }, leaf("Dash-dot") { setDash(3) },
                leaf("Arrowhead on / off") { val n = !obj().arrow; cv.style.arrow = n; cv.editSel { it.arrow = n } }) }),
            MNode("Effects", glyph = "✦", children = { listOf(
                leaf("Drop shadow on / off") { val n = !obj().shadow; cv.style.shadow = n; cv.editSel { it.shadow = n } },
                leaf("Gradient…") { gradientMenu() }, leaf("Transparency…") { transMenu() }) }),
            leaf("Size & position…", "⤢") { boundsDialog() },
            MNode("All controls (sliders, fields)", glyph = "☰", custom = { lentView("Properties") }, onClose = { panels["Properties"]?.returnContent() }))
    }

    private fun rootNodes(): List<MNode> = (if (layerMode) listOf(MNode("Done – back to painting", glyph = "✓", action = { finish() })) else emptyList<MNode>()) + listOf(
        MNode("Tools", glyph = "✎", children = { toolNodes() }),
        MNode("Colour", glyph = "◐", custom = { colourView(false) }),
        MNode("Properties", glyph = "☰", children = { propNodes() }),
        MNode("Layers & objects", glyph = "▤", custom = { lentView("Objects") }, onClose = { panels["Objects"]?.returnContent() }),
        MNode("Pages", glyph = "▦", action = { pagesMenu() }),
        MNode("Edit", glyph = "✂", action = { editMenu() }),
        MNode("Arrange", glyph = "⇄", action = { arrangeMenu() }),
        MNode("Effects", glyph = "✦", action = { effectsMenu() }),
        MNode("View", glyph = "◉", action = { viewMenu() }),
        MNode("File", glyph = "▣", action = { fileMenu() }),
        MNode("Settings", glyph = "⚙", action = { settingsDialog() }),
        MNode("Layout", glyph = "▭", action = { layoutMenu() }))

    /** Inline colour panel: Fill / Outline target, colour wheel + brightness (live), palette tabs, save to My colours. */
    private fun colourView(startOutline: Boolean): View {
        var toOutline = startOutline
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(4), dp(8), dp(8)) }
        val wheel = ColorWheelView(this)
        fun target(): Int = (if (toOutline) obj().stroke else obj().fill) ?: Color.WHITE
        fun applyCol(c: Int) { if (toOutline) cv.setStroke(c) else cv.setFill(c) }
        wheel.setColor(target()); wheel.onChange = { c -> applyCol(c) }
        val vsb = SeekBar(this).apply { max = 100; progress = (wheel.value * 100).toInt() }
        vsb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { if (u) wheel.setValue(p / 100f) }
            override fun onStartTrackingTouch(s: SeekBar) { if (cv.sel.isNotEmpty()) cv.checkpoint() }
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        val seg = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val fillC = chip("Fill") {}; val lineC = chip("Outline") {}
        fun mark() { fillC.setTextColor(if (!toOutline) Theme.METAL else Theme.WHITE); lineC.setTextColor(if (toOutline) Theme.METAL else Theme.WHITE) }
        fun retarget() { wheel.setColor(target()); vsb.progress = (wheel.value * 100).toInt(); mark() }
        fillC.setOnClickListener { toOutline = false; retarget() }; lineC.setOnClickListener { toOutline = true; retarget() }
        mark(); seg.addView(fillC); seg.addView(lineC)
        seg.addView(chip("∅ none") { if (toOutline) cv.setStroke(null) else cv.setFill(null) })
        seg.addView(chip("＋ Save") { saveCustomColour(target()); toast("Saved to My colours") })
        box.addView(seg)
        box.addView(wheel, LinearLayout.LayoutParams(dp(210), dp(210)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(6) })
        box.addView(label("Brightness")); box.addView(vsb)
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val grid = GridLayout(this).apply { columnCount = 6 }
        fun fill(mode: Int) {
            grid.removeAllViews()
            for (c in paletteColors(mode)) {
                val sw = View(this); setSwatch(sw, c)
                sw.layoutParams = GridLayout.LayoutParams().apply { width = dp(36); height = dp(36); setMargins(dp(3), dp(3), dp(3), dp(3)) }
                sw.setOnClickListener { applyCol(c); wheel.setColor(c); vsb.progress = (wheel.value * 100).toInt() }
                grid.addView(sw)
            }
        }
        listOf("RGB", "CMYK", "HSV", "Custom").forEachIndexed { i, n -> tabs.addView(chip(n) { fill(i) }) }
        fill(palMode.coerceIn(0, 3))
        box.addView(tabs); box.addView(grid)
        box.addView(chip("Sliders, hex, CMYK…") { treePopup().dismiss(); pickColor(target()) { applyCol(it) } })
        return box
    }

    private fun openColourPopup(outline: Boolean) = treeOpenView("Colour", { _ -> colourView(outline) })

    private fun layoutMenu() {
        menu("Layout", listOf(
            "Classic panels (default)" to { setLayout(false) },
            "Full canvas (small buttons + popup menus)" to { setLayout(true) },
            (if (leftHanded) "Left-handed: on  (tap to turn off)" else "Left-handed: off  (tap to turn on)") to { leftHanded = !leftHanded; if (fullMode) applyLayoutMode(); saveUi() }))
    }

    private fun setLayout(full: Boolean) { fullMode = full; applyLayoutMode(); saveUi() }

    private fun applyLayoutMode() {
        try { applyLayoutModeUnsafe() } catch (e: Throwable) {
            reportError(e); fullMode = false; fullViews.forEach { root.removeView(it) }; fullViews.clear(); cv.rulersSuppressed = false
            panels.values.forEach { it.visibility = View.VISIBLE }; root.post { reflow() }
        }
    }

    private fun applyLayoutModeUnsafe() {
        tree?.dismiss()
        fullViews.forEach { root.removeView(it) }; fullViews.clear()
        fullStatus = null; ctxBar = null; hotbar = null; chipFill = null; chipLine = null; ctxFill = null; ctxLine = null; ctxW = null
        if (fullMode) {
            panels.values.forEach { it.visibility = View.GONE }
            cv.rulersSuppressed = true
            buildFullUi(); updateFullUi()
            root.post { reflow(); cv.postDelayed({ cv.fit() }, 80) }
        } else {
            cv.rulersSuppressed = false
            panels.values.forEach { it.visibility = View.VISIBLE }
            root.post { resolveAll(); reflow(); cv.postDelayed({ cv.fit() }, 80) }
        }
    }

    private fun fab(glyph: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = glyph; setTextColor(Theme.WHITE); textSize = 17f; gravity = Gravity.CENTER
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Theme.FLOAT_BG); setStroke(dp(1), Theme.FLOAT_STROKE) }
        setOnClickListener { onClick() }
    }

    private fun addFull(v: View, g: Int, w: Int, h: Int, ml: Int = 0, mt: Int = 0, mr: Int = 0, mb: Int = 0) {
        root.addView(v, FrameLayout.LayoutParams(w, h, g).apply { setMargins(ml, mt, mr, mb) }); fullViews.add(v)
    }

    private fun hotButton(t: Tool): View {
        val on = cv.tool == t; val sz = dp(40)
        return FrameLayout(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (on) GOLD else Theme.FLOAT_BG); setStroke(dp(1), Theme.FLOAT_STROKE) }
            addView(IconView(context, t.icon).also { it.isSelected = on }, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply { setMargins(dp(2), 0, dp(2), 0) }
            setOnClickListener { cv.tool = t }
        }
    }

    private fun buildFullUi() {
        val a = if (leftHanded) Gravity.RIGHT else Gravity.LEFT; val b = if (leftHanded) Gravity.LEFT else Gravity.RIGHT
        val s = dp(44); val m = dp(8); val gap = dp(6); val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        // main button + hotbar of the last tools used
        addFull(fab("☰") { treeOpen("Topz Studio", rootNodes()) }, Gravity.TOP or a, s, s, m, m, m, m)
        val hb = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }; hotbar = hb
        val off = m + s + gap
        addFull(hb, Gravity.TOP or a, wrap, s, if (leftHanded) m else off, m, if (leftHanded) off else m, m)
        // undo / redo / settings
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((g, act) in listOf<Pair<String, () -> Unit>>("↶" to { cv.undo() }, "↷" to { cv.redo() }, "⚙" to { settingsDialog() }))
            top.addView(fab(g, act), LinearLayout.LayoutParams(s, s).apply { setMargins(dp(3), 0, dp(3), 0) })
        addFull(top, Gravity.TOP or b, wrap, wrap, m, m, m, m)
        // zoom / fit
        val zoom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((g, act) in listOf<Pair<String, () -> Unit>>("−" to { cv.zoomBy(0.8f) }, "⛶" to { cv.fit() }, "＋" to { cv.zoomBy(1.25f) }, "▾" to { viewMenu() }))
            zoom.addView(fab(g, act), LinearLayout.LayoutParams(s, s).apply { setMargins(dp(3), 0, dp(3), 0) })
        addFull(zoom, Gravity.BOTTOM or b, wrap, wrap, m, m, m, m)
        // current fill / outline (tap = colour popup)
        val cc = FrameLayout(this).apply {
            setOnClickListener { openColourPopup(false) }
            val line = View(context); val fill = View(context); chipLine = line; chipFill = fill
            addView(line, FrameLayout.LayoutParams(dp(30), dp(30)).apply { leftMargin = dp(18); topMargin = dp(18) })
            addView(fill, FrameLayout.LayoutParams(dp(30), dp(30)).apply { leftMargin = 0; topMargin = 0 })
        }
        addFull(cc, Gravity.BOTTOM or a, dp(54), dp(54), m, m, m, m)
        // status
        val st = TextView(this).apply { setTextColor(Theme.MUTED); textSize = 10f }; fullStatus = st
        addFull(st, Gravity.TOP or Gravity.CENTER_HORIZONTAL, wrap, wrap, 0, m + dp(4), 0, 0)
        // contextual bar (only while something is selected)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(4), dp(8), dp(4)); visibility = View.GONE
            background = GradientDrawable().apply { setColor(Theme.FLOAT_BG); cornerRadius = dp(24).toFloat(); setStroke(dp(1), Theme.FLOAT_STROKE) }
        }
        val f = swatch { openColourPopup(false) }; val l = swatch { openColourPopup(true) }; ctxFill = f; ctxLine = l
        val w = TextView(this).apply { setTextColor(Theme.WHITE); textSize = 12f; minWidth = dp(46); gravity = Gravity.CENTER }; ctxW = w
        bar.addView(f); bar.addView(l)
        bar.addView(chip("−") { cv.setStrokeW(max(0f, obj().strokeW - 0.1f)) }); bar.addView(w); bar.addView(chip("+") { cv.setStrokeW(obj().strokeW + 0.1f) })
        bar.addView(chip("⧉") { cv.duplicate() }); bar.addView(chip("🗑") { cv.deleteSel() }); bar.addView(chip("⋯") { treeOpen("Properties", propNodes()) })
        ctxBar = bar
        addFull(bar, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, wrap, wrap, 0, 0, 0, s + m * 2)
    }

    private fun updateFullUi() {
        if (!fullMode) return
        if (recentTools.firstOrNull() != cv.tool) { recentTools.remove(cv.tool); recentTools.add(0, cv.tool); while (recentTools.size > 3) recentTools.removeAt(recentTools.size - 1) }
        hotbar?.let { hb -> hb.removeAllViews(); for (t in recentTools) hb.addView(hotButton(t)) }
        val o = obj()
        chipFill?.let { setSwatch(it, o.fill) }; chipLine?.let { setSwatch(it, o.stroke) }
        ctxFill?.let { setSwatch(it, o.fill) }; ctxLine?.let { setSwatch(it, o.stroke) }
        ctxW?.text = "${fmt(o.strokeW)}mm"
        ctxBar?.visibility = if (cv.sel.isNotEmpty()) View.VISIBLE else View.GONE
    }

    /** The overlay buttons fade while a finger is on the canvas so they never get in the way. */
    private fun fadeFull(touching: Boolean) {
        if (!fullMode) return
        fadeHandler.removeCallbacksAndMessages(null)
        if (touching) fullViews.forEach { it.animate().alpha(0.12f).setDuration(120).start() }
        else fadeHandler.postDelayed({ fullViews.forEach { it.animate().alpha(1f).setDuration(250).start() } }, 900)
    }

    // ---------- pages ----------
    private fun dpiZipMenu() = menu("Resolution", listOf(72, 150, 300).map { dpi ->
        "$dpi DPI" to { write("pages.zip", "application/zip") { os -> Export.zipPng(cv.pages, dpi, os) } }
    })

    private fun pagesMenu() {
        if (layerMode) { toast("A vector layer has one page: the size of the canvas"); return }
        val items = mutableListOf<Pair<String, () -> Unit>>()
        for ((i, p) in cv.pages.withIndex()) items.add(((if (i == cv.pageIdx) "● " else "○ ") + "Page ${i + 1}   ${fmt(p.w)} × ${fmt(p.h)} mm, ${p.objs.size} objects") to { cv.setPage(i) })
        items.add("＋ Add page (same size)" to { cv.addPage() })
        items.add("⧉ Duplicate this page" to { cv.duplicatePage() })
        items.add("🗑 Delete this page" to {
            if (cv.pages.size <= 1) toast("A document needs at least one page")
            else trBuilder(this).setTitle("Delete page ${cv.pageIdx + 1}?").setMessage("This cannot be undone.")
                .setPositiveButton("Delete") { _, _ -> cv.deletePage() }.setNegativeButton("Cancel", null).show()
        })
        items.add("◀ Move this page earlier" to { cv.movePage(-1) })
        items.add("▶ Move this page later" to { cv.movePage(1) })
        menu("Pages", items)
    }

    // ---------- trace bitmap / symbol library ----------
    /** Trace panel: sits at the bottom, canvas stays visible and shows a live preview (computed off the UI thread) as you change the settings. */
    private fun traceDialog() {
        val img = cv.traceTarget() ?: run { toast("Import an image first (File → Import image)"); return }
        var gen = 0
        var thr = 50; var levels = 1; var detail = 500; var smooth10 = 12; var speck = 12
        var curves = true; var invert = false; var center = false; var hideImg = false
        var full = false; var nCols = 6; var skipMain = false
        val handler = android.os.Handler(mainLooper)
        val update = Runnable {
            val my = ++gen
            val bmp = img.bmp ?: return@Runnable
            val d = minOf(detail, 320); val k = d.toFloat() / detail
            val eps = maxOf(0.3f, smooth10 / 10f * k); val minA = speck * k * k
            val rect = RectF(img.rect); val rot = img.tRot
            val t0 = thr; val lv0 = levels; val inv = invert; val cen = center; val hide = if (hideImg) img else null
            val fl = full && !center; val nc = nCols; val skip = skipMain
            Thread {
                val outline = if (fl) Trace.runColors(bmp, rect, rot, nc, eps, minA, skip, d) else if (!cen) Trace.run(bmp, rect, rot, t0, lv0, eps, minA, inv, d) else null
                val line = if (cen) Trace.centerline(bmp, rect, rot, t0, eps, maxOf(3f, speck * k), inv, d) else null
                runOnUiThread {
                    if (my == gen) { if (outline != null) cv.setPreviewOutline(outline, hide) else if (line != null) cv.setPreviewCenter(line, hide) }
                }
            }.start()
        }
        fun schedule() { handler.removeCallbacks(update); handler.postDelayed(update, 300) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(4)) }
        fun sl(name: String, lo: Int, hi: Int, init: Int, unit: String, onSet: (Int) -> Unit) {
            val tv = TextView(this).apply { text = "$name: $init$unit"; textSize = 12f }
            val sb = SeekBar(this); sb.max = hi - lo; sb.progress = (init - lo).coerceIn(0, hi - lo)
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { onSet(p + lo); tv.text = "$name: ${p + lo}$unit"; if (u) schedule() }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
            col.addView(tv); col.addView(sb)
        }
        fun cb(name: String, init: Boolean, onSet: (Boolean) -> Unit) {
            col.addView(CheckBox(this).apply { text = name; isChecked = init; textSize = 13f; setOnCheckedChangeListener { _, v -> onSet(v); schedule() } })
        }
        cb("Centerline (single lines) instead of outline shapes", center) { center = it }
        cb("Full colour (reduce the picture to a few colours, one shape layer each)", full) { full = it }
        sl("Colours (full colour mode)", 2, 16, nCols, "") { nCols = it }
        cb("Leave out the main colour (plain background)", skipMain) { skipMain = it }
        sl("Threshold (darker than this is traced)", 1, 99, thr, "%") { thr = it }
        sl("Colour levels (outline mode)", 1, 6, levels, "") { levels = it }
        sl("Smoothing (tenths of a px)", 3, 60, smooth10, "") { smooth10 = it }
        sl("Ignore speckles / short bits below", 0, 200, speck, " px") { speck = it }
        sl("Final detail", 100, 1200, detail, " px") { detail = it }
        cb("Smooth curves (off = sharp straight lines)", curves) { curves = it }
        cb("Invert", invert) { invert = it }
        cb("Hide the original image in the preview", hideImg) { hideImg = it }
        val sv = ScrollView(this).apply { addView(col) }
        val dlg = trBuilder(this).setTitle("Trace bitmap - live preview")
            .setView(FrameLayout(this).apply { addView(sv, FrameLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.36f).toInt())) })
            .setPositiveButton("Trace") { _, _ ->
                handler.removeCallbacks(update); gen++; cv.clearTracePreview()
                val n = if (full && !center) cv.traceColors(nCols, detail, smooth10 / 10f, speck.toFloat(), curves, skipMain)
                        else if (center) cv.traceCenterline(thr, detail, smooth10 / 10f, maxOf(3f, speck.toFloat()), curves, invert)
                        else cv.traceImage(thr, levels, detail, smooth10 / 10f, speck.toFloat(), curves, invert)
                toast(when { n < 0 -> "Import an image first (File → Import image)"; n == 0 -> "Nothing found - try another threshold"; else -> "Traced into $n ${if (center) "lines" else "shapes"}" })
            }
            .setNegativeButton("Cancel", null).create()
        dlg.setCanceledOnTouchOutside(false)
        dlg.setOnDismissListener { handler.removeCallbacks(update); gen++; cv.clearTracePreview() }
        dlg.window?.let { w -> w.setGravity(Gravity.BOTTOM); w.setDimAmount(0f); w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL) }
        dlg.show()
        schedule()
    }

    private fun symbolDir() = java.io.File(filesDir, "symbols").also { it.mkdirs() }
    private fun symbolNames(): List<String> = symbolDir().listFiles()?.filter { it.extension == "json" }?.map { it.nameWithoutExtension }?.sorted() ?: emptyList()

    private fun symbolsMenu() {
        val items = mutableListOf<Pair<String, () -> Unit>>("＋ Save selection as symbol…" to { saveSymbolDialog() })
        for (n in symbolNames()) items.add("▸ $n" to { symbolActions(n) })
        menu("Symbols", items)
    }

    private fun saveSymbolDialog() {
        val d = cv.docOfSelection() ?: run { toast("Select something first"); return }
        val et = EditText(this).apply { hint = "Symbol name"; setSingleLine() }
        trBuilder(this).setTitle("Save symbol")
            .setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(et) })
            .setPositiveButton("Save") { _, _ ->
                val n = et.text.toString().trim().replace(Regex("[^A-Za-z0-9 _-]"), "_").ifEmpty { "Symbol" }
                try { java.io.File(symbolDir(), "$n.json").writeText(d.toJson().toString()); toast("Saved symbol “$n”") } catch (e: Exception) { toast("Could not save: ${e.message}") }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun symbolActions(name: String) {
        menu(name, listOf(
            "Insert in the middle of the view" to {
                try { cv.insertObjects(Doc.fromJson(JSONObject(java.io.File(symbolDir(), "$name.json").readText())).objs) } catch (e: Exception) { toast("Could not insert: ${e.message}") }
            },
            "Delete" to { java.io.File(symbolDir(), "$name.json").delete(); Unit }))
    }

    // ---------- view / export selection / step & repeat / saved styles ----------
    private fun viewMenu() {
        menu("View", listOf("Zoom to page" to { cv.zoomPage() }, "Zoom to selection" to { cv.zoomSel() }, "Zoom 100%" to { cv.zoom100() },
            (if (cv.showRulers) "Hide rulers" else "Show rulers") to { cv.showRulers = !cv.showRulers; cv.fit() },
            "Clear guides" to { cv.doc.vg.clear(); cv.doc.hg.clear(); cv.invalidate() }))
    }

    private fun exportSelectionMenu() {
        val d = cv.docOfSelection() ?: run { toast("Select something first"); return }
        menu("Export selection", listOf(
            "SVG (vector)…" to { write("selection.svg", "image/svg+xml") { it.write(Export.svg(d).toByteArray()) } },
            "PDF (vector)…" to { write("selection.pdf", "application/pdf") { Export.pdf(d, it) } },
            "PNG…" to { dpiMenu(false, d) }, "JPEG…" to { dpiMenu(true, d) }))
    }

    private fun stepRepeatDialog() {
        val u = uf(); val unit = cv.doc.unit
        numDialog("Step and repeat", listOf("Copies (1-200)", "Offset X ($unit)", "Offset Y ($unit)", "Rotation per copy (°)", "Size per copy (%)"), listOf(5f, 20f / u, 0f, 0f, 100f)) {
            cv.stepRepeat(it[0].toInt().coerceIn(1, 200), it[1] * u, it[2] * u, it[3], it[4] / 100f)
        }
    }

    private fun styleList(): MutableList<JSONObject> {
        val raw = getSharedPreferences("vd", MODE_PRIVATE).getString("styles", "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (e: Exception) { JSONArray() }
        return MutableList(arr.length()) { arr.getJSONObject(it) }
    }
    private fun saveStyleList(l: List<JSONObject>) { getSharedPreferences("vd", MODE_PRIVATE).edit().putString("styles", JSONArray(l).toString()).apply() }

    private fun styleToJson(o: VObj, name: String) = JSONObject().put("n", name).put("f", colStr(o.fill)).put("f2", colStr(o.fill2)).put("ga", o.gradAngle.toDouble())
        .put("s", colStr(o.stroke)).put("sw", o.strokeW.toDouble()).put("cap", o.cap).put("jn", o.join).put("ds", o.dash).put("ar", o.arrow)
        .put("a", o.alpha.toDouble()).put("sh", o.shadow)
        .also { j -> if (o.ap.isNotEmpty()) j.put("ap", JSONArray().also { arr -> o.ap.forEach { a -> arr.put(JSONObject().put("s", a.isStroke).put("c", a.color).put("w", a.width.toDouble()).put("a", a.alpha.toDouble()).put("b", a.below)) } }) }

    private fun jsonToStyle(j: JSONObject) = VObj().also {
        it.fill = j.optString("f", "none").toIntOrNull(); it.fill2 = j.optString("f2", "none").toIntOrNull(); it.gradAngle = j.optDouble("ga", 0.0).toFloat()
        it.stroke = j.optString("s", "none").toIntOrNull(); it.strokeW = j.optDouble("sw", 0.3).toFloat(); it.cap = j.optInt("cap"); it.join = j.optInt("jn")
        it.dash = j.optInt("ds"); it.arrow = j.optBoolean("ar"); it.alpha = j.optDouble("a", 1.0).toFloat(); it.shadow = j.optBoolean("sh")
        j.optJSONArray("ap")?.let { arr -> for (i in 0 until arr.length()) { val a = arr.getJSONObject(i); it.ap.add(AppItem(a.optBoolean("s"), a.getInt("c"), a.optDouble("w", 0.3).toFloat(), a.optDouble("a", 1.0).toFloat(), a.optBoolean("b"))) } }
    }

    // ---------- Select same / by colour / invert ----------
    private var selTol = 5f
    private fun selectMenu() {
        fun report(n: Int) = toast(when { n < 0 -> "Select an object first"; n == 0 -> "Nothing matches"; n == 1 -> "1 object selected"; else -> "$n objects selected" })
        fun same(m: SelectOps.Mode) = { report(cv.selectSame(m, selTol)) }
        menu("Select", listOf(
            "Same fill colour" to same(SelectOps.Mode.FILL),
            "Same outline colour" to same(SelectOps.Mode.STROKE),
            "Same fill and outline" to same(SelectOps.Mode.FILL_AND_STROKE),
            "Same outline width" to same(SelectOps.Mode.STROKE_WIDTH),
            "Same opacity" to same(SelectOps.Mode.OPACITY),
            "Same kind (shape / text / picture)" to same(SelectOps.Mode.KIND),
            "Same layer" to same(SelectOps.Mode.LAYER),
            "By colour…" to { pickColor(obj().fill ?: Color.BLACK) { c -> report(cv.selectByColour(c, selTol)) } },
            "Everything on the active layer" to { report(cv.selectActiveLayer()) },
            "Invert selection" to { report(cv.invertSelection()) },
            "Colour tolerance: ${fmt(selTol).trimEnd('0').trimEnd('.')} %…" to {
                numDialog("Colour tolerance %", listOf("Tolerance (0 = exact colour)"), listOf(selTol)) { v -> selTol = v[0].coerceIn(0f, 100f); selectMenu() } }))
    }

    // ---------- Appearance (extra fills and strokes) ----------
    private fun appearanceMenu() {
        val o = cv.sel.firstOrNull() ?: run { toast("Select an object first"); return }
        if (o.kind != Kind.PATH) { toast("Appearance works on shapes and paths"); return }
        val items = mutableListOf<Pair<String, () -> Unit>>()
        items.add("＋ Add fill (below)" to { addAppearance(AppItem(false, o.fill ?: Color.LTGRAY, 0f, 1f, true)) })
        items.add("＋ Add stroke (below)" to { addAppearance(AppItem(true, o.stroke ?: Color.BLACK, o.strokeW * 2f, 1f, true)) })
        items.add("＋ Add stroke (above)" to { addAppearance(AppItem(true, o.stroke ?: Color.WHITE, (o.strokeW / 2f).coerceAtLeast(0.05f), 1f, false)) })
        items.add("＋ Add fill (above, translucent)" to { addAppearance(AppItem(false, o.fill ?: Color.WHITE, 0f, 0.5f, false)) })
        // listed top-most first: above items (last = top), the base, then below items
        val idx = o.ap.indices.toList()
        for (i in idx.filter { !o.ap[it].below }.reversed()) items.add(appearanceRow(o.ap[i], i))
        items.add("◆ Base: fill ${o.fill?.let { hexOf(it) } ?: "none"}, stroke ${o.stroke?.let { hexOf(it) } ?: "none"} ${fmt(o.strokeW)}   (edit with the normal panels)" to { toast("The base fill and stroke are edited in the Colour and Stroke panels") })
        for (i in idx.filter { o.ap[it].below }.reversed()) items.add(appearanceRow(o.ap[i], i))
        if (o.ap.isNotEmpty()) items.add("Clear all extra fills and strokes" to { cv.checkpoint(); o.ap.clear(); cv.changed(); appearanceMenu() })
        menu("Appearance", items)
    }

    private fun appearanceRow(a: AppItem, i: Int): Pair<String, () -> Unit> =
        "${if (a.isStroke) "▭" else "■"} ${Appearance.label(a)}  ${hexOf(a.color)}  ${(a.alpha * 100).toInt()}%" to { appearanceItemMenu(i) }

    private fun addAppearance(it: AppItem) {
        val o = cv.sel.firstOrNull() ?: return
        cv.checkpoint(); o.ap.add(it); cv.changed(); appearanceMenu()
    }

    private fun appearanceItemMenu(i: Int) {
        val o = cv.sel.firstOrNull() ?: return
        val a = o.ap.getOrNull(i) ?: run { appearanceMenu(); return }
        val items = mutableListOf<Pair<String, () -> Unit>>()
        items.add("Colour…" to { pickColor(a.color) { c -> cv.checkpoint(); a.color = c; cv.changed(); appearanceItemMenu(i) } })
        if (a.isStroke) items.add("Width…" to { numDialog("Stroke width", listOf("Width"), listOf(a.width)) { v -> cv.checkpoint(); a.width = v[0].coerceAtLeast(0.01f); cv.changed(); appearanceItemMenu(i) } })
        items.add("Opacity…" to { numDialog("Opacity %", listOf("Opacity"), listOf(a.alpha * 100f)) { v -> cv.checkpoint(); a.alpha = (v[0] / 100f).coerceIn(0f, 1f); cv.changed(); appearanceItemMenu(i) } })
        items.add("Move up (towards the top)" to { cv.checkpoint(); Appearance.move(o.ap, i, true); cv.changed(); appearanceMenu() })
        items.add("Move down" to { cv.checkpoint(); Appearance.move(o.ap, i, false); cv.changed(); appearanceMenu() })
        items.add("Duplicate" to { cv.checkpoint(); o.ap.add(i + 1, a.copy()); cv.changed(); appearanceMenu() })
        items.add("Delete" to { cv.checkpoint(); o.ap.removeAt(i); cv.changed(); appearanceMenu() })
        menu(Appearance.label(a), items)
    }

    // ---------- Global colours and Recolor ----------
    private fun hexOf(c: Int) = String.format("#%06X", c and 0xFFFFFF)

    private fun askText(title: String, hint: String, initial: String, ok: (String) -> Unit) {
        val et = EditText(this).apply { this.hint = hint; setSingleLine(); setText(initial) }
        trBuilder(this).setTitle(title).setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(et) })
            .setPositiveButton("OK") { _, _ -> ok(et.text.toString().trim()) }.setNegativeButton("Cancel", null).show()
    }

    private fun globalsMenu() {
        val items = mutableListOf<Pair<String, () -> Unit>>("＋ New global colour from the current fill…" to {
            askText("New global colour", "Name", "Colour ${cv.doc.swatches.size + 1}") { n -> cv.addSwatch(n.ifEmpty { "Colour" }, obj().fill ?: Color.BLACK); globalsMenu() } })
        for (sw in cv.doc.swatches.toList()) items.add("● ${sw.name}  ${hexOf(sw.color)}" to { swatchActions(sw.id) })
        menu("Global colours", items)
    }

    private fun swatchActions(id: Int) {
        val sw = cv.swatchOf(id) ?: return
        menu(sw.name, listOf(
            "Use as fill" to { cv.applyGlobal(id, true) }, "Use as outline" to { cv.applyGlobal(id, false) },
            "Change colour (updates every object tied to it)…" to { pickColor(sw.color) { c -> val n = cv.updateSwatch(id, c); toast("$n colour(s) updated") } },
            "Rename…" to { askText("Rename global colour", "Name", sw.name) { n -> if (n.isNotEmpty()) cv.renameSwatch(id, n) } },
            "Delete (objects keep their colour)" to { cv.deleteSwatch(id) }))
    }

    private fun recolorMenu() {
        menu(if (cv.sel.isEmpty()) "Recolor (the whole page)" else "Recolor (the selection)", listOf(
            "Shift hue / saturation / brightness…" to { numDialog("Recolor", listOf("Hue (-180 to 180°)", "Saturation (-100 to 100 %)", "Brightness (-100 to 100 %)"), listOf(0f, 0f, 0f)) { v -> cv.recolor { ColorOps.shift(it, v[0], v[1] / 100f, v[2] / 100f) } } },
            "Replace one colour…" to { replaceColourMenu() },
            "Grayscale" to { cv.recolor { ColorOps.gray(it) } }, "Invert colours" to { cv.recolor { ColorOps.invert(it) } }))
    }

    private fun replaceColourMenu() {
        val used = cv.usedColours(); if (used.isEmpty()) { toast("Nothing to recolor"); return }
        menu("Replace which colour?", used.map { c -> "● ${hexOf(c)}" to { pickColor(c) { n -> val nc = (c and 0xFF000000.toInt()) or (n and 0xFFFFFF); cv.recolor { if (it == c) nc else it } } } })
    }

    private fun stylesMenu() {
        val items = mutableListOf<Pair<String, () -> Unit>>("＋ Save current style…" to { saveStyleDialog() })
        for ((i, j) in styleList().withIndex()) items.add("▸ ${j.optString("n")}" to { styleActions(i) })
        menu("Styles", items)
    }

    private fun saveStyleDialog() {
        val et = EditText(this).apply { hint = "Style name"; setSingleLine() }
        trBuilder(this).setTitle("Save style (from the selection, or the current default)")
            .setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(et) })
            .setPositiveButton("Save") { _, _ -> val l = styleList(); l.add(styleToJson(obj(), et.text.toString().trim().ifEmpty { "Style" })); saveStyleList(l) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun styleActions(i: Int) {
        val l = styleList(); if (i !in l.indices) return; val j = l[i]
        menu(j.optString("n"), listOf(
            "Apply to selection" to { cv.applyStyle(jsonToStyle(j), true) },
            "Use for new shapes" to { cv.applyStyle(jsonToStyle(j), false) },
            "Delete" to { l.removeAt(i); saveStyleList(l) }))
    }

    // ---------- align / distribute / shape operations ----------
    private var alignTarget = 0   // 0 selection, 1 page, 2 key object (back-most selected), 3 key object (front-most selected)

    private fun doAlign(m: Int) { when (alignTarget) { 0 -> cv.align(m, false); 1 -> cv.align(m, true); else -> cv.alignKey(m, alignTarget == 3) } }

    private fun alignMenu() {
        val names = listOf("selection", "page", "key object: back-most selected", "key object: front-most selected")
        menu("Align", listOf(
            "Aligning to: ${names[alignTarget]}  (tap to change)" to { alignTarget = (alignTarget + 1) % 4; alignMenu() },
            "Left" to { doAlign(0) }, "Centre horizontally" to { doAlign(1) }, "Right" to { doAlign(2) },
            "Top" to { doAlign(3) }, "Centre vertically" to { doAlign(4) }, "Bottom" to { doAlign(5) }))
    }

    private fun spacingDialog() {
        val u = cv.doc.unit; val f = cv.doc.uf()
        numDialog("Equal spacing", listOf("Gap ($u)", "Direction: 1 = horizontal, 2 = vertical"), listOf(5f / f, 1f)) { cv.distributeSpacing(it[0] * f, it[1].toInt() != 2) }
    }

    private fun duplicateOffsetDialog() {
        val u = cv.doc.unit; val f = cv.doc.uf()
        numDialog("Duplicate with offset", listOf("Offset X ($u)", "Offset Y ($u)", "Copies (1-100)"), listOf(10f / f, 0f, 1f)) { cv.duplicate(it[0] * f, it[1] * f, it[2].toInt()) }
    }

    private fun connectMenu() = menu("Connect the two selected objects", listOf(
        "Straight line" to { cv.connect(false) }, "Elbow line (right angles)" to { cv.connect(true) }))

    private fun distributeMenu() {
        menu("Distribute (3+ objects)", listOf("Equal horizontal gaps" to { cv.distribute(0) }, "Equal vertical gaps" to { cv.distribute(1) },
            "Equal horizontal centres" to { cv.distribute(2) }, "Equal vertical centres" to { cv.distribute(3) }))
    }

    private fun shapeOpsMenu() {
        menu("Shape operations (closed shapes)", listOf(
            "Weld (merge into one)" to { cv.weld() }, "Intersect (shared area)" to { cv.intersect() }, "Exclude (overlaps become holes)" to { cv.exclude() },
            "Trim (front shape cuts the others, keep it)" to { cv.trim(true) }, "Subtract (front shape cuts, then removed)" to { cv.trim(false) }))
    }

    // ---------- Transparency (fountain / bitmap pattern) ----------
    private fun transMenu() = menu("Transparency", listOf(
        "Remove transparency mask" to { cv.transClear() },
        "Fountain (gradient)…" to { numDialog("Fountain transparency", listOf("Start opacity %", "End opacity %", "Angle °"), listOf(100f, 0f, 0f)) { cv.transFountain(it[0] / 100f, it[1] / 100f, it[2]) } },
        "Bitmap pattern…" to { patternMenu() }))

    private fun patternMenu() = menu("Pattern", Pat.NAMES.mapIndexed { i, n -> n to { patternArgs(i) } } + ("Image from file…" to { patternArgs(-1) }))

    private fun patternArgs(idx: Int) = numDialog("Pattern transparency", listOf("White-area opacity %", "Black-area opacity %", "Tile size (mm)"), listOf(100f, 0f, 10f)) {
        if (idx >= 0) cv.transPattern(idx, it[0] / 100f, it[1] / 100f, it[2])
        else { maskArgs = floatArrayOf(it[0] / 100f, it[1] / 100f, it[2]); openMask.launch(arrayOf("image/*")) }
    }

    private fun loadMask(uri: Uri) = try {
        val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var s = 1; while (max(o.outWidth, o.outHeight) / s > 512) s *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
        if (bmp == null) toast("Unsupported image") else { cv.transPatternImage(bmp, maskArgs[0], maskArgs[1], maskArgs[2]); toast("Light areas stay visible, dark areas fade") }
    } catch (e: Exception) { toast("Could not load mask: ${e.message}") }

    private fun loadSvg(uri: Uri) = try {
        val txt = contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) }
        val list = SvgImport.parse(txt, cv.activeLayer.coerceIn(0, cv.doc.layers.lastIndex))
        if (list.isEmpty()) toast("No importable shapes (text, images, clips and <use> are skipped)")
        else { cv.importObjects(list); toast("Imported ${list.size} shapes") }
    } catch (e: Exception) { toast("Could not import SVG: ${e.message}") }

    /**
     * Bend the selected text without converting it: Arc, Circle (round text), Arch, Bulge, Wave, Flag, Rise, Squeeze, Fisheye.
     * The change shows on the canvas while you adjust; the text stays editable. The dialog sits at the bottom without dimming.
     */
    private fun warpDialog() {
        val o = cv.warpTarget()
        if (o == null) { toast("Select a text first (text on a path is shaped by its path)"); return }
        val oldType = o.warp; val oldAmt = o.warpAmt
        var type = if (oldType != 0) oldType else TextWarp.ARC; var amt = oldAmt
        var applied = false
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(4)) }
        val tv = TextView(this).apply { setTextColor(Theme.WHITE); textSize = 12f }
        fun live() { tv.text = "Bend: ${amt.toInt()} %"; cv.warpLive(o, type, amt) }
        val names = TextWarp.NAMES.drop(1)
        val sp = Spinner(this).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, names)
            setSelection((type - 1).coerceIn(0, names.lastIndex))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { type = pos + 1; live() }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        col.addView(label("Shape")); col.addView(sp)
        col.addView(tv)
        col.addView(SeekBar(this).apply {
            max = 200; progress = (amt + 100f).toInt().coerceIn(0, 200)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { if (u) { amt = (p - 100).toFloat(); live() } }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
        col.addView(label("Negative bends the other way. Circle at 100 % wraps the text all the way round. The text can still be edited."))
        live()
        val d = trBuilder(this).setTitle("Warp text").setView(col)
            .setPositiveButton("Apply") { _, _ -> applied = true; cv.warpCommit(o, type, amt, oldType, oldAmt) }
            .setNeutralButton("No warp") { _, _ -> applied = true; cv.warpCommit(o, TextWarp.NONE, amt, oldType, oldAmt) }
            .setNegativeButton("Cancel", null)
            .setOnDismissListener { if (!applied) cv.warpLive(o, oldType, oldAmt) }
            .create()
        d.show()
        d.window?.let { w -> w.setGravity(Gravity.BOTTOM); w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) }
    }

    /** Import fonts: single .ttf / .otf files and/or .zip font packs (the work runs in the background, a pack can be large). */
    private fun loadFonts(uris: List<Uri>) {
        toast("Importing fonts…")
        val cr = contentResolver
        Thread {
            var added = 0; var skipped = 0
            for (uri in uris) {
                var name: String? = null
                try { cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) name = c.getString(0) } } catch (e: Exception) { }
                val r = Fonts.importAny(cr, uri, name)
                added += r.added.size; skipped += r.skipped
            }
            runOnUiThread {
                toast(when {
                    added == 0 -> "No usable font found (.ttf / .otf, alone or inside a .zip)"
                    skipped == 0 -> "$added font(s) added: choose them when editing text"
                    else -> "$added font(s) added, $skipped file(s) skipped"
                })
            }
        }.start()
    }

    /** Font list where every font is drawn in its own typeface with [sample]. Long-press an imported font to delete it. */
    private fun fontPicker(current: String, sample: String, onPick: (String) -> Unit) {
        val all = Fonts.all()
        var shown: List<String> = all
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), 0) }
        val search = EditText(this).apply { hint = "Search fonts"; setSingleLine() }
        val list = ListView(this)
        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, convert: View?, parent: ViewGroup?): View {
                val row = (convert as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(6), dp(10), dp(6))
                    addView(TextView(context).apply { textSize = 11f; alpha = 0.65f })
                    addView(TextView(context).apply { textSize = 22f; setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END })
                }
                val name = shown[i]
                (row.getChildAt(0) as TextView).text = FontPack.display(name)
                (row.getChildAt(1) as TextView).apply { text = sample; typeface = Fonts.typeface(name, false, false) }
                row.setBackgroundColor(if (name == current) 0x33E5B94C else 0)
                return row
            }
        }
        list.adapter = adapter
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) {
                val q = e.toString().trim()
                shown = if (q.isEmpty()) all else all.filter { it.contains(q, true) }
                adapter.notifyDataSetChanged()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        box.addView(search)
        box.addView(list, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.55f).toInt()))
        val dlg = trBuilder(this).setTitle("Choose font (${all.size})").setView(box).setNegativeButton("Cancel", null).show()
        list.setOnItemClickListener { _, _, i, _ -> val n = shown[i]; dlg.dismiss(); onPick(n) }
        list.setOnItemLongClickListener { _, _, i, _ ->
            val n = shown[i]
            if (!Fonts.isCustom(n)) { toast("Built-in fonts cannot be deleted") }
            else trBuilder(this).setTitle("Delete font?").setMessage("${FontPack.display(n)} will be removed from this device. Text that uses it falls back to the default font.")
                .setPositiveButton("Delete") { _, _ -> if (Fonts.delete(n)) { dlg.dismiss(); toast("Font deleted"); onPick(if (n == current) "sans" else current) } }
                .setNegativeButton("Cancel", null).show()
            true
        }
    }

    // ---------- Storage (SAF) ----------
    private fun loadProject(uri: Uri) = if (layerMode) toast("Not available while editing a vector layer") else try {
        val txt = contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) }
        val (pl, pc) = Project.fromJson(JSONObject(txt)); cv.loadProject(pl, pc); toast("Opened" + (if (pl.size > 1) " (${pl.size} pages)" else ""))
    } catch (e: Exception) { toast("Could not open: ${e.message}") }

    private fun loadImage(uri: Uri) = try {
        val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var s = 1; while (max(o.outWidth, o.outHeight) / s > 3000) s *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
        if (bmp == null) toast("Unsupported image") else { cv.importImage(bmp); toast("Placed on a locked 50% reference layer; draw on 'Trace'") }
    } catch (e: Exception) { toast("Could not import: ${e.message}") }
}
