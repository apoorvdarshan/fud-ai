import SwiftUI

/// Changes what stands for a food on its edit page: an emoji from the grid, one typed on the
/// keyboard, or a photo. Android has the same page in ui/home/FoodIconSheet.kt.
struct FoodIconPicker: View {
    enum PhotoSource { case camera, library }

    static let table = "FoodEmoji"

    let selected: String?
    let onEmoji: (String) -> Void
    let onPhoto: (PhotoSource) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var typed = ""
    @State private var emojis: [String] = []

    var body: some View {
        NavigationStack {
            List {
                Section {
                    photoButton("Camera", systemImage: "camera.fill", source: .camera)
                    photoButton("Photos", systemImage: "photo.on.rectangle", source: .library)
                } header: {
                    Text("Add Photo")
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    TextField(text: $typed) { Text("Type any emoji", tableName: Self.table) }
                        .autocorrectionDisabled()
                        .accessibilityIdentifier("food.icon.typed")
                        .onChange(of: typed) { _, text in
                            guard !text.isEmpty else { return }
                            if let emoji = FoodEmoji.last(in: text) { choose(emoji) }
                        }
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 44), spacing: 4)], spacing: 4) {
                        ForEach(emojis, id: \.self) { emoji in
                            Button { choose(emoji) } label: {
                                Text(emoji)
                                    .font(.system(size: 28))
                                    .frame(maxWidth: .infinity, minHeight: 44)
                                    .background(
                                        emoji == selected ? AppColors.calorie.opacity(0.18) : .clear,
                                        in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
                                    )
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.borderless)
                            .accessibilityAddTraits(emoji == selected ? .isSelected : [])
                        }
                    }
                    .listRowInsets(EdgeInsets(top: 8, leading: 10, bottom: 8, trailing: 10))
                } header: {
                    Text("Choose an emoji", tableName: Self.table)
                }
                .listRowBackground(AppColors.appCard)
            }
            .settingsList()
            .navigationTitle(Text("Food Icon", tableName: Self.table))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .task { emojis = await Task.detached { FoodEmojiList.bundled.emojis }.value }
    }

    private func photoButton(_ title: LocalizedStringKey, systemImage: String, source: PhotoSource) -> some View {
        Button {
            onPhoto(source)
            dismiss()
        } label: {
            Label(title, systemImage: systemImage)
        }
        .labelStyle(FoodActionLabelStyle())
    }

    private func choose(_ emoji: String) {
        onEmoji(emoji)
        dismiss()
    }
}

/// Settings → App Settings: the switch for the emojis of barcode and manual foods.
struct AutomaticFoodEmojiRow: View {
    @AppStorage(AutomaticFoodEmoji.enabledKey) private var isEnabled = true

    var body: some View {
        let title = String(localized: "Automatic Food Emojis", table: FoodIconPicker.table)
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                SettingsLabel(Text(title), systemImage: "face.smiling")
                Spacer()
                Toggle(title, isOn: $isEnabled)
                    .labelsHidden()
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.automaticFoodEmojis")
            }
            Text("Finds an emoji for foods you scan or enter by hand. The food’s name is sent to the AI you chose. With hosted AI, your phone picks it and no scan is used.", tableName: FoodIconPicker.table)
                .settingsDetail()
        }
    }
}
