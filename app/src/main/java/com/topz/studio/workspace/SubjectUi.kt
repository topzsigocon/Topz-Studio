package com.topz.studio.workspace

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.MotionEvent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import com.topz.studio.drawing.Selection
import com.topz.studio.subject.SubjectMask
import com.topz.studio.vector.FlowLayout
import java.io.File
import java.nio.FloatBuffer

/** The small offline model file (u2netp.onnx) kept in the app's private folder after the user imported it once. */
object SubjectModel {
    private var session: OrtSession? = null
    private var env: OrtEnvironment? = null

    fun file(a: Activity) = File(File(a.filesDir, "models"), "u2netp.onnx")
    fun installed(a: Activity) = file(a).let { it.isFile && it.length() > 100_000 }

    /** Copies the picked file in, checks that it opens and takes 1 x 3 x 320 x 320, and returns null when fine or a short reason. */
    fun install(a: Activity, uri: Uri): String? {
        val dir = File(a.filesDir, "models"); dir.mkdirs()
        val tmp = File(dir, "import.tmp")
        try {
            val len = a.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
            if (len in 0L..99_999L) return "This file is too small to be the model."
            if (len > 300_000_000L) return "This file is too big (the model should be about 4.6 MB)."
            a.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } } ?: return "Cannot read the file."
            val why = check(tmp)
            if (why != null) { tmp.delete(); return why }
            close()
            val dst = file(a); dst.delete()
            if (!tmp.renameTo(dst)) { tmp.copyTo(dst, overwrite = true); tmp.delete() }
            return null
        } catch (e: Throwable) { tmp.delete(); return "Could not import: ${e.message ?: e.javaClass.simpleName}" }
    }

    private fun check(f: File): String? {
        val e = OrtEnvironment.getEnvironment()
        return try {
            e.createSession(f.absolutePath, OrtSession.SessionOptions()).use { s ->
                val name = s.inputNames.iterator().next()
                val shape = (s.inputInfo[name]?.info as? TensorInfo)?.shape
                if (shape == null || shape.size != 4 || shape[1] != 3L || (shape[2] != 320L && shape[2] != -1L)) "This is not u2netp: the model must take a 320 × 320 colour picture." else null
            }
        } catch (t: Throwable) { "This file is not a model the app can open (${t.message ?: t.javaClass.simpleName})." }
    }

    @Synchronized private fun open(a: Activity): OrtSession {
        session?.let { return it }
        val e = OrtEnvironment.getEnvironment(); env = e
        val o = OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) }
        return e.createSession(file(a).absolutePath, o).also { session = it }
    }

    @Synchronized fun close() { try { session?.close() } catch (_: Throwable) {}; session = null }

    /** Runs the model on a prepared 1 x 3 x 320 x 320 tensor and returns the 320 x 320 saliency map. */
    fun run(a: Activity, input: FloatArray): FloatArray {
        val s = open(a); val e = env ?: OrtEnvironment.getEnvironment()
        val name = s.inputNames.iterator().next()
        return OnnxTensor.createTensor(e, FloatBuffer.wrap(input), longArrayOf(1, 3, SubjectMask.SIZE.toLong(), SubjectMask.SIZE.toLong())).use { t ->
            s.run(mapOf(name to t)).use { res ->
                val fb = (res.get(0) as OnnxTensor).floatBuffer
                val out = FloatArray(fb.remaining()); fb.get(out); out
            }
        }
    }
}

/** "Select subject": finds the main subject of the picture with the offline model, lets the user refine it, and turns it into a selection. */
class SubjectUi(private val act: Activity, private val pv: PaintView, private val pickFile: ((Uri) -> Unit) -> Unit) {
    private fun dp(n: Int) = (n * act.resources.displayMetrics.density).toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    // last result, kept so the refine dialog can be reopened
    private var cover: ByteArray? = null
    private var guide: ByteArray? = null
    private var cw = 0; private var ch = 0
    private var thumb: Bitmap? = null
    private var par = SubjectMask.Params()
    private class Stroke(val add: Boolean, val r: Int) { val pts = ArrayList<Int>() }
    private val strokes = ArrayList<Stroke>()

    val hasResult: Boolean get() = cover != null

