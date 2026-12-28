import SwiftUI

// What the review page and the edit page share, so a food looks the same before and after
// it is logged. Android has the same set in ui/home/FoodSheetPrimitives.kt.

/// A food's photos across the top of the page: one fills the width, more can be swiped.
struct FoodPhotoStrip<ID: Hashable>: View {
    let ids: [ID]
    let image: (Int) -> UIImage?
    let onOpen: (Int) -> Void
    var onRemove: ((Int) -> Void)?

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous)
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(spacing: 12) {
                ForEach(Array(ids.enumerated()), id: \.element) { index, _ in
                    Color.primary.opacity(0.06)
                        .overlay {
                            if let image = image(index) {
                                Image(uiImage: image)
                                    .resizable()
                                    .scaledToFill()
                            } else {
                                Image(systemName: "photo")
                                    .font(.largeTitle)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .frame(height: 210)
                        .containerRelativeFrame(.horizontal) { width, _ in
                            ids.count > 1 ? width * 0.86 : width
                        }
                        .clipShape(shape)
                        .contentShape(shape)
                        .onTapGesture { onOpen(index) }
                        .accessibilityAddTraits(.isButton)
                        .accessibilityLabel("View full photo")
                        .overlay(alignment: .topTrailing) {
                            if let onRemove {
                                Button {
                                    onRemove(index)
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 14, weight: .bold))
                                        .foregroundStyle(.white)
                                        .frame(width: 32, height: 32)
                                        .background(.black.opacity(0.6), in: Circle())
                                        .frame(width: 44, height: 44)
                                        .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("Remove photo")
                                .padding(4)
                            }
                        }
                        .overlay(alignment: .bottomTrailing) {
                            if ids.count > 1 {
                                Text("\(index + 1)/\(ids.count)")
                                    .font(.system(.caption2, design: .rounded, weight: .semibold))
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 5)
                                    .background(.black.opacity(0.6), in: Capsule())
                                    .padding(10)
                            }
                        }
                }
            }
            .scrollTargetLayout()
        }
        .scrollTargetBehavior(.viewAligned)
        .listRowInsets(EdgeInsets())
        .listRowBackground(Color.clear)
    }
}

/// The food's name, its calories large, and the three macros side by side.
struct FoodSummaryCard: View {
    /// The review page's lock, and what typing into the open numbers does.
    struct Editing {
        let isUnlocked: Bool
        let onToggleLock: () -> Void
        let onCalories: (String) -> Void
        let onProtein: (String) -> Void
        let onCarbs: (String) -> Void
        let onFat: (String) -> Void
    }

    @Binding var name: String
    /// Shown beside the name when there is no photo.
    var emoji: String?
    let calories: Int
    let protein: Double
    let carbs: Double
    let fat: Double
    var editing: Editing?
    /// Makes the emoji a button that changes it.
    var onChangeIcon: (() -> Void)?

    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @Environment(\.dynamicTypeSize) private var typeSize
    @FocusState private var isNameFocused: Bool
    /// How often each open number's box was tapped, by its label.
    @State private var numberTaps: [String: Int] = [:]

