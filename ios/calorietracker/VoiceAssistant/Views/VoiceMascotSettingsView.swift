import SwiftUI

struct VoiceMascotGallery: View {
    let preferences: VoiceMascotPreferences
    let select: (VoiceMascot) -> Void
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6),
                                  count: typeSize.isAccessibilitySize ? 2 : 3), spacing: 6) {
            ForEach(VoiceMascot.allCases) { mascot in
                let selected = preferences.selected == mascot
                let profile = preferences.profile(for: mascot)
                let shape = RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
                let title = mascot == .orb ? Text("Classic Orb", tableName: "VoiceMascot") : Text(verbatim: mascot.displayName)
                Button { select(mascot) } label: {
                    VStack(spacing: 2) {
                        VoiceMascotView(mode: .idle, profile: profile)
                            .frame(height: 55)
                        title
                            .font(.caption2.weight(selected ? .bold : .medium))
                            .multilineTextAlignment(.center)
                            .lineLimit(2, reservesSpace: true)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(.horizontal, 2)
                    .padding(.vertical, 6)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .foregroundStyle(.primary)
                    .background(selected ? AppColors.calorie.opacity(0.1) : Color.primary.opacity(0.04), in: shape)
                    .overlay {
                        if selected { shape.strokeBorder(AppColors.calorie, lineWidth: 1.5) }
                    }
                    .overlay(alignment: .topTrailing) {
                        if selected {
                            Image(systemName: "checkmark.circle.fill")
                                .font(.caption2.weight(.bold))
                                .foregroundStyle(AppColors.calorie)
                                .padding(4)
                                .accessibilityHidden(true)
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(title)
                .accessibilityAddTraits(selected ? .isSelected : [])
                .accessibilityIdentifier("settings.voiceMascot.gallery.\(mascot.rawValue)")
            }
        }
        .padding(.vertical, 4)
    }
}

struct VoiceMascotSettingsView: View {
    @AppStorage(VoiceMascotPreferences.storageKey) private var stored = ""
    @State private var nameDraft = ""
    @FocusState private var editingName: Bool

    private var preferences: VoiceMascotPreferences { .decode(stored) }

    var body: some View {
        let profile = preferences.profile
        List {
            Section {
                VStack(spacing: 3) {
                    VoiceMascotView(mode: .idle, profile: profile)
                        .frame(width: 132, height: 132)
                    Text(verbatim: profile.name)
                        .font(.system(.title3, design: .rounded, weight: .bold))
                }
                .frame(maxWidth: .infinity)
                .listRowSeparator(.hidden, edges: .bottom)
                VStack(alignment: .leading, spacing: 6) {
                    Text("Name")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .accessibilityHidden(true)
                    TextField("Name", text: $nameDraft, prompt: Text(verbatim: profile.mascot.displayName))
                        .focused($editingName)
                        .submitLabel(.done)
                        .onSubmit(saveName)
                        .onChange(of: nameDraft) { _, value in
                            if value.count > 100 { nameDraft = String(value.prefix(100)) }
                        }
                        .accessibilityIdentifier("settings.voiceMascot.name")
                        .appField()
                }
                .padding(.vertical, 6)
                .listRowSeparator(.hidden, edges: .top)
                if nameDraft != profile.options.name {
                    Button("Save", action: saveName)
                        .buttonStyle(AppSecondaryButtonStyle())
                        .padding(.vertical, 6)
                }
                Picker(selection: option(\.color)) {
                    ForEach(VoiceMascotColor.allCases, id: \.self) { color in
                        Text(color.title).tag(color)
                    }
                } label: {
                    Text("Color", tableName: "VoiceMascot")
                }
                .tint(.secondary)
                .accessibilityIdentifier("settings.voiceMascot.color")
                Picker(selection: option(\.personality)) {
                    ForEach(VoiceMascotPersonality.allCases, id: \.self) { personality in
                        Text(personality.title).tag(personality)
                    }
                } label: {
                    Text("Personality", tableName: "VoiceMascot")
                }
                .tint(.secondary)
                .accessibilityIdentifier("settings.voiceMascot.personality")
            } footer: {
                Text("Changes apply to the next conversation.", tableName: "VoiceMascot")
            }
            .listRowBackground(AppColors.appCard)
        }
        .settingsList()
        .navigationTitle(Text("Mascot", tableName: "VoiceMascot"))
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { nameDraft = preferences.profile.options.name }
    }

    private func option<Value>(_ path: WritableKeyPath<VoiceMascotOptions, Value>) -> Binding<Value> {
        Binding(
            get: { preferences.profile.options[keyPath: path] },
            set: { value in
                var updated = preferences
                updated.edit { $0[keyPath: path] = value }
                stored = updated.encoded
            }
        )
    }

    private func saveName() {
        var updated = preferences
        updated.edit { $0.name = nameDraft }
        stored = updated.encoded
        nameDraft = updated.profile.options.name
        editingName = false
    }
}
