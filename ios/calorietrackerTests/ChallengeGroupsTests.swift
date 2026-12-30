import Foundation
import Testing
@testable import calorietracker

@Suite("Challenge groups", .serialized)
@MainActor
struct ChallengeGroupsTests {
    // MARK: - Codes, links and names

    @Test func codesAcceptWhatPeopleTypeAndPaste() {
        for input in ["ABCDEFGHJK", "abcde-fghjk", " ABCDE FGHJK\n", "ABCDE–FGHJK", "\u{200E}ABCDE-FGHJK",
                      "https://www.fud-ai.app/join-challenge#ABCDEFGHJK",
                      "Join my group “Us” in Fud AI:\nhttps://www.fud-ai.app/join-challenge#ABCDEFGHJK\n\nOr enter this code: ABCDE-FGHJK"] {
            #expect(ChallengeGroupCode.normalized(input) == "ABCDEFGHJK", "\(input)")
        }
        for input in ["", "ABCDE", "ABCDEFGHJKM", "ABCDEFGHJ0", "ABCDEFGHJI", "ABCDEFGHJÄ", "https://example.com/#ABCDEFGHJK"] {
            #expect(ChallengeGroupCode.normalized(input) == nil, "\(input)")
        }
        #expect(ChallengeGroupCode.display("ABCDEFGHJK") == "ABCDE-FGHJK")
    }

