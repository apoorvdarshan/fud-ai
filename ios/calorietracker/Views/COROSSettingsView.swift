import AuthenticationServices
import SwiftUI

/// The COROS row in Settings › Health & Data.
struct COROSSettingsSection: View {
    @Environment(COROSConnection.self) private var coros: COROSConnection?

    var body: some View {
        if let coros {
            Section {
                NavigationLink {
                    COROSSettingsView(coros: coros)
                } label: {
                    SettingsValueRow(
                        title: "COROS", systemImage: "applewatch", color: AppColors.body,
                        value: coros.session.map { $0.ended ? String(localized: "Sign In Again", table: "COROS") : String(localized: "Connected", table: "COROS") }
                    )
                }
                .accessibilityIdentifier("settings.coros")
            } footer: {
                Text("Bring in workouts from your COROS watch.", tableName: "COROS")
            }
            .listRowBackground(AppColors.appCard)
        }
    }
}

/// Settings › Health & Data › COROS: connect an account, see when it last synced, or disconnect it.
struct COROSSettingsView: View {
    let coros: COROSConnection
    @State private var region = COROSRegion.suggested(for: Locale.current.region?.identifier)
    @State private var asksForConsent = false
    @State private var asksWhatToKeep = false
    /// COROS was asked a moment ago.
    @State private var isResting = false
    @Environment(\.webAuthenticationSession) private var browser

    var body: some View {
        let session = coros.session
        Form {
            if let session { connected(session) } else { connect }
        }
        .settingsList()
        .navigationTitle(Text(verbatim: "COROS"))
        .navigationBarTitleDisplayMode(.inline)
        .alert(Text("Connect your COROS account?", tableName: "COROS"), isPresented: $asksForConsent) {
            Button {
                Task {
                    await coros.connect(to: session?.region ?? region) { page throws(AISignInProblem) in
                        try await browser.signIn(at: page)
                    }
                }
            } label: { Text("Continue", tableName: "COROS") }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(verbatim: [
                String(localized: "Fud AI saves your workouts from the last 90 days, and new ones, on this phone: activity, date and time, length, distance and calories.", table: "COROS"),
                String(localized: "COROS’s page may list more than that. Fud AI only reads your workouts and never changes anything in COROS.", table: "COROS"),
            ].joined(separator: "\n\n"))
        }
        .alert(Text("Disconnect COROS?", tableName: "COROS"), isPresented: $asksWhatToKeep) {
            Button { coros.disconnect(keepingWorkouts: true) } label: { Text("Keep Workouts", tableName: "COROS") }
            Button(role: .destructive) { coros.disconnect(keepingWorkouts: false) } label: { Text("Remove Workouts", tableName: "COROS") }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Keep the COROS workouts already on this phone, or remove them too?", tableName: "COROS")
        }
        .task(id: coros.lastTry) {
            let wait = coros.manualWait
            isResting = wait > 0
            guard isResting, (try? await Task.sleep(for: .seconds(wait))) != nil else { return }
            isResting = false
        }
    }

    // MARK: - Not connected

    private var connect: some View {
        Section {
            SettingsMenuRow(
                title: String(localized: "Account region", table: "COROS"), systemImage: "globe", color: AppColors.body,
                selection: $region, options: [.us, .eu, .cn], label: name, identifier: "coros.region"
            )
            .disabled(coros.isConnecting)
            VStack(alignment: .leading, spacing: 12) {
                connectButton(Text("Connect COROS", tableName: "COROS"))
                problem
            }
            .padding(.vertical, 6)
        } footer: {
            Text("Bring in workouts from your COROS watch.", tableName: "COROS")
        }
        .listRowBackground(AppColors.appCard)
    }

    private func connectButton(_ title: Text) -> some View {
        Button { asksForConsent = true } label: {
            if coros.isConnecting { ProgressView().tint(AppColors.onCalorie).accessibilityLabel(title) } else { title }
        }
        .buttonStyle(AppPrimaryButtonStyle(isBusy: coros.isConnecting))
        .disabled(coros.isConnecting)
        .accessibilityIdentifier("coros.connect")
    }

    private func name(_ region: COROSRegion) -> String {
        switch region {
        case .us: String(localized: "United States and other regions", table: "COROS")
        case .eu: String(localized: "Europe", table: "COROS")
        case .cn: String(localized: "Mainland China", table: "COROS")
        }
    }

    @ViewBuilder
    private var problem: some View {
        switch coros.problem {
        case .offline: SettingsNotice(text: Text("Couldn’t reach COROS. Check your connection and try again.", tableName: "COROS"))
        case .unexpected: SettingsNotice(text: Text("COROS didn’t answer as expected. Your saved workouts are safe. Try again later.", tableName: "COROS"))
        case .signIn: SettingsNotice(text: Text("Couldn’t sign in to COROS. Check that the account region is right and try again.", tableName: "COROS"))
        case nil: EmptyView()
        }
    }

    // MARK: - Connected

    @ViewBuilder
    private func connected(_ session: COROSSession) -> some View {
        Section {
            if session.ended {
                VStack(alignment: .leading, spacing: 12) {
                    SettingsNotice(text: Text("Your COROS sign-in ended. Sign in again to get new workouts.", tableName: "COROS"))
                    connectButton(Text("Sign In Again", tableName: "COROS"))
                    problem
                }
                .padding(.vertical, 6)
            } else {
                status
                Button { coros.syncNow() } label: {
                    HStack(spacing: 12) {
                        Text("Sync Now", tableName: "COROS")
                            .frame(maxWidth: .infinity, alignment: .leading)
                        if coros.syncing != nil { ProgressView().tint(.secondary) }
                    }
                }
                .foregroundStyle(isBusy ? Color.secondary : AppColors.calorie)
                .disabled(isBusy)
                .accessibilityIdentifier("coros.sync")
            }
        } footer: {
            if !session.ended {
                Text("New workouts come in when you open Fud AI, at most once an hour. A workout that is also in Apple Health shows only once.", tableName: "COROS")
            }
        }
        .listRowBackground(AppColors.appCard)

        Section {
            Button(role: .destructive) {
                asksWhatToKeep = true
            } label: {
                Text("Disconnect", tableName: "COROS")
            }
            .disabled(coros.isConnecting)
            .accessibilityIdentifier("coros.disconnect")
        }
        .listRowBackground(AppColors.appCard)
    }

    private var isBusy: Bool { coros.syncing != nil || isResting }

    private var status: some View {
        VStack(alignment: .leading, spacing: 8) {
            SettingsRow(title: Text(verbatim: "COROS")) {
                Image(systemName: "applewatch").foregroundStyle(AppColors.body)
            } trailing: {
                AppStatusTag(text: String(localized: "Connected", table: "COROS"), systemImage: "checkmark.circle.fill")
            }
            if let synced = coros.lastSynced {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Last synced \(synced.formatted(date: .abbreviated, time: .shortened))", tableName: "COROS")
                    if !coros.hasWorkouts { Text("No COROS workouts in the last 90 days yet.", tableName: "COROS") }
                }
                .settingsDetail()
            }
            problem
        }
        .padding(.vertical, 6)
    }
}
