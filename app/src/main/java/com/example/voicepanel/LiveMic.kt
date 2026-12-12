package com.example.voicepanel

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder

/** Reads the microphone, applies the pitch shift, and plays the result. */
class LiveMic(private val onError: (String) -> Unit) {

    @Volatile
    var ratio: Double = Preset.DEEP.ratio

    @Volatile
    var isRunning = false
        private set

    private var thread: Thread? = null
    private val rate = 44100

    // The caller must check RECORD_AUDIO before calling start().
    @SuppressLint("MissingPermission")
    fun start() {
        if (isRunning) return
        isRunning = true

        thread = Thread {
            var recorder: AudioRecord? = null
            var track: AudioTrack? = null
            try {
                val inMin = AudioRecord.getMinBufferSize(
                    rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                val outMin = AudioTrack.getMinBufferSize(
                    rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                require(inMin > 0 && outMin > 0) { "Audio format not supported on this device" }

                val rec = AudioRecord(
                    MediaRecorder.AudioSource.MIC, rate,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, inMin * 2
                )
                recorder = rec
                require(rec.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }

                val tr = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(outMin * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                track = tr

                val inBuf = ShortArray(1024)
                val fin = FloatArray(inBuf.size)
                val fout = FloatArray(inBuf.size * 4 + 16)
                val sout = ShortArray(fout.size)
                val shifter = PitchShifter(ratio)

                rec.startRecording()
                tr.play()

                while (isRunning) {
                    val got = rec.read(inBuf, 0, inBuf.size)
                    if (got < 0) throw IllegalStateException("Mic read error $got")
                    if (got == 0) continue

                    for (i in 0 until got) fin[i] = inBuf[i].toFloat() / 32768f
                    shifter.ratio = ratio
                    val m = shifter.process(fin, got, fout)
                    for (i in 0 until m) sout[i] = floatToPcm(fout[i])
                    tr.write(sout, 0, m)
                }
            } catch (e: Exception) {
                onError("Live mic stopped: ${e.message}")
            } finally {
                recorder?.let {
                    runCatching { it.stop() }
                    it.release()
                }
                track?.let {
                    runCatching { it.stop() }
                    it.release()
                }
                isRunning = false
            }
        }.also { it.start() }
    }

    fun stop() {
        isRunning = false
        thread?.join(2000)
        thread = null
    }
}
