import SwiftUI
import UIKit

struct ShareActivitySheet: UIViewControllerRepresentable {
    let activityItems: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        let controller = UIActivityViewController(activityItems: activityItems, applicationActivities: nil)
        if let pop = controller.popoverPresentationController,
           let windowScene = UIApplication.shared.connectedScenes.first as? UIWindowScene,
           let rootView = windowScene.windows.first?.rootViewController?.view {
            pop.sourceView = rootView
            pop.sourceRect = CGRect(x: rootView.bounds.midX, y: rootView.bounds.midY, width: 0, height: 0)
            pop.permittedArrowDirections = []
        }
        return controller
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

struct GroupManagerSheet: View {
    let savedGroups: [SavedGroup]
    let publicGroups: [PublicGroupSummary]
    let activeGroupCode: String?
    let isJoiningGroup: Bool
    let joinLookupFailedCode: String?
    let onSelectGroup: (String) -> Void
    let onCreateGroup: (String, String, Bool) -> Void
    let onJoinGroupByCode: (String, Bool, @escaping @MainActor @Sendable () -> Void) -> Void
    let onJoinPublicGroup: (PublicGroupSummary) -> Void
    let onClearLookupError: () -> Void
    let onDismiss: () -> Void

    @State private var selectedTab: Int
    @State private var createName = ""
    @State private var createCode = LocalPrefsStore.generateChannelCode()
    @State private var createPublic = false
    @State private var joinCode = ""

    init(
        savedGroups: [SavedGroup],
        publicGroups: [PublicGroupSummary],
        activeGroupCode: String?,
        initialTab: Int,
        isJoiningGroup: Bool,
        joinLookupFailedCode: String?,
        onSelectGroup: @escaping (String) -> Void,
        onCreateGroup: @escaping (String, String, Bool) -> Void,
        onJoinGroupByCode: @escaping (String, Bool, @escaping @MainActor @Sendable () -> Void) -> Void,
        onJoinPublicGroup: @escaping (PublicGroupSummary) -> Void,
        onClearLookupError: @escaping () -> Void,
        onDismiss: @escaping () -> Void
    ) {
        self.savedGroups = savedGroups
        self.publicGroups = publicGroups
        self.activeGroupCode = activeGroupCode
        self._selectedTab = State(initialValue: initialTab)
        self.isJoiningGroup = isJoiningGroup
        self.joinLookupFailedCode = joinLookupFailedCode
        self.onSelectGroup = onSelectGroup
        self.onCreateGroup = onCreateGroup
        self.onJoinGroupByCode = onJoinGroupByCode
        self.onJoinPublicGroup = onJoinPublicGroup
        self.onClearLookupError = onClearLookupError
        self.onDismiss = onDismiss
    }

    private var customGroups: [SavedGroup] {
        savedGroups.filter { !$0.builtInChannel }
    }

    private var builtInList: [SavedGroup] {
        savedGroups.filter { $0.builtInChannel }
    }

    private var discoveredPublic: [PublicGroupSummary] {
        let savedCodes = Set(savedGroups.map { $0.channelCode })
        return publicGroups.filter { !savedCodes.contains($0.channelCode) }
    }

