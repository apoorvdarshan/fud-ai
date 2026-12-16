import SwiftUI
import UIKit

/// Strings and number formatting for Fud AI Wrapped. Text lives in Wrapped.xcstrings.
enum WrappedText {
    static let table = "Wrapped"

    static func mealName(_ meal: MealType) -> String { meal.displayName }

    static func badge(_ badge: WrappedRhythmBadge) -> String {
        switch badge {
        case .earlyBird: String(localized: "Early bird", table: table)
        case .onTime: String(localized: "On time", table: table)
        case .lateStarter: String(localized: "Late starter", table: table)
        }
    }

    static func badgeSymbol(_ badge: WrappedRhythmBadge) -> String {
        switch badge {
        case .earlyBird: "sunrise.fill"
        case .onTime: "checkmark.seal.fill"
        case .lateStarter: "moon.stars.fill"
        }
    }

    static func personalityName(_ personality: WrappedPersonality) -> String {
        switch personality {
        case .streakMaster: String(localized: "The Streak Master", table: table)
        case .proteinPro: String(localized: "The Protein Pro", table: table)
        case .hydrationHero: String(localized: "The Hydration Hero", table: table)
        case .earlyBird: String(localized: "The Early Bird", table: table)
        case .explorer: String(localized: "The Explorer", table: table)
        case .curiousFoodie: String(localized: "The Curious Foodie", table: table)
        }
    }

    static func personalityLine(_ personality: WrappedPersonality) -> String {
        switch personality {
        case .streakMaster: String(localized: "Showing up is your superpower. Day after day, you kept the streak alive.", table: table)
        case .proteinPro: String(localized: "You hit your protein like it was your job. Your muscles say thanks.", table: table)
        case .hydrationHero: String(localized: "Glass after glass, you kept the water flowing. Stay fresh!", table: table)
        case .earlyBird: String(localized: "Your day starts before most people's coffee. Breakfast champion.", table: table)
        case .explorer: String(localized: "A hundred foods and counting. Your plate is a passport.", table: table)
        case .curiousFoodie: String(localized: "You logged, you learned, you kept it tasty. Here's to more good food.", table: table)
        }
    }

    static func personalityEmoji(_ personality: WrappedPersonality) -> String {
        switch personality {
        case .streakMaster: "🔥"
        case .proteinPro: "💪"
        case .hydrationHero: "💧"
        case .earlyBird: "🌅"
        case .explorer: "🧭"
        case .curiousFoodie: "🍽️"
        }
    }
}

/// The units the person chose in Settings, read once when Wrapped opens.
struct WrappedUnits {
    var energy: EnergyUnit = .kcal
    var water: WaterUnit = .milliliters
    var weight: WeightUnit = .kg

    static func current(_ defaults: UserDefaults = .standard) -> WrappedUnits {
        WrappedUnits(
            energy: EnergyUnit.current(in: defaults),
            water: WaterUnit(rawValue: defaults.string(forKey: WaterSettings.unitKey) ?? "") ?? .defaultUnit,
            weight: WeightUnit(rawValue: defaults.string(forKey: WeightUnit.storageKey) ?? "") ?? .lbs
        )
    }

    func energyValue(kcal: Int) -> Double {
        energy == .kj ? Double(kcal) * EnergyUnit.kilojoulesPerKilocalorie : Double(kcal)
    }

    var energySymbol: String { energy.symbol }

    /// Litres with one decimal, or whole fluid ounces.
    func waterValue(milliliters: Int) -> Double {
        water == .milliliters ? Double(milliliters) / 1_000 : Double(milliliters) / WaterUnit.millilitersPerFluidOunce
    }

    func formattedWater(_ value: Double) -> String {
        water == .milliliters
            ? value.formatted(.number.precision(.fractionLength(1)))
            : Int(value.rounded()).formatted()
    }

    var waterSymbol: String { water == .milliliters ? "L" : water.symbol }

    func weightValue(kg: Double) -> Double { weight == .kg ? kg : kg * 2.20462 }

    func formattedWeight(kg: Double) -> String {
        weightValue(kg: kg).formatted(.number.precision(.fractionLength(1))) + " " + weightSymbol
    }

    var weightSymbol: String { weight == .kg ? "kg" : "lbs" }
}

enum WrappedFormat {
    static func whole(_ value: Double) -> String { Int(value.rounded()).formatted() }

    static func monthName(_ month: Int, calendar: Calendar = WrappedSeason.calendar) -> String {
        let formatter = DateFormatter()
        formatter.locale = .autoupdatingCurrent
        formatter.calendar = calendar
        formatter.setLocalizedDateFormatFromTemplate("LLLL")
        let date = calendar.date(from: DateComponents(year: WrappedSeason.year, month: month, day: 15)) ?? .now
        return formatter.string(from: date).localizedCapitalized
    }

    static func shortMonth(_ month: Int, calendar: Calendar = WrappedSeason.calendar) -> String {
        let symbols = calendar.veryShortStandaloneMonthSymbols
        return symbols.indices.contains(month - 1) ? symbols[month - 1] : ""
    }

    static func weekdayName(_ weekday: Int, calendar: Calendar = .current) -> String {
        let symbols = calendar.standaloneWeekdaySymbols
        return symbols.indices.contains(weekday - 1) ? symbols[weekday - 1].localizedCapitalized : ""
    }

    static func hour(_ hour: Int, calendar: Calendar = WrappedSeason.calendar) -> String {
        let date = calendar.date(from: DateComponents(year: WrappedSeason.year, month: 1, day: 1, hour: hour)) ?? .now
        return date.formatted(.dateTime.hour())
    }

