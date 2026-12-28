import SwiftUI
import Combine

struct TextFoodInputView: View {
    var draft: Binding<String>? = nil
    @State private var temporaryText = ""
    private var foodDescription: String { draft?.wrappedValue ?? temporaryText }
    @State private var placeholderIndex = 0
    @FocusState private var isFocused: Bool

    var onCancel: () -> Void
    var onSubmit: (String) -> Void

    var placeholders = [
        String(localized: "2 eggs, toast with butter and a coffee"),
        String(localized: "Chipotle burrito bowl with chicken and rice"),
        String(localized: "Domino's pepperoni pizza, 2 slices"),
        String(localized: "Greek yogurt with granola and blueberries"),
    ]

    private let timer = Timer.publish(every: 2, on: .main, in: .common).autoconnect()

    var body: some View {
        VStack(spacing: 12) {
            ZStack(alignment: .topLeading) {
                if foodDescription.isEmpty {
                    Text(placeholders[placeholderIndex])
                        .foregroundStyle(.secondary)
                        .transition(.asymmetric(
                            insertion: .move(edge: .bottom).combined(with: .opacity),
                            removal: .move(edge: .top).combined(with: .opacity)
                        ))
                        .id(placeholderIndex)
                        .allowsHitTesting(false)
                }

                TextField("", text: draft ?? $temporaryText, axis: .vertical)
                    .lineLimit(2...5)
                    .textFieldStyle(.plain)
                    .autocorrectionDisabled()
                    .focused($isFocused)
                    .accessibilityIdentifier("food.description")
            }
            // The examples slide within the field, not over the button below it.
            .clipped()
            .appField()

            Button("Analyze") { onSubmit(foodDescription) }
                .buttonStyle(AppPrimaryButtonStyle())
                .disabled(foodDescription.trimmingCharacters(in: .whitespaces).isEmpty)

            FoodCancelButton(action: onCancel)
        }
        .foodPopover(width: 320)
        .onAppear { isFocused = true }
        .onReceive(timer) { _ in
            guard foodDescription.isEmpty else { return }
            withAnimation(.easeInOut(duration: 0.3)) {
                placeholderIndex = (placeholderIndex + 1) % placeholders.count
            }
        }
    }
}
