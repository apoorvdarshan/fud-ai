import SwiftUI

/// "Estimate Missing Nutrients" and "More Nutrition" on the review and edit pages: every nutrient
/// under its heading, and what else the food's label prints.
struct FoodNutritionSection: View {
    /// The food's own amounts, and what they are multiplied by for the portion on the page.
    @Binding var nutrients: MealMicronutrientSnapshot
    let scale: Double
    /// The amounts of that portion, as they will be saved.
    let shown: MealMicronutrientSnapshot
    let isUnlocked: Bool
    /// Set where the page has no other lock for the numbers.
    var onToggleLock: (() -> Void)?
    /// What to ask the AI; nil while there is no food to ask about.
    let estimate: MissingNutrients?
    let estimator: MissingNutrientsEstimator

    @AppStorage(AminoAcidSettings.enabledKey) private var aminoAcidsEnabled = false
    @State private var showsMore = false
    @State private var showsSupplements = false

    private var hasSupplements: Bool {
        NutrientGroup.supplements.nutrients.contains { (nutrients[$0] ?? 0) > 0 }
    }

    var body: some View {
        if let estimate, !estimate.missing.isEmpty {
            Section {
                estimateButton(for: estimate)
                if let message = estimator.errorMessage {
                    Text(message)
                        .font(.footnote)
                        .foregroundStyle(.red)
                }
            } footer: {
                if AIModeSettings.isHosted {
                    Text("AI estimates what the label or barcode doesn't list.") + Text(verbatim: " ") + Text("Uses one AI scan.")
                } else {
                    Text("AI estimates what the label or barcode doesn't list.")
                }
            }
            .listRowBackground(AppColors.appCard)
        }

        Section {
            SettingsDisclosure(isExpanded: $showsMore) {
                if let onToggleLock { lockButton(onToggleLock) }
                ForEach([NutrientGroup.detailed, .vitamins, .minerals]) { group in
                    FoodNutrientHeading(Text(group.title))
                    ForEach(group.nutrients) { row(for: $0) }
                }
                SettingsDisclosure(isExpanded: $showsSupplements) {
                    ForEach(NutrientGroup.supplements.nutrients) { row(for: $0) }
                } title: {
                    Text(NutrientGroup.supplements.title)
                }
                if aminoAcidsEnabled {
                    FoodNutrientHeading(Text("Amino acids (AI estimate)"))
                    ForEach(AminoAcid.allCases) { row(for: $0) }
                }
                if !shown.labelNutrients.isEmpty {
                    FoodNutrientHeading(Text("Also on the Label"))
                    ForEach(shown.labelNutrients) { nutrient in
                        FoodNutrientRow(label: nutrient.name, unit: nutrient.unit.rawValue, localizesLabel: false) {
                            Text(NutrientAmount.text(nutrient.amount))
                        }
                        .accessibilityElement(children: .combine)
                    }
                }
            } title: {
                Text("More Nutrition")
            }
        }
        .listRowBackground(AppColors.appCard)
        .onChange(of: hasSupplements, initial: true) { _, hasAny in
            if hasAny { showsSupplements = true }
        }
    }

    private func estimateButton(for estimate: MissingNutrients) -> some View {
        Button {
            let scale = scale
            estimator.run(estimate) { amounts in
                nutrients.addEstimates(amounts, scale: scale)
                withAnimation { showsMore = true }
            }
        } label: {
            Label {
                Text(estimator.isRunning ? "Estimating…" : "Estimate Missing Nutrients")
            } icon: {
                if estimator.isRunning { ProgressView() } else { Image(systemName: "sparkles") }
            }
            .font(.system(.body, design: .rounded, weight: .semibold))
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        }
        .tint(AppColors.calorie)
        .disabled(estimator.isRunning)
        .accessibilityIdentifier("food.estimateMissing")
    }

    private func lockButton(_ onToggle: @escaping () -> Void) -> some View {
        Button(action: onToggle) {
            Label(
                isUnlocked ? "Lock nutrition editing" : "Unlock nutrition editing",
                systemImage: isUnlocked ? "lock.open.fill" : "lock.fill"
            )
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .contentShape(Rectangle())
        }
        .tint(AppColors.calorie)
    }

    private func row(for nutrient: FoodNutrient) -> some View {
        FoodNutrientValueRow(
            label: nutrient.displayName, unit: nutrient.unit,
            display: shown[nutrient].map { NutrientAmount.text($0) }, edit: shown[nutrient].map { NutrientAmount.editText($0) },
            isEstimated: shown.isEstimated(nutrient), isUnlocked: isUnlocked
        ) { text in
            nutrients.setByHand(baseAmount(from: text), for: nutrient)
        }
        .accessibilityIdentifier("food.nutrient.\(nutrient.rawValue)")
    }

    private func row(for acid: AminoAcid) -> some View {
        let grams = shown.supplementalNutrients[acid.storageKey]
        return FoodNutrientValueRow(
            label: acid.englishName, unit: "g", display: grams.map { NutrientAmount.text($0) },
            edit: grams.map { NutrientAmount.editText($0) }, isUnlocked: isUnlocked
        ) { text in
            nutrients.supplementalNutrients[acid.storageKey] = baseAmount(from: text)
        }
    }

    /// What was typed for the portion, as an amount of the food itself; an empty field is unknown.
    private func baseAmount(from text: String) -> Double? {
        Self.amount(from: text).map { scale > 0 ? $0 / scale : $0 }
    }