    var body: some View {
        NavigationView {
            ZStack {
                WalkieTheme.panelSurface.ignoresSafeArea()
                VStack(spacing: 16) {
                    Picker("Mode", selection: $selectedTab) {
                        Text("Daftar Grup").tag(0)
                        Text("Gabung Kode").tag(1)
                        Text("Buat Grup").tag(2)
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 16)

                    if selectedTab == 0 {
                        groupListTab
                    } else if selectedTab == 1 {
                        joinCodeTab
                    } else {
                        createGroupTab
                    }

                    Spacer(minLength: 0)
                }
                .padding(.top, 12)
            }
            .navigationTitle("Grup Walkie-Talkie")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Tutup") {
                        onClearLookupError()
                        onDismiss()
                    }
                    .foregroundColor(WalkieTheme.signalOrange)
                }
            }
        }
        .navigationViewStyle(.stack)
        .preferredColorScheme(.dark)
    }

    private var groupListTab: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
                if !customGroups.isEmpty {
                    Text("GRUP SAYA (\(customGroups.count))")
                        .font(.caption.weight(.semibold))
                        .foregroundColor(WalkieTheme.textSecondary)

                    ForEach(customGroups) { group in
                        let isActive = group.channelCode == activeGroupCode
                        Button {
                            onSelectGroup(group.channelCode)
                            onDismiss()
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 4) {
                                    HStack(spacing: 6) {
                                        Image(systemName: group.publicGroup ? "globe" : "lock.fill")
                                            .font(.caption)
                                            .foregroundColor(group.publicGroup ? WalkieTheme.signalEmerald : WalkieTheme.signalOrange)
                                        Text(group.name)
                                            .font(.headline)
                                            .foregroundColor(WalkieTheme.textPrimary)
                                    }
                                    Text("KODE: \(group.channelCode)")
                                        .font(.caption.weight(.semibold))
                                        .foregroundColor(WalkieTheme.signalOrange)
                                }
                                Spacer()
                                if isActive {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundColor(WalkieTheme.signalEmerald)
                                }
                            }
                            .padding(14)
                            .background(isActive ? WalkieTheme.signalOrange.opacity(0.14) : WalkieTheme.panelElevated)
                            .cornerRadius(14)
                            .overlay(
                                RoundedRectangle(cornerRadius: 14)
                                    .stroke(isActive ? WalkieTheme.signalOrange : WalkieTheme.panelBorder, lineWidth: isActive ? 1.5 : 1)
                            )
                        }
                    }
                }

                if !builtInList.isEmpty {
                    Text("CHANNEL LANGSUNG (\(builtInList.count))")
                        .font(.caption.weight(.semibold))
                        .foregroundColor(WalkieTheme.signalEmerald)
                        .padding(.top, customGroups.isEmpty ? 0 : 6)

                    ForEach(builtInList) { ch in
                        let isActive = ch.channelCode == activeGroupCode
                        Button {
                            onSelectGroup(ch.channelCode)
                            onDismiss()
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(ch.name)
                                        .font(.headline)
                                        .foregroundColor(WalkieTheme.textPrimary)
                                    Text("CHANNEL \(ch.channelCode) • Bebas pakai antar perangkat")
                                        .font(.caption)
                                        .foregroundColor(isActive ? WalkieTheme.signalEmerald : WalkieTheme.textSecondary)
                                }
                                Spacer()
                                if isActive {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundColor(WalkieTheme.signalEmerald)
                                }
                            }
                            .padding(14)
                            .background(isActive ? WalkieTheme.signalEmerald.opacity(0.14) : WalkieTheme.panelElevated)
                            .cornerRadius(14)
                            .overlay(
                                RoundedRectangle(cornerRadius: 14)
                                    .stroke(isActive ? WalkieTheme.signalEmerald : WalkieTheme.panelBorder, lineWidth: isActive ? 1.5 : 1)
                            )
                        }
                    }
                }

                if !discoveredPublic.isEmpty {
                    Text("GRUP PUBLIK ONLINE (\(discoveredPublic.count))")
                        .font(.caption.weight(.semibold))
                        .foregroundColor(WalkieTheme.signalEmerald)
                        .padding(.top, 6)

                    ForEach(discoveredPublic) { pub in
                        Button {
                            onJoinPublicGroup(pub)
                            onDismiss()
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(pub.name)
                                        .font(.headline)
                                        .foregroundColor(WalkieTheme.textPrimary)
                                    Text("KODE: \(pub.channelCode) • Oleh \(pub.creatorCallsign)")
                                        .font(.caption)
                                        .foregroundColor(WalkieTheme.textSecondary)
                                }
                                Spacer()
                                Text("GABUNG")
                                    .font(.caption.weight(.bold))
                                    .foregroundColor(WalkieTheme.signalEmerald)
                            }
                            .padding(14)
                            .background(WalkieTheme.panelElevated)
                            .cornerRadius(14)
                            .overlay(
                                RoundedRectangle(cornerRadius: 14)
                                    .stroke(WalkieTheme.panelBorder, lineWidth: 1)
                            )
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 20)
        }
    }

    private var joinCodeTab: some View {
        VStack(alignment: .leading, spacing: 14) {
            TextField("Kode Undangan Grup (mis. ALFA01)", text: $joinCode)
                .textInputAutocapitalization(.characters)
                .disableAutocorrection(true)
                .padding(12)
                .background(WalkieTheme.panelElevated)
                .cornerRadius(12)
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                .foregroundColor(WalkieTheme.textPrimary)
                .onChange(of: joinCode) { newVal in
                    onClearLookupError()
                    let normalized = LocalPrefsStore.normalizeChannelCode(newVal)
                    if normalized != newVal { joinCode = normalized }
                }

            if let failedCode = joinLookupFailedCode {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Info grup \(failedCode) belum terdeteksi di server.")
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(WalkieTheme.signalAmber)
                    Text("Pastikan pembuat grup sudah membuat grup ini, atau langsung masuk ke frekuensi \(failedCode).")
                        .font(.caption)
                        .foregroundColor(WalkieTheme.textSecondary)
                    Button {
                        onJoinGroupByCode(failedCode, true) {
                            onDismiss()
                        }
                    } label: {
                        Text("Tetap Gabung Frekuensi \(failedCode)")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .foregroundColor(WalkieTheme.signalAmber)
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .stroke(WalkieTheme.signalAmber, lineWidth: 1)
                            )
                    }
                }
                .padding(12)
                .background(WalkieTheme.signalAmber.opacity(0.14))
                .cornerRadius(12)
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.signalAmber.opacity(0.5), lineWidth: 1))
            }

            Button {
                onJoinGroupByCode(joinCode, false) {
                    onDismiss()
                }
            } label: {
                HStack {
                    if isJoiningGroup {
                        ProgressView()
                            .tint(WalkieTheme.chassisDeep)
                        Text("Mencari Grup…")
                    } else {
                        Image(systemName: "arrow.right.circle.fill")
                        Text("Gabung ke Grup")
                    }
                }
                .font(.headline)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
                .background(joinCode.count >= 4 && !isJoiningGroup ? WalkieTheme.signalOrange : WalkieTheme.panelBorder)
                .foregroundColor(WalkieTheme.chassisDeep)
                .cornerRadius(12)
            }
            .disabled(isJoiningGroup || joinCode.count < 4)
        }
        .padding(.horizontal, 16)
    }

    private var createGroupTab: some View {
        VStack(alignment: .leading, spacing: 14) {
            TextField("Nama Grup (mis. Tim Touring)", text: $createName)
                .padding(12)
                .background(WalkieTheme.panelElevated)
                .cornerRadius(12)
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                .foregroundColor(WalkieTheme.textPrimary)
                .onChange(of: createName) { val in
                    if val.count > 32 { createName = String(val.prefix(32)) }
                }

            HStack {
                TextField("Kode Undangan Grup (4-12 huruf/angka)", text: $createCode)
                    .textInputAutocapitalization(.characters)
                    .disableAutocorrection(true)
                    .foregroundColor(WalkieTheme.textPrimary)
                    .onChange(of: createCode) { val in
                        let normalized = LocalPrefsStore.normalizeChannelCode(val)
                        if normalized != val { createCode = normalized }
                    }
                Button {
                    createCode = LocalPrefsStore.generateChannelCode()
                } label: {
                    Image(systemName: "arrow.clockwise")
                        .foregroundColor(WalkieTheme.signalOrange)
                        .padding(6)
                }
                .accessibilityLabel("Acak kode baru")
            }
            .padding(12)
            .background(WalkieTheme.panelElevated)
            .cornerRadius(12)
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))

            HStack(spacing: 10) {
                Button {
                    createPublic = false
                } label: {
                    HStack {
                        Image(systemName: "lock.fill")
                        Text("Privat (Kode)")
                    }
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(!createPublic ? WalkieTheme.signalOrange.opacity(0.2) : WalkieTheme.panelElevated)
                    .foregroundColor(!createPublic ? WalkieTheme.signalOrange : WalkieTheme.textSecondary)
                    .cornerRadius(10)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(!createPublic ? WalkieTheme.signalOrange : WalkieTheme.panelBorder, lineWidth: 1)
                    )
                }

                Button {
                    createPublic = true
                } label: {
                    HStack {
                        Image(systemName: "globe")
                        Text("Publik (Terbuka)")
                    }
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(createPublic ? WalkieTheme.signalEmerald.opacity(0.2) : WalkieTheme.panelElevated)
                    .foregroundColor(createPublic ? WalkieTheme.signalEmerald : WalkieTheme.textSecondary)
                    .cornerRadius(10)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(createPublic ? WalkieTheme.signalEmerald : WalkieTheme.panelBorder, lineWidth: 1)
                    )
                }
            }

            let canCreate = createName.trimmingCharacters(in: .whitespacesAndNewlines).count >= 2 && LocalPrefsStore.isValidChannelCode(createCode)
            Button {
                onCreateGroup(createName, createCode, createPublic)
                onDismiss()
            } label: {
                HStack {
                    Image(systemName: "plus.circle.fill")
                    Text("Buat Grup Sekarang")
                }
                .font(.headline)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
                .background(canCreate ? WalkieTheme.signalOrange : WalkieTheme.panelBorder)
                .foregroundColor(WalkieTheme.chassisDeep)
                .cornerRadius(12)
            }
            .disabled(!canCreate)
        }
        .padding(.horizontal, 16)
    }
}