    private var isUnlocked: Bool { editing?.isUnlocked == true }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                if let emoji {
                    if let onChangeIcon {
                        Button(action: onChangeIcon) {
                            icon(emoji)
                                .overlay(alignment: .bottomTrailing) {
                                    Image(systemName: "pencil")
                                        .font(.system(size: 10, weight: .bold))
                                        .foregroundStyle(.white)
                                        .frame(width: 20, height: 20)
                                        .background(AppColors.calorie, in: Circle())
                                        .offset(x: 5, y: 5)
                                }
                        }
                        .buttonStyle(.borderless)
                        .accessibilityLabel(Text("Change food icon", tableName: FoodIconPicker.table))
                        .accessibilityValue(emoji)
                        .accessibilityIdentifier("food.editor.icon")
                    } else {
                        icon(emoji).accessibilityHidden(true)
                    }
                }
                TextField("Food name", text: $name, axis: .vertical)
                    .font(.system(.title3, design: .rounded, weight: .bold))
                    .lineLimit(1...(typeSize.isAccessibilitySize ? 8 : 4))
                    .submitLabel(.done)
                    .focused($isNameFocused)
                    .accessibilityIdentifier("food.editor.name")
                    // The field wraps so a long name can be read, but a name stays one line.
                    .onChange(of: name) { _, newValue in
                        guard newValue.contains(where: \.isNewline) else { return }
                        name = newValue.split(whereSeparator: \.isNewline).joined(separator: " ")
                        isNameFocused = false
                    }
                if !isNameFocused, !typeSize.isAccessibilitySize {
                    Image(systemName: "pencil")
                        .font(.system(.subheadline, weight: .semibold))
                        .foregroundStyle(.tertiary)
                        .accessibilityHidden(true)
                }
            }

            HStack(spacing: 12) {
                HStack(alignment: .firstTextBaseline, spacing: 5) {
                    FoodNumberText(
                        label: "Calories",
                        displayValue: energyUnit.number(kcal: calories),
                        editValue: String(energyUnit.displayValue(kcal: calories)),
                        isUnlocked: isUnlocked,
                        sum: .calories,
                        look: .init(
                            textStyle: .largeTitle, weight: .bold, color: AppColors.calorie, alignment: .leading, hugsText: true
                        ),
                        focusRequest: numberTaps["Calories", default: 0],
                        onEdit: { editing?.onCalories($0) }
                    )
                    .font(.system(.largeTitle, design: .rounded, weight: .bold))
                    .foregroundStyle(AppColors.calorie)
                    Text(energyUnit.symbol)
                        .font(.system(.body, design: .rounded, weight: .medium))
                        .foregroundStyle(.secondary)
                }
                .padding(.horizontal, isUnlocked ? 12 : 0)
                .background(unlockedFill)
                .contentShape(Rectangle())
                .gesture(typeOnTap("Calories"), including: isUnlocked ? .all : .subviews)
                .accessibilityElement(children: isUnlocked ? .contain : .combine)
                Spacer(minLength: 0)
                if let editing {
                    Button(action: editing.onToggleLock) {
                        Image(systemName: isUnlocked ? "lock.open.fill" : "lock.fill")
                            .font(.system(.subheadline, weight: .semibold))
                            .foregroundStyle(isUnlocked ? AppColors.calorie : Color.secondary)
                            .frame(width: 44, height: 44)
                            .background(isUnlocked ? AppColors.calorie.opacity(0.12) : Color.primary.opacity(0.06), in: Circle())
                            .contentShape(Circle())
                    }
                    .buttonStyle(.borderless)
                    .accessibilityLabel(isUnlocked ? "Lock nutrition editing" : "Unlock nutrition editing")
                }
            }

            let layout = typeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(spacing: 8))
                : AnyLayout(HStackLayout(spacing: 8))
            layout {
                macro("Protein", protein) { editing?.onProtein($0) }
                macro("Carbs", carbs) { editing?.onCarbs($0) }
                macro("Fat", fat) { editing?.onFat($0) }
            }
        }
        // A list first asks with too little height, which shrinks the numbers for good.
        .fixedSize(horizontal: false, vertical: true)
        .listRowInsets(EdgeInsets(top: AppLayout.cardPadding, leading: 20, bottom: AppLayout.cardPadding, trailing: 20))
    }

    private func icon(_ emoji: String) -> some View {
        Text(emoji)
            .font(.system(size: 32))
            .frame(width: 56, height: 56)
            .background(
                Color.primary.opacity(0.06),
                in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
            )
    }

    private var unlockedFill: some View {
        RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
            .fill(isUnlocked ? AppColors.calorie.opacity(0.1) : .clear)
    }

    private func macro(_ label: String, _ grams: Double, onEdit: @escaping (String) -> Void) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            HStack(alignment: .firstTextBaseline, spacing: 3) {
                FoodNumberText(
                    label: label,
                    displayValue: MacroValueFormatter.display(grams),
                    editValue: MacroValueFormatter.string(grams),
                    isUnlocked: isUnlocked,
                    sum: .macro,
                    look: .init(textStyle: .title3, weight: .bold, alignment: .leading, hugsText: true),
                    focusRequest: numberTaps[label, default: 0],
                    onEdit: onEdit
                )
                .font(.system(.title3, design: .rounded, weight: .bold))
                Text(verbatim: "g")
                    .font(.system(.footnote, design: .rounded, weight: .medium))
                    .foregroundStyle(.secondary)
            }
            Text(LocalizedDisplayText.text(label))
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            isUnlocked ? AppColors.calorie.opacity(0.1) : Color.primary.opacity(0.05),
            in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
        )
        .contentShape(Rectangle())
        .gesture(typeOnTap(label), including: isUnlocked ? .all : .subviews)
        .accessibilityElement(children: isUnlocked ? .contain : .combine)
    }

    /// An open number is only as wide as its digits, so its whole box takes the tap.
    private func typeOnTap(_ label: String) -> some Gesture {
        TapGesture().onEnded { numberTaps[label, default: 0] += 1 }
    }
}

