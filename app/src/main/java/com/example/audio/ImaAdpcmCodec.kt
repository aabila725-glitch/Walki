package com.example.audio

import kotlin.math.sqrt

/**
 * Pure Kotlin 4-bit IMA ADPCM audio codec for fast, low-bandwidth 16kHz voice streaming.
 * Compresses 16-bit PCM (32 KB/s) down to 4-bit ADPCM (8 KB/s) with a 4-byte state header.
 */
object ImaAdpcmCodec {

    private val INDEX_TABLE = intArrayOf(
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8
    )

    private val STEP_TABLE = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
        19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
        130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
        876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
        5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    )

    fun encode(pcmSamples: ShortArray, sampleCount: Int = pcmSamples.size): ByteArray {
        if (sampleCount <= 0) return ByteArray(0)
        val encodedSampleCount = sampleCount - 1
        val outBytes = ByteArray(4 + (encodedSampleCount + 1) / 2)

        var predictor = pcmSamples[0].toInt()
        var stepIndex = 0

        // 4-byte block header: [predictor_lo, predictor_hi, stepIndex, reserved(oddCountFlag)]
        outBytes[0] = (predictor and 0xFF).toByte()
        outBytes[1] = ((predictor shr 8) and 0xFF).toByte()
        outBytes[2] = stepIndex.toByte()
        outBytes[3] = (if (encodedSampleCount % 2 != 0) 1 else 0).toByte()

        var bytePos = 4
        var highNibble = false
        var currentByte = 0

        for (i in 1 until sampleCount) {
            val sample = pcmSamples[i].toInt()
            var diff = sample - predictor
            var nibble = 0
            if (diff < 0) {
                nibble = 8
                diff = -diff
            }

            var step = STEP_TABLE[stepIndex]
            var delta = step shr 3

            if (diff >= step) {
                nibble = nibble or 4
                diff -= step
                delta += step
            }
            step = step shr 1
            if (diff >= step) {
                nibble = nibble or 2
                diff -= step
                delta += step
            }
            step = step shr 1
            if (diff >= step) {
                nibble = nibble or 1
                delta += step
            }

            predictor = if ((nibble and 8) != 0) predictor - delta else predictor + delta
            predictor = predictor.coerceIn(-32768, 32767)

            stepIndex = (stepIndex + INDEX_TABLE[nibble]).coerceIn(0, STEP_TABLE.lastIndex)

            if (!highNibble) {
                currentByte = nibble and 0x0F
                highNibble = true
            } else {
                currentByte = currentByte or ((nibble and 0x0F) shl 4)
                outBytes[bytePos++] = currentByte.toByte()
                highNibble = false
            }
        }

        if (highNibble && bytePos < outBytes.size) {
            outBytes[bytePos] = currentByte.toByte()
        }

        return outBytes
    }

    fun decode(adpcmBytes: ByteArray): ShortArray {
        if (adpcmBytes.size < 4) return ShortArray(0)

        val lo = adpcmBytes[0].toInt() and 0xFF
        val hi = adpcmBytes[1].toInt()
        var predictor = ((hi shl 8) or lo).toShort().toInt()
        var stepIndex = (adpcmBytes[2].toInt() and 0xFF).coerceIn(0, STEP_TABLE.lastIndex)
        val hasTrailingOdd = adpcmBytes[3].toInt() == 1

        val payloadBytes = adpcmBytes.size - 4
        val totalNibbleSamples = if (payloadBytes == 0) 0 else {
            payloadBytes * 2 - if (hasTrailingOdd) 1 else 0
        }

        val outSamples = ShortArray(1 + totalNibbleSamples)
        outSamples[0] = predictor.toShort()

        var outIdx = 1
        for (bIdx in 4 until adpcmBytes.size) {
            val packed = adpcmBytes[bIdx].toInt() and 0xFF
            val lowNibble = packed and 0x0F
            val (p1, s1) = decodeNibble(lowNibble, predictor, stepIndex)
            predictor = p1
            stepIndex = s1
            if (outIdx < outSamples.size) {
                outSamples[outIdx++] = predictor.toShort()
            }

            if (outIdx < outSamples.size) {
                val highNibble = (packed shr 4) and 0x0F
                val (p2, s2) = decodeNibble(highNibble, predictor, stepIndex)
                predictor = p2
                stepIndex = s2
                outSamples[outIdx++] = predictor.toShort()
            }
        }

        return outSamples
    }

    private fun decodeNibble(nibble: Int, predictorIn: Int, stepIndexIn: Int): Pair<Int, Int> {
        val step = STEP_TABLE[stepIndexIn]
        var delta = step shr 3
        if ((nibble and 4) != 0) delta += step
        if ((nibble and 2) != 0) delta += step shr 1
        if ((nibble and 1) != 0) delta += step shr 2

        val predictor = (if ((nibble and 8) != 0) predictorIn - delta else predictorIn + delta)
            .coerceIn(-32768, 32767)
        val stepIndex = (stepIndexIn + INDEX_TABLE[nibble]).coerceIn(0, STEP_TABLE.lastIndex)
        return predictor to stepIndex
    }

    fun computeNormalizedRms(samples: ShortArray, count: Int = samples.size): Float {
        if (count <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until count) {
            val v = samples[i].toDouble() / 32768.0
            sumSq += v * v
        }
        val rms = sqrt(sumSq / count)
        // Boost speech dynamic range slightly for crisp visual feedback
        return (rms * 4.2).toFloat().coerceIn(0f, 1f)
    }
}