struct GroupCreatedSheet: View {
    let group: SavedGroup
    let onCopyCode: (String) -> Void
    let onShareInvite: (SavedGroup) -> Void
    let onDismiss: () -> Void

    var body: some View {
        NavigationView {
            ZStack {
                WalkieTheme.panelSurface.ignoresSafeArea()
                VStack(spacing: 18) {
                    Image(systemName: "dot.radiowaves.left.and.right")
                        .font(.system(size: 42))
                        .foregroundColor(WalkieTheme.signalEmerald)

                    Text("Grup Berhasil Dibuat!")
                        .font(.title2.bold())
                        .foregroundColor(WalkieTheme.textPrimary)

                    Text("Bagikan kode ini ke teman agar mereka bisa gabung ke grup \"\(group.name)\" dan langsung berbicara.")
                        .font(.subheadline)
                        .foregroundColor(WalkieTheme.textSecondary)
                        .multilineTextAlignment(.center)

                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("KODE GRUP")
                                .font(.caption2.weight(.semibold))
                                .foregroundColor(WalkieTheme.textSecondary)
                            Text(group.channelCode)
                                .font(.title.bold())
                                .foregroundColor(WalkieTheme.signalOrange)
                        }
                        Spacer()
                        Button {
                            onCopyCode(group.channelCode)
                        } label: {
                            Image(systemName: "doc.on.doc.fill")
                                .font(.title3)
                                .foregroundColor(WalkieTheme.signalOrange)
                                .padding(8)
                        }
                    }
                    .padding(16)
                    .background(WalkieTheme.panelElevated)
                    .cornerRadius(14)
                    .overlay(
                        RoundedRectangle(cornerRadius: 14)
                            .stroke(WalkieTheme.signalOrange.opacity(0.6), lineWidth: 1)
                    )

                    Button {
                        onShareInvite(group)
                        onDismiss()
                    } label: {
                        HStack {
                            Image(systemName: "square.and.arrow.up")
                            Text("Bagikan Undangan")
                        }
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(WalkieTheme.signalOrange)
                        .foregroundColor(WalkieTheme.chassisDeep)
                        .cornerRadius(12)
                    }

                    Button("Mulai Bicara") {
                        onDismiss()
                    }
                    .font(.headline)
                    .foregroundColor(WalkieTheme.signalEmerald)

                    Spacer()
                }
                .padding(24)
            }
            .navigationBarTitleDisplayMode(.inline)
        }
        .navigationViewStyle(.stack)
        .preferredColorScheme(.dark)
    }
}

