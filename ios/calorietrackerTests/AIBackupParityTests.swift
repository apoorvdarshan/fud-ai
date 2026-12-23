import Foundation
import Testing
@testable import calorietracker

/// shared/ai-backups/examples.json, for the rules in its README.
@MainActor
struct AIBackupParityTests {
    private func rows(_ key: String) throws -> [SharedExample] {
        let rows = try SharedExample.load("ai-backups")[key].list
        try #require(!rows.isEmpty, "no \(key)")
        return rows
    }

    private func name(_ row: SharedExample) -> Comment { Comment(rawValue: row["name"].string ?? "\(row.value ?? "")") }

    private func backup(_ row: SharedExample) -> AIBackup {
        AIBackup(provider: row[0].string!, model: row[1].string!, server: row[2].string!)
    }

    @Test func plansMatchSharedExamples() throws {
        for row in try rows("plans") {
            func candidate(_ model: SharedExample) -> AIBackupPlan.Candidate {
                let provider = model[0].string!
                let onPhone = row["notHere"].strings.contains(provider)
                return .init(
                    provider: provider, model: model[1].string!, server: model[2].string!,
                    isKnown: !row["unknown"].strings.contains(provider), hasKey: !row["noKey"].strings.contains(provider),
                    runsHere: !onPhone, needsServer: !onPhone, photoLimit: row["limits"][provider].int
                )
            }
            let primary = candidate(row.primary), backups = row.backups.list.map(candidate), photos = row.photos.int!
            let skips = AIBackupPlan.skips(primary: primary, backups: backups, photos: photos)
            #expect(skips.map { $0?.rawValue } == row.skipped.list.map(\.string), name(row))
            #expect(AIBackupPlan.tries(primary: primary, backups: backups, photos: photos) == row.tries.list.compactMap(\.int), name(row))
        }
        for row in try rows("photoLimits") {
            #expect(AIBackupPlan.photoLimit(primary: row.primary.int, backups: row.backups.list.map(\.int)) == row.limit.int, name(row))
        }
    }

    @Test func retriesMatchSharedExamples() throws {
        for row in try rows("retries") {
            let nanoseconds = { (milliseconds: Int) in UInt64(milliseconds) * 1_000_000 }
            let wait = AIBackupPlan.$moreLeft.withValue(row.moreLeft.bool!) {
                AIBackupPlan.retryWait(
                    status: row.status.int!, attempt: row.attempt.int!, waits: row.waits.list.compactMap(\.int).map(nanoseconds)
                )
            }
            #expect(wait == row.wait.int.map(nanoseconds), name(row))
        }
    }

    @Test func runsMatchSharedExamples() async throws {
        struct Failure: Error {}
        struct UnreadablePhoto: Error {}
        for row in try rows("runs") {
            let answers = row.answers.strings
            var tried = 0
            var moreLeft: [Bool] = []
            var result: String
            do {
                result = try await AIBackupPlan.run(answers, stops: { $0 is UnreadablePhoto }) { index, answer in
                    #expect(index == tried, name(row))
                    tried += 1
                    moreLeft.append(AIBackupPlan.moreLeft)
                    switch answer {
                    case "good": return answer
                    case "cancel": throw CancellationError()
                    case "photo": throw UnreadablePhoto()
                    default: throw Failure()
                    }
                }
            } catch let error as AIBackupPlan.AllFailed {
                result = "failed"
                #expect(error.errors.count == answers.count, name(row))
            } catch {
                result = error is CancellationError ? "cancelled" : "photo"
            }
            #expect(result == row.result.string, name(row))
            #expect(tried == row.tried.int, name(row))
            #expect(moreLeft == (0..<tried).map { $0 < answers.count - 1 }, name(row))
        }
        for row in try rows("reasons") {
            #expect(AIBackupPlan.reasonToShow(vague: row.vague.list.map { $0.bool! }, primaryIsOnPhone: row.onPhone.bool!) == row.shown.int, name(row))
        }
    }

