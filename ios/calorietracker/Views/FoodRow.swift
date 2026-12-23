import SwiftUI

// MARK: - Food Row
struct FoodRow: View {
    let entry: FoodEntry
    var compactMetadata = false
    var onPreview: ((FullScreenImagePreview) -> Void)? = nil
    @Environment(FoodStore.self) private var foodStore
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @State private var imagePreview: FullScreenImagePreview?
    @State private var thumbnailPhotoID: FoodEntryPhoto.ID?

    private var servingText: String? {
        guard let grams = entry.servingSizeGrams else {
            let quantity = entry.reviewSelectedServingQuantity ?? 1
            let quantityText = ServingUnitEditor.formatQuantity(quantity)
            return "\(quantityText) \(String(localized: "Serving"))"
        }
        let formatted = grams == grams.rounded() ? "\(Int(grams))" : String(format: "%.1f", grams)
        if let selectedUnit = entry.selectedServingUnit,
           let quantity = entry.selectedServingQuantity,
           quantity > 0 {
            let option = ServingUnitOption.option(matching: selectedUnit, in: entry.servingUnitOptions)
            if !option.isGramUnit {
                let quantityText = ServingUnitEditor.formatQuantity(quantity)
                return "\(quantityText) \(option.displayUnit(for: quantity)) (~\(formatted)g)"
            }
        }
        return "\(formatted)g"
    }

    /// At the accessibility text sizes everything stands on its own line.
    private var stacks: Bool { dynamicTypeSize.isAccessibilitySize }

    var body: some View {
        HStack(alignment: stacks ? .top : .center, spacing: DiaryRowLayout.spacing) {
            VStack(spacing: 3) {
                thumbnail
                if compactMetadata, !stacks {
                    // No wider than the photo, so every row's text starts at the same place.
                    timeLabel
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                        .frame(width: DiaryRowLayout.iconColumn)
                }
            }
            info
        }
        .fullScreenImagePreview($imagePreview)
    }

    @ViewBuilder
    private var thumbnail: some View {
        if !entry.thumbnailPhotoCandidates.isEmpty {
            Button {
                Task {
                    let preview = await FoodEntryPhotoLoader.viewerPreview(for: entry, matching: thumbnailPhotoID)
                    guard let preview else { return }
                    await MainActor.run {
                        if let onPreview {
                            onPreview(preview)
                        } else {
                            imagePreview = preview
                        }
                    }
                }
            } label: {
                FoodEntryThumbnailView(
                    photos: entry.thumbnailPhotoCandidates,
                    additionalCount: entry.listThumbnailAdditionalPhotoCount,
                    size: DiaryRowLayout.iconColumn,
                    onPhotoLoaded: { thumbnailPhotoID = $0 }
                )
            }
            .buttonStyle(.plain)
            .accessibilityLabel("View full photo")
        } else if let emoji = entry.emoji {
            Text(emoji)
                .font(.system(size: 27))
                .frame(width: DiaryRowLayout.iconColumn, height: DiaryRowLayout.iconColumn)
                .background(Color.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        } else {
            Image(systemName: "fork.knife")
                .font(.title3.weight(.semibold))
                .foregroundStyle(AppColors.food)
                .frame(width: DiaryRowLayout.iconColumn, height: DiaryRowLayout.iconColumn)
                .background(AppColors.food.opacity(0.14), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
    }

    private var info: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                HStack(spacing: 4) {
                    Text(entry.name)
                        .font(.system(.body, design: .rounded, weight: .medium))
                        .fixedSize(horizontal: false, vertical: true)
                    if foodStore.isFavorite(entry) {
                        Image(systemName: "heart.fill")
                            .font(.caption2)
                            .foregroundStyle(AppColors.calorie)
                    }
                }
                Spacer(minLength: 0)
                if !compactMetadata, !stacks { timeLabel }
            }

            servingLabel

            let macros = [
                MacroAmount(label: String(localized: "P", comment: "Abbreviation for protein."), value: entry.protein),
                MacroAmount(label: String(localized: "C", comment: "Abbreviation for carbs."), value: entry.carbs),
                MacroAmount(label: String(localized: "F", comment: "Abbreviation for fat."), value: entry.fat)
            ]
            if stacks {
                VStack(alignment: .leading, spacing: 0) { macros[0]; macros[1]; macros[2] }
                timeLabel
            } else {
                HStack(spacing: 10) { macros[0]; macros[1]; macros[2] }
            }
        }
    }

    private var timeLabel: some View {
        Text(entry.timeString)
            .font(.system(.caption, design: .rounded))
            .foregroundStyle(.secondary)
    }

    private var servingLabel: some View {
        let layout = stacks
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2))
            : AnyLayout(HStackLayout(spacing: 6))
        return layout {
            Text(energyUnit.format(kcal: entry.calories))
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .foregroundStyle(AppColors.calorie)
            if let serving = servingText {
                if !stacks { Text("·").foregroundStyle(.tertiary) }
                Text(serving)
                    .font(.system(.caption, design: .rounded))
                    .foregroundStyle(.secondary)
            }
        }
    }
}

struct MacroAmount: View {
    let label: String
    let value: Double

    var body: some View {
        Text("\(label) \(MacroValueFormatter.withUnit(value))")
            .font(.system(.caption, design: .rounded))
            .monospacedDigit()
            .foregroundStyle(.secondary)
    }
}
