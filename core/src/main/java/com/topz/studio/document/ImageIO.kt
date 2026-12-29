package com.topz.studio.document

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.IOException
import java.io.OutputStream
import kotlin.math.max

/** Raster image import / export helpers (PNG, JPEG, WebP). */
object ImageIO {
    enum class Format(val label: String, val ext: String, val mime: String) {
        PNG("PNG", "png", "image/png"),
        JPEG("JPEG", "jpg", "image/jpeg"),
        WEBP("WebP", "webp", "image/webp")
    }

    @Suppress("DEPRECATION")
    fun export(bmp: Bitmap, f: Format, out: OutputStream, jpegQuality: Int = 95) {
        val ok = when (f) {
            Format.PNG -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            Format.JPEG -> bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(40, 100), out)
            Format.WEBP ->
                if (Build.VERSION.SDK_INT >= 30) bmp.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
                else bmp.compress(Bitmap.CompressFormat.WEBP, 100, out)
        }
        if (!ok) throw IOException("Image encoding failed")
    }

    /** Decode an image, down-sampling by powers of two so its longest side stays under 2 x [maxSide]. */
    fun decode(bytes: ByteArray, maxSide: Int): Bitmap? {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, b)
        if (b.outWidth <= 0 || b.outHeight <= 0) return null
        var s = 1
        while (max(b.outWidth, b.outHeight) / s > maxSide * 2) s *= 2
        val o = BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    }
}
