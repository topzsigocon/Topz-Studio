package com.topz.studio.workspace

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.topz.studio.timelapse.GifWriter
import com.topz.studio.timelapse.TimelapseMath
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Time-lapse recording: small JPEG pictures of the canvas are saved in the app's private storage as you draw
 * (one folder per session, at most [MAX] frames: when full, every second frame is dropped and recording slows down),
 * and can be exported as an animated GIF. Everything stays on the device.
 */
class Timelapse(private val root: File) {
    var enabled = true
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var dir: File? = null
    @Volatile var frames = 0; private set
    private var skip = 1
    private var seen = 0

    private fun sessions(): List<File> = root.listFiles { f -> f.isDirectory }?.sortedBy { it.name } ?: emptyList()
    private fun files(d: File): List<File> = d.listFiles { f -> f.name.endsWith(".jpg") }?.sortedBy { it.name } ?: emptyList()

    /** Continue the newest session (used when the app starts and restores the last drawing); starts one if there is none. */
    fun resume() {
        val last = sessions().lastOrNull()
        if (last == null) { startSession(); return }
        dir = last; frames = files(last).size; skip = if (frames >= MAX / 2) 2 else 1; seen = 0
    }

    /** A new picture was started or opened: begin a new recording and keep only the newest few. */
    fun startSession() {
        root.mkdirs()
        val d = File(root, SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date()))
        d.mkdirs()
        dir = d; frames = 0; skip = 1; seen = 0
        sessions().dropLast(KEEP_SESSIONS).forEach { s -> s.deleteRecursively() }
    }

    fun clearCurrent() {
        val d = dir ?: return
        io.submit { files(d).forEach { it.delete() } }.get()
        frames = 0; skip = 1; seen = 0
    }

    fun deleteAll() { dir = null; frames = 0; io.submit { root.deleteRecursively() }.get(); startSession() }

    /** Offer a small picture of the canvas; it is kept when this is a frame the current speed asks for. The bitmap is recycled here. */
    fun add(small: Bitmap) {
        if (dir == null) resume()
        val d = dir ?: run { small.recycle(); return }
        if (seen++ % skip != 0) { small.recycle(); return }
        val n = ++frames
        io.execute {
            try { File(d, "%05d.jpg".format(n)).outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 72, it) } }
            catch (_: Exception) { }
            finally { small.recycle() }
        }
        if (n >= MAX) { io.submit { }.get(); thin(d) }      // rare: a few hundred file renames, done right here so the numbering stays consistent
    }

    private fun thin(d: File) {
        val all = files(d)
        val keep = TimelapseMath.thin(all.size).toSet()
        all.forEachIndexed { i, f -> if (i !in keep) f.delete() }
        val tmp = files(d).mapIndexed { i, f -> File(d, "t%05d.tmp".format(i + 1)).also { t -> f.renameTo(t) } }
        tmp.forEachIndexed { i, t -> t.renameTo(File(d, "%05d.jpg".format(i + 1))) }
        frames = tmp.size; skip *= 2; seen = 0
    }

    /** Waits for pending saves, then writes the GIF. Returns the number of frames written. */
    fun exportGif(out: OutputStream, seconds: Int, fps: Int = 12, maxSide: Int = 480): Int {
        val d = dir ?: return 0
        io.submit { }.get()                                 // everything queued so far is on disk
        val all = files(d)
        if (all.isEmpty()) return 0
        val pick = TimelapseMath.sample(all.size, TimelapseMath.framesFor(seconds, fps))
        val first = BitmapFactory.decodeFile(all[pick[0]].path) ?: return 0
        val (w, h) = TimelapseMath.fit(first.width, first.height, maxSide)
        val gif = GifWriter(w, h, out, 100 / fps)
        var written = 0
        val px = IntArray(w * h)
        for ((n, i) in pick.withIndex()) {
            val b = if (n == 0) first else BitmapFactory.decodeFile(all[i].path) ?: continue
            val scaled = if (b.width == w && b.height == h) b else Bitmap.createScaledBitmap(b, w, h, true)
            scaled.getPixels(px, 0, w, 0, 0, w, h)
            gif.addFrame(px, if (n == pick.lastIndex) 150 else 100 / fps)   // the finished picture stays for 1.5 s
            written++
            if (scaled !== b) scaled.recycle()
            b.recycle()
        }
        gif.finish()
        return written
    }

    /** Waits for pending saves, then writes an MP4 of about [seconds] seconds. Returns the number of frames written (0 = nothing to export). */
    fun exportMp4(fd: java.io.FileDescriptor, seconds: Int, fps: Int = 24, maxSide: Int = 480): Int {
        val d = dir ?: return 0
        io.submit { }.get()
        val all = files(d)
        if (all.size < 2) return 0
        val pick = TimelapseMath.sample(all.size, TimelapseMath.framesFor(seconds, fps))
        val first = BitmapFactory.decodeFile(all[pick[0]].path) ?: return 0
        val (w, h) = TimelapseMath.fit(first.width, first.height, maxSide)
        val mp4 = Mp4Writer(fd, w, h, fps)
        var written = 0; var ok = false
        val rep = com.topz.studio.timelapse.VideoMath.repeatPerFrame(TimelapseMath.framesFor(seconds, fps), pick.size)
        try {
            for ((n, i) in pick.withIndex()) {
                val b = if (n == 0) first else BitmapFactory.decodeFile(all[i].path) ?: continue
                val scaled = if (b.width == w && b.height == h) b else Bitmap.createScaledBitmap(b, w, h, true)
                mp4.addFrame(scaled, if (n == pick.lastIndex) com.topz.studio.timelapse.VideoMath.holdFrames(1500, fps) else rep)   // the finished picture stays for 1.5 s
                written++
                if (scaled !== b) scaled.recycle()
                b.recycle()
            }
            ok = true
        } finally { mp4.finish(ok) }
        return written
    }

    companion object { const val MAX = 900; const val KEEP_SESSIONS = 3 }
}
