import SwiftUI

// MARK: - Body Measurements

private func lengthUnit(useMetric: Bool) -> String {
    useMetric ? String(localized: "cm", table: "BodyMeasurements") : String(localized: "in", table: "BodyMeasurements")
}

/// cm → display string in the user's unit ("92.0 cm" / "36.2 in").
private func displayLength(_ cm: Double, useMetric: Bool) -> String {
    String(format: "%.1f", useMetric ? cm : cm / 2.54) + " " + lengthUnit(useMetric: useMetric)
}

/// The logged sites in display order, skipping any that weren't entered.
private func measurementSites(_ m: BodyMeasurement) -> [(label: String, cm: Double)] {
    BodyMeasurement.Site.allCases.compactMap { site in
        m.value(for: site).map { (site.label, $0) }
    }
}

/// The four derived metrics that can be computed from `m` + the profile, skipping any that can't.
private func derivedMetricChips(_ m: BodyMeasurement, gender: Gender, heightCm: Double) -> [(label: String, value: String)] {
    var chips: [(String, String)] = []
    if let whr = m.waistToHipRatio {
        chips.append((String(localized: "Waist-to-hip", table: "BodyMeasurements"), String(format: "%.2f", whr)))
    }
    if let whtr = m.waistToHeightRatio(heightCm: heightCm) {
        chips.append((String(localized: "Waist-to-height", table: "BodyMeasurements"), String(format: "%.2f", whtr)))
    }
    if let bf = m.usNavyBodyFatPercent(gender: gender, heightCm: heightCm) {
        chips.append((String(localized: "Body fat", table: "BodyMeasurements"), String(format: "%.0f%%", bf)))
    }
    if let frame = m.wristFrame(gender: gender, heightCm: heightCm) {
        chips.append((String(localized: "Frame", table: "BodyMeasurements"), frame.label))
    }
    return chips
}

/// Settings → Personal Info detail screen. Mirrors the Other Nutrients screen: a tappable row per
/// body part that opens a wheel picker to set its value, plus the AI-derived metrics and history.
/// Lives in Settings (not Progress) so it sits with the other body inputs.
struct BodyMeasurementsDetailView: View {
    @Environment(BodyMeasurementStore.self) private var store
    @AppStorage("heightUnit") private var heightUnitRaw = "ftin"
    let gender: Gender
    let heightCm: Double

    private var useMetric: Bool { heightUnitRaw == "cm" }

    @State private var editingSite: BodyMeasurement.Site?
    @State private var showHistory = false

    private var latest: BodyMeasurement? { store.latestEntry }
    private var unit: String { useMetric ? "cm" : "in" }

    private func displayValue(_ site: BodyMeasurement.Site) -> String {
        guard let cm = latest?.value(for: site) else { return String(localized: "Not set") }
        return useMetric ? String(format: "%.0f cm", cm) : String(format: "%.0f in", cm / 2.54)
    }

    var body: some View {
        List {
            Section {
                ForEach(BodyMeasurement.Site.allCases) { site in
                    Button {
                        editingSite = site
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: "ruler")
                                .foregroundStyle(AppColors.calorie)
                                .frame(width: 22)
                            Text(site.label)
                                .foregroundStyle(.primary)
                            Spacer()
                            Text(displayValue(site))
                                .foregroundStyle(.secondary)
                            Image(systemName: "chevron.right")
                                .font(.caption)
                                .foregroundStyle(.tertiary)
                        }
                    }
                    .buttonStyle(.plain)
                }
            } header: {
                Text("Measurements")
            } footer: {
                Text("Optional. Fud AI turns these into waist-to-hip, waist-to-height, body-fat %, and frame size, and reads them when it recalculates your goals and in Coach.")
            }
            .listRowBackground(AppColors.appCard)

            if let latest {
                let chips = derivedMetricChips(latest, gender: gender, heightCm: heightCm)
                if !chips.isEmpty {
                    Section("Derived") {
                        ForEach(chips, id: \.label) { chip in
                            HStack {
                                Text(chip.label)
                                Spacer()
                                Text(chip.value)
                                    .foregroundStyle(AppColors.calorie)
                                    .fontWeight(.semibold)
                            }
                        }
                    }
                    .listRowBackground(AppColors.appCard)
                }
            }

            if store.entries.count > 1 {
                Section {
                    Button {
                        showHistory = true
                    } label: {
                        HStack {
                            Text("Measurement History")
                                .foregroundStyle(.primary)
                            Spacer()
                            Text("\(store.entries.count)")
                                .foregroundStyle(.secondary)
                            Image(systemName: "chevron.right")
                                .font(.caption)
                                .foregroundStyle(.tertiary)
                        }
                    }
                    .buttonStyle(.plain)
                }
                .listRowBackground(AppColors.appCard)
            }
        }
        .scrollContentBackground(.hidden)
        .background(AppColors.appBackground)
        .navigationTitle("Body Measurements")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $editingSite) { site in
            MeasurementEditSheet(
                site: site,
                currentCm: latest?.value(for: site),
                onSave: { cm in store.setValue(site, cm: cm) },
                onClear: { store.setValue(site, cm: nil) }
            )
        }
        .sheet(isPresented: $showHistory) {
            AllBodyMeasurementsHistoryView(
                entries: store.sortedEntries,
                gender: gender,
                heightCm: heightCm,
                useMetric: useMetric,
                onDelete: { entry in store.deleteEntry(entry) }
            )
        }
    }
}

