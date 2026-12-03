import Foundation
import UIKit
import UserNotifications

@MainActor
final class WalkieNotificationManager {
    static let shared = WalkieNotificationManager()
    private var lastNotifiedTxId: String?

    private init() {}

    func requestAuthorizationIfNeeded() {
        let center = UNUserNotificationCenter.current()
        center.getNotificationSettings { settings in
            guard settings.authorizationStatus == .notDetermined else { return }
            center.requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in }
        }
    }

    func notifyIncomingTransmissionIfBackground(senderCallsign: String, channelName: String, txId: String) {
        guard UIApplication.shared.applicationState != .active else { return }
        guard lastNotifiedTxId != txId else { return }
        lastNotifiedTxId = txId

        let content = UNMutableNotificationContent()
        content.title = "WalkieNet • \(channelName)"
        content.body = "\(senderCallsign) sedang mengirim suara"
        content.sound = nil

        let request = UNNotificationRequest(
            identifier: "walkie_tx_\(txId)",
            content: content,
            trigger: nil
        )
        UNUserNotificationCenter.current().add(request, withCompletionHandler: nil)
    }
}
