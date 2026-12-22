import SwiftUI

/// One calculation on the Calculation Methods screen. Its texts are `<id>_name`, `<id>_body` and `<id>_formula`
/// in CalculationMethods.xcstrings, written from shared/calculation-methods. Keep the list in step with
/// Android's CalculationMethodsScreen.kt.
struct CalculationMethod: Identifiable {
    struct Source: Identifiable {
        let text: String
        var url: String?
        var id: String { text }
    }

    let id: String
    var bodyKeys: [String]?
    var formulaKeys: [String]?
    let sources: [Source]

    var name: String { CalculationMethodsText.string("\(id)_name") }
    var bodyLines: [String] { (bodyKeys ?? ["\(id)_body"]).map(CalculationMethodsText.string) }
    var formula: String { (formulaKeys ?? ["\(id)_formula"]).map(CalculationMethodsText.string).joined(separator: "\n") }
}

struct CalculationMethodSection: Identifiable {
    let id: String
    var hasNote = false
    let methods: [CalculationMethod]

    var title: String { CalculationMethodsText.string("sec_\(id)") }
    var note: String? { hasNote ? CalculationMethodsText.string("sec_\(id)_body") : nil }
}

enum CalculationMethodsText {
    static let table = "CalculationMethods"

    static func string(_ key: String) -> String {
        NSLocalizedString(key, tableName: table, bundle: .main, comment: "")
    }
}