/// A nutrition number that turns into a text field while the nutrition lock is open.
struct FoodNumberText: View {
    let label: String
    let displayValue: String
    let editValue: String
    let isUnlocked: Bool
    let sum: FoodNumberSum
    var look = FoodSumField.Look()
    var placeholder = "0"
    var focusRequest = 0
    /// Gets a sum's result, never the sum, and nothing while it has none.
    let onEdit: (String) -> Void

    @State private var draft = ""
    /// The last text the food has.
    @State private var used = ""
    @State private var isFocused = false
    @Environment(\.hasUnfinishedFoodSum) private var hasUnfinishedSum

    var body: some View {
        if isUnlocked {
            FoodSumField(
                label: label,
                text: Binding(get: { isFocused ? draft : editValue }, set: type),
                sum: sum,
                look: look,
                placeholder: placeholder,
                focusRequest: focusRequest,
                onEditingChanged: { editing in
                    if editing {
                        draft = editValue
                        used = editValue
                    }
                    isFocused = editing
                    hasUnfinishedSum.wrappedValue = false
                }
            )
            .onDisappear {
                if isFocused { hasUnfinishedSum.wrappedValue = false }
            }
        } else {
            Text(displayValue)
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.7)
        }
    }

    private func type(_ newValue: String) {
        // A field also reports its old text when typing starts or ends.
        guard newValue != (isFocused ? draft : editValue) else { return }
        draft = newValue
        let usable = sum.resolved(newValue)
        hasUnfinishedSum.wrappedValue = usable == nil
        guard let usable, usable != used else { return }
        used = usable
        onEdit(usable)
    }
}

/// One nutrient: its name, the number, and the unit in a column of its own so numbers line up.
struct FoodNutrientRow<Value: View>: View {
    let label: String
    let unit: String
    /// Off for a name that comes from the food's label.
    var localizesLabel = true
    var isEstimated = false
    @ViewBuilder let value: Value
    @ScaledMetric(relativeTo: .body) private var unitWidth: CGFloat = 34
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        // Names would break inside words next to a number in the largest text sizes.
        let isLarge = typeSize.isAccessibilitySize
        let layout = isLarge
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
            : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 6))
        layout {
            VStack(alignment: .leading, spacing: 2) {
                Text(localizesLabel ? LocalizedDisplayText.text(label) : label)
                if isEstimated {
                    Text("Estimated")
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(.secondary)
                }
            }
            if !isLarge { Spacer(minLength: 8) }
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                value
                    .fontWeight(.semibold)
                    .monospacedDigit()
                Text(unit)
                    .foregroundStyle(.secondary)
                    .fixedSize()
                    .frame(width: isLarge ? nil : unitWidth, alignment: .leading)
            }
        }
    }
}

