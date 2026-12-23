import SwiftUI

/// The running rest countdown, pinned above the workout log's + button.
struct WorkoutRestTimerBar: View {
    let timer: WorkoutRestTimer
    let onExtend: () -> Void
    let onSkip: () -> Void

    var body: some View {
        TimelineView(.periodic(from: timer.startedAt, by: 1)) { context in
            HStack(spacing: 12) {
                ZStack {
                    Circle()
                        .stroke(Color.workoutAccent.opacity(0.18), lineWidth: 4)
                    Circle()
                        .trim(from: 0, to: 1 - timer.progress(at: context.date))
                        .stroke(Color.workoutAccent, style: StrokeStyle(lineWidth: 4, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                    Image(systemName: "hourglass")
                        .font(.caption.weight(.heavy))
                        .foregroundStyle(Color.workoutAccent)
                }
                .frame(width: 38, height: 38)
                .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 1) {
                    // The countdown is what the bar is for, so it never truncates
                    // or wraps: a long translation of Rest gives way instead.
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text("Rest")
                            .font(.system(.footnote, design: .rounded, weight: .medium))
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                        Text(WorkoutRestTimer.clockText(seconds: timer.remainingSeconds(at: context.date)))
                            .font(.system(.title3, design: .rounded, weight: .bold).monospacedDigit())
                            .foregroundStyle(Color.workoutCharcoal)
                            .contentTransition(.numericText(countsDown: true))
                            .lineLimit(1)
                            .fixedSize()
                            .layoutPriority(1)
                    }
                    Text(timer.exerciseName)
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityElement(children: .combine)

                Button(action: onExtend) {
                    Text("+15s")
                        .font(.system(.subheadline, design: .rounded, weight: .semibold).monospacedDigit())
                        .lineLimit(1)
                        .frame(minWidth: 44, minHeight: 36)
                }
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .tint(Color.workoutAccent)
                .accessibilityLabel("Add 15 seconds")

                Button(action: onSkip) {
                    Text("Skip")
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .foregroundStyle(AppColors.onCalorie)
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                        .frame(minWidth: 44, minHeight: 36)
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
                .tint(Color.workoutAccent)
                .accessibilityLabel("Skip rest")
            }
        }
        .padding(.leading, 12)
        .padding(.trailing, 10)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity)
        // It floats over the list, so it is the one card here with a shadow.
        .background {
            RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous)
                .fill(AppColors.appCard)
                .shadow(color: .black.opacity(0.12), radius: 10, y: 4)
        }
        .accessibilityIdentifier("workout.rest.bar")
    }
}

/// Starts (or restarts) rest after one set, for sets whose reps were already
/// filled in, such as those planned by a routine.
struct WorkoutRestSetButton: View {
    let setNumber: Int
    let isResting: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: isResting ? "hourglass.circle.fill" : "hourglass")
                .font(.system(size: 16, weight: .medium))
                // The icon sits under the card's bin and arrow, not in the middle of its touch area.
                .frame(width: 20)
                .frame(width: 36, height: 44, alignment: .trailing)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(isResting ? Color.workoutAccent : Color.secondary)
        .accessibilityLabel(Text("Start rest after set \(setNumber)"))
    }
}
