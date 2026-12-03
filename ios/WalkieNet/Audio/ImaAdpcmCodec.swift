import Foundation

/// Pure Swift 4-bit IMA ADPCM audio codec wire-compatible with Android's ImaAdpcmCodec.kt.
/// Compresses 16kHz 16-bit PCM down to 4-bit ADPCM with a 4-byte block header.
enum ImaAdpcmCodec {
    private static let indexTable: [Int32] = [
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8
    ]

    private static let stepTable: [Int32] = [
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
        19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
        130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
        876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
        5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    ]

    static func encode(_ pcmSamples: [Int16], count sampleCountInput: Int? = nil) -> Data {
        let sampleCount = min(sampleCountInput ?? pcmSamples.count, pcmSamples.count)
        guard sampleCount > 0 else { return Data() }

        let encodedSampleCount = sampleCount - 1
        var outBytes = [UInt8](repeating: 0, count: 4 + (encodedSampleCount + 1) / 2)

        var predictor = Int32(pcmSamples[0])
        var stepIndex: Int32 = 0

        // 4-byte block header: [predictor_lo, predictor_hi, stepIndex, reserved(oddCountFlag)]
        outBytes[0] = UInt8(truncatingIfNeeded: predictor & 0xFF)
        outBytes[1] = UInt8(truncatingIfNeeded: (predictor >> 8) & 0xFF)
        outBytes[2] = UInt8(truncatingIfNeeded: stepIndex)
        outBytes[3] = (encodedSampleCount % 2 != 0) ? 1 : 0

        var bytePos = 4
        var highNibble = false
        var currentByte: UInt8 = 0

        for i in 1..<sampleCount {
            let sample = Int32(pcmSamples[i])
            var diff = sample - predictor
            var nibble: Int32 = 0
            if diff < 0 {
                nibble = 8
                diff = -diff
            }

            var step = stepTable[Int(stepIndex)]
            var delta = step >> 3

            if diff >= step {
                nibble |= 4
                diff -= step
                delta += step
            }
            step >>= 1
            if diff >= step {
                nibble |= 2
                diff -= step
                delta += step
            }
            step >>= 1
            if diff >= step {
                nibble |= 1
                delta += step
            }

            predictor = (nibble & 8) != 0 ? predictor - delta : predictor + delta
            predictor = max(-32768, min(32767, predictor))

            stepIndex = max(0, min(Int32(stepTable.count - 1), stepIndex + indexTable[Int(nibble)]))

            if !highNibble {
                currentByte = UInt8(nibble & 0x0F)
                highNibble = true
            } else {
                currentByte |= UInt8((nibble & 0x0F) << 4)
                outBytes[bytePos] = currentByte
                bytePos += 1
                highNibble = false
            }
        }

        if highNibble && bytePos < outBytes.count {
            outBytes[bytePos] = currentByte
        }

        return Data(outBytes)
    }

    static func decode(_ adpcmBytes: Data) -> [Int16] {
        guard adpcmBytes.count >= 4 else { return [] }

        let bytes = [UInt8](adpcmBytes)
        let lo = Int32(bytes[0]) & 0xFF
        let hi = Int32(Int8(bitPattern: bytes[1]))
        var predictor = Int32(Int16(truncatingIfNeeded: (hi << 8) | lo))
        var stepIndex = max(0, min(Int32(stepTable.count - 1), Int32(bytes[2])))
        let hasTrailingOdd = bytes[3] == 1

        let payloadBytes = bytes.count - 4
        let totalNibbleSamples = payloadBytes == 0 ? 0 : (payloadBytes * 2 - (hasTrailingOdd ? 1 : 0))

        var outSamples = [Int16](repeating: 0, count: 1 + totalNibbleSamples)
        outSamples[0] = Int16(clamping: predictor)

        var outIdx = 1
        for bIdx in 4..<bytes.count {
            let packed = bytes[bIdx]
            let lowNibble = Int32(packed & 0x0F)
            let (p1, s1) = decodeNibble(lowNibble, predictorIn: predictor, stepIndexIn: stepIndex)
            predictor = p1
            stepIndex = s1
            if outIdx < outSamples.count {
                outSamples[outIdx] = Int16(clamping: predictor)
                outIdx += 1
            }

            if outIdx < outSamples.count {
                let highNibble = Int32((packed >> 4) & 0x0F)
                let (p2, s2) = decodeNibble(highNibble, predictorIn: predictor, stepIndexIn: stepIndex)
                predictor = p2
                stepIndex = s2
                outSamples[outIdx] = Int16(clamping: predictor)
                outIdx += 1
            }
        }

        return outSamples
    }

    private static func decodeNibble(_ nibble: Int32, predictorIn: Int32, stepIndexIn: Int32) -> (Int32, Int32) {
        let step = stepTable[Int(stepIndexIn)]
        var delta = step >> 3
        if (nibble & 4) != 0 { delta += step }
        if (nibble & 2) != 0 { delta += step >> 1 }
        if (nibble & 1) != 0 { delta += step >> 2 }

        let rawPred = (nibble & 8) != 0 ? predictorIn - delta : predictorIn + delta
        let predictor = max(-32768, min(32767, rawPred))
        let stepIndex = max(0, min(Int32(stepTable.count - 1), stepIndexIn + indexTable[Int(nibble)]))
        return (predictor, stepIndex)
    }

    static func computeNormalizedRms(_ samples: [Int16], count countInput: Int? = nil) -> Float {
        let count = min(countInput ?? samples.count, samples.count)
        guard count > 0 else { return 0 }
        var sumSq: Double = 0
        for i in 0..<count {
            let v = Double(samples[i]) / 32768.0
            sumSq += v * v
        }
        let rms = sqrt(sumSq / Double(count))
        return Float(max(0.0, min(1.0, rms * 4.2)))
    }
}
