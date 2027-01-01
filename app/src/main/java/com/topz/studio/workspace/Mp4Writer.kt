package com.topz.studio.workspace

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.topz.studio.timelapse.VideoMath
import java.io.FileDescriptor

/**
 * Writes frames as an H.264 MP4 with the phone's own encoder (MediaCodec + MediaMuxer; no library, no internet).
 * Pixels go in through byte buffers, so every frame gets an exact time stamp of index / fps.
 * The picture is placed on white paper when its size is not a multiple of 16.
 */
class Mp4Writer(fd: FileDescriptor, srcW: Int, srcH: Int, private val fps: Int) {
    val w = VideoMath.align16(srcW)
    val h = VideoMath.align16(srcH)
    private val codec: MediaCodec
    private val muxer = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var muxing = false
    private var index = 0L
    private val paper = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    private val paperCanvas = Canvas(paper)
    private val px = IntArray(w * h)
    private var last: VideoMath.Yuv? = null

    init {
        val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, VideoMath.bitRate(w, h, fps))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try { codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start() }
        catch (e: Exception) { codec.release(); muxer.release(); paper.recycle(); throw e }
    }

    /** Adds [bmp] and shows it for [repeat] frames. */
    fun addFrame(bmp: Bitmap, repeat: Int = 1) {
        paperCanvas.drawColor(Color.WHITE)
        paperCanvas.drawBitmap(bmp, ((w - bmp.width) / 2).toFloat(), ((h - bmp.height) / 2).toFloat(), null)
        paper.getPixels(px, 0, w, 0, 0, w, h)
        val yuv = VideoMath.toYuv420(px, w, h)
        last = yuv
        for (r in 0 until repeat) push(yuv, false)
    }

    private fun push(yuv: VideoMath.Yuv, end: Boolean) {
        while (true) {
            val i = codec.dequeueInputBuffer(10_000)
            if (i < 0) { drain(false); continue }
            if (end) { codec.queueInputBuffer(i, 0, 0, VideoMath.ptsUs(index, fps), MediaCodec.BUFFER_FLAG_END_OF_STREAM); return }
            val img = codec.getInputImage(i) ?: throw IllegalStateException("The encoder gave no input picture")
            copyPlane(img.planes[0].buffer, img.planes[0].rowStride, img.planes[0].pixelStride, yuv.y, w, h)
            copyPlane(img.planes[1].buffer, img.planes[1].rowStride, img.planes[1].pixelStride, yuv.u, w / 2, h / 2)
            copyPlane(img.planes[2].buffer, img.planes[2].rowStride, img.planes[2].pixelStride, yuv.v, w / 2, h / 2)
            codec.queueInputBuffer(i, 0, w * h * 3 / 2, VideoMath.ptsUs(index, fps), 0)
            index++
            drain(false)
            return
        }
    }

    private fun copyPlane(dst: java.nio.ByteBuffer, rowStride: Int, pixelStride: Int, src: ByteArray, pw: Int, ph: Int) {
        if (pixelStride == 1 && rowStride == pw) { dst.position(0); dst.put(src, 0, pw * ph); return }
        for (j in 0 until ph) for (i in 0 until pw) dst.put(j * rowStride + i * pixelStride, src[j * pw + i])
    }

    private fun drain(end: Boolean) {
        while (true) {
            val o = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            when {
                o == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return
                o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = muxer.addTrack(codec.outputFormat); muxer.start(); muxing = true }
                o >= 0 -> {
                    val buf = codec.getOutputBuffer(o)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                    if (info.size > 0 && muxing && buf != null) { buf.position(info.offset); buf.limit(info.offset + info.size); muxer.writeSampleData(track, buf, info) }
                    codec.releaseOutputBuffer(o, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }
        }
    }

    /** Closes the file. Call once, also when something failed half way ([ok] = false only frees everything). */
    fun finish(ok: Boolean = true) {
        try {
            if (ok && last != null) { push(last!!, true); drain(true) }
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
            try { if (muxing) muxer.stop() } catch (_: Exception) {}
            muxer.release()
            paper.recycle()
        }
    }
}
