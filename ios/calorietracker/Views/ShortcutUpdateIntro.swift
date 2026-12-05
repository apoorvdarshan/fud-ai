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

    var body: some View {
        NavigationStack {
            List {
                if step == 0 {
                    Section {
                        Label("Home Shortcuts", systemImage: "camera.fill").font(.headline)
                        Text("shortcut_update_body", tableName: "ShortcutUpdate")
                        NavigationLink { AddMenuSettingsView() } label: { Label("+ Menu", systemImage: "slider.horizontal.3") }
                    }
                } else {
                    Section {
                        Button("Follow on X") { openURL(FudAILinks.x) }
                        Button("Follow on Instagram") { openURL(FudAILinks.instagram) }
                        Button("Join Discord") { openURL(FudAILinks.discord) }
                        NavigationLink { List { TipJarSettingsSection() } } label: { Label("Leave a Tip", systemImage: "heart") }
                    }
                }
            }
            .navigationTitle(step == 0 ? Text("Home Shortcuts") : Text("Community"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if step == 0 {
                    ToolbarItem(placement: .cancellationAction) { Button("Not now", action: finish) }
                    ToolbarItem(placement: .confirmationAction) { Button("Continue") { step = 1 } }
                } else {
                    ToolbarItem(placement: .confirmationAction) { Button("Done", action: finish) }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .interactiveDismissDisabled()
    }
}
