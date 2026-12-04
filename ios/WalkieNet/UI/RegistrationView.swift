import SwiftUI

struct RegistrationView: View {
    let initialFullName: String
    let initialCallsign: String
    let initialPhoneNumber: String
    let initialUnitOrCity: String
    let onSubmitRegistration: (String, String, String, String) -> Void

    @State private var fullName: String
    @State private var callsign: String
    @State private var callsignEditedManually: Bool
    @State private var phoneNumber: String
    @State private var unitOrCity: String
    @State private var agreedToTerms: Bool = false
    @State private var triedSubmit: Bool = false

    init(
        initialFullName: String = "",
        initialCallsign: String = "",
        initialPhoneNumber: String = "",
        initialUnitOrCity: String = "",
        onSubmitRegistration: @escaping (String, String, String, String) -> Void
    ) {
        self._fullName = State(initialValue: initialFullName)
        self._callsign = State(initialValue: initialCallsign)
        self._callsignEditedManually = State(initialValue: !initialCallsign.isEmpty)
        self._phoneNumber = State(initialValue: initialPhoneNumber)
        self._unitOrCity = State(initialValue: initialUnitOrCity)
        self.onSubmitRegistration = onSubmitRegistration
    }

    private var nameValid: Bool {
        LocalPrefsStore.isValidFullName(fullName)
    }

    private var callsignValid: Bool {
        LocalPrefsStore.isValidCallsign(callsign)
    }

    private var phoneValid: Bool {
        LocalPrefsStore.isValidPhoneNumber(phoneNumber)
    }

