//
//  HostedAISettingsView.swift
//  calorietracker
//

import SwiftUI
import RevenueCat

struct HostedAISettingsView: View {
    @State private var rc = RevenueCatManager.shared
    @State private var quotaManager = HostedAIQuotaManager.shared
    @State private var aiMode = AIModeSettings.mode
    @State private var showPaywall = false
    @State private var showCredits = false
    @State private var isRestoring = false
    @State private var restoreMessage: String?

    /// Server-reported numbers (the Worker owns the ledger); cached for display.
    private var quota: HostedAIQuotaSnapshot {
        quotaManager.snapshot(plan: rc.activePlan)
    }

    var body: some View {
        List {
            Section {
                SettingsMenu(title: "AI Mode", systemImage: "sparkles", value: aiMode.displayName, selection: $aiMode) {
                    ForEach(AIMode.allCases) { mode in
                        Text(mode.displayName).tag(mode)
                    }
                }
                .onChange(of: aiMode) { _, newValue in
                    // Without a plan, hosted runs on the free scans while any are left.
                    if newValue == .hosted && !rc.hasHostedEntitlement && quotaManager.freeActionsRemaining == 0 {
                        aiMode = .byok
                        showPaywall = true
                    } else {
                        AIModeSettings.mode = newValue
                    }
                }
            } footer: {
                Text("BYOK uses your own provider keys with no limits. Hosted uses Fud AI’s Plus/Pro plan and burns your daily pool, then credit bank.")
            }
            .listRowBackground(AppColors.appCard)

            if aiMode == .hosted {
                Section {
                    row("Plan", "crown.fill") {
                        AppStatusTag(text: rc.activePlan.displayName, color: AppColors.calorie)
                    }
                    if !rc.hasHostedEntitlement {
                        row("Free scans left", "camera.fill") { number("\(quotaManager.freeActionsRemaining)") }
                    }
                    if let end = rc.trialEndsAt {
                        row("Trial ends", "calendar") {
                            Text(end.formatted(date: .abbreviated, time: .shortened))
                                .foregroundStyle(.secondary)
                        }
                    }
                    if rc.hasHostedEntitlement {
                        row("Today (UTC)", "chart.bar.fill") {
                            number("\(quota.dailyUsed)") + Text(verbatim: "/\(quota.dailyLimit)").foregroundStyle(.secondary)
                        }
                        row("Credit bank", "bolt.fill") { number("\(quota.creditBank)") }
                    }
                } header: {
                    Text("Hosted Plan")
                } footer: {
                    Text("Usage is metered by Fud AI’s server per AI call and resets at midnight UTC. Coach replies that need several tool calls use several actions.")
                }
                .listRowBackground(AppColors.appCard)

                HostedBackupSection()

                Section {
                    Button("Subscribe or Upgrade") { showPaywall = true }
                        .buttonStyle(AppPrimaryButtonStyle())
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                }
            }

            Section {
                if aiMode == .hosted {
                    action("Buy Credits", "plus.circle.fill") { showCredits = true }
                        .disabled(!rc.hasHostedEntitlement)
                }
                action("Restore Purchases", "arrow.clockwise") {
                    Task { await restore() }
                }
                .disabled(isRestoring)
            }
            .listRowBackground(AppColors.appCard)
        }
        .settingsList()
        .navigationTitle("AI Access")
        .task {
            await rc.refreshCustomerInfo()
            await rc.loadOfferings()
            if rc.hasHostedEntitlement || aiMode == .hosted {
                await quotaManager.refresh()
            }
        }
        .sheet(isPresented: $showPaywall) {
            HostedPaywallView()
        }
        .sheet(isPresented: $showCredits) {
            HostedCreditsSheet()
        }
        .alert("Restore Purchases", isPresented: Binding(
            get: { restoreMessage != nil },
            set: { if !$0 { restoreMessage = nil } }
        )) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(restoreMessage ?? "")
        }
    }

    private func row(_ title: LocalizedStringKey, _ systemImage: String, @ViewBuilder value: () -> some View) -> some View {
        SettingsRow(title: Text(title), icon: { SettingsIcon(systemImage: systemImage) }, trailing: value)
            .accessibilityElement(children: .combine)
    }

    private func number(_ value: String) -> Text {
        Text(verbatim: value)
            .font(.system(.title3, design: .rounded, weight: .bold))
            .monospacedDigit()
            .foregroundStyle(Color.primary)
    }

    private func action(_ title: LocalizedStringKey, _ systemImage: String, run: @escaping () -> Void) -> some View {
        Button(action: run) { SettingsLabel(title, systemImage: systemImage) }
            .tint(.primary)
    }

    private func restore() async {
        isRestoring = true
        defer { isRestoring = false }
        do {
            try await rc.restorePurchases()
            restoreMessage = String(localized: "Purchases restored.")
        } catch {
            restoreMessage = error.localizedDescription
        }
    }
}

/// Which model on this iPhone answers when hosted AI can't be reached. Hidden where none could.
private struct HostedBackupSection: View {
    // Read through `HostedBackup.choice`; this makes the section follow changes.
    @AppStorage(HostedBackup.settingKey) private var saved: String?

    var body: some View {
        let offered = HostedBackup.offered
        if !offered.isEmpty {
            let selected = HostedBackup.choice().flatMap { offered.contains($0) ? $0 : nil }
            Section {
                SettingsMenu(
                    title: "Backup", systemImage: "iphone",
                    value: selected?.displayName ?? String(localized: "Off"),
                    selection: Binding(get: { selected }, set: { HostedBackup.choose($0) })
                ) {
                    ForEach(offered) { Text(verbatim: $0.displayName).tag(Optional($0)) }
                    Text("Off").tag(AIProvider?.none)
                }
                .accessibilityIdentifier("settings.hostedBackup")
                if selected == .appleIntelligence, let issue = HostedBackup.appleIntelligenceIssue {
                    SettingsNotice(text: Text(verbatim: issue))
                }
            } footer: {
                VStack(alignment: .leading, spacing: 4) {
                    Text("If Fud AI’s service can’t be reached, this model on your iPhone answers instead. It can be less accurate, and its answers use no scans or credits.", tableName: HostedBackupText.table)
                    if selected == .appleIntelligence, !AIProvider.appleIntelligence.supportsVision {
                        Text("Apple Intelligence reads food photos on iOS 27 or later.", tableName: HostedBackupText.table)
                    }
                }
            }
            .listRowBackground(AppColors.appCard)
        }
    }
}

