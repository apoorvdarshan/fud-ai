import Foundation

/// The requests to COROS, straight from the phone.
struct COROSClient {
    static let limit = 200

    var now: () -> Date = Date.init
    /// Sends a request and gives back the body and status code. Tests answer it themselves.
    var send: (URLRequest) async throws -> (Data, Int) = AISignInClient.sendOverNetwork

    // MARK: - Signing in

    /// The app's `client_id` with COROS. Asking again gives the same one.
    func register(in region: COROSRegion) async throws(AISignInProblem) -> String {
        struct Body: Encodable {
            let client_name = "Fud AI"
            let redirect_uris = [COROSSignInAttempt.returnURL]
            let grant_types = ["authorization_code", "refresh_token"]
            let response_types = ["code"]
            let scope = COROSSignInAttempt.scope
            let token_endpoint_auth_method = "none"
        }
        struct Reply: Decodable { let client_id: String }
        var request = request(region, "/connect/register", type: "application/json")
        request.httpBody = try? JSONEncoder().encode(Body())
        let (data, status) = try await post(request)
        guard (200..<300).contains(status),
              let id = (try? JSONDecoder().decode(Reply.self, from: data))?.client_id, !id.isEmpty else { throw .failed }
        return id
    }

    func session(for attempt: COROSSignInAttempt, code: String) async throws(AISignInProblem) -> COROSSession {
        let (data, status) = try await post(form(attempt.region, "/oauth2/token", [
            "grant_type": "authorization_code",
            "client_id": attempt.clientID,
            "code": code,
            "redirect_uri": COROSSignInAttempt.returnURL,
            "code_verifier": attempt.verifier,
            "resource": attempt.region.host + "/mcp",
        ]))
        guard (200..<300).contains(status),
              let session = session(from: data, region: attempt.region, clientID: attempt.clientID) else { throw .failed }
        return session
    }

    /// Throws `.expired` only when COROS says this sign-in is over; anything else may pass.
    func refresh(_ old: COROSSession) async throws(AISignInProblem) -> COROSSession {
        guard let refreshToken = old.refreshToken else { throw .expired }
        let (data, status) = try await post(form(old.region, "/oauth2/token", [
            "grant_type": "refresh_token", "client_id": old.clientID, "refresh_token": refreshToken,
        ]))
        guard (200..<300).contains(status), var session = session(from: data, region: old.region, clientID: old.clientID) else {
            struct Reply: Decodable { let error: String }
            throw (try? JSONDecoder().decode(Reply.self, from: data))?.error == "invalid_grant" ? .expired : .failed
        }
        session.refreshToken = session.refreshToken ?? refreshToken
        return session
    }

    /// Best effort.
    func revoke(_ session: COROSSession) async {
        _ = try? await post(form(session.region, "/oauth2/revoke", [
            "client_id": session.clientID,
            "token": session.refreshToken ?? session.accessToken,
            "token_type_hint": session.refreshToken == nil ? "access_token" : "refresh_token",
        ]))
    }

    private func session(from data: Data, region: COROSRegion, clientID: String) -> COROSSession? {
        struct Reply: Decodable {
            let access_token: String
            let refresh_token: String?
            let expires_in: Double?
        }
        guard let reply = try? JSONDecoder().decode(Reply.self, from: data), !reply.access_token.isEmpty else { return nil }
        let seconds = reply.expires_in.flatMap { $0 > 0 ? $0 : nil } ?? 3_600
        return COROSSession(
            region: region, clientID: clientID, accessToken: reply.access_token,
            refreshToken: reply.refresh_token.flatMap { $0.isEmpty ? nil : $0 },
            expiresAt: now().addingTimeInterval(min(seconds, 365 * 86_400))
        )
    }

    // MARK: - Workouts

    /// COROS's permission also covers tools that write. The name is a constant here, and this is the
    /// only call there is, so no other tool can be asked for.
    private struct SportRecordsCall: Encodable {
        struct Params: Encodable {
            struct Arguments: Encodable {
                let startDate: String
                let endDate: String
                let limit = COROSClient.limit
            }
            let name = "querySportRecords"
            let arguments: Arguments
        }
        let jsonrpc = "2.0"
        let id = 1
        let method = "tools/call"
        let params: Params
    }

    /// The workouts of the days `first` through `last`, both yyyy-MM-dd.
    func sportRecords(from first: String, through last: String, session: COROSSession) async -> COROSReply {
        var request = request(session.region, "/mcp", type: "application/json")
        request.setValue("Bearer \(session.accessToken)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json, text/event-stream", forHTTPHeaderField: "Accept")
        request.setValue("2025-06-18", forHTTPHeaderField: "MCP-Protocol-Version")
        request.httpBody = try? JSONEncoder().encode(SportRecordsCall(params: .init(arguments: .init(
            startDate: first.replacing("-", with: ""), endDate: last.replacing("-", with: "")
        ))))
        guard let (data, status) = try? await post(request) else { return .offline }
        return COROSReply(status: status, body: data)
    }

    // MARK: - Requests

    private func request(_ region: COROSRegion, _ path: String, type: String) -> URLRequest {
        var request = URLRequest(url: URL(string: region.host + path)!)
        request.httpMethod = "POST"
        request.timeoutInterval = 20
        request.setValue(type, forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        return request
    }

    private func form(_ region: COROSRegion, _ path: String, _ fields: [String: String]) -> URLRequest {
        var request = request(region, path, type: "application/x-www-form-urlencoded")
        request.httpBody = AISignInClient.formBody(fields)
        return request
    }

    private func post(_ request: URLRequest) async throws(AISignInProblem) -> (Data, Int) {
        // The system's error could name the request, so it isn't kept.
        do { return try await send(request) } catch { throw .offline }
    }
}
