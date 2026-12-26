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

    /// What the list is asked for. A new search starts at the first page again.
    private struct Request: Equatable {
        var search = "" {
            didSet { if search != oldValue { limit = FoodHistory.Page.size } }
        }
        var limit = FoodHistory.Page.size
        var history: FoodHistory.ID?
    }

    @State private var request = Request()
    /// Recent and Frequent foods, prepared off the main thread. Favorites need neither of these.
    @State private var history: FoodHistory?
    /// The rows on screen, which stay until those for the next letter are ready.
    @State private var page: FoodHistory.Page?

    private var searchText: String { request.search }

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
                case .recent, .frequent:
                    if let page, page.rows.isEmpty {
                        emptySection(
                            icon: page.search.isEmpty ? (mode == .recent ? "clock" : "repeat") : "magnifyingglass",
                            message: page.search.isEmpty ? String(localized: "No foods logged yet") : String(localized: "No matching foods")
                        )
                    } else if let page {
                        Section {
                            ForEach(page.rows) { row in
                                historyRow(row)
                                    .onAppear {
                                        if page.isNearEnd(row) { request.limit = page.nextLimit }
                                    }
                            }
                        }
                    } else {
                        QuietProgressRow()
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
                if showsRepeatingFoods, mode == .favorites || page != nil {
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
            .modifier(StartsAtFirstFood(page: page))
            .task(id: foodStore.loggedRevision) { await loadHistory() }
            .task(id: request) { await loadPage() }
            .searchable(text: $request.search, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("Search saved foods"))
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

    private func loadHistory() async {
        guard mode != .favorites else { return }
        let entries = foodStore.entries
        let isRecent = mode == .recent
        let loaded = await Task.detached(priority: .userInitiated) {
            isRecent ? FoodHistory.recent(entries) : FoodHistory.frequent(entries)
        }.value
        guard !Task.isCancelled else { return }
        history = loaded
        request.history = loaded.id
    }

    /// Runs again for every letter, which cancels the search before it.
    private func loadPage() async {
        guard let history,
              let found = await history.page(matching: request.search, limit: request.limit),
              !Task.isCancelled else { return }
        page = found
    }

    private func historyRow(_ row: FoodHistory.Row) -> some View {
        let isFavorite = foodStore.isFavorite(row.entry)
        let subtitle = row.count.map { String(localized: "\($0)× logged", comment: "How many times this food was logged.") } ?? row.date
        return SavedMealRow(entry: row.entry, isFavorite: isFavorite, subtitle: subtitle)
            .listRowBackground(AppColors.appCard)
            .contentShape(Rectangle())
            .onTapGesture { logEntry(row.entry) }
            .swipeActions(edge: .trailing) {
                Button {
                    withAnimation { foodStore.toggleFavorite(row.entry) }
                } label: {
                    Label(isFavorite ? "Unfavorite" : "Favorite", systemImage: isFavorite ? "heart.slash.fill" : "heart.fill")
                }
                .tint(AppColors.calorie)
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

/// Results start at the newest food, however far down the list was before the search changed.
private struct StartsAtFirstFood: ViewModifier {
    let page: FoodHistory.Page?

    func body(content: Content) -> some View {
        ScrollViewReader { scroll in
            content.onChange(of: page?.search) { previous, _ in
                guard previous != nil, let first = page?.rows.first else { return }
                // `.bottom` leaves the top of the list as it is when the row already fits there.
                scroll.scrollTo(first.id, anchor: .bottom)
            }
        }
    }
}

/// Stays empty at first, so a list that is ready in a moment never flashes a spinner.
private struct QuietProgressRow: View {
    @State private var isSlow = false

    var body: some View {
        ProgressView()
            .opacity(isSlow ? 1 : 0)
            .frame(maxWidth: .infinity)
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
            .task {
                try? await Task.sleep(for: .milliseconds(400))
                isSlow = true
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
