package com.asterion.sound

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.sqrt

/** Real local PCM WAV inspection for reference preparation and audition verification. */
data class WaveEvidence(
    val sampleRate: Long, val channels: Int, val frames: Long, val bitsPerSample: Int,
    val peak: Double, val rms: Double,
) {
    val durationMillis: Double get() = frames.toDouble() * 1000 / sampleRate
}
object WaveReference {
    fun inspect(file: File): WaveEvidence = RandomAccessFile(file, "r").use { input ->
        fun four(): String = ByteArray(4).also { input.readFully(it) }.toString(Charsets.US_ASCII)
        fun u16(): Int = input.readUnsignedByte() or (input.readUnsignedByte() shl 8)
        fun u32(): Long = (0..3).fold(0L) { v, i -> v or (input.readUnsignedByte().toLong() shl (8*i)) }
        require(input.length() >= 12 && four() == "RIFF") { "Not a RIFF WAV" }
        val end = 8 + u32()
        require(end in 12..input.length() && four() == "WAVE") { "Invalid WAV extent" }
        var channels = 0; var rate = 0L; var bits = 0; var format = 0; var alignment = 0
        var dataOffset = -1L; var dataSize = 0L
        while (input.filePointer + 8 <= end) {
            val type = four()
            val count = u32()
            val start = input.filePointer
            val next = start + count + (count and 1L)
            require(next <= end) { "Truncated WAV chunk" }
            if (type == "fmt ") {
                require(format == 0 && count >= 16) { "Invalid PCM format chunk" }
                format = u16(); channels = u16(); rate = u32(); val byteRate = u32(); alignment = u16(); bits = u16()
                require(format == 1 && bits in setOf(8,16,24,32) && channels > 0 && rate > 0) {
                    "Integer PCM WAV required; use the proper decoder for other encodings"
                }
                require(alignment == channels * (bits / 8) && byteRate == rate * alignment) { "Inconsistent PCM layout" }
            } else if (type == "data") {
                require(dataOffset == -1L) { "Multiple data chunks need a dedicated decoder" }
                dataOffset = start; dataSize = count
            }
            input.seek(next)
        }
        require(format == 1 && dataOffset >= 0 && dataSize > 0 && dataSize % alignment == 0L) { "Incomplete PCM frames" }
        input.seek(dataOffset)
        val samples = dataSize / (bits / 8)
        var peak = 0.0; var sum = 0.0
        val buffer = ByteArray(64 * 1024 / (bits / 8) * (bits / 8))
        var remaining = dataSize
        while (remaining > 0) {
            val n = minOf(remaining, buffer.size.toLong()).toInt()
            input.readFully(buffer, 0, n)
            var offset = 0
            while (offset < n) {
                val width = bits / 8
                var raw = 0L
                repeat(width) { i -> raw = raw or ((buffer[offset+i].toInt() and 255).toLong() shl (8*i)) }
                val half = 1L shl (bits-1)
                val signed = if (bits == 8) raw - half else if (raw >= half) raw - (half * 2) else raw
                val sample = signed.toDouble() / half
                peak = maxOf(peak, abs(sample)); sum += sample * sample
                offset += width
            }
            remaining -= n
        }
        WaveEvidence(rate, channels, dataSize / alignment, bits, peak, sqrt(sum / samples))
    }
}
