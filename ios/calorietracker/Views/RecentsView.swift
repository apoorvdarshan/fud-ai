import SwiftUI

enum SavedMealsMode: String, Identifiable {
    case recent = "Recent"
    case frequent = "Frequent"
    case favorites = "Favorites"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .recent: String(localized: "Recent")
        case .frequent: String(localized: "Frequent")
        case .favorites: String(localized: "Favorites")
        }
    }
}

struct RecentsView: View {
    let mode: SavedMealsMode
    let logDate: Date
    var onReview: ((FoodEntry) -> Void)? = nil
    /// Off where a saved food is picked as an ingredient.
    var showsRepeatingFoods = true

    @Environment(FoodStore.self) private var foodStore
    @Environment(\.dismiss) private var dismiss

    @State private var searchText: String = ""

    private var recentItems: [FoodEntry] {
        let items = foodStore.recentEntries(days: 30)
        return filterByName(items) { $0.name }
    }

    private var frequentItems: [FrequentFoodGroup] {
        let items = foodStore.frequentGroups(days: 90)
        return filterByName(items) { $0.template.name }
    }

    private var favoriteItems: [FoodEntry] {
        filterByName(foodStore.favorites) { $0.name }
    }

    /// Substring, case-insensitive, diacritic-insensitive match against the
    /// extracted name. Empty query returns the full list unchanged.
    private func filterByName<T>(_ items: [T], name: (T) -> String) -> [T] {
        let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return items }
        return items.filter { item in
            name(item).range(of: q, options: [.caseInsensitive, .diacriticInsensitive]) != nil
        }
    }

    private var isSearching: Bool {
        !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        NavigationStack {
            List {
                if showsRepeatingFoods {
                    RepeatingFoodsSection(part: .foods, searchText: searchText)
                }
                switch mode {
                case .recent:
                    if recentItems.isEmpty {
                        emptySection(
                            icon: isSearching ? "magnifyingglass" : "clock",
                            message: isSearching ? String(localized: "No matching foods") : String(localized: "No foods logged yet")
                        )
                    } else {
                        Section {
                            ForEach(recentItems) { entry in
                                SavedMealRow(entry: entry, isFavorite: foodStore.isFavorite(entry))
                                    .listRowBackground(AppColors.appCard)
                                    .contentShape(Rectangle())
                                    .onTapGesture { logEntry(entry) }
                                    .swipeActions(edge: .trailing) {
                                        Button {
                                            withAnimation { foodStore.toggleFavorite(entry) }
                                        } label: {
                                            Label(foodStore.isFavorite(entry) ? "Unfavorite" : "Favorite", systemImage: foodStore.isFavorite(entry) ? "heart.slash.fill" : "heart.fill")
                                        }
                                        .tint(AppColors.calorie)
                                    }
                            }
                        }
                    }

                case .frequent:
                    if frequentItems.isEmpty {
                        emptySection(
                            icon: isSearching ? "magnifyingglass" : "repeat",
                            message: isSearching ? String(localized: "No matching foods") : String(localized: "No foods logged yet")
                        )
                    } else {
                        Section {
                            ForEach(frequentItems) { group in
                                SavedMealRow(entry: group.template, isFavorite: foodStore.isFavorite(group.template), subtitle: String(localized: "\(group.count)× logged", comment: "How many times this food was logged."))
                                    .listRowBackground(AppColors.appCard)
                                    .contentShape(Rectangle())
                                    .onTapGesture { logEntry(group.template) }
                                    .swipeActions(edge: .trailing) {
                                        Button {
                                            withAnimation { foodStore.toggleFavorite(group.template) }
                                        } label: {
                                            Label(foodStore.isFavorite(group.template) ? "Unfavorite" : "Favorite", systemImage: foodStore.isFavorite(group.template) ? "heart.slash.fill" : "heart.fill")
                                        }
                                        .tint(AppColors.calorie)
                                    }
                            }
                        }
                    }

                case .favorites:
                    if favoriteItems.isEmpty {
                        emptySection(
                            icon: isSearching ? "magnifyingglass" : "heart",
                            message: isSearching ? String(localized: "No matching favorites") : String(localized: "No favorites yet\nSwipe left on any food to add it")
                        )
                    } else {
                        Section {
                            ForEach(favoriteItems) { entry in
                                SavedMealRow(entry: entry, isFavorite: true)
                                    .listRowBackground(AppColors.appCard)
                                    .contentShape(Rectangle())
                                    .onTapGesture { logEntry(entry) }
                                    .swipeActions(edge: .trailing) {
                                        Button(role: .destructive) {
                                            withAnimation { foodStore.toggleFavorite(entry) }
                                        } label: {
                                            Label("Remove", systemImage: "heart.slash.fill")
                                        }
                                    }
                            }
                            // Reorder is only meaningful on the unfiltered list — the
                            // ForEach indices we'd hand to moveFavorite are the
                            // filtered indices, which don't map back to favorites
                            // when a search is active.
                            .onMove(perform: isSearching ? nil : { from, to in
                                foodStore.moveFavorite(from: from, to: to)
                            })
                        }
                    }
                }
                if showsRepeatingFoods {
                    RepeatingFoodsSection(part: .hint, searchText: searchText)
                }
            }
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .headerProminence(.increased)
            .listSectionSpacing(AppLayout.cardSpacing)
            .contentMargins(.top, 8, for: .scrollContent)
            .navigationTitle(mode.title)
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $searchText, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("Search saved foods"))
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
                // Hide the EditButton while searching — drag-to-reorder writes
                // back to the unfiltered favorites list using the rendered row
                // indices, so a filtered list would reorder the wrong items.
                if mode == .favorites && !foodStore.favorites.isEmpty && !isSearching {
                    ToolbarItem(placement: .topBarTrailing) {
                        EditButton()
                    }
                }
            }
        }
    }

    private func logEntry(_ entry: FoodEntry) {
        let prepared = entry.duplicatedForLogging(at: logDate)
        dismiss()
        if let onReview {
            onReview(prepared)
        } else {
            foodStore.addEntry(prepared)
        }
    }

    private func emptySection(icon: String, message: String) -> some View {
        // The favourites text says what to do on its second line.
        let lines = message.split(separator: "\n", maxSplits: 1).map(String.init)
        return Section {
            AppEmptyState(systemImage: icon, title: lines[0], message: lines.count > 1 ? lines[1] : nil)
                .listRowBackground(AppColors.appCard)
        }
    }
}