    private fun toast(m: String) = android.widget.Toast.makeText(act, Lang.tr(m), android.widget.Toast.LENGTH_LONG).show()
    private fun txt(t: String, size: Float = 12f, color: Int = Theme.WHITE) = TextView(act).apply { text = Lang.tr(t); textSize = size; setTextColor(color) }

    fun start() {
        if (pv.busy) return
        if (!SubjectModel.installed(act)) { installDialog(); return }
        find()
    }

    private fun installDialog() {
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        col.addView(txt("Select subject finds the main subject of the picture on your phone, with no internet. It needs a small model file (about 4.6 MB) that you add once.", 13f))
        col.addView(txt("File: u2netp.onnx (U²-Net portable, Apache-2.0). It is the file named u2netp.onnx of the rembg project, also mirrored on Hugging Face (edgetools/u2netp).", 12f, Theme.MUTED).apply { setPadding(0, dp(8), 0, 0) })
        trBuilder(act).setTitle("Select subject").setView(col)
            .setPositiveButton("Choose u2netp.onnx…") { _, _ -> pickFile { uri -> importModel(uri) } }
            .setNegativeButton("Cancel", null).show()
    }

    private fun importModel(uri: Uri) {
        val d = trBuilder(act).setTitle("Select subject").setMessage("Checking the model…").setCancelable(false).show()
        Thread {
            val why = try { SubjectModel.install(act, uri) } catch (t: Throwable) { t.message ?: "failed" }
            act.runOnUiThread { d.dismiss(); if (why != null) toast(why) else { toast("Model added."); find() } }
        }.start()
    }

    private fun find() {
        val snap = try { pv.snapshot() } catch (e: OutOfMemoryError) { toast("Not enough memory"); return }
        val dw = pv.doc.w; val dh = pv.doc.h
        val d = trBuilder(act).setTitle("Select subject").setMessage("Finding the subject…").setCancelable(false).show()
        pv.busy = true
        Thread {
            var err: String? = null
            try {
                val k = minOf(1f, 1024f / maxOf(dw, dh)); val aw = maxOf(1, (dw * k).toInt()); val ah = maxOf(1, (dh * k).toInt())
                val small = if (aw == snap.width && ah == snap.height) snap else Bitmap.createScaledBitmap(snap, aw, ah, true)
                val px = IntArray(aw * ah); small.getPixels(px, 0, aw, 0, 0, aw, ah)
                val tk = 480f / maxOf(aw, ah)
                val tw = Bitmap.createScaledBitmap(small, maxOf(1, (aw * tk).toInt()), maxOf(1, (ah * tk).toInt()), true)
                if (small !== snap) small.recycle()
                snap.recycle()
                val pred = SubjectModel.run(act, SubjectMask.prepare(px, aw, ah))
                val a = SubjectMask.finish(pred, aw, ah)
                cover = a; guide = SubjectMask.luma(px); cw = aw; ch = ah; thumb?.recycle(); thumb = tw
            } catch (e: OutOfMemoryError) { err = "Not enough memory for this picture."
            } catch (t: Throwable) { err = "Could not find the subject: ${t.message ?: t.javaClass.simpleName}" }
            act.runOnUiThread {
                pv.busy = false; d.dismiss()
                if (err != null) { toast(err); return@runOnUiThread }
                if (SubjectMask.coverage(cover!!) < 0.003f) { toast("No clear subject was found in this picture."); return@runOnUiThread }
                par = SubjectMask.Params(); strokes.clear()
                refine()
            }
        }.start()
    }

