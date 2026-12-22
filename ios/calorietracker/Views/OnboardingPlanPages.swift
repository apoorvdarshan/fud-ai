import SwiftUI

// MARK: - 12: Building the plan

/// Works out the plan. The work belongs to the page: when the page goes away it is cancelled and
/// can't move onboarding along later.
struct OnboardingBuildingPage: View {
    let profile: UserProfile
    let heightMetric: Bool
    let weightMetric: Bool
    let onComplete: (GeminiService.GoalCalculation?) -> Void

    @State private var finished = 0

    private let items: [(title: String, icon: String)] = [
        (String(localized: "Estimated Maintenance"), "gauge.with.dots.needle.50percent"),
        (LocalizedDisplayText.text("Calories"), "flame.fill"),
        (LocalizedDisplayText.text("Protein"), "fish.fill"),
        (LocalizedDisplayText.text("Carbs"), "leaf.fill"),
        (LocalizedDisplayText.text("Fat"), "drop.fill"),
    ]

    private var fraction: Double { Double(finished) / Double(items.count) }

    var body: some View {
        OnboardingPage(
            title: String(localized: "We're setting everything\nup for you"),
            subtitle: ""
        ) {
            VStack(spacing: 24) {
                VStack(spacing: 16) {
                    ring
                    // Only true near the end. Its space is kept, so nothing moves when it shows.
                    Text("Finalizing results...")
                        .font(.system(.callout, design: .rounded))
                        .foregroundStyle(.secondary)
                        .opacity(finished >= items.count - 1 ? 1 : 0)
                        .accessibilityHidden(finished < items.count - 1)
                }
                .frame(maxWidth: .infinity)
                .padding(.top, 12)
                checklist
            }
        }
        .task { await build() }
    }

    private var ring: some View {
        ZStack {
            Circle()
                .stroke(Color.primary.opacity(0.1), lineWidth: 12)
            Circle()
                .trim(from: 0, to: fraction)
                .stroke(AppColors.calorie, style: StrokeStyle(lineWidth: 12, lineCap: .round))
                .rotationEffect(.degrees(-90))
                // Mirrored for right-to-left, the ring would start at the bottom.
                .environment(\.layoutDirection, .leftToRight)
            Text(verbatim: fraction.formatted(.percent.precision(.fractionLength(0))))
                .font(.system(size: 40, weight: .bold, design: .rounded))
                .monospacedDigit()
                .contentTransition(.numericText(value: fraction))
        }
        .frame(width: 168, height: 168)
        .accessibilityElement(children: .combine)
    }

    private var checklist: some View {
        VStack(alignment: .leading, spacing: 16) {
            OnboardingCardLabel(String(localized: "Daily Targets"))
            ForEach(items.indices, id: \.self) { index in
                HStack(spacing: 14) {
                    Image(systemName: items[index].icon)
                        .font(.system(size: 17, weight: .medium))
                        .foregroundStyle(AppColors.calorie)
                        .frame(width: 28)
                        .accessibilityHidden(true)
                    Text(items[index].title)
                        .font(.system(.body, design: .rounded))
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    OnboardingCheckmark(isSelected: index < finished)
                }
                .accessibilityElement(children: .combine)
                .accessibilityAddTraits(index < finished ? .isSelected : [])
            }
        }
        .onboardingCard(padding: 20)
    }

    private func build() async {
        async let calculation = calculate()
        for item in 1..<items.count {
            guard await pause() else { return }
            withAnimation(.snappy) { finished = item }
        }
        // The last step is done when the numbers are, however long that takes.
        let goal = await calculation
        guard await pause() else { return }
        withAnimation(.snappy) { finished = items.count }
        guard await pause() else { return }
        onComplete(goal)
    }

    /// False once the page is gone.
    private func pause() async -> Bool {
        do {
            try await Task.sleep(for: .milliseconds(600))
            return true
        } catch {
            return false
        }
    }

    /// Nil falls back to the formulas. A new user has no logs yet, so AI works from the profile.
    private func calculate() async -> GeminiService.GoalCalculation? {
        try? await GeminiService.calculateGoals(
            profile: profile,
            heightMetric: heightMetric,
            weightMetric: weightMetric,
            countTowardHostedQuota: false
        )
    }
}

// MARK: - 13: Plan

struct OnboardingPlanPage: View {
    /// A line of the "how it adds up" card.
    struct Row: Identifiable {
        let label: String
        let value: String
        var id: String { label }
    }

    @Binding var plan: OnboardingRules.PlanValues
    let rows: [Row]
    let onEdit: () -> Void
    let onFinish: () -> Void

    private typealias Field = OnboardingRules.PlanField

