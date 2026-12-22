import SwiftUI

// MARK: - 53-week diary strip

struct WorkoutLogWeekStrip: View {
    @Binding var selectedDate: Date
    let workoutCountForDate: (Date) -> Int
    @AppStorage("weekStartsOnMonday") private var weekStartsOnMonday = true
    @State private var scrolledWeek: Int?

    private static let totalWeeks = 53
    private static let currentWeekIndex = totalWeeks - 1

    private var calendar: Calendar {
        var value = Calendar.current
        value.firstWeekday = weekStartsOnMonday ? 2 : 1
        return value
    }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(spacing: 0) {
                ForEach(0..<Self.totalWeeks, id: \.self) { weekIndex in
                    weekRow(for: weekIndex)
                        .containerRelativeFrame(.horizontal)
                        .id(weekIndex)
                }
            }
            .scrollTargetLayout()
        }
        .scrollTargetBehavior(.paging)
        .defaultScrollAnchor(.trailing)
        .scrollPosition(id: $scrolledWeek)
        .onAppear {
            if scrolledWeek == nil {
                scrolledWeek = boundedWeekIndex(for: selectedDate)
            }
        }
        .onChange(of: weekStartsOnMonday) { _, _ in
            scrolledWeek = boundedWeekIndex(for: selectedDate)
        }
        .onChange(of: selectedDate) { _, newValue in
            let target = boundedWeekIndex(for: newValue)
            if scrolledWeek != target {
                withAnimation(.snappy) { scrolledWeek = target }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Workout diary dates")
    }

    private func weekRow(for weekIndex: Int) -> some View {
        HStack(spacing: 0) {
            ForEach(weekDates(for: weekIndex), id: \.self) { date in
                dayTile(for: date)
            }
        }
    }

    private func dayTile(for date: Date) -> some View {
        let isSelected = calendar.isDate(date, inSameDayAs: selectedDate)
        let isToday = calendar.isDateInToday(date)
        let workoutCount = workoutCountForDate(date)

        return Button {
            AppHaptics.impact(.light)
            withAnimation(.snappy(duration: 0.3)) {
                selectedDate = date
            }
        } label: {
            VStack(spacing: 6) {
                Text(date.formatted(.dateTime.weekday(.narrow)))
                    .font(.system(.caption2, design: .rounded, weight: .medium))
                    .foregroundStyle(isSelected ? Color.workoutAccent : Color.workoutMutedText.opacity(0.62))

                Text(date.formatted(.dateTime.day()))
                    .font(.system(.body, design: .rounded, weight: .semibold))
                    .foregroundStyle(isSelected ? Color.workoutOnAccent : (isToday ? Color.workoutAccent : Color.workoutCharcoal))
                    .frame(width: 36, height: 36)
                    .background {
                        if isSelected {
                            Circle()
                                .fill(Color.workoutAccent)
                                .shadow(color: Color.workoutAccent.opacity(0.28), radius: 6, y: 3)
                        } else if isToday {
                            Circle()
                                .strokeBorder(Color.workoutAccent.opacity(0.35), lineWidth: 1.5)
                        }
                    }

                Circle()
                    .fill(workoutCount > 0 ? Color.workoutAccent : Color.clear)
                    .frame(width: 4, height: 4)
            }
        }
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity)
        .accessibilityLabel(date.formatted(date: .complete, time: .omitted))
        .accessibilityValue(calendarAccessibilityValue(workoutCount: workoutCount, isSelected: isSelected))
    }

    private func calendarAccessibilityValue(workoutCount: Int, isSelected: Bool) -> String {
        let count = String(localized: "\(workoutCount) workouts")
        guard isSelected else { return count }
        return String.localizedStringWithFormat(
            String(localized: String.LocalizationValue("%@, selected")),
            count
        )
    }

    private func weekDates(for weekIndex: Int) -> [Date] {
        let currentWeekStart = weekStart(for: .now)
        let weekOffset = weekIndex - Self.currentWeekIndex
        let weekStart = calendar.date(byAdding: .weekOfYear, value: weekOffset, to: currentWeekStart) ?? currentWeekStart
        return (0..<7).compactMap { calendar.date(byAdding: .day, value: $0, to: weekStart) }
    }

    private func boundedWeekIndex(for date: Date) -> Int {
        let days = calendar.dateComponents(
            [.day],
            from: weekStart(for: .now),
            to: weekStart(for: date)
        ).day ?? 0
        return min(max(Self.currentWeekIndex + (days / 7), 0), Self.currentWeekIndex)
    }

    private func weekStart(for date: Date) -> Date {
        let day = calendar.startOfDay(for: date)
        let weekday = calendar.component(.weekday, from: day)
        let daysBack = (weekday - calendar.firstWeekday + 7) % 7
        return calendar.date(byAdding: .day, value: -daysBack, to: day) ?? day
    }
}

// MARK: - Signature burn calculator and stats

struct WorkoutLogBurnHero: View {
    let workoutCount: Int
    let setCount: Int
    let repCount: Int
    let caloriesBurned: Int?
    let isCalculatingBurn: Bool
    let calculateBurn: () -> Void
    let changeDay: (Int) -> Void

