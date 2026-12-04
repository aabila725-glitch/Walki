package com.example.service

import android.content.Context
import android.util.Log
import com.example.audio.WalkieAudioEngine
import com.example.data.BuiltInChannels
import com.example.data.ChannelMember
import com.example.data.IncomingAudioChunk
import com.example.data.LocalPrefsStore
import com.example.data.LocalWalkiePrefs
import com.example.data.PublicGroupSummary
import com.example.data.SavedGroup
import com.example.data.TransmissionLogItem
import com.example.network.BrokerConnectionState
import com.example.network.WalkieInternetTransport
import com.example.ui.RadioStatus
import com.example.ui.WalkieConsoleUiState
import com.example.ui.WalkieViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Process-scoped WalkieNet radio engine shared by [WalkieViewModel] and [WalkieForegroundService].
 * Keeps the MQTT link, group presence, and incoming audio playback alive when the user leaves the app
 * while background standby ("Tetap ON") is enabled.
 */
class WalkieRadioRuntime private constructor(
    private val appContext: Context
) {
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val prefsStore = LocalPrefsStore(appContext)
    val audioEngine = WalkieAudioEngine(appContext)

    private var transport: WalkieInternetTransport? = null
    private var transportJobs: Job? = null
    private var playbackJob: Job? = null
    private var isStarted = false
    private var uiClientCount = 0

    private val _connectionState = MutableStateFlow(BrokerConnectionState.DISCONNECTED)
    private val _brokerLabel = MutableStateFlow("")
    private val _groupMembers = MutableStateFlow<List<ChannelMember>>(emptyList())
    private val _publicGroups = MutableStateFlow<List<PublicGroupSummary>>(emptyList())

    private val _isTransmitting = MutableStateFlow(false)
    private val _isReceiving = MutableStateFlow(false)
    private val _receivingCallsign = MutableStateFlow("")
    private val _remoteBusySpeakerId = MutableStateFlow("")
    private val _remoteBusyCallsign = MutableStateFlow("")
    private val _txElapsedMillis = MutableStateFlow(0L)

    private val _isJoiningGroup = MutableStateFlow(false)
    private val _joinLookupFailedCode = MutableStateFlow<String?>(null)
    private val _newlyCreatedGroup = MutableStateFlow<SavedGroup?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _transmissionLogs = MutableStateFlow<List<TransmissionLogItem>>(emptyList())

    private val playbackQueue = Channel<IncomingAudioChunk>(capacity = 128)
    private var currentTxId: String? = null
    private var txTimerJob: Job? = null
    private var remoteBusyTimeoutJob: Job? = null
    private var txStartTimeMs: Long = 0L
    private var tunedChannelCode: String? = null
    private var lastForegroundServiceActive: Boolean? = null

    val uiState: StateFlow<WalkieConsoleUiState> = combine(
        prefsStore.prefsFlow,
        _connectionState,
        _brokerLabel,
        _groupMembers,
        _publicGroups,
        combine(_isTransmitting, _isReceiving, _receivingCallsign, _remoteBusySpeakerId, _remoteBusyCallsign) { tx, rx, rxName, busyId, busyName ->
            RuntimeRadioFlags(tx, rx, rxName, busyId, busyName)
        },
        combine(audioEngine.micLevel, audioEngine.speakerLevel, _txElapsedMillis) { mic, spk, elapsed ->
            Triple(mic, spk, elapsed)
        },
        combine(
            _isJoiningGroup,
            _joinLookupFailedCode,
            _newlyCreatedGroup,
            _statusMessage,
            _errorMessage
        ) { joining, lookupFail, created, msg, err ->
            RuntimeDialogFlags(joining, lookupFail, created, msg, err)
        },
        _transmissionLogs
    ) { arr ->
        val prefs = arr[0] as LocalWalkiePrefs
        val conn = arr[1] as BrokerConnectionState
        val broker = arr[2] as String
        @Suppress("UNCHECKED_CAST")
        val members = arr[3] as List<ChannelMember>
        @Suppress("UNCHECKED_CAST")
        val pubGroups = arr[4] as List<PublicGroupSummary>
        val flags = arr[5] as RuntimeRadioFlags
        @Suppress("UNCHECKED_CAST")
        val audio = arr[6] as Triple<Float, Float, Long>
        val gFlags = arr[7] as RuntimeDialogFlags
        @Suppress("UNCHECKED_CAST")
        val logs = arr[8] as List<TransmissionLogItem>

        val activeGroup = prefs.savedGroups.firstOrNull { it.channelCode == prefs.activeChannelCode }
        val callsign = prefs.callsign.ifBlank { "Radio" }

        val status = when {
            activeGroup == null -> RadioStatus.NO_CHANNEL
            conn != BrokerConnectionState.CONNECTED -> RadioStatus.OFFLINE
            flags.isTransmitting -> RadioStatus.TRANSMITTING
            flags.isReceiving -> RadioStatus.RECEIVING
            flags.remoteBusyId.isNotEmpty() -> RadioStatus.BUSY
            else -> RadioStatus.STANDBY
        }

        val speakerLabel = when {
            flags.isTransmitting -> callsign
            flags.isReceiving -> flags.receivingCallsign
            flags.remoteBusyId.isNotEmpty() -> flags.remoteBusyCallsign
            else -> ""
        }

        WalkieConsoleUiState(
            isReady = prefs.clientId.isNotBlank(),
            isRegistered = prefs.isRegistered,
            clientId = prefs.clientId,
            fullName = prefs.fullName,
            callsign = callsign,
            phoneNumber = prefs.phoneNumber,
            unitOrCity = prefs.unitOrCity,
            connectionState = conn,
            brokerLabel = broker,
            savedGroups = prefs.savedGroups,
            publicGroups = pubGroups,
            activeGroup = activeGroup,
            groupMembers = members,
            radioStatus = status,
            activeSpeakerCallsign = speakerLabel,
            micLevel = audio.first,
            speakerLevel = audio.second,
            txElapsedMillis = audio.third,
            rogerBeepEnabled = prefs.rogerBeepEnabled,
            speakerphoneEnabled = prefs.speakerphoneEnabled,
            backgroundStandbyEnabled = prefs.backgroundStandbyEnabled,
            isJoiningGroup = gFlags.isJoining,
            joinLookupFailedCode = gFlags.lookupFailedCode,
            newlyCreatedGroup = gFlags.createdGroup,
            statusMessage = gFlags.statusMessage,
            errorMessage = gFlags.errorMessage,
            transmissionLogs = logs
        )
    }.stateIn(
        scope = runtimeScope,
        started = SharingStarted.Eagerly,
        initialValue = WalkieConsoleUiState()
    )

    fun onUiAttached() {
        uiClientCount++
        ensureStarted()
    }

    fun onUiDetached() {
        uiClientCount = (uiClientCount - 1).coerceAtLeast(0)
        if (_isTransmitting.value) {
            stopTalking()
        }
        if (uiClientCount == 0 && !shouldKeepRunningInBackground()) {
            shutdownTransport()
        }
    }

    fun shouldKeepRunningInBackground(): Boolean {
        val current = uiState.value
        return current.isRegistered && current.backgroundStandbyEnabled && current.activeGroup != null
    }

    fun ensureStarted() {
        if (isStarted) {
            syncForegroundServiceState(uiState.value)
            return
        }
        isStarted = true

        transportJobs?.cancel()
        transportJobs = runtimeScope.launch {
            val transportScope = this
            val initialized = prefsStore.ensureInitialized()
            if (!initialized.isRegistered) {
                isStarted = false
                syncForegroundService(shouldRun = false)
                return@launch
            }

            playbackJob?.cancel()
            playbackJob = startPlaybackConsumer()
            audioEngine.setSpeakerphone(initialized.speakerphoneEnabled)

            val net = WalkieInternetTransport(clientId = initialized.clientId)
            transport = net
            net.start(transportScope)

            launch {
                net.connectionState.collect { st ->
                    _connectionState.value = st
                    if (st == BrokerConnectionState.CONNECTED) {
                        val current = uiState.value
                        val active = current.activeGroup
                        if (active != null) {
                            net.tuneGroup(transportScope, active, current.callsign)
                        }
                    }
                }
            }
            launch { net.activeBrokerLabel.collect { _brokerLabel.value = it } }
            launch { net.groupMembers.collect { _groupMembers.value = it } }
            launch { net.publicGroups.collect { _publicGroups.value = it } }
            launch {
                net.groupMetadataUpdates.collect { updatedGroup ->
                    prefsStore.updateGroupMetadata(updatedGroup)
                }
            }
            launch {
                net.groupDissolvedEvents.collect { dissolvedCode ->
                    val current = uiState.value.activeGroup
                    if (current?.channelCode == dissolvedCode && current.creatorId != uiState.value.clientId) {
                        prefsStore.removeGroup(dissolvedCode)
                        _statusMessage.value = "Grup ${current.name} telah dibubarkan oleh admin."
                    }
                }
            }
            launch {
                net.pttEvents.collect { event ->
                    if (event.acquired) {
                        _remoteBusySpeakerId.value = event.senderId
                        _remoteBusyCallsign.value = event.callsign
                        remoteBusyTimeoutJob?.cancel()
                        remoteBusyTimeoutJob = launch {
                            delay(24_000L)
                            if (_remoteBusySpeakerId.value == event.senderId) {
                                _remoteBusySpeakerId.value = ""
                                _remoteBusyCallsign.value = ""
                            }
                        }
                    } else if (_remoteBusySpeakerId.value == event.senderId) {
                        _remoteBusySpeakerId.value = ""
                        _remoteBusyCallsign.value = ""
                    }
                }
            }
            launch {
                net.incomingAudio.collect { chunk ->
                    playbackQueue.trySend(chunk)
                }
            }
            launch {
                prefsStore.prefsFlow.collect { prefs ->
                    val targetGroup = prefs.savedGroups.firstOrNull { it.channelCode == prefs.activeChannelCode }
                    val targetCode = targetGroup?.channelCode
                    if (targetCode != tunedChannelCode) {
                        tunedChannelCode = targetCode
                        _remoteBusySpeakerId.value = ""
                        _remoteBusyCallsign.value = ""
                        net.tuneGroup(transportScope, targetGroup, prefs.callsign)
                    }
                    syncForegroundService(
                        shouldRun = prefs.isRegistered && prefs.backgroundStandbyEnabled && targetGroup != null
                    )
                }
            }
        }
    }

    private fun shutdownTransport() {
        if (!isStarted) return
        isStarted = false
        txTimerJob?.cancel()
        txTimerJob = null
        remoteBusyTimeoutJob?.cancel()
        remoteBusyTimeoutJob = null
        playbackJob?.cancel()
        playbackJob = null
        transportJobs?.cancel()
        transportJobs = null
        tunedChannelCode = null
        transport?.stop()
        transport = null
        audioEngine.release()
        _connectionState.value = BrokerConnectionState.DISCONNECTED
        _groupMembers.value = emptyList()
        _isReceiving.value = false
        _receivingCallsign.value = ""
        _remoteBusySpeakerId.value = ""
        _remoteBusyCallsign.value = ""
    }

    private fun syncForegroundServiceState(state: WalkieConsoleUiState) {
        syncForegroundService(shouldRun = state.isRegistered && state.backgroundStandbyEnabled && state.activeGroup != null)
    }

    private fun syncForegroundService(shouldRun: Boolean) {
        if (lastForegroundServiceActive == shouldRun) return
        lastForegroundServiceActive = shouldRun
        try {
            if (shouldRun) {
                WalkieForegroundService.start(appContext)
            } else {
                WalkieForegroundService.stop(appContext)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to sync foreground service ($shouldRun): ${e.message}")
            lastForegroundServiceActive = null
        }
    }

    private fun startPlaybackConsumer(): Job {
        return runtimeScope.launch {
            var activeTxReceiveStart = 0L
            var activeTxId: String? = null
            var clearIdleJob: Job? = null

            for (chunk in playbackQueue) {
                clearIdleJob?.cancel()
                _isReceiving.value = true
                _receivingCallsign.value = chunk.senderCallsign

                if (activeTxId != chunk.txId) {
                    activeTxId = chunk.txId
                    activeTxReceiveStart = System.currentTimeMillis()
                }

                if (chunk.adpcmBytes.isNotEmpty()) {
                    audioEngine.playAdpcmBytes(runtimeScope, chunk.adpcmBytes)
                }

                if (chunk.finalChunk) {
                    if (uiState.value.rogerBeepEnabled) {
                        audioEngine.playRogerBeep()
                    }
                    val durationMs = (System.currentTimeMillis() - activeTxReceiveStart).coerceAtLeast(350L)
                    appendLog(
                        TransmissionLogItem(
                            txId = chunk.txId,
                            senderCallsign = chunk.senderCallsign,
                            selfTransmission = false,
                            durationMillis = durationMs,
                            timestampMillis = System.currentTimeMillis()
                        )
                    )
                    _isReceiving.value = false
                    _receivingCallsign.value = ""
                    _remoteBusySpeakerId.value = ""
                    _remoteBusyCallsign.value = ""
                    activeTxId = null
                } else {
                    val expectedTx = chunk.txId
                    clearIdleJob = launch {
                        delay(1500L)
                        if (activeTxId == expectedTx) {
                            _isReceiving.value = false
                            _receivingCallsign.value = ""
                            activeTxId = null
                        }
                    }
                }
            }
        }
    }

    fun reconnectInternet() {
        ensureStarted()
        transport?.reconnect(runtimeScope)
        _statusMessage.value = "Menghubungkan ulang ke jaringan internet…"
    }

    fun selectGroup(channelCode: String) {
        if (_isTransmitting.value) return
        runtimeScope.launch {
            audioEngine.playChannelClick()
            prefsStore.selectActiveGroup(channelCode)
        }
    }

    fun createGroup(name: String, customCode: String, isPublic: Boolean) {
        val cleanName = name.trim().take(32)
        if (cleanName.length < 2) {
            _errorMessage.value = "Nama grup minimal 2 karakter."
            return
        }
        val normalized = WalkieViewModel.normalizeChannelCode(customCode)
            .ifBlank { WalkieViewModel.generateChannelCode() }
        if (!WalkieViewModel.isValidChannelCode(normalized)) {
            _errorMessage.value = "Kode grup harus 4-12 huruf/angka (A-Z, 0-9)."
            return
        }
        if (BuiltInChannels.isBuiltIn(normalized)) {
            _errorMessage.value = "Kode $normalized dipakai oleh channel bawaan. Pilih kode lain."
            return
        }
        val current = uiState.value
        val newGroup = SavedGroup(
            channelCode = normalized,
            name = cleanName,
            creatorId = current.clientId,
            creatorCallsign = current.callsign,
            publicGroup = isPublic,
            createdAtMs = System.currentTimeMillis()
        )
        runtimeScope.launch {
            prefsStore.upsertAndSelectGroup(newGroup)
            transport?.publishGroupMetadata(newGroup)
            audioEngine.playChannelClick()
            _newlyCreatedGroup.value = newGroup
        }
    }

    fun dismissCreatedGroupDialog() {
        _newlyCreatedGroup.value = null
    }

    fun joinGroupByCode(
        rawCode: String,
        forceIfMissing: Boolean = false,
        onJoined: () -> Unit = {}
    ) {
        val normalized = WalkieViewModel.normalizeChannelCode(rawCode)
        if (!WalkieViewModel.isValidChannelCode(normalized)) {
            _errorMessage.value = "Kode grup harus 4-12 huruf/angka (A-Z, 0-9)."
            return
        }
        val existing = uiState.value.savedGroups.firstOrNull { it.channelCode == normalized }
        if (existing != null) {
            runtimeScope.launch {
                prefsStore.selectActiveGroup(existing.channelCode)
                audioEngine.playChannelClick()
                _joinLookupFailedCode.value = null
                _statusMessage.value = "Berpindah ke grup ${existing.name}."
                onJoined()
            }
            return
        }

        if (forceIfMissing || _connectionState.value != BrokerConnectionState.CONNECTED) {
            val fallbackGroup = SavedGroup(
                channelCode = normalized,
                name = "Grup $normalized"
            )
            runtimeScope.launch {
                prefsStore.upsertAndSelectGroup(fallbackGroup)
                audioEngine.playChannelClick()
                _joinLookupFailedCode.value = null
                _statusMessage.value = "Tersambung ke frekuensi grup $normalized."
                onJoined()
            }
            return
        }

        runtimeScope.launch {
            _isJoiningGroup.value = true
            _joinLookupFailedCode.value = null
            val found = transport?.lookupGroupInfo(normalized)
            _isJoiningGroup.value = false

            if (found != null) {
                prefsStore.upsertAndSelectGroup(found)
                audioEngine.playChannelClick()
                _statusMessage.value = "Berhasil bergabung ke grup \"${found.name}\"!"
                onJoined()
            } else {
                _joinLookupFailedCode.value = normalized
            }
        }
    }

    fun clearJoinLookupError() {
        _joinLookupFailedCode.value = null
    }

    fun joinPublicGroup(summary: PublicGroupSummary) {
        val group = SavedGroup(
            channelCode = summary.channelCode,
            name = summary.name,
            creatorCallsign = summary.creatorCallsign,
            publicGroup = true
        )
        runtimeScope.launch {
            prefsStore.upsertAndSelectGroup(group)
            audioEngine.playChannelClick()
            _statusMessage.value = "Bergabung ke grup publik \"${group.name}\"."
        }
    }

    fun renameActiveGroup(newName: String) {
        val active = uiState.value.activeGroup ?: return
        if (active.builtInChannel) return
        val clean = newName.trim().take(32)
        if (clean.length < 2) {
            _errorMessage.value = "Nama grup minimal 2 karakter."
            return
        }
        val updated = active.copy(name = clean)
        runtimeScope.launch {
            prefsStore.updateGroupMetadata(updated)
            transport?.publishGroupMetadata(updated)
            _statusMessage.value = "Nama grup diubah menjadi \"$clean\"."
        }
    }

    fun leaveActiveGroup() {
        val active = uiState.value.activeGroup ?: return
        if (active.builtInChannel) return
        if (_isTransmitting.value) stopTalking()
        runtimeScope.launch {
            transport?.leaveGroup(active)
            prefsStore.removeGroup(active.channelCode)
            _statusMessage.value = "Keluar dari grup ${active.name}."
        }
    }

    fun dissolveActiveGroup() {
        val active = uiState.value.activeGroup ?: return
        if (active.builtInChannel) return
        if (_isTransmitting.value) stopTalking()
        runtimeScope.launch {
            transport?.dissolveGroup(active)
            prefsStore.removeGroup(active.channelCode)
            _statusMessage.value = "Grup ${active.name} telah dibubarkan."
        }
    }

    fun completeRegistration(
        fullName: String,
        callsign: String,
        phoneNumber: String,
        unitOrCity: String
    ) {
        val cleanName = fullName.trim().take(40)
        val cleanCallsign = callsign.trim().take(24)
        val cleanPhone = LocalPrefsStore.normalizePhoneNumber(phoneNumber).take(16)
        val cleanUnit = unitOrCity.trim().take(32)

        if (!LocalPrefsStore.isValidFullName(cleanName)) {
            _errorMessage.value = "Nama lengkap minimal 2 karakter."
            return
        }
        if (!LocalPrefsStore.isValidCallsign(cleanCallsign)) {
            _errorMessage.value = "Callsign radio minimal 2 karakter."
            return
        }
        if (!LocalPrefsStore.isValidPhoneNumber(cleanPhone)) {
            _errorMessage.value = "Nomor HP/WhatsApp harus 9-15 digit angka."
            return
        }

        val wasRegistered = uiState.value.isRegistered
        runtimeScope.launch {
            prefsStore.completeRegistration(
                fullName = cleanName,
                callsign = cleanCallsign,
                phoneNumber = cleanPhone,
                unitOrCity = cleanUnit
            )
            if (wasRegistered) {
                transport?.updateCallsign(cleanCallsign)
                _statusMessage.value = "Data diri operator diperbarui."
            } else {
                ensureStarted()
                _statusMessage.value = "Selamat datang, $cleanCallsign! Pendaftaran berhasil."
            }
        }
    }

    fun resetRegistration() {
        if (_isTransmitting.value) stopTalking()
        runtimeScope.launch {
            prefsStore.resetRegistration()
            shutdownTransport()
            syncForegroundService(shouldRun = false)
            _statusMessage.value = "Silakan daftar diri kembali untuk menggunakan WalkieNet."
        }
    }

    fun updateCallsign(newCallsign: String) {
        val clean = newCallsign.trim().take(24)
        if (clean.length < 2) {
            _errorMessage.value = "Callsign minimal 2 karakter."
            return
        }
        runtimeScope.launch {
            prefsStore.setCallsign(clean)
            transport?.updateCallsign(clean)
            _statusMessage.value = "Callsign diubah menjadi $clean."
        }
    }

    fun toggleRogerBeep() {
        val next = !uiState.value.rogerBeepEnabled
        runtimeScope.launch {
            prefsStore.setRogerBeep(next)
        }
    }

    fun toggleSpeakerphone() {
        val next = !uiState.value.speakerphoneEnabled
        audioEngine.setSpeakerphone(next)
        runtimeScope.launch {
            prefsStore.setSpeakerphone(next)
        }
        _statusMessage.value = if (next) "Audio dialihkan ke Speaker" else "Audio dialihkan ke Earpiece"
    }

    fun toggleBackgroundStandby() {
        val next = !uiState.value.backgroundStandbyEnabled
        runtimeScope.launch {
            prefsStore.setBackgroundStandby(next)
            syncForegroundService(shouldRun = next && uiState.value.activeGroup != null)
        }
        _statusMessage.value = if (next) {
            "Mode Tetap ON aktif: radio tetap tersambung walau keluar aplikasi."
        } else {
            "Mode Tetap ON dimatikan: radio berhenti saat keluar aplikasi."
        }
    }

    fun disableBackgroundStandbyFromService() {
        runtimeScope.launch {
            prefsStore.setBackgroundStandby(false)
            lastForegroundServiceActive = false
            WalkieForegroundService.stop(appContext)
            if (uiClientCount == 0) {
                shutdownTransport()
            } else {
                _statusMessage.value = "Siaga latar belakang dimatikan."
            }
        }
    }

    fun startTalking() {
        ensureStarted()
        val current = uiState.value
        val group = current.activeGroup ?: run {
            _errorMessage.value = "Buat atau gabung grup terlebih dahulu."
            return
        }
        if (current.connectionState != BrokerConnectionState.CONNECTED) {
            _errorMessage.value = "Sedang menghubungkan ke internet…"
            transport?.reconnect(runtimeScope)
            return
        }
        if (_isTransmitting.value) return
        if (_isReceiving.value || _remoteBusySpeakerId.value.isNotEmpty()) {
            val speaker = current.activeSpeakerCallsign.ifBlank { "Rekan" }
            _statusMessage.value = "$speaker sedang berbicara di saluran ini."
            return
        }

        val txId = "tx_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        currentTxId = txId
        _isTransmitting.value = true
        txStartTimeMs = System.currentTimeMillis()
        _txElapsedMillis.value = 0L

        runtimeScope.launch {
            audioEngine.playPttKeyDownChirp()
        }
        runtimeScope.launch {
            transport?.sendPttSignal(
                channelCode = group.channelCode,
                callsign = current.callsign,
                txId = txId,
                acquired = true
            )
        }

        txTimerJob?.cancel()
        txTimerJob = runtimeScope.launch {
            while (isActive && _isTransmitting.value) {
                val elapsed = System.currentTimeMillis() - txStartTimeMs
                _txElapsedMillis.value = elapsed
                if (elapsed >= MAX_BURST_MILLIS) {
                    stopTalking()
                    break
                }
                delay(80)
            }
        }

        audioEngine.startRecording(
            scope = runtimeScope,
            onChunkEncoded = { adpcmBytes, seq ->
                transport?.sendAudioFrame(
                    channelCode = group.channelCode,
                    callsign = current.callsign,
                    txId = txId,
                    seq = seq,
                    finalChunk = false,
                    adpcmBytes = adpcmBytes
                )
            },
            onRecordingStopped = { lastSeq ->
                transport?.sendAudioFrame(
                    channelCode = group.channelCode,
                    callsign = current.callsign,
                    txId = txId,
                    seq = lastSeq,
                    finalChunk = true,
                    adpcmBytes = ByteArray(0)
                )
                transport?.sendPttSignal(
                    channelCode = group.channelCode,
                    callsign = current.callsign,
                    txId = txId,
                    acquired = false
                )
            }
        )
    }

    fun stopTalking() {
        val txId = currentTxId
        val wasTransmitting = _isTransmitting.value
        currentTxId = null
        _isTransmitting.value = false
        txTimerJob?.cancel()
        txTimerJob = null

        if (wasTransmitting) {
            audioEngine.stopRecording()
            val durationMs = (System.currentTimeMillis() - txStartTimeMs).coerceAtLeast(300L)
            val currentCallsign = uiState.value.callsign
            if (txId != null) {
                appendLog(
                    TransmissionLogItem(
                        txId = txId,
                        senderCallsign = currentCallsign,
                        selfTransmission = true,
                        durationMillis = durationMs,
                        timestampMillis = System.currentTimeMillis()
                    )
                )
            }
            if (uiState.value.rogerBeepEnabled) {
                runtimeScope.launch {
                    audioEngine.playRogerBeep()
                }
            }
        }
        _txElapsedMillis.value = 0L
    }

    private fun appendLog(entry: TransmissionLogItem) {
        _transmissionLogs.update { existing ->
            (listOf(entry) + existing.filterNot { it.txId == entry.txId }).take(20)
        }
    }

    fun clearBannerMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }

    companion object {
        private const val TAG = "WalkieRadioRuntime"
        private const val MAX_BURST_MILLIS = 22_000L

        @Volatile
        private var instance: WalkieRadioRuntime? = null

        fun getInstance(context: Context): WalkieRadioRuntime {
            return instance ?: synchronized(this) {
                instance ?: WalkieRadioRuntime(context.applicationContext).also { instance = it }
            }
        }
    }
}

private data class RuntimeRadioFlags(
    val isTransmitting: Boolean,
    val isReceiving: Boolean,
    val receivingCallsign: String,
    val remoteBusyId: String,
    val remoteBusyCallsign: String
)

private data class RuntimeDialogFlags(
    val isJoining: Boolean,
    val lookupFailedCode: String?,
    val createdGroup: SavedGroup?,
    val statusMessage: String?,
    val errorMessage: String?
)