// MARK: - Paywall model types
//
// Release-build crash history for this sheet (device SIGSEGV on open):
//
// 1. A `private enum BillingPeriod` nested inside `HostedPaywallView`, used as
//    a `ForEach` id (`\.id`, then `\.rawValue`), died in `_swift_getKeyPath`.
// 2. After that, `private func periodButton(_:) -> some View` whose body
//    changed shape (`if period == .yearly, let savings { Text }`) plus
//    `matchedGeometryEffect` died in `swift_getOpaqueTypeMetadata` /
//    `__swift_instantiateGenericMetadata`.
//
// Rules for everything below, in order of the incidents above:
// - Billing/catalog types live at file scope, never nested in a view.
// - No `ForEach` over app or RevenueCat types. Fixed lists are spelled out
//   explicitly; dynamic lists iterate `[String]` with `id: \.self` only.
// - Repeated UI is a concrete `struct … : View` with plain stored properties,
//   not a `some View` helper. Each body has ONE shape: optional decorations are
//   always in the tree and collapsed with `opacity` / zero width when absent.
// - No `@Namespace` / `matchedGeometryEffect`; selection is a plain background.
// - No custom `ButtonStyle`; buttons are `.plain` and styled inline.

/// Billing term for a hosted subscription package.
enum HostedBillingPeriod: String, CaseIterable {
    case monthly
    case yearly

    var title: String {
        switch self {
        case .monthly: String(localized: "Monthly")
        case .yearly: String(localized: "Yearly")
        }
    }

    var perUnit: String {
        switch self {
        case .monthly: String(localized: "per month")
        case .yearly: String(localized: "per year")
        }
    }

    /// RevenueCat package types first, then StoreKit's subscription period,
    /// then the product-id suffix so custom package identifiers still map.
    init?(package: Package) {
        switch package.packageType {
        case .monthly:
            self = .monthly
            return
        case .annual:
            self = .yearly
            return
        default:
            break
        }
        if let period = package.storeProduct.subscriptionPeriod {
            switch (period.unit, period.value) {
            case (.month, 1):
                self = .monthly
                return
            case (.year, 1), (.month, 12):
                self = .yearly
                return
            default:
                break
            }
        }
        let productID = package.storeProduct.productIdentifier
        if productID.hasSuffix(".yearly") {
            self = .yearly
        } else if productID.hasSuffix(".monthly") {
            self = .monthly
        } else {
            return nil
        }
    }
}

/// What the `plus` / `pro` RevenueCat offerings resolved to, split into
/// subscriptions (by plan and term) and one-time credit packs. Credit packs are
/// exposed as plain product-identifier strings so the paywall can key rows on
/// `String` rather than on RevenueCat's Objective-C `Package` class.
struct HostedPaywallCatalog {
    var subscriptions: [HostedPlan: [HostedBillingPeriod: Package]] = [:]
    /// Deduplicated credit pack product identifiers, ascending by credit amount.
    var creditPackIDs: [String] = []
    var creditPacks: [String: Package] = [:]

    var hasCreditPacks: Bool { !creditPackIDs.isEmpty }
}

// MARK: - Sample store data (Debug simulator only)

#if DEBUG && targetEnvironment(simulator)
/// A plain Simulator run gets no prices from the store. With `--ui-testing-paywall-samples`
/// (alongside `--ui-testing`) the paywall and the credits sheet show these sample products
/// instead, for pictures and layout checks. Nothing here is compiled into a device or Release
/// build, and a sample can't be bought.
///
/// `-paywallSample <name>` picks the state: `offer` (the default), `freeDone` (free scans used
/// up, 12 meals logged), `freeDoneShort` (the same with the meals really in the diary), `plus`,
/// `pro`, `loading` or `unavailable`. With either `freeDone` and `-aiAccessMode hosted`, a food
/// described on Home gets a sample answer that uses the last free scan.
enum HostedPaywallSample: String {
    case offer, freeDone, freeDoneShort, plus, pro, loading, unavailable

    static let current: HostedPaywallSample? = {
        let arguments = CommandLine.arguments
        guard arguments.contains("--ui-testing"), arguments.contains("--ui-testing-paywall-samples") else { return nil }
        return UserDefaults.standard.string(forKey: "paywallSample").flatMap(HostedPaywallSample.init(rawValue:)) ?? .offer
    }()

    var activePlan: HostedPlan {
        switch self {
        case .plus: .plus
        case .pro: .pro
        default: .none
        }
    }

    var freeScansAreDone: Bool { self == .freeDone || self == .freeDoneShort }

    /// Nil when this launch isn't about the last free scan.
    static func scanWithLastFreeScan() -> GeminiService.FoodAnalysis? {
        guard current?.freeScansAreDone == true else { return nil }
        HostedAIQuotaManager.shared.apply(HostedAIQuotaSnapshot(
            plan: .none, day: HostedAIConstants.freeUsageDay,
            dailyUsed: HostedAIConstants.freeActions, dailyLimit: HostedAIConstants.freeActions, creditBank: 0
        ))
        return GeminiService.FoodAnalysis(
            name: "Oatmeal", calories: 300, protein: 10, carbs: 50, fat: 6, servingSizeGrams: 250
        )
    }

