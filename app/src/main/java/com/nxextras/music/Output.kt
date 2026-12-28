package com.nxextras.music

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/** Puts [stage] into the player's way out. The sound arrives and leaves as 16 bit. */
@OptIn(UnstableApi::class)
class StageProcessor(private val stage: Stage) : BaseAudioProcessor() {
    /** How loud the song is whose sound comes after the next flush. */
    @Volatile var next = Levelling.Gains(null, null)

    override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (f.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(f)
        return f
    }

    override fun onFlush(about: AudioProcessor.StreamMetadata) {
        if (inputAudioFormat.sampleRate > 0) stage.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        stage.song(next)
    }

    override fun queueInput(from: ByteBuffer) {
        val n = from.remaining()
        if (n == 0) return
        val to = replaceOutputBuffer(n)
        stage.process(from.asShortBuffer(), to.asShortBuffer())
        from.position(from.limit()); to.position(0); to.limit(n)
    }
}

/** Hands each song's loudness on, and tells a jump from one song running into the next. */
@OptIn(UnstableApi::class)
class StageSink(out: AudioSink, private val stage: Stage, private val processor: StageProcessor) : ForwardingAudioSink(out) {
    override fun configure(c: AudioSink.AudioSinkConfig) {
        processor.next = Levelling.read(Tags.of(c.format.metadata))
        super.configure(c)
    }

    override fun flush() { stage.jump(); super.flush() }
}
