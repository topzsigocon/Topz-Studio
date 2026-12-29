package com.topz.studio.workspace

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.provider.DocumentsContract
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.topz.studio.document.ImageIO
import com.topz.studio.drawing.Action
import com.topz.studio.drawing.ActionRunner
import com.topz.studio.drawing.ActionStep
import com.topz.studio.drawing.ActionSteps
import com.topz.studio.drawing.ActionStore
import com.topz.studio.drawing.AdjustSession
import com.topz.studio.drawing.PaintDocument
import com.topz.studio.drawing.PaintLayer
import com.topz.studio.drawing.ReadyActions
import com.topz.studio.drawing.isEditedName
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.math.max

/** What the Actions screens need from the painting screen. */
interface ActionsHost {
    val activity: Activity
    fun doc(): PaintDocument
    fun maskEditing(): Boolean
    /** Redraw the canvas and refresh undo / changed state (UI thread). */
    fun layerChanged()
    fun setBusy(b: Boolean)
    fun pickFolder(cb: (Uri) -> Unit)
    fun pickFile(cb: (Uri) -> Unit)
}

/**
 * Actions: record adjustments as a named list of steps, then play it on the active layer, on every layer, or on a whole folder of pictures.
 * Recording only captures what is applied (Apply in an adjustment dialog); extra steps (flip, rotate, resize) can be added by hand.
 */
class ActionsUi(private val h: ActionsHost) {
    private val ctx get() = h.activity
    private val file get() = File(ctx.filesDir, "actions.txt")
    private var list: MutableList<Action> = load()
    /** The Action being recorded, or null. */
    var recording: Action? = null
        private set