    func packages(for plan: HostedPlan) -> [Package] {
        guard self != .loading, self != .unavailable else { return [] }
        let isPro = plan == .pro
        return [
            Self.package(isPro ? HostedAIConstants.proMonthlyProductID : HostedAIConstants.plusMonthlyProductID,
                         price: isPro ? "19.99" : "8.99", type: .monthly, period: .init(value: 1, unit: .month)),
            Self.package(isPro ? HostedAIConstants.proYearlyProductID : HostedAIConstants.plusYearlyProductID,
                         price: isPro ? "179.99" : "39.99", type: .annual, period: .init(value: 1, unit: .year)),
        ] + Self.creditPacks
    }

    static var creditPacks: [Package] {
        [
            package(HostedAIConstants.credits50ProductID, price: "1.99"),
            package(HostedAIConstants.credits150ProductID, price: "4.99"),
            package(HostedAIConstants.credits400ProductID, price: "9.99"),
        ]
    }

    private static func package(
        _ productID: String, price: String, type: PackageType = .custom, period: SubscriptionPeriod? = nil
    ) -> Package {
        let amount = Decimal(string: price) ?? 0
        let product = TestStoreProduct(
            localizedTitle: "Sample", price: amount, currencyCode: "USD",
            localizedPriceString: amount.formatted(.currency(code: "USD")), productIdentifier: productID,
            productType: period == nil ? .consumable : .autoRenewableSubscription, localizedDescription: "Sample",
            subscriptionPeriod: period, locale: .current
        )
        return Package(identifier: productID, packageType: type, storeProduct: product.toStoreProduct(),
                       offeringIdentifier: "sample", webCheckoutUrl: nil)
    }
}
#endif

// MARK: - Paywall

/// Hosted AI paywall: header → what Plus costs (yearly and monthly option cards) → what's
/// included → credit packs, with the subscribe button and its terms pinned below. It shares the
/// onboarding's look (24 at the sides, corner 18 cards, the same main button), written out here
/// so every type stays concrete (see the crash notes above).
struct HostedPaywallView: View {
    private static let plans: [HostedPlan] = [.plus, .pro]
    private static let termsURL = URL(string: "https://fud-ai.app/terms.html")!
    private static let privacyURL = URL(string: "https://fud-ai.app/privacy.html")!

    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    var onSubscribed: (() -> Void)? = nil
    /// The way out to an own key under the purchase button. Onboarding leaves it out:
    /// the choice was just made there, and Settings is not on screen yet.
    var showsOwnKeyLink = true
    @State private var rc = RevenueCatManager.shared
    @State private var purchasingID: String?
    @State private var errorMessage: String?
    @State private var isRestoring = false
    @State private var restoreMessage: String?
    @State private var selectedPeriod: HostedBillingPeriod = .yearly
    @State private var didFinishInitialLoad = false

    private var isBusy: Bool { purchasingID != nil || isRestoring }

    /// From this text size on, the cards put the price under the name, and only the button stays
    /// pinned: its terms and links move into the page, which would otherwise be mostly bar.
    private var usesLargeText: Bool { dynamicTypeSize >= .xxxLarge }