/// Which meal the food belongs to.
struct FoodMealTypeRow: View {
    @Binding var mealType: MealType
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let isLarge = typeSize.isAccessibilitySize
        let layout = isLarge ? AnyLayout(VStackLayout(alignment: .leading)) : AnyLayout(HStackLayout(spacing: 8))
        layout {
            Text("Meal Type")
                .accessibilityHidden(true)
            if !isLarge { Spacer(minLength: 0) }
            Menu {
                Picker("Meal Type", selection: $mealType) {
                    ForEach(MealType.allCases, id: \.self) { meal in
                        Label(meal.displayName, systemImage: meal.icon).tag(meal)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: mealType.icon)
                        .imageScale(.small)
                    Text(mealType.displayName)
                        .fontWeight(.medium)
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.caption.weight(.semibold))
                }
                .foregroundStyle(AppColors.calorie)
                .frame(minHeight: 44)
                .contentShape(.rect)
                .padding(.vertical, -5)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Meal Type")
            .accessibilityValue(mealType.displayName)
        }
    }
}

/// A sheet's title beside its buttons: never cut off, but smaller or left out where it has no room.
struct FoodBarTitle: ToolbarContent {
    let title: String

    var body: some ToolbarContent {
        ToolbarItem(placement: .principal) {
            ViewThatFits(in: .horizontal) {
                Text(title).font(.headline)
                Text(title).font(.subheadline.weight(.semibold))
                Color.clear.frame(width: 0, height: 0)
            }
            .lineLimit(1)
        }
    }
}

extension ToolbarContent {
    /// When a bar is too narrow for its buttons, the others go into the "…" menu before this one.
    @ToolbarContentBuilder
    func staysInBar() -> some ToolbarContent {
        if #available(iOS 27.0, *) { visibilityPriority(.high) } else { self }
    }
}

/// The one filled button in a food sheet's bar.
struct FoodMainActionButton: View {
    let title: LocalizedStringKey
    let action: () -> Void
    @Environment(\.isEnabled) private var isEnabled

    init(_ title: LocalizedStringKey, action: @escaping () -> Void) {
        self.title = title
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.system(.body, design: .rounded, weight: .semibold))
                .foregroundStyle(isEnabled ? AppColors.onCalorie : Color.secondary)
        }
        .buttonStyle(.borderedProminent)
        .tint(AppColors.calorie)
    }
}

/// What can be done with a logged food: the icon carries the colour, the text stays plain.
struct FoodActionLabelStyle: LabelStyle {
    var color: Color = AppColors.calorie
    var textColor: Color = .primary

    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 12) {
            configuration.icon
                .foregroundStyle(color)
                .frame(minWidth: 26)
                .accessibilityHidden(true)
            configuration.title
                .foregroundStyle(textColor)
        }
    }
}

// MARK: - Popovers

/// Cancel under the main button of a food popover or the analysis page.
struct FoodCancelButton: View {
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text("Cancel")
                .font(.system(.body, design: .rounded, weight: .medium))
                .foregroundStyle(AppColors.calorie)
                .frame(maxWidth: .infinity, minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

extension View {
    /// The box behind the text and voice entry: solid, so Home doesn't show through it.
    func foodPopover(width: CGFloat) -> some View {
        modifier(FoodPopoverModifier(width: width))
    }
}

private struct FoodPopoverModifier: ViewModifier {
    let width: CGFloat
    @Environment(\.dynamicTypeSize) private var typeSize

    func body(content: Content) -> some View {
        let page = content
            .fontDesign(.rounded)
            .padding(.top, 20)
            .padding(.horizontal, 20)
            .padding(.bottom, 10)
        Group {
            // The largest text is taller than the screen.
            if typeSize.isAccessibilitySize {
                ScrollView { page }.scrollBounceBehavior(.basedOnSize)
            } else {
                page
            }
        }
        .frame(minWidth: 0, idealWidth: width, maxWidth: width)
        .background(AppColors.appBackground.ignoresSafeArea())
    }
}