    private fun load(): MutableList<Action> = try { if (file.exists()) ActionStore.decode(file.readText()).toMutableList() else ArrayList() } catch (e: Exception) { ArrayList() }
    private fun save() { try { val t = File(ctx.filesDir, "actions.tmp"); t.writeText(ActionStore.encode(list)); if (!t.renameTo(file)) { file.delete(); t.renameTo(file) } } catch (e: Exception) { } }
    private fun toast(m: String, long: Boolean = false) = ctx.runOnUiThread { Toast.makeText(ctx, Lang.tr(m), if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show() }
    private fun dlg(): AlertDialog.Builder = trBuilder(ctx)

    /** Called by the adjustment dialogs when a change was applied. */
    fun recordStep(s: ActionStep) {
        val r = recording ?: return
        r.steps.add(s)
        toast("Recorded step ${r.steps.size}: ${s.label()}")
    }

    fun statusLabel(): String? = recording?.let { "● Recording “${it.name}” (${it.steps.size})" }

    private fun input(title: String, initial: String, number: Boolean = false, ok: (String) -> Unit) {
        val et = EditText(ctx).apply {
            setSingleLine(); setText(initial); setSelectAllOnFocus(true)
            setTextColor(com.topz.studio.workspace.Theme.WHITE)
            if (number) inputType = InputType.TYPE_CLASS_NUMBER
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(et) }
        dlg().setTitle(title).setView(col).setPositiveButton("OK") { _, _ -> ok(et.text.toString().trim()) }.setNegativeButton("Cancel", null).show()
    }

    private fun dp(n: Int) = (n * ctx.resources.displayMetrics.density).toInt()

    // ---------- main screen ----------
    fun show() {
        val rec = recording
        val items = ArrayList<String>(); val acts = ArrayList<() -> Unit>()
        if (rec != null) {
            items.add("■ Stop recording and save “${rec.name}” (${rec.steps.size} steps)"); acts.add { stopRecording(true) }
            items.add("✕ Cancel recording"); acts.add { stopRecording(false) }
        } else {
            items.add("● Record a new action…"); acts.add { newRecording() }
        }
        for (a in list) { items.add("${a.name}  (${a.steps.size} steps)"); acts.add { actionMenu(a) } }
        items.add("+ Add ready-made actions…"); acts.add { readyDialog() }
        items.add("⇩ Import an action file…"); acts.add { importFile() }
        items.add("ℹ How actions work"); acts.add {
            dlg().setTitle("Actions").setMessage("An Action is a list of steps (adjustments, flips, resize) that you record once and play again on a layer, on every layer or on a folder of pictures.\n\nTap “Record a new action”, then apply adjustments as usual (File → Adjustments). Open File → Actions again to stop and save. Steps can be edited, reordered and added by hand under “Steps…”.\n\nOn a single layer only colour, blur and sharpen steps run (and flips when nothing is selected); rotate and resize need the whole picture and are used on folders.").setPositiveButton("OK", null).show()
        }
        val title = if (list.isEmpty() && rec == null) "Actions" else "Actions (${list.size})"
        dlg().setTitle(title).setItems(items.toTypedArray()) { _, i -> acts[i]() }.setNegativeButton("Close", null).show()
    }

    private fun newRecording() {
        input("Name of the new action", ActionStore.uniqueName(list, "Action ${list.size + 1}")) { n ->
            recording = Action(ActionStore.uniqueName(list, n))
            toast("Recording. Apply adjustments as usual; open File → Actions when you are done.", true)
        }
    }

    private fun stopRecording(keep: Boolean) {
        val r = recording ?: return
        recording = null
        if (!keep) { toast("Recording cancelled"); return }
        if (r.steps.isEmpty()) { toast("Nothing was recorded, so nothing was saved"); return }
        list.add(r); save(); toast("Saved the action “${r.name}” (${r.steps.size} steps)")
    }

    private fun actionMenu(a: Action) {
        val items = arrayOf("Play on the active layer", "Play on every visible layer", "Play on a folder of pictures…", "Steps…", "Rename…", "Duplicate", "Save as a file to share…", "Delete")
        dlg().setTitle(a.name).setItems(items) { _, i ->
            when (i) {
                0 -> playOnLayer(a)
                1 -> playOnAllLayers(a)
                2 -> playOnFolder(a)
                3 -> stepsDialog(a)
                4 -> input("Rename action", a.name) { n -> if (n.isNotEmpty()) { a.name = ActionStore.uniqueName(list.filter { it !== a }, n); save() } }
                5 -> { list.add(list.indexOf(a) + 1, a.copy(ActionStore.uniqueName(list, a.name + " copy"))); save(); toast("Duplicated") }
                6 -> exportFile(a)
                else -> dlg().setTitle("Delete “${a.name}”?").setPositiveButton("Delete") { _, _ -> list.remove(a); save() }.setNegativeButton("Cancel", null).show()
            }
        }.show()
    }

    // ---------- steps ----------
    private fun stepsDialog(a: Action) {
        val items = ArrayList<String>(); a.steps.forEachIndexed { i, s -> items.add("${i + 1}. ${s.label()}") }
        items.add("+ Add a step…")
        dlg().setTitle("${a.name} – steps").setItems(items.toTypedArray()) { _, i ->
            if (i == a.steps.size) addStep(a) else stepMenu(a, i)
        }.setNegativeButton("Back", null).show()
    }

    private fun stepMenu(a: Action, i: Int) {
        val st = a.steps[i]
        val items = ArrayList<String>(); val acts = ArrayList<() -> Unit>()
        if (ActionSteps.specs(st.type).isNotEmpty()) { items.add("Edit values…"); acts.add { editValues(a, i) } }
        items.add("Move up"); acts.add { if (i > 0) { val x = a.steps.removeAt(i); a.steps.add(i - 1, x) }; save(); stepsDialog(a) }
        items.add("Move down"); acts.add { if (i < a.steps.size - 1) { val x = a.steps.removeAt(i); a.steps.add(i + 1, x) }; save(); stepsDialog(a) }
        items.add("Delete this step"); acts.add { a.steps.removeAt(i); save(); stepsDialog(a) }
        dlg().setTitle(st.label()).setItems(items.toTypedArray()) { _, k -> acts[k]() }.show()
    }

    private fun editValues(a: Action, i: Int) {
        val st = a.steps[i]; val sp = ActionSteps.specs(st.type)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val fields = sp.mapIndexed { k, x ->
            col.addView(TextView(ctx).apply { text = "${Lang.tr(x.label)} (${x.min} … ${x.max})"; setTextColor(Theme.WHITE); textSize = 12f; setPadding(0, dp(6), 0, 0) })
            EditText(ctx).apply {
                setSingleLine(); setText(st.p.getOrElse(k) { 0 }.toString()); setTextColor(Theme.WHITE)
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            }.also { col.addView(it) }
        }
        dlg().setTitle(st.label()).setView(android.widget.ScrollView(ctx).apply { addView(col) })
            .setPositiveButton("OK") { _, _ ->
                val v = fields.map { it.text.toString().trim().toIntOrNull() }
                if (v.any { it == null }) { toast("Enter whole numbers"); return@setPositiveButton }
                a.steps[i] = ActionSteps.clamped(ActionStep(st.type, v.map { it!! })); save(); stepsDialog(a)
            }.setNegativeButton("Cancel", null).show()
    }

    // ---------- ready-made actions, share files ----------
    private fun readyDialog() {
        val names = ReadyActions.all.map { "${it.name}  (${it.steps.size} steps)" }.toTypedArray()
        val on = BooleanArray(names.size)
        dlg().setTitle("Add ready-made actions").setMultiChoiceItems(names, on) { _, i, c -> on[i] = c }
            .setPositiveButton("Add") { _, _ ->
                var n = 0
                ReadyActions.all.forEachIndexed { i, r -> if (on[i]) { list.add(r.copy(ActionStore.uniqueName(list, r.name))); n++ } }
                if (n > 0) { save(); toast("Added $n action${if (n == 1) "" else "s"}") }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun importFile() {
        h.pickFile { uri ->
            try {
                val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { if (it.size > 4_000_000) null else String(it, Charsets.UTF_8) }
                val got = if (text == null) emptyList() else ActionStore.decode(text)
                if (got.isEmpty()) { toast("No actions found in that file"); return@pickFile }
                for (g in got) list.add(g.copy(ActionStore.uniqueName(list, g.name)))
                save(); toast("Imported ${got.size} action${if (got.size == 1) "" else "s"}")
            } catch (e: Throwable) { toast("Could not read the file: ${e.message ?: e.javaClass.simpleName}", true) }
        }
    }

    /** Writes the action as a small text file into Download/Topz Studio (no picker), so it can be sent to someone and imported there. */
    private fun exportFile(a: Action) {
        try {
            val safe = a.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "action" }
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "$safe.topzactions")
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/Topz Studio")
            }
            val coll = android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = ctx.contentResolver.insert(coll, values) ?: throw IllegalStateException("MediaStore refused the file")
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(ActionStore.encode(listOf(a)).toByteArray(Charsets.UTF_8)) } ?: throw IllegalStateException("cannot write")
            toast("Saved: Download/Topz Studio/$safe.topzactions", true)
        } catch (e: Throwable) { toast("Could not save the file: ${e.message ?: e.javaClass.simpleName}", true) }
    }

    private fun addStep(a: Action) {
        val names = arrayOf("Flip left-right", "Flip top-bottom", "Rotate 90° clockwise (folder / whole picture only)", "Fit within … px (folder / whole picture only)", "Invert colours")
        dlg().setTitle("Add a step").setItems(names) { _, k ->
            fun add(s: ActionStep) { a.steps.add(s); save(); stepsDialog(a) }
            when (k) {
                0 -> add(ActionStep(ActionSteps.FLIPH))
                1 -> add(ActionStep(ActionSteps.FLIPV))
                2 -> add(ActionStep(ActionSteps.ROT90))
                3 -> input("Longest side in pixels", "1600", number = true) { v -> v.toIntOrNull()?.takeIf { it in 16..20000 }?.let { add(ActionStep(ActionSteps.RESIZE, listOf(it))) } ?: toast("Enter a number from 16 to 20000") }
                else -> add(ActionStep(ActionSteps.INVERT))
            }
        }.setNegativeButton("Back", null).show()
    }

    // ---------- play on layers ----------
    private fun whyNot(l: PaintLayer, a: Action): String? = when {
        h.maskEditing() -> "You are editing the mask: tap the layer thumbnail first"
        l.isVector -> "Rasterize the vector layer first"
        !l.visible -> "The layer is hidden"
        l.locked -> "The layer is locked"
        l.alphaLock && a.steps.any { it.type == ActionSteps.BLUR || it.type == ActionSteps.SHARPEN } -> "Turn alpha lock off to use Blur / Sharpen"
        else -> null
    }

    private fun checkPlayable(a: Action): Boolean {
        if (recording != null) { toast("Stop recording first"); return false }
        if (a.steps.isEmpty()) { toast("This action has no steps"); return false }
        return true
    }

    private fun playOnLayer(a: Action) {
        if (!checkPlayable(a)) return
        val l = h.doc().activeLayer()
        whyNot(l, a)?.let { toast(it); return }
        runLayers(a, listOf(l))
    }

    private fun playOnAllLayers(a: Action) {
        if (!checkPlayable(a)) return
        val ok = h.doc().layers.filter { whyNot(it, a) == null }
        if (ok.isEmpty()) { toast("No layer can be changed (hidden, locked, vector or mask editing)"); return }
        dlg().setTitle("Play “${a.name}” on ${ok.size} layer${if (ok.size == 1) "" else "s"}?")
            .setMessage("Each layer is one undo step. Hidden, locked and vector layers are skipped.")
            .setPositiveButton("Play") { _, _ -> runLayers(a, ok) }.setNegativeButton("Cancel", null).show()
    }

    /** Layer by layer: the work runs in the background, the layer is changed and the undo step added on the UI thread. */
    private fun runLayers(a: Action, layers: List<PaintLayer>) {
        h.setBusy(true); toast("Playing “${a.name}”…")
        val doc = h.doc()
        Thread {
            var done = 0; var skippedSteps = 0; var failed: String? = null
            for (l in layers) {
                try {
                    val session = AdjustSession(doc, l)
                    val r = session.computeAction(a.steps)
                    val latch = CountDownLatch(1)
                    ctx.runOnUiThread {
                        try {
                            session.show(r)
                            session.commit()?.let { doc.history.push(it) }
                            h.layerChanged()
                        } finally { latch.countDown() }
                    }
                    latch.await()
                    done++
                    skippedSteps += a.steps.count { it.geometric || (it.moves && doc.selection.active) }
                } catch (e: OutOfMemoryError) { failed = "Not enough memory"; break }
                catch (e: Throwable) { failed = e.message ?: "Could not play"; break }
            }
            ctx.runOnUiThread {
                h.setBusy(false)
                val extra = if (skippedSteps > 0) " Some steps need the whole picture and were skipped (rotate, resize, flips under a selection)." else ""
                toast(if (failed != null) "Stopped after $done layer(s): $failed" else "Done: $done layer${if (done == 1) "" else "s"} changed.$extra", true)
            }
        }.start()
    }

    // ---------- play on a folder ----------
    private fun playOnFolder(a: Action) {
        if (!checkPlayable(a)) return
        h.pickFolder { tree -> formatDialog(a, tree) }
    }

    private fun formatDialog(a: Action, tree: Uri) {
        val fmts = ImageIO.Format.values()
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        fun label(t: String) = TextView(ctx).apply { text = Lang.tr(t); setTextColor(Theme.WHITE); textSize = 13f; setPadding(0, dp(8), 0, dp(2)) }
        col.addView(label("Save the results as"))
        val group = android.widget.RadioGroup(ctx)
        fmts.forEachIndexed { i, f -> group.addView(android.widget.RadioButton(ctx).apply { text = f.label; id = 1000 + i; setTextColor(Theme.WHITE) }) }
        group.check(1000); col.addView(group)
        var quality = 92
        val qText = TextView(ctx).apply { text = "${Lang.tr("JPEG quality")}: 92"; setTextColor(Theme.WHITE); textSize = 12f }
        col.addView(qText)
        col.addView(android.widget.SeekBar(ctx).apply {
            max = 50; progress = 42
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar, p: Int, u: Boolean) { quality = 50 + p; qText.text = "${Lang.tr("JPEG quality")}: $quality" }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar) {}
            })
        })
        val skip = android.widget.CheckBox(ctx).apply { text = Lang.tr("Skip pictures that are already edited (name ends with _edited)"); isChecked = true; setTextColor(Theme.WHITE); textSize = 13f }
        col.addView(skip)
        dlg().setTitle("Folder options (results go to a new folder “Topz Actions”)").setView(android.widget.ScrollView(ctx).apply { addView(col) })
            .setPositiveButton("Start") { _, _ -> runFolder(a, tree, fmts[(group.checkedRadioButtonId - 1000).coerceIn(0, fmts.size - 1)], quality, skip.isChecked) }
            .setNegativeButton("Cancel", null).show()
    }

    private class Img(val id: String, val name: String)

    private fun listImages(tree: Uri, parentId: String): List<Img> {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val out = ArrayList<Img>()
        ctx.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val mime = c.getString(2) ?: ""
                if (mime.startsWith("image/") && !mime.contains("svg")) out.add(Img(c.getString(0), c.getString(1) ?: "image"))
            }
        }
        return out.sortedBy { it.name.lowercase() }
    }

    private fun findDir(tree: Uri, parentId: String, name: String): String? {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        ctx.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) if (c.getString(1) == name && c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) return c.getString(0)
        }
        return null
    }

    private fun runFolder(a: Action, tree: Uri, fmt: ImageIO.Format, quality: Int, skipEdited: Boolean) {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val cr = ctx.contentResolver
        val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
        val msgView = TextView(ctx).apply { text = Lang.tr("Looking for pictures…"); setTextColor(com.topz.studio.workspace.Theme.WHITE); setPadding(dp(20), dp(12), dp(20), dp(8)) }
        val progress = dlg().setTitle("Playing “${a.name}”").setView(msgView).setCancelable(false)
            .setNegativeButton("Stop") { _, _ -> cancel.set(true) }.show()
        Thread {
            var ok = 0; var skippedEdited = 0; val failed = ArrayList<String>()
            var outShown: Uri? = null
            try {
                val all = listImages(tree, rootId)
                val images = if (skipEdited) all.filter { !isEditedName(it.name) } else all
                skippedEdited = all.size - images.size
                if (images.isEmpty()) {
                    ctx.runOnUiThread { progress.dismiss(); toast(if (all.isEmpty()) "No pictures found in that folder" else "Every picture there is already edited (names end with _edited)", true) }
                    return@Thread
                }
                val rootUri = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
                val outId = findDir(tree, rootId, "Topz Actions")
                    ?: DocumentsContract.createDocument(cr, rootUri, DocumentsContract.Document.MIME_TYPE_DIR, "Topz Actions")?.let { DocumentsContract.getDocumentId(it) }
                    ?: throw IllegalStateException("Cannot create the output folder here. Choose a folder inside Pictures or Documents.")
                val outUri = DocumentsContract.buildDocumentUriUsingTree(tree, outId)
                outShown = outUri
                for ((n, img) in images.withIndex()) {
                    if (cancel.get()) break
                    ctx.runOnUiThread { msgView.text = "${n + 1} / ${images.size}\n${img.name}" }
                    try {
                        val src = DocumentsContract.buildDocumentUriUsingTree(tree, img.id)
                        processOne(a, src, outUri, img.name, fmt, quality)
                        ok++
                    } catch (e: OutOfMemoryError) { failed.add("${img.name}: not enough memory") }
                    catch (e: Throwable) { failed.add("${img.name}: ${e.message ?: e.javaClass.simpleName}") }
                }
                val stopped = cancel.get()
                ctx.runOnUiThread {
                    progress.dismiss()
                    val where = (rootId.substringAfter(':', "").trim('/')).let { if (it.isEmpty()) "Topz Actions" else "$it/Topz Actions" }
                    val sb = StringBuilder("${if (stopped) "Stopped. " else ""}$ok picture${if (ok == 1) "" else "s"} saved in:\n$where")
                    if (skippedEdited > 0) sb.append("\n\n$skippedEdited already-edited picture${if (skippedEdited == 1) "" else "s"} skipped.")
                    if (failed.isNotEmpty()) { sb.append("\n\n${failed.size} failed:\n"); failed.take(6).forEach { sb.append("• ").append(it).append('\n') } }
                    val d = dlg().setTitle("Folder done").setMessage(sb.toString()).setPositiveButton("OK", null)
                    outShown?.let { u -> d.setNeutralButton("Open folder") { _, _ -> openFolder(u, where) } }
                    d.show()
                }
            } catch (e: Throwable) {
                ctx.runOnUiThread { progress.dismiss(); dlg().setTitle("Could not play on the folder").setMessage(e.message ?: e.javaClass.simpleName).setPositiveButton("OK", null).show() }
            }
        }.start()
    }

    /** Decode one picture (at most about 16 megapixels), turn it upright by its EXIF tag, play the steps, write the result. */
    private fun openFolder(u: Uri, where: String) {
        try {
            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(u, DocumentsContract.Document.MIME_TYPE_DIR)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Throwable) { toast("Your file manager could not open it. Look for: $where", true) }
    }

    private fun processOne(a: Action, src: Uri, outDir: Uri, name: String, fmt: ImageIO.Format, quality: Int) {
        val cr = ctx.contentResolver
        val bytes = cr.openInputStream(src)?.use { it.readBytes() } ?: throw IllegalStateException("cannot open")
        if (bytes.size > 80 * 1024 * 1024) throw IllegalStateException("file too large")
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, b)
        if (b.outWidth <= 0 || b.outHeight <= 0) throw IllegalStateException("not a picture")
        var s = 1
        while ((b.outWidth.toLong() / s) * (b.outHeight.toLong() / s) > 16_000_000L) s *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.ARGB_8888 })
            ?: throw IllegalStateException("cannot read")
        var w = bmp.width; var hh = bmp.height
        var px = IntArray(w * hh); bmp.getPixels(px, 0, w, 0, 0, w, hh); bmp.recycle()
        val orient = try { android.media.ExifInterface(java.io.ByteArrayInputStream(bytes)).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) } catch (e: Throwable) { 1 }
        val pre = when (orient) {
            2 -> listOf(ActionStep(ActionSteps.FLIPH)); 4 -> listOf(ActionStep(ActionSteps.FLIPV))
            3 -> List(2) { ActionStep(ActionSteps.ROT90) }; 6 -> listOf(ActionStep(ActionSteps.ROT90)); 8 -> List(3) { ActionStep(ActionSteps.ROT90) }
            else -> emptyList()
        }
        val out = ActionRunner.run(pre + a.steps, px, w, hh, null, geometry = true)
        px = out.px; w = out.w; hh = out.h
        var res = Bitmap.createBitmap(px, w, hh, Bitmap.Config.ARGB_8888)
        if (fmt == ImageIO.Format.JPEG) {   // JPEG has no transparency: put the picture on white
            val flat = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888); val c = Canvas(flat); c.drawColor(-1); c.drawBitmap(res, 0f, 0f, null)
            res.recycle(); res = flat
        }
        try {
            val base = name.substringBeforeLast('.', name)
            val doc = DocumentsContract.createDocument(cr, outDir, fmt.mime, "${base}_edited.${fmt.ext}") ?: throw IllegalStateException("cannot create the file")
            cr.openOutputStream(doc)?.use { ImageIO.export(res, fmt, it, quality) } ?: throw IllegalStateException("cannot write the file")
        } finally { res.recycle() }
    }
}