    var body: some View {
        NavigationStack {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 28) {
                    HostedPaywallHeader(title: headerTitle, subtitle: headerSubtitle, note: freeScansNote)
                    plansSection
                    featureList
                    if catalog.hasCreditPacks {
                        creditPacksSection
                    }
                    if usesLargeText {
                        purchaseLinks
                    }
                }
                .padding(.bottom, 24)
                .frame(maxWidth: 560)
                .padding(.horizontal, 24)
                .frame(maxWidth: .infinity)
            }
            .background(AppColors.appBackground.ignoresSafeArea())
            .safeAreaInset(edge: .bottom, spacing: 0) {
                purchaseBar
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(AppColors.appBackground, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(Color.secondary)
                    }
                    .accessibilityLabel("Close")
                }
            }
            .task {
                await rc.loadOfferings()
                didFinishInitialLoad = true
                reconcileSelection()
            }
            .onChange(of: rc.offerings) { _, _ in
                reconcileSelection()
            }
            .alert("Purchase", isPresented: Binding(
                get: { errorMessage != nil },
                set: { if !$0 { errorMessage = nil } }
            )) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(errorMessage ?? "")
            }
            .alert("Restore Purchases", isPresented: Binding(
                get: { restoreMessage != nil },
                set: { if !$0 { restoreMessage = nil } }
            )) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(restoreMessage ?? "")
            }
        }
    }

    // MARK: Header

    /// Only the texts differ once the free scans are used up; the header stays the same view.
    private var headline: PaywallHeadline {
        PaywallHeadline(
            needsPlan: needsPlan, freeScansLeft: freeScansLeft, offersOwnKey: showsOwnKeyLink, aiMeals: aiMeals
        )
    }

    private var headerTitle: String {
        switch headline {
        case .plans: String(localized: "Hosted AI")
        case .freeScansDone(let meals?): String(localized: "You've logged \(meals) meals")
        case .freeScansDone(nil): String(localized: "Your free scans are used up")
        }
    }

    private var headerSubtitle: String {
        switch headline {
        case .plans:
            String(localized: "Fud AI runs the models. No API keys, no setup.")
        case .freeScansDone(.some):
            String(localized: "Your 3 free scans are used up. Keep going with Plus, or use your own AI key for free.")
        case .freeScansDone(nil):
            String(localized: "Keep going with Plus, or use your own AI key for free.")
        }
    }

    /// The free scans someone without a plan still has; nil when there is nothing to say.
    private var freeScansNote: String? {
        guard activePlan == .none, freeScansLeft > 0 else { return nil }
        return String(localized: "Free scans left: \(freeScansLeft)")
    }

    private var freeScansLeft: Int {
        #if DEBUG && targetEnvironment(simulator)
        if HostedPaywallSample.current?.freeScansAreDone == true { return 0 }
        #endif
        return HostedAIQuotaManager.shared.freeActionsRemaining
    }

    /// The app's own diary: the paywall also opens in windows that don't pass one down.
    private var aiMeals: Int {
        #if DEBUG && targetEnvironment(simulator)
        if HostedPaywallSample.current == .freeDone { return 12 }
        #endif
        return PaywallHeadline.aiMealCount(DiaryShortcutService.liveFoodStore?.loggedEntries ?? [])
    }

    // MARK: Plans

    /// Only Plus is sold, so the choice is how often to pay. Pro is no longer sold; someone who
    /// has it still sees it above the options.
    private var plansSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            if activePlan == .pro {
                HostedCurrentPlanRow(
                    label: String(localized: "Current plan"),
                    plan: HostedPlan.pro.displayName,
                    detail: dailyActions(for: .pro)
                )
                .padding(.bottom, 12)
            }
            HostedPlanHeading(
                title: HostedPlan.plus.displayName,
                badge: activePlan == .plus ? String(localized: "Current plan") : nil,
                detail: dailyActions(for: .plus)
            )
            if availablePeriods.isEmpty {
                HostedPlansStatusCard(
                    isLoading: isLoadingPlans,
                    retry: { Task { await rc.loadOfferings() } }
                )
            } else {
                // Two explicit cards; deliberately not a ForEach over HostedBillingPeriod.
                if let package = package(for: .yearly) {
                    optionCard(period: .yearly, package: package)
                }
                if let package = package(for: .monthly) {
                    optionCard(period: .monthly, package: package)
                }
                if usesLargeText {
                    HostedRenewalNote(text: ctaDetail, isCentered: false)
                }
            }
        }
    }

    private func dailyActions(for plan: HostedPlan) -> String {
        String(localized: "\(HostedAIConstants.dailyLimit(for: plan)) AI actions every day")
    }

    /// Builds the concrete card for one billing period. The returned type is always exactly
    /// `HostedOptionCard`; everything that differs is in stored values.
    private func optionCard(period: HostedBillingPeriod, package: Package) -> HostedOptionCard {
        let product = package.storeProduct
        let savings = period == .yearly ? yearlySavingsLabel : nil
        let perMonth = monthlyEquivalent(for: product).map { String(localized: "≈ \($0) / mo") }
        let spoken = [period.title, "\(product.localizedPriceString) \(period.perUnit)", perMonth, savings]
        return HostedOptionCard(
            title: period.title,
            savings: savings,
            price: product.localizedPriceString,
            perUnit: period.perUnit,
            perMonth: perMonth,
            isSelected: selectedPeriod == period,
            isEnabled: !isBusy,
            isStacked: usesLargeText,
            accessibilityLabel: spoken.compactMap { $0 }.joined(separator: ", "),
            identifier: "hostedPaywall.\(period.rawValue)",
            action: { select(period: period) }
        )
    }

    private func select(period: HostedBillingPeriod) {
        guard selectedPeriod != period else { return }
        AppHaptics.selection()
        withAnimation(reduceMotion ? nil : .snappy(duration: 0.2)) { selectedPeriod = period }
    }

    // MARK: Features

    private var featureList: some View {
        VStack(alignment: .leading, spacing: 10) {
            HostedSectionTitle("What's included")
            VStack(alignment: .leading, spacing: 14) {
                HostedFeatureRow(
                    title: String(localized: "Every AI feature"),
                    detail: String(localized: "Photo, voice and text logging, Coach, and workout AI.")
                )
                HostedFeatureRow(
                    title: String(localized: "Daily allowance"),
                    detail: String(localized: "Resets at midnight UTC. Credit packs cover busy days.")
                )
                HostedFeatureRow(
                    title: String(localized: "Only your request is sent"),
                    detail: String(localized: "Your diary and history stay on this device. Cancel anytime in the App Store.")
                )
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(HostedCardBackground())
        }
    }

    // MARK: Credit packs

    private var creditPacksSection: some View {
        let catalog = self.catalog
        return VStack(alignment: .leading, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                HostedSectionTitle("Credit packs")
                Text("One-time top-ups, spent only while a plan is active.")
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            VStack(spacing: 0) {
                // Rows are keyed on product identifier `String`s only.
                ForEach(catalog.creditPackIDs, id: \.self) { productID in
                    if let package = catalog.creditPacks[productID] {
                        HostedCreditRow(
                            title: creditTitle(for: package.storeProduct),
                            price: package.storeProduct.localizedPriceString,
                            isPurchasing: purchasingID == productID,
                            isEnabled: !isBusy,
                            showsDivider: productID != catalog.creditPackIDs.last,
                            action: { Task { await purchase(package) } }
                        )
                    }
                }
            }
            .background(HostedCardBackground())
        }
    }

    // MARK: Purchase bar

    /// False while there is nothing to buy (loading, or no plans). The button is then grey with
    /// dark text: `.plain` dims a disabled label by about half, and white text on a faded accent
    /// can't be read in light mode.
    private var canSubscribe: Bool { selectedPackage != nil }

    /// The button, what it costs, and the small links, on the page's own colour. The page fades
    /// out just above it instead of ending at an edge.
    private var purchaseBar: some View {
        VStack(spacing: 0) {
            Button {
                if let package = selectedPackage {
                    Task { await purchase(package) }
                }
            } label: {
                ZStack {
                    Text(ctaTitle)
                        .opacity(isPurchasingSelectedPackage ? 0 : 1)
                    ProgressView()
                        .tint(.white)
                        .opacity(isPurchasingSelectedPackage ? 1 : 0)
                }
                .font(.system(.body, design: .rounded, weight: .semibold))
                .multilineTextAlignment(.center)
                .foregroundStyle(canSubscribe ? Color.white : Color.primary)
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .frame(maxWidth: .infinity, minHeight: 54)
                .background(
                    canSubscribe ? AppColors.calorie : Color.primary.opacity(0.14),
                    in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                )
                .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(!canSubscribe || isBusy)
            .accessibilityIdentifier("hostedPaywall.subscribe")

            if !usesLargeText {
                HostedRenewalNote(text: ctaDetail, isCentered: true)
                    .padding(.top, ctaDetail.isEmpty ? 0 : 10)
                purchaseLinks
                    .padding(.top, 4)
            }
        }
        .padding(.top, 12)
        .padding(.bottom, usesLargeText ? 12 : 0)
        .frame(maxWidth: 560)
        .padding(.horizontal, 24)
        .frame(maxWidth: .infinity)
        .background(AppColors.appBackground.ignoresSafeArea())
        .overlay(alignment: .top) {
            LinearGradient(
                colors: [AppColors.appBackground.opacity(0), AppColors.appBackground],
                startPoint: .top, endPoint: .bottom
            )
            .frame(height: 20)
            .offset(y: -20)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }

    private var purchaseLinks: HostedPurchaseLinks {
        HostedPurchaseLinks(
            offersOwnKey: offersOwnKeyLink,
            isRestoring: isRestoring,
            isBusy: isBusy,
            isStacked: usesLargeText,
            termsURL: Self.termsURL,
            privacyURL: Self.privacyURL,
            useOwnKey: {
                AIModeSettings.mode = .byok
                dismiss()
                VoiceAssistantNavigator.shared.show(.settings, settingsSection: .aiProviders)
            },
            restore: { Task { await restore() } }
        )
    }

    /// Someone without a plan can always carry on with their own key, free. Not shown to
    /// someone already running on a key of their own that is set up: it would change nothing.
    private var offersOwnKeyLink: Bool {
        showsOwnKeyLink && activePlan == .none
            && (AIModeSettings.isHosted || !AIGate.ownProviderReady)
    }

    // MARK: Small helpers

    private func creditTitle(for product: StoreProduct) -> String {
        if let amount = HostedAIConstants.creditAmount(for: product.productIdentifier) {
            return String(localized: "\(amount) credits")
        }
        return product.localizedTitle
    }

    // MARK: Store state

    /// These four read the store's answer. In a Debug simulator run started for pictures they
    /// read the sample products instead (see `HostedPaywallSample`).
    private var activePlan: HostedPlan {
        #if DEBUG && targetEnvironment(simulator)
        if let sample = HostedPaywallSample.current { return sample.activePlan }
        #endif
        return rc.activePlan
    }

    /// RevenueCat has answered that there is no plan.
    private var needsPlan: Bool {
        #if DEBUG && targetEnvironment(simulator)
        if let sample = HostedPaywallSample.current { return sample.activePlan == .none }
        #endif
        return rc.hasLoadedCustomerInfo && rc.activePlan == .none
    }

    private func availablePackages(for plan: HostedPlan) -> [Package]? {
        #if DEBUG && targetEnvironment(simulator)
        if let sample = HostedPaywallSample.current { return sample.packages(for: plan) }
        #endif
        return rc.offerings?.offering(identifier: plan.rawValue)?.availablePackages
    }

    private var isLoadingPlans: Bool {
        #if DEBUG && targetEnvironment(simulator)
        if let sample = HostedPaywallSample.current { return sample == .loading }
        #endif
        return rc.isLoadingOfferings || !didFinishInitialLoad
    }

    // MARK: Catalog

    /// Splits the `plus` / `pro` offerings into subscriptions keyed by plan and
    /// period, and a deduplicated list of credit packs (both offerings carry the
    /// same consumables). Rendering is entirely driven by what RevenueCat returns.
    private var catalog: HostedPaywallCatalog {
        var result = HostedPaywallCatalog()
        for plan in Self.plans {
            guard let packages = availablePackages(for: plan) else { continue }
            for package in packages {
                let product = package.storeProduct
                let isSubscription = product.productCategory == .subscription
                    || HostedAIConstants.subscriptionProductIDs.contains(product.productIdentifier)
                if isSubscription {
                    // Only the plans on sale to this user.
                    if RevenueCatManager.offeredPlans(activePlan: activePlan).contains(plan), let period = HostedBillingPeriod(package: package) {
                        result.subscriptions[plan, default: [:]][period] = package
                    }
                } else if HostedAIConstants.creditAmount(for: product.productIdentifier) != nil {
                    result.creditPacks[product.productIdentifier] = package
                }
            }
        }
        result.creditPackIDs = result.creditPacks.keys.sorted {
            (HostedAIConstants.creditAmount(for: $0) ?? 0) < (HostedAIConstants.creditAmount(for: $1) ?? 0)
        }
        return result
    }

    /// How Plus can be paid for, from what the store returned.
    private var availablePeriods: [HostedBillingPeriod] {
        let plus = catalog.subscriptions[.plus] ?? [:]
        return HostedBillingPeriod.allCases.filter { plus[$0] != nil }
    }

    private func package(for period: HostedBillingPeriod) -> Package? {
        catalog.subscriptions[.plus]?[period]
    }

    private var selectedPackage: Package? {
        package(for: selectedPeriod)
    }

    private var isPurchasingSelectedPackage: Bool {
        guard let purchasingID, let package = selectedPackage else { return false }
        return purchasingID == package.storeProduct.productIdentifier
    }

    /// Keeps the selection purchasable: when the store doesn't offer the selected period, the
    /// one it does offer is selected, so the card, the price and the button never disagree.
    private func reconcileSelection() {
        let periods = availablePeriods
        if !periods.isEmpty, !periods.contains(selectedPeriod) {
            selectedPeriod = periods.contains(.yearly) ? .yearly : periods[0]
        }
    }

    private var ctaTitle: String {
        String(localized: "Subscribe to \(HostedPlan.plus.displayName)")
    }

    /// Renewal disclosure under the CTA; empty while no package is selected.
    private var ctaDetail: String {
        guard let product = selectedPackage?.storeProduct else { return "" }
        return String(localized: "\(product.localizedPriceString) \(selectedPeriod.perUnit) · Renews automatically, cancel anytime.")
    }

    /// Yearly discount versus paying monthly, only when both prices exist in the same currency
    /// and the saving is meaningful.
    private var yearlySavingsPercent: Int? {
        guard let monthly = package(for: .monthly)?.storeProduct,
              let yearly = package(for: .yearly)?.storeProduct,
              monthly.currencyCode == yearly.currencyCode else { return nil }
        return Self.savingsPercent(monthly: monthly.price, yearly: yearly.price)
    }

    /// Whole percent a yearly price saves over twelve monthly ones; nil under 5%, where a tag
    /// would say more than the saving does.
    nonisolated static func savingsPercent(monthly: Decimal, yearly: Decimal) -> Int? {
        let monthlyAnnualized = NSDecimalNumber(decimal: monthly * 12).doubleValue
        let yearlyPrice = NSDecimalNumber(decimal: yearly).doubleValue
        guard monthlyAnnualized > 0, yearlyPrice < monthlyAnnualized else { return nil }
        let percent = Int(((1 - yearlyPrice / monthlyAnnualized) * 100).rounded())
        return percent >= 5 ? percent : nil
    }

    private var yearlySavingsLabel: String? {
        guard let savings = yearlySavingsPercent else { return nil }
        return String(localized: "Save \(savings)%")
    }

    /// "≈ ₹575 / mo" for multi-month terms, formatted with the product's own
    /// price formatter so the currency always matches the store.
    private func monthlyEquivalent(for product: StoreProduct) -> String? {
        guard let period = product.subscriptionPeriod,
              let formatter = product.priceFormatter else { return nil }
        let months: Int
        switch period.unit {
        case .year: months = period.value * 12
        case .month: months = period.value
        default: return nil
        }
        guard months > 1 else { return nil }
        let perMonth = product.price / Decimal(months)
        return formatter.string(from: NSDecimalNumber(decimal: perMonth))
    }

    private func purchase(_ package: Package) async {
        purchasingID = package.storeProduct.productIdentifier
        defer { purchasingID = nil }
        #if DEBUG && targetEnvironment(simulator)
        if HostedPaywallSample.current != nil {
            try? await Task.sleep(for: .seconds(3))
            return
        }
        #endif
        do {
            try await rc.purchase(package: package)
            AIModeSettings.mode = .hosted
            onSubscribed?()
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func restore() async {
        isRestoring = true
        defer { isRestoring = false }
        #if DEBUG && targetEnvironment(simulator)
        if HostedPaywallSample.current != nil {
            try? await Task.sleep(for: .seconds(3))
            return
        }
        #endif
        do {
            try await rc.restorePurchases()
            if rc.hasHostedEntitlement {
                AIModeSettings.mode = .hosted
                restoreMessage = String(localized: "Purchases restored.")
                onSubscribed?()
                dismiss()
            } else {
                restoreMessage = String(localized: "No active Plus or Pro subscription found for this Apple ID.")
            }
        } catch {
            restoreMessage = error.localizedDescription
        }
    }
}

// MARK: - Paywall building blocks
//
// Every type here is a concrete, non-generic `View` with plain stored
// properties and a body of exactly one shape (no `if` that changes the tree).

/// Card chrome shared by the paywall sections.
struct HostedCardBackground: View {
    var isSelected = false

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(AppColors.appCard)
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(AppColors.calorie.opacity(isSelected ? 0.08 : 0))
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(
                    isSelected ? AppColors.calorie : Color.primary.opacity(0.06),
                    lineWidth: isSelected ? 1.5 : 1
                )
        }
    }
}

/// Title and one quiet line, left aligned like every onboarding page. The note under them (free
/// scans left) collapses when there is none.
struct HostedPaywallHeader: View {
    let title: String
    let subtitle: String
    let note: String?
    @ScaledMetric(relativeTo: .title) private var titleSize: CGFloat = 30

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title)
                .font(.system(size: titleSize, weight: .bold, design: .rounded))
                .accessibilityAddTraits(.isHeader)
            Text(subtitle)
                .font(.system(.callout, design: .rounded))
                .foregroundStyle(.secondary)
                .padding(.top, 8)
            Text(note ?? "")
                .font(.system(.footnote, design: .rounded, weight: .semibold))
                .foregroundStyle(AppColors.calorie)
                .padding(.top, note == nil ? 0 : 8)
                .frame(height: note == nil ? 0 : nil)
                .opacity(note == nil ? 0 : 1)
                .accessibilityHidden(note == nil)
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct HostedSectionTitle: View {
    let title: LocalizedStringKey

    init(_ title: LocalizedStringKey) {
        self.title = title
    }

    var body: some View {
        Text(title)
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .foregroundStyle(.secondary)
            .accessibilityAddTraits(.isHeader)
    }
}

/// What the options below pay for: the plan's name and its daily actions. The badge ("Current
/// plan") is always in the tree and collapses when nil.
struct HostedPlanHeading: View {
    let title: String
    let badge: String?
    let detail: String

    private var hasBadge: Bool { badge != nil }

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: hasBadge ? 8 : 0) {
                Text(title)
                    .font(.system(.title3, design: .rounded, weight: .semibold))
                HostedTag(text: badge)
            }
            Text(detail)
                .font(.system(.subheadline, design: .rounded))
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

/// A few words on a light accent tint. Collapses to nothing when nil.
struct HostedTag: View {
    let text: String?

    private var isShown: Bool { text != nil }

    var body: some View {
        Text(text ?? "")
            .font(.system(.caption, design: .rounded, weight: .semibold))
            .foregroundStyle(AppColors.calorie)
            .lineLimit(1)
            .padding(.horizontal, isShown ? 7 : 0)
            .padding(.vertical, isShown ? 2 : 0)
            .background(AppColors.calorie.opacity(0.12), in: Capsule())
            .frame(width: isShown ? nil : 0, height: isShown ? nil : 0)
            .opacity(isShown ? 1 : 0)
            .accessibilityHidden(!isShown)
    }
}

/// The plan someone already has and can't buy here any more. Not a button.
struct HostedCurrentPlanRow: View {
    let label: String
    let plan: String
    let detail: String

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(plan)
                    .font(.system(.body, design: .rounded, weight: .semibold))
                Text(detail)
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            Text(label)
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
        }
        .padding(16)
        .background(HostedCardBackground())
        .accessibilityElement(children: .combine)
    }
}

