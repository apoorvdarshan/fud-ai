import SwiftUI

struct OutdoorActivityDurationSheet: View {
    enum ActivityKind: Identifiable {
        case walking
        case running

        var id: Self { self }

        var title: String {
            switch self {
            case .walking: return String(localized: "Walking")
            case .running: return String(localized: "Running")
            }
        }

        var systemImage: String {
            switch self {
            case .walking: return "figure.walk"
            case .running: return "figure.run"
            }
        }
    }

    let activity: ActivityKind
    let onLog: (_ minutes: Int, _ intensity: StrengthWorkoutIntensity) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var customMinutes = ""
    @State private var intensity: StrengthWorkoutIntensity = .moderate
    @State private var isSubmitting = false
    @FocusState private var customFocused: Bool

    private var selectedMinutes: Int? {
        Int(customMinutes.filter(\.isNumber)).flatMap { (1...600).contains($0) ? $0 : nil }
    }

    private func submit(_ minutes: Int) {
        guard !isSubmitting else { return }
        isSubmitting = true
        onLog(minutes, intensity)
        dismiss()
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                // Tight enough for the half-height sheet to show the Log button too.
                VStack(alignment: .leading, spacing: 16) {
                    // Chosen before the duration because the presets log immediately.
                    VStack(alignment: .leading, spacing: 8) {
                        AppSectionTitle(String(localized: "Effort"))
                        Picker("Effort", selection: $intensity) {
                            ForEach(StrengthWorkoutIntensity.allCases) { option in
                                Text(option.localizedTitle).tag(option)
                            }
                        }
                        .pickerStyle(.segmented)
                        .disabled(isSubmitting)
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        AppSectionTitle(String(localized: "How long?"))
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible())], spacing: 8) {
                            ForEach(OutdoorActivitySettings.durationPresets, id: \.self) { minutes in
                                Button("\(minutes) min") { submit(minutes) }
                                    .buttonStyle(AppSecondaryButtonStyle())
                                    .disabled(isSubmitting)
                            }
                        }
                    }

                    HStack {
                        TextField("Custom minutes", text: $customMinutes)
                            .keyboardType(.numberPad)
                            .focused($customFocused)
                            .onChange(of: customMinutes) { _, value in
                                customMinutes = String(value.filter(\.isNumber).prefix(3))
                            }
                        Text("min")
                            .foregroundStyle(.secondary)
                    }
                    .font(.system(.body, design: .rounded))
                    .appCard()

                    Button {
                        guard let selectedMinutes else { return }
                        submit(selectedMinutes)
                    } label: {
                        Label("Log \(activity.title)", systemImage: activity.systemImage)
                    }
                    .buttonStyle(AppPrimaryButtonStyle(isBusy: isSubmitting))
                    .disabled(selectedMinutes == nil || isSubmitting)
                }
                .padding(.horizontal, AppLayout.sideMargin)
                .padding(.vertical, 8)
            }
            .background(AppColors.appBackground)
            .navigationTitle(activity.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
