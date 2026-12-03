import Foundation
import Network

struct BrokerEndpoint: Sendable {
    let host: String
    let port: UInt16
    let useTls: Bool
    let label: String
}

struct MqttMessage: Sendable {
    let topic: String
    let payload: Data
}

/// Lightweight, zero-dependency MQTT 3.1.1 TCP/TLS client built on Apple Network.framework
/// wire-compatible with Android's MqttWalkieClient.kt.
final class MqttWalkieClient: @unchecked Sendable {
    static let defaultBrokers: [BrokerEndpoint] = [
        BrokerEndpoint(host: "broker.hivemq.com", port: 8883, useTls: true, label: "HiveMQ TLS"),
        BrokerEndpoint(host: "broker.hivemq.com", port: 1883, useTls: false, label: "HiveMQ TCP"),
        BrokerEndpoint(host: "broker.emqx.io", port: 8883, useTls: true, label: "EMQX TLS"),
        BrokerEndpoint(host: "broker.emqx.io", port: 1883, useTls: false, label: "EMQX TCP")
    ]

    private static let keepAliveSec: UInt16 = 25
    private static let pingIntervalSec: TimeInterval = 15.0
    private static let connectTimeoutSec: TimeInterval = 8.0

    var onConnectionStateChanged: ((BrokerConnectionState, String) -> Void)?
    var onMessageReceived: ((MqttMessage) -> Void)?

    private let clientId: String
    private let queue = DispatchQueue(label: "com.walkienet.mqtt", qos: .userInitiated)

    private var isRunning = false
    private var brokerIndex = 0
    private var retryDelaySec: TimeInterval = 1.0
    private var currentEndpointLabel = ""
    private var connectionState: BrokerConnectionState = .disconnected

    private var connection: NWConnection?
    private var receiveBuffer = Data()
    private var awaitingConnAck = false
    private var connectTimeoutWork: DispatchWorkItem?
    private var reconnectWork: DispatchWorkItem?
    private var keepAliveTimer: DispatchSourceTimer?

    private var packetIdCounter: UInt16 = 1
    private var subscribedTopics: [String] = []
    private var willTopic: String?
    private var willPayload: Data?
    private var willRetain: Bool = false

    init(clientId: String) {
        self.clientId = clientId
    }

    func setLastWill(topic: String?, payload: Data?, retain: Bool = false) {
        queue.async { [weak self] in
            self?.willTopic = topic
            self?.willPayload = payload
            self?.willRetain = retain
        }
    }

    func start() {
        queue.async { [weak self] in
            guard let self, !self.isRunning else { return }
            self.isRunning = true
            self.brokerIndex = 0
            self.retryDelaySec = 1.0
            self.connectNextBroker()
        }
    }

    func reconnectNow() {
        queue.async { [weak self] in
            guard let self else { return }
            self.teardownConnection()
            self.isRunning = true
            self.brokerIndex = 0
            self.retryDelaySec = 1.0
            self.connectNextBroker()
        }
    }

    func stop() {
        queue.async { [weak self] in
            guard let self else { return }
            self.isRunning = false
            self.reconnectWork?.cancel()
            self.reconnectWork = nil
            self.teardownConnection()
            self.updateState(.disconnected, label: self.currentEndpointLabel)
        }
    }

    func subscribe(_ topicFilter: String) {
        queue.async { [weak self] in
            guard let self else { return }
            if !self.subscribedTopics.contains(topicFilter) {
                self.subscribedTopics.append(topicFilter)
            }
            if self.connectionState == .connected {
                self.sendSubscribePacket([topicFilter])
            }
        }
    }

    func unsubscribe(_ topicFilter: String) {
        queue.async { [weak self] in
            guard let self else { return }
            self.subscribedTopics.removeAll { $0 == topicFilter }
            if self.connectionState == .connected {
                self.sendUnsubscribePacket([topicFilter])
            }
        }
    }

    func publish(topic: String, payload: Data, retained: Bool = false) {
        queue.async { [weak self] in
            guard let self, self.connectionState == .connected, let conn = self.connection else { return }
            let packet = self.buildPublishPacket(topic: topic, payload: payload, retained: retained)
            conn.send(content: packet, completion: .contentProcessed { _ in })
        }
    }

