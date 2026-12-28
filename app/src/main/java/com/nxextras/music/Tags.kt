package com.nxextras.music

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import java.io.RandomAccessFile

/**
 * What a music file says about itself, by name, for what Android's own library leaves out: its lyrics and how loud it is.
 * Names are in capitals. Of two fields with the same name the first counts.
 */
@OptIn(UnstableApi::class)
object Tags {
    private const val LYRICS = "USLT"
    private val LYRICS_TOO = listOf(LYRICS, "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")
    /** How much of a file is looked at for its tags. A picture inside may well take a few MB. */
    private const val MOST = 48L * 1024 * 1024

    fun of(m: Metadata?): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        fun put(k: String?, v: String?) { if (!k.isNullOrBlank() && !v.isNullOrBlank()) out.putIfAbsent(k.trim().uppercase(), v) }
        for (i in 0 until (m?.length() ?: 0)) when (val e = m!!.get(i)) {
            is VorbisComment -> put(e.key, e.value)
            is TextInformationFrame -> put(if (e.id == "TXXX") e.description else e.id, e.values.firstOrNull())
            is InternalFrame -> put(e.description, e.text)
            is BinaryFrame -> if (e.id == LYRICS) put(LYRICS, words(e.data))
        }
        return out
    }

    fun lyrics(t: Map<String, String>): String? = LYRICS_TOO.firstNotNullOfOrNull { t[it] }

    /** ID3's lyrics: the alphabet, three letters for the language, a description, an end mark and then the words. */
    private fun words(b: ByteArray): String? {
        if (b.isEmpty()) return null
        val set = when (b[0].toInt()) { 0 -> Charsets.ISO_8859_1; 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> return null }
        val wide = b[0].toInt() in 1..2; var i = 4
        if (wide) { while (i + 1 < b.size && (b[i].toInt() != 0 || b[i + 1].toInt() != 0)) i += 2; i += 2 }
        else { while (i < b.size && b[i].toInt() != 0) i++; i++ }
        return if (i < b.size) String(b, i, b.size - i, set).trimEnd('\u0000') else null
    }

    /** The tags of the file at [path], read without playing it. Nothing when it can't be read. */
    fun read(path: String): Map<String, String> = try {
        RandomAccessFile(path, "r").use { f -> of(metadata(f)) }
    } catch (e: Exception) { emptyMap() }

    private fun metadata(f: RandomAccessFile): Metadata? {
        val from = DataReader { b, o, n -> f.read(b, o, n) }
        fun at(p: Long): DefaultExtractorInput { f.seek(p); return DefaultExtractorInput(from, p, f.length()) }
        val all = DefaultExtractorsFactory().createExtractors()
        val x = all.firstOrNull { e -> val i = at(0); try { e.sniff(i) } catch (_: java.io.EOFException) { false } } ?: return null
        val out = Catch()
        try {
            x.init(out)
            var input = at(0); val to = PositionHolder()
            while (out.found == null && input.position < MOST) when (x.read(input, to)) {
                Extractor.RESULT_END_OF_INPUT -> break
                Extractor.RESULT_SEEK -> input = at(to.position)
            }
            return out.found?.metadata
        } finally { x.release() }
    }

    /** Takes the first sound track's description and throws the sound itself away. */
    private class Catch : ExtractorOutput {
        var found: Format? = null
        private val waste = ByteArray(16384)
        override fun track(id: Int, type: Int) = object : TrackOutput {
            override fun format(f: Format) { if (type == C.TRACK_TYPE_AUDIO && found == null) found = f }
            override fun sampleData(input: DataReader, length: Int, allowEnd: Boolean, part: Int): Int {
                val n = input.read(waste, 0, minOf(length, waste.size))
                if (n == C.RESULT_END_OF_INPUT && !allowEnd) throw java.io.EOFException()
                return n
            }
            override fun sampleData(data: ParsableByteArray, length: Int, part: Int) = data.skipBytes(length)
            override fun sampleMetadata(time: Long, flags: Int, size: Int, offset: Int, crypto: TrackOutput.CryptoData?) {}
        }
        override fun endTracks() {}
        override fun seekMap(map: SeekMap) {}
    }
}
