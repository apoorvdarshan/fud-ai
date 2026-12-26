import SwiftUI
import HealthKit

/// The first run: welcome, a few questions, AI, and the plan they give. The pages are built from
/// `OnboardingComponents`, and the rules without a screen are in `OnboardingRules`.
struct OnboardingView: View {
    @Binding var hasCompletedOnboarding: Bool
    @Environment(NotificationManager.self) private var notificationManager
    @Environment(HealthKitManager.self) private var healthKitManager
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    @State private var step: OnboardingStep = .welcome
    @State private var direction = OnboardingDirection()
    /// The first page shows the welcome-back screen instead of the welcome content.
    @State private var showsWelcomeBack = ReturningUser.opensWelcomeBack
    /// A Health import from the welcome-back screen; its values prefill the pages.
    @State private var healthImport: ReturningUser.HealthImport?
    /// Nil until chosen: a wrong default would give a wrong calorie goal.
    @State private var gender: Gender?
    @State private var birthday: Date = Calendar.current.date(byAdding: .year, value: -25, to: Date()) ?? Date()
    @AppStorage("heightUnit") private var heightUnitRaw = "ftin"
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    @AppStorage("aiAnalysisConsentGiven") private var aiConsentGiven = false
    @AppStorage("acceptedTermsAndPrivacy") private var acceptedTermsAndPrivacy = false
    @AppStorage("notificationsEnabled") private var notificationsEnabled = false
    // Segmented Imperial | Metric control state. Seeded from the split unit prefs
    // (Metric only when both are metric) and writes BOTH prefs coherently onChange.
    @State private var isMetric = UserDefaults.standard.string(forKey: "heightUnit") == "cm"
        && UserDefaults.standard.string(forKey: "weightUnit") == "kg"
    @State private var heightFeet = 5
    @State private var heightInches = 9
    @State private var heightCm = 175
    // Weights are split into whole + tenth so the wheels can stay Int-tagged (fractional
    // tags don't pair cleanly with Picker) and still pick tenths.
    @State private var weightLbsWhole = 154
    @State private var weightLbsTenth = 0
    @State private var weightKgWhole = 70
    @State private var weightKgTenth = 0
    @State private var knowsBodyFat = false
    @State private var bodyFatPercentage = 200
    /// Optional target body fat. Nil means it wasn't set. It only shows in Progress and Coach
    /// and has no part in the plan's numbers.
    @State private var goalBodyFatPercentInt: Int?
    @State private var activityLevel: ActivityLevel = .moderate
    @State private var trainsOutsideApp = false
    @State private var goal: WeightGoal = .maintain
    @State private var targetWeightLbsWhole = 154
    @State private var targetWeightLbsTenth = 0
    @State private var targetWeightKgWhole = 70
    @State private var targetWeightKgTenth = 0
    /// What the target wheels were last set up for, so going back and forth keeps the user's target.
    @State private var targetSeed: TargetSeed?
    @State private var goalSpeed = 1
    /// A system permission question is on screen.
    @State private var isAskingPermission = false
    @State private var aiSubstep: OnboardingAISubstep = .choice
    @State private var hasAcceptedTerms = false
    @State private var aiProvider: AIProvider = AIProviderSettings.selectedProvider
    @State private var aiGoal: GeminiService.GoalCalculation?
    /// The numbers on the plan page. Set when the building page finishes.
    @State private var plan: OnboardingRules.PlanValues?
    @State private var weightStudy = WeightStudyStore.shared
    @State private var weightStudyFailed = false
    @State private var showFinalPlans = false
    @State private var didOfferPlans = false
    @State private var rc = RevenueCatManager.shared

    private struct TargetSeed: Equatable {
        let goal: WeightGoal
        let weightKg: Double
        let isMetric: Bool
    }

    // MARK: - Values

    private func combine(_ whole: Int, _ tenth: Int) -> Double { Double(whole) + Double(tenth) / 10.0 }

    private static let kilogramsPerPound = 0.453592

    private var isHeightMetric: Bool { heightUnitRaw == "cm" }
    private var isWeightMetric: Bool { weightUnitRaw == "kg" }
    private var weightUnit: String { isWeightMetric ? "kg" : "lbs" }

    /// In the unit on the wheels.
    private var shownWeight: Double {
        isWeightMetric ? combine(weightKgWhole, weightKgTenth) : combine(weightLbsWhole, weightLbsTenth)
    }

    private var shownTargetWeight: Double {
        isWeightMetric
            ? combine(targetWeightKgWhole, targetWeightKgTenth)
            : combine(targetWeightLbsWhole, targetWeightLbsTenth)
    }

    private var currentWeightKg: Double { isWeightMetric ? shownWeight : shownWeight * Self.kilogramsPerPound }
    private var targetWeightKg: Double { isWeightMetric ? shownTargetWeight : shownTargetWeight * Self.kilogramsPerPound }

    private var currentHeightCm: Double {
        isHeightMetric ? Double(heightCm) : Double(heightFeet) * 30.48 + Double(heightInches) * 2.54
    }

    private static func weeklyChangeKg(for speed: Int) -> Double {
        switch speed { case 0: 0.25; case 2: 1.0; default: 0.5 }
    }

    private var weeklyChangeKg: Double { Self.weeklyChangeKg(for: goalSpeed) }