struct ManageGroupSheet: View {
    let group: SavedGroup
    let isAdmin: Bool
    let memberCount: Int
    let onRenameGroup: (String) -> Void
    let onLeaveGroup: () -> Void
    let onDissolveGroup: () -> Void
    let onDismiss: () -> Void

    @State private var groupName: String = ""

    var body: some View {
        NavigationView {
            ZStack {
                WalkieTheme.panelSurface.ignoresSafeArea()
                VStack(alignment: .leading, spacing: 16) {
                    Text(
                        group.builtInChannel
                            ? "Channel: \(group.channelCode) • Publik Langsung • \(memberCount) anggota terdeteksi"
                            : "Kode: \(group.channelCode) • \(group.publicGroup ? "Publik" : "Privat") • \(memberCount) anggota terdeteksi"
                    )
                    .font(.caption.weight(.semibold))
                    .foregroundColor(group.builtInChannel ? WalkieTheme.signalEmerald : WalkieTheme.signalOrange)

                    if group.builtInChannel {
                        Text("Channel bawaan ini siap langsung dipakai tanpa membuat grup. Pastikan HP lain juga memilih channel \(group.channelCode).")
                            .font(.subheadline)
                            .foregroundColor(WalkieTheme.textSecondary)
                    } else if isAdmin {
                        TextField("Nama Grup", text: $groupName)
                            .padding(12)
                            .background(WalkieTheme.panelElevated)
                            .cornerRadius(12)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                            .foregroundColor(WalkieTheme.textPrimary)
                            .onChange(of: groupName) { val in
                                if val.count > 32 { groupName = String(val.prefix(32)) }
                            }

                        let canSave = groupName.trimmingCharacters(in: .whitespacesAndNewlines).count >= 2 && groupName.trimmingCharacters(in: .whitespacesAndNewlines) != group.name
                        Button {
                            onRenameGroup(groupName)
                            onDismiss()
                        } label: {
                            Text("Simpan Nama")
                                .font(.headline)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(canSave ? WalkieTheme.signalOrange : WalkieTheme.panelBorder)
                                .foregroundColor(WalkieTheme.chassisDeep)
                                .cornerRadius(12)
                        }
                        .disabled(!canSave)

                        Button {
                            onDissolveGroup()
                            onDismiss()
                        } label: {
                            HStack {
                                Image(systemName: "trash.fill")
                                Text("Bubarkan Grup")
                            }
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .foregroundColor(WalkieTheme.signalRed)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(WalkieTheme.signalRed, lineWidth: 1)
                            )
                        }
                    } else {
                        Text("Dibuat oleh: \(group.creatorCallsign.isEmpty ? "Admin" : group.creatorCallsign)")
                            .font(.subheadline)
                            .foregroundColor(WalkieTheme.textSecondary)

                        Button {
                            onLeaveGroup()
                            onDismiss()
                        } label: {
                            HStack {
                                Image(systemName: "rectangle.portrait.and.arrow.right")
                                Text("Keluar dari Grup")
                            }
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .foregroundColor(WalkieTheme.signalRed)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(WalkieTheme.signalRed, lineWidth: 1)
                            )
                        }
                    }

                    Spacer()
                }
                .padding(20)
            }
            .navigationTitle(group.builtInChannel ? "Info Channel" : "Kelola Grup")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Tutup") { onDismiss() }
                        .foregroundColor(WalkieTheme.signalOrange)
                }
            }
            .onAppear { groupName = group.name }
        }
        .navigationViewStyle(.stack)
        .preferredColorScheme(.dark)
    }
}

