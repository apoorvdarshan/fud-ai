import AuthenticationServices
import SwiftUI

/// Sign In with OpenRouter or Hugging Face, above the field for a key, or "Signed in" with a way
/// out. Shows nothing for other providers.
struct AISignInRows: View {
    let provider: AIProvider
    var isAboveKeyField = true
    /// The saved key is another one now, or gone.
    var changed: () -> Void = {}

    var body: some View {
        if let target = AISignInProvider(provider) {
            Rows(target: target, isAboveKeyField: isAboveKeyField, changed: changed).id(target)
        }
    }

    private struct Rows: View {
        let target: AISignInProvider
        let isAboveKeyField: Bool
        let changed: () -> Void
        @State private var signIn = AISignIn.shared
        @State private var problem: AISignInProblem?
        @State private var asksToReplace = false
        /// The key's page on OpenRouter, after signing out there is left to do.
        @State private var leftKeyPage: URL?
        @Environment(\.webAuthenticationSession) private var browser
        @Environment(\.openURL) private var openURL

        var body: some View {
            VStack(alignment: .leading, spacing: 8) {
                if signIn.isSignedIn(target.ai) {
                    FlashAdaptiveStack {
                        AppStatusTag(text: String(localized: "Signed in", table: "AISignIn"), systemImage: "checkmark.circle.fill")
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Button(role: .destructive) {
                            Task {
                                leftKeyPage = await signIn.signOut(of: target)
                                problem = nil
                                changed()
                            }
                        } label: {
                            Text("Sign Out", tableName: "AISignIn")
                        }
                        .buttonStyle(SettingsPillButtonStyle())
                        .accessibilityIdentifier("ai.sign_out.\(target.rawValue)")
                    }
                } else {
                    Button {
                        if signIn.key(for: target.ai) == nil { start() } else { asksToReplace = true }
                    } label: {
                        HStack(spacing: 8) {
                            if signIn.working == target {
                                ProgressView()
                            } else {
                                AIProviderBrandIcon(provider: target.ai, size: 20)
                            }
                            Text("Sign In with \(target.name)", tableName: "AISignIn")
                        }
                    }
                    .buttonStyle(AppSecondaryButtonStyle())
                    .disabled(signIn.working != nil)
                    .accessibilityIdentifier("ai.sign_in.\(target.rawValue)")
                    if let problem { SettingsNotice(text: Text(verbatim: problem.message(target.name))) }
                    Group {
                        switch target {
                        case .openRouter:
                            Text("Uses your own OpenRouter account and credits. Some models are free.", tableName: "AISignIn")
                        case .huggingFace:
                            Text("Uses your own Hugging Face account. You need paid credits there. Pro includes a small amount each month.", tableName: "AISignIn")
                        }
                        if isAboveKeyField { Text("or paste a key", tableName: "AISignIn") }
                    }
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .alert(Text("Replace your saved key?", tableName: "AISignIn"), isPresented: $asksToReplace) {
                Button { start() } label: { Text("Replace", tableName: "AISignIn") }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("Signing in replaces the \(target.name) key you saved.", tableName: "AISignIn")
            }
            .alert(
                Text("Signed out", tableName: "AISignIn"),
                isPresented: Binding(get: { leftKeyPage != nil }, set: { if !$0 { leftKeyPage = nil } }),
                presenting: leftKeyPage
            ) { page in
                Button { openURL(page) } label: { Text("Open OpenRouter", tableName: "AISignIn") }
                Button("Done", role: .cancel) {}
            } message: { _ in
                Text("The key is off this phone, but it still exists in your OpenRouter account. You can delete it there.", tableName: "AISignIn")
            }
        }

        private func start() {
            problem = nil
            Task {
                problem = await signIn.signIn(with: target) { page throws(AISignInProblem) in
                    try await browser.signIn(at: page)
                }
                changed()
            }
        }
    }
}

extension WebAuthenticationSession {
    /// Opens `page` in the system's own browser window, so the password stays out of the app, and
    /// returns the `fudai://` link it ends on.
    func signIn(at page: URL) async throws(AISignInProblem) -> URL {
        do {
            return try await authenticate(using: page, callback: .customScheme("fudai"), additionalHeaderFields: [:])
        } catch let error as ASWebAuthenticationSessionError where error.code == .canceledLogin {
            throw .cancelled
        } catch {
            throw .failed
        }
    }
}

extension View {
    /// Asks before a pasted key takes the place of a sign-in.
    func replaceSignInAlert(for provider: AIProvider, isPresented: Binding<Bool>, replace: @escaping () -> Void) -> some View {
        alert(Text("Replace your sign-in?", tableName: "AISignIn"), isPresented: isPresented) {
            Button(action: replace) { Text("Replace", tableName: "AISignIn") }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Saving a key signs you out of \(provider.displayName) in Fud AI.", tableName: "AISignIn")
        }
    }
}
