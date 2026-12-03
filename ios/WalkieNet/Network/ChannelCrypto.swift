import CryptoKit
import Foundation

/// Derives opaque room topic IDs and AES-256-GCM symmetric keys matching Android's ChannelCrypto.kt
/// so iOS and Android devices communicate seamlessly on the same channel or group.
enum ChannelCrypto {
    private static let ivLength = 12
    private static let tagLength = 16

    static func topicRoomId(_ channelCode: String) -> String {
        let input = Data("WalkieNetTopic:v1:\(channelCode.uppercased())".utf8)
        let digest = SHA256.hash(data: input)
        return digest.prefix(10).map { String(format: "%02x", $0) }.joined()
    }

    private static func deriveKey(_ channelCode: String) -> SymmetricKey {
        let input = Data("WalkieNetKey:v1:\(channelCode.uppercased())".utf8)
        let digest = SHA256.hash(data: input)
        return SymmetricKey(data: Data(digest))
    }

    static func encrypt(channelCode: String, plaintext: Data) -> Data? {
        do {
            let key = deriveKey(channelCode)
            let sealed = try AES.GCM.seal(plaintext, using: key, nonce: AES.GCM.Nonce())
            return sealed.combined
        } catch {
            return nil
        }
    }

    static func decrypt(channelCode: String, packet: Data) -> Data? {
        guard packet.count > ivLength + tagLength else { return nil }
        do {
            let key = deriveKey(channelCode)
            let box = try AES.GCM.SealedBox(combined: packet)
            return try AES.GCM.open(box, using: key)
        } catch {
            return nil
        }
    }
}
