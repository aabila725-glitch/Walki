import Foundation
import XCTest
@testable import WalkieNet

final class WalkieNetTests: XCTestCase {
    func testTopicRoomIdMatchesAndroidVector() {
        XCTAssertEqual(ChannelCrypto.topicRoomId("ch01"), "e81fa44f4458e50fda1a")
        XCTAssertEqual(ChannelCrypto.topicRoomId("CH01"), "e81fa44f4458e50fda1a")
    }

    func testChannelCryptoRoundTrip() {
        let message = Data("WalkieNet Cross-Platform Test".utf8)
        let encrypted = ChannelCrypto.encrypt(channelCode: "ALFA01", plaintext: message)
        XCTAssertNotNil(encrypted)
        let decrypted = ChannelCrypto.decrypt(channelCode: "alfa01", packet: encrypted!)
        XCTAssertEqual(decrypted, message)
        XCTAssertNil(ChannelCrypto.decrypt(channelCode: "BETA02", packet: encrypted!))
    }

    func testImaAdpcmCodecRoundTrip() {
        var pcm = [Int16](repeating: 0, count: 1600)
        for i in 0..<pcm.count {
            let val = sin(Double(i) * 0.12) * 14000.0
            pcm[i] = Int16(val)
        }
        let encoded = ImaAdpcmCodec.encode(pcm)
        XCTAssertEqual(encoded.count, 4 + 800)
        let decoded = ImaAdpcmCodec.decode(encoded)
        XCTAssertEqual(decoded.count, pcm.count)
    }

    func testChannelCodeValidation() {
        XCTAssertEqual(LocalPrefsStore.normalizeChannelCode(" ab-12_cd "), "AB12CD")
        XCTAssertTrue(LocalPrefsStore.isValidChannelCode("ALFA01"))
        XCTAssertFalse(LocalPrefsStore.isValidChannelCode("A1"))
        XCTAssertTrue(BuiltInChannels.isBuiltIn("ch01"))
        XCTAssertFalse(BuiltInChannels.isBuiltIn("ALFA01"))
    }

    func testRegistrationValidation() {
        XCTAssertTrue(LocalPrefsStore.isValidFullName("Budi Santoso"))
        XCTAssertFalse(LocalPrefsStore.isValidFullName("A"))
        XCTAssertTrue(LocalPrefsStore.isValidCallsign("Elang-01"))
        XCTAssertFalse(LocalPrefsStore.isValidCallsign(" "))
        XCTAssertEqual(LocalPrefsStore.normalizePhoneNumber("+62 812-3456-7890"), "+6281234567890")
        XCTAssertTrue(LocalPrefsStore.isValidPhoneNumber("081234567890"))
        XCTAssertFalse(LocalPrefsStore.isValidPhoneNumber("12345"))
    }
}