struct EditCallsignSheet: View {
    let currentCallsign: String
    let onSave: (String) -> Void
    let onDismiss: () -> Void

    @State private var value: String = ""

    var body: some View {
        NavigationView {
            ZStack {
                WalkieTheme.panelSurface.ignoresSafeArea()
                VStack(alignment: .leading, spacing: 16) {
                    Text("Nama Panggilan Radio (2-24 karakter)")
                        .font(.caption.weight(.semibold))
                        .foregroundColor(WalkieTheme.textSecondary)

                    TextField("Callsign", text: $value)
                        .padding(12)
                        .background(WalkieTheme.panelElevated)
                        .cornerRadius(12)
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                        .foregroundColor(WalkieTheme.textPrimary)
                        .onChange(of: value) { val in
                            if val.count > 24 { value = String(val.prefix(24)) }
                        }

                    let valid = (2...24).contains(value.trimmingCharacters(in: .whitespacesAndNewlines).count)
                    Button {
                        onSave(value)
                        onDismiss()
                    } label: {
                        Text("Simpan")
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                            .background(valid ? WalkieTheme.signalOrange : WalkieTheme.panelBorder)
                            .foregroundColor(WalkieTheme.chassisDeep)
                            .cornerRadius(12)
                    }
                    .disabled(!valid)

                    Spacer()
                }
                .padding(20)
            }
            .navigationTitle("Ubah Callsign Radio")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Batal") { onDismiss() }
                        .foregroundColor(WalkieTheme.textSecondary)
                }
            }
            .onAppear { value = currentCallsign }
        }
        .navigationViewStyle(.stack)
        .preferredColorScheme(.dark)
    }
}

struct OperatorProfileSheet: View {
    let fullName: String
    let callsign: String
    let phoneNumber: String
    let unitOrCity: String
    let onSaveProfile: (String, String, String, String) -> Void
    let onResetRegistration: () -> Void
    let onDismiss: () -> Void

