import SwiftUI

/// One filter of the library or the picker. In use it is filled and names its value.
struct ExerciseFilterChip: View {
    let title: String
    let value: String
    let systemImage: String
    let isActive: Bool

    var body: some View {
        HStack(spacing: 6) {
            Image(systemName: systemImage)
                .foregroundStyle(isActive ? AppColors.onCalorie : AppColors.calorie)
            Text(ExerciseLabels.term(title))
                .fontWeight(isActive ? .regular : .semibold)
            if isActive { Text(ExerciseLabels.term(value)) }
            Image(systemName: "chevron.down")
                .font(.caption2.weight(.bold))
                .foregroundStyle(isActive ? AppColors.onCalorie : Color.secondary)
        }
        .exerciseChip(isActive: isActive)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(ExerciseLabels.term(title))
        .accessibilityValue(ExerciseLabels.term(value))
    }
}

private extension View {
    /// The look of `AppChip`, for the label of a menu.
    func exerciseChip(isActive: Bool = false) -> some View {
        font(.system(.subheadline, design: .rounded, weight: .semibold))
            .lineLimit(1)
            .foregroundStyle(isActive ? AppColors.onCalorie : Color.primary)
            .padding(.horizontal, 14)
            .frame(minHeight: 40)
            .background(isActive ? AppColors.calorie : AppColors.appCard, in: Capsule())
            .frame(minHeight: 44)
            .contentShape(Capsule())
    }
}

/// How many exercises there are, and how they are sorted.
struct ExerciseResultsHeader: View {
    let count: Int
    @Binding var selectedSort: ExerciseLibrarySort
    let canReset: Bool
    let onReset: () -> Void