// MARK: - Saved Meal Row

/// Home's food row, with a plus instead of the time.
private struct SavedMealRow: View {
    let entry: FoodEntry
    let isFavorite: Bool
    var subtitle: String? = nil
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @Environment(\.dynamicTypeSize) private var typeSize

    /// Side by side, or one below the other at the accessibility text sizes.
    private func line(_ spacing: CGFloat) -> AnyLayout {
        typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 0))
            : AnyLayout(HStackLayout(spacing: spacing))
    }

    var body: some View {
        HStack(alignment: typeSize.isAccessibilitySize ? .top : .center, spacing: DiaryRowLayout.spacing) {
            if !entry.thumbnailPhotoCandidates.isEmpty {
                FoodEntryThumbnailView(
                    photos: entry.thumbnailPhotoCandidates,
                    additionalCount: entry.listThumbnailAdditionalPhotoCount,
                    size: DiaryRowLayout.iconColumn,
                    showsAdditionalBadge: false
                )
            } else if let emoji = entry.emoji {
                Text(emoji)
                    .font(.system(size: 27))
                    .frame(width: DiaryRowLayout.iconColumn, height: DiaryRowLayout.iconColumn)
                    .background(Color.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            } else {
                Image(systemName: "fork.knife")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(AppColors.food)
                    .frame(width: DiaryRowLayout.iconColumn, height: DiaryRowLayout.iconColumn)
                    .background(AppColors.food.opacity(0.14), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text(entry.name)
                        .font(.system(.body, design: .rounded, weight: .medium))
                        .fixedSize(horizontal: false, vertical: true)
                    if isFavorite {
                        Image(systemName: "heart.fill")
                            .font(.caption2)
                            .foregroundStyle(AppColors.calorie)
                    }
                }

                line(6).callAsFunction {
                    Text(energyUnit.format(kcal: entry.calories))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .foregroundStyle(AppColors.calorie)

                    if let subtitle {
                        if !typeSize.isAccessibilitySize { Text("·").foregroundStyle(.tertiary) }
                        Text(subtitle)
                            .font(.system(.caption, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                }

                line(10).callAsFunction {
                    MacroAmount(label: String(localized: "P", comment: "Abbreviation for protein."), value: entry.protein)
                    MacroAmount(label: String(localized: "C", comment: "Abbreviation for carbs."), value: entry.carbs)
                    MacroAmount(label: String(localized: "F", comment: "Abbreviation for fat."), value: entry.fat)
                }
            }

            Spacer(minLength: 0)

            // Log button
            Image(systemName: "plus.circle.fill")
                .font(.title2)
                .foregroundStyle(AppColors.calorie)
        }
        .alignmentGuide(.listRowSeparatorLeading) { _ in DiaryRowLayout.textStart }
    }
}