    /** Shows the found subject in red over the picture. Sliders refine the edge; touching the picture adds (+) or removes (−) parts by hand. */
    fun refine() {
        val cov = cover ?: return
        val t = thumb ?: return
        var mode = pv.selMode
        var tool = 0                 // 0 = look, 1 = add, 2 = remove
        var brush = 24
        var edits = ByteArray(cw * ch)
        var edited = ByteArray(cw * ch)   // after snap / holes / specks and hand edits, before grow and soft edge
        var shown = ByteArray(cw * ch)    // what the preview paints
        var gen = 0
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(4)) }
        val img = ImageView(act).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
        val info = txt("", 11f, Theme.MUTED)
        col.addView(img, LinearLayout.LayoutParams(MATCH, dp(260)))
        col.addView(info)

        fun paintPreview() {
            val pw = t.width; val ph = t.height
            val px = IntArray(pw * ph); t.getPixels(px, 0, pw, 0, 0, pw, ph)
            for (y in 0 until ph) for (x in 0 until pw) {
                val c = (shown[minOf(ch - 1, y * ch / ph) * cw + minOf(cw - 1, x * cw / pw)].toInt() and 255) / 255f * 0.55f
                if (c > 0f) {
                    val p = px[y * pw + x]
                    val r = (((p shr 16) and 255) * (1 - c) + 255 * c).toInt(); val g = (((p shr 8) and 255) * (1 - c) + 40 * c).toInt(); val b = ((p and 255) * (1 - c) + 40 * c).toInt()
                    px[y * pw + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            img.setImageBitmap(Bitmap.createBitmap(px, pw, ph, Bitmap.Config.ARGB_8888))
            info.text = "${Lang.tr("Covers")} ${(SubjectMask.coverage(shown) * 100).toInt()} % ${Lang.tr("of the picture. Red = selected.")}"
        }
        fun replayEdits() {
            edits = ByteArray(cw * ch)
            for (st in strokes) { var i = 0; while (i + 1 < st.pts.size) { SubjectMask.stamp(edits, cw, ch, st.pts[i], st.pts[i + 1], st.r, if (st.add) 1 else 2); i += 2 } }
        }
        /** Heavy part on a background thread; only the newest request is shown. */
        fun recompute() {
            val my = ++gen; val p = par; val g = guide; val e = edits.copyOf()
            info.text = Lang.tr("Working…")
            Thread {
                val base = SubjectMask.base(cov, g, cw, ch, p)
                val ed = SubjectMask.applyEdits(base, e)
                val fin = SubjectMask.last(ed, cw, ch, p)
                act.runOnUiThread { if (my == gen) { edited = ed; shown = fin; paintPreview() } }
            }.start()
        }
        shown = ByteArray(cw * ch); recompute()

        // hand edits: touch the picture
        img.setOnTouchListener { v, ev ->
            if (tool == 0) return@setOnTouchListener false
            val inv = Matrix(); if (!img.imageMatrix.invert(inv)) return@setOnTouchListener true
            val pt = floatArrayOf(ev.x - img.paddingLeft, ev.y - img.paddingTop); inv.mapPoints(pt)
            val mx = (pt[0] / t.width * cw).toInt(); val my = (pt[1] / t.height * ch).toInt()
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.parent?.requestDisallowInterceptTouchEvent(true); strokes.add(Stroke(tool == 1, brush)); true }
                else -> true
            }.also {
                if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE) {
                    if (mx in -brush until cw + brush && my in -brush until ch + brush) {
                        val st = strokes.last(); st.pts.add(mx); st.pts.add(my)
                        SubjectMask.stamp(edits, cw, ch, mx, my, st.r, if (st.add) 1 else 2)
                        SubjectMask.stamp(shown, cw, ch, mx, my, st.r, if (st.add) 255 else 0)   // quick preview; exact result after the finger lifts
                        paintPreview()
                    }
                }
                if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                    if (strokes.isNotEmpty() && strokes.last().pts.isEmpty()) strokes.removeAt(strokes.size - 1)
                    recompute()
                }
            }
        }

        fun row(label: String, min: Int, max: Int, value: Int, set: (Int) -> Unit, heavy: Boolean = true) {
            val lab = txt("", 12f)
            fun show(v: Int) { lab.text = Lang.tr(label) + " " + v }
            show(value)
            col.addView(lab)
            col.addView(SeekBar(act).apply {
                this.max = max - min; progress = value - min
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) show(p + min) }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) { set((s?.progress ?: 0) + min); if (heavy) recompute() }
                })
            })
        }
        fun chip(label: String, on: Boolean, click: () -> Unit) = TextView(act).apply {
            text = Lang.tr(label); textSize = 12f; minHeight = dp(36); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(4))
            setTextColor(if (on) Theme.ON_GOLD else Theme.METAL)
            background = GradientDrawable().apply { setColor(if (on) Theme.GOLD else Theme.MED_GRAY); cornerRadius = dp(8).toFloat() }
            setOnClickListener { click() }
        }
        val lp = { ViewGroup.MarginLayoutParams(WRAP, WRAP).also { it.setMargins(0, dp(6), dp(6), dp(4)) } }

        // hand edit tools
        col.addView(txt("Touch the picture to fix it by hand", 12f).apply { setPadding(0, dp(8), 0, 0) })
        val tools = FlowLayout(act)
        fun drawTools() {
            tools.removeAllViews()
            tools.addView(chip("Look", tool == 0) { tool = 0; drawTools() }, lp())
            tools.addView(chip("Add +", tool == 1) { tool = 1; drawTools() }, lp())
            tools.addView(chip("Remove −", tool == 2) { tool = 2; drawTools() }, lp())
            tools.addView(chip("Undo edit", false) { if (strokes.isNotEmpty()) { strokes.removeAt(strokes.size - 1); replayEdits(); recompute() } }, lp())
            tools.addView(chip("Clear edits", false) { strokes.clear(); replayEdits(); recompute() }, lp())
        }
        drawTools(); col.addView(tools)
        row("Brush size", 4, 80, brush, { brush = it }, heavy = false)

        col.addView(txt("Edge", 12f, Theme.METAL).apply { setPadding(0, dp(10), 0, 0) })
        row("Threshold (%)", 5, 95, par.threshold, { par = SubjectMask.Params(it, par.snap, par.holes, par.specks, par.grow, par.feather) })
        row("Snap to picture edges, px (0 = off)", 0, 12, par.snap, { par = SubjectMask.Params(par.threshold, it, par.holes, par.specks, par.grow, par.feather) })
        row("Grow (+) or shrink (−), px", -12, 12, par.grow, { par = SubjectMask.Params(par.threshold, par.snap, par.holes, par.specks, it, par.feather) })
        row("Soft edge, px", 0, 12, par.feather, { par = SubjectMask.Params(par.threshold, par.snap, par.holes, par.specks, par.grow, it) })
        col.addView(txt("Clean up", 12f, Theme.METAL).apply { setPadding(0, dp(10), 0, 0) })
        row("Fill holes up to (% of subject, 0 = off)", 0, 20, par.holes, { par = SubjectMask.Params(par.threshold, par.snap, it, par.specks, par.grow, par.feather) })
        row("Remove small pieces (% of the biggest, 0 = off)", 0, 30, par.specks, { par = SubjectMask.Params(par.threshold, par.snap, par.holes, it, par.grow, par.feather) })

        val modes = FlowLayout(act); val mv = ArrayList<TextView>()
        fun mark() = mv.forEachIndexed { i, v -> val on = Selection.Mode.values()[i] == mode; v.setTextColor(if (on) Theme.ON_GOLD else Theme.METAL); v.background = GradientDrawable().apply { setColor(if (on) Theme.GOLD else Theme.MED_GRAY); cornerRadius = dp(8).toFloat() } }
        listOf("New" to Selection.Mode.REPLACE, "Add" to Selection.Mode.ADD, "Subtract" to Selection.Mode.SUBTRACT).forEach { (n, m) ->
            mv.add(TextView(act).apply {
                text = Lang.tr(n); textSize = 12f; minHeight = dp(36); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(4))
                setOnClickListener { mode = m; mark() }
            }.also { modes.addView(it, ViewGroup.MarginLayoutParams(WRAP, WRAP).also { l -> l.setMargins(0, dp(8), dp(6), dp(4)) }) })
        }
        col.addView(txt("Selection mode", 12f, Theme.METAL).apply { setPadding(0, dp(10), 0, 0) })
        mark(); col.addView(modes)

        trBuilder(act).setTitle("Select subject").setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton("Select") { _, _ ->
                gen++                                   // ignore any calculation still running
                if (SubjectMask.coverage(shown) <= 0f) { toast("Nothing is selected with these settings."); return@setPositiveButton }
                pv.applySubject(shown, cw, ch, mode)
                toast("Subject selected. Use Invert to select the background instead.")
            }
            .setNegativeButton("Cancel") { _, _ -> gen++ }
            .setOnCancelListener { gen++ }
            .show()
    }
}
