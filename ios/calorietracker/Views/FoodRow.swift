import SwiftUI

// MARK: - Food Row
struct FoodRow: View {
    let entry: FoodEntry
    var compactMetadata = false
    var onPreview: ((FullScreenImagePreview) -> Void)? = nil
    @Environment(FoodStore.self) private var foodStore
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

    var body: some View {
        HStack(spacing: 12) {
            // Thumbnail — tap opens full-screen viewer without opening edit.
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
                        onPhotoLoaded: { thumbnailPhotoID = $0 }
                    )
                }
                .buttonStyle(.plain)
                .accessibilityLabel("View full photo")
            } else if let emoji = entry.emoji {
                Text(emoji)
                    .font(.system(size: 28))
                    .frame(width: 56, height: 56)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            } else {
                Image(systemName: "fork.knife")
                    .font(.title3)
                    .foregroundStyle(AppColors.calorie)
                    .frame(width: 56, height: 56)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }

            // Info
            VStack(alignment: .leading, spacing: 3) {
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
                    Spacer()
                    if !compactMetadata { timeLabel }
                }

                if compactMetadata {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 8) { servingLabel; timeLabel }
                        VStack(alignment: .leading, spacing: 2) { servingLabel; timeLabel }
                    }
                } else {
                    servingLabel
                }

                HStack(spacing: 8) {
                    MacroPill(label: String(localized: "P", comment: "Abbreviation for protein."), value: entry.protein)
                    MacroPill(label: String(localized: "C", comment: "Abbreviation for carbs."), value: entry.carbs)
                    MacroPill(label: String(localized: "F", comment: "Abbreviation for fat."), value: entry.fat)
                }
            }
        }
        .padding(.vertical, 4)
        .fullScreenImagePreview($imagePreview)
    }

    private var timeLabel: some View {
        Text(entry.timeString)
            .font(.system(.caption, design: .rounded))
            .foregroundStyle(.secondary)
    }

    private var servingLabel: some View {
        HStack(spacing: 6) {
            Text(energyUnit.format(kcal: entry.calories))
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .foregroundStyle(AppColors.calorie)
            if let serving = servingText {
                Text("·").foregroundStyle(.tertiary)
                Text(serving)
                    .font(.system(.caption, design: .rounded))
                    .foregroundStyle(.secondary)
            }
        }
    }
}

struct MacroPill: View {
    let label: String
    let value: Double

    var body: some View {
        Text("\(label) \(MacroValueFormatter.withUnit(value))")
            .font(.system(.caption2, design: .rounded, weight: .medium))
            .foregroundStyle(.secondary)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(AppColors.calorie.opacity(0.08), in: Capsule())
    }
}
