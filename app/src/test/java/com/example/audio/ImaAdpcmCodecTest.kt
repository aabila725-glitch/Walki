package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ImaAdpcmCodecTest {
    @Test
    fun encodeAndDecode_preservesSineWaveWithFourToOneCompression() {
        val sampleCount = 4800 // 300ms @ 16kHz
        val input = ShortArray(sampleCount) { i ->
            (sin(2.0 * PI * 440.0 * i / 16000.0) * 12000.0).toInt().toShort()
        }

        val encoded = ImaAdpcmCodec.encode(input)
        // 4-byte header + ~2400 bytes payload for 4800 samples (~4:1 vs 9600 bytes PCM)
        assertTrue(encoded.size in 2400..2410)

        val decoded = ImaAdpcmCodec.decode(encoded)
        assertEquals(sampleCount, decoded.size)

        var totalError = 0L
        for (i in input.indices) {
            totalError += abs(input[i] - decoded[i])
        }
        val meanAbsError = totalError.toDouble() / sampleCount
        assertTrue("Expected low ADPCM distortion, got MAE=$meanAbsError", meanAbsError < 350.0)
    }

    @Test
    fun computeNormalizedRms_distinguishesSilenceFromSpeech() {
        val silence = ShortArray(400) { 0 }
        val loud = ShortArray(400) { i ->
            (sin(2.0 * PI * 600.0 * i / 16000.0) * 10000.0).toInt().toShort()
        }
        assertEquals(0f, ImaAdpcmCodec.computeNormalizedRms(silence), 0.001f)
        assertTrue(ImaAdpcmCodec.computeNormalizedRms(loud) > 0.3f)
    }
}
