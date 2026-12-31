package com.topz.studio.workspace

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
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
    private var par = SubjectMask.Params()
    private class Stroke(val add: Boolean, val r: Int) { val pts = ArrayList<Int>() }
    private val strokes = ArrayList<Stroke>()

    val hasResult: Boolean get() = cover != null
    private var active: androidx.appcompat.app.AlertDialog? = null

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
                if (small !== snap) small.recycle()
                snap.recycle()
                val pred = SubjectModel.run(act, SubjectMask.prepare(px, aw, ah))
                val a = SubjectMask.finish(pred, aw, ah)
                cover = a; guide = SubjectMask.luma(px); cw = aw; ch = ah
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

    /** Puts the found subject on the canvas in red and opens a small panel: touch the canvas to add (+) or remove (−) parts, two fingers zoom and pan. */
    fun refine() {
        val cov = cover ?: return
        active?.dismiss()
        var mode = pv.selMode
        var add = true
        var brushDp = 22
        var edits = ByteArray(cw * ch)
        var shown = ByteArray(cw * ch)
        var gen = 0
        val ov = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val ovPx = IntArray(cw * ch)
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(2), dp(14), dp(0)) }
        val info = txt("", 11f, Theme.MUTED)

        fun colourOf(v: Byte): Int { val a = ((v.toInt() and 255) * 0.5f).toInt(); return if (a == 0) 0 else (a shl 24) or (255 shl 16) or (40 shl 8) or 40 }
        fun updateInfo() { info.text = "${Lang.tr("Covers")} ${(SubjectMask.coverage(shown) * 100).toInt()} % ${Lang.tr("of the picture. Red = selected.")}" }
        fun fullOverlay() { for (i in ovPx.indices) ovPx[i] = colourOf(shown[i]); ov.setPixels(ovPx, 0, cw, 0, 0, cw, ch); pv.invalidate(); updateInfo() }
        fun rectOverlay(x0: Int, y0: Int, x1: Int, y1: Int) {
            val a = x0.coerceIn(0, cw - 1); val b = y0.coerceIn(0, ch - 1); val c = x1.coerceIn(0, cw - 1); val d = y1.coerceIn(0, ch - 1)
            if (c < a || d < b) return
            val w = c - a + 1; val h = d - b + 1; val tmp = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) tmp[y * w + x] = colourOf(shown[(b + y) * cw + a + x])
            ov.setPixels(tmp, 0, w, a, b, w, h); pv.invalidate()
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
                val fin = SubjectMask.last(SubjectMask.applyEdits(base, e), cw, ch, p)
                act.runOnUiThread { if (my == gen) { shown = fin; fullOverlay() } }
            }.start()
        }
        fun close() { gen++; pv.subjectPainter = null; pv.subjectOverlay = null; pv.invalidate(); ov.recycle(); active = null }

        // painting on the canvas
        pv.subjectPainter = object : PaintView.SubjectPainter {
            var cur: Stroke? = null
            var lx = 0; var ly = 0
            override fun paint(x: Float, y: Float, first: Boolean) {
                val wx = (x * cw / pv.doc.w).toInt(); val wy = (y * ch / pv.doc.h).toInt()
                val rDoc = brushDp * pv.docPerDp(); val r = maxOf(1, (rDoc * cw / pv.doc.w).toInt())
                pv.subjectRingR = rDoc
                if (first || cur == null) { cur = Stroke(add, r).also { strokes.add(it) }; lx = wx; ly = wy }
                val st = cur ?: return
                val v = if (st.add) 1 else 2
                // dabs along the way so a quick drag leaves no gaps
                val dist = Math.hypot((wx - lx).toDouble(), (wy - ly).toDouble()); val steps = maxOf(1, (dist / maxOf(1, st.r / 3)).toInt())
                var x0 = cw; var y0 = ch; var x1 = 0; var y1 = 0
                for (i in 1..steps) {
                    val px = lx + (wx - lx) * i / steps; val py = ly + (wy - ly) * i / steps
                    st.pts.add(px); st.pts.add(py)
                    SubjectMask.stamp(edits, cw, ch, px, py, st.r, v)
                    SubjectMask.stamp(shown, cw, ch, px, py, st.r, if (st.add) 255 else 0)   // quick preview; exact result after the finger lifts
                    x0 = minOf(x0, px - st.r); y0 = minOf(y0, py - st.r); x1 = maxOf(x1, px + st.r); y1 = maxOf(y1, py + st.r)
                }
                lx = wx; ly = wy
                rectOverlay(x0, y0, x1, y1)
            }
            override fun lift() { val c = cur ?: return; if (c.pts.isEmpty()) strokes.remove(c); cur = null; recompute() }
            override fun cancel() { cur?.let { strokes.remove(it) }; if (cur != null) { cur = null; replayEdits(); recompute() } }
        }
        pv.subjectOverlay = ov
        replayEdits(); recompute()

        // ----- the panel -----
        fun chip(label: String, on: Boolean, click: () -> Unit) = TextView(act).apply {
            text = Lang.tr(label); textSize = 12f; minHeight = dp(36); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(4))
            setTextColor(if (on) Theme.ON_GOLD else Theme.METAL)
            background = GradientDrawable().apply { setColor(if (on) Theme.GOLD else Theme.MED_GRAY); cornerRadius = dp(8).toFloat() }
            setOnClickListener { click() }
        }
        val lp = { ViewGroup.MarginLayoutParams(WRAP, WRAP).also { it.setMargins(0, dp(2), dp(6), dp(2)) } }
        fun row(into: LinearLayout, label: String, min: Int, max: Int, value: Int, set: (Int) -> Unit, heavy: Boolean = true) {
            val lab = txt("", 12f)
            fun show(v: Int) { lab.text = Lang.tr(label) + " " + v }
            show(value)
            into.addView(lab)
            into.addView(SeekBar(act).apply {
                this.max = max - min; progress = value - min
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) { show(p + min); if (!heavy) set(p + min) } }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) { if (heavy) { set((s?.progress ?: 0) + min); recompute() } }
                })
            })
        }
        val page = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        var showSettings = false
        fun build() {
            col.removeAllViews()
            val top = FlowLayout(act)
            top.addView(chip("Edit on canvas", !showSettings) { showSettings = false; build() }, lp())
            top.addView(chip("Edge and clean-up", showSettings) { showSettings = true; build() }, lp())
            col.addView(top)
            page.removeAllViews()
            if (!showSettings) {
                val tools = FlowLayout(act)
                tools.addView(chip("Add +", add) { add = true; build() }, lp())
                tools.addView(chip("Remove −", !add) { add = false; build() }, lp())
                tools.addView(chip("Undo edit", false) { if (strokes.isNotEmpty()) { strokes.removeAt(strokes.size - 1); replayEdits(); recompute() } }, lp())
                tools.addView(chip("Clear edits", false) { strokes.clear(); replayEdits(); recompute() }, lp())
                page.addView(tools)
                row(page, "Brush size (on screen)", 6, 60, brushDp, { brushDp = it }, heavy = false)
                page.addView(txt("One finger paints. Two fingers zoom and move the picture: zoom in for fine work.", 11f, Theme.MUTED))
                col.addView(page)
            } else {
                val inner = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
                row(inner, "Threshold (%)", 5, 95, par.threshold, { par = SubjectMask.Params(it, par.snap, par.holes, par.specks, par.grow, par.feather) })
                row(inner, "Snap to picture edges, px (0 = off)", 0, 12, par.snap, { par = SubjectMask.Params(par.threshold, it, par.holes, par.specks, par.grow, par.feather) })
                row(inner, "Grow (+) or shrink (−), px", -12, 12, par.grow, { par = SubjectMask.Params(par.threshold, par.snap, par.holes, par.specks, it, par.feather) })
                row(inner, "Soft edge, px", 0, 12, par.feather, { par = SubjectMask.Params(par.threshold, par.snap, par.holes, par.specks, par.grow, it) })
                row(inner, "Fill holes up to (% of subject, 0 = off)", 0, 20, par.holes, { par = SubjectMask.Params(par.threshold, par.snap, it, par.specks, par.grow, par.feather) })
                row(inner, "Remove small pieces (% of the biggest, 0 = off)", 0, 30, par.specks, { par = SubjectMask.Params(par.threshold, par.snap, par.holes, it, par.grow, par.feather) })
                val modes = FlowLayout(act); val mv = ArrayList<TextView>()
                fun mark() = mv.forEachIndexed { i, v -> val on = Selection.Mode.values()[i] == mode; v.setTextColor(if (on) Theme.ON_GOLD else Theme.METAL); v.background = GradientDrawable().apply { setColor(if (on) Theme.GOLD else Theme.MED_GRAY); cornerRadius = dp(8).toFloat() } }
                listOf("New" to Selection.Mode.REPLACE, "Add" to Selection.Mode.ADD, "Subtract" to Selection.Mode.SUBTRACT).forEach { (n, m) ->
                    mv.add(TextView(act).apply {
                        text = Lang.tr(n); textSize = 12f; minHeight = dp(36); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(4))
                        setOnClickListener { mode = m; mark() }
                    }.also { modes.addView(it, lp()) })
                }
                inner.addView(txt("Selection mode", 12f, Theme.METAL).apply { setPadding(0, dp(8), 0, 0) })
                mark(); inner.addView(modes)
                page.addView(ScrollView(act).apply { addView(inner) }, LinearLayout.LayoutParams(MATCH, dp(190)))
                col.addView(page)
            }
            col.addView(info)
        }
        build()

        val d = trBuilder(act).setTitle("Select subject").setView(col)
            .setPositiveButton("Select") { _, _ ->
                gen++                                   // ignore any calculation still running
                if (SubjectMask.coverage(shown) <= 0f) toast("Nothing is selected with these settings.")
                else { pv.applySubject(shown, cw, ch, mode); toast("Subject selected. Use Invert to select the background instead.") }
            }
            .setNegativeButton("Cancel", null)
            .setOnDismissListener { close() }
            .create()
        active = d
        d.setCanceledOnTouchOutside(false)
        d.show()
        d.window?.let { w ->
            w.setGravity(Gravity.BOTTOM)
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)   // touches above the panel reach the canvas
        }
    }
}