/// Editor for one measurement site. The cm|in switcher persists the shared
/// length standard (same pref as the Height editor), and — matching the
/// height/weight editors — flipping it converts the value currently on the
/// wheel (clamped into the destination wheel's rows) instead of re-seeding.
private struct MeasurementEditSheet: View {
    let site: BodyMeasurement.Site
    let hasCurrent: Bool
    let onSave: (Double) -> Void
    let onClear: () -> Void

    @AppStorage("heightUnit") private var heightUnitRaw = "ftin"
    @State private var displayValue: Int

    init(
        site: BodyMeasurement.Site,
        currentCm: Double?,
        onSave: @escaping (Double) -> Void,
        onClear: @escaping () -> Void
    ) {
        self.site = site
        self.hasCurrent = currentCm != nil
        self.onSave = onSave
        self.onClear = onClear
        let metric = UserDefaults.standard.string(forKey: "heightUnit") == "cm"
        let seed = currentCm.map { metric ? Int($0.rounded()) : Int(($0 / 2.54).rounded()) } ?? (metric ? 80 : 32)
        _displayValue = State(initialValue: seed)
    }

    private var useMetric: Bool { heightUnitRaw == "cm" }

    // Converts in the binding's setter so the new unit and the converted value
    // land in the same update — the re-keyed wheel below then seeds correctly.
    private var unitSelection: Binding<String> {
        Binding(
            get: { heightUnitRaw },
            set: { newValue in
                guard newValue != heightUnitRaw else { return }
                if newValue == "cm" {
                    displayValue = min(250, max(10, Int((Double(displayValue) * 2.54).rounded())))
                } else {
                    displayValue = min(100, max(4, Int((Double(displayValue) / 2.54).rounded())))
                }
                heightUnitRaw = newValue
            }
        )
    }

    var body: some View {
        VStack(spacing: 0) {
            Picker("Unit", selection: unitSelection) {
                Text("cm").tag("cm")
                Text("in").tag("ftin")
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 24)
            .padding(.top, 20)

            NutritionPickerSheet(
                label: site.label,
                unit: lengthUnit(useMetric: useMetric),
                currentValue: displayValue,
                range: useMetric ? 10...250 : 4...100,
                step: 1,
                onSave: { value in onSave(useMetric ? Double(value) : Double(value) * 2.54) },
                onResetToAuto: hasCurrent ? onClear : nil,
                resetLabel: String(localized: "Clear", table: "BodyMeasurements"),
                onValueChange: { displayValue = $0 }
            )
            // Re-key so a unit flip rebuilds the wheel seeded with the value
            // converted above (its selection state is set once, in init).
            .id(heightUnitRaw)
        }
    }
}

/// Full history with swipe-to-delete, mirroring AllWeightHistoryView.
struct AllBodyMeasurementsHistoryView: View {
    let entries: [BodyMeasurement]
    let gender: Gender
    let heightCm: Double
    let useMetric: Bool
    let onDelete: (BodyMeasurement) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var pendingDeletion: BodyMeasurement?
    @State private var visibleEntries: [BodyMeasurement] = []

    var body: some View {
        NavigationStack {
            List {
                ForEach(visibleEntries) { entry in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(weightHistoryFormatter.string(from: entry.date))
                            .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        Text(summary(entry))
                            .font(.system(.caption, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                    .swipeActions(edge: .trailing) {
                        Button(role: .destructive) {
                            pendingDeletion = entry
                        } label: {
                            Label("Delete", systemImage: "trash")
                        }
                    }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Measurement History")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .onAppear { visibleEntries = entries }
        .alert("Delete Measurement", isPresented: Binding(
            get: { pendingDeletion != nil },
            set: { if !$0 { pendingDeletion = nil } }
        )) {
            Button("Cancel", role: .cancel) { pendingDeletion = nil }
            Button("Delete", role: .destructive) {
                if let entry = pendingDeletion {
                    visibleEntries.removeAll { $0.id == entry.id }
                    onDelete(entry)
                }
                pendingDeletion = nil
            }
        } message: {
            if let entry = pendingDeletion {
                Text("Remove \(weightHistoryFormatter.string(from: entry.date))'s measurements?")
            }
        }
    }

    private func summary(_ m: BodyMeasurement) -> String {
        let sites = measurementSites(m).map { "\($0.label) \(displayLength($0.cm, useMetric: useMetric))" }
        if let bf = m.usNavyBodyFatPercent(gender: gender, heightCm: heightCm) {
            let percent = String(format: "%.0f%%", bf)
            return (sites + [String(localized: "BF \(percent)", table: "BodyMeasurements")]).joined(separator: " · ")
        }
        return sites.joined(separator: " · ")
    }
}
