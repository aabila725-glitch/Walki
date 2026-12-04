import SwiftUI
import UIKit

private enum ActiveSheet: Identifiable {
    case groupManager(initialTab: Int)
    case manageGroup(SavedGroup)
    case editCallsign
    case shareInvite(SavedGroup)

    var id: String {
        switch self {
        case .groupManager(let tab): return "groupManager_\(tab)"
        case .manageGroup(let g): return "manageGroup_\(g.channelCode)"
        case .editCallsign: return "editCallsign"
        case .shareInvite(let g): return "share_\(g.channelCode)"
        }
    }
}

struct WalkieScreen: View {
    @ObservedObject var runtime: WalkieRadioRuntime
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @State private var activeSheet: ActiveSheet?
    @State private var toastText: String?
    @State private var toastDismissTask: Task<Void, Never>?

    var body: some View {
        ZStack(alignment: .bottom) {
            LinearGradient(
                colors: [WalkieTheme.chassisDeep, WalkieTheme.chassisDark, WalkieTheme.chassisDeep],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            if !runtime.isReady {
                ProgressView()
                    .tint(WalkieTheme.signalOrange)
                    .scaleEffect(1.2)
            } else if !runtime.isRegistered {
                RegistrationView(
                    initialFullName: runtime.fullName,
                    initialCallsign: runtime.callsign == "Radio" ? "" : runtime.callsign,
                    initialPhoneNumber: runtime.phoneNumber,
                    initialUnitOrCity: runtime.unitOrCity,
                    onSubmitRegistration: runtime.completeRegistration
                )
            } else {
                GeometryReader { geo in
                    let isExpanded = horizontalSizeClass == .regular || geo.size.width >= 720
                    if isExpanded {
                        HStack(alignment: .top, spacing: 18) {
                            ScrollView {
                                VStack(spacing: 14) {
                                    topRadioHeader
                                    quickChannelStrip
                                    activeGroupCard
                                    transmissionHistoryCard
                                }
                            }
                            .frame(maxWidth: .infinity)

                            VStack(spacing: 16) {
                                tacticalLcdDisplay
                                if !runtime.hasAudioPermission {
                                    micPermissionBanner
                                }
                                Spacer(minLength: 8)
                                PttConsoleButton(
                                    status: runtime.radioStatus,
                                    hasAudioPermission: runtime.hasAudioPermission,
                                    onRequestPermission: runtime.requestAudioPermission,
                                    onPressStart: runtime.startTalking,
                                    onPressRelease: runtime.stopTalking
                                )
                                Spacer(minLength: 8)
                            }
                            .frame(maxWidth: .infinity)
                        }
                        .padding(18)
                    } else {
                        ScrollView {
                            VStack(spacing: 12) {
                                topRadioHeader
                                quickChannelStrip
                                activeGroupCard
                                tacticalLcdDisplay
                                if !runtime.hasAudioPermission {
                                    micPermissionBanner
                                }
                                PttConsoleButton(
                                    status: runtime.radioStatus,
                                    hasAudioPermission: runtime.hasAudioPermission,
                                    onRequestPermission: runtime.requestAudioPermission,
                                    onPressStart: runtime.startTalking,
                                    onPressRelease: runtime.stopTalking
                                )
                                .padding(.vertical, 8)
                                transmissionHistoryCard
                            }
                            .frame(maxWidth: 560)
                            .frame(maxWidth: .infinity)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 12)
                        }
                    }
                }
            }

            if let toast = toastText {
                Text(toast)
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(WalkieTheme.textPrimary)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .background(WalkieTheme.panelElevated)
                    .cornerRadius(12)
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                    .shadow(radius: 10)
                    .padding(.horizontal, 20)
                    .padding(.bottom, 18)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .preferredColorScheme(.dark)
        .onChange(of: runtime.errorMessage) { msg in
            if let msg, !msg.isEmpty {
                showToast(msg)
                runtime.clearBannerMessages()
            }
        }
        .onChange(of: runtime.statusMessage) { msg in
            if let msg, !msg.isEmpty {
                showToast(msg)
                runtime.clearBannerMessages()
            }
        }
        .sheet(item: $activeSheet) { sheet in
            switch sheet {
            case .groupManager(let tab):
                GroupManagerSheet(
                    savedGroups: runtime.savedGroups,
                    publicGroups: runtime.publicGroups,
                    activeGroupCode: runtime.activeGroup?.channelCode,
                    initialTab: tab,
                    isJoiningGroup: runtime.isJoiningGroup,
                    joinLookupFailedCode: runtime.joinLookupFailedCode,
                    onSelectGroup: runtime.selectGroup,
                    onCreateGroup: runtime.createGroup,
                    onJoinGroupByCode: runtime.joinGroupByCode,
                    onJoinPublicGroup: runtime.joinPublicGroup,
                    onClearLookupError: runtime.clearJoinLookupError,
                    onDismiss: { activeSheet = nil }
                )
            case .manageGroup(let active):
                let count = Set(runtime.groupMembers.map { $0.clientId } + [runtime.clientId]).count
                ManageGroupSheet(
                    group: active,
                    isAdmin: !active.builtInChannel && active.creatorId == runtime.clientId,
                    memberCount: count,
                    onRenameGroup: runtime.renameActiveGroup,
                    onLeaveGroup: runtime.leaveActiveGroup,
                    onDissolveGroup: runtime.dissolveActiveGroup,
                    onDismiss: { activeSheet = nil }
                )
            case .editCallsign:
                OperatorProfileSheet(
                    fullName: runtime.fullName,
                    callsign: runtime.callsign,
                    phoneNumber: runtime.phoneNumber,
                    unitOrCity: runtime.unitOrCity,
                    onSaveProfile: runtime.completeRegistration,
                    onResetRegistration: {
                        activeSheet = nil
                        runtime.resetRegistration()
                    },
                    onDismiss: { activeSheet = nil }
                )
            case .shareInvite(let group):
                let inviteText = "Gabung ke grup WalkieNet \"\(group.name)\"!\nKode Grup: \(group.channelCode)\nBuka aplikasi WalkieNet -> Gabung Kode -> masukkan \(group.channelCode)."
                ShareActivitySheet(activityItems: [inviteText])
            }
        }
        .sheet(item: $runtime.newlyCreatedGroup) { created in
            GroupCreatedSheet(
                group: created,
                onCopyCode: { code in
                    UIPasteboard.general.string = code
                    showToast("Kode grup \(code) disalin!")
                },
                onShareInvite: { grp in
                    activeSheet = .shareInvite(grp)
                },
                onDismiss: runtime.dismissCreatedGroupDialog
            )
        }
    }

    private func showToast(_ text: String) {
        toastDismissTask?.cancel()
        withAnimation { toastText = text }
        toastDismissTask = Task {
            try? await Task.sleep(nanoseconds: 2_800_000_000)
            guard !Task.isCancelled else { return }
            withAnimation { toastText = nil }
        }
    }

    private var topRadioHeader: some View {
        let connColor: Color
        let connText: String
        let connIcon: String
        switch runtime.connectionState {
        case .connected:
            connColor = WalkieTheme.signalEmerald
            connText = "ONLINE • \(runtime.brokerLabel.isEmpty ? "INTERNET" : runtime.brokerLabel)"
            connIcon = "checkmark.icloud.fill"
        case .connecting:
            connColor = WalkieTheme.signalAmber
            connText = "MENYAMBUNG…"
            connIcon = "arrow.clockwise.icloud.fill"
        case .disconnected:
            connColor = WalkieTheme.signalRed
            connText = "TERPUTUS • KETUK ULANG"
            connIcon = "xmark.icloud.fill"
        }

        return VStack(spacing: 0) {
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 4) {
                    Button {
                        activeSheet = .editCallsign
                    } label: {
                        HStack(spacing: 6) {
                            Text(runtime.callsign)
                                .font(.headline)
                                .foregroundColor(WalkieTheme.textPrimary)
                                .lineLimit(1)
                            Image(systemName: "pencil")
                                .font(.caption)
                                .foregroundColor(WalkieTheme.textSecondary)
                        }
                    }

                    Button {
                        runtime.reconnectInternet()
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: connIcon)
                                .font(.caption)
                                .foregroundColor(connColor)
                            Text(connText)
                                .font(.caption2.weight(.semibold))
                                .foregroundColor(connColor)
                                .lineLimit(1)
                        }
                    }
                }

                Spacer()

                HStack(spacing: 8) {
                    Button {
                        runtime.toggleSpeakerphone()
                    } label: {
                        Image(systemName: runtime.speakerphoneEnabled ? "speaker.wave.2.fill" : "ear.fill")
                            .frame(width: 44, height: 44)
                            .background(runtime.speakerphoneEnabled ? WalkieTheme.signalEmerald.opacity(0.16) : WalkieTheme.panelElevated)
                            .foregroundColor(runtime.speakerphoneEnabled ? WalkieTheme.signalEmerald : WalkieTheme.textSecondary)
                            .clipShape(Circle())
                    }
                    .accessibilityLabel(runtime.speakerphoneEnabled ? "Speaker" : "Earpiece")

                    Button {
                        runtime.toggleRogerBeep()
                    } label: {
                        Image(systemName: runtime.rogerBeepEnabled ? "bell.badge.fill" : "bell.slash.fill")
                            .frame(width: 44, height: 44)
                            .background(runtime.rogerBeepEnabled ? WalkieTheme.signalOrange.opacity(0.16) : WalkieTheme.panelElevated)
                            .foregroundColor(runtime.rogerBeepEnabled ? WalkieTheme.signalOrange : WalkieTheme.textSecondary)
                            .clipShape(Circle())
                    }
                    .accessibilityLabel("Roger Beep")
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)

            Divider()
                .background(WalkieTheme.panelBorder.opacity(0.7))

            Button {
                runtime.toggleBackgroundStandby()
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: "power")
                        .foregroundColor(runtime.backgroundStandbyEnabled ? WalkieTheme.signalEmerald : WalkieTheme.textMuted)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(runtime.backgroundStandbyEnabled ? "Tetap ON di Latar" : "Hanya Saat Dibuka")
                            .font(.subheadline.weight(.semibold))
                            .foregroundColor(runtime.backgroundStandbyEnabled ? WalkieTheme.signalEmerald : WalkieTheme.textPrimary)
                        Text(
                            runtime.backgroundStandbyEnabled && runtime.activeGroup != nil
                                ? "Aktif • Suara grup tetap masuk walau keluar aplikasi"
                                : (runtime.backgroundStandbyEnabled
                                    ? "Siaga • Aktif otomatis saat masuk grup"
                                    : "Radio berhenti saat Anda keluar aplikasi")
                        )
                        .font(.caption2)
                        .foregroundColor(WalkieTheme.textMuted)
                        .lineLimit(1)
                    }
                    Spacer()
                    Toggle("", isOn: Binding(
                        get: { runtime.backgroundStandbyEnabled },
                        set: { _ in runtime.toggleBackgroundStandby() }
                    ))
                    .labelsHidden()
                    .tint(WalkieTheme.signalEmerald)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
            }
        }
        .background(WalkieTheme.panelSurface)
        .cornerRadius(16)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(WalkieTheme.panelBorder, lineWidth: 1))
    }

    private var quickChannelStrip: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text("PILIH CHANNEL CEPAT (SAMAKAN ANTAR HP)")
                    .font(.caption2.weight(.semibold))
                    .foregroundColor(WalkieTheme.signalEmerald)
                Spacer()
                Button("+ Grup Kustom") {
                    activeSheet = .groupManager(initialTab: 2)
                }
                .font(.caption2.weight(.semibold))
                .foregroundColor(WalkieTheme.signalOrange)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(runtime.savedGroups) { item in
                        let isSelected = item.channelCode == runtime.activeGroup?.channelCode
                        let accent = item.builtInChannel ? WalkieTheme.signalEmerald : WalkieTheme.signalOrange
                        let label = item.builtInChannel ? item.channelCode : String(item.name.prefix(12))
                        Button {
                            runtime.selectGroup(item.channelCode)
                        } label: {
                            HStack(spacing: 5) {
                                if !item.builtInChannel {
                                    Image(systemName: item.publicGroup ? "globe" : "lock.fill")
                                        .font(.caption2)
                                        .foregroundColor(accent)
                                }
                                Text(label)
                                    .font(.subheadline.weight(isSelected ? .bold : .medium))
                                    .foregroundColor(isSelected ? accent : WalkieTheme.textPrimary)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 9)
                            .background(isSelected ? accent.opacity(0.2) : WalkieTheme.panelSurface)
                            .cornerRadius(12)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(isSelected ? accent : WalkieTheme.panelBorder, lineWidth: isSelected ? 1.5 : 1)
                            )
                        }
                    }
                }
            }
        }
    }

    private var activeGroupCard: some View {
        Group {
            if let group = runtime.activeGroup {
                let isAdmin = !group.builtInChannel && group.creatorId == runtime.clientId
                let remotes = runtime.groupMembers.filter { $0.clientId != runtime.clientId }
                let roster = [
                    ChannelMember(
                        clientId: runtime.clientId,
                        callsign: runtime.callsign,
                        online: true,
                        admin: isAdmin,
                        lastSeenMs: Int64(Date().timeIntervalSince1970 * 1000)
                    )
                ] + remotes

                VStack(alignment: .leading, spacing: 10) {
                    HStack(alignment: .center) {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Image(systemName: (group.publicGroup || group.builtInChannel) ? "globe" : "lock.fill")
                                    .font(.caption)
                                    .foregroundColor((group.publicGroup || group.builtInChannel) ? WalkieTheme.signalEmerald : WalkieTheme.signalOrange)
                                Text(group.name)
                                    .font(.title3.bold())
                                    .foregroundColor(WalkieTheme.textPrimary)
                                    .lineLimit(1)
                            }
                            HStack(spacing: 8) {
                                Text(group.builtInChannel ? "CHANNEL // \(group.channelCode)" : "KODE // \(group.channelCode)")
                                    .font(.caption.weight(.semibold))
                                    .foregroundColor(group.builtInChannel ? WalkieTheme.signalEmerald : WalkieTheme.signalOrange)

                                Button {
                                    UIPasteboard.general.string = group.channelCode
                                    showToast("Kode grup \(group.channelCode) disalin!")
                                } label: {
                                    Image(systemName: "doc.on.doc")
                                        .font(.caption)
                                        .foregroundColor(WalkieTheme.signalOrange)
                                }

                                Button {
                                    activeSheet = .shareInvite(group)
                                } label: {
                                    Image(systemName: "square.and.arrow.up")
                                        .font(.caption)
                                        .foregroundColor(WalkieTheme.signalEmerald)
                                }
                            }
                        }
                        Spacer()
                        HStack(spacing: 6) {
                            Button {
                                activeSheet = .groupManager(initialTab: 0)
                            } label: {
                                HStack(spacing: 4) {
                                    Image(systemName: "arrow.left.arrow.right")
                                        .font(.caption)
                                    Text("Grup")
                                        .font(.subheadline.weight(.medium))
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 8)
                                .foregroundColor(WalkieTheme.textPrimary)
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                            }
                            Button {
                                activeSheet = .manageGroup(group)
                            } label: {
                                Image(systemName: "gearshape.fill")
                                    .frame(width: 36, height: 36)
                                    .foregroundColor(WalkieTheme.textSecondary)
                            }
                        }
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(roster) { member in
                                let isSelf = member.clientId == runtime.clientId
                                let isSpeaking = isSelf
                                    ? (runtime.radioStatus == .transmitting)
                                    : (!runtime.activeSpeakerCallsign.isEmpty && member.callsign == runtime.activeSpeakerCallsign)
                                memberChip(member: member, isSelf: isSelf, isSpeaking: isSpeaking)
                            }
                        }
                    }

                    if group.builtInChannel && roster.count <= 1 {
                        Text("Pilih \(group.channelCode) di perangkat kedua untuk langsung berbicara bersama tanpa perlu membuat grup.")
                            .font(.caption2)
                            .foregroundColor(WalkieTheme.textMuted)
                    }
                }
                .padding(14)
            } else {
                VStack(spacing: 12) {
                    Text("Grup Walkie-Talkie")
                        .font(.headline)
                        .foregroundColor(WalkieTheme.textPrimary)
                    Text("Buat grup untuk tim atau keluarga Anda, lalu bagikan kode undangan agar semua bisa langsung bicara bersama.")
                        .font(.subheadline)
                        .foregroundColor(WalkieTheme.textSecondary)
                        .multilineTextAlignment(.center)
                    HStack(spacing: 10) {
                        Button {
                            activeSheet = .groupManager(initialTab: 2)
                        } label: {
                            HStack {
                                Image(systemName: "plus")
                                Text("Buat Grup")
                            }
                            .font(.subheadline.weight(.bold))
                            .frame(maxWidth: .infinity)
                            .frame(height: 46)
                            .background(WalkieTheme.signalOrange)
                            .foregroundColor(WalkieTheme.chassisDeep)
                            .cornerRadius(12)
                        }
                        Button {
                            activeSheet = .groupManager(initialTab: 1)
                        } label: {
                            HStack {
                                Image(systemName: "arrow.right.circle")
                                Text("Gabung Kode")
                            }
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .frame(height: 46)
                            .foregroundColor(WalkieTheme.signalOrange)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.signalOrange, lineWidth: 1))
                        }
                    }
                }
                .padding(18)
            }
        }
        .background(WalkieTheme.panelSurface)
        .cornerRadius(18)
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(WalkieTheme.panelBorder, lineWidth: 1))
    }

    private func memberChip(member: ChannelMember, isSelf: Bool, isSpeaking: Bool) -> some View {
        let bg = isSpeaking
            ? WalkieTheme.signalOrange.opacity(0.22)
            : (member.online && isSelf ? WalkieTheme.signalEmerald.opacity(0.14) : (member.online ? WalkieTheme.panelElevated : WalkieTheme.chassisDark))
        let border = isSpeaking
            ? WalkieTheme.signalOrange
            : (member.online && isSelf ? WalkieTheme.signalEmerald.opacity(0.6) : WalkieTheme.panelBorder.opacity(member.online ? 1.0 : 0.5))
        let dot = isSpeaking ? WalkieTheme.signalOrange : (member.online ? WalkieTheme.signalEmerald : WalkieTheme.textMuted)
        let suffix = (isSelf ? " (Anda)" : "") + (member.admin ? " ★" : "")

        return HStack(spacing: 6) {
            if isSpeaking {
                Image(systemName: "waveform")
                    .font(.caption2)
                    .foregroundColor(WalkieTheme.signalOrange)
            } else {
                Circle()
                    .fill(dot)
                    .frame(width: 7, height: 7)
            }
            Text("\(member.callsign)\(suffix)")
                .font(.caption.weight(.medium))
                .foregroundColor(member.online ? WalkieTheme.textPrimary : WalkieTheme.textMuted)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(bg)
        .cornerRadius(20)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(border, lineWidth: 1))
    }

    private var tacticalLcdDisplay: some View {
        let statusColor: Color
        let statusLabel: String
        switch runtime.radioStatus {
        case .noChannel:
            statusColor = WalkieTheme.textMuted
            statusLabel = "OFFLINE • PILIH ATAU BUAT GRUP"
        case .offline:
            statusColor = WalkieTheme.signalAmber
            statusLabel = "MENYAMBUNG KE INTERNET…"
        case .standby:
            statusColor = WalkieTheme.signalEmerald
            statusLabel = "SIAGA • FREKUENSI GRUP TERBUKA"
        case .transmitting:
            statusColor = WalkieTheme.signalOrange
            statusLabel = "ON AIR • MENGIRIM KE GRUP"
        case .receiving:
            statusColor = WalkieTheme.signalEmerald
            statusLabel = "RX • \(runtime.activeSpeakerCallsign.uppercased())"
        case .busy:
            statusColor = WalkieTheme.signalRed
            statusLabel = "SIBUK • \(runtime.activeSpeakerCallsign.uppercased()) BICARA"
        }

        let activeLevel: Float = {
            switch runtime.radioStatus {
            case .transmitting: return runtime.micLevel
            case .receiving: return runtime.speakerLevel
            default: return 0
            }
        }()
        let isActive = runtime.radioStatus == .transmitting || runtime.radioStatus == .receiving || runtime.radioStatus == .busy

        return VStack(spacing: 12) {
            HStack {
                HStack(spacing: 8) {
                    Circle().fill(statusColor).frame(width: 10, height: 10)
                    Text(statusLabel)
                        .font(.caption.weight(.bold))
                        .foregroundColor(statusColor)
                }
                Spacer()
                if runtime.radioStatus == .transmitting {
                    Text(String(format: "%04.1fs / 22s", Double(runtime.txElapsedMillis) / 1000.0))
                        .font(.caption.weight(.bold))
                        .foregroundColor(WalkieTheme.signalOrangeGlow)
                } else {
                    Text("16kHz AES-GCM")
                        .font(.caption2)
                        .foregroundColor(WalkieTheme.textMuted)
                }
            }

            AudioSpectrumView(level: activeLevel, barColor: statusColor, isActive: isActive)
                .frame(height: 56)
        }
        .padding(16)
        .background(WalkieTheme.chassisDeep)
        .cornerRadius(20)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(statusColor.opacity(0.55), lineWidth: 1.5))
    }

    private var micPermissionBanner: some View {
        HStack(spacing: 10) {
            Image(systemName: "mic.fill")
                .foregroundColor(WalkieTheme.signalOrange)
            Text("WalkieNet membutuhkan akses mikrofon agar Anda dapat berbicara langsung ke teman di grup yang sama.")
                .font(.caption)
                .foregroundColor(WalkieTheme.textPrimary)
            Spacer()
            Button("Izinkan") {
                runtime.requestAudioPermission()
            }
            .font(.subheadline.weight(.bold))
            .foregroundColor(WalkieTheme.signalOrange)
        }
        .padding(12)
        .background(WalkieTheme.signalOrange.opacity(0.14))
        .cornerRadius(14)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(WalkieTheme.signalOrange.opacity(0.5), lineWidth: 1))
    }

    private var transmissionHistoryCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Aktivitas Suara")
                .font(.headline)
                .foregroundColor(WalkieTheme.textPrimary)
            if runtime.transmissionLogs.isEmpty {
                Text("Belum ada transmisi suara di sesi ini. Tahan tombol PTT untuk mengirim suara ke grup.")
                    .font(.subheadline)
                    .foregroundColor(WalkieTheme.textSecondary)
            } else {
                ForEach(runtime.transmissionLogs.prefix(5)) { log in
                    HStack {
                        HStack(spacing: 8) {
                            Circle()
                                .fill(log.selfTransmission ? WalkieTheme.signalOrange : WalkieTheme.signalEmerald)
                                .frame(width: 8, height: 8)
                            Text(log.selfTransmission ? "\(log.senderCallsign) (Keluar)" : "\(log.senderCallsign) (Masuk)")
                                .font(.subheadline)
                                .foregroundColor(WalkieTheme.textPrimary)
                        }
                        Spacer()
                        Text(formatLogMeta(log))
                            .font(.caption2)
                            .foregroundColor(WalkieTheme.textSecondary)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(WalkieTheme.panelSurface)
        .cornerRadius(16)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(WalkieTheme.panelBorder, lineWidth: 1))
    }

    private func formatLogMeta(_ log: TransmissionLogItem) -> String {
        let date = Date(timeIntervalSince1970: Double(log.timestampMillis) / 1000.0)
        let fmt = DateFormatter()
        fmt.dateFormat = "HH:mm:ss"
        return String(format: "%.1fs • %@", Double(log.durationMillis) / 1000.0, fmt.string(from: date))
    }
}

