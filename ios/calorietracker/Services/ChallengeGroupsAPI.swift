import Foundation

extension WeeklyChallengeAPIClient {
    private struct GroupList: Decodable { let groups: [ChallengeGroup] }
    private struct GroupAnswer: Decodable { let group: ChallengeGroup }
    private struct NameBody: Encodable { let name: String }
    private struct CodeBody: Encodable { let code: String }

    func groups(token: String) async throws -> [ChallengeGroup] {
        var request = request(url: baseURL.appendingPathComponent("groups"), method: "GET", token: token)
        request.cachePolicy = .reloadIgnoringLocalCacheData
        return try await perform(request, response: GroupList.self).groups
    }

    func createGroup(name: String, token: String) async throws -> ChallengeGroup {
        try await send(path: "groups", method: "POST", token: token, body: NameBody(name: name), response: GroupAnswer.self).group
    }

    func previewGroup(code: String, token: String) async throws -> ChallengeGroupPreview {
        try await send(
            path: "groups/preview", method: "POST", token: token, body: CodeBody(code: code), response: ChallengeGroupPreview.self
        )
    }

    func joinGroup(code: String, token: String) async throws -> ChallengeGroup {
        try await send(path: "groups/join", method: "POST", token: token, body: CodeBody(code: code), response: GroupAnswer.self).group
    }

    func renameGroup(_ id: String, name: String, token: String) async throws -> ChallengeGroup {
        try await send(path: "groups/\(id)", method: "PATCH", token: token, body: NameBody(name: name), response: GroupAnswer.self).group
    }

    func replaceGroupCode(_ id: String, token: String) async throws -> ChallengeGroup {
        try await sendWithoutBody(path: "groups/\(id)/code", method: "POST", token: token, response: GroupAnswer.self).group
    }

    func deleteGroup(_ id: String, token: String) async throws {
        try await answer(to: request(url: baseURL.appendingPathComponent("groups/\(id)"), method: "DELETE", token: token))
    }

    /// Yourself is leaving, anyone else needs the owner.
    func removeGroupMember(_ participantID: String, from id: String, token: String) async throws {
        let url = baseURL.appendingPathComponent("groups/\(id)/members/\(participantID)")
        try await answer(to: request(url: url, method: "DELETE", token: token))
    }

    func groupLeaderboard(_ id: String, weekStart: String, token: String) async throws -> ChallengeGroupBoard {
        let url = baseURL.appendingPathComponent("groups/\(id)/leaderboard")
            .appending(queryItems: [URLQueryItem(name: "weekStart", value: weekStart)])
        var request = request(url: url, method: "GET", token: token)
        request.cachePolicy = .reloadIgnoringLocalCacheData
        return try await perform(request, response: ChallengeGroupBoard.self)
    }
}