    private var daysToGoal: Int {
        OnboardingRules.daysToGoal(currentKg: currentWeightKg, targetKg: targetWeightKg, weeklyKg: weeklyChangeKg)
    }

    private var goalDateText: String {
        OnboardingRules.goalDate(days: daysToGoal).formatted(date: .long, time: .omitted)
    }

    private func weightText(_ value: Double) -> String {
        "\(value.formatted(.number.precision(.fractionLength(0...1)))) \(weightUnit)"
    }

    private func weeklyAmount(_ kilograms: Double, signed: Bool = false) -> String {
        let value = isWeightMetric ? kilograms : kilograms * 2.20462
        let number = value.formatted(
            .number.precision(.fractionLength(0...2)).sign(strategy: signed ? .always(includingZero: false) : .automatic)
        )
        return "\(number) \(weightUnit)"
    }

    private var answers: OnboardingAnswers {
        OnboardingAnswers(
            gender: gender,
            birthday: birthday,
            heightCm: currentHeightCm,
            weightKg: currentWeightKg,
            bodyFat: knowsBodyFat ? BodyFatWheel.fraction(for: bodyFatPercentage) : nil,
            goalBodyFat: goalBodyFatPercentInt.map { BodyFatWheel.fraction(for: $0) },
            activityLevel: activityLevel,
            trainsOutsideApp: trainsOutsideApp,
            goal: goal,
            targetWeightKg: targetWeightKg,
            weeklyChangeKg: weeklyChangeKg
        )
    }

    private var profile: UserProfile { answers.profile }

    // MARK: - Moving between pages

    private var pageTransition: OnboardingPageTransition {
        OnboardingPageTransition(direction: direction, reduceMotion: reduceMotion)
    }

    private var pageAnimation: Animation {
        reduceMotion ? .easeInOut(duration: 0.2) : .snappy
    }

    private func move(back: Bool = false, _ change: () -> Void) {
        direction.isBack = back
        withAnimation(pageAnimation, change)
    }

    /// Leaves `page` for the next one. A late answer, such as a permission given after the page
    /// was left, does nothing.
    private func advance(from page: OnboardingStep) {
        guard step == page, answers.canLeave(page),
              let next = OnboardingRules.next(after: page, goal: goal, offersStudy: offersStudy) else { return }
        if next == .targetWeight { seedTargetIfNeeded() }
        // Everything the plan needs is known here, with or without a target and a pace.
        if next == .notifications { profile.save() }
        move { step = next }
    }

    /// Nil on the pages without a way back.
    private var backAction: (() -> Void)? {
        if step == .ai, aiSubstep != .choice { return { move(back: true) { aiSubstep = .choice } } }
        guard let previous = OnboardingRules.previous(before: step, goal: goal, offersStudy: offersStudy) else { return nil }
        return {
            if step == .plan { discardPlan() }
            move(back: true) { step = previous }
        }
    }

    /// The plan is worked out again after going back, from fresh numbers.
    private func discardPlan() {
        aiGoal = nil
        plan = nil
        UserDefaults.standard.removeObject(forKey: Self.planEditedKey)
    }

