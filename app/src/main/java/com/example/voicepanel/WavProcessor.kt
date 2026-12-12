package com.example.voicepanel

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Applies a pitch shift to a 16-bit PCM WAV file and returns the new WAV bytes. */
object WavProcessor {

    fun process(bytes: ByteArray, ratio: Double): ByteArray {
        require(bytes.size >= 12 && ascii(bytes, 0, 4) == "RIFF" && ascii(bytes, 8, 4) == "WAVE") {
            "Please pick a WAV file (.wav)"
        }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        var format = 0
        var channels = 0
        var rate = 0
        var bits = 0
        var dataStart = -1
        var dataLen = 0

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = ascii(bytes, pos, 4)
            val len = bb.getInt(pos + 4)
            val body = pos + 8
            if (id == "fmt ") {
                format = bb.getShort(body).toInt()
                channels = bb.getShort(body + 2).toInt()
                rate = bb.getInt(body + 4)
                bits = bb.getShort(body + 14).toInt()
            } else if (id == "data") {
                dataStart = body
                dataLen = minOf(len, bytes.size - body)
                break
            }
            if (len < 0) break
            pos = body + len + (len and 1)
        }

        require(dataStart >= 0) { "No audio data found in this WAV file" }
        require(format == 1 || format == 0xFFFE) { "Only uncompressed PCM WAV is supported" }
        require(bits == 16) { "Only 16-bit WAV files are supported" }
        require(channels in 1..2) { "Only mono or stereo WAV files are supported" }

        val frames = dataLen / (2 * channels)
        val input = Array(channels) { FloatArray(frames) }
        for (f in 0 until frames) {
            for (c in 0 until channels) {
                input[c][f] = bb.getShort(dataStart + (f * channels + c) * 2).toFloat() / 32768f
            }
        }

        val cap = (frames / ratio).toInt() + 16
        val outs = Array(channels) { FloatArray(cap) }
        var outFrames = 0
        for (c in 0 until channels) {
            outFrames = PitchShifter(ratio).process(input[c], frames, outs[c])
        }

        val dataBytes = outFrames * channels * 2
        val out = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray(Charsets.US_ASCII))
        out.putInt(36 + dataBytes)
        out.put("WAVE".toByteArray(Charsets.US_ASCII))
        out.put("fmt ".toByteArray(Charsets.US_ASCII))
        out.putInt(16)
        out.putShort(1.toShort())
        out.putShort(channels.toShort())
        out.putInt(rate)
        out.putInt(rate * channels * 2)
        out.putShort((channels * 2).toShort())
        out.putShort(16.toShort())
        out.put("data".toByteArray(Charsets.US_ASCII))
        out.putInt(dataBytes)
        for (f in 0 until outFrames) {
            for (c in 0 until channels) out.putShort(floatToPcm(outs[c][f]))
        }
        return out.array()
    }

    private fun ascii(b: ByteArray, off: Int, len: Int) = String(b, off, len, Charsets.US_ASCII)
}