    static func day(_ date: Date) -> String {
        date.formatted(.dateTime.month(.abbreviated).day())
    }

    static func percent(_ share: Double) -> String {
        share.formatted(.percent.precision(.fractionLength(0)))
    }
}

/// The colour pair each card is drawn in, from the app's theme palette.
struct WrappedPalette {
    var start: Color
    var end: Color

    static func forCard(_ card: WrappedCard) -> WrappedPalette {
        switch card {
        case .intro: WrappedPalette(start: Color(hex: 0xFF375F), end: Color(hex: 0xAF52DE))
        case .logs: WrappedPalette(start: Color(hex: 0x0A84FF), end: Color(hex: 0x5856D6))
        case .ate: WrappedPalette(start: Color(hex: 0xFF9500), end: Color(hex: 0xFF3B30))
        case .topFoods: WrappedPalette(start: Color(hex: 0xFF7F50), end: Color(hex: 0xFF375F))
        case .rhythm: WrappedPalette(start: Color(hex: 0xFF9500), end: Color(hex: 0x5856D6))
        case .beyond: WrappedPalette(start: Color(hex: 0x32ADE6), end: Color(hex: 0x34C759))
        case .personality: WrappedPalette(start: Color(hex: 0xFF8FAB), end: Color(hex: 0xAF52DE))
        case .summary: WrappedPalette(start: Color(hex: 0xFF375F), end: Color(hex: 0x5856D6))
        }
    }

    static func forFollowUp(_ followUp: WrappedSeason.FollowUp) -> WrappedPalette {
        switch followUp {
        case .follow: WrappedPalette(start: Color(hex: 0x0A84FF), end: Color(hex: 0xAF52DE))
        case .support: WrappedPalette(start: Color(hex: 0xFF9500), end: Color(hex: 0xFF375F))
        case .plans: WrappedPalette(start: Color(hex: 0xAF52DE), end: Color(hex: 0xFF375F))
        case .rate: WrappedPalette(start: Color(hex: 0xFFCC00), end: Color(hex: 0xFF375F))
        }
    }
}

// MARK: - Background

/// Dark base with two soft colour clouds drifting around and a few outlined shapes.
/// Still when `animated` is false (Reduce Motion, and the saved image).
struct WrappedBackground: View {
    var palette: WrappedPalette
    var seed: Int
    var animated: Bool

    var body: some View {
        if animated {
            TimelineView(.animation) { context in
                canvas(time: context.date.timeIntervalSinceReferenceDate)
            }
        } else {
            canvas(time: 0)
        }
    }

    private func canvas(time: TimeInterval) -> some View {
        Canvas { context, size in
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(Color(hex: 0x0B0A12)))
            let t = time * 0.35 + Double(seed) * 1.7
            let w = size.width, h = size.height
            let blobs: [(Color, CGPoint, CGFloat)] = [
                (palette.start, CGPoint(x: w * (0.25 + 0.18 * sin(t)), y: h * (0.22 + 0.10 * cos(t * 0.8))), max(w, h) * 0.62),
                (palette.end, CGPoint(x: w * (0.80 + 0.15 * cos(t * 0.9)), y: h * (0.70 + 0.12 * sin(t * 0.7))), max(w, h) * 0.66),
                (palette.start.opacity(0.7), CGPoint(x: w * (0.65 + 0.2 * sin(t * 0.6 + 2)), y: h * (0.40 + 0.15 * cos(t * 0.5 + 1))), max(w, h) * 0.38),
            ]
            for (color, center, radius) in blobs {
                let rect = CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)
                context.fill(
                    Path(ellipseIn: rect),
                    with: .radialGradient(
                        Gradient(colors: [color.opacity(0.85), color.opacity(0.35), color.opacity(0)]),
                        center: center, startRadius: 0, endRadius: radius
                    )
                )
            }
            // Outlined shapes floating slowly.
            for index in 0..<5 {
                let phase = Double(index * 37 + seed * 11)
                let x = w * (0.1 + 0.8 * (0.5 + 0.5 * sin(phase * 1.3 + t * 0.25)))
                let y = h * (0.1 + 0.8 * (0.5 + 0.5 * cos(phase * 0.7 + t * 0.2)))
                let side = CGFloat(26 + (index * 13) % 40)
                var shape = context
                shape.translateBy(x: x, y: y)
                shape.rotate(by: .radians(t * 0.4 + phase))
                let rect = CGRect(x: -side / 2, y: -side / 2, width: side, height: side)
                let path: Path = switch index % 3 {
                case 0: Path(roundedRect: rect, cornerRadius: side * 0.28)
                case 1: Path(ellipseIn: rect)
                default: Path { p in
                    p.move(to: CGPoint(x: 0, y: -side / 2))
                    p.addLine(to: CGPoint(x: side / 2, y: side / 2))
                    p.addLine(to: CGPoint(x: -side / 2, y: side / 2))
                    p.closeSubpath()
                }
                }
                shape.stroke(path, with: .color(.white.opacity(0.13)), lineWidth: 2.5)
            }
            // Darker floor so the controls stay readable.
            context.fill(
                Path(CGRect(origin: .zero, size: size)),
                with: .linearGradient(
                    Gradient(colors: [.black.opacity(0.25), .clear, .clear, .black.opacity(0.55)]),
                    startPoint: .zero, endPoint: CGPoint(x: 0, y: h)
                )
            )
        }
        .ignoresSafeArea()
    }
}

// MARK: - Building blocks

/// A number that counts up from zero. Animatable, so a plain `withAnimation` drives it.
struct WrappedCountUp: View, Animatable {
    var value: Double
    var format: (Double) -> String

    var animatableData: Double {
        get { value }
        set { value = newValue }
    }