    var body: some View {
        VStack(spacing: 0) {
            if step != .welcome {
                OnboardingTopBar(progress: OnboardingRules.progress(at: step), onBack: backAction)
                    .transition(.opacity)
            }
            ZStack {
                page
                    .id(step)
                    .transition(pageTransition)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .background(AppColors.appBackground.ignoresSafeArea())
        // Consent is mode-specific (BYOK vs hosted disclosures differ), so an earlier
        // acceptance doesn't carry over when the user switches paths.
        .onChange(of: aiSubstep) { hasAcceptedTerms = false }
        .task { if WeightStudy.isShown { await weightStudy.refreshPeople() } }
        .onChange(of: step) { AccessibilityNotification.ScreenChanged().post() }
    }

    @ViewBuilder
    private var page: some View {
        switch step {
        case .welcome: firstPage
        case .sex: sexPage
        case .birthday: birthdayPage
        case .heightWeight: heightWeightPage
        case .bodyFat: bodyFatPage
        case .activity: activityPage
        case .goal: goalPage
        case .targetWeight: targetWeightPage
        case .pace: pacePage
        case .notifications: notificationsPage
        case .health: healthPage
        case .homeDeficit: homeDeficitPage
        case .weightStudy: weightStudyPage
        case .ai: aiPage
        case .building: buildingPage
        case .plan: planPage
        }
    }

    private func continueFooter(from page: OnboardingStep) -> some View {
        OnboardingFooter(title: String(localized: "Continue"), isEnabled: answers.canLeave(page)) {
            advance(from: page)
        }
    }

    // MARK: - 0: Welcome

    /// Welcome, or welcome back for people who used Fud AI before.
    private var firstPage: some View {
        ZStack {
            if showsWelcomeBack {
                ReturningUserView(
                    healthImportSummary: healthImport?.summary,
                    hasCompletedOnboarding: $hasCompletedOnboarding,
                    onHealthImported: { result in
                        healthImport = result
                        applyHealthPrefill(result.prefill)
                    },
                    onStartSetup: { advance(from: .welcome) }
                )
                .transition(pageTransition)
            } else {
                welcomePage
                    .transition(pageTransition)
            }
        }
    }

    /// Fills the profile pages with what Apple Health had, clamped to each wheel.
    private func applyHealthPrefill(_ prefill: ReturningUser.HealthPrefill) {
        if let health = prefill.gender { gender = health }
        if let dob = prefill.birthday { birthday = OnboardingRules.birthdayWheel(dob) }
        if let cm = prefill.heightCm { setHeight(cm: cm) }
        if let kg = prefill.weightKg { setWeight(kg: kg) }
        if let selection = BodyFatWheel.importedSelection(for: prefill.bodyFatFraction) {
            knowsBodyFat = true
            bodyFatPercentage = selection
        }
    }

    private func setHeight(cm: Double) {
        guard let wheels = ReturningUser.heightWheels(cm: cm) else { return }
        heightCm = wheels.cm
        heightFeet = wheels.feet
        heightInches = wheels.inches
    }

    private func setWeight(kg: Double) {
        guard let wheels = ReturningUser.weightWheels(kg: kg) else { return }
        weightKgWhole = wheels.kgWhole
        weightKgTenth = wheels.kgTenth
        weightLbsWhole = wheels.lbsWhole
        weightLbsTenth = wheels.lbsTenth
    }

    private var welcomePage: some View {
        VStack(spacing: 0) {
            GeometryReader { geo in
                ScrollView {
                    VStack(spacing: 28) {
                        VStack(spacing: 16) {
                            Image("onboardingLogo")
                                .resizable()
                                .scaledToFit()
                                .frame(width: 112, height: 112)
                                .accessibilityHidden(true)
                            VStack(spacing: 0) {
                                Text("Eat Smart,")
                                Text("Live Better")
                                    .foregroundStyle(AppColors.calorie)
                            }
                            .font(.system(.largeTitle, design: .rounded, weight: .bold))
                            .accessibilityElement(children: .combine)
                            .accessibilityAddTraits(.isHeader)
                            Text("Just snap, track, and thrive.\nYour nutrition, simplified.")
                                .font(.system(.callout, design: .rounded))
                                .foregroundStyle(.secondary)
                        }
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)

                        OnboardingFeatureList(rows: [
                            .init(icon: "camera.fill", title: String(localized: "Snap a photo — AI logs it")),
                            .init(icon: "bubble.left.and.bubble.right.fill", title: String(localized: "Coach that knows your data")),
                            .init(icon: "dumbbell.fill", title: String(localized: "870+ exercise library")),
                            .init(icon: "applewatch", title: String(localized: "Widgets & Apple Watch")),
                        ])
                    }
                    .padding(.vertical, 24)
                    .onboardingColumn()
                    .frame(minHeight: geo.size.height)
                }
                .scrollBounceBehavior(.basedOnSize)
            }

            OnboardingFooter(
                title: String(localized: "Get Started"),
                action: { advance(from: .welcome) },
                quiet: {
                    OnboardingQuietButton(title: String(localized: "Used Fud AI before?"), tint: AppColors.calorie) {
                        move { showsWelcomeBack = true }
                    }
                }
            )
        }
    }

    // MARK: - 1: Sex

    private var sexPage: some View {
        OnboardingPage(
            title: String(localized: "What's your sex?"),
            subtitle: String(localized: "This helps us calculate your metabolism")
        ) {
            HStack(spacing: OnboardingLayout.spacing) {
                ForEach(Gender.choices, id: \.self) { choice in
                    OnboardingTile(
                        icon: choice.icon, title: choice.displayName, iconSize: 52, minHeight: 152,
                        isSelected: gender == choice
                    ) {
                        withAnimation(.snappy) { gender = choice }
                    }
                }
            }
            .fixedSize(horizontal: false, vertical: true)
        } footer: {
            continueFooter(from: .sex)
        }
    }

    // MARK: - 2: Birthday

    private var birthdayPage: some View {
        OnboardingPage(
            title: String(localized: "When's your birthday?"),
            subtitle: String(localized: "Used to calculate your daily needs")
        ) {
            OnboardingLabeledCard(label: String(localized: "Birthday")) {
                VStack(spacing: 12) {
                    DatePicker(
                        "Birthday", selection: $birthday,
                        in: ...OnboardingRules.latestBirthday(), displayedComponents: .date
                    )
                    .datePickerStyle(.wheel)
                    .labelsHidden()
                    .frame(maxWidth: .infinity)

                    Divider()

                    Text("Your age: \(profile.age)", tableName: "HealthInsights")
                        .font(.system(.body, design: .rounded, weight: .semibold))
                        .monospacedDigit()
                        .contentTransition(.numericText(value: Double(profile.age)))
                        .animation(.snappy, value: profile.age)
                        .frame(maxWidth: .infinity)
                }
            }
        } footer: {
            continueFooter(from: .birthday)
        }
    }

    // MARK: - 3: Height & Weight

    private var heightWeightPage: some View {
        OnboardingPage(
            title: String(localized: "Height & Weight"),
            subtitle: String(localized: "We'll keep this private")
        ) {
            VStack(spacing: OnboardingLayout.spacing) {
                Picker("Unit", selection: $isMetric) {
                    Text("Imperial").tag(false)
                    Text("Metric").tag(true)
                }
                .pickerStyle(.segmented)
                .onChange(of: isMetric) { _, metric in switchUnits(toMetric: metric) }

                // Each card reads its own unit setting, so ft/in with kg stays possible.
                OnboardingLabeledCard(label: String(localized: "Height")) { heightWheels }
                OnboardingLabeledCard(label: LocalizedDisplayText.text("Weight")) {
                    if isWeightMetric {
                        OnboardingWeightWheel(whole: $weightKgWhole, tenth: $weightKgTenth, range: 30...250, unit: "kg")
                    } else {
                        OnboardingWeightWheel(whole: $weightLbsWhole, tenth: $weightLbsTenth, range: 60...500, unit: "lbs")
                    }
                }
            }
        } footer: {
            continueFooter(from: .heightWeight)
        }
    }

    @ViewBuilder
    private var heightWheels: some View {
        if isHeightMetric {
            Picker("Height", selection: $heightCm) {
                ForEach(100...250, id: \.self) { cm in Text("\(cm) cm").tag(cm) }
            }
            .pickerStyle(.wheel)
            .frame(height: OnboardingLayout.wheelHeight)
        } else {
            HStack(spacing: 0) {
                Picker("Feet", selection: $heightFeet) {
                    ForEach(3...8, id: \.self) { ft in Text("\(ft) ft").tag(ft) }
                }
                .pickerStyle(.wheel)
                Picker("Inches", selection: $heightInches) {
                    ForEach(0...11, id: \.self) { inch in Text("\(inch) in").tag(inch) }
                }
                .pickerStyle(.wheel)
            }
            .frame(height: OnboardingLayout.wheelHeight)
            .environment(\.layoutDirection, .leftToRight)
        }
    }

    /// Carries the height and weight over to the other unit. Wheels that already say the same,
    /// give or take rounding, are left alone, so switching back and forth changes nothing.
    private func switchUnits(toMetric metric: Bool) {
        let height = currentHeightCm
        let weight = currentWeightKg
        heightUnitRaw = metric ? "cm" : "ftin"
        weightUnitRaw = metric ? "kg" : "lbs"
        if abs(currentHeightCm - height) > 1.3 { setHeight(cm: height) }
        if abs(currentWeightKg - weight) > 0.2 { setWeight(kg: weight) }
    }

    // MARK: - 4: Body fat

    private var bodyFatPage: some View {
        OnboardingPage(
            title: String(localized: "Do you know your\nbody fat %?"),
            subtitle: String(localized: "Helps us calculate your metabolism more accurately")
        ) {
            VStack(spacing: OnboardingLayout.spacing) {
                HStack(spacing: OnboardingLayout.spacing) {
                    OnboardingTile(
                        icon: "checkmark", title: String(localized: "Yes"), iconSize: 22, minHeight: 76,
                        isSelected: knowsBodyFat
                    ) { withAnimation(.snappy) { knowsBodyFat = true } }
                    OnboardingTile(
                        icon: "xmark", title: String(localized: "No"), iconSize: 22, minHeight: 76,
                        isSelected: !knowsBodyFat
                    ) { withAnimation(.snappy) { knowsBodyFat = false } }
                }
                .fixedSize(horizontal: false, vertical: true)

                if knowsBodyFat {
                    OnboardingLabeledCard(label: String(localized: "Current")) {
                        bodyFatWheel(String(localized: "Body Fat %"), selection: $bodyFatPercentage)
                        Text("Common ranges: Men 10–25%, Women 18–35%")
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity)
                    }
                    .transition(.opacity)
                    goalBodyFatCard
                        .transition(.opacity)
                } else {
                    HStack(spacing: 14) {
                        Image(systemName: "function")
                            .font(.system(size: 20, weight: .medium))
                            .foregroundStyle(.secondary)
                            .frame(width: 30)
                            .accessibilityHidden(true)
                        Text(String(localized: "No worries! We'll use a standard formula\nbased on your height, weight, and age.").onOneLine)
                            .font(.system(.subheadline, design: .rounded))
                            .foregroundStyle(.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .onboardingCard()
                    .transition(.opacity)
                }
            }
        } footer: {
            continueFooter(from: .bodyFat)
        }
    }

    private var goalBodyFatCard: some View {
        VStack(alignment: .leading, spacing: 4) {
            Toggle(isOn: Binding(
                get: { goalBodyFatPercentInt != nil },
                // Starts at the current value, so there is little to scroll.
                set: { isOn in withAnimation(.snappy) { goalBodyFatPercentInt = isOn ? bodyFatPercentage : nil } }
            )) {
                OnboardingCardLabel(String(localized: "Goal (optional)"))
            }
            .tint(AppColors.calorie)

            if goalBodyFatPercentInt != nil {
                bodyFatWheel(String(localized: "Goal Body Fat %"), selection: Binding(
                    get: { goalBodyFatPercentInt ?? bodyFatPercentage },
                    set: { goalBodyFatPercentInt = $0 }
                ))
            } else {
                Text("You can set this later in Settings.")
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .onboardingCard()
    }

    private func bodyFatWheel(_ title: String, selection: Binding<Int>) -> some View {
        Picker(title, selection: selection) {
            ForEach(BodyFatWheel.values, id: \.self) { value in
                Text(verbatim: BodyFatWheel.fraction(for: value).formatted(.percent.precision(.fractionLength(1)))).tag(value)
            }
        }
        .pickerStyle(.wheel)
        .frame(maxWidth: .infinity)
        .frame(height: OnboardingLayout.wheelHeight)
    }

    // MARK: - 5: Activity

    private var activityPage: some View {
        // The largest text needs the height for the list, so the switch then scrolls with it.
        let pinsSwitch = !dynamicTypeSize.isAccessibilitySize
        return OnboardingPage(
            title: String(localized: "How active are you?"),
            subtitle: String(localized: "Choose based on your average week, including work and exercise.")
        ) {
            VStack(spacing: 10) {
                ForEach(ActivityLevel.allCases, id: \.self) { level in
                    // "What it means\nSteps a day"
                    let lines = level.subtitle.split(separator: "\n", maxSplits: 1).map(String.init)
                    OnboardingChoiceCard(
                        icon: level.icon, title: level.displayName,
                        detail: lines.first, selectedDetail: lines.count > 1 ? lines[1] : nil,
                        verticalPadding: 12,
                        isSelected: activityLevel == level
                    ) {
                        withAnimation(.snappy) { activityLevel = level }
                    }
                }
                if !pinsSwitch { outsideWorkoutsCard }
            }
        } footer: {
            OnboardingFooter(
                title: String(localized: "Continue"),
                action: { advance(from: .activity) },
                accessory: { if pinsSwitch { outsideWorkoutsCard } }
            )
        }
    }

    private var outsideWorkoutsCard: some View {
        // The row from Settings, with its explanation behind the "i", so the list keeps the height.
        SettingsHelpRow(String(localized: "I work out outside Fud AI"), help: .trainsOutsideApp) { title in
            Toggle(title, isOn: $trainsOutsideApp)
                .tint(AppColors.calorie)
                .accessibilityIdentifier("onboarding.trainsOutsideApp")
        }
        .font(.system(.subheadline, design: .rounded, weight: .semibold))
        .onboardingCard(padding: 14)
    }

    // MARK: - 6: Goal

    private var goalPage: some View {
        OnboardingPage(
            title: String(localized: "What's your goal?"),
            subtitle: String(localized: "You can change this anytime")
        ) {
            VStack(spacing: OnboardingLayout.spacing) {
                ForEach(WeightGoal.allCases, id: \.self) { choice in
                    OnboardingChoiceCard(icon: choice.icon, title: choice.displayName, isSelected: goal == choice) {
                        withAnimation(.snappy) { goal = choice }
                    }
                }
            }
        } footer: {
            continueFooter(from: .goal)
        }
    }

    /// Starts the target 5 kg or 10 lbs from today's weight, in the direction of the goal.
    private func seedTargetIfNeeded() {
        let seed = TargetSeed(goal: goal, weightKg: currentWeightKg, isMetric: isWeightMetric)
        guard targetSeed != seed else { return }
        targetSeed = seed
        let sign = goal == .lose ? -1 : 1
        targetWeightLbsWhole = min(500, max(60, weightLbsWhole + 10 * sign))
        targetWeightLbsTenth = weightLbsTenth
        targetWeightKgWhole = min(250, max(30, weightKgWhole + 5 * sign))
        targetWeightKgTenth = weightKgTenth
    }

    // MARK: - 7: Target weight

    private var targetProblem: OnboardingRules.TargetProblem? { answers.targetProblem }

    private var targetWeightPage: some View {
        OnboardingPage(
            title: String(localized: "What's your\ndesired weight?"),
            subtitle: goal.displayName
        ) {
            VStack(spacing: OnboardingLayout.spacing) {
                VStack(alignment: .leading, spacing: 12) {
                    OnboardingCardLabel(LocalizedDisplayText.text("Goal Weight"))
                    if isWeightMetric {
                        OnboardingWeightWheel(
                            whole: $targetWeightKgWhole, tenth: $targetWeightKgTenth, range: 30...250, unit: "kg"
                        )
                    } else {
                        OnboardingWeightWheel(
                            whole: $targetWeightLbsWhole, tenth: $targetWeightLbsTenth, range: 60...500, unit: "lbs"
                        )
                    }
                    Divider()
                    HStack(spacing: 12) {
                        Text("Current")
                            .foregroundStyle(.secondary)
                        Text(verbatim: weightText(shownWeight))
                            .fontWeight(.semibold)
                        Spacer(minLength: 0)
                        Text(verbatim: weightDifferenceText)
                            .fontWeight(.semibold)
                            .foregroundStyle(targetProblem == nil ? AppColors.calorie : .secondary)
                            .contentTransition(.numericText())
                            .animation(.snappy, value: weightDifferenceText)
                    }
                    .font(.system(.body, design: .rounded))
                    .monospacedDigit()
                }
                .onboardingCard()

                if let problem = targetProblem {
                    OnboardingNotice(text: message(for: problem))
                } else if OnboardingRules.isBelowHealthyWeight(targetKg: targetWeightKg, heightCm: currentHeightCm) {
                    OnboardingNotice(text: String(localized: "This target is below the healthy weight range for your height. Check with a doctor first."))
                }
            }
        } footer: {
            continueFooter(from: .targetWeight)
        }
    }

    private var weightDifferenceText: String {
        let difference = ((shownTargetWeight - shownWeight) * 10).rounded() / 10
        let number = difference.formatted(.number.precision(.fractionLength(0...1)).sign(strategy: .always(includingZero: false)))
        return "\(number) \(weightUnit)"
    }

    private func message(for problem: OnboardingRules.TargetProblem) -> String {
        switch problem {
        case .loseNeedsLower: String(localized: "A Lose goal needs a target below your current weight.")
        case .gainNeedsHigher: String(localized: "A Gain goal needs a target above your current weight.")
        }
    }

    // MARK: - 8: Pace

    private static let paces: [(speed: Int, icon: String, title: String)] = [
        (0, "tortoise.fill", String(localized: "Slow")),
        (1, "hare.fill", String(localized: "Recommended")),
        (2, "bolt.fill", String(localized: "Fast")),
    ]

    private var pacePage: some View {
        OnboardingPage(
            title: String(localized: "How fast do you want\nto reach your goal?"),
            subtitle: goal == .gain
                ? String(localized: "Weight gain speed per week")
                : String(localized: "Weight loss speed per week")
        ) {
            VStack(spacing: OnboardingLayout.spacing) {
                VStack(spacing: 0) {
                    Text(verbatim: weeklyAmount(weeklyChangeKg))
                        .font(.system(size: 48, weight: .bold, design: .rounded))
                        .monospacedDigit()
                        .contentTransition(.numericText(value: weeklyChangeKg))
                    Text("per week")
                        .font(.system(.callout, design: .rounded))
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .accessibilityElement(children: .combine)

                paceTiles
                arrivalCard
            }
        } footer: {
            continueFooter(from: .pace)
        }
    }

    private var paceTiles: some View {
        let isStacked = dynamicTypeSize.isAccessibilitySize
        let layout = isStacked
            ? AnyLayout(VStackLayout(spacing: OnboardingLayout.spacing))
            : AnyLayout(HStackLayout(spacing: 10))
        return layout {
            ForEach(Self.paces, id: \.speed) { pace in
                OnboardingTile(
                    icon: pace.icon, title: pace.title,
                    detail: weeklyAmount(Self.weeklyChangeKg(for: pace.speed)),
                    iconSize: 22, minHeight: 92, isSelected: goalSpeed == pace.speed
                ) {
                    withAnimation(.snappy) { goalSpeed = pace.speed }
                }
                // Side by side the names have little room. Growing all three less keeps them alike.
                .dynamicTypeSize(...(isStacked ? .accessibility5 : .large))
            }
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private var arrivalCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(arrivalText)
                .font(.system(.body, design: .rounded, weight: .semibold))
            Text(verbatim: goalDateText)
                .font(.system(.subheadline, design: .rounded, weight: .medium))
            Text(LocalizedDisplayText.text(
                goalSpeed == 1 ? "The most balanced pace, motivating and sustainable."
                    : goalSpeed == 0 ? "Gentle and sustainable. Great for long-term habits."
                    : "Aggressive but doable. Requires strong discipline."
            ))
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(.secondary)
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
        .onboardingCard()
        .accessibilityElement(children: .combine)
    }

    /// "You'll reach your goal in 70 days", with the days in the accent colour.
    private var arrivalText: AttributedString {
        var days = AttributedString(String(localized: "onboarding.arrival.days", defaultValue: "\(daysToGoal) days"))
        days.foregroundColor = AppColors.calorie
        return AttributedString(String(localized: "You'll reach your goal in ")) + days
    }

    // MARK: - 9: Notifications

    private struct SampleReminder: Identifiable {
        let icon: String
        let title: String
        let text: String
        let hour: Int
        var id: Int { hour }
    }

    /// The reminders that Continue sets up, in the words the app sends.
    private static let sampleReminders = [
        SampleReminder(
            icon: MealType.breakfast.icon,
            title: String(localized: "Breakfast Time", comment: "Title of the daily breakfast reminder notification."),
            text: String(localized: "Don't forget to log your breakfast!", comment: "Body of the daily breakfast reminder notification."),
            hour: 8
        ),
        SampleReminder(
            icon: MealType.lunch.icon,
            title: String(localized: "Lunch Time", comment: "Title of the daily lunch reminder notification."),
            text: String(localized: "Snap a photo to keep tracking!", comment: "Body of the daily lunch reminder notification; suggests logging lunch with a photo."),
            hour: 12
        ),
        SampleReminder(
            icon: MealType.dinner.icon,
            title: String(localized: "Dinner Time", comment: "Title of the daily dinner reminder notification."),
            text: String(localized: "Log your dinner to stay on track!", comment: "Body of the daily dinner reminder notification."),
            hour: 19
        ),
    ]

    private var notificationsPage: some View {
        OnboardingPage(
            title: String(localized: "Be reminded to\nlog meals"),
            subtitle: String(localized: "Get gentle reminders at meal times\nso you never forget to track.")
        ) {
            VStack(spacing: 10) {
                ForEach(Self.sampleReminders) { reminder in
                    HStack(alignment: .top, spacing: 14) {
                        Image(systemName: reminder.icon)
                            .font(.system(size: 20, weight: .medium))
                            .foregroundStyle(AppColors.calorie)
                            .frame(width: 30, height: 24)
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(alignment: .firstTextBaseline, spacing: 8) {
                                Text(reminder.title)
                                    .font(.system(.body, design: .rounded, weight: .semibold))
                                Spacer(minLength: 0)
                                Text(verbatim: timeText(hour: reminder.hour))
                                    .font(.system(.footnote, design: .rounded))
                                    .foregroundStyle(.secondary)
                                    .monospacedDigit()
                            }
                            Text(reminder.text)
                                .font(.system(.subheadline, design: .rounded))
                                .foregroundStyle(.secondary)
                        }
                        .fixedSize(horizontal: false, vertical: true)
                    }
                    .onboardingCard()
                    .accessibilityElement(children: .combine)
                }
            }
        } footer: {
            OnboardingFooter(
                title: String(localized: "Continue"),
                isBusy: isAskingPermission,
                action: allowReminders,
                quiet: {
                    OnboardingQuietButton(title: String(localized: "Skip")) {
                        notificationsEnabled = false
                        advance(from: .notifications)
                    }
                    .disabled(isAskingPermission)
                }
            )
        }
    }

    private func timeText(hour: Int) -> String {
        let date = Calendar.current.date(bySettingHour: hour, minute: 0, second: 0, of: Date()) ?? Date()
        return date.formatted(date: .omitted, time: .shortened)
    }

    private func allowReminders() {
        isAskingPermission = true
        Task {
            let granted = await notificationManager.requestAuthorization()
            notificationsEnabled = granted
            if granted {
                notificationManager.scheduleMealReminders(
                    breakfastEnabled: true, breakfastHour: 8, breakfastMinute: 0,
                    lunchEnabled: true, lunchHour: 12, lunchMinute: 0,
                    dinnerEnabled: true, dinnerHour: 19, dinnerMinute: 0
                )
            }
            isAskingPermission = false
            advance(from: .notifications)
        }
    }

    // MARK: - 10: Apple Health

    private var healthPage: some View {
        OnboardingPage(
            title: String(localized: "Connect to\nApple Health"),
            subtitle: String(localized: "Keep your nutrition, steps, and body\nmeasurements in sync automatically.")
        ) {
            OnboardingFeatureList(rows: [
                .init(icon: "fork.knife", title: LocalizedDisplayText.text("Nutrition Data")),
                .init(icon: "scalemass.fill", title: LocalizedDisplayText.text("Weight Sync")),
                .init(icon: "figure.stand", title: LocalizedDisplayText.text("Body Measurements")),
                .init(icon: "figure.walk", title: LocalizedDisplayText.text("Daily Steps")),
                .init(icon: "applewatch", title: LocalizedDisplayText.text("Apple Watch Workouts")),
            ])
        } footer: {
            OnboardingFooter(title: String(localized: "Continue"), isBusy: isAskingPermission, action: connectHealth)
        }
    }

    private func connectHealth() {
        isAskingPermission = true
        Task {
            let authorized = await healthKitManager.requestAuthorization()
            if authorized {
                UserDefaults.standard.set(true, forKey: "healthKitEnabled")

                // Write current profile data to Health, except values the
                // welcome-back import read from Health: they'd be duplicates.
                let p = profile
                let fromHealth = healthImport?.prefill
                if fromHealth?.weightKg == nil {
                    healthKitManager.writeWeight(kg: p.weightKg, date: .now)
                }
                if fromHealth?.heightCm == nil {
                    healthKitManager.writeHeight(cm: p.heightCm)
                }
                if let bf = p.bodyFatPercentage, fromHealth?.bodyFatFraction == nil {
                    healthKitManager.writeBodyFat(fraction: bf)
                }

                // Read Health data back into the profile.
                let measurements = await healthKitManager.fetchLatestBodyMeasurements()
                if let dob = measurements.dob { birthday = OnboardingRules.birthdayWheel(dob) }
                if let sex = ReturningUser.gender(for: measurements.sex) { gender = sex }
            }
            isAskingPermission = false
            advance(from: .health)
        }
    }

    // MARK: - Deficit on Home

    /// After Health, which "Burned today" needs.
    private var homeDeficitPage: some View {
        OnboardingPage(title: HomeDeficitText.question, subtitle: HomeDeficitText.subtitle) {
            HomeDeficitPicker()
        } footer: {
            OnboardingFooter(title: String(localized: "Continue")) { advance(from: .homeDeficit) }
        }
    }

    // MARK: - Weight study

    /// Not again to someone who already joined on this phone.
    private var offersStudy: Bool {
        WeightStudy.isShown && weightStudy.isTakingPeople && WeightStudy.canTakePart(profile)
            && (!weightStudy.isSharing || step == .weightStudy)
    }

    private var weightStudyPage: some View {
        OnboardingPage(
            title: WeightStudyText.string("Help build a better weight formula"),
            subtitle: WeightStudyText.string("Your weight can jump from one day to the next, often because of water. Share your daily numbers and help us try to build a formula for your true weight.")
        ) {
            VStack(alignment: .leading, spacing: 20) {
                WeightStudyPeople()
                WeightStudyFacts().onboardingCard(padding: 20)
            }
        } footer: {
            OnboardingFooter(
                title: WeightStudyText.string("Share My Numbers"), isBusy: weightStudy.isBusy, action: joinWeightStudy,
                accessory: { WeightStudyAgreement(failed: weightStudyFailed) },
                quiet: {
                    OnboardingQuietButton(title: String(localized: "Not now"), action: leaveWeightStudy)
                        .disabled(weightStudy.isBusy)
                }
            )
        }
    }

    private func joinWeightStudy() {
        weightStudyFailed = false
        Task {
            if await weightStudy.start(includesPast: true, profile: profile) { leaveWeightStudy() } else { weightStudyFailed = true }
        }
    }

    private func leaveWeightStudy() {
        // Answered here, so the popup for existing users doesn't ask again.
        UserDefaults.standard.set(true, forKey: WeightStudyStore.introSeenKey)
        advance(from: .weightStudy)
    }

    // MARK: - 11: AI

    private var aiPage: some View {
        OnboardingAIPage(
            substep: aiSubstep,
            provider: $aiProvider,
            hasAcceptedTerms: $hasAcceptedTerms,
            transition: pageTransition,
            onChoose: { substep in move { aiSubstep = substep } },
            onAccept: acceptAIChoice
        )
    }

    private func acceptAIChoice() {
        aiConsentGiven = true
        acceptedTermsAndPrivacy = true
        // Someone starting on the free scans is switched to hosted when onboarding ends,
        // so working out the plan does not use one of them up.
        AIModeSettings.mode = (aiSubstep == .hosted && rc.hasHostedEntitlement) ? .hosted : .byok
        advance(from: .ai)
    }

    // MARK: - 12: Building the plan

    private var buildingPage: some View {
        OnboardingBuildingPage(
            profile: profile, heightMetric: isHeightMetric, weightMetric: isWeightMetric
        ) { result in
            guard step == .building else { return }
            aiGoal = result
            let p = profile
            plan = result.map { .init(calories: $0.calories, protein: $0.protein, fat: $0.fat) }
                ?? .init(calories: p.dailyCalories, protein: p.proteinGoal, fat: p.fatGoal)
            advance(from: .building)
        }
    }

    // MARK: - 13: Plan

    private static let planEditedKey = "onboardingPlanEdited"

    private var planValues: OnboardingRules.PlanValues {
        plan ?? .init(calories: profile.dailyCalories, protein: profile.proteinGoal, fat: profile.fatGoal)
    }

    private var planPage: some View {
        OnboardingPlanPage(
            plan: Binding(get: { planValues }, set: { plan = $0 }),
            rows: planRows,
            // Remembered so that Adaptive Goals isn't turned on when onboarding ends: its
            // weekly run would overwrite these numbers.
            onEdit: { UserDefaults.standard.set(true, forKey: Self.planEditedKey) },
            onFinish: {
                // The plans are offered once, as onboarding ends. Closing them goes on
                // into the app with the free scans.
                if aiSubstep == .hosted, !rc.hasHostedEntitlement, !didOfferPlans {
                    didOfferPlans = true
                    showFinalPlans = true
                } else {
                    finishOnboarding()
                }
            }
        )
        .sheet(isPresented: $showFinalPlans, onDismiss: finishOnboarding) {
            HostedPaywallView(onSubscribed: { showFinalPlans = false }, showsOwnKeyLink: false)
        }
    }

    private var planRows: [OnboardingPlanPage.Row] {
        var rows = [OnboardingPlanPage.Row(
            label: String(localized: "Estimated Maintenance"),
            value: EnergyUnit.kcal.format(kcal: aiGoal?.maintenance ?? Int(profile.tdee))
        )]
        guard goal != .maintain else { return rows }
        rows.append(.init(
            label: String(localized: "Weekly Change"),
            value: weeklyAmount(goal == .lose ? -weeklyChangeKg : weeklyChangeKg, signed: true)
        ))
        rows.append(.init(label: LocalizedDisplayText.text("Goal Weight"), value: weightText(shownTargetWeight)))
        rows.append(.init(label: String(localized: "Date"), value: goalDateText))
        return rows
    }

    /// Saves the plan and enters the app.
    private func finishOnboarding() {
        var editedProfile = profile
        editedProfile.planMaintenance = aiGoal?.maintenance
        editedProfile.planMaintenanceFromLogs = aiGoal?.fromLogs
        if let nutrients = aiGoal?.nutrients {
            OptionalNutrientGoals.save(OptionalNutrientGoals.current.applying(nutrients))
        }
        let values = planValues
        editedProfile.customCalories = values.calories
        editedProfile.customProtein = values.protein
        editedProfile.customFat = values.fat
        editedProfile.customCarbs = values.carbs
        editedProfile.autoBalanceMacro = .carbs
        editedProfile.save()
        // Hosted transcription needs a plan, so someone starting on the free scans
        // logs by voice with the phone's own recognizer.
        let startsOnFreeScans = aiSubstep == .hosted && !rc.hasHostedEntitlement
        SpeechSettings.setInitialProvider(matching: startsOnFreeScans ? nil : aiProvider)
        // Seed only new users; keep the legacy fallback and saved choices intact.
        if !hasCompletedOnboarding,
           UserDefaults.standard.object(forKey: FoodLogSortOrder.storageKey) == nil {
            UserDefaults.standard.set(
                FoodLogSortOrder.latestMealsFirst.rawValue,
                forKey: FoodLogSortOrder.storageKey
            )
        }
        // Fresh installs must never see the "existing user" post-update prompts.
        PostUpdatePrompts.markAllSeenForFreshInstall()
        if aiSubstep == .hosted { AIModeSettings.mode = .hosted }
        hasCompletedOnboarding = true
    }
}