    /// Takes a decimal point or comma, in the digits of any language.
    static func amount(from text: String) -> Double? {
        let plain = text.trimmingCharacters(in: .whitespacesAndNewlines).withWesternDigits
            .replacingOccurrences(of: "[,٫]", with: ".", options: .regularExpression)
        guard let amount = Double(plain), amount.isFinite else { return nil }
        return max(0, amount)
    }
}

/// The title of a few rows inside "More Nutrition".
private struct FoodNutrientHeading: View {
    let title: Text

    init(_ title: Text) { self.title = title }

    var body: some View {
        title
            .font(.footnote.weight(.semibold))
            .foregroundStyle(.secondary)
            .accessibilityAddTraits(.isHeader)
    }
}

/// A nutrient that can be typed in while the numbers are open. "—" is an amount nobody knows.
private struct FoodNutrientValueRow: View {
    let label: String
    let unit: String
    let display: String?
    let edit: String?
    var isEstimated = false
    let isUnlocked: Bool
    let onEdit: (String) -> Void
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        FoodNutrientRow(label: label, unit: unit, isEstimated: isEstimated) {
            FoodNumberText(
                label: label,
                displayValue: display ?? NutritionDetailRow.unknown,
                editValue: edit ?? "",
                isUnlocked: isUnlocked,
                sum: .nutrient,
                placeholder: NutritionDetailRow.unknown,
                onEdit: onEdit
            )
            .frame(minWidth: isUnlocked ? 76 : nil, maxWidth: isUnlocked ? (typeSize.isAccessibilitySize ? 220 : 118) : nil)
            .padding(.horizontal, isUnlocked ? 10 : 0)
            .padding(.vertical, isUnlocked ? 5 : 0)
            .background(
                isUnlocked ? AppColors.calorie.opacity(0.1) : .clear,
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
        }
        .accessibilityElement(children: isUnlocked ? .contain : .combine)
    }
}

// MARK: - Estimating

/// One "Estimate Missing Nutrients" request of a food page. Closing the page drops the answer.
@MainActor @Observable
final class MissingNutrientsEstimator {
    private(set) var isRunning = false
    private(set) var errorMessage: String?
    var showsQuotaPaywall = false
    var showsPlans = false
    @ObservationIgnored private var task: Task<Void, Never>?

    deinit { task?.cancel() }

    func run(
        _ food: MissingNutrients,
        estimate: @escaping (MissingNutrients) async throws -> [FoodNutrient: Double] = GeminiService.estimateMissingNutrients,
        apply: @escaping ([FoodNutrient: Double]) -> Void
    ) {
        guard !isRunning else { return }
        isRunning = true
        errorMessage = nil
        task = Task { [weak self] in
            let result: Result<[FoodNutrient: Double], Error>
            do { result = .success(try await estimate(food)) } catch { result = .failure(error) }
            guard let self, !Task.isCancelled else { return }
            isRunning = false
            switch result {
            case .success(let amounts): apply(amounts)
            case .failure(let error): show(error)
            }
        }
    }

    /// For when the food became another one meanwhile.
    func cancel() {
        task?.cancel()
        task = nil
        isRunning = false
        errorMessage = nil
    }

    /// The plans when there are no scans left, as for every other request.
    private func show(_ error: Error) {
        switch error {
        case HostedAIQuotaError.quotaExceeded: showsQuotaPaywall = true
        case HostedAIQuotaError.noActiveSubscription: showsPlans = true
        case GeminiService.AnalysisError.noAPIKey: errorMessage = GeminiService.analysisErrorMessage(error)
        // Says what helps, without a way out of the page: that would lose the food on it.
        case _ where AIErrorKind(error)?.isLimit == true: errorMessage = GeminiService.analysisErrorMessage(error)
        default: errorMessage = String(localized: "Couldn't estimate the missing nutrients. Try again.")
        }
    }
}

/// What makes a food another one for an estimate that is still running. Its amount doesn't.
struct EstimatedFood: Equatable {
    let name: String
    let calories: Int
    let protein: Double
    let carbs: Double
    let fat: Double
    let grams: Double
    let ingredients: [MealIngredient]
}

extension View {
    /// Drops the answer once `food` is another one, and shows the plans when no scan is left.
    func estimatesMissingNutrients(of food: EstimatedFood, with estimator: MissingNutrientsEstimator) -> some View {
        modifier(MissingNutrientsEstimates(food: food, estimator: estimator))
    }
}

private struct MissingNutrientsEstimates: ViewModifier {
    let food: EstimatedFood
    @Bindable var estimator: MissingNutrientsEstimator
    @State private var showsCredits = false

    func body(content: Content) -> some View {
        content
            .onChange(of: food) { estimator.cancel() }
            .sheet(isPresented: $estimator.showsQuotaPaywall) {
                HostedQuotaSoftPaywall(
                    onBuyCreditsOrUpgrade: {
                        if RevenueCatManager.shared.hasHostedEntitlement {
                            showsCredits = true
                        } else {
                            estimator.showsPlans = true
                        }
                    },
                    onSwitchBYOK: {}
                )
            }
            .sheet(isPresented: $estimator.showsPlans) { HostedPaywallView() }
            .sheet(isPresented: $showsCredits) { HostedCreditsSheet() }
    }
}