    @State private var editing: Field?
    /// Set when a wheel opens and kept while it's open, so its rows don't change under the finger.
    @State private var wheelValues: [Int] = []
    @State private var showCalculationSources = false
    @ScaledMetric(relativeTo: .largeTitle) private var calorieSize: CGFloat = 56
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        OnboardingPage(
            title: String(localized: "Your Plan"),
            subtitle: String(localized: "Tap any value to adjust")
        ) {
            VStack(spacing: OnboardingLayout.spacing) {
                caloriesCard
                macroCards
                if let editing, editing != .calories {
                    wheel(for: editing)
                        .onboardingCard()
                        .transition(.opacity)
                }
                breakdown
                if plan.calories < OnboardingRules.lowestAdvisedCalories {
                    OnboardingNotice(
                        title: String(localized: "Please consult with a doctor"),
                        text: String(localized: "The minimum recommendation is 1,200 calories per day.")
                    )
                }
                notes
            }
        } footer: {
            OnboardingFooter(title: String(localized: "Let's get started!"), action: onFinish)
        }
        .sheet(isPresented: $showCalculationSources) {
            CalculationMethodsView()
        }
    }

    // MARK: Values

    private var caloriesCard: some View {
        VStack(spacing: 8) {
            Button { toggle(.calories) } label: {
                VStack(spacing: 2) {
                    Text(verbatim: plan.calories.formatted())
                        .font(.system(size: calorieSize, weight: .bold, design: .rounded))
                        .foregroundStyle(AppColors.calorie)
                        .monospacedDigit()
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                        .contentTransition(.numericText(value: Double(plan.calories)))
                        .animation(.snappy, value: plan.calories)
                    HStack(spacing: 6) {
                        Text("daily calories")
                            .font(.system(.callout, design: .rounded, weight: .medium))
                            .foregroundStyle(.secondary)
                        editMark(size: 17)
                    }
                }
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
            }
            .buttonStyle(OnboardingCardButtonStyle())
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isButton)
            .accessibilityIdentifier("onboarding.plan.calories")

            if editing == .calories {
                wheel(for: .calories)
                    .transition(.opacity)
            }
        }
        .onboardingCard(isSelected: editing == .calories)
    }

    private var macroCards: some View {
        let shares = plan.shares
        // Three columns get too narrow for the names at the large text sizes.
        let layout = dynamicTypeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(spacing: OnboardingLayout.spacing))
            : AnyLayout(HStackLayout(spacing: 10))
        return layout {
            macroCard("Protein", grams: plan.protein, share: shares.protein, field: .protein)
            macroCard("Carbs", grams: plan.carbs, share: shares.carbs, field: .carbs)
            macroCard("Fat", grams: plan.fat, share: shares.fat, field: .fat)
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private func macroCard(_ label: String, grams: Int, share: Int, field: Field) -> some View {
        Button { toggle(field) } label: {
            VStack(spacing: 4) {
                Text(LocalizedDisplayText.text(label))
                    .font(.system(.footnote, design: .rounded, weight: .medium))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                Text("\(grams) g")
                    .font(.system(.title3, design: .rounded, weight: .bold))
                    .monospacedDigit()
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                    .contentTransition(.numericText(value: Double(grams)))
                    .animation(.snappy, value: grams)
                HStack(spacing: 5) {
                    Text(verbatim: (Double(share) / 100).formatted(.percent.precision(.fractionLength(0))))
                        .font(.system(.footnote, design: .rounded, weight: .semibold))
                        .foregroundStyle(AppColors.calorie)
                        .monospacedDigit()
                    editMark(size: 14)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .onboardingCard(padding: 12, isSelected: editing == field)
        }
        .buttonStyle(OnboardingCardButtonStyle())
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier("onboarding.plan.\(label.lowercased())")
    }

    private func editMark(size: CGFloat) -> some View {
        Image(systemName: "pencil")
            .font(.system(size: size, weight: .semibold))
            .foregroundStyle(.secondary)
            .accessibilityHidden(true)
    }

    // MARK: Changing a value

    private func toggle(_ field: Field) {
        AppHaptics.selection()
        if editing != field {
            wheelValues = OnboardingRules.wheelValues(for: field, current: binding(for: field).wrappedValue)
        }
        withAnimation(.snappy) { editing = editing == field ? nil : field }
    }

    private func wheel(for field: Field) -> some View {
        Picker(selection: binding(for: field)) {
            ForEach(wheelValues, id: \.self) { value in
                Group {
                    if field == .calories {
                        // The unit of Estimated Maintenance below.
                        Text(verbatim: EnergyUnit.kcal.format(kcal: value))
                    } else {
                        Text("\(value) g")
                    }
                }
                .tag(value)
            }
        } label: {
            Text(title(of: field))
        }
        .pickerStyle(.wheel)
        .frame(height: 150)
        .frame(maxWidth: .infinity)
        // A new wheel for each value, so it opens on that value instead of spinning over to it.
        .id(field)
    }

    private func title(of field: Field) -> String {
        switch field {
        case .calories: LocalizedDisplayText.text("Calories")
        case .protein: LocalizedDisplayText.text("Protein")
        case .carbs: LocalizedDisplayText.text("Carbs")
        case .fat: LocalizedDisplayText.text("Fat")
        }
    }

    private func binding(for field: Field) -> Binding<Int> {
        Binding {
            switch field {
            case .calories: plan.calories
            case .protein: plan.protein
            case .carbs: plan.carbs
            case .fat: plan.fat
            }
        } set: { value in
            guard value != binding(for: field).wrappedValue else { return }
            switch field {
            case .calories: plan.setCalories(value)
            case .protein: plan.setProtein(value)
            case .carbs: plan.setCarbs(value)
            case .fat: plan.setFat(value)
            }
            onEdit()
        }
    }

    // MARK: Explanation

    private var breakdown: some View {
        VStack(spacing: 10) {
            ForEach(rows) { row in
                if row.id != rows.first?.id { Divider() }
                OnboardingValueRow(label: row.label, value: row.value)
            }
        }
        .frame(maxWidth: .infinity)
        .onboardingCard()
    }

    private var notes: some View {
        VStack(alignment: .leading, spacing: 4) {
            // Adaptive Goals is on by default for new installs, so say so up front.
            Text("Your plan auto-adjusts weekly as you log — turn off Adaptive Goals in Settings to keep it fixed.")
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
            // Sources for the numbers (App Store guideline 1.4.1).
            Button { showCalculationSources = true } label: {
                HStack(spacing: 6) {
                    Text("How is this calculated?")
                    Image(systemName: "chevron.forward")
                        .font(.system(size: 11, weight: .semibold))
                }
                .font(.system(.footnote, design: .rounded, weight: .semibold))
                .foregroundStyle(AppColors.calorie)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 4)
        .padding(.bottom, -12)
    }
}