    private func connectNextBroker() {
        guard isRunning else { return }
        reconnectWork?.cancel()
        reconnectWork = nil

        let endpoints = Self.defaultBrokers
        let endpoint = endpoints[brokerIndex % endpoints.count]
        brokerIndex += 1

        currentEndpointLabel = endpoint.label
        updateState(.connecting, label: endpoint.label)

        let tcpOptions = NWProtocolTCP.Options()
        tcpOptions.noDelay = true
        tcpOptions.connectionTimeout = Int(Self.connectTimeoutSec)

        let params: NWParameters
        if endpoint.useTls {
            let tlsOptions = NWProtocolTLS.Options()
            params = NWParameters(tls: tlsOptions, tcp: tcpOptions)
        } else {
            params = NWParameters(tls: nil, tcp: tcpOptions)
        }

        guard let nwPort = NWEndpoint.Port(rawValue: endpoint.port) else {
            scheduleNextAttempt()
            return
        }

        let conn = NWConnection(host: NWEndpoint.Host(endpoint.host), port: nwPort, using: params)
        self.connection = conn
        self.receiveBuffer.removeAll(keepingCapacity: true)
        self.awaitingConnAck = true

        let timeout = DispatchWorkItem { [weak self, weak conn] in
            guard let self, let conn, self.connection === conn else { return }
            if self.connectionState != .connected {
                self.handleDisconnect(for: conn)
            }
        }
        self.connectTimeoutWork = timeout
        queue.asyncAfter(deadline: .now() + Self.connectTimeoutSec, execute: timeout)

        conn.stateUpdateHandler = { [weak self, weak conn] state in
            guard let self, let conn, self.connection === conn else { return }
            switch state {
            case .ready:
                let connectPacket = self.buildConnectPacket()
                conn.send(content: connectPacket, completion: .contentProcessed { [weak self, weak conn] error in
                    guard let self, let conn, self.connection === conn else { return }
                    if error != nil {
                        self.handleDisconnect(for: conn)
                    } else {
                        self.startReceiveLoop(on: conn)
                    }
                })
            case .failed, .cancelled:
                self.handleDisconnect(for: conn)
            default:
                break
            }
        }

        conn.start(queue: queue)
    }