extension CalculationMethodSection {
    static let all: [CalculationMethodSection] = [
        CalculationMethodSection(id: "bmr", methods: [
            CalculationMethod(id: "mifflin", sources: [
                .init(text: "Mifflin MD, et al. (1990). “A new predictive equation for resting energy expenditure in healthy individuals.” Am J Clin Nutr 51(2):241–247.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/2305711/"),
            ]),
            CalculationMethod(id: "katch", sources: [
                .init(text: "McArdle WD, Katch FI, Katch VL (2010). Exercise Physiology: Nutrition, Energy, and Human Performance, 7th ed. Lippincott Williams & Wilkins."),
            ]),
        ]),
        CalculationMethodSection(id: "maintenance", hasNote: true, methods: [
            CalculationMethod(id: "logs", sources: [
                .init(text: "Hall KD, Chow CC (2011). “Estimating changes in free-living energy intake and its confidence interval.” Am J Clin Nutr 94(1):66–74.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/21562087/"),
            ]),
            CalculationMethod(id: "burn", sources: [
                .init(text: "Shcherbina A, et al. (2017). “Accuracy in Wrist-Worn, Sensor-Based Measurements of Heart Rate and Energy Expenditure in a Diverse Cohort.” J Pers Med 7(2):3.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/28538708/"),
            ]),
            CalculationMethod(id: "activity", formulaKeys: ["activity_formula", "activity_factors"], sources: [
                .init(text: "FAO/WHO/UNU (2001). Human energy requirements, chapter 5: Energy requirements of adults.",
                      url: "https://www.fao.org/4/y5686e/y5686e07.htm"),
            ]),
        ]),
        CalculationMethodSection(id: "target", methods: [
            CalculationMethod(id: "target", sources: [
                .init(text: "Wishnofsky M (1958). “Caloric equivalents of gained or lost weight.” Am J Clin Nutr 6(5):542–546.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/13594881/"),
            ]),
            CalculationMethod(id: "forecast", sources: [
                .init(text: "Hall KD, et al. (2011). “Quantification of the effect of energy imbalance on bodyweight.” Lancet 378(9793):826–837.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/21872751/"),
            ]),
            CalculationMethod(id: "balance", sources: [
                .init(text: "Wishnofsky M (1958). “Caloric equivalents of gained or lost weight.” Am J Clin Nutr 6(5):542–546.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/13594881/"),
            ]),
        ]),
        CalculationMethodSection(id: "macros", methods: [
            CalculationMethod(id: "macros", sources: [
                .init(text: "Morton RW, et al. (2018). “A systematic review, meta-analysis and meta-regression of the effect of protein supplementation on resistance training-induced gains in muscle mass and strength in healthy adults.” Br J Sports Med 52(6):376–384.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/28698222/"),
                .init(text: "Jäger R, et al. (2017). “International Society of Sports Nutrition Position Stand: protein and exercise.” J Int Soc Sports Nutr 14:20.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/28642676/"),
                .init(text: "Helms ER, et al. (2014). “A systematic review of dietary protein during caloric restriction in resistance trained lean athletes.” Int J Sport Nutr Exerc Metab 24(2):127–138.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/24092765/"),
            ]),
            CalculationMethod(id: "nutrients", sources: [
                .init(text: "National Institutes of Health, Office of Dietary Supplements. Nutrient Recommendations and Databases.",
                      url: "https://ods.od.nih.gov/HealthInformation/nutrientrecommendations.aspx"),
                .init(text: "World Health Organization (2015). Guideline: sugars intake for adults and children.",
                      url: "https://www.who.int/publications/i/item/9789241549028"),
            ]),
        ]),
        CalculationMethodSection(id: "food", methods: [
            CalculationMethod(id: "food", bodyKeys: ["food_photo", "food_label", "food_barcode", "food_usda", "food_check"], formulaKeys: [], sources: [
                .init(text: "U.S. Department of Agriculture. FoodData Central.",
                      url: "https://fdc.nal.usda.gov/"),
                .init(text: "Open Food Facts.",
                      url: "https://world.openfoodfacts.org/"),
            ]),
        ]),
        CalculationMethodSection(id: "workouts", methods: [
            CalculationMethod(id: "workouts", sources: [
                .init(text: "Herrmann SD, et al. (2024). “2024 Adult Compendium of Physical Activities: A third update of the energy costs of human activities.” J Sport Health Sci 13(1):6–12.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/38242596/"),
            ]),
        ]),
        CalculationMethodSection(id: "scores", methods: [
            CalculationMethod(id: "diet", sources: [
                .init(text: "Shams-White MM, et al. (2023). “Healthy Eating Index-2020: Review and Update Process to Reflect the Dietary Guidelines for Americans, 2020–2025.” J Acad Nutr Diet 123(9):1280–1288.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/37201748/"),
                .init(text: "U.S. Food and Drug Administration. Daily Values, 21 CFR 101.9.",
                      url: "https://www.ecfr.gov/current/title-21/chapter-I/subchapter-B/part-101/subpart-A/section-101.9"),
            ]),
            CalculationMethod(id: "age", sources: [
                .init(text: "Weight: Prospective Studies Collaboration (2009). Lancet 373(9669):1083–1096.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/19299006/"),
                .init(text: "Weight: Global BMI Mortality Collaboration (2016). Lancet 388(10046):776–786.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/27423262/"),
                .init(text: "Activity: Moore SC, et al. (2012). PLoS Med 9(11):e1001335.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/23139642/"),
                .init(text: "Steps: Paluch AE, et al. (2022). Lancet Public Health 7(3):e219–e228.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/35247352/"),
                .init(text: "Diet: Shan Z, et al. (2023). JAMA Intern Med 183(2):142–153.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/36622660/"),
            ]),
        ]),
        CalculationMethodSection(id: "body", methods: [
            CalculationMethod(id: "scale", sources: [
                .init(text: "Sun SS, et al. (2003). “Development of bioelectrical impedance analysis prediction equations for body composition with the use of a multicomponent model for use in epidemiologic surveys.” Am J Clin Nutr 77(2):331–340.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/12540391/"),
                .init(text: "Matias CN, et al. (2021). “Fat-free Mass Bioelectrical Impedance Analysis Predictive Equation for Athletes using a 4-Compartment Model.” Int J Sports Med 42(1):27–32.",
                      url: "https://pubmed.ncbi.nlm.nih.gov/32770535/"),
            ]),
            CalculationMethod(id: "tape", sources: [
                .init(text: "Hodgdon JA, Beckett MB (1984). Prediction of percent body fat for U.S. Navy men and women. Naval Health Research Center, reports 84-11 and 84-29. Equations reprinted in Body Composition and Physical Performance, National Academies Press (1990).",
                      url: "https://www.ncbi.nlm.nih.gov/books/NBK235939/"),
            ]),
            CalculationMethod(id: "ratios", sources: [
                .init(text: "World Health Organization (2011). Waist circumference and waist–hip ratio: report of a WHO expert consultation, 2008.",
                      url: "https://www.who.int/publications/i/item/9789241501491"),
                .init(text: "National Institute for Health and Care Excellence (2025). Overweight and obesity management, guideline NG246.",
                      url: "https://www.nice.org.uk/guidance/ng246"),
                .init(text: "Frame size: Grant JP (1980). Handbook of Total Parenteral Nutrition. W.B. Saunders."),
            ]),
        ]),
    ]
}

