import Foundation

struct LocalWalkiePrefs: Equatable, Sendable {
    var isRegistered: Bool = false
    var clientId: String = ""
    var fullName: String = ""
    var callsign: String = ""
    var phoneNumber: String = ""
    var unitOrCity: String = ""
    var registeredAtMs: Int64 = 0
    var savedGroups: [SavedGroup] = []
    var activeChannelCode: String? = nil
    var rogerBeepEnabled: Bool = true
    var speakerphoneEnabled: Bool = true
    var backgroundStandbyEnabled: Bool = true
}

final class LocalPrefsStore {
    private enum Keys {
        static let isRegistered = "walkienet_is_registered"
        static let clientId = "walkienet_client_id"
        static let fullName = "walkienet_full_name"
        static let callsign = "walkienet_callsign"
        static let phoneNumber = "walkienet_phone_number"
        static let unitOrCity = "walkienet_unit_or_city"
        static let registeredAtMs = "walkienet_registered_at_ms"
        static let savedGroups = "walkienet_saved_channels_json"
        static let activeChannel = "walkienet_active_channel_code"
        static let rogerBeep = "walkienet_roger_beep_enabled"
        static let speakerphone = "walkienet_speakerphone_enabled"
        static let backgroundStandby = "walkienet_background_standby_enabled"
    }

    private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    func loadSnapshot() -> LocalWalkiePrefs {
        let customGroups = decodeGroups(defaults.string(forKey: Keys.savedGroups) ?? "")
            .filter { !BuiltInChannels.isBuiltIn($0.channelCode) }
        let merged = customGroups + BuiltInChannels.all

        let storedActive = defaults.string(forKey: Keys.activeChannel) ?? ""
        let activeCode = (!storedActive.isEmpty && merged.contains(where: { $0.channelCode == storedActive }))
            ? storedActive
            : BuiltInChannels.defaultCode

        let rogerBeep = defaults.object(forKey: Keys.rogerBeep) as? Bool ?? true
        let speakerphone = defaults.object(forKey: Keys.speakerphone) as? Bool ?? true
        let backgroundStandby = defaults.object(forKey: Keys.backgroundStandby) as? Bool ?? true

        return LocalWalkiePrefs(
            isRegistered: defaults.bool(forKey: Keys.isRegistered),
            clientId: defaults.string(forKey: Keys.clientId) ?? "",
            fullName: defaults.string(forKey: Keys.fullName) ?? "",
            callsign: defaults.string(forKey: Keys.callsign) ?? "",
            phoneNumber: defaults.string(forKey: Keys.phoneNumber) ?? "",
            unitOrCity: defaults.string(forKey: Keys.unitOrCity) ?? "",
            registeredAtMs: (defaults.object(forKey: Keys.registeredAtMs) as? NSNumber)?.int64Value ?? 0,
            savedGroups: merged,
            activeChannelCode: activeCode,
            rogerBeepEnabled: rogerBeep,
            speakerphoneEnabled: speakerphone,
            backgroundStandbyEnabled: backgroundStandby
        )
    }

    @discardableResult
    func ensureInitialized() -> LocalWalkiePrefs {
        var current = loadSnapshot()
        let rawActive = defaults.string(forKey: Keys.activeChannel) ?? ""
        let needsId = current.clientId.isEmpty
        let needsActive = rawActive.isEmpty

        if !needsId && !needsActive {
            return current
        }

        let newId = current.clientId.isEmpty
            ? "wn_\(String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(10)))"
            : current.clientId
        let active = current.activeChannelCode ?? BuiltInChannels.defaultCode

        defaults.set(newId, forKey: Keys.clientId)
        if rawActive.isEmpty {
            defaults.set(active, forKey: Keys.activeChannel)
        }

        current.clientId = newId
        current.activeChannelCode = active
        return current
    }