    var body: some View {
        Text(verbatim: format(value))
    }
}

/// Fades and slides a line in after `index` steps, once `shown` turns true.
struct WrappedReveal: ViewModifier {
    var shown: Bool
    var index: Int

    func body(content: Content) -> some View {
        content
            .opacity(shown ? 1 : 0)
            .offset(y: shown ? 0 : 26)
            .blur(radius: shown ? 0 : 6)
            .animation(.spring(response: 0.6, dampingFraction: 0.82).delay(0.12 + Double(index) * 0.13), value: shown)
    }
}

extension View {
    func wrappedReveal(_ shown: Bool, _ index: Int) -> some View {
        modifier(WrappedReveal(shown: shown, index: index))
    }
}

struct WrappedEyebrow: View {
    var text: String
    var symbol: String

    var body: some View {
        Label {
            Text(verbatim: text.uppercased(with: .autoupdatingCurrent))
        } icon: {
            Image(systemName: symbol)
        }
        .font(.system(size: 15, weight: .heavy, design: .rounded))
        .tracking(1.2)
        .foregroundStyle(.white.opacity(0.85))
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(.white.opacity(0.14), in: Capsule())
        .lineLimit(1)
        .minimumScaleFactor(0.7)
    }
}

struct WrappedChip: View {
    var text: String
    var symbol: String?

    var body: some View {
        HStack(spacing: 8) {
            if let symbol { Image(systemName: symbol) }
            Text(verbatim: text)
                .lineLimit(2)
                .minimumScaleFactor(0.8)
        }
        .font(.system(size: 17, weight: .bold, design: .rounded))
        .foregroundStyle(.white)
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(.white.opacity(0.16), in: Capsule())
        .overlay(Capsule().strokeBorder(.white.opacity(0.22), lineWidth: 1))
    }
}

/// The picked voice mascot (Brulee for the classic orb), bobbing gently.
struct WrappedMascot: View {
    var size: CGFloat
    var animated: Bool
    @State private var landed = false

    static var assetName: String {
        let selected = VoiceMascotPreferences.load().selected
        return (selected == .orb ? VoiceMascot.brulee : selected).asset
    }

    var body: some View {
        let image = Image(Self.assetName)
            .resizable()
            .scaledToFit()
            .frame(width: size, height: size)
            .shadow(color: .black.opacity(0.35), radius: 18, y: 10)
            .accessibilityHidden(true)
        if animated {
            TimelineView(.animation) { context in
                let t = context.date.timeIntervalSinceReferenceDate
                image
                    .offset(y: landed ? CGFloat(sin(t * 2.4)) * 7 : -40)
                    .rotationEffect(.degrees(landed ? sin(t * 1.7) * 4 : -12))
            }
            .scaleEffect(landed ? 1 : 0.2)
            .opacity(landed ? 1 : 0)
            .onAppear {
                withAnimation(.spring(response: 0.55, dampingFraction: 0.5).delay(0.1)) { landed = true }
            }
        } else {
            image
        }
    }
}

/// Paper confetti: falling while animated, scattered and still otherwise.
struct WrappedConfetti: View {
    var animated: Bool
    private static let colors: [Color] = [
        Color(hex: 0xFF375F), Color(hex: 0xFFCC00), Color(hex: 0x34C759),
        Color(hex: 0x0A84FF), Color(hex: 0xAF52DE), Color(hex: 0xFF9500), .white,
    ]

    var body: some View {
        if animated {
            TimelineView(.animation) { context in
                canvas(time: context.date.timeIntervalSinceReferenceDate)
            }
            .allowsHitTesting(false)
        } else {
            canvas(time: nil).allowsHitTesting(false)
        }
    }

    private func canvas(time: TimeInterval?) -> some View {
        Canvas { context, size in
            for index in 0..<56 {
                let r1 = Self.random(index, 1), r2 = Self.random(index, 2), r3 = Self.random(index, 3)
                let x: CGFloat, y: CGFloat, angle: Double
                if let time {
                    let speed = 0.10 + r2 * 0.12
                    let progress = (time * speed + r3).truncatingRemainder(dividingBy: 1)
                    y = CGFloat(progress) * (size.height + 40) - 20
                    x = size.width * CGFloat(r1) + CGFloat(sin(time * 2 + Double(index))) * 14
                    angle = time * (1 + r2 * 3) + Double(index)
                } else {
                    x = size.width * CGFloat(r1)
                    y = size.height * CGFloat(r3)
                    angle = r2 * 6
                }
                var piece = context
                piece.translateBy(x: x, y: y)
                piece.rotate(by: .radians(angle))
                let rect = CGRect(x: -5, y: -3, width: 10 + CGFloat(r2 * 4), height: 6)
                piece.fill(Path(roundedRect: rect, cornerRadius: 1.5), with: .color(Self.colors[index % Self.colors.count]))
            }
        }
    }

    private static func random(_ index: Int, _ salt: Int) -> Double {
        let value = sin(Double(index * 127 + salt * 311) * 12.9898) * 43_758.5453
        return value - value.rounded(.down)
    }
}

// MARK: - Cards

/// One card's content, without the progress bars and buttons. `isStatic` shows the
/// final values at once: Reduce Motion, and the image saved to Photos. `compact` drops
/// the decorative charts on short screens.
struct WrappedCardContent: View {
    var card: WrappedCard
    var report: WrappedReport
    var units: WrappedUnits
    var isStatic: Bool
    var compact = false
    @State private var shown = false
    @State private var progress = 0.0

    private var visible: Bool { isStatic || shown }
    private var count: Double { isStatic ? 1 : progress }