private struct AudioSpectrumView: View {
    let level: Float
    let barColor: Color
    let isActive: Bool

    var body: some View {
        GeometryReader { geo in
            let barCount = 26
            let spacing: CGFloat = 4
            let barWidth = max(2, (geo.size.width - spacing * CGFloat(barCount - 1)) / CGFloat(barCount))
            HStack(spacing: spacing) {
                ForEach(0..<barCount, id: \.self) { i in
                    let phase = (Float(i) - Float(barCount) / 2.0) / (Float(barCount) / 2.0)
                    let envelope = max(0.25, min(1.0, 1.0 - phase * phase * 0.65))
                    let harmonic = 0.65 + 0.35 * sin(Float(i) * 1.15 + level * 9.0)
                    let fraction: CGFloat = isActive
                        ? CGFloat(max(0.10, min(1.0, 0.14 + level * 0.86 * envelope * harmonic)))
                        : 0.08
                    RoundedRectangle(cornerRadius: barWidth / 2)
                        .fill(isActive ? barColor : WalkieTheme.panelBorder)
                        .frame(width: barWidth, height: max(4, geo.size.height * fraction))
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
        }
        .animation(.spring(response: 0.25, dampingFraction: 0.8), value: level)
    }
}

private struct PttConsoleButton: View {
    let status: RadioStatus
    let hasAudioPermission: Bool
    let onRequestPermission: () -> Void
    let onPressStart: () -> Void
    let onPressRelease: () -> Void

    @State private var isTouchActive = false
    @State private var startedTransmitPress = false

    private var isTransmitting: Bool { status == .transmitting }

    private var ringColor: Color {
        if !hasAudioPermission { return WalkieTheme.signalAmber }
        switch status {
        case .transmitting: return WalkieTheme.signalOrange
        case .receiving: return WalkieTheme.signalEmerald
        case .busy: return WalkieTheme.signalRed
        case .offline: return WalkieTheme.signalAmber
        case .noChannel: return WalkieTheme.panelBorder
        case .standby: return WalkieTheme.signalOrange.opacity(0.75)
        }
    }

    private var buttonLabel: String {
        if !hasAudioPermission { return "IZINKAN MIKROFON" }
        switch status {
        case .transmitting: return "MENGIRIM SUARA…"
        case .receiving: return "MENERIMA SUARA…"
        case .busy: return "GRUP SEDANG DIGUNAKAN"
        case .offline: return "MENUNGGU INTERNET…"
        case .noChannel: return "BUAT ATAU GABUNG GRUP"
        case .standby: return "TAHAN UNTUK BICARA"
        }
    }

    private var iconName: String {
        if !hasAudioPermission { return "mic.slash.fill" }
        switch status {
        case .transmitting: return "mic.fill"
        case .receiving: return "phone.arrow.down.left.fill"
        default: return "dot.radiowaves.left.and.right"
        }
    }

    var body: some View {
        VStack(spacing: 12) {
            ZStack {
                Circle()
                    .fill(
                        RadialGradient(
                            colors: [ringColor.opacity(isTransmitting ? 0.34 : 0.16), WalkieTheme.chassisDeep],
                            center: .center,
                            startRadius: 10,
                            endRadius: 110
                        )
                    )
                    .frame(width: 216, height: 216)
                    .overlay(Circle().stroke(ringColor, lineWidth: isTransmitting ? 4 : 2))

                Circle()
                    .fill(isTransmitting ? WalkieTheme.signalOrange : WalkieTheme.panelElevated)
                    .frame(width: 168, height: 168)
                    .overlay(
                        Circle().stroke(isTransmitting ? WalkieTheme.signalOrangeGlow : WalkieTheme.panelBorder, lineWidth: 2)
                    )

                VStack(spacing: 8) {
                    Image(systemName: iconName)
                        .font(.system(size: 40))
                        .foregroundColor(isTransmitting ? WalkieTheme.chassisDeep : ringColor)
                    Text(isTransmitting ? "ON AIR" : "PTT")
                        .font(.title2.bold())
                        .foregroundColor(isTransmitting ? WalkieTheme.chassisDeep : WalkieTheme.textPrimary)
                }
            }
            .scaleEffect(isTransmitting ? 0.94 : 1.0)
            .animation(.spring(response: 0.25, dampingFraction: 0.65), value: isTransmitting)
            .contentShape(Circle())
            .highPriorityGesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { _ in
                        guard !isTouchActive else { return }
                        isTouchActive = true
                        if !hasAudioPermission {
                            onRequestPermission()
                            return
                        }
                        if status == .standby {
                            startedTransmitPress = true
                            UIImpactFeedbackGenerator(style: .heavy).impactOccurred()
                            onPressStart()
                        } else {
                            startedTransmitPress = false
                            onPressStart()
                        }
                    }
                    .onEnded { _ in
                        isTouchActive = false
                        if startedTransmitPress {
                            startedTransmitPress = false
                            UIImpactFeedbackGenerator(style: .light).impactOccurred()
                            onPressRelease()
                        }
                    }
            )
            .accessibilityLabel(buttonLabel)

            Text(buttonLabel)
                .font(.subheadline.weight(.semibold))
                .foregroundColor(ringColor)
        }
    }
}
