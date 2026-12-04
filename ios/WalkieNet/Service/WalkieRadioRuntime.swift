import Foundation
import SwiftUI

@MainActor
final class WalkieRadioRuntime: ObservableObject {
    static let shared = WalkieRadioRuntime()

    private static let maxBurstMillis: Int64 = 22_000

    @Published private(set) var isReady: Bool = false
    @Published private(set) var isRegistered: Bool = false
    @Published private(set) var clientId: String = ""
    @Published private(set) var fullName: String = ""
    @Published private(set) var callsign: String = "Radio"
    @Published private(set) var phoneNumber: String = ""
    @Published private(set) var unitOrCity: String = ""
    @Published private(set) var connectionState: BrokerConnectionState = .connecting
    @Published private(set) var brokerLabel: String = ""
    @Published private(set) var savedGroups: [SavedGroup] = []
    @Published private(set) var publicGroups: [PublicGroupSummary] = []
    @Published private(set) var activeGroup: SavedGroup?
    @Published private(set) var groupMembers: [ChannelMember] = []
    @Published private(set) var radioStatus: RadioStatus = .noChannel
    @Published private(set) var activeSpeakerCallsign: String = ""
    @Published private(set) var micLevel: Float = 0
    @Published private(set) var speakerLevel: Float = 0
    @Published private(set) var txElapsedMillis: Int64 = 0
    @Published private(set) var rogerBeepEnabled: Bool = true
    @Published private(set) var speakerphoneEnabled: Bool = true
    @Published private(set) var backgroundStandbyEnabled: Bool = true
    @Published private(set) var isJoiningGroup: Bool = false
    @Published var joinLookupFailedCode: String?
    @Published var newlyCreatedGroup: SavedGroup?
    @Published var statusMessage: String?
    @Published var errorMessage: String?
    @Published private(set) var transmissionLogs: [TransmissionLogItem] = []

    @Published var hasAudioPermission: Bool = WalkieAudioEngine.hasMicrophonePermission()

    private let prefsStore = LocalPrefsStore()
    private let audioEngine = WalkieAudioEngine()
    private var transport: WalkieInternetTransport?

    private var isStarted = false
    private var tunedChannelCode: String?
    private var isTransmitting = false
    private var isReceiving = false
    private var receivingCallsign = ""
    private var remoteBusySpeakerId = ""
    private var remoteBusyCallsign = ""

    private var currentTxId: String?
    private var txStartTimeMs: Int64 = 0
    private var txTimerTask: Task<Void, Never>?
    private var remoteBusyTimeoutTask: Task<Void, Never>?

    private var activeReceiveTxId: String?
    private var activeReceiveStartMs: Int64 = 0
    private var clearIdleReceiveTask: Task<Void, Never>?

    private init() {
        let initialized = prefsStore.ensureInitialized()
        applyPrefs(initialized)
        audioEngine.onMicLevel = { [weak self] lvl in
            Task { @MainActor [weak self] in
                self?.micLevel = lvl
            }
        }
        audioEngine.onSpeakerLevel = { [weak self] lvl in
            Task { @MainActor [weak self] in
                self?.speakerLevel = lvl
            }
        }
    }

    func refreshAudioPermission() {
        hasAudioPermission = WalkieAudioEngine.hasMicrophonePermission()
    }

