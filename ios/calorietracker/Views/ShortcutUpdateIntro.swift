import SwiftUI

extension Notification.Name {
    /// Posted by a launch that has somewhere to go (a Home shortcut, a shared photo
    /// or meal). The one-time introductions step aside and wait for a later launch.
    static let deferShortcutIntro = Notification.Name("FudAI.deferShortcutIntro")
}

struct ShortcutUpdateIntro: View {
    @Binding var step: Int
    let finish: () -> Void
    @Environment(\.openURL) private var openURL
    /// What other popups had already asked when this one opened.
    @State private var askedBefore = PostUpdatePrompts.asked()
    /// The follow and tip page. Kept apart from `step`, which finishing sets to 2 while the
    /// sheet is still closing.
    @State private var showsAsks: Bool
    /// The measured rows of each page, by `showsAsks`.
    @State private var rowHeights: [Bool: [String: CGFloat]] = [:]
    /// The + Menu settings or the tips are open on top; they get the full height.
    @State private var showsSubpage = false

    init(step: Binding<Int>, finish: @escaping () -> Void) {
        _step = step
        self.finish = finish
        _showsAsks = State(initialValue: step.wrappedValue == 1)
    }

    private var hasAsksPage: Bool { PostUpdatePrompts.settledShortcutStep(1, asked: askedBefore) == 1 }
    private var asks: Set<UpdateAsk> { Set(UpdateAsk.allCases).subtracting(askedBefore) }

    private var title: Text {
        if !showsAsks { return Text("Home Shortcuts") }
        return asks.contains(.follow) ? Text("Community") : Text("Support Fud AI")
    }

    /// As tall as its rows (each has 8 of padding); the rest is for the bar and the margins.
    /// Large text makes the sheet grow up to the screen, then scroll.
    private var detents: Set<PresentationDetent> {
        if showsSubpage { return [.large] }
        guard let rows = rowHeights[showsAsks] ?? rowHeights[!showsAsks] else { return [.medium] }
        return [.height(rows.values.reduce(95) { $0 + $1 + 8 })]
    }

    private func measured(_ row: String, _ content: some View) -> some View {
        let page = showsAsks
        return content.onGeometryChange(for: CGFloat.self) { $0.size.height } action: {
            rowHeights[page, default: [:]][row] = $0
        }
    }

    private func linkRow(_ title: String, systemImage: String, url: URL) -> some View {
        measured(title, Button { openURL(url) } label: {
            AppRow(systemImage: systemImage, title: title) {
                Image(systemName: "arrow.up.right")
                    .font(.system(.footnote, weight: .semibold))
                    .foregroundStyle(.tertiary)
                    .accessibilityHidden(true)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain))
    }

    var body: some View {
        NavigationStack {
            List {
                if !showsAsks {
                    Section {
                        measured("text", HStack(alignment: .top, spacing: 12) {
                            AppIconTile("camera.fill")
                            Text("shortcut_update_body", tableName: "ShortcutUpdate")
                                .font(.system(.subheadline, design: .rounded))
                                .foregroundStyle(.secondary)
                        }
                        .padding(.vertical, 8))
                        NavigationLink { AddMenuSettingsView().onAppear { showsSubpage = true } } label: {
                            measured("menu", AppRow(systemImage: "slider.horizontal.3", title: String(localized: "+ Menu")))
                        }
                    }
                    .listRowBackground(AppColors.appCard)
                    .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                } else {
                    Section {
                        if asks.contains(.follow) {
                            linkRow(String(localized: "Follow on X"), systemImage: "at", url: FudAILinks.x)
                            linkRow(String(localized: "Follow on Instagram"), systemImage: "camera.fill", url: FudAILinks.instagram)
                            linkRow(String(localized: "Join Discord"), systemImage: "bubble.left.and.bubble.right.fill", url: FudAILinks.discord)
                        }
                        if asks.contains(.support) {
                            NavigationLink {
                                List { TipJarSettingsSection() }
                                    .scrollContentBackground(.hidden)
                                    .background(AppColors.appBackground)
                                    .onAppear { showsSubpage = true }
                            } label: {
                                measured("tip", AppRow(systemImage: "heart.fill", title: String(localized: "Leave a Tip")))
                            }
                        }
                    }
                    .listRowBackground(AppColors.appCard)
                    .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                }
            }
            .onAppear { showsSubpage = false }
            .contentMargins(.top, 8, for: .scrollContent)
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                // Two lines when the words between the buttons are longer, as in German.
                ToolbarItem(placement: .principal) {
                    title
                        .font(.headline)
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                        .minimumScaleFactor(0.75)
                        // The bar offers one line of height; without this the second line is cut.
                        .fixedSize(horizontal: false, vertical: true)
                        .dynamicTypeSize(...DynamicTypeSize.xLarge)
                        .accessibilityAddTraits(.isHeader)
                }
                if !showsAsks, hasAsksPage {
                    ToolbarItem(placement: .cancellationAction) { Button("Not now", action: finish) }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Continue") {
                            step = 1
                            showsAsks = true
                        }
                    }
                } else {
                    ToolbarItem(placement: .confirmationAction) { Button("Done", action: finish) }
                }
            }
        }
        .presentationDetents(detents)
        .interactiveDismissDisabled()
        .onChange(of: showsAsks, initial: true) { _, shown in
            if shown { asks.forEach { PostUpdatePrompts.markAsked($0) } }
        }
    }
}