    var body: some View {
        // One line where the count fits, if need be a little smaller; else it goes above the buttons.
        ViewThatFits(in: .horizontal) {
            oneLine(.headline)
            oneLine(.subheadline)
            oneLine(.footnote)
            VStack(alignment: .leading, spacing: 0) {
                title(.headline)
                ViewThatFits(in: .horizontal) {
                    controls
                    controls.dynamicTypeSize(...DynamicTypeSize.large)
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
    }

    private func oneLine(_ style: Font.TextStyle) -> some View {
        HStack(spacing: 8) {
            title(style).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            controls
        }
    }

    private func title(_ style: Font.TextStyle) -> some View {
        Text("\(count) exercises").font(.system(style, design: .rounded, weight: .bold))
    }

    private var controls: some View {
        HStack(spacing: 8) {
            Button(action: onReset) {
                // Not a Label: inside the picker's list that would show only its icon.
                HStack(spacing: 6) {
                    Image(systemName: "arrow.counterclockwise").accessibilityHidden(true)
                    Text("Reset")
                }
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .foregroundStyle(canReset ? AppColors.calorie : Color.secondary)
                .lineLimit(1)
                .padding(.horizontal, 6)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
                .fixedSize()
            }
            .buttonStyle(.plain)
            .disabled(!canReset)

            Menu {
                ForEach(ExerciseLibrarySort.allCases) { sort in
                    Button {
                        selectedSort = sort
                    } label: {
                        if selectedSort == sort {
                            Label(sort.title, systemImage: "checkmark")
                        } else {
                            Text(sort.title)
                        }
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "arrow.up.arrow.down").foregroundStyle(AppColors.calorie)
                    Text(selectedSort.title)
                }
                .exerciseChip()
                .fixedSize()
            }
            .buttonStyle(.plain)
            .fixedSize()
            .disabled(count == 0)
            .accessibilityLabel("Sort")
            .accessibilityValue(selectedSort.title)
        }
    }
}

extension ExerciseLibraryItem {
    /// The level, or whatever the list is sorted by when the row doesn't show it anyway.
    func sortDetail(_ sort: ExerciseLibrarySort) -> String {
        switch sort {
        case .secondaryMuscles: secondaryMusclesTitle
        case .category: ExerciseLabels.term(category)
        case .force: ExerciseLabels.term(force)
        case .mechanic: ExerciseLabels.term(mechanic)
        case .name, .level, .primaryMuscles, .rawEquipment: ExerciseLabels.term(rawLevel)
        }
    }
}

struct WorkoutLogPickerRow: View {
    let item: ExerciseLibraryItem
    /// Stands after the muscle and the equipment.
    var detail: String?
    let isSelected: Bool
    let isSaved: Bool
    let action: () -> Void
    let toggleSaved: () -> Void
    let previewAction: () -> Void
    @Environment(\.dynamicTypeSize) private var typeSize

    private var facts: [String] {
        [item.primaryMusclesTitle, ExerciseLabels.term(item.rawEquipment)] + (detail.map { [$0] } ?? [])
    }

    var body: some View {
        HStack(spacing: 0) {
            Button(action: action) {
                HStack(spacing: 12) {
                    AnimatedExerciseVisual(
                        exerciseName: item.name,
                        imagePaths: item.imagePaths,
                        height: 56,
                        fillsWidth: false,
                        allowsDerivedImageLookup: false,
                        animatesFrames: false
                    )
                    .frame(width: 56, height: 56)
                    .layoutPriority(0)
                    .accessibilityHidden(true)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(item.displayName)
                            .font(.system(.body, design: .rounded, weight: .semibold))
                            .foregroundStyle(.primary)
                            .lineLimit(typeSize.isAccessibilitySize ? nil : 2)

                        Text(verbatim: facts.joined(separator: " - "))
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                            .lineLimit(typeSize.isAccessibilitySize ? nil : detail == nil ? 1 : 2)
                            .minimumScaleFactor(0.8)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .layoutPriority(1)

                    Image(systemName: isSelected ? "checkmark.circle.fill" : "plus.circle")
                        .font(.system(size: 22, weight: .medium))
                        .foregroundStyle(isSelected ? Color.workoutAccent : Color.secondary)
                        .frame(width: 36, height: 44)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text(verbatim: ([item.displayName] + facts).joined(separator: ", ")))
            .accessibilityValue(isSelected ? "Added" : "Not added")
            .accessibilityHint(isSelected ? "Double tap to remove from this day" : "Double tap to add to this day")

            Button(action: toggleSaved) {
                Image(systemName: isSaved ? "bookmark.fill" : "bookmark")
                    .font(.system(size: 17, weight: .medium))
                    .foregroundStyle(isSaved ? Color.workoutAccent : Color.secondary)
                    .frame(width: 38, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isSaved ? "Unsave exercise" : "Save exercise")
            .accessibilityHint(isSaved ? "Removes this exercise from Saved" : "Adds this exercise to Saved")

            Button(action: previewAction) {
                Image(systemName: "info.circle")
                    .font(.system(size: 19, weight: .medium))
                    .foregroundStyle(.secondary)
                    .frame(width: 38, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Preview \(item.displayName)")
            // The icon, not its touch area, lines up with the card's edge.
            .padding(.trailing, -9)
        }
    }
}

struct WorkoutLogPreviewActionBar: View {
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label(
                isSelected ? "Remove from day" : "Add exercise",
                systemImage: isSelected ? "checkmark.circle.fill" : "plus.circle.fill"
            )
        }
        .buttonStyle(WorkoutPreviewActionStyle(isSelected: isSelected))
        .padding(.horizontal, AppLayout.sideMargin)
        .padding(.top, 10)
        .padding(.bottom, 12)
        .background(AppColors.appBackground)
    }
}

/// Adding is the main action; once it is added, taking it off again is the quiet one.
private struct WorkoutPreviewActionStyle: PrimitiveButtonStyle {
    let isSelected: Bool

    @ViewBuilder
    func makeBody(configuration: Configuration) -> some View {
        if isSelected {
            Button(configuration).buttonStyle(AppSecondaryButtonStyle())
        } else {
            Button(configuration).buttonStyle(AppPrimaryButtonStyle())
        }
    }
}
