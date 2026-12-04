import AVFoundation
import Foundation

final class WalkieAudioEngine: @unchecked Sendable {
    static let sampleRate: Double = 16_000
    private static let chunkSamples = 1600 // 100ms per chunk @ 16kHz

    var onMicLevel: (@Sendable (Float) -> Void)?
    var onSpeakerLevel: (@Sendable (Float) -> Void)?

    private let audioQueue = DispatchQueue(label: "com.walkienet.audio", qos: .userInteractive)
    private var engine: AVAudioEngine?
    private var playerNode: AVAudioPlayerNode?
    private var playbackFormat: AVAudioFormat?

    private var useSpeakerphone: Bool = true
    private var backgroundStandbyActive: Bool = true
    private var isRecording: Bool = false
    private var micTapInstalled: Bool = false

    private var pendingSamples: [Int16] = []
    private var seqCounter: Int64 = 0
    private var onChunkEncodedCallback: (@Sendable (Data, Int64) -> Void)?
    private var onRecordingStoppedCallback: (@Sendable (Int64) -> Void)?

    private var speakerDecayWorkItem: DispatchWorkItem?
    private var keepAliveTimer: DispatchSourceTimer?

    init() {
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleRouteOrInterruption),
            name: AVAudioSession.interruptionNotification,
            object: nil
        )
    }

    deinit {
        NotificationCenter.default.removeObserver(self)
        keepAliveTimer?.cancel()
        keepAliveTimer = nil
        speakerDecayWorkItem?.cancel()
        speakerDecayWorkItem = nil
        if micTapInstalled {
            engine?.inputNode.removeTap(onBus: 0)
            micTapInstalled = false
        }
        playerNode?.stop()
        engine?.stop()
    }

    static func hasMicrophonePermission() -> Bool {
        if #available(iOS 17.0, *) {
            return AVAudioApplication.shared.recordPermission == .granted
        } else {
            return AVAudioSession.sharedInstance().recordPermission == .granted
        }
    }

    static func requestMicrophonePermission(completion: @escaping @Sendable (Bool) -> Void) {
        if #available(iOS 17.0, *) {
            AVAudioApplication.requestRecordPermission { granted in
                DispatchQueue.main.async { completion(granted) }
            }
        } else {
            AVAudioSession.sharedInstance().requestRecordPermission { granted in
                DispatchQueue.main.async { completion(granted) }
            }
        }
    }

    func setSpeakerphone(_ enabled: Bool) {
        audioQueue.async { [weak self] in
            guard let self else { return }
            self.useSpeakerphone = enabled
            self.configureAudioSession(forRecording: self.isRecording)
        }
    }

    func setBackgroundKeepAlive(_ enabled: Bool) {
        audioQueue.async { [weak self] in
            guard let self else { return }
            self.backgroundStandbyActive = enabled
            self.updateKeepAliveTimer()
        }
    }

    func prepareStandbySession() {
        audioQueue.async { [weak self] in
            guard let self else { return }
            self.configureAudioSession(forRecording: false)
            _ = self.ensurePlaybackEngineLocked()
            self.updateKeepAliveTimer()
        }
    }

    func startRecording(
        onChunkEncoded: @escaping @Sendable (Data, Int64) -> Void,
        onRecordingStopped: @escaping @Sendable (Int64) -> Void
    ) {
        audioQueue.async { [weak self] in
            guard let self else { return }
            self.stopRecordingInternal(notifyCallback: false)

            self.isRecording = true
            self.pendingSamples.removeAll(keepingCapacity: true)
            self.seqCounter = 0
            self.onChunkEncodedCallback = onChunkEncoded
            self.onRecordingStoppedCallback = onRecordingStopped

            self.configureAudioSession(forRecording: true)
            guard let eng = self.ensurePlaybackEngineLocked() else {
                self.isRecording = false
                DispatchQueue.main.async { onRecordingStopped(0) }
                return
            }

            let inputNode = eng.inputNode
            let hwFormat = inputNode.outputFormat(forBus: 0)
            guard hwFormat.sampleRate > 0, hwFormat.channelCount > 0,
                  let targetFormat = AVAudioFormat(
                      commonFormat: .pcmFormatInt16,
                      sampleRate: Self.sampleRate,
                      channels: 1,
                      interleaved: true
                  ),
                  let converter = AVAudioConverter(from: hwFormat, to: targetFormat) else {
                self.isRecording = false
                DispatchQueue.main.async { onRecordingStopped(0) }
                return
            }

            inputNode.removeTap(onBus: 0)
            inputNode.installTap(onBus: 0, bufferSize: 1024, format: hwFormat) { [weak self] buffer, _ in
                guard let self else { return }
                self.audioQueue.async {
                    guard self.isRecording else { return }
                    self.processInputBuffer(buffer, converter: converter, targetFormat: targetFormat)
                }
            }
            self.micTapInstalled = true

            if !eng.isRunning {
                try? eng.start()
            }
        }
    }

    func stopRecording() {
        audioQueue.async { [weak self] in
            self?.stopRecordingInternal(notifyCallback: true)
        }
    }

    func playAdpcmBytes(_ adpcmBytes: Data) {
        guard !adpcmBytes.isEmpty else { return }
        audioQueue.async { [weak self] in
            guard let self else { return }
            let pcm = ImaAdpcmCodec.decode(adpcmBytes)
            guard !pcm.isEmpty else { return }

            let rms = ImaAdpcmCodec.computeNormalizedRms(pcm)
            DispatchQueue.main.async { [weak self] in
                self?.onSpeakerLevel?(rms)
            }

            self.speakerDecayWorkItem?.cancel()
            let work = DispatchWorkItem { [weak self] in
                DispatchQueue.main.async {
                    self?.onSpeakerLevel?(0)
                }
            }
            self.speakerDecayWorkItem = work
            self.audioQueue.asyncAfter(deadline: .now() + 0.35, execute: work)

            self.schedulePcmSamples(pcm)
        }
    }

    func playPttKeyDownChirp() {
        playToneSequence([(1050.0, 25), (1560.0, 30)], amplitude: 0.22)
    }

    func playRogerBeep() {
        playToneSequence([(1760.0, 45), (1320.0, 65)], amplitude: 0.24)
    }

    func playChannelClick() {
        playToneSequence([(900.0, 18)], amplitude: 0.16)
    }

    func release() {
        audioQueue.async { [weak self] in
            guard let self else { return }
            self.keepAliveTimer?.cancel()
            self.keepAliveTimer = nil
            self.stopRecordingInternal(notifyCallback: false)
            self.playerNode?.stop()
            self.engine?.stop()
            self.playerNode = nil
            self.engine = nil
            self.playbackFormat = nil
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
    }

    @objc private func handleRouteOrInterruption(_ notification: Notification) {
        guard let info = notification.userInfo,
              let typeRaw = info[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: typeRaw) else {
            return
        }
        if type == .ended {
            audioQueue.async { [weak self] in
                guard let self else { return }
                self.configureAudioSession(forRecording: self.isRecording)
                if let eng = self.engine, !eng.isRunning {
                    try? eng.start()
                }
                if let player = self.playerNode, !player.isPlaying {
                    player.play()
                }
            }
        }
    }

    private func stopRecordingInternal(notifyCallback: Bool) {
        let wasRecording = isRecording
        isRecording = false
        if micTapInstalled {
            engine?.inputNode.removeTap(onBus: 0)
            micTapInstalled = false
        }
        DispatchQueue.main.async { [weak self] in
            self?.onMicLevel?(0)
        }

        if wasRecording {
            if pendingSamples.count > 160 {
                let encoded = ImaAdpcmCodec.encode(pendingSamples, count: pendingSamples.count)
                let currentSeq = seqCounter
                seqCounter += 1
                if !encoded.isEmpty {
                    onChunkEncodedCallback?(encoded, currentSeq)
                }
            }
            pendingSamples.removeAll(keepingCapacity: false)
            if notifyCallback {
                onRecordingStoppedCallback?(seqCounter)
            }
        }
        onChunkEncodedCallback = nil
        onRecordingStoppedCallback = nil

        if !wasRecording { return }
        configureAudioSession(forRecording: false)
    }

    private func processInputBuffer(
        _ buffer: AVAudioPCMBuffer,
        converter: AVAudioConverter,
        targetFormat: AVAudioFormat
    ) {
        let ratio = Self.sampleRate / buffer.format.sampleRate
        let capacity = AVAudioFrameCount(max(64, Int(Double(buffer.frameLength) * ratio) + 64))
        guard let converted = AVAudioPCMBuffer(pcmFormat: targetFormat, frameCapacity: capacity) else { return }

        var error: NSError?
        var inputConsumed = false
        converter.convert(to: converted, error: &error) { _, outStatus in
            if inputConsumed {
                outStatus.pointee = .noDataNow
                return nil
            }
            inputConsumed = true
            outStatus.pointee = .haveData
            return buffer
        }

        guard error == nil, converted.frameLength > 0, let channelData = converted.int16ChannelData else { return }
        let frameCount = Int(converted.frameLength)
        let ptr = channelData[0]

        var chunkBuffer = [Int16](repeating: 0, count: frameCount)
        for i in 0..<frameCount {
            chunkBuffer[i] = ptr[i]
        }

        let rms = ImaAdpcmCodec.computeNormalizedRms(chunkBuffer)
        DispatchQueue.main.async { [weak self] in
            self?.onMicLevel?(rms)
        }

        pendingSamples.append(contentsOf: chunkBuffer)
        while pendingSamples.count >= Self.chunkSamples {
            let slice = Array(pendingSamples.prefix(Self.chunkSamples))
            pendingSamples.removeFirst(Self.chunkSamples)
            let encoded = ImaAdpcmCodec.encode(slice, count: Self.chunkSamples)
            if !encoded.isEmpty {
                let seq = seqCounter
                seqCounter += 1
                onChunkEncodedCallback?(encoded, seq)
            }
        }
    }

    private func playToneSequence(_ tones: [(Double, Int)], amplitude: Double) {
        audioQueue.async { [weak self] in
            guard let self else { return }
            let totalSamples = tones.reduce(0) { $0 + (Int(Self.sampleRate) * $1.1) / 1000 }
            guard totalSamples > 0 else { return }

            var samples = [Int16](repeating: 0, count: totalSamples)
            var offset = 0
            for (freqHz, durationMs) in tones {
                let count = (Int(Self.sampleRate) * durationMs) / 1000
                for i in 0..<count {
                    let env: Double
                    if i < 40 {
                        env = Double(i) / 40.0
                    } else if i > count - 40 {
                        env = Double(count - i) / 40.0
                    } else {
                        env = 1.0
                    }
                    let angle = 2.0 * Double.pi * freqHz * Double(i) / Self.sampleRate
                    let val = sin(angle) * amplitude * env * 32767.0
                    samples[offset] = Int16(clamping: Int(val))
                    offset += 1
                }
            }
            self.schedulePcmSamples(samples)
        }
    }

    private func schedulePcmSamples(_ samples: [Int16]) {
        guard !samples.isEmpty else { return }
        configureAudioSession(forRecording: isRecording)
        guard let eng = ensurePlaybackEngineLocked(),
              let player = playerNode,
              let format = playbackFormat,
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(samples.count)) else {
            return
        }

        buffer.frameLength = AVAudioFrameCount(samples.count)
        if let floatData = buffer.floatChannelData?[0] {
            for i in 0..<samples.count {
                floatData[i] = Float(samples[i]) / 32768.0
            }
        }

        if !eng.isRunning {
            try? eng.start()
        }
        if !player.isPlaying {
            player.play()
        }
        player.scheduleBuffer(buffer, completionHandler: nil)
    }

    private func configureAudioSession(forRecording: Bool) {
        let session = AVAudioSession.sharedInstance()
        do {
            if forRecording {
                let options: AVAudioSession.CategoryOptions = useSpeakerphone
                    ? [.defaultToSpeaker, .allowBluetooth, .allowBluetoothA2DP]
                    : [.allowBluetooth]
                let mode: AVAudioSession.Mode = useSpeakerphone ? .default : .voiceChat
                try session.setCategory(.playAndRecord, mode: mode, options: options)
                try session.overrideOutputAudioPort(useSpeakerphone ? .speaker : .none)
            } else if useSpeakerphone {
                try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            } else {
                try session.setCategory(.playAndRecord, mode: .voiceChat, options: [.allowBluetooth])
                try session.overrideOutputAudioPort(.none)
            }
            try session.setPreferredSampleRate(Self.sampleRate)
            try session.setActive(true)
        } catch {
            // AudioSession setup may fail briefly in Simulator without mic hardware; ignore gracefully.
        }
    }

    private func ensurePlaybackEngineLocked() -> AVAudioEngine? {
        if let eng = engine, playerNode != nil, playbackFormat != nil {
            if !eng.isRunning {
                try? eng.start()
            }
            return eng
        }

        let eng = AVAudioEngine()
        let player = AVAudioPlayerNode()
        guard let format = AVAudioFormat(standardFormatWithSampleRate: Self.sampleRate, channels: 1) else {
            return nil
        }

        eng.attach(player)
        eng.connect(player, to: eng.mainMixerNode, format: format)
        eng.prepare()
        try? eng.start()
        player.play()

        self.engine = eng
        self.playerNode = player
        self.playbackFormat = format
        return eng
    }

    private func updateKeepAliveTimer() {
        keepAliveTimer?.cancel()
        keepAliveTimer = nil
        guard backgroundStandbyActive else { return }

        let timer = DispatchSource.makeTimerSource(queue: audioQueue)
        timer.schedule(deadline: .now() + 4.0, repeating: 4.0)
        timer.setEventHandler { [weak self] in
            guard let self, self.backgroundStandbyActive,
                  let eng = self.ensurePlaybackEngineLocked(),
                  let player = self.playerNode,
                  let format = self.playbackFormat,
                  let silent = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 160) else {
                return
            }
            silent.frameLength = 160
            if let ch = silent.floatChannelData?[0] {
                for i in 0..<160 { ch[i] = 0 }
            }
            if !eng.isRunning { try? eng.start() }
            if !player.isPlaying { player.play() }
            player.scheduleBuffer(silent, completionHandler: nil)
        }
        timer.resume()
        keepAliveTimer = timer
    }
}