/// One way to pay for Plus. The amount that is charged is the largest text on the card; the
/// price per month stays small under it. The tag and the price per month are always in the tree
/// and collapse when there is nothing to show, so the yearly and monthly cards are the exact
/// same type.
struct HostedOptionCard: View {
    let title: String
    let savings: String?
    let price: String
    let perUnit: String
    let perMonth: String?
    let isSelected: Bool
    let isEnabled: Bool
    /// Large text: the price goes under the name.
    let isStacked: Bool
    let accessibilityLabel: String
    let identifier: String
    let action: () -> Void

    private var layout: AnyLayout {
        isStacked
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
            : AnyLayout(HStackLayout(spacing: 12))
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 22))
                    .foregroundStyle(isSelected ? AppColors.calorie : Color.primary.opacity(0.2))
                    .frame(width: 24)

                layout {
                    FlashAdaptiveStack(spacing: savings == nil ? 0 : 8) {
                        Text(title)
                            .font(.system(.body, design: .rounded, weight: .semibold))
                            .foregroundStyle(Color.primary)
                        HostedTag(text: savings)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    VStack(alignment: isStacked ? .leading : .trailing, spacing: 0) {
                        Text(price)
                            .font(.system(.title3, design: .rounded, weight: .semibold))
                            .foregroundStyle(Color.primary)
                        Text(perUnit)
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(Color.secondary)
                        Text(perMonth ?? "")
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(Color.secondary)
                            .frame(height: perMonth == nil ? 0 : nil)
                            .opacity(perMonth == nil ? 0 : 1)
                    }
                    .monospacedDigit()
                    .layoutPriority(1)
                }
            }
            .padding(16)
            .background(HostedCardBackground(isSelected: isSelected))
            .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(!isEnabled)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(accessibilityLabel)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityIdentifier(identifier)
    }
}