    private func startReceiveLoop(on conn: NWConnection) {
        conn.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self, weak conn] data, _, isComplete, error in
            guard let self, let conn, self.connection === conn else { return }
            if let data, !data.isEmpty {
                self.receiveBuffer.append(data)
                self.processReceiveBuffer(on: conn)
            }
            if error != nil || isComplete {
                self.handleDisconnect(for: conn)
                return
            }
            self.startReceiveLoop(on: conn)
        }
    }

    private func processReceiveBuffer(on conn: NWConnection) {
        while receiveBuffer.count >= 2 {
            let bytes = [UInt8](receiveBuffer)
            let headerByte = bytes[0]

            // Decode variable-length Remaining Length (up to 4 bytes)
            var multiplier = 1
            var remLen = 0
            var idx = 1
            var hasFullRemLen = false
            while idx < bytes.count && idx <= 4 {
                let encoded = Int(bytes[idx])
                remLen += (encoded & 0x7F) * multiplier
                idx += 1
                if (encoded & 0x80) == 0 {
                    hasFullRemLen = true
                    break
                }
                multiplier *= 128
            }

            if !hasFullRemLen {
                if idx > 4 {
                    handleDisconnect(for: conn)
                }
                return
            }

            let totalPacketLen = idx + remLen
            guard bytes.count >= totalPacketLen else { return }

            let body = Data(bytes[idx..<totalPacketLen])
            receiveBuffer.removeFirst(totalPacketLen)

            let packetType = headerByte & 0xF0

            if awaitingConnAck {
                awaitingConnAck = false
                connectTimeoutWork?.cancel()
                connectTimeoutWork = nil
                if packetType == 0x20, body.count >= 2, body[body.startIndex + 1] == 0 {
                    retryDelaySec = 1.0
                    updateState(.connected, label: currentEndpointLabel)
                    if !subscribedTopics.isEmpty {
                        sendSubscribePacket(subscribedTopics)
                    }
                    startKeepAliveTimer(for: conn)
                } else {
                    handleDisconnect(for: conn)
                    return
                }
                continue
            }

            if packetType == 0x30 {
                handlePublishFrame(headerByte: headerByte, body: body, on: conn)
            }
        }
    }

    private func handlePublishFrame(headerByte: UInt8, body: Data, on conn: NWConnection) {
        guard body.count >= 2 else { return }
        let bytes = [UInt8](body)
        let topicLen = (Int(bytes[0]) << 8) | Int(bytes[1])
        guard 2 + topicLen <= bytes.count else { return }
        let topicData = Data(bytes[2..<(2 + topicLen)])
        guard let topic = String(data: topicData, encoding: .utf8) else { return }

        let qos = (headerByte >> 1) & 0x03
        var offset = 2 + topicLen
        if qos > 0 {
            guard offset + 2 <= bytes.count else { return }
            let pidHi = bytes[offset]
            let pidLo = bytes[offset + 1]
            offset += 2
            if qos == 1 {
                let puback = Data([0x40, 0x02, pidHi, pidLo])
                conn.send(content: puback, completion: .contentProcessed { _ in })
            }
        }
        let payload = offset < bytes.count ? Data(bytes[offset..<bytes.count]) : Data()
        let msg = MqttMessage(topic: topic, payload: payload)
        DispatchQueue.main.async { [weak self] in
            self?.onMessageReceived?(msg)
        }
    }

    private func startKeepAliveTimer(for conn: NWConnection) {
        keepAliveTimer?.cancel()
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now() + Self.pingIntervalSec, repeating: Self.pingIntervalSec)
        timer.setEventHandler { [weak self, weak conn] in
            guard let self, let conn, self.connection === conn, self.connectionState == .connected else { return }
            conn.send(content: Data([0xC0, 0x00]), completion: .contentProcessed { _ in })
        }
        timer.resume()
        keepAliveTimer = timer
    }

    private func handleDisconnect(for conn: NWConnection) {
        guard self.connection === conn else { return }
        teardownConnection()
        updateState(.disconnected, label: currentEndpointLabel)
        if isRunning {
            scheduleNextAttempt()
        }
    }

    private func scheduleNextAttempt() {
        guard isRunning else { return }
        let delay: TimeInterval
        if brokerIndex % Self.defaultBrokers.count != 0 {
            delay = 0.25
        } else {
            delay = retryDelaySec
            retryDelaySec = min(10.0, retryDelaySec * 2.0)
        }
        let work = DispatchWorkItem { [weak self] in
            self?.connectNextBroker()
        }
        reconnectWork = work
        queue.asyncAfter(deadline: .now() + delay, execute: work)
    }

    private func teardownConnection() {
        connectTimeoutWork?.cancel()
        connectTimeoutWork = nil
        keepAliveTimer?.cancel()
        keepAliveTimer = nil
        awaitingConnAck = false
        receiveBuffer.removeAll(keepingCapacity: false)
        connection?.stateUpdateHandler = nil
        connection?.cancel()
        connection = nil
    }

    private func updateState(_ state: BrokerConnectionState, label: String) {
        connectionState = state
        DispatchQueue.main.async { [weak self] in
            self?.onConnectionStateChanged?(state, label)
        }
    }

    private func nextPacketId() -> UInt16 {
        let id = packetIdCounter
        packetIdCounter = packetIdCounter == 65534 ? 1 : (packetIdCounter + 1)
        return id
    }

    private func sendSubscribePacket(_ filters: [String]) {
        guard !filters.isEmpty, let conn = connection else { return }
        let pid = nextPacketId()
        var body = Data()
        body.append(UInt8((pid >> 8) & 0xFF))
        body.append(UInt8(pid & 0xFF))
        for filter in filters {
            appendUtf8(&body, filter)
            body.append(0x00)
        }
        conn.send(content: wrapPacket(headerByte: 0x82, body: body), completion: .contentProcessed { _ in })
    }

    private func sendUnsubscribePacket(_ filters: [String]) {
        guard !filters.isEmpty, let conn = connection else { return }
        let pid = nextPacketId()
        var body = Data()
        body.append(UInt8((pid >> 8) & 0xFF))
        body.append(UInt8(pid & 0xFF))
        for filter in filters {
            appendUtf8(&body, filter)
        }
        conn.send(content: wrapPacket(headerByte: 0xA2, body: body), completion: .contentProcessed { _ in })
    }

    private func buildConnectPacket() -> Data {
        var body = Data()
        appendUtf8(&body, "MQTT")
        body.append(0x04)

        let hasWill = !(willTopic ?? "").isEmpty && willPayload != nil
        let willFlag: UInt8 = hasWill ? 0x04 : 0x00
        let willRetainFlag: UInt8 = (hasWill && willRetain) ? 0x20 : 0x00
        body.append(0x02 | willFlag | willRetainFlag)

        body.append(UInt8((Self.keepAliveSec >> 8) & 0xFF))
        body.append(UInt8(Self.keepAliveSec & 0xFF))

        appendUtf8(&body, clientId)
        if hasWill, let wt = willTopic, let wp = willPayload {
            appendUtf8(&body, wt)
            body.append(UInt8((wp.count >> 8) & 0xFF))
            body.append(UInt8(wp.count & 0xFF))
            body.append(wp)
        }
        return wrapPacket(headerByte: 0x10, body: body)
    }

    private func buildPublishPacket(topic: String, payload: Data, retained: Bool) -> Data {
        var body = Data()
        appendUtf8(&body, topic)
        body.append(payload)
        return wrapPacket(headerByte: retained ? 0x31 : 0x30, body: body)
    }

    private func wrapPacket(headerByte: UInt8, body: Data) -> Data {
        var out = Data()
        out.append(headerByte)
        out.append(encodeRemainingLength(body.count))
        out.append(body)
        return out
    }

    private func appendUtf8(_ data: inout Data, _ text: String) {
        let utf8 = Data(text.utf8)
        data.append(UInt8((utf8.count >> 8) & 0xFF))
        data.append(UInt8(utf8.count & 0xFF))
        data.append(utf8)
    }

    private func encodeRemainingLength(_ length: Int) -> Data {
        var out = Data()
        var x = length
        repeat {
            var encodedByte = UInt8(x % 128)
            x /= 128
            if x > 0 {
                encodedByte |= 0x80
            }
            out.append(encodedByte)
        } while x > 0
        return out
    }
}
