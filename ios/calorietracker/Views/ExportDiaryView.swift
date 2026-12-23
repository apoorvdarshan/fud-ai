import SwiftUI
import UIKit

/// Export the food diary as JSON / Markdown / CSV over a chosen date range,
/// then hand the file to the system share sheet.
struct ExportDiaryView: View {
    @Environment(FoodStore.self) private var foodStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(WeightStore.self) private var weightStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(\.dismiss) private var dismiss
    @AppStorage("weekStartsOnMonday") private var weekStartsOnMonday = true

    @State private var range: DiaryExportRange = .thisWeek
    @State private var format: DiaryExportFormat = .json
    @State private var customStart: Date = Calendar.current.date(byAdding: .day, value: -7, to: .now) ?? .now
    @State private var customEnd: Date = .now

    @State private var emptyNotice = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Range") {
                    Picker("Range", selection: $range) {
                        ForEach(DiaryExportRange.allCases) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.menu)
                    .tint(AppColors.calorie)

                    if range == .custom {
                        DatePicker("From", selection: $customStart, displayedComponents: .date)
                            .tint(AppColors.calorie)
                        DatePicker("To", selection: $customEnd, displayedComponents: .date)
                            .tint(AppColors.calorie)
                    }
                }
                .listRowBackground(AppColors.appCard)

                Section("Format") {
                    Picker("Format", selection: $format) {
                        ForEach(DiaryExportFormat.allCases) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.segmented)
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    Button {
                        exportNow()
                    } label: {
                        Label("Export", systemImage: "square.and.arrow.up")
                            .labelStyle(.titleAndIcon)
                    }
                    .buttonStyle(AppPrimaryButtonStyle())
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                } footer: {
                    Text("Exports your logged meals, nutrition totals, water intake, and body weight as a file you can save or send to another app.")
                }
            }
            .settingsList()
            .navigationTitle("Export Food Diary")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .alert("Nothing to export", isPresented: $emptyNotice) {
                Button("OK", role: .cancel) {}
            } message: {
                Text("There are no food, water, or weight entries in the selected range.")
            }
        }
    }

    private func exportNow() {
        let (start, end) = DiaryExporter.resolve(
            range, customStart: customStart, customEnd: customEnd, foodStore: foodStore,
            waterEntries: waterStore.entries, weightEntries: weightStore.entries, weekStartsOnMonday: weekStartsOnMonday
        )
        guard let (name, data) = DiaryExporter.build(
            from: start, to: end, format: format, foodStore: foodStore, profile: profileStore.profile,
            waterEntries: waterStore.entries, weightEntries: weightStore.entries
        ) else {
            emptyNotice = true
            return
        }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(name)
        do {
            try data.write(to: url, options: .atomic)
            Self.presentShareSheet(for: url)
        } catch {
            emptyNotice = true
        }
    }

    /// Present the system share sheet directly via UIKit. A UIActivityViewController
    /// must be *presented*, not embedded in a SwiftUI `.sheet` (doubly so from inside
    /// another sheet), which renders blank.
    private static func presentShareSheet(for url: URL) {
        let av = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        guard let scene = UIApplication.shared.connectedScenes
                .compactMap({ $0 as? UIWindowScene })
                .first(where: { $0.activationState == .foregroundActive }) ?? UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first,
              let window = scene.windows.first(where: { $0.isKeyWindow }) ?? scene.windows.first,
              var top = window.rootViewController else { return }
        while let presented = top.presentedViewController { top = presented }
        if let pop = av.popoverPresentationController {
            pop.sourceView = top.view
            pop.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.maxY - 40, width: 0, height: 0)
            pop.permittedArrowDirections = []
        }
        top.present(av, animated: true)
    }
}
