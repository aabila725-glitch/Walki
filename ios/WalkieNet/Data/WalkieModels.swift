import Foundation

struct SavedGroup: Codable, Identifiable, Equatable, Hashable, Sendable {
    var id: String { channelCode }
    let channelCode: String
    var name: String
    var creatorId: String
    var creatorCallsign: String
    var publicGroup: Bool
    var builtInChannel: Bool
    var createdAtMs: Int64

    init(
        channelCode: String,
        name: String,
        creatorId: String = "",
        creatorCallsign: String = "",
        publicGroup: Bool = false,
        builtInChannel: Bool = false,
        createdAtMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.channelCode = channelCode
        self.name = name
        self.creatorId = creatorId
        self.creatorCallsign = creatorCallsign
        self.publicGroup = publicGroup
        self.builtInChannel = builtInChannel
        self.createdAtMs = createdAtMs
    }
}

enum BuiltInChannels {
    static let defaultCode = "CH01"

    static let all: [SavedGroup] = [
        SavedGroup(channelCode: "CH01", name: "Channel 1 • Umum", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0),
        SavedGroup(channelCode: "CH02", name: "Channel 2 • Tim A", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0),
        SavedGroup(channelCode: "CH03", name: "Channel 3 • Tim B", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0),
        SavedGroup(channelCode: "CH04", name: "Channel 4 • Touring", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0),
        SavedGroup(channelCode: "CH05", name: "Channel 5 • Konvoi", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0),
        SavedGroup(channelCode: "CH06", name: "Channel 6 • Lapangan", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0),
        SavedGroup(channelCode: "CH07", name: "Channel 7 • Keluarga", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0),
        SavedGroup(channelCode: "CH08", name: "Channel 8 • Komunitas", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0),
        SavedGroup(channelCode: "CH09", name: "Channel 9 • Siaga", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0),
        SavedGroup(channelCode: "CH10", name: "Channel 10 • Darurat", creatorId: "system", creatorCallsign: "Publik", publicGroup: true, builtInChannel: true, createdAtMs: 0)
    ]

    private static let codeSet: Set<String> = Set(all.map { $0.channelCode })

    static func isBuiltIn(_ channelCode: String) -> Bool {
        codeSet.contains(channelCode.uppercased())
    }
}

struct PublicGroupSummary: Identifiable, Equatable, Sendable {
    var id: String { channelCode }
    let channelCode: String
    let name: String
    let creatorCallsign: String
    let memberCount: Int
    let updatedAtMs: Int64
}

struct ChannelMember: Identifiable, Equatable, Sendable {
    var id: String { clientId }
    let clientId: String
    let callsign: String
    let online: Bool
    let admin: Bool
    let lastSeenMs: Int64
}

struct IncomingAudioChunk: Sendable {
    let senderId: String
    let senderCallsign: String
    let txId: String
    let seq: Int64
    let finalChunk: Bool
    let adpcmBytes: Data
}

struct TransmissionLogItem: Identifiable, Equatable, Sendable {
    var id: String { txId }
    let txId: String
    let senderCallsign: String
    let selfTransmission: Bool
    let durationMillis: Int64
    let timestampMillis: Int64
}

enum BrokerConnectionState: String, Sendable {
    case disconnected
    case connecting
    case connected
}

enum RadioStatus: String, Sendable {
    case noChannel
    case offline
    case standby
    case transmitting
    case receiving
    case busy
}
