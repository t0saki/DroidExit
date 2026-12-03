package io.github.t0saki.droidexit.keepalive

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Optional enhanced keep-alive mechanism that plays an in-memory zero-amplitude PCM stream.
 * Intentionally does NOT request AudioFocus so other media/music apps are never interrupted.
 */
class SilentAudioKeepAlive {

    private val running = AtomicBoolean(false)

    @Volatile
    private var workerThread: Thread? = null

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        if (enabled) {
            start()
        } else {
            stop()
        }
    }

    @Synchronized
    fun start() {
        if (running.get() && workerThread?.isAlive == true) {
            return
        }
        running.set(true)
        val thread = Thread(
            { runAudioLoop() },
            "DroidExit-SilentAudio"
        ).apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
        workerThread = thread
    }

    @Synchronized
    fun stop() {
        running.set(false)
        workerThread?.interrupt()
        workerThread = null
    }

    private fun runAudioLoop() {
        var audioTrack: AudioTrack? = null
        try {
            val minBufferBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSizeBytes = if (minBufferBytes > 0) {
                minBufferBytes.coerceAtLeast(SILENCE_CHUNK_BYTES)
            } else {
                SILENCE_CHUNK_BYTES * 2
            }

            // Do NOT call AudioManager.requestAudioFocus — keep media session / other apps untouched.
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE_HZ)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSizeBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack = track
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                return
            }

            track.setVolume(0f)
            track.play()

            val silenceBuffer = ByteArray(SILENCE_CHUNK_BYTES)
            while (running.get() && !Thread.currentThread().isInterrupted) {
                val written = track.write(silenceBuffer, 0, silenceBuffer.size)
                if (written < 0) {
                    Thread.sleep(500L)
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (_: Throwable) {
        } finally {
            if (audioTrack != null) {
                try {
                    if (audioTrack.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        audioTrack.pause()
                        audioTrack.flush()
                        audioTrack.stop()
                    }
                } catch (_: Throwable) {
                }
                try {
                    audioTrack.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    companion object {
        private const val SAMPLE_RATE_HZ = 8000
        // 0.5 second of 16-bit mono silence (8000 samples * 2 bytes)
        private const val SILENCE_CHUNK_BYTES = 16000
    }
}
