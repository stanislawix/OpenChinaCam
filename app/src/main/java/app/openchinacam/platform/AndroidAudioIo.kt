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

private const val RATE = 8000
private const val FRAME = 320

class AndroidAudioIo(private val context: Context) : AudioIo {
    private var track: AudioTrack? = null
    private var pcmBuf = ShortArray(0)
    private var record: AudioRecord? = null
    private var reader: Thread? = null
    @Volatile private var running = false

    @Synchronized
    override fun play(ulaw: ByteArray) {
        val t = track ?: AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 4096))
            .build().also { it.play(); track = it }
        if (pcmBuf.size < ulaw.size) pcmBuf = ShortArray(ulaw.size)
        for (i in ulaw.indices) pcmBuf[i] = G711.ulawToPcm(ulaw[i].toInt() and 0xFF)
        t.write(pcmBuf, 0, ulaw.size)
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    override fun startMic(onFrame: (alaw: ByteArray, level: Float) -> Unit): Boolean {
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
                    if (r <= 0) return@Thread
                    n += r
                }
                if (n < FRAME) break
                var sum = 0.0
                for (s in pcm) sum += s.toDouble() * s
                onFrame(G711.alawFrame(pcm, 0), (sqrt(sum / FRAME) / 32768.0).toFloat())
            }
        }, "mic-reader").also { it.start() }
        return true
    }

    override fun stopMic() {
        val t: Thread?
        val rec: AudioRecord?
        synchronized(this) {
            running = false
            t = reader; rec = record
            reader = null; record = null
        }
        // stop() unblocks a pending read(); join bounded so Main is never stuck.
        try { rec?.stop() } catch (_: IllegalStateException) {}
        t?.join(500)
        rec?.release()
    }

    override fun release() {
        stopMic()
        synchronized(this) {
            track?.release()
            track = null
        }
    }
}
