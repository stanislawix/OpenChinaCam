package app.openchinacam.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import app.openchinacam.media.G711
import app.openchinacam.ui.live.AudioIo
import kotlin.math.sqrt
import kotlin.math.tanh

private const val RATE = 8000
private const val FRAME = 320
/** The camera speaker is quiet: amplify by [gain], saturating softly (tanh) instead of clipping. */
internal fun boostVoice(pcm: ShortArray, gain: Int) {
    if (gain <= 1) return
    for (i in pcm.indices) pcm[i] = (32767 * tanh(gain * pcm[i] / 32768.0)).toInt().toShort()
}

/** Single-use: after [release] every call is a no-op (startMic returns false). */
class AndroidAudioIo(private val context: Context) : AudioIo {
    private var track: AudioTrack? = null
    private var record: AudioRecord? = null
    private var reader: Thread? = null
    @Volatile private var running = false
    private var released = false

    override fun play(ulaw: ByteArray) {
        var first = false
        val t = synchronized(this) {
            if (released) return
            track ?: AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 4096))
                .build().also { track = it; first = true }
        }
        val pcm = ShortArray(ulaw.size) { G711.ulawToPcm(ulaw[it].toInt() and 0xFF) }
        // Outside the lock and non-blocking: a full buffer drops audio instead of stalling the event collector (and the picture).
        try {
            t.write(pcm, 0, pcm.size, AudioTrack.WRITE_NON_BLOCKING)
            if (first) t.play()
        } catch (_: IllegalStateException) {} // released concurrently
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    override fun startMic(gain: Int, onFrame: (alaw: ByteArray, level: Float) -> Unit): Boolean {
        if (released) return false
        if (running) return true
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val bufBytes = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), FRAME * 2 * 4)
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufBytes)
        } catch (_: Exception) { return false }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        try { rec.startRecording() } catch (_: IllegalStateException) { rec.release(); return false }
        record = rec
        running = true
        reader = Thread({
            val pcm = ShortArray(FRAME)
            while (running) {
                var n = 0
                while (n < FRAME && running) {
                    val r = rec.read(pcm, n, FRAME - n)
                    if (r <= 0) { if (running && closeMic(rec) != null) rec.release(); return@Thread }
                    n += r
                }
                if (!running) return@Thread
                boostVoice(pcm, gain)
                var sum = 0.0
                for (s in pcm) sum += s.toDouble() * s
                try {
                    onFrame(G711.alawFrame(pcm, 0), (sqrt(sum / FRAME) / 32768.0).toFloat())
                } catch (_: Exception) { if (closeMic(rec) != null) rec.release(); return@Thread }
            }
        }, "mic-reader").also { it.start() }
        return true
    }

    /** Clears mic state under the lock and frees [rec], only if it is still the current record. Returns the reader thread. */
    private fun closeMic(rec: AudioRecord): Thread? {
        val t: Thread?
        synchronized(this) {
            if (record !== rec) return null
            running = false
            t = reader
            reader = null; record = null
        }
        // stop() unblocks a pending read(); callers join the thread (bounded) before release.
        try { rec.stop() } catch (_: IllegalStateException) {}
        return t
    }

    override fun stopMic() {
        val rec = synchronized(this) { record } ?: return
        val t = closeMic(rec)
        if (t !== Thread.currentThread()) t?.join(500)
        rec.release()
    }

    override fun release() {
        synchronized(this) { released = true }
        stopMic()
        synchronized(this) {
            track?.release()
            track = null
        }
    }
}