    private var formValid: Bool {
        nameValid && callsignValid && phoneValid && agreedToTerms
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                ZStack {
                    Circle()
                        .fill(
                            RadialGradient(
                                colors: [WalkieTheme.signalOrange.opacity(0.28), WalkieTheme.panelSurface],
                                center: .center,
                                startRadius: 6,
                                endRadius: 42
                            )
                        )
                        .frame(width: 76, height: 76)
                    Circle()
                        .fill(WalkieTheme.panelElevated)
                        .frame(width: 64, height: 64)
                        .overlay(Circle().stroke(WalkieTheme.signalOrange.opacity(0.85), lineWidth: 2))
                    Image(systemName: "person.text.rectangle.fill")
                        .font(.system(size: 28))
                        .foregroundColor(WalkieTheme.signalOrange)
                }
                .padding(.top, 8)

                HStack(spacing: 6) {
                    Image(systemName: "checkmark.shield.fill")
                        .font(.caption2)
                        .foregroundColor(WalkieTheme.signalEmerald)
                    Text("WAJIB DAFTAR DIRI")
                        .font(.caption2.weight(.bold))
                        .foregroundColor(WalkieTheme.signalEmerald)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 5)
                .background(WalkieTheme.signalEmerald.opacity(0.14))
                .cornerRadius(999)
                .overlay(Capsule().stroke(WalkieTheme.signalEmerald.opacity(0.55), lineWidth: 1))

                VStack(spacing: 6) {
                    Text("Registrasi Operator WalkieNet")
                        .font(.title2.bold())
                        .foregroundColor(WalkieTheme.textPrimary)
                        .multilineTextAlignment(.center)
                    Text("Lengkapi identitas operator Anda sebelum masuk ke saluran komunikasi walkie-talkie.")
                        .font(.subheadline)
                        .foregroundColor(WalkieTheme.textSecondary)
                        .multilineTextAlignment(.center)
                }

                VStack(alignment: .leading, spacing: 14) {
                    fieldSection(
                        title: "Nama Lengkap *",
                        errorText: (triedSubmit && !nameValid) ? "Nama lengkap wajib diisi (2-40 karakter)." : nil
                    ) {
                        HStack(spacing: 10) {
                            Image(systemName: "person.fill")
                                .foregroundColor(WalkieTheme.signalOrange)
                            TextField("Mis. Budi Santoso", text: $fullName)
                                .textInputAutocapitalization(.words)
                                .foregroundColor(WalkieTheme.textPrimary)
                                .onChange(of: fullName) { val in
                                    let clamped = String(val.prefix(40))
                                    if clamped != val { fullName = clamped }
                                    if !callsignEditedManually {
                                        let firstWord = clamped
                                            .trimmingCharacters(in: .whitespacesAndNewlines)
                                            .split(whereSeparator: { $0.isWhitespace })
                                            .first
                                            .map(String.init) ?? ""
                                        callsign = String(firstWord.prefix(24))
                                    }
                                }
                        }
                        .padding(12)
                        .background(WalkieTheme.panelElevated)
                        .cornerRadius(12)
                        .overlay(
                            RoundedRectangle(cornerRadius: 12)
                                .stroke((triedSubmit && !nameValid) ? WalkieTheme.signalRed : WalkieTheme.panelBorder, lineWidth: 1)
                        )
                    }

                    fieldSection(
                        title: "Callsign / Nama Panggilan Radio *",
                        errorText: (triedSubmit && !callsignValid) ? "Callsign wajib diisi (2-24 karakter)." : nil,
                        helperText: "Ditampilkan ke anggota lain saat Anda berbicara."
                    ) {
                        HStack(spacing: 10) {
                            Image(systemName: "dot.radiowaves.left.and.right")
                                .foregroundColor(WalkieTheme.signalOrange)
                            TextField("Mis. Budi-01 atau Elang", text: $callsign)
                                .textInputAutocapitalization(.words)
                                .disableAutocorrection(true)
                                .foregroundColor(WalkieTheme.textPrimary)
                                .onChange(of: callsign) { val in
                                    callsignEditedManually = true
                                    if val.count > 24 { callsign = String(val.prefix(24)) }
                                }
                        }
                        .padding(12)
                        .background(WalkieTheme.panelElevated)
                        .cornerRadius(12)
                        .overlay(
                            RoundedRectangle(cornerRadius: 12)
                                .stroke((triedSubmit && !callsignValid) ? WalkieTheme.signalRed : WalkieTheme.panelBorder, lineWidth: 1)
                        )
                    }

                    fieldSection(
                        title: "Nomor HP / WhatsApp *",
                        errorText: (triedSubmit && !phoneValid) ? "Masukkan nomor HP valid (9-15 digit)." : nil
                    ) {
                        HStack(spacing: 10) {
                            Image(systemName: "phone.fill")
                                .foregroundColor(WalkieTheme.signalOrange)
                            TextField("Contoh: 081234567890", text: $phoneNumber)
                                .keyboardType(.phonePad)
                                .foregroundColor(WalkieTheme.textPrimary)
                                .onChange(of: phoneNumber) { val in
                                    var out = ""
                                    for (idx, scalar) in val.unicodeScalars.enumerated() {
                                        if (scalar.value >= 48 && scalar.value <= 57) || (idx == 0 && scalar.value == 43) {
                                            out.unicodeScalars.append(scalar)
                                        }
                                    }
                                    let clamped = String(out.prefix(16))
                                    if clamped != val { phoneNumber = clamped }
                                }
                        }
                        .padding(12)
                        .background(WalkieTheme.panelElevated)
                        .cornerRadius(12)
                        .overlay(
                            RoundedRectangle(cornerRadius: 12)
                                .stroke((triedSubmit && !phoneValid) ? WalkieTheme.signalRed : WalkieTheme.panelBorder, lineWidth: 1)
                        )
                    }

                    fieldSection(title: "Tim / Komunitas / Kota (Opsional)") {
                        HStack(spacing: 10) {
                            Image(systemName: "person.3.fill")
                                .foregroundColor(WalkieTheme.signalEmerald)
                            TextField("Mis. Touring Bandung / Tim Lapangan", text: $unitOrCity)
                                .textInputAutocapitalization(.words)
                                .foregroundColor(WalkieTheme.textPrimary)
                                .onChange(of: unitOrCity) { val in
                                    if val.count > 32 { unitOrCity = String(val.prefix(32)) }
                                }
                        }
                        .padding(12)
                        .background(WalkieTheme.panelElevated)
                        .cornerRadius(12)
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(WalkieTheme.panelBorder, lineWidth: 1))
                    }

                    Button {
                        agreedToTerms.toggle()
                    } label: {
                        HStack(alignment: .top, spacing: 10) {
                            Image(systemName: agreedToTerms ? "checkmark.square.fill" : "square")
                                .font(.title3)
                                .foregroundColor(agreedToTerms ? WalkieTheme.signalEmerald : WalkieTheme.textMuted)
                            Text("Saya menyatakan data diri ini benar dan siap menjaga etika komunikasi di WalkieNet.")
                                .font(.caption)
                                .foregroundColor(WalkieTheme.textPrimary)
                                .multilineTextAlignment(.leading)
                            Spacer(minLength: 0)
                        }
                        .padding(12)
                        .background(agreedToTerms ? WalkieTheme.signalEmerald.opacity(0.10) : WalkieTheme.panelElevated)
                        .cornerRadius(12)
                        .overlay(
                            RoundedRectangle(cornerRadius: 12)
                                .stroke(
                                    (triedSubmit && !agreedToTerms)
                                        ? WalkieTheme.signalRed
                                        : (agreedToTerms ? WalkieTheme.signalEmerald.opacity(0.6) : WalkieTheme.panelBorder),
                                    lineWidth: 1
                                )
                        )
                    }

                    Button {
                        triedSubmit = true
                        if formValid {
                            onSubmitRegistration(fullName, callsign, phoneNumber, unitOrCity)
                        }
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "checkmark.circle.fill")
                            Text("Daftar & Masuk Radio")
                                .fontWeight(.bold)
                        }
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                        .background(formValid ? WalkieTheme.signalOrange : WalkieTheme.signalOrangeGlow.opacity(0.45))
                        .foregroundColor(WalkieTheme.chassisDeep)
                        .cornerRadius(14)
                    }
                }
                .padding(18)
                .background(WalkieTheme.panelSurface)
                .cornerRadius(20)
                .overlay(RoundedRectangle(cornerRadius: 20).stroke(WalkieTheme.panelBorder, lineWidth: 1))
            }
            .frame(maxWidth: 540)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 18)
            .padding(.vertical, 16)
        }
    }

    @ViewBuilder
    private func fieldSection<Content: View>(
        title: String,
        errorText: String? = nil,
        helperText: String? = nil,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.caption.weight(.semibold))
                .foregroundColor(WalkieTheme.textSecondary)
            content()
            if let errorText {
                Text(errorText)
                    .font(.caption2)
                    .foregroundColor(WalkieTheme.signalRed)
            } else if let helperText {
                Text(helperText)
                    .font(.caption2)
                    .foregroundColor(WalkieTheme.textMuted)
            }
        }
    }
}
