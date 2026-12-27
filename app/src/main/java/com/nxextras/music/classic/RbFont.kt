package com.nxextras.music.classic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.SparseArray
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A Rockbox .fnt ("RB12") bitmap font, drawn exactly as Rockbox draws it: Trimpod's 18/20/24px ChicagoFLF rasters
 * (with the PixelMplus Japanese glyphs), 4-bit anti-aliased, row-major, low nibble first, 0 = full ink.
 */
class RbFont(bytes: ByteArray) {
    val maxWidth: Int; val height: Int; val ascent: Int
    private val depth: Int; private val first: Int; private val defChar: Int; private val size: Int
    private val bits: ByteBuffer; private val offsets: IntArray?; private val widths: ByteArray?
    private val cache = SparseArray<Bitmap?>()

    init {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(String(bytes, 0, 4) == "RB12") { "not a Rockbox font" }
        b.position(4)
        maxWidth = b.short.toInt() and 0xFFFF; height = b.short.toInt() and 0xFFFF
        ascent = b.short.toInt() and 0xFFFF; depth = b.short.toInt() and 0xFFFF
        first = b.int; defChar = b.int; size = b.int
        val nbits = b.int; val noffset = b.int; val nwidth = b.int
        val bitsStart = 36
        bits = ByteBuffer.wrap(bytes, bitsStart, nbits).slice()
        var p = bitsStart + nbits
        val wide = nbits >= 0xFFDB
        offsets = if (noffset > 0) {
            val align = if (wide) 4 else 2
            p = (p + align - 1) / align * align
            IntArray(noffset) { i -> if (wide) b.getInt(p + 4 * i) else (b.getShort(p + 2 * i).toInt() and 0xFFFF) }
                .also { p += noffset * align }
        } else null
        widths = if (nwidth > 0) ByteArray(nwidth).also { System.arraycopy(bytes, p, it, 0, nwidth) } else null
    }

    private fun index(cp: Int): Int {
        val i = cp - first
        return if (i in 0 until size) i else defChar - first
    }

    fun width(cp: Int): Int = widths?.get(index(cp))?.toInt()?.and(0xFF) ?: maxWidth

    fun width(s: String): Int { var w = 0; var i = 0; while (i < s.length) { val cp = s.codePointAt(i); w += width(cp); i += Character.charCount(cp) }; return w }

    private fun glyph(cp: Int): Bitmap? {
        val idx = index(cp)
        val cached = cache.get(idx)
        if (cached != null || cache.indexOfKey(idx) >= 0) return cached
        val w = width(cp); val h = height
        if (w == 0) { cache.put(idx, null); return null }
        val bytesPer = if (depth == 1) (w * h + 1) / 2 else ((h + 7) / 8) * w
        val off = offsets?.get(idx) ?: (idx * bytesPer)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val px = ByteArray(w * h)
        if (depth == 1) {
            for (k in 0 until w * h) {
                val byte = bits.get(off + k / 2).toInt() and 0xFF
                val v = if (k % 2 == 0) byte and 0x0F else byte shr 4
                px[k] = ((15 - v) * 17).toByte()
            }
        } else {
            // 1-bit Rockbox glyphs: column-major strips of 8 rows, LSB at the top
            for (x in 0 until w) for (y in 0 until h) {
                val byte = bits.get(off + (y / 8) * w + x).toInt()
                if ((byte shr (y % 8)) and 1 == 1) px[y * w + x] = 0xFF.toByte()
            }
        }
        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(px))
        cache.put(idx, bmp)
        return bmp
    }

    /** Draws [s] with its top-left at (x, y) in [paint]'s colour; returns the advance. */
    fun draw(c: Canvas, s: String, x: Float, y: Float, paint: Paint): Float {
        var cx = x; var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            glyph(cp)?.let { c.drawBitmap(it, cx, y, paint) }
            cx += width(cp); i += Character.charCount(cp)
        }
        return cx - x
    }
}