    @Test func onlyGoodInviteLinksOpenTheJoinScreen() throws {
        func code(_ link: String) throws -> String? { ChallengeGroupCode.code(from: try #require(URL(string: link))) }
        #expect(try code("https://www.fud-ai.app/join-challenge#ABCDEFGHJK") == "ABCDEFGHJK")
        #expect(try code("https://fud-ai.app/join-challenge/#abcde-fghjk") == "ABCDEFGHJK")
        #expect(try code("fudai://join-challenge#ABCDEFGHJK") == "ABCDEFGHJK")
        #expect(try code("fudai://join-challenge") == "", "The website's button without a code: type one.")
        for link in [
            "fudai://join-challenge#ABC", "fudai://add-meal#ABCDEFGHJK",
            "https://www.fud-ai.app/join-challenge", "https://www.fud-ai.app/join-challenge#", "https://www.fud-ai.app/join-challenge#ABC",
            "https://www.fud-ai.app/join-challenge#ABCDEFGHJ0", "https://www.fud-ai.app/join-challenge?code=ABCDEFGHJK",
            "https://www.fud-ai.app/add-meal#ABCDEFGHJK", "https://example.com/join-challenge#ABCDEFGHJK",
            "http://www.fud-ai.app/join-challenge#ABCDEFGHJK",
        ] {
            #expect(try code(link) == nil, "\(link)")
        }
        #expect(!MealShare.handles(try #require(URL(string: "https://www.fud-ai.app/join-challenge#ABCDEFGHJK"))))
    }

    @Test func invitesCarryTheLinkAndTheCode() throws {
        let text = ChallengeGroupCode.inviteText(try group())
        #expect(text.contains("https://www.fud-ai.app/join-challenge#ABCDEFGHJK"))
        #expect(text.contains("ABCDE-FGHJK"))
        #expect(text.contains("Family"))
        #expect(!text.contains("%"))
    }

    @Test func groupNamesHaveOneToFortyCharacters() {
        #expect(ChallengeGroupName.validated("  Family \n") == "Family")
        #expect(ChallengeGroupName.validated("A") == "A")
        #expect(ChallengeGroupName.validated("   ") == nil)
        #expect(ChallengeGroupName.validated("Mum & Dad 💪") == "Mum & Dad 💪")
        #expect(ChallengeGroupName.validated(String(repeating: "a", count: 40)) != nil)
        #expect(ChallengeGroupName.validated(String(repeating: "a", count: 41)) == nil)
    }

    @Test func everyServerErrorHasItsOwnMessage() {
        let errors: [(String, Int, ChallengeGroupFailure)] = [
            ("group_not_found", 404, .groupNotFound), ("invalid_code", 404, .invalidCode), ("group_full", 409, .groupFull),
            ("too_many_groups", 409, .tooManyGroups), ("not_group_owner", 403, .notOwner), ("member_not_found", 404, .memberNotFound),
            ("unauthorized", 401, .signedOut), ("rate_limited", 429, .tooManyRequests), ("internal_error", 500, .other),
        ]
        var messages: Set<String> = []
        for (code, status, expected) in errors {
            let failure = ChallengeGroupFailure(WeeklyChallengeAPIError.server(statusCode: status, code: code, message: nil))
            #expect(failure == expected)
            messages.insert(failure.message ?? "")
        }
        #expect(messages.count == errors.count && !messages.contains(""))
        let refused = WeeklyChallengeAPIError.server(statusCode: 400, code: "validation_error", message: nil)
        #expect(ChallengeGroupFailure(refused, rejected: .invalidName) == .invalidName)
        #expect(ChallengeGroupFailure(WeeklyChallengeAPIError.transport(URLError(.timedOut))) == .offline)
        #expect(ChallengeGroupFailure(CancellationError()).message == nil)
    }

    // MARK: - The list and the leaderboard

    @Test func listAndLeaderboardAreKeptForOffline() async throws {
        let phone = Phone()
        Stub.answers["GET groups"] = .json(#"{"groups":[\#(Self.groupJSON)]}"#)
        Stub.answers["GET groups/g1/leaderboard"] = .json(Self.boardJSON)
        #expect(await phone.store.groups.refresh(week: "2026-12-28") == nil)
        #expect(await phone.store.groups.loadBoard("g1", weekStart: "2026-12-28") == nil)
        #expect(Stub.requests.last?.url?.query == "weekStart=2026-12-28")
        #expect(Stub.requests.allSatisfy { $0.value(forHTTPHeaderField: "Authorization") == "Bearer token" })
        let members = try #require(phone.store.groups.board("g1", weekStart: "2026-12-28")).members
        #expect(members.map(\.rank) == [1, nil])
        #expect(members[0].points.total == 412)

        // The next launch, without a connection.
        Stub.answers = [:]
        let later = phone.relaunched()
        #expect(later.groups.groups?.map(\.name) == ["Family"])
        #expect(await later.groups.refresh(week: "2026-12-28") == .offline)
        #expect(later.groups.isOffline)
        #expect(later.groups.board("g1", weekStart: "2026-12-28")?.members.count == 2)
        // Monday: last week's place isn't this week's.
        let saved = try #require(later.groups.group("g1"))
        #expect(later.groups.place(in: saved, week: "2026-12-28") == 2)
        #expect(later.groups.place(in: saved, week: "2027-01-04") == nil)
    }

    @Test func unreadableSavedGroupsAreLoadedAgain() {
        let phone = Phone()
        phone.defaults.set(Data("{}".utf8), forKey: ChallengeGroupsStore.cacheKey)
        #expect(phone.relaunched().groups.groups == nil)
    }

    @Test func createJoinRenameAndNewCode() async throws {
        let phone = Phone(), groups = phone.store.groups
        Stub.answers["POST groups"] = .json(#"{"group":\#(Self.groupJSON)}"#, status: 201)
        #expect(try await groups.create(name: "Family", week: "2026-12-28").get().id == "g1")
        #expect(Stub.body == ["name": "Family"])

        Stub.answers["POST groups/preview"] = .json(#"{"name":"Gym","memberCount":4,"alreadyMember":false}"#)
        #expect(try await groups.preview(code: "ABCDEFGHJK").get() == .init(name: "Gym", memberCount: 4, alreadyMember: false))
        #expect(Stub.body == ["code": "ABCDEFGHJK"])
        #expect(groups.groups?.count == 1, "Looking at a group doesn't join it.")

        // Joining twice gives the same answer and one row.
        Stub.answers["POST groups/join"] = .json(#"{"group":\#(Self.groupJSON)}"#)
        _ = await groups.join(code: "ABCDEFGHJK", week: "2026-12-28")
        #expect(groups.groups?.count == 1)

        Stub.answers["PATCH groups/g1"] = .json(#"{"group":\#(Self.groupJSON.replacingOccurrences(of: "Family", with: "Us"))}"#)
        #expect(await groups.rename("g1", to: "Us") == nil)
        #expect(groups.group("g1")?.name == "Us")

        Stub.answers["POST groups/g1/code"] = .json(#"{"group":\#(Self.groupJSON.replacingOccurrences(of: "ABCDEFGHJK", with: "23456MNPQR"))}"#)
        #expect(await groups.replaceCode("g1") == nil)
        #expect(groups.group("g1")?.code == "23456MNPQR")

        Stub.answers["POST groups/join"] = .json(#"{"error":{"code":"group_full","message":""}}"#, status: 409)
        #expect(await groups.join(code: "ABCDEFGHJK", week: "2026-12-28") == .failure(.groupFull))
        Stub.answers["PATCH groups/g1"] = .json(#"{"error":{"code":"validation_error","message":""}}"#, status: 400)
        #expect(await groups.rename("g1", to: "admin") == .invalidName)
    }

    @Test func leavingUsesTheServersOwnMarkAndForgetsTheGroup() async {
        let phone = await Phone().withGroup()
        // A profile saved from somewhere else must not decide who leaves.
        Stub.answers["DELETE groups/g1/members/me"] = .empty
        #expect(await phone.store.groups.leave("g1") == nil)
        #expect(phone.store.groups.groups == [])
        #expect(phone.store.groups.board("g1", weekStart: "2026-12-28") == nil)
        #expect(phone.store.isJoined, "The challenge itself stays.")
    }

    @Test func removingDeletingAndGroupsThatAreGone() async {
        let phone = await Phone().withGroup(), groups = phone.store.groups
        let friend = groups.board("g1", weekStart: "2026-12-28")!.members[1]
        Stub.answers["DELETE groups/g1/members/friend"] = .json(#"{"error":{"code":"not_group_owner","message":""}}"#, status: 403)
        #expect(await groups.remove(friend, from: "g1") == .notOwner)
        #expect(groups.board("g1", weekStart: "2026-12-28")?.members.count == 2)
        Stub.answers["DELETE groups/g1/members/friend"] = .empty
        #expect(await groups.remove(friend, from: "g1") == nil)
        #expect(groups.board("g1", weekStart: "2026-12-28")?.members.map(\.id) == ["me"])
        #expect(groups.group("g1")?.memberCount == 1)

        Stub.answers["DELETE groups/g1"] = .json(#"{"error":{"code":"group_not_found","message":""}}"#, status: 404)
        #expect(await groups.delete("g1") == nil, "Already gone is what was asked for.")
        #expect(groups.groups == [])

        let other = await Phone().withGroup()
        Stub.answers["GET groups/g1/leaderboard"] = .json(#"{"error":{"code":"group_not_found","message":""}}"#, status: 404)
        #expect(await other.store.groups.loadBoard("g1", weekStart: "2026-12-28") == .groupNotFound)
        #expect(other.store.groups.group("g1") == nil)
    }

    // MARK: - Profile

    @Test func deletingTheProfileClearsTheGroups() async {
        let phone = await Phone().withGroup()
        Stub.answers["DELETE profile"] = .json(#"{"deleted":true}"#)
        #expect(await phone.store.leaveAndDeleteRemoteData())
        #expect(phone.store.groups.groups == nil)
        #expect(phone.defaults.data(forKey: ChallengeGroupsStore.cacheKey) == nil)

        let expired = await Phone().withGroup()
        Stub.answers["GET groups"] = .json(#"{"error":{"code":"unauthorized","message":""}}"#, status: 401)
        #expect(await expired.store.groups.refresh(week: "2026-12-28") == .signedOut)
        #expect(!expired.store.isJoined)
        #expect(expired.store.groups.groups == nil)
    }

    @Test func signUpSendsTheChoiceAndPointsReachTheServerWithoutThePublicBoard() async throws {
        let phone = Phone(joined: false)
        let score = WeeklyChallengeScore(
            weekStart: "2026-12-28", activityDays: 1, nutritionDays: 0, consistencyDays: 1, hydrationDays: 0, activityKcal: 100,
            points: .init(activity: 25, nutrition: 0, consistency: 20, hydration: 0)
        )
        let empty = WeeklyChallengeScore(weekStart: "2026-12-21", activityDays: 0, nutritionDays: 0, consistencyDays: 0, hydrationDays: 0, activityKcal: 0)
        Stub.answers["POST profile"] = .json(#"{"participantId":"me","bearerToken":"token","profile":\#(Self.profileJSON(isPublic: false))}"#)
        let input = WeeklyChallengeProfileInput(displayName: "Asha", socialPlatform: nil, socialHandle: nil, publicLeaderboard: false)
        #expect(await phone.store.join(input: input, acceptedRules: true, eligibilityAccepted: true, score: empty, category: .overall))
        let sent = try #require(Stub.requests.first { $0.httpMethod == "POST" }.flatMap(Stub.object))
        #expect(sent["publicLeaderboard"] as? Bool == false)
        #expect(phone.store.publicProfile?.isPublic == false)
        #expect(phone.relaunched().publicProfile?.isPublic == false)

        Stub.reset()
        let answer = #"{"score":{"weekStart":"2026-12-28","overallPoints":2,"activityDays":1,"nutritionDays":0,"consistencyDays":1,"hydrationDays":0,"activityKcal":100}}"#
        Stub.answers["PUT weekly-score"] = .json(answer)
        await phone.store.upload(thisWeek: score, lastWeek: empty)
        await phone.store.upload(thisWeek: score, lastWeek: empty)
        #expect(Stub.requests.map { $0.url?.lastPathComponent } == ["weekly-score"], "Once, and no public leaderboard.")

        Stub.answers["PATCH profile"] = .json(#"{"profile":\#(Self.profileJSON(isPublic: true))}"#)
        #expect(await phone.store.showOnPublicLeaderboard())
        #expect(try #require(Stub.requests.last.flatMap(Stub.object)).keys.sorted() == ["publicLeaderboard"])
        #expect(phone.store.publicProfile?.isPublic == true)
    }

    @Test func profilesFromBeforeGroupsArePublic() throws {
        let saved = Data(#"{"participantId":"p","displayName":"Asha"}"#.utf8)
        #expect(try JSONDecoder().decode(WeeklyChallengePublicProfile.self, from: saved).isPublic)
    }

    /// The sign-in is in this phone's Keychain. A backup from before joining used to remove whose it is,
    /// and the next launch then dropped the sign-in, leaving the groups without a way back.
    @Test func restoringABackupKeepsThisPhonesProfileAndGroups() async {
        let phone = await Phone().withGroup()
        let backup = CloudBackupService(defaults: phone.defaults)
        let values = backup.snapshotValues()
        #expect(values[ChallengeGroupsStore.cacheKey] == nil)
        #expect(values.values.allSatisfy { $0.s != "token" })
        // From before joining, and from another phone's profile by an older app version.
        for restored in [[:], [WeeklyChallengeStore.participantIDKey: CloudBackupValue.string("someone-else")]] {
            backup.applyValues(restored)
            let later = phone.relaunched()
            #expect(later.isJoined)
            #expect(later.participantID == "me")
            #expect(later.groups.groups?.count == 1)
        }
    }

    // MARK: - Fixtures

    private static let groupJSON = #"{"groupId":"g1","name":"Family","code":"ABCDEFGHJK","memberCount":2,"isOwner":true,"joinedAt":"2026-12-30T18:00:00.000Z","viewerRank":2}"#
    private static let boardJSON = #"{"group":\#(groupJSON),"weekStart":"2026-12-28","updatedAt":"2026-12-30T18:00:00.000Z","members":["#
        + #"{"participantId":"me","displayName":"Asha","isViewer":true,"isOwner":true,"rank":1,"totalPoints":412,"points":{"activity":100,"nutrition":160,"consistency":80,"hydration":72},"days":{"activity":4,"nutrition":4,"consistency":4,"hydration":5}},"#
        + #"{"participantId":"friend","displayName":"Ben","isViewer":false,"isOwner":false,"rank":null,"totalPoints":0,"points":{"activity":0,"nutrition":0,"consistency":0,"hydration":0},"days":{"activity":0,"nutrition":0,"consistency":0,"hydration":0}}]}"#

    private static func profileJSON(isPublic: Bool) -> String {
        #"{"participantId":"me","displayName":"Asha","socialPlatform":null,"socialHandle":null,"createdAt":null,"updatedAt":null,"publicLeaderboard":\#(isPublic)}"#
    }

    private func group() throws -> ChallengeGroup {
        try JSONDecoder().decode(ChallengeGroup.self, from: Data(Self.groupJSON.utf8))
    }

    /// A phone with its own settings and Keychain, talking to the stub.
    @MainActor private final class Phone {
        let defaults: UserDefaults
        private var secrets: [String: String] = [:]
        private(set) var store: WeeklyChallengeStore!

        init(joined: Bool = true) {
            let suite = "ChallengeGroupsTests.\(UUID().uuidString)"
            defaults = UserDefaults(suiteName: suite)!
            Stub.reset()
            if joined {
                defaults.set("me", forKey: WeeklyChallengeStore.participantIDKey)
                secrets[WeeklyChallengeStore.tokenKey] = "token"
            }
            store = relaunched()
        }

        func relaunched() -> WeeklyChallengeStore {
            WeeklyChallengeStore(
                defaults: defaults, api: WeeklyChallengeAPIClient(transport: { try await Stub.session.data(for: $0) }),
                vault: WeeklyChallengeVault(
                    load: { self.secrets[$0] }, save: { self.secrets[$0] = $1 }, delete: { self.secrets[$0] = nil }
                )
            )
        }

        func withGroup() async -> Phone {
            Stub.answers["GET groups"] = .json(#"{"groups":[\#(ChallengeGroupsTests.groupJSON)]}"#)
            Stub.answers["GET groups/g1/leaderboard"] = .json(ChallengeGroupsTests.boardJSON)
            await store.groups.refresh(week: "2026-12-28")
            await store.groups.loadBoard("g1", weekStart: "2026-12-28")
            return self
        }
    }
}

/// Answers the challenge API on the device. A request without an answer fails like a lost connection.
private final class Stub: URLProtocol, @unchecked Sendable {
    struct Answer {
        let status: Int
        let body: String
        static func json(_ body: String, status: Int = 200) -> Answer { Answer(status: status, body: body) }
        static let empty = Answer(status: 204, body: "")
    }

    nonisolated(unsafe) static var answers: [String: Answer] = [:]
    nonisolated(unsafe) static var requests: [URLRequest] = []

    static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [Stub.self]
        return URLSession(configuration: configuration)
    }()

    static func reset() {
        answers = [:]
        requests = []
    }

    static func object(_ request: URLRequest) -> [String: Any]? {
        request.httpBody.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }
    }

    static var body: [String: String]? { requests.last.flatMap(object) as? [String: String] }

    nonisolated override init(request: URLRequest, cachedResponse: CachedURLResponse?, client: (any URLProtocolClient)?) {
        super.init(request: request, cachedResponse: cachedResponse, client: client)
    }

    nonisolated override class func canInit(with request: URLRequest) -> Bool { true }
    nonisolated override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    nonisolated override func stopLoading() {}

    nonisolated override func startLoading() {
        // The body arrives as a stream here.
        var seen = request
        if seen.httpBody == nil, let stream = request.httpBodyStream {
            stream.open()
            var data = Data(), buffer = [UInt8](repeating: 0, count: 4_096)
            while case let count = stream.read(&buffer, maxLength: buffer.count), count > 0 { data.append(contentsOf: buffer[..<count]) }
            stream.close()
            seen.httpBody = data
        }
        Self.requests.append(seen)
        let path = request.url!.path.replacingOccurrences(of: "/api/challenge/v1/", with: "")
        guard let answer = Self.answers["\(request.httpMethod ?? "") \(path)"] else {
            client?.urlProtocol(self, didFailWithError: URLError(.notConnectedToInternet))
            return
        }
        let response = HTTPURLResponse(url: request.url!, statusCode: answer.status, httpVersion: nil, headerFields: nil)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(answer.body.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }
}