    func requestAudioPermission() {
        WalkieAudioEngine.requestMicrophonePermission { [weak self] granted in
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.hasAudioPermission = granted
                if !granted {
                    self.errorMessage = "Izin mikrofon diperlukan untuk berbicara."
                }
            }
        }
    }

    func ensureStarted() {
        refreshAudioPermission()
        let initialized = prefsStore.ensureInitialized()
        applyPrefs(initialized)
        guard initialized.isRegistered else { return }
        guard !isStarted else { return }
        isStarted = true

        audioEngine.setSpeakerphone(initialized.speakerphoneEnabled)
        audioEngine.setBackgroundKeepAlive(initialized.backgroundStandbyEnabled && activeGroup != nil)
        if initialized.backgroundStandbyEnabled {
            audioEngine.prepareStandbySession()
            WalkieNotificationManager.shared.requestAuthorizationIfNeeded()
        }

        let net = WalkieInternetTransport(clientId: initialized.clientId)
        transport = net

        net.onConnectionStateChanged = { [weak self] state, label in
            guard let self else { return }
            self.connectionState = state
            self.brokerLabel = label
            if state == .connected, let active = self.activeGroup {
                net.tuneGroup(active, callsign: self.callsign)
            }
            self.recomputeDerivedState()
        }

        net.onGroupMembersChanged = { [weak self] members in
            self?.groupMembers = members
        }

        net.onPublicGroupsChanged = { [weak self] pub in
            self?.publicGroups = pub
        }

        net.onGroupMetadataUpdated = { [weak self] updatedGroup in
            guard let self else { return }
            let prefs = self.prefsStore.updateGroupMetadata(updatedGroup)
            self.applyPrefs(prefs)
        }

        net.onGroupDissolved = { [weak self] dissolvedCode in
            guard let self else { return }
            if let current = self.activeGroup,
               current.channelCode == dissolvedCode,
               current.creatorId != self.clientId {
                let prefs = self.prefsStore.removeGroup(dissolvedCode)
                self.applyPrefs(prefs)
                self.statusMessage = "Grup \(current.name) telah dibubarkan oleh admin."
            }
        }

        net.onPttEvent = { [weak self] event in
            guard let self else { return }
            if event.acquired {
                self.remoteBusySpeakerId = event.senderId
                self.remoteBusyCallsign = event.callsign
                self.remoteBusyTimeoutTask?.cancel()
                self.remoteBusyTimeoutTask = Task { [weak self] in
                    try? await Task.sleep(nanoseconds: 24_000_000_000)
                    guard !Task.isCancelled, let self else { return }
                    if self.remoteBusySpeakerId == event.senderId {
                        self.remoteBusySpeakerId = ""
                        self.remoteBusyCallsign = ""
                        self.recomputeDerivedState()
                    }
                }
            } else if self.remoteBusySpeakerId == event.senderId {
                self.remoteBusySpeakerId = ""
                self.remoteBusyCallsign = ""
            }
            self.recomputeDerivedState()
        }

        net.onIncomingAudio = { [weak self] chunk in
            self?.handleIncomingAudio(chunk)
        }

        net.start()
        if let active = activeGroup {
            tunedChannelCode = active.channelCode
            net.tuneGroup(active, callsign: callsign)
        }
        recomputeDerivedState()
    }

    func handleScenePhaseChanged(_ phase: ScenePhase) {
        switch phase {
        case .active:
            ensureStarted()
        case .background:
            if isTransmitting {
                stopTalking()
            }
            if !shouldKeepRunningInBackground() {
                shutdownTransport()
            }
        case .inactive:
            if isTransmitting {
                stopTalking()
            }
        @unknown default:
            break
        }
    }

    func shouldKeepRunningInBackground() -> Bool {
        isRegistered && backgroundStandbyEnabled && activeGroup != nil
    }

    private func shutdownTransport() {
        guard isStarted else { return }
        isStarted = false
        txTimerTask?.cancel()
        txTimerTask = nil
        remoteBusyTimeoutTask?.cancel()
        remoteBusyTimeoutTask = nil
        clearIdleReceiveTask?.cancel()
        clearIdleReceiveTask = nil
        tunedChannelCode = nil
        transport?.stop()
        transport = nil
        audioEngine.release()
        connectionState = .disconnected
        groupMembers = []
        isReceiving = false
        receivingCallsign = ""
        remoteBusySpeakerId = ""
        remoteBusyCallsign = ""
        recomputeDerivedState()
    }

    func reconnectInternet() {
        ensureStarted()
        transport?.reconnect()
        statusMessage = "Menghubungkan ulang ke jaringan internet…"
    }

    func selectGroup(_ channelCode: String) {
        guard !isTransmitting else { return }
        audioEngine.playChannelClick()
        let prefs = prefsStore.selectActiveGroup(channelCode)
        applyPrefs(prefs)
    }

    func createGroup(name: String, customCode: String, isPublic: Bool) {
        let cleanName = String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(32))
        guard cleanName.count >= 2 else {
            errorMessage = "Nama grup minimal 2 karakter."
            return
        }
        let normalizedRaw = LocalPrefsStore.normalizeChannelCode(customCode)
        let normalized = normalizedRaw.isEmpty ? LocalPrefsStore.generateChannelCode() : normalizedRaw
        guard LocalPrefsStore.isValidChannelCode(normalized) else {
            errorMessage = "Kode grup harus 4-12 huruf/angka (A-Z, 0-9)."
            return
        }
        guard !BuiltInChannels.isBuiltIn(normalized) else {
            errorMessage = "Kode \(normalized) dipakai oleh channel bawaan. Pilih kode lain."
            return
        }

        let newGroup = SavedGroup(
            channelCode: normalized,
            name: cleanName,
            creatorId: clientId,
            creatorCallsign: callsign,
            publicGroup: isPublic
        )
        let prefs = prefsStore.upsertAndSelectGroup(newGroup)
        applyPrefs(prefs)
        transport?.publishGroupMetadata(newGroup)
        audioEngine.playChannelClick()
        newlyCreatedGroup = newGroup
    }

    func dismissCreatedGroupDialog() {
        newlyCreatedGroup = nil
    }

    func joinGroupByCode(rawCode: String, forceIfMissing: Bool = false, onJoined: @escaping @MainActor @Sendable () -> Void = {}) {
        let normalized = LocalPrefsStore.normalizeChannelCode(rawCode)
        guard LocalPrefsStore.isValidChannelCode(normalized) else {
            errorMessage = "Kode grup harus 4-12 huruf/angka (A-Z, 0-9)."
            return
        }

        if let existing = savedGroups.first(where: { $0.channelCode == normalized }) {
            let prefs = prefsStore.selectActiveGroup(existing.channelCode)
            applyPrefs(prefs)
            audioEngine.playChannelClick()
            joinLookupFailedCode = nil
            statusMessage = "Berpindah ke grup \(existing.name)."
            onJoined()
            return
        }

        if forceIfMissing || connectionState != .connected {
            let fallbackGroup = SavedGroup(channelCode: normalized, name: "Grup \(normalized)")
            let prefs = prefsStore.upsertAndSelectGroup(fallbackGroup)
            applyPrefs(prefs)
            audioEngine.playChannelClick()
            joinLookupFailedCode = nil
            statusMessage = "Tersambung ke frekuensi grup \(normalized)."
            onJoined()
            return
        }

        Task { [weak self] in
            guard let self else { return }
            self.isJoiningGroup = true
            self.joinLookupFailedCode = nil
            let found = await self.transport?.lookupGroupInfo(rawCode: normalized)
            self.isJoiningGroup = false

            if let found {
                let prefs = self.prefsStore.upsertAndSelectGroup(found)
                self.applyPrefs(prefs)
                self.audioEngine.playChannelClick()
                self.statusMessage = "Berhasil bergabung ke grup \"\(found.name)\"!"
                onJoined()
            } else {
                self.joinLookupFailedCode = normalized
            }
        }
    }

    func clearJoinLookupError() {
        joinLookupFailedCode = nil
    }

    func joinPublicGroup(_ summary: PublicGroupSummary) {
        let group = SavedGroup(
            channelCode: summary.channelCode,
            name: summary.name,
            creatorCallsign: summary.creatorCallsign,
            publicGroup: true
        )
        let prefs = prefsStore.upsertAndSelectGroup(group)
        applyPrefs(prefs)
        audioEngine.playChannelClick()
        statusMessage = "Bergabung ke grup publik \"\(group.name)\"."
    }

    func renameActiveGroup(_ newName: String) {
        guard let active = activeGroup, !active.builtInChannel else { return }
        let clean = String(newName.trimmingCharacters(in: .whitespacesAndNewlines).prefix(32))
        guard clean.count >= 2 else {
            errorMessage = "Nama grup minimal 2 karakter."
            return
        }
        var updated = active
        updated.name = clean
        let prefs = prefsStore.updateGroupMetadata(updated)
        applyPrefs(prefs)
        transport?.publishGroupMetadata(updated)
        statusMessage = "Nama grup diubah menjadi \"\(clean)\"."
    }

    func leaveActiveGroup() {
        guard let active = activeGroup, !active.builtInChannel else { return }
        if isTransmitting { stopTalking() }
        transport?.leaveGroup(active)
        let prefs = prefsStore.removeGroup(active.channelCode)
        applyPrefs(prefs)
        statusMessage = "Keluar dari grup \(active.name)."
    }

    func dissolveActiveGroup() {
        guard let active = activeGroup, !active.builtInChannel else { return }
        if isTransmitting { stopTalking() }
        transport?.dissolveGroup(active)
        let prefs = prefsStore.removeGroup(active.channelCode)
        applyPrefs(prefs)
        statusMessage = "Grup \(active.name) telah dibubarkan."
    }

    func completeRegistration(
        fullName: String,
        callsign: String,
        phoneNumber: String,
        unitOrCity: String
    ) {
        let cleanName = String(fullName.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40))
        let cleanCallsign = String(callsign.trimmingCharacters(in: .whitespacesAndNewlines).prefix(24))
        let cleanPhone = String(LocalPrefsStore.normalizePhoneNumber(phoneNumber).prefix(16))
        let cleanUnit = String(unitOrCity.trimmingCharacters(in: .whitespacesAndNewlines).prefix(32))

        guard LocalPrefsStore.isValidFullName(cleanName) else {
            errorMessage = "Nama lengkap minimal 2 karakter."
            return
        }
        guard LocalPrefsStore.isValidCallsign(cleanCallsign) else {
            errorMessage = "Callsign radio minimal 2 karakter."
            return
        }
        guard LocalPrefsStore.isValidPhoneNumber(cleanPhone) else {
            errorMessage = "Nomor HP/WhatsApp harus 9-15 digit angka."
            return
        }

        let wasRegistered = isRegistered
        let prefs = prefsStore.completeRegistration(
            fullName: cleanName,
            callsign: cleanCallsign,
            phoneNumber: cleanPhone,
            unitOrCity: cleanUnit
        )
        applyPrefs(prefs)
        if wasRegistered {
            transport?.updateCallsign(cleanCallsign)
            statusMessage = "Data diri operator diperbarui."
        } else {
            ensureStarted()
            statusMessage = "Selamat datang, \(cleanCallsign)! Pendaftaran berhasil."
        }
    }

    func resetRegistration() {
        if isTransmitting { stopTalking() }
        let prefs = prefsStore.resetRegistration()
        applyPrefs(prefs)
        shutdownTransport()
        statusMessage = "Silakan daftar diri kembali untuk menggunakan WalkieNet."
    }

    func updateCallsign(_ newCallsign: String) {
        let clean = String(newCallsign.trimmingCharacters(in: .whitespacesAndNewlines).prefix(24))
        guard clean.count >= 2 else {
            errorMessage = "Callsign minimal 2 karakter."
            return
        }
        let prefs = prefsStore.setCallsign(clean)
        applyPrefs(prefs)
        transport?.updateCallsign(clean)
        statusMessage = "Callsign diubah menjadi \(clean)."
    }

    func toggleRogerBeep() {
        let prefs = prefsStore.setRogerBeep(!rogerBeepEnabled)
        applyPrefs(prefs)
    }

    func toggleSpeakerphone() {
        let next = !speakerphoneEnabled
        audioEngine.setSpeakerphone(next)
        let prefs = prefsStore.setSpeakerphone(next)
        applyPrefs(prefs)
        statusMessage = next ? "Audio dialihkan ke Speaker" : "Audio dialihkan ke Earpiece"
    }

    func toggleBackgroundStandby() {
        let next = !backgroundStandbyEnabled
        let prefs = prefsStore.setBackgroundStandby(next)
        applyPrefs(prefs)
        audioEngine.setBackgroundKeepAlive(next && activeGroup != nil)
        if next {
            audioEngine.prepareStandbySession()
            WalkieNotificationManager.shared.requestAuthorizationIfNeeded()
        }
        statusMessage = next
            ? "Mode Tetap ON aktif: radio tetap tersambung walau keluar aplikasi."
            : "Mode Tetap ON dimatikan: radio berhenti saat keluar aplikasi."
    }

    func startTalking() {
        ensureStarted()
        guard let group = activeGroup else {
            errorMessage = "Buat atau gabung grup terlebih dahulu."
            return
        }
        guard connectionState == .connected else {
            errorMessage = "Sedang menghubungkan ke internet…"
            transport?.reconnect()
            return
        }
        guard !isTransmitting else { return }
        if isReceiving || !remoteBusySpeakerId.isEmpty {
            let speaker = activeSpeakerCallsign.isEmpty ? "Rekan" : activeSpeakerCallsign
            statusMessage = "\(speaker) sedang berbicara di saluran ini."
            return
        }

        let txId = "tx_\(Int64(Date().timeIntervalSince1970 * 1000))_\(UUID().uuidString.prefix(6))"
        currentTxId = txId
        isTransmitting = true
        txStartTimeMs = Int64(Date().timeIntervalSince1970 * 1000)
        txElapsedMillis = 0
        recomputeDerivedState()

        audioEngine.playPttKeyDownChirp()
        transport?.sendPttSignal(channelCode: group.channelCode, callsign: callsign, txId: txId, acquired: true)

        txTimerTask?.cancel()
        txTimerTask = Task { [weak self] in
            while !Task.isCancelled {
                guard let self, self.isTransmitting else { break }
                let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
                let elapsed = max(0, nowMs - self.txStartTimeMs)
                self.txElapsedMillis = elapsed
                if elapsed >= Self.maxBurstMillis {
                    self.stopTalking()
                    break
                }
                try? await Task.sleep(nanoseconds: 80_000_000)
            }
        }

        let senderCallsign = callsign
        let channelCode = group.channelCode
        audioEngine.startRecording(
            onChunkEncoded: { [weak self] adpcmBytes, seq in
                Task { @MainActor [weak self] in
                    self?.transport?.sendAudioFrame(
                        channelCode: channelCode,
                        callsign: senderCallsign,
                        txId: txId,
                        seq: seq,
                        finalChunk: false,
                        adpcmBytes: adpcmBytes
                    )
                }
            },
            onRecordingStopped: { [weak self] lastSeq in
                Task { @MainActor [weak self] in
                    self?.transport?.sendAudioFrame(
                        channelCode: channelCode,
                        callsign: senderCallsign,
                        txId: txId,
                        seq: lastSeq,
                        finalChunk: true,
                        adpcmBytes: Data()
                    )
                    self?.transport?.sendPttSignal(
                        channelCode: channelCode,
                        callsign: senderCallsign,
                        txId: txId,
                        acquired: false
                    )
                }
            }
        )
    }

    func stopTalking() {
        let txId = currentTxId
        let wasTransmitting = isTransmitting
        currentTxId = nil
        isTransmitting = false
        txTimerTask?.cancel()
        txTimerTask = nil

        if wasTransmitting {
            audioEngine.stopRecording()
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            let durationMs = max(300, nowMs - txStartTimeMs)
            if let txId {
                appendLog(
                    TransmissionLogItem(
                        txId: txId,
                        senderCallsign: callsign,
                        selfTransmission: true,
                        durationMillis: durationMs,
                        timestampMillis: nowMs
                    )
                )
            }
            if rogerBeepEnabled {
                audioEngine.playRogerBeep()
            }
        }
        txElapsedMillis = 0
        recomputeDerivedState()
    }

    func clearBannerMessages() {
        statusMessage = nil
        errorMessage = nil
    }

    private func handleIncomingAudio(_ chunk: IncomingAudioChunk) {
        clearIdleReceiveTask?.cancel()
        isReceiving = true
        receivingCallsign = chunk.senderCallsign

        if activeReceiveTxId != chunk.txId {
            activeReceiveTxId = chunk.txId
            activeReceiveStartMs = Int64(Date().timeIntervalSince1970 * 1000)
            if let groupName = activeGroup?.name {
                WalkieNotificationManager.shared.notifyIncomingTransmissionIfBackground(
                    senderCallsign: chunk.senderCallsign,
                    channelName: groupName,
                    txId: chunk.txId
                )
            }
        }

        if !chunk.adpcmBytes.isEmpty {
            audioEngine.playAdpcmBytes(chunk.adpcmBytes)
        }

        if chunk.finalChunk {
            if rogerBeepEnabled {
                audioEngine.playRogerBeep()
            }
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            let durationMs = max(350, nowMs - activeReceiveStartMs)
            appendLog(
                TransmissionLogItem(
                    txId: chunk.txId,
                    senderCallsign: chunk.senderCallsign,
                    selfTransmission: false,
                    durationMillis: durationMs,
                    timestampMillis: nowMs
                )
            )
            isReceiving = false
            receivingCallsign = ""
            remoteBusySpeakerId = ""
            remoteBusyCallsign = ""
            activeReceiveTxId = nil
        } else {
            let expectedTx = chunk.txId
            clearIdleReceiveTask = Task { [weak self] in
                try? await Task.sleep(nanoseconds: 1_500_000_000)
                guard !Task.isCancelled, let self else { return }
                if self.activeReceiveTxId == expectedTx {
                    self.isReceiving = false
                    self.receivingCallsign = ""
                    self.activeReceiveTxId = nil
                    self.recomputeDerivedState()
                }
            }
        }
        recomputeDerivedState()
    }

    private func applyPrefs(_ prefs: LocalWalkiePrefs) {
        isReady = !prefs.clientId.isEmpty
        isRegistered = prefs.isRegistered
        clientId = prefs.clientId
        fullName = prefs.fullName
        callsign = prefs.callsign.isEmpty ? "Radio" : prefs.callsign
        phoneNumber = prefs.phoneNumber
        unitOrCity = prefs.unitOrCity
        savedGroups = prefs.savedGroups
        activeGroup = prefs.savedGroups.first(where: { $0.channelCode == prefs.activeChannelCode })
        rogerBeepEnabled = prefs.rogerBeepEnabled
        speakerphoneEnabled = prefs.speakerphoneEnabled
        backgroundStandbyEnabled = prefs.backgroundStandbyEnabled

        let targetCode = activeGroup?.channelCode
        if isStarted && targetCode != tunedChannelCode {
            tunedChannelCode = targetCode
            remoteBusySpeakerId = ""
            remoteBusyCallsign = ""
            transport?.tuneGroup(activeGroup, callsign: callsign)
        }
        audioEngine.setBackgroundKeepAlive(isRegistered && backgroundStandbyEnabled && activeGroup != nil)
        recomputeDerivedState()
    }

    private func recomputeDerivedState() {
        if activeGroup == nil {
            radioStatus = .noChannel
        } else if connectionState != .connected {
            radioStatus = .offline
        } else if isTransmitting {
            radioStatus = .transmitting
        } else if isReceiving {
            radioStatus = .receiving
        } else if !remoteBusySpeakerId.isEmpty {
            radioStatus = .busy
        } else {
            radioStatus = .standby
        }

        if isTransmitting {
            activeSpeakerCallsign = callsign
        } else if isReceiving {
            activeSpeakerCallsign = receivingCallsign
        } else if !remoteBusySpeakerId.isEmpty {
            activeSpeakerCallsign = remoteBusyCallsign
        } else {
            activeSpeakerCallsign = ""
        }
    }

    private func appendLog(_ entry: TransmissionLogItem) {
        var updated = transmissionLogs.filter { $0.txId != entry.txId }
        updated.insert(entry, at: 0)
        transmissionLogs = Array(updated.prefix(20))
    }
}
