import SwiftUI

/// A number box for food with Quantity's calculator row over the keyboard.
struct FoodSumField: View {
    /// How the box looks. It is as wide as it may be, or with `hugsText` as wide as its number.
    struct Look {
        var textStyle: UIFont.TextStyle = .body
        var weight: UIFont.Weight = .semibold
        var color: Color = .primary
        var alignment: TextAlignment = .trailing
        var hugsText = false

        var font: UIFont {
            let size = UIFont.preferredFont(
                forTextStyle: textStyle, compatibleWith: UITraitCollection(preferredContentSizeCategory: .large)
            ).pointSize
            let base = UIFont.monospacedDigitSystemFont(ofSize: size, weight: weight)
            let rounded = base.fontDescriptor.withDesign(.rounded).map { UIFont(descriptor: $0, size: 0) } ?? base
            return UIFontMetrics(forTextStyle: textStyle).scaledFont(for: rounded)
        }
    }

    let label: String
    @Binding var text: String
    let sum: FoodNumberSum
    var look = Look()
    var keyboardType: UIKeyboardType = .decimalPad
    var placeholder = "0"
    var focusRequest = 0
    var onEditingChanged: (Bool) -> Void = { _ in }

    var body: some View {
        EndEditingDecimalTextField(
            text: $text,
            focusRequest: focusRequest,
            onEditingChanged: onEditingChanged,
            keyboardType: keyboardType,
            placeholder: placeholder,
            accessibilityLabel: LocalizedDisplayText.text(label),
            showsCalculatorToolbar: true,
            sum: sum,
            look: look
        )
        // Lines up with the unit beside it, as a SwiftUI text does.
        .alignmentGuide(.firstTextBaseline) { $0.height + look.font.descender }
    }
}

/// Writes a sum smaller once it is wider than its box, and scrolls only when that isn't enough.
/// `adjustsFontSizeToFitWidth` doesn't do this while typing.
final class FittingTextField: UITextField {
    private let look: FoodSumField.Look

    init(look: FoodSumField.Look) {
        self.look = look
        super.init(frame: .zero)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    override func layoutSubviews() {
        let full = look.font
        let width = ((text ?? "") as NSString).size(withAttributes: [.font: full]).width + 4
        let scale = bounds.width > 0 ? min(1, max(0.6, bounds.width / width)) : 1
        let size = full.pointSize * scale
        if abs((font?.pointSize ?? 0) - size) > 0.1 { font = full.withSize(size) }
        super.layoutSubviews()
    }
}

extension EnvironmentValues {
    /// Set by an open nutrition number while it holds a sum without a result, so the page isn't saved.
    @Entry var hasUnfinishedFoodSum: Binding<Bool> = .constant(false)
}