    @State private var nameValue: String = ""
    @State private var callsignValue: String = ""
    @State private var phoneValue: String = ""
    @State private var unitValue: String = ""

    private var isValid: Bool {
        LocalPrefsStore.isValidFullName(nameValue) &&
        LocalPrefsStore.isValidCallsign(callsignValue) &&
        LocalPrefsStore.isValidPhoneNumber(phoneValue)
    }

    var body: some View {
        NavigationView {
            ZStack {
                WalkieTheme.panelSurface.ignoresSafeArea()
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        Text("Nama Lengkap *")
                            .font(.caption.weight(.semibold))
                            .foregroundColor(WalkieTheme.textSecondary)
                        TextField("Nama Lengkap", text: $nameValue)
                            .padding(12)
                            .background(WalkieTheme.panelElevated)
                            .cornerRadius(12)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                            .foregroundColor(WalkieTheme.textPrimary)
                            .onChange(of: nameValue) { val in
                                if val.count > 40 { nameValue = String(val.prefix(40)) }
                            }

                        Text("Callsign Radio *")
                            .font(.caption.weight(.semibold))
                            .foregroundColor(WalkieTheme.textSecondary)
                        TextField("Callsign Radio", text: $callsignValue)
                            .disableAutocorrection(true)
                            .padding(12)
                            .background(WalkieTheme.panelElevated)
                            .cornerRadius(12)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                            .foregroundColor(WalkieTheme.textPrimary)
                            .onChange(of: callsignValue) { val in
                                if val.count > 24 { callsignValue = String(val.prefix(24)) }
                            }

                        Text("Nomor HP / WhatsApp *")
                            .font(.caption.weight(.semibold))
                            .foregroundColor(WalkieTheme.textSecondary)
                        TextField("Nomor HP", text: $phoneValue)
                            .keyboardType(.phonePad)
                            .padding(12)
                            .background(WalkieTheme.panelElevated)
                            .cornerRadius(12)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                            .foregroundColor(WalkieTheme.textPrimary)
                            .onChange(of: phoneValue) { val in
                                var out = ""
                                for (idx, scalar) in val.unicodeScalars.enumerated() {
                                    if (scalar.value >= 48 && scalar.value <= 57) || (idx == 0 && scalar.value == 43) {
                                        out.unicodeScalars.append(scalar)
                                    }
                                }
                                let clamped = String(out.prefix(16))
                                if clamped != val { phoneValue = clamped }
                            }

                        Text("Tim / Komunitas / Kota")
                            .font(.caption.weight(.semibold))
                            .foregroundColor(WalkieTheme.textSecondary)
                        TextField("Tim / Komunitas / Kota", text: $unitValue)
                            .padding(12)
                            .background(WalkieTheme.panelElevated)
                            .cornerRadius(12)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                            .foregroundColor(WalkieTheme.textPrimary)
                            .onChange(of: unitValue) { val in
                                if val.count > 32 { unitValue = String(val.prefix(32)) }
                            }

                        Button {
                            onSaveProfile(nameValue, callsignValue, phoneValue, unitValue)
                            onDismiss()
                        } label: {
                            Text("Simpan")
                                .font(.headline)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 14)
                                .background(isValid ? WalkieTheme.signalOrange : WalkieTheme.panelBorder)
                                .foregroundColor(WalkieTheme.chassisDeep)
                                .cornerRadius(12)
                        }
                        .disabled(!isValid)

                        Button {
                            onResetRegistration()
                            onDismiss()
                        } label: {
                            HStack {
                                Image(systemName: "rectangle.portrait.and.arrow.right")
                                Text("Daftar Ulang (Ganti Operator)")
                            }
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .foregroundColor(WalkieTheme.signalRed)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(WalkieTheme.signalRed, lineWidth: 1)
                            )
                        }
                    }
                    .padding(20)
                }
            }
            .navigationTitle("Profil Operator")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Batal") { onDismiss() }
                        .foregroundColor(WalkieTheme.textSecondary)
                }
            }
            .onAppear {
                nameValue = fullName
                callsignValue = callsign
                phoneValue = phoneNumber
                unitValue = unitOrCity
            }
        }
        .navigationViewStyle(.stack)
        .preferredColorScheme(.dark)
    }
}