/// What the subscription costs and when it renews. Collapses while nothing can be bought.
struct HostedRenewalNote: View {
    let text: String
    let isCentered: Bool

    var body: some View {
        Text(text)
            .font(.system(.caption, design: .rounded))
            .foregroundStyle(.secondary)
            .multilineTextAlignment(isCentered ? .center : .leading)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: isCentered ? .center : .leading)
            .frame(height: text.isEmpty ? 0 : nil)
            .opacity(text.isEmpty ? 0 : 1)
            .accessibilityHidden(text.isEmpty)
    }
}

/// Own key, Restore Purchases, Terms and Privacy. The own-key link is always in the tree (see
/// the crash notes above) and collapses for a subscriber.
struct HostedPurchaseLinks: View {
    let offersOwnKey: Bool
    let isRestoring: Bool
    let isBusy: Bool
    /// Large text: one link per line.
    let isStacked: Bool
    let termsURL: URL
    let privacyURL: URL
    let useOwnKey: () -> Void
    let restore: () -> Void

    private var layout: AnyLayout {
        isStacked
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 0))
            : AnyLayout(HStackLayout(spacing: 20))
    }

    var body: some View {
        VStack(alignment: isStacked ? .leading : .center, spacing: 0) {
            Button(action: useOwnKey) {
                Text("Use my own AI key instead (free)")
                    .font(.system(.footnote, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
                    .multilineTextAlignment(isStacked ? .leading : .center)
                    .frame(minHeight: offersOwnKey ? 36 : 0)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(isBusy || !offersOwnKey)
            .frame(height: offersOwnKey ? nil : 0)
            .opacity(offersOwnKey ? 1 : 0)
            .accessibilityHidden(!offersOwnKey)
            .accessibilityIdentifier("hostedPaywall.useOwnKey")

            layout {
                Button(action: restore) {
                    HStack(spacing: isRestoring ? 6 : 0) {
                        ProgressView()
                            .controlSize(.mini)
                            .frame(width: isRestoring ? nil : 0)
                            .opacity(isRestoring ? 1 : 0)
                        Text("Restore Purchases")
                    }
                    .frame(minHeight: 36)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(isBusy)
                Link(destination: termsURL) {
                    Text("Terms")
                        .frame(minHeight: 36)
                        .contentShape(Rectangle())
                }
                Link(destination: privacyURL) {
                    Text("Privacy")
                        .frame(minHeight: 36)
                        .contentShape(Rectangle())
                }
            }
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .font(.system(.caption, design: .rounded, weight: .medium))
            .foregroundStyle(.secondary)
            .tint(.secondary)
        }
    }
}

struct HostedFeatureRow: View {
    let title: String
    let detail: String

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 14) {
            Image(systemName: "checkmark")
                .font(.system(.footnote, weight: .bold))
                .foregroundStyle(AppColors.calorie)
                .frame(width: 24)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                Text(detail)
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .combine)
    }
}

/// One credit pack row. Price and spinner are both always present and swapped
/// with opacity; the divider collapses to zero height on the last row.
struct HostedCreditRow: View {
    let title: String
    let price: String
    let isPurchasing: Bool
    let isEnabled: Bool
    let showsDivider: Bool
    let action: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            Button(action: action) {
                HStack(spacing: 14) {
                    Image(systemName: "bolt.fill")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(AppColors.calorie)
                        .frame(width: 24, height: 22)
                        .accessibilityHidden(true)
                    Text(title)
                        .font(.system(.body, design: .rounded))
                        .foregroundStyle(.primary)
                    Spacer()
                    ZStack(alignment: .trailing) {
                        Text(price)
                            .font(.system(.body, design: .rounded, weight: .semibold))
                            .monospacedDigit()
                            .foregroundStyle(.primary)
                            .opacity(isPurchasing ? 0 : 1)
                        ProgressView()
                            .opacity(isPurchasing ? 1 : 0)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(!isEnabled)

            Divider()
                .padding(.leading, 54)
                .frame(height: showsDivider ? nil : 0)
                .opacity(showsDivider ? 1 : 0)
        }
    }
}

/// Placeholder shown in place of the plan cards while offerings load or when
/// RevenueCat returned nothing. Both states are always in the tree.
struct HostedPlansStatusCard: View {
    let isLoading: Bool
    let retry: () -> Void

    var body: some View {
        ZStack {
            VStack(spacing: 10) {
                ProgressView()
                Text("Loading plans…")
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .opacity(isLoading ? 1 : 0)
            .accessibilityHidden(!isLoading)

            VStack(spacing: 10) {
                Image(systemName: "wifi.slash")
                    .font(.title2)
                    .foregroundStyle(.secondary)
                Text("Plans are unavailable right now.")
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                Text("Check your connection and try again.")
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
                Button("Try Again", action: retry)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .buttonStyle(.bordered)
                    .tint(AppColors.calorie)
            }
            .opacity(isLoading ? 0 : 1)
            .disabled(isLoading)
            .accessibilityHidden(isLoading)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 24)
        .padding(.horizontal, 16)
        .background(HostedCardBackground())
    }
}

// MARK: - Credits sheet

/// The credit packs on their own, in the paywall's rows and colours.
struct HostedCreditsSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var rc = RevenueCatManager.shared
    @State private var products: [String: StoreProduct] = [:]
    @State private var purchasingID: String?
    @State private var didPurchase = false
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("One-time top-ups, spent only while a plan is active.")
                        .font(.system(.subheadline, design: .rounded))
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    VStack(spacing: 0) {
                        ForEach(HostedAIConstants.creditProductIDs, id: \.self) { productID in
                            HostedCreditRow(
                                title: creditLabel(productID),
                                price: products[productID]?.localizedPriceString ?? "",
                                isPurchasing: purchasingID == productID,
                                isEnabled: products[productID] != nil && purchasingID == nil,
                                showsDivider: productID != HostedAIConstants.creditProductIDs.last,
                                action: {
                                    if let product = products[productID] {
                                        Task { await purchase(product) }
                                    }
                                }
                            )
                        }
                    }
                    .background(HostedCardBackground())
                }
                .padding(.vertical, 16)
                .frame(maxWidth: 560)
                .padding(.horizontal, 24)
                .frame(maxWidth: .infinity)
            }
            .background(AppColors.appBackground.ignoresSafeArea())
            .navigationTitle("Buy Credits")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .task {
                #if DEBUG && targetEnvironment(simulator)
                if HostedPaywallSample.current != nil {
                    products = Dictionary(uniqueKeysWithValues: HostedPaywallSample.creditPacks.map {
                        ($0.storeProduct.productIdentifier, $0.storeProduct)
                    })
                    return
                }
                #endif
                guard Purchases.isConfigured else { return }
                let fetched = await Purchases.shared.products(HostedAIConstants.creditProductIDs)
                products = Dictionary(uniqueKeysWithValues: fetched.map { ($0.productIdentifier, $0) })
            }
            .alert("Credits added", isPresented: $didPurchase) {
                Button("OK") { dismiss() }
            }
            .alert("Purchase", isPresented: Binding(
                get: { errorMessage != nil },
                set: { if !$0 { errorMessage = nil } }
            )) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(errorMessage ?? "")
            }
        }
    }

    private func creditLabel(_ productID: String) -> String {
        if let amount = HostedAIConstants.creditAmount(for: productID) {
            return String(localized: "\(amount) credits")
        }
        return productID
    }

    private func purchase(_ product: StoreProduct) async {
        purchasingID = product.productIdentifier
        defer { purchasingID = nil }
        #if DEBUG && targetEnvironment(simulator)
        if HostedPaywallSample.current != nil {
            try? await Task.sleep(for: .seconds(3))
            return
        }
        #endif
        do {
            try await rc.purchase(product: product)
            didPurchase = true
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

// MARK: - Soft paywall

/// Soft paywall when hosted quota is exhausted.
struct HostedQuotaSoftPaywall: View {
    @Environment(\.dismiss) private var dismiss
    let onBuyCreditsOrUpgrade: () -> Void
    let onSwitchBYOK: () -> Void

    var body: some View {
        NavigationStack {
            VStack(spacing: 24) {
                Spacer(minLength: 0)

                ZStack {
                    Circle()
                        .fill(AppColors.calorie.opacity(0.12))
                        .frame(width: 88, height: 88)
                    Image(systemName: "hourglass")
                        .font(.system(size: 36, weight: .semibold))
                        .foregroundStyle(AppColors.calorie)
                }
                .accessibilityHidden(true)

                VStack(spacing: 8) {
                    Text("Out of Hosted Actions")
                        .font(.system(.title2, design: .rounded, weight: .bold))
                        .multilineTextAlignment(.center)
                    Text("Buy credits, upgrade your plan, or switch to BYOK with your own API key.")
                        .font(.system(.callout, design: .rounded))
                        .multilineTextAlignment(.center)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }

                Spacer(minLength: 0)

                VStack(spacing: 12) {
                    Button {
                        dismiss()
                        onBuyCreditsOrUpgrade()
                    } label: {
                        Text("Buy Credits or Upgrade")
                            .font(.system(.body, design: .rounded, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(maxWidth: .infinity)
                            .frame(height: 54)
                            .background(
                                LinearGradient(colors: AppColors.calorieGradient, startPoint: .leading, endPoint: .trailing),
                                in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                            )
                            .shadow(color: AppColors.calorie.opacity(0.3), radius: 8, y: 4)
                            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    Button {
                        AIModeSettings.mode = .byok
                        onSwitchBYOK()
                        dismiss()
                    } label: {
                        Text("Switch to BYOK")
                            .font(.system(.body, design: .rounded, weight: .semibold))
                            .foregroundStyle(AppColors.calorie)
                            .frame(maxWidth: .infinity)
                            .frame(height: 48)
                            .background(AppColors.calorie.opacity(0.12), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 24)
            .background(AppColors.appBackground.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }
}
