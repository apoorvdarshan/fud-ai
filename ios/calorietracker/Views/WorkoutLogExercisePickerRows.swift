import SwiftUI

struct WorkoutLogFilterPill: View {
    let title: String
    let value: String
    let systemImage: String
    let isActive: Bool

    var body: some View {
        HStack(spacing: 9) {
            Image(systemName: systemImage)
                .font(.system(size: 14, weight: .bold))
                .foregroundStyle(isActive ? Color.workoutAccent : Color.workoutSecondaryAccent)
                .frame(width: 18)

            VStack(alignment: .leading, spacing: 1) {
                Text(ExerciseLabels.term(title))
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(Color.workoutMutedText)
                    .textCase(.uppercase)
                    .lineLimit(1)
                Text(ExerciseLabels.term(value))
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(Color.workoutCharcoal)
                    .lineLimit(1)
                    .minimumScaleFactor(0.78)
            }

            Image(systemName: "chevron.down")
                .font(.caption2.weight(.bold))
                .foregroundStyle(Color.workoutMutedText)
                .padding(.leading, 1)
        }
        .padding(.horizontal, 12)
        .frame(minWidth: 112, minHeight: 46, alignment: .leading)
        .background(
            Color.workoutPanel.opacity(isActive ? 0.46 : 0.30),
            in: RoundedRectangle(cornerRadius: 17, style: .continuous)
        )
        .overlay {
            RoundedRectangle(cornerRadius: 17, style: .continuous)
                .stroke(
                    (isActive ? Color.workoutAccent : Color.workoutHairline).opacity(isActive ? 0.42 : 0.30),
                    lineWidth: 0.5
                )
        }
        .contentShape(RoundedRectangle(cornerRadius: 17, style: .continuous))
    }
}

struct WorkoutLogPickerRow: View {
    let item: ExerciseLibraryItem
    let isSelected: Bool
    let isSaved: Bool
    let action: () -> Void
    let toggleSaved: () -> Void
    let previewAction: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            Button(action: action) {
                HStack(spacing: 12) {
                    AnimatedExerciseVisual(
                        exerciseName: item.name,
                        imagePaths: item.imagePaths,
                        height: 58,
                        fillsWidth: false,
                        allowsDerivedImageLookup: false,
                        animatesFrames: false
                    )
                    .frame(width: 76, height: 58)
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .clipped()
                    .layoutPriority(0)
                    .accessibilityHidden(true)

                    VStack(alignment: .leading, spacing: 5) {
                        Text(item.displayName)
                            .font(.headline.weight(.semibold))
                            .foregroundStyle(Color.workoutCharcoal)
                            .lineLimit(2)

                        Text("\(item.primaryMusclesTitle) - \(ExerciseLabels.term(item.rawEquipment))")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(Color.workoutMutedText)
                            .lineLimit(1)
                            .minimumScaleFactor(0.72)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .layoutPriority(1)

                    Image(systemName: isSelected ? "checkmark.circle.fill" : "plus.circle.fill")
                        .font(.title3.weight(.bold))
                        .foregroundStyle(isSelected ? Color.workoutAccent : Color.workoutMutedText)
                        .frame(width: 34, height: 34)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("\(item.displayName), \(item.primaryMusclesTitle), \(ExerciseLabels.term(item.rawEquipment))")
            .accessibilityValue(isSelected ? "Added" : "Not added")
            .accessibilityHint(isSelected ? "Double tap to remove from this day" : "Double tap to add to this day")

            Button(action: toggleSaved) {
                Image(systemName: isSaved ? "bookmark.fill" : "bookmark")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(isSaved ? Color.workoutAccent : Color.workoutMutedText.opacity(0.72))
                    .frame(width: 34, height: 34)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isSaved ? "Unsave exercise" : "Save exercise")
            .accessibilityHint(isSaved ? "Removes this exercise from Saved" : "Adds this exercise to Saved")

            Button(action: previewAction) {
                Image(systemName: "info.circle.fill")
                    .font(.system(size: 19, weight: .bold))
                    .foregroundStyle(Color.workoutAccent)
                    .frame(width: 34, height: 34)
                    .background(Color.workoutPanel.opacity(0.36), in: Circle())
                    .overlay {
                        Circle()
                            .stroke(Color.workoutHairline.opacity(0.28), lineWidth: 0.5)
                    }
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Preview \(item.displayName)")
        }
        .padding(.vertical, 4)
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
            .font(.headline.weight(.heavy))
            .foregroundStyle(isSelected ? Color.workoutCharcoal : Color.white)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(
                isSelected ? Color.workoutPanel.opacity(0.92) : Color.workoutAccent,
                in: Capsule()
            )
            .overlay {
                Capsule()
                    .stroke(
                        isSelected ? Color.workoutHairline.opacity(0.38) : Color.workoutAccent.opacity(0.55),
                        lineWidth: 0.7
                    )
            }
        }
        .buttonStyle(.plain)
        .workoutPressable()
        .padding(.horizontal, 20)
        .padding(.top, 10)
        .padding(.bottom, 12)
        .background(.ultraThinMaterial)
    }
}