    var body: some View {
        content
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: card == .intro || card == .personality ? .center : .leading)
            .onAppear {
                guard !isStatic else { return }
                shown = true
                withAnimation(.easeOut(duration: 1.4).delay(0.25)) { progress = 1 }
            }
    }

    @ViewBuilder
    private var content: some View {
        switch card {
        case .intro: intro
        case .logs: logs
        case .ate: ate
        case .topFoods: topFoods
        case .rhythm: rhythm
        case .beyond: beyond
        case .personality: personality
        case .summary:
            WrappedPoster(report: report, units: units, isStatic: isStatic)
        }
    }

    private func giant(_ target: Double, size: CGFloat = 112, format: @escaping (Double) -> String = WrappedFormat.whole) -> some View {
        WrappedCountUp(value: target * count, format: format)
            .font(.system(size: size, weight: .black, design: .rounded))
            .monospacedDigit()
            .lineLimit(1)
            .minimumScaleFactor(0.4)
            .shadow(color: .black.opacity(0.18), radius: 12, y: 6)
    }

    private func headline(_ text: String, size: CGFloat = 30) -> some View {
        Text(verbatim: text)
            .font(.system(size: size, weight: .heavy, design: .rounded))
            .fixedSize(horizontal: false, vertical: true)
            .minimumScaleFactor(0.7)
    }

    private func line(_ text: String, size: CGFloat = 20) -> some View {
        Text(verbatim: text)
            .font(.system(size: size, weight: .semibold, design: .rounded))
            .foregroundStyle(.white.opacity(0.85))
            .fixedSize(horizontal: false, vertical: true)
    }

    private func label(_ text: String) -> some View {
        Text(verbatim: text.uppercased(with: .autoupdatingCurrent))
            .font(.system(size: 14, weight: .heavy, design: .rounded))
            .tracking(1)
            .foregroundStyle(.white.opacity(0.7))
            .lineLimit(1)
            .minimumScaleFactor(0.7)
    }

    // MARK: Intro

    private var intro: some View {
        VStack(spacing: compact ? 14 : 22) {
            WrappedEyebrow(text: String(localized: "Fud AI Wrapped", table: WrappedText.table), symbol: "sparkles")
                .wrappedReveal(visible, 0)
            WrappedMascot(size: compact ? 120 : 170, animated: !isStatic)
            Text(verbatim: "2026")
                .font(.system(size: compact ? 72 : 96, weight: .black, design: .rounded))
                .foregroundStyle(LinearGradient(colors: [.white, .white.opacity(0.65)], startPoint: .top, endPoint: .bottom))
                .lineLimit(1)
                .minimumScaleFactor(0.5)
                .wrappedReveal(visible, 1)
            headline(String(localized: "Your 2026 on Fud AI", table: WrappedText.table), size: 34)
                .multilineTextAlignment(.center)
                .wrappedReveal(visible, 2)
            line(String(localized: "Let's look back at your year", table: WrappedText.table))
                .multilineTextAlignment(.center)
                .wrappedReveal(visible, 3)
        }
        .frame(maxWidth: .infinity)
    }

    // MARK: Your year in logs

    private var logs: some View {
        VStack(alignment: .leading, spacing: compact ? 10 : 14) {
            WrappedEyebrow(text: String(localized: "Your year in logs", table: WrappedText.table), symbol: "calendar")
                .wrappedReveal(visible, 0)
            VStack(alignment: .leading, spacing: 0) {
                label(String(localized: "Days logged", table: WrappedText.table))
                giant(Double(report.loggedDays), size: compact ? 96 : 120)
            }
            .wrappedReveal(visible, 1)
            headline(String(localized: "and \(report.meals) meals", table: WrappedText.table))
                .wrappedReveal(visible, 2)
            if !compact {
                WrappedYearGrid(days: report.loggedDayIndexes, daysInYear: report.daysElapsed, progress: count)
                    .frame(height: 84)
                    .wrappedReveal(visible, 3)
            }
            line(String(localized: "That's \(WrappedFormat.percent(report.shareOfDays)) of the days so far this year.", table: WrappedText.table))
                .wrappedReveal(visible, 4)
            if let streak = report.streak {
                VStack(alignment: .leading, spacing: 8) {
                    WrappedChip(text: "🔥 " + String(localized: "\(streak.days) days in a row", table: WrappedText.table), symbol: nil)
                    Text(verbatim: WrappedFormat.day(streak.start) + " – " + WrappedFormat.day(streak.end))
                        .font(.system(size: 15, weight: .bold, design: .rounded))
                        .foregroundStyle(.white.opacity(0.75))
                        .padding(.leading, 6)
                }
                .wrappedReveal(visible, 5)
            }
        }
    }

    // MARK: What you ate

    private var ate: some View {
        VStack(alignment: .leading, spacing: compact ? 10 : 14) {
            WrappedEyebrow(text: String(localized: "What you ate", table: WrappedText.table), symbol: "fork.knife")
                .wrappedReveal(visible, 0)
            if report.showsEnergy {
            VStack(alignment: .leading, spacing: 0) {
                label(String(localized: "Energy logged", table: WrappedText.table))
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    giant(units.energyValue(kcal: report.totalKcal), size: compact ? 72 : 88)
                    Text(verbatim: units.energySymbol)
                        .font(.system(size: 30, weight: .heavy, design: .rounded))
                        .foregroundStyle(.white.opacity(0.8))
                        .fixedSize()
                }
            }
            .wrappedReveal(visible, 1)
            WrappedPizzaRow(count: report.pizzas, shown: visible, isStatic: isStatic)
                .wrappedReveal(visible, 2)
            headline(String(localized: "About \(report.pizzas) pizzas' worth", table: WrappedText.table), size: 26)
                .wrappedReveal(visible, 3)
            }
            if report.showsProtein {
            VStack(alignment: .leading, spacing: 4) {
                label(String(localized: "Protein", table: WrappedText.table))
                HStack(alignment: .firstTextBaseline, spacing: 4) {
                    giant(Double(report.totalProteinGrams), size: 52)
                    Text(verbatim: "g")
                        .font(.system(size: 26, weight: .heavy, design: .rounded))
                        .foregroundStyle(.white.opacity(0.8))
                }
                line(String(localized: "Your average day: \(report.averageProteinGrams) g", table: WrappedText.table), size: 18)
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(.white.opacity(0.18), lineWidth: 1))
            .wrappedReveal(visible, 4)
            }
        }
    }

    // MARK: Top foods

    private var topFoods: some View {
        VStack(alignment: .leading, spacing: 14) {
            WrappedEyebrow(text: String(localized: "Your top foods", table: WrappedText.table), symbol: "trophy.fill")
                .wrappedReveal(visible, 0)
            line(String(localized: "The foods you kept coming back to.", table: WrappedText.table))
                .wrappedReveal(visible, 1)
            VStack(spacing: 10) {
                ForEach(Array(report.topFoods.enumerated()), id: \.offset) { index, food in
                    HStack(spacing: 14) {
                        Text(verbatim: (index + 1).formatted())
                            .font(.system(size: index == 0 ? 40 : 28, weight: .black, design: .rounded))
                            .frame(width: 44)
                            .foregroundStyle(index == 0 ? Color(hex: 0xFFE066) : .white.opacity(0.75))
                        Text(verbatim: food.name)
                            .font(.system(size: index == 0 ? 26 : 21, weight: .heavy, design: .rounded))
                            .lineLimit(2)
                            .minimumScaleFactor(0.7)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Text(verbatim: "×" + food.count.formatted())
                            .font(.system(size: index == 0 ? 24 : 19, weight: .bold, design: .rounded))
                            .monospacedDigit()
                            .foregroundStyle(.white.opacity(0.85))
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, index == 0 ? 16 : 11)
                    .background(.white.opacity(index == 0 ? 0.22 : 0.12), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                    .wrappedReveal(visible, index + 2)
                }
            }
        }
    }

    // MARK: Your rhythm

    private var rhythm: some View {
        VStack(alignment: .leading, spacing: compact ? 10 : 14) {
            WrappedEyebrow(text: String(localized: "Your rhythm", table: WrappedText.table), symbol: "clock.fill")
                .wrappedReveal(visible, 0)
            VStack(alignment: .leading, spacing: 6) {
                label(String(localized: "Your go-to meal", table: WrappedText.table))
                HStack(spacing: 14) {
                    Image(systemName: report.favouriteMeal.icon)
                        .font(.system(size: 34, weight: .bold))
                        .frame(width: 64, height: 64)
                        .background(.white.opacity(0.18), in: Circle())
                    Text(verbatim: WrappedText.mealName(report.favouriteMeal))
                        .font(.system(size: 48, weight: .black, design: .rounded))
                        .lineLimit(1)
                        .minimumScaleFactor(0.5)
                }
            }
            .wrappedReveal(visible, 1)
            HStack(alignment: .center, spacing: 16) {
                if !compact {
                    WrappedClockDial(hour: report.firstLogHour, progress: count)
                        .frame(width: 104, height: 104)
                }
                VStack(alignment: .leading, spacing: 10) {
                    headline(String(localized: "Your day usually starts at \(WrappedFormat.hour(report.firstLogHour))", table: WrappedText.table), size: 23)
                    WrappedChip(text: WrappedText.badge(report.rhythmBadge), symbol: WrappedText.badgeSymbol(report.rhythmBadge))
                }
            }
            .wrappedReveal(visible, 2)
            VStack(alignment: .leading, spacing: 6) {
                label(String(localized: "Busiest month", table: WrappedText.table))
                Text(verbatim: WrappedFormat.monthName(report.busiestMonth))
                    .font(.system(size: 44, weight: .black, design: .rounded))
                    .lineLimit(1)
                    .minimumScaleFactor(0.5)
                if !compact {
                    WrappedMonthBars(counts: report.monthEntries, highlight: report.busiestMonth, progress: count)
                        .frame(height: 70)
                }
            }
            .wrappedReveal(visible, 3)
        }
    }

    // MARK: Beyond food

    private var beyond: some View {
        VStack(alignment: .leading, spacing: 12) {
            WrappedEyebrow(text: String(localized: "Beyond food", table: WrappedText.table), symbol: "sparkles")
                .wrappedReveal(visible, 0)
            if let water = report.water {
                beyondTile(
                    symbol: "drop.fill",
                    title: String(localized: "Water", table: WrappedText.table),
                    value: units.waterValue(milliliters: water.totalMilliliters),
                    format: units.formattedWater,
                    unit: units.waterSymbol,
                    detail: water.goalDays > 0
                        ? String(localized: "You hit your water goal on \(water.goalDays) days", table: WrappedText.table) : nil
                )
                .wrappedReveal(visible, 1)
            }
            if let weight = report.weight {
                if weight.towardsGoal {
                    beyondTile(
                        symbol: "scalemass.fill",
                        title: String(localized: "Weight", table: WrappedText.table),
                        value: units.weightValue(kg: abs(weight.changeKg)),
                        format: { $0.formatted(.number.precision(.fractionLength(1))) },
                        unit: units.weightSymbol,
                        detail: String(localized: "You moved \(units.formattedWeight(kg: abs(weight.changeKg))) towards your goal", table: WrappedText.table)
                    )
                    .wrappedReveal(visible, 2)
                } else {
                    beyondTile(
                        symbol: "scalemass.fill",
                        title: String(localized: "Weight", table: WrappedText.table),
                        value: Double(weight.weighIns),
                        format: WrappedFormat.whole,
                        unit: nil,
                        detail: String(localized: "\(weight.weighIns) weigh-ins logged", table: WrappedText.table)
                    )
                    .wrappedReveal(visible, 2)
                }
            }
            if let workouts = report.workouts {
                beyondTile(
                    symbol: "figure.strengthtraining.traditional",
                    title: String(localized: "Workouts", table: WrappedText.table),
                    value: Double(workouts.sessions),
                    format: WrappedFormat.whole,
                    unit: nil,
                    detail: workouts.minutes > 0
                        ? String(localized: "\(workouts.minutes) minutes on the move", table: WrappedText.table) : nil
                )
                .wrappedReveal(visible, 3)
            }
        }
        .frame(maxHeight: .infinity, alignment: .center)
    }

    private func beyondTile(symbol: String, title: String, value: Double, format: @escaping (Double) -> String, unit: String?, detail: String?) -> some View {
        HStack(alignment: .center, spacing: 14) {
            Image(systemName: symbol)
                .font(.system(size: 26, weight: .bold))
                .frame(width: 56, height: 56)
                .background(.white.opacity(0.2), in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                label(title)
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    WrappedCountUp(value: value * count, format: format)
                        .font(.system(size: 44, weight: .black, design: .rounded))
                        .monospacedDigit()
                        .lineLimit(1)
                        .minimumScaleFactor(0.5)
                    if let unit {
                        Text(verbatim: unit)
                            .font(.system(size: 22, weight: .heavy, design: .rounded))
                            .foregroundStyle(.white.opacity(0.8))
                            .fixedSize()
                    }
                }
                if let detail {
                    Text(verbatim: detail)
                        .font(.system(size: 16, weight: .semibold, design: .rounded))
                        .foregroundStyle(.white.opacity(0.85))
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(16)
        .background(.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(.white.opacity(0.18), lineWidth: 1))
    }

    // MARK: Personality

    private var personality: some View {
        VStack(spacing: compact ? 14 : 22) {
            WrappedEyebrow(text: String(localized: "Your food personality", table: WrappedText.table), symbol: "person.crop.circle.badge.questionmark")
                .wrappedReveal(visible, 0)
            ZStack {
                WrappedRays(animated: !isStatic)
                    .frame(width: compact ? 190 : 250, height: compact ? 190 : 250)
                Text(verbatim: WrappedText.personalityEmoji(report.personality))
                    .font(.system(size: compact ? 84 : 104))
                    .scaleEffect(visible ? 1 : 0.1)
                    .rotationEffect(.degrees(visible ? 0 : -40))
                    .animation(.spring(response: 0.6, dampingFraction: 0.5).delay(0.35), value: visible)
            }
            headline(WrappedText.personalityName(report.personality), size: 40)
                .multilineTextAlignment(.center)
                .wrappedReveal(visible, 2)
            line(WrappedText.personalityLine(report.personality))
                .multilineTextAlignment(.center)
                .wrappedReveal(visible, 3)
        }
        .frame(maxWidth: .infinity)
    }
}

// MARK: - Share poster

/// "Your 2026, all in one": the whole year as a dense grid of tiles. Drawn at one fixed
/// design size and scaled to fit, so the screen and the saved 1080×1920 image match.
struct WrappedPoster: View {
    static let designSize = CGSize(width: 360, height: 600)
    /// Dark glass, so the confetti behind the poster never crosses its text.
    static let tileFill = Color(hex: 0x140C24).opacity(0.86)

    var report: WrappedReport
    var units: WrappedUnits
    var isStatic: Bool
    @State private var shown = false

    private var visible: Bool { isStatic || shown }

    var body: some View {
        GeometryReader { proxy in
            let scale = min(proxy.size.width / Self.designSize.width, proxy.size.height / Self.designSize.height)
            poster
                .frame(width: Self.designSize.width, height: Self.designSize.height)
                .scaleEffect(scale)
                .frame(width: proxy.size.width, height: proxy.size.height)
        }
        .onAppear { shown = true }
    }

    private var poster: some View {
        VStack(alignment: .leading, spacing: 8) {
            header
                .wrappedReveal(visible, 0)
            HStack(spacing: 8) {
                tile(String(localized: "Days logged", table: WrappedText.table), report.loggedDays.formatted())
                tile(String(localized: "Meals", table: WrappedText.table), report.meals.formatted())
                if let streak = report.streak {
                    tile(String(localized: "Longest streak", table: WrappedText.table), "🔥" + streak.days.formatted())
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            .wrappedReveal(visible, 1)
            if report.showsEnergy || report.showsProtein {
            HStack(spacing: 8) {
                if report.showsEnergy {
                    tile(
                        String(localized: "Energy logged", table: WrappedText.table),
                        WrappedFormat.whole(units.energyValue(kcal: report.totalKcal)) + " " + units.energySymbol,
                        detail: "≈ " + report.pizzas.formatted() + " 🍕"
                    )
                }
                if report.showsProtein {
                    tile(
                        String(localized: "Protein", table: WrappedText.table),
                        report.totalProteinGrams.formatted() + " g",
                        detail: String(localized: "Your average day: \(report.averageProteinGrams) g", table: WrappedText.table)
                    )
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            .wrappedReveal(visible, 2)
            }
            if !report.topFoods.isEmpty {
                topFoods
                    .wrappedReveal(visible, 3)
            }
            HStack(spacing: 8) {
                tile(String(localized: "Your go-to meal", table: WrappedText.table), WrappedText.mealName(report.favouriteMeal))
                tile(
                    String(localized: "Start of the day", table: WrappedText.table),
                    WrappedFormat.hour(report.firstLogHour),
                    detail: WrappedText.badge(report.rhythmBadge)
                )
                tile(String(localized: "Busiest month", table: WrappedText.table), WrappedFormat.monthName(report.busiestMonth))
            }
            .fixedSize(horizontal: false, vertical: true)
            .wrappedReveal(visible, 4)
            if report.usesBeyondFood {
                HStack(spacing: 8) {
                    if let water = report.water {
                        tile(
                            "💧 " + String(localized: "Water", table: WrappedText.table),
                            units.formattedWater(units.waterValue(milliliters: water.totalMilliliters)) + " " + units.waterSymbol
                        )
                    }
                    if let weight = report.weight {
                        if weight.towardsGoal {
                            tile("⚖️ " + String(localized: "Weight", table: WrappedText.table), units.formattedWeight(kg: abs(weight.changeKg)),
                                 detail: String(localized: "towards your goal", table: WrappedText.table))
                        } else {
                            tile("⚖️ " + String(localized: "Weight", table: WrappedText.table), weight.weighIns.formatted(),
                                 detail: String(localized: "weigh-ins", table: WrappedText.table))
                        }
                    }
                    if let workouts = report.workouts {
                        tile("💪 " + String(localized: "Workouts", table: WrappedText.table), workouts.sessions.formatted(),
                             detail: workouts.minutes > 0 ? String(localized: "\(workouts.minutes) min", table: WrappedText.table) : nil)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .wrappedReveal(visible, 5)
            }
        }
        .frame(maxHeight: .infinity, alignment: .center)
        .foregroundStyle(.white)
    }

    private var header: some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: String(localized: "Your 2026, all in one", table: WrappedText.table).uppercased(with: .autoupdatingCurrent))
                    .font(.system(size: 11, weight: .heavy, design: .rounded))
                    .tracking(1)
                    .foregroundStyle(.white.opacity(0.75))
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                Text(verbatim: WrappedText.personalityEmoji(report.personality) + " " + WrappedText.personalityName(report.personality))
                    .font(.system(size: 26, weight: .black, design: .rounded))
                    .lineLimit(2)
                    .minimumScaleFactor(0.6)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            WrappedMascot(size: 72, animated: !isStatic)
        }
        .padding(.bottom, 2)
    }

    private var topFoods: some View {
        VStack(alignment: .leading, spacing: 5) {
            tileLabel(String(localized: "Your top foods", table: WrappedText.table))
            ForEach(Array(report.topFoods.prefix(3).enumerated()), id: \.offset) { index, food in
                HStack(spacing: 8) {
                    Text(verbatim: (index + 1).formatted())
                        .font(.system(size: 17, weight: .black, design: .rounded))
                        .foregroundStyle(index == 0 ? Color(hex: 0xFFE066) : .white.opacity(0.75))
                        .frame(width: 18)
                    Text(verbatim: food.name)
                        .font(.system(size: 17, weight: .heavy, design: .rounded))
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                    Spacer(minLength: 4)
                    Text(verbatim: "×" + food.count.formatted())
                        .font(.system(size: 15, weight: .bold, design: .rounded))
                        .foregroundStyle(.white.opacity(0.85))
                        .monospacedDigit()
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(WrappedPoster.tileFill, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(.white.opacity(0.16), lineWidth: 1))
    }

    private func tileLabel(_ text: String) -> some View {
        Text(verbatim: text.uppercased(with: .autoupdatingCurrent))
            .font(.system(size: 9.5, weight: .heavy, design: .rounded))
            .tracking(0.6)
            .foregroundStyle(.white.opacity(0.72))
            .lineLimit(2)
            .minimumScaleFactor(0.75)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func tile(_ label: String, _ value: String, detail: String? = nil) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            tileLabel(label)
            Text(verbatim: value)
                .font(.system(size: 21, weight: .black, design: .rounded))
                .lineLimit(1)
                .minimumScaleFactor(0.45)
            if let detail {
                Text(verbatim: detail)
                    .font(.system(size: 11.5, weight: .bold, design: .rounded))
                    .foregroundStyle(.white.opacity(0.8))
                    .lineLimit(2)
                    .minimumScaleFactor(0.7)
            }
        }
        .padding(.horizontal, 11)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, minHeight: 66, maxHeight: .infinity, alignment: .topLeading)
        .background(WrappedPoster.tileFill, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(.white.opacity(0.16), lineWidth: 1))
    }
}
// MARK: - Card visuals

/// Every day of 2026 so far as a small square; logged days light up in order.
struct WrappedYearGrid: View {
    var days: [Int]
    var daysInYear: Int
    var progress: Double

    var body: some View {
        Canvas { context, size in
            let columns = 53, rows = 7
            let gap: CGFloat = 2
            let cell = min((size.width - gap * CGFloat(columns - 1)) / CGFloat(columns), (size.height - gap * CGFloat(rows - 1)) / CGFloat(rows))
            let lit = Set(days.filter { Double($0) <= Double(daysInYear) * progress })
            for day in 0..<365 {
                let column = day / rows, row = day % rows
                let rect = CGRect(x: CGFloat(column) * (cell + gap), y: CGFloat(row) * (cell + gap), width: cell, height: cell)
                let color: Color = lit.contains(day) ? .white : (day < daysInYear ? .white.opacity(0.16) : .white.opacity(0.06))
                context.fill(Path(roundedRect: rect, cornerRadius: cell * 0.25), with: .color(color))
            }
        }
        .accessibilityHidden(true)
    }
}

/// Pizza slices popping in one by one, at most 12 and a "+".
struct WrappedPizzaRow: View {
    var count: Int
    var shown: Bool
    var isStatic: Bool

    var body: some View {
        let shownCount = min(count, 12)
        HStack(spacing: 2) {
            ForEach(0..<shownCount, id: \.self) { index in
                Text(verbatim: "🍕")
                    .font(.system(size: 30))
                    .scaleEffect(isStatic || shown ? 1 : 0.01)
                    .rotationEffect(.degrees(isStatic || shown ? Double(index % 2 == 0 ? -8 : 8) : -90))
                    .animation(.spring(response: 0.45, dampingFraction: 0.5).delay(0.6 + Double(index) * 0.07), value: shown)
            }
            if count > shownCount {
                Text(verbatim: "+")
                    .font(.system(size: 28, weight: .black, design: .rounded))
            }
        }
        .lineLimit(1)
        .accessibilityHidden(true)
    }
}

/// Twelve month bars, the busiest one highlighted.
struct WrappedMonthBars: View {
    var counts: [Int]
    var highlight: Int
    var progress: Double

    var body: some View {
        let peak = max(1, counts.max() ?? 1)
        HStack(alignment: .bottom, spacing: 6) {
            ForEach(Array(counts.enumerated()), id: \.offset) { index, value in
                VStack(spacing: 6) {
                    GeometryReader { proxy in
                        VStack {
                            Spacer(minLength: 0)
                            RoundedRectangle(cornerRadius: 5, style: .continuous)
                                .fill(index + 1 == highlight ? Color.white : Color.white.opacity(0.32))
                                .frame(height: max(4, proxy.size.height * CGFloat(Double(value) / Double(peak) * progress)))
                        }
                    }
                    Text(verbatim: WrappedFormat.shortMonth(index + 1))
                        .font(.system(size: 11, weight: .bold, design: .rounded))
                        .foregroundStyle(.white.opacity(index + 1 == highlight ? 1 : 0.6))
                }
            }
        }
        .accessibilityHidden(true)
    }
}

/// A small clock with its hand sweeping to the usual first-log hour.
struct WrappedClockDial: View {
    var hour: Int
    var progress: Double

    var body: some View {
        Canvas { context, size in
            let center = CGPoint(x: size.width / 2, y: size.height / 2)
            let radius = min(size.width, size.height) / 2 - 4
            context.fill(Path(ellipseIn: CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)), with: .color(.white.opacity(0.14)))
            context.stroke(Path(ellipseIn: CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)), with: .color(.white.opacity(0.5)), lineWidth: 3)
            for tick in 0..<12 {
                let angle = Double(tick) / 12 * 2 * .pi - .pi / 2
                let inner = radius * (tick % 3 == 0 ? 0.74 : 0.84)
                var path = Path()
                path.move(to: CGPoint(x: center.x + cos(angle) * inner, y: center.y + sin(angle) * inner))
                path.addLine(to: CGPoint(x: center.x + cos(angle) * radius * 0.92, y: center.y + sin(angle) * radius * 0.92))
                context.stroke(path, with: .color(.white.opacity(0.8)), style: StrokeStyle(lineWidth: tick % 3 == 0 ? 4 : 2, lineCap: .round))
            }
            let target = Double(hour % 12) / 12 * 2 * .pi
            let angle = target * progress - .pi / 2
            var hand = Path()
            hand.move(to: center)
            hand.addLine(to: CGPoint(x: center.x + cos(angle) * radius * 0.6, y: center.y + sin(angle) * radius * 0.6))
            context.stroke(hand, with: .color(.white), style: StrokeStyle(lineWidth: 7, lineCap: .round))
            var minute = Path()
            minute.move(to: center)
            minute.addLine(to: CGPoint(x: center.x, y: center.y - radius * 0.8))
            context.stroke(minute, with: .color(.white.opacity(0.85)), style: StrokeStyle(lineWidth: 4, lineCap: .round))
            context.fill(Path(ellipseIn: CGRect(x: center.x - 7, y: center.y - 7, width: 14, height: 14)), with: .color(.white))
        }
        .accessibilityHidden(true)
    }
}

/// Soft rays turning behind the personality emoji.
struct WrappedRays: View {
    var animated: Bool

    var body: some View {
        if animated {
            TimelineView(.animation) { context in
                rays(angle: context.date.timeIntervalSinceReferenceDate * 0.25)
            }
        } else {
            rays(angle: 0)
        }
    }

    private func rays(angle: Double) -> some View {
        Canvas { context, size in
            let center = CGPoint(x: size.width / 2, y: size.height / 2)
            let radius = min(size.width, size.height) / 2
            context.fill(
                Path(ellipseIn: CGRect(x: center.x - radius * 0.55, y: center.y - radius * 0.55, width: radius * 1.1, height: radius * 1.1)),
                with: .radialGradient(Gradient(colors: [.white.opacity(0.4), .white.opacity(0)]), center: center, startRadius: 0, endRadius: radius * 0.55)
            )
            for ray in 0..<12 {
                let a = angle + Double(ray) / 12 * 2 * .pi
                var path = Path()
                path.move(to: center)
                path.addLine(to: CGPoint(x: center.x + cos(a - 0.09) * radius, y: center.y + sin(a - 0.09) * radius))
                path.addLine(to: CGPoint(x: center.x + cos(a + 0.09) * radius, y: center.y + sin(a + 0.09) * radius))
                path.closeSubpath()
                context.fill(path, with: .color(.white.opacity(0.08)))
            }
        }
        .accessibilityHidden(true)
    }
}