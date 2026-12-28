package com.nxextras.lights

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader

/**
 * Makes a screenshot tiny on the graphics chip, so that only the tiny one has to come back. Fetching the whole picture
 * a few times a second costs more than the music does, and that's behind a game that needs every bit of the console.
 */
class Thumb(private val w: Int, private val h: Int) {
    private val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_CPU_READ_OFTEN)
    private val node = RenderNode("look").apply { setPosition(0, 0, w, h) }
    private val renderer = HardwareRenderer().apply { setSurface(reader.surface); setContentRoot(node); start() }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val all = Rect(0, 0, w, h)
    private val px = IntArray(w * h)

    /** The small picture, row by row, or null if this graphics chip doesn't do it. */
    fun of(big: Bitmap): IntArray? {
        node.beginRecording().drawBitmap(big, null, all, paint)
        node.endRecording()
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        val image = reader.acquireLatestImage() ?: return null
        image.use {
            val p = it.planes[0]; val b = p.buffer
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * p.rowStride + x * p.pixelStride
                px[y * w + x] = (b.get(i).toInt() and 255 shl 16) or (b.get(i + 1).toInt() and 255 shl 8) or (b.get(i + 2).toInt() and 255)
            }
        }
        return px
    }

    fun close() { renderer.destroy(); reader.close() }
}
