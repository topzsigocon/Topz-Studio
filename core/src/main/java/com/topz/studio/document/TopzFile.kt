package com.topz.studio.document

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.topz.studio.drawing.Blends
import com.topz.studio.drawing.FxSpec
import com.topz.studio.drawing.PaintDocument
import com.topz.studio.drawing.PaintLayer
import com.topz.studio.drawing.VectorBrushIO
import com.topz.studio.drawing.VectorLayers
import com.topz.studio.vector.Doc
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class TopzFormatException(msg: String) : IOException(msg)

/**
 * The native .topz project format: a ZIP container with `manifest.json` (first entry) and one PNG per
 * layer (`layers/N.png`). The manifest keeps canvas size, DPI, paper colour, active layer and every layer
 * property (name, visibility, lock, alpha lock, opacity, blend mode). A vector layer also has a `vector/N.json`
 * entry (the Vec.Draw document); its PNG stays as the rendered fallback. Readers must ignore entries they do not know.
 */
object TopzFile {
    const val VERSION = 1
    private const val MAX_SIDE = 16384
    private const val MAX_PIXELS = 100_000_000L
    private const val MAX_LAYERS = 512
    private const val MAX_ENTRY = 400L * 1024 * 1024
    private val LAYER_NAME = Regex("layers/\\d{1,4}\\.png")
    private val VECTOR_NAME = Regex("vector/\\d{1,4}\\.json")
    private val VBRUSH_NAME = Regex("vbrush/\\d{1,4}\\.json")
    private val MASK_NAME = Regex("masks/\\d{1,4}\\.png")
    private const val MAX_VECTOR = 128L * 1024 * 1024

