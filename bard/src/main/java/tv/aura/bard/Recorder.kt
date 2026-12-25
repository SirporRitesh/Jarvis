package tv.aura.bard

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

private const val RATE = 16_000

/** Records until the speaker goes quiet or [stop] says so. */
class Recorder {
    @Volatile var stop = false
    @Volatile var cancelled = false

    /** A WAV file of what was said, or null if nothing was heard. */
    @SuppressLint("MissingPermission") // the activity asks before calling
    fun record(): ByteArray? {
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, RATE * 2)
        if (mic.state != AudioRecord.STATE_INITIALIZED) {
            mic.release()
            throw Trouble("The microphone is not available.")
        }
        val pcm = ByteArrayOutputStream()
        val chunk = ByteArray(RATE / 5) // 100 ms
        val end = SpeechEnd()
        try {
            mic.startRecording()
            while (!stop && !cancelled) {
                val n = mic.read(chunk, 0, chunk.size)
                if (n <= 0) break
                pcm.write(chunk, 0, n)
                val samples = ByteBuffer.wrap(chunk, 0, n).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                var peak = 0
                while (samples.hasRemaining()) peak = maxOf(peak, abs(samples.get().toInt()))
                if (end.feed(peak)) break
            }
        } finally {
            mic.release()
        }
        return if (end.heard && !cancelled) wav(pcm.toByteArray()) else null
    }

    private fun wav(pcm: ByteArray): ByteArray =
        ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(1); putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(pcm.size); put(pcm)
        }.array()
}
