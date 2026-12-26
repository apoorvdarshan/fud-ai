import SwiftUI

/// Opens the extra headers of the custom provider, and says how many there are. Other providers have none.
struct CustomHeadersRow: View {
    let provider: AIProvider
    let changed: () -> Void
    @State private var isOpen = false

    var body: some View {
        if provider == .customOpenAI {
            let count = AIProviderSettings.customHeaders.count
            Button { isOpen = true } label: {
                HStack(spacing: 8) {
                    SettingsLabel(Text("Custom Headers", tableName: "CustomHeaders"), systemImage: "curlybraces")
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if count > 0 { Text(count, format: .number).foregroundStyle(.secondary) }
                    SettingsChevron()
                }
            }
            .tint(.primary)
            .accessibilityIdentifier("settings.ai.headers")
            .sheet(isPresented: $isOpen) { CustomHeadersEditor(saved: changed) }
        }
    }
}

extension AIProvider {
    /// Changes with the headers, for the `id` of a `ConnectionTest`.
    var headersID: Int { self == .customOpenAI ? AIProviderSettings.customHeaders.hashValue : 0 }
}

private struct CustomHeadersEditor: View {
    private struct Row: Identifiable {
        let id = UUID()
        var header = CustomHeader()
    }

    let saved: () -> Void
    @State private var rows: [Row]
    /// Shown after Save was tapped, until something changes.
    @State private var problem: (row: UUID, kind: CustomHeaders.Problem)?
    @State private var failed = false
    @Environment(\.dismiss) private var dismiss

    init(saved: @escaping () -> Void) {
        self.saved = saved
        let headers = AIProviderSettings.customHeaders
        _rows = State(initialValue: headers.isEmpty ? [Row()] : headers.map { Row(header: $0) })
    }

    var body: some View {
        NavigationStack {
            Form {
                ForEach($rows) { $row in
                    Section {
                        HStack {
                            field(Text("Name", tableName: "CustomHeaders"), $row.header.name)
                            Button { remove(row.id) } label: {
                                Image(systemName: "trash")
                                    .font(.system(size: 15, weight: .medium))
                                    .foregroundStyle(Color.secondary)
                                    .frame(width: 44, height: 44)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel(Text("Remove"))
                        }
                        field(Text("Value", tableName: "CustomHeaders"), $row.header.value)
                        if let problem, problem.row == row.id { SettingsNotice(text: problem.kind.text, color: .red) }
                    }
                }
                .listRowBackground(AppColors.appCard)
                Section {
                    if rows.count < CustomHeaders.maxCount {
                        Button { withAnimation { rows.append(Row()) } } label: {
                            SettingsLabel(Text("Add Header", tableName: "CustomHeaders"), systemImage: "plus")
                        }
                    }
                    if failed { SettingsNotice(text: Text("Couldn't save this change. Try again."), color: .red) }
                } footer: {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Headers are extra information sent with every AI request to your own server. Add them only if the server asks for them. All models of the custom provider share them, and they are stored like your API key.", tableName: "CustomHeaders")
                        Text("Write {{session_id}} in a value to send an ID there. It stays the same for one Coach chat or one food analysis.", tableName: "CustomHeaders")
                    }
                }
                .listRowBackground(AppColors.appCard)
            }
            .settingsList()
            .navigationTitle(Text("Custom Headers", tableName: "CustomHeaders"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save", action: save) }
            }
        }
        .onChange(of: rows.map(\.header)) { problem = nil }
    }

    private func field(_ name: Text, _ text: Binding<String>) -> some View {
        TextField(text: text) { name }
            .textFieldStyle(.plain).keyboardType(.asciiCapable)
            .textInputAutocapitalization(.never).autocorrectionDisabled()
            .appField()
    }

    private func remove(_ id: UUID) {
        withAnimation { rows.removeAll { $0.id == id } }
    }

    private func save() {
        let filled = rows.map { ($0.id, CustomHeaders.cleaned([$0.header]).first) }.filter { $0.1 != nil }
        let headers = filled.compactMap(\.1)
        for index in headers.indices {
            guard let kind = CustomHeaders.problem(headers, at: index) else { continue }
            problem = (filled[index].0, kind)
            return
        }
        failed = !AIProviderSettings.setCustomHeaders(headers)
        guard !failed else { return }
        saved()
        dismiss()
    }
}

private extension CustomHeaders.Problem {
    var text: Text {
        switch self {
        case .name: Text("Use only letters, numbers and dashes in the name.", tableName: "CustomHeaders")
        case .notAllowed: Text("The app sets this header itself, so it can’t be changed.", tableName: "CustomHeaders")
        case .repeated: Text("This header is already in the list.", tableName: "CustomHeaders")
        case .value: Text("Enter a value with plain letters, numbers and symbols only.", tableName: "CustomHeaders")
        case .tooLong: Text("This header is too long.", tableName: "CustomHeaders")
        }
    }
}