    fun write(doc: PaintDocument, out: OutputStream) {
        val z = ZipOutputStream(out)
        z.setLevel(1)
        val layers = JSONArray()
        doc.layers.forEachIndexed { i, l ->
            val o = JSONObject().put("name", l.name).put("visible", l.visible).put("locked", l.locked)
                .put("alphaLock", l.alphaLock).put("opacity", l.opacity.toDouble())
                .put("blend", Blends.nameOf(l.blend)).put("file", "layers/$i.png").put("clip", l.clip).put("reference", l.reference)
            if (l.vec != null) o.put("vector", "vector/$i.json")
            if (l.vb != null) o.put("vbrush", "vbrush/$i.json")
            if (l.mask != null) o.put("mask", "masks/$i.png")
            if (l.fx.isNotEmpty()) o.put("fx", JSONArray().also { a -> l.fx.forEach { a.put(it.encode()) } })
            layers.put(o)
        }
        val m = JSONObject().put("format", "topz").put("version", VERSION).put("app", "Topz Studio")
            .put("width", doc.w).put("height", doc.h).put("dpi", doc.dpi).put("paper", doc.paper)
            .put("active", doc.active).put("layers", layers)
        z.putNextEntry(ZipEntry("manifest.json"))
        z.write(m.toString(2).toByteArray(Charsets.UTF_8))
        z.closeEntry()
        if (doc.palettes.isNotEmpty()) {
            z.putNextEntry(ZipEntry("palettes.txt"))
            z.write(com.topz.studio.color.PaletteStore.encode(doc.palettes).toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
        doc.layers.forEachIndexed { i, l ->
            z.putNextEntry(ZipEntry("layers/$i.png"))
            if (!l.bmp.compress(Bitmap.CompressFormat.PNG, 100, z)) throw IOException("PNG encoding failed")
            z.closeEntry()
            l.mask?.let { mk ->
                z.putNextEntry(ZipEntry("masks/$i.png"))
                if (!mk.compress(Bitmap.CompressFormat.PNG, 100, z)) throw IOException("PNG encoding failed")
                z.closeEntry()
            }
            l.vb?.let { vb ->
                z.putNextEntry(ZipEntry("vbrush/$i.json"))
                z.write(VectorBrushIO.toJson(vb).toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
            val v = l.vec
            if (v != null) {
                z.putNextEntry(ZipEntry("vector/$i.json"))
                z.write(v.toJson().toString().toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
        }
        z.finish()
        out.flush()
    }

    private class Spec(
        val name: String, val visible: Boolean, val locked: Boolean, val alphaLock: Boolean,
        val opacity: Float, val blend: String, val file: String, val vector: String = "", val clip: Boolean = false, val mask: String = "", val reference: Boolean = false,
        val fx: List<String> = emptyList(), val vbrush: String = ""
    )

    private fun readLimited(z: InputStream, limit: Long): ByteArray {
        val bos = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = z.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw TopzFormatException("File entry is too large")
            bos.write(buf, 0, n)
        }
        return bos.toByteArray()
    }

    /** Read a project. Throws [TopzFormatException] / IOException when the file is invalid or damaged. */
    fun read(input: InputStream): PaintDocument {
        val z = ZipInputStream(input)
        var w = 0; var h = 0; var dpi = 300; var paper = 0xFFFFFFFF.toInt(); var active = 0
        var specs: List<Spec>? = null
        val decoded = HashMap<String, Bitmap>()
        val vectors = HashMap<String, String>()
        val vbrushes = HashMap<String, String>()
        val masks = HashMap<String, Bitmap>()
        var palettesText: String? = null
        try {
            while (true) {
                val e = z.nextEntry ?: break
                val name = e.name
                if (name == "manifest.json") {
                    val j = try { JSONObject(String(readLimited(z, 8L * 1024 * 1024), Charsets.UTF_8)) }
                    catch (ex: org.json.JSONException) { throw TopzFormatException("manifest.json is damaged") }
                    if (j.optString("format") != "topz") throw TopzFormatException("Not a Topz Studio project")
                    if (j.optInt("version", 0) > VERSION) throw TopzFormatException("This file was made by a newer version of Topz Studio")
                    w = j.optInt("width"); h = j.optInt("height")
                    if (w !in 1..MAX_SIDE || h !in 1..MAX_SIDE || w.toLong() * h > MAX_PIXELS) throw TopzFormatException("Invalid canvas size")
                    dpi = j.optInt("dpi", 300).coerceIn(1, 2400)
                    paper = j.optInt("paper", paper)
                    active = j.optInt("active", 0)
                    val arr = j.optJSONArray("layers") ?: throw TopzFormatException("Project has no layers")
                    if (arr.length() !in 1..MAX_LAYERS) throw TopzFormatException("Invalid layer count")
                    specs = (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        Spec(
                            o.optString("name", "Layer ${i + 1}"), o.optBoolean("visible", true), o.optBoolean("locked", false),
                            o.optBoolean("alphaLock", false), o.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
                            o.optString("blend", "Normal"), o.optString("file"), o.optString("vector", ""), o.optBoolean("clip", false), o.optString("mask", ""), o.optBoolean("reference", false),
                            o.optJSONArray("fx")?.let { a -> (0 until a.length()).map { k -> a.optString(k) } } ?: emptyList(),
                            o.optString("vbrush", "")
                        )
                    }
                } else if (LAYER_NAME.matches(name)) {
                    val sp = specs ?: throw TopzFormatException("manifest.json must be the first entry")
                    if (sp.none { it.file == name }) continue
                    val bytes = readLimited(z, MAX_ENTRY)
                    val opt = BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt)
                        ?: throw TopzFormatException("Layer image is damaged: $name")
                    if (bmp.width != w || bmp.height != h) { bmp.recycle(); throw TopzFormatException("Layer size does not match the canvas: $name") }
                    if (!bmp.isMutable || bmp.config != Bitmap.Config.ARGB_8888) {
                        val c = bmp.copy(Bitmap.Config.ARGB_8888, true); bmp.recycle(); bmp = c
                    }
                    decoded[name] = bmp
                } else if (MASK_NAME.matches(name)) {
                    val sp = specs ?: throw TopzFormatException("manifest.json must be the first entry")
                    if (sp.none { it.mask == name }) continue
                    val bytes = readLimited(z, MAX_ENTRY)
                    val opt = BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    val mb = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt)
                    if (mb != null && mb.width == w && mb.height == h) {
                        masks[name] = if (mb.isMutable && mb.config == Bitmap.Config.ARGB_8888) mb else mb.copy(Bitmap.Config.ARGB_8888, true).also { mb.recycle() }
                    } else mb?.recycle()          // a damaged mask is dropped; the layer opens without it
                } else if (VECTOR_NAME.matches(name)) {
                    val sp = specs ?: throw TopzFormatException("manifest.json must be the first entry")
                    if (sp.none { it.vector == name }) continue
                    vectors[name] = String(readLimited(z, MAX_VECTOR), Charsets.UTF_8)
                } else if (name == "palettes.txt") {
                    palettesText = try { String(readLimited(z, 4L * 1024 * 1024), Charsets.UTF_8) } catch (e: TopzFormatException) { null }   // damaged palettes never stop a project from opening
                } else if (VBRUSH_NAME.matches(name)) {
                    val sp = specs ?: throw TopzFormatException("manifest.json must be the first entry")
                    if (sp.none { it.vbrush == name }) continue
                    vbrushes[name] = String(readLimited(z, MAX_VECTOR), Charsets.UTF_8)
                }
            }
            val sp = specs ?: throw TopzFormatException("manifest.json not found")
            val doc = PaintDocument(w, h, false)
            doc.dpi = dpi; doc.paper = paper
            for (s in sp) {
                val bmp = decoded.remove(s.file) ?: throw TopzFormatException("Layer image missing: ${s.file}")
                val l = PaintLayer(w, h, s.name, bmp)
                l.visible = s.visible; l.locked = s.locked; l.alphaLock = s.alphaLock; l.clip = s.clip; l.opacity = s.opacity
                l.reference = s.reference && doc.layers.none { it.reference }   // only one reference layer
                l.blend = Blends.all.firstOrNull { it.first == s.blend }?.second ?: Blends.all[0].second
                if (s.mask.isNotEmpty()) l.mask = masks.remove(s.mask)
                l.fx = s.fx.mapNotNull { FxSpec.decode(it) }
                if (s.vector.isNotEmpty()) {
                    // a damaged vector entry is not fatal: the layer simply opens as a painted layer
                    try {
                        val vec = Doc.fromJson(JSONObject(vectors[s.vector] ?: throw TopzFormatException("vector data missing")))
                        VectorLayers.normalize(vec, w, h)
                        l.vec = vec
                    } catch (e: Exception) { l.vec = null }
                }
                // a damaged vector brush entry is not fatal: the layer opens as a painted layer
                if (s.vbrush.isNotEmpty()) l.vb = vbrushes[s.vbrush]?.let { VectorBrushIO.fromJson(it) }
                doc.layers.add(l)
            }
            doc.active = active.coerceIn(0, doc.layers.size - 1)
            palettesText?.let { t -> try { doc.palettes = com.topz.studio.color.PaletteStore.decode(t).take(200) } catch (e: Exception) { } }
            return doc
        } finally {
            for (b in decoded.values) b.recycle()
            for (b in masks.values) b.recycle()
        }
    }
}