/// Apple Guideline 1.4.1 (Safety: Physical Harm) requires apps with health or medical calculations to cite
/// their sources. This sheet explains every calculation Fud AI makes, with the formula and links to the
/// sources. Reachable from the onboarding Plan step ("How is this calculated?") and from
/// Settings → Goals & Nutrition → Calculation Methods.
struct CalculationMethodsView: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 22) {
                    intro

                    ForEach(CalculationMethodSection.all) { section in
                        VStack(alignment: .leading, spacing: 12) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(verbatim: section.title)
                                    .font(.system(.headline, design: .rounded, weight: .bold))
                                    .accessibilityAddTraits(.isHeader)
                                if let note = section.note {
                                    detail(note, font: .footnote)
                                }
                            }
                            .padding(.horizontal, 4)
                            ForEach(section.methods) { card($0) }
                        }
                    }

                    disclaimer

                    Spacer(minLength: 16)
                }
                .padding(.horizontal, 20)
                .padding(.top, 8)
                .padding(.bottom, 24)
            }
            .background(AppColors.appBackground)
            .navigationTitle("Calculation Methods")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                        .font(.system(.body, design: .rounded, weight: .semibold))
                }
            }
        }
    }

    private var intro: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(verbatim: CalculationMethodsText.string("intro_title"))
                .font(.system(.title3, design: .rounded, weight: .bold))
                .accessibilityAddTraits(.isHeader)
            detail(CalculationMethodsText.string("intro_body"), font: .subheadline)
            detail(CalculationMethodsText.string("intro_when"), font: .subheadline)
            Text(verbatim: CalculationMethodsText.string("sent_title"))
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .padding(.top, 4)
            detail(CalculationMethodsText.string("sent_body"), font: .subheadline)
        }
        .padding(.top, 4)
    }

    private var disclaimer: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Not medical advice")
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
            Text("Fud AI is an estimation tool, not a clinical instrument. Predictive equations carry inherent error (typically ±10% for BMR). Consult a registered dietitian, physician, or sports medicine professional before significant diet changes — especially if you have a medical condition, are pregnant or breastfeeding, are under 18, or are managing an eating disorder.")
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.orange.opacity(0.08), in: RoundedRectangle(cornerRadius: 12))
    }

    private func detail(_ text: String, font: Font.TextStyle) -> some View {
        Text(verbatim: text)
            .font(.system(font, design: .rounded))
            .foregroundStyle(.secondary)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func card(_ method: CalculationMethod) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(verbatim: method.name)
                .font(.system(.subheadline, design: .rounded, weight: .semibold))

            ForEach(method.bodyLines, id: \.self) { detail($0, font: .footnote) }

            if !method.formula.isEmpty {
                Text(verbatim: method.formula)
                    .font(.system(.caption, design: .monospaced))
                    .foregroundStyle(.primary.opacity(0.85))
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.secondary.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
            }

            VStack(alignment: .leading, spacing: 8) {
                Text("Source")
                    .font(.system(.caption2, design: .rounded, weight: .semibold))
                    .foregroundStyle(.tertiary)
                    .textCase(.uppercase)
                ForEach(method.sources) { source in
                    if let url = source.url.flatMap(URL.init(string:)) {
                        Link(destination: url) {
                            HStack(alignment: .firstTextBaseline, spacing: 6) {
                                detail(source.text, font: .caption)
                                    .multilineTextAlignment(.leading)
                                Image(systemName: "arrow.up.right.square")
                                    .font(.caption)
                                    .foregroundStyle(AppColors.calorie)
                                    .accessibilityHidden(true)
                            }
                        }
                        // Gray like the other sources, not the link color.
                        .buttonStyle(.plain)
                    } else {
                        detail(source.text, font: .caption)
                    }
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: 12))
    }
}

#Preview {
    CalculationMethodsView()
}
