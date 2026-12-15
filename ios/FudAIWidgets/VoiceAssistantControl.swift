import AppIntents
import SwiftUI
import WidgetKit

/// A Control Center (and Lock Screen) control that opens Fud AI straight into a
/// voice conversation. `TalkToFudAIIntent` is shared with the app target, which
/// runs it when the app opens. Its icon is the voice mascot picked in the app
/// (see `VoiceMascotControl`).
@available(iOS 18.0, *)
struct VoiceAssistantControl: ControlWidget {
    static let kind = VoiceMascotControl.kind

    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: Self.kind, provider: VoiceMascotControlProvider()) { mascot in
            ControlWidgetButton(action: TalkToFudAIIntent()) {
                Label {
                    Text("Talk to Fud AI")
                } icon: {
                    Self.icon(for: mascot)
                }
            }
        }
        .displayName("Talk to Fud AI")
        .description("Opens Fud AI straight into a voice conversation.")
    }

    private static func icon(for mascot: String) -> Image {
        let symbol = VoiceMascotControl.symbol(for: mascot)
        return symbol.isSystem ? Image(systemName: symbol.name) : Image(symbol.name)
    }
}

/// The mascot the app last copied into the App Group, or Brulee until it has. The
/// gallery preview shows the same, so the control looks there as it will once added.
@available(iOS 18.0, *)
nonisolated struct VoiceMascotControlProvider: ControlValueProvider {
    var previewValue: String { Self.mascot }

    func currentValue() async throws -> String { Self.mascot }

    private static var mascot: String {
        VoiceMascotControl.storedMascot() ?? VoiceMascotControl.defaultMascot
    }
}