    var body: some View {
        VStack(spacing: 22) {
            WorkoutLogBurnButton(isCalculating: isCalculatingBurn, action: calculateBurn)

            WorkoutLogStatsStrip(
                setCount: setCount,
                workoutCount: workoutCount,
                repCount: repCount,
                caloriesBurned: caloriesBurned
            )
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 18)
        .padding(.bottom, 10)
        .contentShape(Rectangle())
        .simultaneousGesture(daySwipeGesture)
    }

    private var daySwipeGesture: some Gesture {
        DragGesture(minimumDistance: 24)
            .onEnded { value in
                guard let delta = WorkoutLogDaySwipeNavigation.dayDelta(for: value.translation) else { return }
                changeDay(delta)
            }
    }
}

private struct WorkoutLogBurnButton: View {
    let isCalculating: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 5) {
                Group {
                    if isCalculating {
                        ProgressView()
                            .tint(.white)
                            .scaleEffect(1.05)
                    } else {
                        Image(systemName: "flame.fill")
                            .font(.system(size: 27, weight: .black))
                            .foregroundStyle(Color.white)
                            .shadow(color: Color.black.opacity(0.52), radius: 2, y: 1)
                    }
                }
                .frame(height: 32)

                Text(isCalculating ? String(localized: "Calculating…") : String(localized: "Calculate"))
                    .font(.system(size: isCalculating ? 18 : 22, weight: .black, design: .rounded))
                    .foregroundStyle(Color.white)
                    .contentTransition(.opacity)
                    .lineLimit(1)
                    .minimumScaleFactor(0.9)
                    .frame(width: 118)
                    .shadow(color: Color.black.opacity(0.62), radius: 2, y: 1)

                Text("CALORIE BURN")
                    .font(.system(size: 9, weight: .black, design: .rounded))
                    .tracking(0.4)
                    .foregroundStyle(Color.white.opacity(0.90))
                    .lineLimit(1)
            }
            .frame(width: 156, height: 156)
            .background {
                Image("timer_button_red")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 176, height: 176)
                    .shadow(color: Color.black.opacity(0.34), radius: 16, y: 8)
            }
        }
        .buttonStyle(WorkoutLogBurnButtonStyle())
        .disabled(isCalculating)
        .accessibilityLabel("Calculate calorie burn")
        .accessibilityValue(isCalculating ? String(localized: "Calculating") : String(localized: "Ready"))
        .accessibilityHint("Uses saved exercise duration and intensity, or strength sets, repetitions and load, with current body weight")
    }
}

private struct WorkoutLogBurnButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.88 : 1)
            .animation(.snappy(duration: 0.12), value: configuration.isPressed)
    }
}

private struct WorkoutLogStatsStrip: View {
    let setCount: Int
    let workoutCount: Int
    let repCount: Int
    let caloriesBurned: Int?
    @Environment(\.colorScheme) private var colorScheme
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    var body: some View {
        HStack(spacing: 0) {
            metric(label: "Sets", value: setCount.formatted(), systemImage: "checklist", active: setCount > 0)
            divider
            metric(label: "Workouts", value: workoutCount.formatted(), systemImage: "dumbbell.fill", active: workoutCount > 0)
            divider
            metric(label: "Reps", value: repCount.formatted(), systemImage: "repeat", active: repCount > 0)
            divider
            metric(
                label: "Burn",
                value: caloriesBurned.map { energyUnit.format(kcal: $0) } ?? "-- \(energyUnit.symbol)",
                systemImage: "flame.fill",
                active: caloriesBurned != nil
            )
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 8)
        .padding(.vertical, 10)
        .background(Color.workoutPanel.opacity(0.84), in: RoundedRectangle(cornerRadius: 26, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 26, style: .continuous)
                .stroke(Color.workoutHairline.opacity(0.72), lineWidth: 0.8)
        }
        .shadow(color: shadowColor, radius: colorScheme == .light ? 0 : 12, x: 0, y: colorScheme == .light ? 0 : 8)
        .accessibilityElement(children: .contain)
    }

    private var shadowColor: Color {
        colorScheme == .light ? .clear : Color.black.opacity(0.18)
    }

    private var divider: some View {
        Rectangle()
            .fill(Color.workoutHairline.opacity(0.52))
            .frame(width: 1, height: 44)
            .padding(.horizontal, 2)
            .accessibilityHidden(true)
    }

    private func metric(label: String, value: String, systemImage: String, active: Bool) -> some View {
        let localizedLabel = LocalizedDisplayText.text(label)
        return VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 4) {
                Image(systemName: systemImage)
                    .font(.system(size: 11, weight: .heavy))
                    .foregroundStyle(active ? Color.workoutAccent : Color.workoutMutedText.opacity(0.72))
                    .frame(width: 14, height: 14)
                Text(localizedLabel)
                    .font(.system(size: 10, weight: .heavy, design: .rounded))
                    .foregroundStyle(Color.workoutMutedText)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }

            Text(ExerciseLabels.term(value))
                .font(.system(size: 24, weight: .black, design: .rounded))
                .foregroundStyle(active ? Color.workoutAccent : Color.workoutCharcoal)
                .contentTransition(.numericText())
                .minimumScaleFactor(0.5)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, minHeight: 58, alignment: .leading)
        .padding(.horizontal, 7)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(localizedLabel)
        .accessibilityValue(value)
    }
}