    @discardableResult
    func completeRegistration(
        fullName: String,
        callsign: String,
        phoneNumber: String,
        unitOrCity: String
    ) -> LocalWalkiePrefs {
        let cleanName = String(fullName.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40))
        let cleanCallsign = String(callsign.trimmingCharacters(in: .whitespacesAndNewlines).prefix(24))
        let cleanPhone = String(Self.normalizePhoneNumber(phoneNumber).prefix(16))
        let cleanUnit = String(unitOrCity.trimmingCharacters(in: .whitespacesAndNewlines).prefix(32))
        guard Self.isValidFullName(cleanName),
              Self.isValidCallsign(cleanCallsign),
              Self.isValidPhoneNumber(cleanPhone) else {
            return loadSnapshot()
        }

        if (defaults.string(forKey: Keys.clientId) ?? "").isEmpty {
            let newId = "wn_\(String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(10)))"
            defaults.set(newId, forKey: Keys.clientId)
        }
        defaults.set(true, forKey: Keys.isRegistered)
        defaults.set(cleanName, forKey: Keys.fullName)
        defaults.set(cleanCallsign, forKey: Keys.callsign)
        defaults.set(cleanPhone, forKey: Keys.phoneNumber)
        defaults.set(cleanUnit, forKey: Keys.unitOrCity)
        if defaults.object(forKey: Keys.registeredAtMs) == nil {
            defaults.set(Int64(Date().timeIntervalSince1970 * 1000), forKey: Keys.registeredAtMs)
        }
        if (defaults.string(forKey: Keys.activeChannel) ?? "").isEmpty {
            defaults.set(BuiltInChannels.defaultCode, forKey: Keys.activeChannel)
        }
        return loadSnapshot()
    }

    @discardableResult
    func resetRegistration() -> LocalWalkiePrefs {
        defaults.set(false, forKey: Keys.isRegistered)
        return loadSnapshot()
    }

    func setCallsign(_ callsign: String) -> LocalWalkiePrefs {
        let clean = String(callsign.trimmingCharacters(in: .whitespacesAndNewlines).prefix(24))
        guard clean.count >= 2 else { return loadSnapshot() }
        defaults.set(clean, forKey: Keys.callsign)
        return loadSnapshot()
    }

    func upsertAndSelectGroup(_ group: SavedGroup) -> LocalWalkiePrefs {
        if !BuiltInChannels.isBuiltIn(group.channelCode) {
            var customList = decodeGroups(defaults.string(forKey: Keys.savedGroups) ?? "")
                .filter { $0.channelCode != group.channelCode && !BuiltInChannels.isBuiltIn($0.channelCode) }
            var normalizedGroup = group
            normalizedGroup.builtInChannel = false
            customList.insert(normalizedGroup, at: 0)
            defaults.set(encodeGroups(Array(customList.prefix(30))), forKey: Keys.savedGroups)
        }
        defaults.set(group.channelCode, forKey: Keys.activeChannel)
        return loadSnapshot()
    }

    func updateGroupMetadata(_ group: SavedGroup) -> LocalWalkiePrefs {
        guard !BuiltInChannels.isBuiltIn(group.channelCode) else { return loadSnapshot() }
        let currentList = decodeGroups(defaults.string(forKey: Keys.savedGroups) ?? "")
        guard currentList.contains(where: { $0.channelCode == group.channelCode }) else {
            return loadSnapshot()
        }
        let updated = currentList.map { existing -> SavedGroup in
            if existing.channelCode == group.channelCode {
                var copy = existing
                copy.name = group.name
                copy.creatorId = group.creatorId.isEmpty ? existing.creatorId : group.creatorId
                copy.creatorCallsign = group.creatorCallsign.isEmpty ? existing.creatorCallsign : group.creatorCallsign
                copy.publicGroup = group.publicGroup
                return copy
            }
            return existing
        }
        defaults.set(encodeGroups(updated), forKey: Keys.savedGroups)
        return loadSnapshot()
    }

    func selectActiveGroup(_ channelCode: String?) -> LocalWalkiePrefs {
        if let code = channelCode, !code.isEmpty {
            defaults.set(code, forKey: Keys.activeChannel)
        } else {
            defaults.set(BuiltInChannels.defaultCode, forKey: Keys.activeChannel)
        }
        return loadSnapshot()
    }

    func removeGroup(_ channelCode: String) -> LocalWalkiePrefs {
        guard !BuiltInChannels.isBuiltIn(channelCode) else { return loadSnapshot() }
        let updated = decodeGroups(defaults.string(forKey: Keys.savedGroups) ?? "")
            .filter { $0.channelCode != channelCode && !BuiltInChannels.isBuiltIn($0.channelCode) }
        defaults.set(encodeGroups(updated), forKey: Keys.savedGroups)
        if defaults.string(forKey: Keys.activeChannel) == channelCode {
            defaults.set(updated.first?.channelCode ?? BuiltInChannels.defaultCode, forKey: Keys.activeChannel)
        }
        return loadSnapshot()
    }

    func setRogerBeep(_ enabled: Bool) -> LocalWalkiePrefs {
        defaults.set(enabled, forKey: Keys.rogerBeep)
        return loadSnapshot()
    }

    func setSpeakerphone(_ enabled: Bool) -> LocalWalkiePrefs {
        defaults.set(enabled, forKey: Keys.speakerphone)
        return loadSnapshot()
    }

    func setBackgroundStandby(_ enabled: Bool) -> LocalWalkiePrefs {
        defaults.set(enabled, forKey: Keys.backgroundStandby)
        return loadSnapshot()
    }

    private func encodeGroups(_ groups: [SavedGroup]) -> String {
        let arr: [[String: Any]] = groups.map { g in
            [
                "code": g.channelCode,
                "name": g.name,
                "creatorId": g.creatorId,
                "creatorCallsign": g.creatorCallsign,
                "publicGroup": g.publicGroup,
                "createdAtMs": g.createdAtMs
            ]
        }
        guard let data = try? JSONSerialization.data(withJSONObject: arr),
              let str = String(data: data, encoding: .utf8) else {
            return "[]"
        }
        return str
    }

    private func decodeGroups(_ json: String) -> [SavedGroup] {
        guard !json.isEmpty,
              let data = json.data(using: .utf8),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            return []
        }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        return arr.compactMap { obj in
            guard let code = obj["code"] as? String, !code.isEmpty else { return nil }
            let rawName = (obj["name"] as? String) ?? ""
            let name = rawName.isEmpty ? "Grup \(code)" : rawName
            let createdAt = (obj["createdAtMs"] as? NSNumber)?.int64Value ?? nowMs
            return SavedGroup(
                channelCode: code,
                name: name,
                creatorId: (obj["creatorId"] as? String) ?? "",
                creatorCallsign: (obj["creatorCallsign"] as? String) ?? "",
                publicGroup: (obj["publicGroup"] as? Bool) ?? false,
                builtInChannel: BuiltInChannels.isBuiltIn(code),
                createdAtMs: createdAt
            )
        }
    }

    static func normalizeChannelCode(_ raw: String) -> String {
        let filtered = raw.uppercased().unicodeScalars.filter {
            ($0.value >= 65 && $0.value <= 90) || ($0.value >= 48 && $0.value <= 57)
        }
        return String(String.UnicodeScalarView(filtered).prefix(12))
    }

    static func isValidChannelCode(_ code: String) -> Bool {
        guard (4...12).contains(code.count) else { return false }
        return code.unicodeScalars.allSatisfy {
            ($0.value >= 65 && $0.value <= 90) || ($0.value >= 48 && $0.value <= 57)
        }
    }

    static func isValidFullName(_ raw: String) -> Bool {
        let len = raw.trimmingCharacters(in: .whitespacesAndNewlines).count
        return (2...40).contains(len)
    }

    static func isValidCallsign(_ raw: String) -> Bool {
        let len = raw.trimmingCharacters(in: .whitespacesAndNewlines).count
        return (2...24).contains(len)
    }

    static func normalizePhoneNumber(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let hasPlus = trimmed.hasPrefix("+")
        let digits = String(trimmed.unicodeScalars.filter { $0.value >= 48 && $0.value <= 57 })
        return (hasPlus && !digits.isEmpty) ? "+\(digits)" : digits
    }

    static func isValidPhoneNumber(_ raw: String) -> Bool {
        let digitCount = raw.unicodeScalars.filter { $0.value >= 48 && $0.value <= 57 }.count
        return (9...15).contains(digitCount)
    }

    static func generateChannelCode() -> String {
        let chars = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
        return String((0..<6).map { _ in chars.randomElement()! })
    }
}
