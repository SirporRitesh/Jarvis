package tv.aura.bard

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Timer
import kotlin.concurrent.schedule
import kotlin.math.abs

private const val RATE = 16_000

/** Records until the speaker goes quiet, [stop] says so, or [maxDurationMs] passes. */
class Recorder(private val audio: AudioManager?) {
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
        // Asks other apps to turn down while we listen. Android restores them when this is given back.
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .build()
        // Counting chunks cannot end a read that never returns, so the hard cap also has its own clock.
        val cap = Timer()
        try {
            audio?.requestAudioFocus(focus)
            mic.startRecording()
            cap.schedule(maxDurationMs) { runCatching { mic.stop() } }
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
            cap.cancel()
            mic.release()
            audio?.abandonAudioFocusRequest(focus)
        }
        // Levels only, never the audio: for tuning when recording stops.
        Log.i("jarvis", "recorded ${pcm.size() / (RATE * 2 / 1000)} ms, loudest ${end.loudest}, heard ${end.heard}")
        return if (end.heard && !cancelled) wav(pcm.toByteArray()) else null
    }

    private fun wav(pcm: ByteArray): ByteArray =
        ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(1); putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(pcm.size); put(pcm)
        }.array()
}
