import Foundation

struct PttFloorEvent: Sendable {
    let senderId: String
    let callsign: String
    let txId: String
    let acquired: Bool
}

@MainActor
final class WalkieInternetTransport {
    private static let directoryPrefix = "walkienet/v1/directory"

    private let clientId: String
    private let mqtt: MqttWalkieClient

    var onConnectionStateChanged: (@MainActor (BrokerConnectionState, String) -> Void)?
    var onGroupMembersChanged: (@MainActor ([ChannelMember]) -> Void)?
    var onPublicGroupsChanged: (@MainActor ([PublicGroupSummary]) -> Void)?
    var onGroupMetadataUpdated: (@MainActor (SavedGroup) -> Void)?
    var onGroupDissolved: (@MainActor (String) -> Void)?
    var onPttEvent: (@MainActor (PttFloorEvent) -> Void)?
    var onIncomingAudio: (@MainActor (IncomingAudioChunk) -> Void)?

    private(set) var connectionState: BrokerConnectionState = .disconnected
    private var groupMembers: [ChannelMember] = []
    private var publicGroupMap: [String: PublicGroupSummary] = [:]
    private var pendingLookups: [String: (continuation: CheckedContinuation<SavedGroup?, Never>, infoTopic: String, alreadyTuned: Bool)] = [:]

    private var currentGroup: SavedGroup?
    private var currentRoomTopicPrefix: String?
    private var currentCallsign: String = "Radio"

    private var heartbeatTask: Task<Void, Never>?
    private var presenceRefresherTask: Task<Void, Never>?

    init(clientId: String) {
        self.clientId = clientId
        self.mqtt = MqttWalkieClient(clientId: clientId)

        mqtt.onConnectionStateChanged = { [weak self] state, label in
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.connectionState = state
                self.onConnectionStateChanged?(state, label)
            }
        }

