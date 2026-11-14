package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Images used by custom brushes: tips (the shape of one dab) and grain textures. They are stored as white
 * ARGB PNGs where the alpha channel carries the shape / texture, are referenced from a [Brush] by id (a hash of
 * their bytes) and travel inside `.topzbrush` files.
 */
object TipStore {
    enum class Mode { DARK, LIGHT, ALPHA }

    const val MAX_TIP = 256
    const val MAX_GRAIN = 512
    private const val MAX_BYTES = 3_000_000

    var dir: File? = null
    private val cache = HashMap<String, Bitmap>()

    fun validId(id: String?): Boolean = id != null && id.length in 8..40 && id.all { it in '0'..'9' || it in 'a'..'f' }

    /**
     * Turn any picture into an alpha map of at most [max] px. DARK: dark pixels become the shape (a black drawing on
     * white paper), LIGHT: bright pixels become the shape, ALPHA: use the picture's own transparency.
     * [crop] trims the transparent / empty border so the tip fills its dab.
     */
    fun convert(src: Bitmap, mode: Mode, invert: Boolean, max: Int, crop: Boolean): Bitmap {
        val sc = minOf(1f, max / maxOf(src.width, src.height).toFloat())
        val w = max(1, (src.width * sc).roundToInt()); val h = max(1, (src.height * sc).roundToInt())
        val s = if (sc < 1f) Bitmap.createScaledBitmap(src, w, h, true) else src
        val px = IntArray(w * h)
        s.getPixels(px, 0, w, 0, 0, w, h)
        if (s !== src) s.recycle()
        val a = FloatArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            val al = Color.alpha(c) / 255f
            val lum = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
            var v = when (mode) {
                Mode.DARK -> (1f - lum) * al
                Mode.LIGHT -> lum * al
                Mode.ALPHA -> al
            }
            if (invert) v = 1f - v
            a[i] = v.coerceIn(0f, 1f)
        }
        var x0 = 0; var y0 = 0; var x1 = w; var y1 = h
        if (crop) {
            x0 = w; y0 = h; x1 = 0; y1 = 0
            for (y in 0 until h) for (x in 0 until w) if (a[y * w + x] > 0.03f) {
                if (x < x0) x0 = x; if (x + 1 > x1) x1 = x + 1
                if (y < y0) y0 = y; if (y + 1 > y1) y1 = y + 1
            }
            if (x1 <= x0 || y1 <= y0) { x0 = 0; y0 = 0; x1 = w; y1 = h }
        }
        val cw = x1 - x0; val ch = y1 - y0
        val side = maxOf(cw, ch)             // tips are square so they keep their proportions
        val out = IntArray(side * side)
        val ox = (side - cw) / 2; val oy = (side - ch) / 2
        for (y in 0 until ch) for (x in 0 until cw) {
            val v = (a[(y + y0) * w + (x + x0)] * 255f).roundToInt().coerceIn(0, 255)
            out[(y + oy) * side + (x + ox)] = (v shl 24) or 0x00FFFFFF
        }
        return Bitmap.createBitmap(out, side, side, Bitmap.Config.ARGB_8888)
    }

    /** Grain textures keep their size and are not cropped; they are converted by [convert] with crop = false. */
    fun convertGrain(src: Bitmap, mode: Mode, invert: Boolean): Bitmap {
        // for grain a non-square picture is allowed: convert keeps it square, so stretch to a square first
        val side = minOf(MAX_GRAIN, maxOf(src.width, src.height))
        val sq = Bitmap.createScaledBitmap(src, side, side, true)
        val r = convert(sq, mode, invert, MAX_GRAIN, false)
        if (sq !== src) sq.recycle()
        return r
    }

    private fun pngBytes(b: Bitmap): ByteArray {
        val o = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.PNG, 100, o)
        return o.toByteArray()
    }

    private fun idOf(bytes: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-1").digest(bytes)
        return d.joinToString("") { "%02x".format(it) }.take(20)
    }

    /** Save a converted image and return its id. */
    @Synchronized
    fun put(b: Bitmap): String {
        val bytes = pngBytes(b)
        val id = idOf(bytes)
        cache[id] = b
        try {
            val d = dir
            if (d != null) { d.mkdirs(); val f = File(d, "$id.png"); if (!f.exists()) f.writeBytes(bytes) }
        } catch (e: java.io.IOException) { /* kept in memory for this session */ }
        return id
    }

    @Synchronized
    fun get(id: String?): Bitmap? {
        if (!validId(id)) return null
        cache[id!!]?.let { return it }
        val f = dir?.let { File(it, "$id.png") } ?: return null
        if (!f.exists()) return null
        val b = try { BitmapFactory.decodeFile(f.path) } catch (e: Exception) { null } ?: return null
        val ab = if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false).also { b.recycle() }
        cache[id] = ab
        return ab
    }

    /** PNG bytes of a stored image (for embedding in brush files), or null when it is missing. */
    @Synchronized
    fun bytes(id: String?): ByteArray? {
        if (!validId(id)) return null
        val f = dir?.let { File(it, "$id.png") }
        if (f != null && f.exists()) return f.readBytes()
        return get(id)?.let { pngBytes(it) }
    }

    /** Store an image that came out of a brush file. Returns false when it is not a usable image. */
    @Synchronized
    fun putEmbedded(id: String, bytes: ByteArray): Boolean {
        if (!validId(id) || bytes.size > MAX_BYTES) return false
        if (get(id) != null) return true
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth !in 1..MAX_GRAIN || o.outHeight !in 1..MAX_GRAIN) return false
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
        val ab = if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false).also { b.recycle() }
        cache[id] = ab
        try {
            val d = dir
            if (d != null) { d.mkdirs(); File(d, "$id.png").writeBytes(bytes) }
        } catch (e: java.io.IOException) { }
        return true
    }
}
