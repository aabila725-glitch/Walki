package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

class WalkieAudioEngine(
    context: Context
) {
    companion object {
        const val SAMPLE_RATE = 16000
        private const val CHUNK_SAMPLES = 1600 // 100ms per chunk @ 16kHz -> ultra-responsive PTT
        private const val TAG = "WalkieAudioEngine"
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private val _speakerLevel = MutableStateFlow(0f)
    val speakerLevel: StateFlow<Float> = _speakerLevel.asStateFlow()

    private var recordJob: Job? = null
    @Volatile
    private var isRecordingRequested = false
    private val playbackMutex = Mutex()
    private var playbackTrack: AudioTrack? = null
    private var useSpeakerphone: Boolean = true
    private var speakerDecayJob: Job? = null

    fun setSpeakerphone(enabled: Boolean) {
        useSpeakerphone = enabled
        applyAudioRouting(enabled)
        releasePlaybackTrackSync()
    }

    private fun applyAudioRouting(speakerOn: Boolean) {
        try {
            if (speakerOn) {
                audioManager.mode = AudioManager.MODE_NORMAL
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = true
                }
            } else {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val earpiece = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    if (earpiece != null) {
                        audioManager.setCommunicationDevice(earpiece)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = false
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio routing update skipped: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        onChunkEncoded: suspend (adpcmBytes: ByteArray, seq: Long) -> Unit,
        onRecordingStopped: suspend (lastSeq: Long) -> Unit
    ) {
        // Cancel any lingering previous session cleanly before starting a new burst
        isRecordingRequested = false
        recordJob?.cancel()
        isRecordingRequested = true

        recordJob = scope.launch(Dispatchers.IO) {
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_SAMPLES * 2 * 4)

            var audioRecord: AudioRecord? = null
            var seq = 0L
            try {
                audioRecord = createAudioRecord(minBuf)
                if (audioRecord == null || audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    Log.e(TAG, "AudioRecord failed to initialize")
                    return@launch
                }
                audioRecord.startRecording()

                val buffer = ShortArray(CHUNK_SAMPLES)
                var filled = 0

                while (isActive && isRecordingRequested) {
                    val readCount = audioRecord.read(
                        buffer,
                        filled,
                        CHUNK_SAMPLES - filled
                    )
                    if (readCount > 0) {
                        filled += readCount
                        _micLevel.value = ImaAdpcmCodec.computeNormalizedRms(buffer, filled)
                        if (filled >= CHUNK_SAMPLES) {
                            val encoded = ImaAdpcmCodec.encode(buffer, filled)
                            onChunkEncoded(encoded, seq)
                            seq++
                            filled = 0
                        }
                    } else if (readCount < 0) {
                        Log.w(TAG, "AudioRecord read error: $readCount")
                        break
                    }
                }

                // Flush remaining tail audio even for short PTT bursts
                if (filled > 160) {
                    val encoded = ImaAdpcmCodec.encode(buffer, filled)
                    onChunkEncoded(encoded, seq)
                    seq++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Recording failed", e)
            } finally {
                isRecordingRequested = false
                _micLevel.value = 0f
                try {
                    if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        audioRecord.stop()
                    }
                    audioRecord?.release()
                } catch (_: Exception) {
                }
                withContext(NonCancellable) {
                    runCatching { onRecordingStopped(seq) }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferSizeBytes: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        )
        for (src in sources) {
            try {
                val rec = AudioRecord(
                    src,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSizeBytes
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    return rec
                }
                rec.release()
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun stopRecording() {
        // Signal the loop to flush tail samples and exit gracefully without cancelling onRecordingStopped
        isRecordingRequested = false
        _micLevel.value = 0f
    }

    suspend fun playAdpcmBytes(
        scope: CoroutineScope,
        adpcmBytes: ByteArray
    ) = withContext(Dispatchers.IO) {
        if (adpcmBytes.isEmpty()) return@withContext
        try {
            val pcm = ImaAdpcmCodec.decode(adpcmBytes)
            if (pcm.isEmpty()) return@withContext

            _speakerLevel.value = ImaAdpcmCodec.computeNormalizedRms(pcm)
            speakerDecayJob?.cancel()
            speakerDecayJob = scope.launch {
                delay(350)
                _speakerLevel.value = 0f
            }

            playbackMutex.withLock {
                val track = ensurePlaybackTrack()
                if (track != null) {
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        track.play()
                    }
                    track.write(pcm, 0, pcm.size)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Playback error", e)
        }
    }

    suspend fun playPttKeyDownChirp() {
        playToneSequence(
            tones = listOf(1050.0 to 25, 1560.0 to 30),
            amplitude = 0.22
        )
    }

    suspend fun playRogerBeep() {
        playToneSequence(
            tones = listOf(1760.0 to 45, 1320.0 to 65),
            amplitude = 0.24
        )
    }

    suspend fun playChannelClick() {
        playToneSequence(
            tones = listOf(900.0 to 18),
            amplitude = 0.16
        )
    }

    private suspend fun playToneSequence(
        tones: List<Pair<Double, Int>>,
        amplitude: Double
    ) = withContext(Dispatchers.IO) {
        try {
            val totalSamples = tones.sumOf { (SAMPLE_RATE * it.second) / 1000 }
            if (totalSamples <= 0) return@withContext
            val samples = ShortArray(totalSamples)
            var offset = 0
            for ((freqHz, durationMs) in tones) {
                val count = (SAMPLE_RATE * durationMs) / 1000
                for (i in 0 until count) {
                    val env = when {
                        i < 40 -> i / 40.0
                        i > count - 40 -> (count - i) / 40.0
                        else -> 1.0
                    }
                    val angle = 2.0 * PI * freqHz * i / SAMPLE_RATE
                    samples[offset++] = (sin(angle) * amplitude * env * 32767.0).toInt().toShort()
                }
            }

            playbackMutex.withLock {
                val track = ensurePlaybackTrack()
                if (track != null) {
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        track.play()
                    }
                    track.write(samples, 0, samples.size)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Tone synthesis failed: ${e.message}")
        }
    }

    private fun ensurePlaybackTrack(): AudioTrack? {
        playbackTrack?.let {
            if (it.state == AudioTrack.STATE_INITIALIZED) return it
        }
        return try {
            applyAudioRouting(useSpeakerphone)
            val usage = if (useSpeakerphone) {
                AudioAttributes.USAGE_MEDIA
            } else {
                AudioAttributes.USAGE_VOICE_COMMUNICATION
            }
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_SAMPLES * 2 * 4)

            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { playbackTrack = it }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create AudioTrack", e)
            null
        }
    }

    private fun releasePlaybackTrackSync() {
        try {
            playbackTrack?.stop()
            playbackTrack?.release()
        } catch (_: Exception) {
        }
        playbackTrack = null
    }

    fun release() {
        isRecordingRequested = false
        recordJob?.cancel()
        recordJob = null
        _micLevel.value = 0f
        speakerDecayJob?.cancel()
        releasePlaybackTrackSync()
    }
}