        mqtt.onMessageReceived = { [weak self] msg in
            Task { @MainActor [weak self] in
                self?.handleMessage(msg)
            }
        }
    }

    func start() {
        mqtt.start()
        mqtt.subscribe("\(Self.directoryPrefix)/+")
        startPresenceRefresher()
    }

    func reconnect() {
        mqtt.reconnectNow()
    }

    func stop() {
        heartbeatTask?.cancel()
        heartbeatTask = nil
        presenceRefresherTask?.cancel()
        presenceRefresherTask = nil
        mqtt.stop()
    }

    func tuneGroup(_ group: SavedGroup?, callsign: String) {
        currentCallsign = callsign
        let prevPrefix = currentRoomTopicPrefix
        let prevGroup = currentGroup

        if let prevGroup, let prevPrefix, prevGroup.channelCode != group?.channelCode {
            publishPresence(
                channelCode: prevGroup.channelCode,
                prefix: prevPrefix,
                callsign: callsign,
                online: false,
                admin: !prevGroup.builtInChannel && prevGroup.creatorId == clientId
            )
            mqtt.unsubscribe("\(prevPrefix)/#")
        }

        groupMembers = []
        onGroupMembersChanged?([])
        currentGroup = group

        guard let group else {
            currentRoomTopicPrefix = nil
            mqtt.setLastWill(topic: nil, payload: nil, retain: false)
            heartbeatTask?.cancel()
            heartbeatTask = nil
            return
        }

        let code = group.channelCode
        let isAdmin = !group.builtInChannel && group.creatorId == clientId
        let roomId = ChannelCrypto.topicRoomId(code)
        let prefix = "walkienet/v1/r/\(roomId)"
        currentRoomTopicPrefix = prefix

        if let lwtPayload = buildPresencePayload(clientId, callsign: callsign, online: false, admin: isAdmin),
           let encryptedLwt = ChannelCrypto.encrypt(channelCode: code, plaintext: lwtPayload) {
            mqtt.setLastWill(topic: "\(prefix)/presence/\(clientId)", payload: encryptedLwt, retain: true)
        }

        mqtt.subscribe("\(prefix)/#")
        publishPresence(channelCode: code, prefix: prefix, callsign: callsign, online: true, admin: isAdmin)

        if isAdmin {
            publishGroupMetadata(group)
        }

        heartbeatTask?.cancel()
        heartbeatTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 10_000_000_000)
                guard !Task.isCancelled, let self else { break }
                if let active = self.currentGroup, let pfx = self.currentRoomTopicPrefix {
                    self.publishPresence(
                        channelCode: active.channelCode,
                        prefix: pfx,
                        callsign: self.currentCallsign,
                        online: true,
                        admin: !active.builtInChannel && active.creatorId == self.clientId
                    )
                }
            }
        }
    }

    func publishGroupMetadata(_ group: SavedGroup) {
        guard !group.builtInChannel else { return }
        let code = group.channelCode
        let roomId = ChannelCrypto.topicRoomId(code)
        let infoTopic = "walkienet/v1/r/\(roomId)/info"

        let dict: [String: Any] = [
            "code": code,
            "name": group.name,
            "creatorId": group.creatorId,
            "creatorCallsign": group.creatorCallsign,
            "publicGroup": group.publicGroup,
            "createdAtMs": group.createdAtMs,
            "dissolved": false
        ]
        if let jsonData = try? JSONSerialization.data(withJSONObject: dict),
           let encrypted = ChannelCrypto.encrypt(channelCode: code, plaintext: jsonData) {
            mqtt.publish(topic: infoTopic, payload: encrypted, retained: true)
        }

        if group.publicGroup {
            let count = max(1, groupMembers.filter { $0.online }.count)
            publishPublicDirectoryEntry(group, memberCount: count)
        } else {
            removePublicDirectoryEntry(channelCode: code)
        }
    }

    func lookupGroupInfo(rawCode: String, timeoutSec: TimeInterval = 2.2) async -> SavedGroup? {
        guard connectionState == .connected else { return nil }
        let code = rawCode.uppercased()
        let roomId = ChannelCrypto.topicRoomId(code)
        let infoTopic = "walkienet/v1/r/\(roomId)/info"
        let alreadyTuned = currentGroup?.channelCode == code

        // Cancel any superseded lookup for the same code cleanly
        resolvePendingLookup(code: code, result: nil)

        return await withCheckedContinuation { continuation in
            pendingLookups[code] = (continuation, infoTopic, alreadyTuned)
            if !alreadyTuned {
                mqtt.subscribe(infoTopic)
            }

            Task { @MainActor [weak self] in
                try? await Task.sleep(nanoseconds: UInt64(timeoutSec * 1_000_000_000))
                self?.resolvePendingLookup(code: code, result: nil)
            }
        }
    }

    private func resolvePendingLookup(code: String, result: SavedGroup?) {
        guard let pending = pendingLookups.removeValue(forKey: code) else { return }
        if !pending.alreadyTuned {
            mqtt.unsubscribe(pending.infoTopic)
        }
        pending.continuation.resume(returning: result)
    }

    func leaveGroup(_ group: SavedGroup) {
        let roomId = ChannelCrypto.topicRoomId(group.channelCode)
        let presenceTopic = "walkienet/v1/r/\(roomId)/presence/\(clientId)"
        mqtt.publish(topic: presenceTopic, payload: Data(), retained: true)
    }

    func dissolveGroup(_ group: SavedGroup) {
        let code = group.channelCode
        let roomId = ChannelCrypto.topicRoomId(code)
        let infoTopic = "walkienet/v1/r/\(roomId)/info"
        let dict: [String: Any] = [
            "code": code,
            "name": group.name,
            "creatorId": group.creatorId,
            "dissolved": true
        ]
        if let jsonData = try? JSONSerialization.data(withJSONObject: dict),
           let encrypted = ChannelCrypto.encrypt(channelCode: code, plaintext: jsonData) {
            mqtt.publish(topic: infoTopic, payload: encrypted, retained: true)
        }
        removePublicDirectoryEntry(channelCode: code)
        leaveGroup(group)
    }

    func updateCallsign(_ callsign: String) {
        currentCallsign = callsign
        guard let active = currentGroup, let prefix = currentRoomTopicPrefix else { return }
        publishPresence(
            channelCode: active.channelCode,
            prefix: prefix,
            callsign: callsign,
            online: true,
            admin: !active.builtInChannel && active.creatorId == clientId
        )
    }

    func sendPttSignal(channelCode: String, callsign: String, txId: String, acquired: Bool) {
        guard let prefix = currentRoomTopicPrefix else { return }
        let dict: [String: Any] = [
            "type": acquired ? "ACQUIRE" : "RELEASE",
            "senderId": clientId,
            "callsign": callsign,
            "txId": txId,
            "ts": Int64(Date().timeIntervalSince1970 * 1000)
        ]
        if let jsonData = try? JSONSerialization.data(withJSONObject: dict),
           let encrypted = ChannelCrypto.encrypt(channelCode: channelCode, plaintext: jsonData) {
            mqtt.publish(topic: "\(prefix)/ptt", payload: encrypted)
        }
    }

    func sendAudioFrame(
        channelCode: String,
        callsign: String,
        txId: String,
        seq: Int64,
        finalChunk: Bool,
        adpcmBytes: Data
    ) {
        guard let prefix = currentRoomTopicPrefix else { return }
        let meta: [String: Any] = [
            "s": clientId,
            "c": callsign,
            "t": txId,
            "q": seq,
            "f": finalChunk
        ]
        guard let metaData = try? JSONSerialization.data(withJSONObject: meta) else { return }

        var frame = Data(capacity: 2 + metaData.count + adpcmBytes.count)
        frame.append(UInt8((metaData.count >> 8) & 0xFF))
        frame.append(UInt8(metaData.count & 0xFF))
        frame.append(metaData)
        if !adpcmBytes.isEmpty {
            frame.append(adpcmBytes)
        }

        if let encrypted = ChannelCrypto.encrypt(channelCode: channelCode, plaintext: frame) {
            mqtt.publish(topic: "\(prefix)/audio", payload: encrypted)
        }
    }

    private func publishPublicDirectoryEntry(_ group: SavedGroup, memberCount: Int) {
        let roomId = ChannelCrypto.topicRoomId(group.channelCode)
        let dict: [String: Any] = [
            "code": group.channelCode,
            "name": group.name,
            "creatorCallsign": group.creatorCallsign,
            "memberCount": memberCount,
            "updatedAtMs": Int64(Date().timeIntervalSince1970 * 1000)
        ]
        if let jsonData = try? JSONSerialization.data(withJSONObject: dict) {
            mqtt.publish(topic: "\(Self.directoryPrefix)/\(roomId)", payload: jsonData, retained: true)
        }
    }

    private func removePublicDirectoryEntry(channelCode: String) {
        let roomId = ChannelCrypto.topicRoomId(channelCode)
        mqtt.publish(topic: "\(Self.directoryPrefix)/\(roomId)", payload: Data(), retained: true)
    }

    private func publishPresence(channelCode: String, prefix: String, callsign: String, online: Bool, admin: Bool) {
        guard let payload = buildPresencePayload(clientId, callsign: callsign, online: online, admin: admin),
              let encrypted = ChannelCrypto.encrypt(channelCode: channelCode, plaintext: payload) else {
            return
        }
        mqtt.publish(topic: "\(prefix)/presence/\(clientId)", payload: encrypted, retained: true)
    }

    private func buildPresencePayload(_ id: String, callsign: String, online: Bool, admin: Bool) -> Data? {
        let dict: [String: Any] = [
            "id": id,
            "callsign": callsign,
            "online": online,
            "admin": admin,
            "ts": Int64(Date().timeIntervalSince1970 * 1000)
        ]
        return try? JSONSerialization.data(withJSONObject: dict)
    }

    private func handleMessage(_ msg: MqttMessage) {
        if msg.topic.hasPrefix("\(Self.directoryPrefix)/") {
            handleDirectoryMessage(topic: msg.topic, payload: msg.payload)
            return
        }

        if msg.topic.hasSuffix("/info"), !pendingLookups.isEmpty {
            let matchingCodes = Array(pendingLookups.keys)
            for lookupCode in matchingCodes {
                let expectedTopic = "walkienet/v1/r/\(ChannelCrypto.topicRoomId(lookupCode))/info"
                if msg.topic == expectedTopic && !msg.payload.isEmpty {
                    let decrypted = ChannelCrypto.decrypt(channelCode: lookupCode, packet: msg.payload)
                    let parsed = decrypted.flatMap { parseGroupInfo($0) }
                    resolvePendingLookup(code: lookupCode, result: parsed)
                }
            }
        }

        guard let active = currentGroup,
              let prefix = currentRoomTopicPrefix,
              msg.topic.hasPrefix("\(prefix)/") else {
            return
        }

        let subtopic = String(msg.topic.dropFirst(prefix.count + 1))

        if subtopic.hasPrefix("presence/"), msg.payload.isEmpty {
            let leftId = String(subtopic.dropFirst("presence/".count))
            groupMembers.removeAll { $0.clientId == leftId }
            onGroupMembersChanged?(groupMembers)
            return
        }

        guard !msg.payload.isEmpty,
              let decrypted = ChannelCrypto.decrypt(channelCode: active.channelCode, packet: msg.payload) else {
            return
        }

        if subtopic == "audio" {
            handleIncomingAudio(decrypted)
        } else if subtopic == "ptt" {
            handleIncomingPtt(decrypted)
        } else if subtopic == "info" {
            handleIncomingGroupInfo(channelCode: active.channelCode, data: decrypted)
        } else if subtopic.hasPrefix("presence/") {
            handleIncomingPresence(decrypted)
        }
    }

    private func handleDirectoryMessage(topic: String, payload: Data) {
        let roomId = String(topic.dropFirst(Self.directoryPrefix.count + 1))
        if payload.isEmpty {
            publicGroupMap.removeValue(forKey: roomId)
        } else if let obj = try? JSONSerialization.jsonObject(with: payload) as? [String: Any],
                  let code = obj["code"] as? String, !code.isEmpty,
                  let name = obj["name"] as? String, !name.isEmpty {
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            publicGroupMap[roomId] = PublicGroupSummary(
                channelCode: code,
                name: name,
                creatorCallsign: (obj["creatorCallsign"] as? String) ?? "Admin",
                memberCount: (obj["memberCount"] as? NSNumber)?.intValue ?? 1,
                updatedAtMs: (obj["updatedAtMs"] as? NSNumber)?.int64Value ?? nowMs
            )
        }
        let sorted = Array(publicGroupMap.values.sorted { $0.updatedAtMs > $1.updatedAtMs }.prefix(30))
        onPublicGroupsChanged?(sorted)
    }

    private func parseGroupInfo(_ data: Data) -> SavedGroup? {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        if (obj["dissolved"] as? Bool) == true { return nil }
        guard let code = obj["code"] as? String, !code.isEmpty,
              let name = obj["name"] as? String, !name.isEmpty else {
            return nil
        }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        return SavedGroup(
            channelCode: code,
            name: name,
            creatorId: (obj["creatorId"] as? String) ?? "",
            creatorCallsign: (obj["creatorCallsign"] as? String) ?? "",
            publicGroup: (obj["publicGroup"] as? Bool) ?? false,
            builtInChannel: BuiltInChannels.isBuiltIn(code),
            createdAtMs: (obj["createdAtMs"] as? NSNumber)?.int64Value ?? nowMs
        )
    }

    private func handleIncomingGroupInfo(channelCode: String, data: Data) {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return }
        if (obj["dissolved"] as? Bool) == true {
            onGroupDissolved?(channelCode)
            return
        }
        if let updated = parseGroupInfo(data) {
            onGroupMetadataUpdated?(updated)
        }
    }

    private func handleIncomingAudio(_ frame: Data) {
        let bytes = [UInt8](frame)
        guard bytes.count >= 2 else { return }
        let metaLen = (Int(bytes[0]) << 8) | Int(bytes[1])
        guard metaLen > 0, 2 + metaLen <= bytes.count else { return }

        let metaData = Data(bytes[2..<(2 + metaLen)])
        guard let obj = try? JSONSerialization.jsonObject(with: metaData) as? [String: Any],
              let senderId = obj["s"] as? String, !senderId.isEmpty, senderId != clientId else {
            return
        }
        let callsign = (obj["c"] as? String) ?? "Operator"
        let txId = (obj["t"] as? String) ?? ""
        let seq = (obj["q"] as? NSNumber)?.int64Value ?? 0
        let finalChunk = (obj["f"] as? Bool) ?? false
        let audioBytes = (2 + metaLen < bytes.count) ? Data(bytes[(2 + metaLen)..<bytes.count]) : Data()

        onIncomingAudio?(
            IncomingAudioChunk(
                senderId: senderId,
                senderCallsign: callsign,
                txId: txId,
                seq: seq,
                finalChunk: finalChunk,
                adpcmBytes: audioBytes
            )
        )
    }

    private func handleIncomingPtt(_ data: Data) {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let senderId = obj["senderId"] as? String, !senderId.isEmpty, senderId != clientId else {
            return
        }
        let type = (obj["type"] as? String) ?? ""
        let callsign = (obj["callsign"] as? String) ?? "Operator"
        let txId = (obj["txId"] as? String) ?? ""
        onPttEvent?(
            PttFloorEvent(
                senderId: senderId,
                callsign: callsign,
                txId: txId,
                acquired: type == "ACQUIRE"
            )
        )
    }

    private func handleIncomingPresence(_ data: Data) {
        guard let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let id = obj["id"] as? String, !id.isEmpty else {
            return
        }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let callsign = (obj["callsign"] as? String) ?? "Operator"
        let online = (obj["online"] as? Bool) ?? true
        let admin = (obj["admin"] as? Bool) ?? false
        let ts = (obj["ts"] as? NSNumber)?.int64Value ?? nowMs

        groupMembers.removeAll { $0.clientId == id }
        groupMembers.append(
            ChannelMember(
                clientId: id,
                callsign: callsign,
                online: online,
                admin: admin,
                lastSeenMs: online ? nowMs : ts
            )
        )
        groupMembers.sort { a, b in
            if a.online != b.online { return a.online && !b.online }
            if a.admin != b.admin { return a.admin && !b.admin }
            return a.callsign.localizedCaseInsensitiveCompare(b.callsign) == .orderedAscending
        }
        onGroupMembersChanged?(groupMembers)
    }

    private func startPresenceRefresher() {
        presenceRefresherTask?.cancel()
        presenceRefresherTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 10_000_000_000)
                guard !Task.isCancelled, let self else { break }
                let cutoff = Int64(Date().timeIntervalSince1970 * 1000) - 28_000
                var changed = false
                let updated = self.groupMembers.map { member -> ChannelMember in
                    if member.online && member.clientId != self.clientId && member.lastSeenMs < cutoff {
                        changed = true
                        return ChannelMember(
                            clientId: member.clientId,
                            callsign: member.callsign,
                            online: false,
                            admin: member.admin,
                            lastSeenMs: member.lastSeenMs
                        )
                    }
                    return member
                }
                if changed {
                    self.groupMembers = updated
                    self.onGroupMembersChanged?(updated)
                }
            }
        }
    }
}
