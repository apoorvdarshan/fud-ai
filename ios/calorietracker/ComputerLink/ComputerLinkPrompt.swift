import UIKit

enum ComputerLinkAnswer {
    case allowed
    case declined
    /// Nobody tapped in time.
    case noAnswer
}

@MainActor
protocol ComputerLinkPrompting {
    func askToConnect(computer: String, code: String) async -> ComputerLinkAnswer
    func askToChange(computer: String, change: String, isDelete: Bool) async -> ComputerLinkAnswer
    /// Fud AI left the screen or the link was turned off.
    func dismiss()
}

/// Asks above whatever the app is showing, sheets included, so it has its own window.
@MainActor
final class ComputerLinkPrompt: ComputerLinkPrompting {
    static let waitTime: Duration = .seconds(45)

    private var window: UIWindow?
    private var waiting: CheckedContinuation<ComputerLinkAnswer, Never>?
    private var timer: Task<Void, Never>?

    func askToConnect(computer: String, code: String) async -> ComputerLinkAnswer {
        let shown = "\(code.prefix(3)) \(code.suffix(3))"
        return await ask(
            title: String(localized: "Allow \(computer) to use Fud AI?", table: "ComputerLink"),
            message: String(localized: "Your computer should show this code:", table: "ComputerLink") + "\n\n\(shown)\n\n"
                + String(localized: "It will be able to read and change everything in Fud AI. If the code is different, don't allow it.", table: "ComputerLink"),
            allowStyle: .default
        )
    }

    func askToChange(computer: String, change: String, isDelete: Bool) async -> ComputerLinkAnswer {
        await ask(
            title: String(localized: "\(computer) wants to make a change", table: "ComputerLink"),
            message: change, allowStyle: isDelete ? .destructive : .default
        )
    }

    func dismiss() {
        answer(.noAnswer)
    }

    private func ask(title: String, message: String, allowStyle: UIAlertAction.Style) async -> ComputerLinkAnswer {
        guard waiting == nil, let scene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene }).first(where: { $0.activationState != .background && $0.activationState != .unattached })
        else { return .noAnswer }
        let alert = UIAlertController(title: title, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: String(localized: "Don't Allow", table: "ComputerLink"), style: .cancel) { [weak self] _ in
            self?.answer(.declined)
        })
        alert.addAction(UIAlertAction(title: String(localized: "Allow", table: "ComputerLink"), style: allowStyle) { [weak self] _ in
            self?.answer(.allowed)
        })
        let window = UIWindow(windowScene: scene)
        window.windowLevel = .alert + 1
        window.rootViewController = UIViewController()
        window.isHidden = false
        self.window = window
        window.rootViewController?.present(alert, animated: true)
        AppHaptics.impact(.medium)
        return await withCheckedContinuation { continuation in
            waiting = continuation
            timer = Task { [weak self] in
                try? await Task.sleep(for: Self.waitTime)
                if !Task.isCancelled { self?.answer(.noAnswer) }
            }
        }
    }

    private func answer(_ answer: ComputerLinkAnswer) {
        guard let waiting else { return }
        self.waiting = nil
        timer?.cancel()
        let closing = window
        window = nil
        closing?.rootViewController?.dismiss(animated: false)
        closing?.isHidden = true
        waiting.resume(returning: answer)
    }
}
