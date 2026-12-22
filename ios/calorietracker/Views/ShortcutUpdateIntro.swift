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

    var body: some View {
        NavigationStack {
            List {
                if !showsAsks {
                    Section {
                        Label("Home Shortcuts", systemImage: "camera.fill").font(.headline)
                        Text("shortcut_update_body", tableName: "ShortcutUpdate")
                        NavigationLink { AddMenuSettingsView() } label: { Label("+ Menu", systemImage: "slider.horizontal.3") }
                    }
                } else {
                    Section {
                        if asks.contains(.follow) {
                            Button("Follow on X") { openURL(FudAILinks.x) }
                            Button("Follow on Instagram") { openURL(FudAILinks.instagram) }
                            Button("Join Discord") { openURL(FudAILinks.discord) }
                        }
                        if asks.contains(.support) {
                            NavigationLink { List { TipJarSettingsSection() } } label: { Label("Leave a Tip", systemImage: "heart") }
                        }
                    }
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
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
        .presentationDetents([.medium, .large])
        .interactiveDismissDisabled()
        .onChange(of: showsAsks, initial: true) { _, shown in
            if shown { asks.forEach { PostUpdatePrompts.markAsked($0) } }
        }
    }
}