    /// A request that ignored the cancel and failed some other way must not start the next backup.
    @Test func cancelStopsEvenWhenTheRequestFailsDifferently() async {
        struct Failure: Error {}
        let task = Task {
            var tried = 0
            do {
                _ = try await AIBackupPlan.run([1, 2, 3]) { _, _ -> Int in
                    tried += 1
                    try? await Task.sleep(for: .seconds(30))
                    throw Failure()
                }
            } catch { return (tried, error is CancellationError) }
            return (tried, false)
        }
        task.cancel()
        let (tried, cancelled) = await task.value
        #expect(tried == 1)
        #expect(cancelled)
    }

    @Test func savedListsMatchSharedExamples() throws {
        for row in try rows("saved") {
            let list = AIBackupList.decode(row.text.string)
            #expect(list == (row["list"].isNull ? nil : row["list"].list.map(backup)), name(row))
            if let list { #expect(AIBackupList.decode(AIBackupList.encode(list)) == list, name(row)) }
        }
        let ids = ["gemini": AIProvider.gemini.rawValue]
        for row in try rows("moves") {
            let list = AIBackupList.moved(
                isOn: row.on.bool!, provider: row.provider.string.map { ids[$0] ?? $0 }, model: row.model.string,
                server: row.server.string, sharedServer: row.sharedServer.string
            )
            #expect(list == row["list"].list.map(backup).map {
                AIBackup(provider: ids[$0.provider] ?? $0.provider, model: $0.model, server: $0.server)
            }, name(row))
        }
        for row in try rows("cleaned") {
            let list = AIBackupList.cleaned(row["list"].list.map(backup)) { entry in
                guard !row.remove.strings.contains(entry.provider) else { return nil }
                return AIBackup(provider: entry.provider, model: row.replace[entry.model].string ?? entry.model, server: entry.server)
            }
            #expect(list == row.result.list.map(backup), name(row))
        }
        for row in try rows("orders") {
            func entries(_ key: String) -> [AIBackup] { row[key].strings.map { AIBackup(provider: $0, model: "") } }
            let list = AIBackupList.replacingShown(in: entries("list"), with: entries("shown")) { row.unknown.strings.contains($0.provider) }
            #expect(list == entries("result"), name(row))
        }
    }

    @Test func textMatchesSharedExamples() throws {
        for row in try rows("texts") {
            let suite = "AIBackupParityTests-\(UUID().uuidString)"
            let defaults = try #require(UserDefaults(suiteName: suite))
            defer { defaults.removePersistentDomain(forName: suite) }
            defaults.set(row.ownMain.bool!, forKey: "separateTextProviderEnabled")
            defaults.set(row.ownBackup.bool!, forKey: "textAIFallbackEnabled")
            if row.savedList.bool! { defaults.set("[]", forKey: "textAIBackups") }
            #expect(AIProviderSettings.textUsesPhotoModels(in: defaults) == row.same.bool, name(row))
            AIProviderSettings.moveBackupsToListsIfNeeded(defaults: defaults)
            #expect(AIProviderSettings.textUsesPhotoModels(in: defaults) == row.same.bool, name(row))
        }
    }

    @Test func limitsMatchSharedExamples() throws {
        for row in try rows("limits") {
            let kind = try #require(AIErrorKind(rawValue: "ai.error." + row.reason.string!))
            let comment = Comment(rawValue: "\(row.value ?? "")")
            for (group, target) in [(AIModelGroup.photos, SettingsTarget.photoBackups), (.text, .textBackups)] {
                let help = AILimitHelp.ways(
                    for: GeminiService.AnalysisError.requestFailed(kind), group: group,
                    isHosted: row.hosted.bool!, hasPlan: row.plan.bool!, canBuyPlans: row.canBuy.bool!
                )
                let offers = help.map { ["backup"] + ($0.hosted.map { [$0 == .plans ? "plans" : "access"] } ?? []) }
                #expect(offers ?? [] == row.offers.strings, comment)
                #expect(help == nil || help?.target == target, comment)
            }
        }
    }
}
