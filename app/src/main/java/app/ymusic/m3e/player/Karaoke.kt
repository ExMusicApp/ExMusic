package app.ymusic.m3e.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/** Режим караоке: приглушает голос прямо во время воспроизведения. */
object Karaoke {
    private var state by mutableStateOf(false)

    @Volatile var active = false
        private set

    var on: Boolean
        get() = state
        set(value) { state = value; active = value }
}

/**
 * Вырезает из стерео то, что звучит по центру (обычно это голос). Бас (ниже 150 Гц), самые верхи (выше 8 кГц)
 * и всё разведённое по сторонам остаётся. Моно и не 16-битный звук проходят без изменений.
 */
@UnstableApi
class KaraokeProcessor : BaseAudioProcessor() {
    /** Фильтр второго порядка (Баттерворт); два подряд дают кроссовер Линквица — Райли. */
    private class Biquad(high: Boolean, freq: Double, rate: Int) {
        private val b0: Double
        private val b1: Double
        private val b2: Double
        private val a1: Double
        private val a2: Double
        private var z1 = 0.0
        private var z2 = 0.0

        init {
            val w = 2 * Math.PI * minOf(freq, rate * 0.45) / rate
            val cos = Math.cos(w)
            val alpha = Math.sin(w) / Math.sqrt(2.0)
            val a0 = 1 + alpha
            val edge = if (high) (1 + cos) / 2 else (1 - cos) / 2
            b0 = edge / a0
            b1 = (if (high) -(1 + cos) else 1 - cos) / a0
            b2 = edge / a0
            a1 = -2 * cos / a0
            a2 = (1 - alpha) / a0
        }

        fun run(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }

        fun reset() { z1 = 0.0; z2 = 0.0 }
    }

    private var filters = emptyArray<Biquad>()
    private var mix = 0.0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount == 2) inputAudioFormat
        else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush() {
        val rate = inputAudioFormat.sampleRate
        if (rate > 0) filters = arrayOf(
            Biquad(false, 150.0, rate), Biquad(false, 150.0, rate),
            Biquad(true, 8000.0, rate), Biquad(true, 8000.0, rate),
        )
        filters.forEach { it.reset() }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val target = if (Karaoke.active) 1.0 else 0.0
        while (inputBuffer.remaining() >= 4) {
            val l = inputBuffer.short.toDouble()
            val r = inputBuffer.short.toDouble()
            val mid = (l + r) / 2
            val side = (l - r) / 2
            // Фильтры работают всегда, чтобы при включении не было щелчка.
            val keep = filters[1].run(filters[0].run(mid)) + filters[3].run(filters[2].run(mid))
            mix += (target - mix) * 0.0005
            val vl = l + (keep + side * 1.25 - l) * mix
            val vr = r + (keep - side * 1.25 - r) * mix
            out.putShort(vl.coerceIn(-32768.0, 32767.0).toInt().toShort())
            out.putShort(vr.coerceIn(-32768.0, 32767.0).toInt().toShort())
        }
        out.flip()
    }
}
