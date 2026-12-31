import CryptoKit
import Foundation
import HealthKit

/// Where a COROS account lives. These are the only addresses COROS is asked at. See shared/coros/README.md.
nonisolated enum COROSRegion: String, CaseIterable, Codable {
    case us, eu, cn

    var host: String {
        switch self {
        case .us: "https://mcpus.coros.com"
        case .eu: "https://mcpeu.coros.com"
        case .cn: "https://mcpcn.coros.com"
        }
    }

    /// The EU, the EEA, the UK and Switzerland.
    private static let europe: Set<String> = [
        "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU", "IE", "IT", "LV", "LT", "LU",
        "MT", "NL", "PL", "PT", "RO", "SK", "SI", "ES", "SE", "IS", "LI", "NO", "GB", "CH",
    ]

    /// The likely one for a phone set to `country`.
    static func suggested(for country: String?) -> COROSRegion {
        guard let country else { return .us }
        return country == "CN" ? .cn : europe.contains(country) ? .eu : .us
    }
}

/// What a COROS sign-in gives us. Its description leaves the tokens out.
nonisolated struct COROSSession: Codable, Equatable, CustomStringConvertible, CustomReflectable {
    var region: COROSRegion
    var clientID: String
    var accessToken: String
    var refreshToken: String?
    var expiresAt: Date
    /// COROS refused to renew it, so the person has to sign in again.
    var ended = false

    var description: String { "COROSSession(\(region.rawValue), expiresAt: \(expiresAt), ended: \(ended))" }
    var customMirror: Mirror { Mirror(self, children: ["region": region.rawValue, "expiresAt": expiresAt, "ended": ended]) }
}

/// One sign-in, only kept in memory like `AISignInAttempt`.
struct COROSSignInAttempt {
    static let returnURL = "https://www.fud-ai.app/ai-sign-in/coros"
    static let scope = "openid offline_access mcp.tools"

    let region: COROSRegion
    let clientID: String
    let startedAt: Date
    let state = PKCE.random()
    let verifier = PKCE.random()

    /// The page to open in the browser. The verifier stays out of it.
    var page: URL {
        var page = URLComponents(string: region.host + "/oauth2/authorize")!
        page.queryItems = [
            URLQueryItem(name: "response_type", value: "code"),
            URLQueryItem(name: "client_id", value: clientID),
            URLQueryItem(name: "redirect_uri", value: Self.returnURL),
            URLQueryItem(name: "scope", value: Self.scope),
            URLQueryItem(name: "state", value: state),
            URLQueryItem(name: "code_challenge", value: PKCE.challenge(verifier)),
            URLQueryItem(name: "code_challenge_method", value: "S256"),
            URLQueryItem(name: "resource", value: region.host + "/mcp"),
        ]
        return page.url!
    }

    func code(from link: URL, now: Date) throws(AISignInProblem) -> String {
        try AISignInAttempt.code(from: link, provider: "coros", state: state, startedAt: startedAt, now: now)
    }
}

/// A workout as COROS's reply describes it.
struct COROSRecord: Equatable {
    /// COROS's LabelId.
    var id: String
    var sportType: Int
    /// yyyy-MM-dd, in the account's time zone.
    var date: String
    var durationSeconds: Int
    var startTimestamp: Int?
    var endTimestamp: Int?
    var distanceMeters: Double?
    var calories: Int?

    /// `sports.json`; any other code is a generic workout.
    var activity: HKWorkoutActivityType {
        switch sportType {
        case 100...103: .running
        case 104, 105: .hiking
        case 106, 800...802: .climbing
        case 200...205, 299: .cycling
        case 300, 301: .swimming
        case 400, 401: .mixedCardio
        case 402: .traditionalStrengthTraining
        case 500: .downhillSkiing
        case 501: .snowboarding
        case 502, 503: .crossCountrySkiing
        case 700, 701: .rowing
        case 702, 704: .paddleSports
        case 705, 706: .waterSports
        case 900: .walking
        case 901: .jumpRope
        case 902: .stairClimbing
        case 903: .elliptical
        case 904: .yoga
        case 905: .pilates
        case 906: .boxing
        case 1000: .badminton
        case 1001: .tableTennis
        case 1003: .soccer
        case 1004: .pickleball
        case 1005: .tennis
        case 1101: .skatingSports
        case 1200: .highIntensityIntervalTraining
        case 10000: .swimBikeRun
        default: .other
        }
    }

    func workout(calendar: Calendar = .current) -> ImportedHealthWorkout? {
        guard let day = StrengthWorkoutDate.date(for: date, calendar: calendar) else { return nil }
        let start = startTimestamp.map { Date(timeIntervalSince1970: Double($0)) }
            ?? calendar.date(bySettingHour: 12, minute: 0, second: 0, of: day) ?? day
        return ImportedHealthWorkout(
            id: Self.uuid(id),
            activityTypeRaw: activity.rawValue,
            activityTitle: ImportedHealthWorkoutFormatting.activityTitle(for: activity),
            startedAt: start,
            endedAt: endTimestamp.map { Date(timeIntervalSince1970: Double($0)) } ?? start.addingTimeInterval(Double(durationSeconds)),
            durationSeconds: durationSeconds,
            totalEnergyBurned: calories,
            sourceName: "COROS",
            deviceName: nil,
            diaryDateKey: date,
            distanceMeters: distanceMeters,
            corosID: id,
            hasUnknownTime: startTimestamp == nil ? true : nil
        )
    }

    /// The same one every time, so a workout that comes in again updates its row.
    static func uuid(_ id: String) -> UUID {
        let bytes = Array(SHA256.hash(data: Data("coros:\(id)".utf8)))
        return bytes.withUnsafeBytes { UUID(uuid: $0.loadUnaligned(as: uuid_t.self)) }
    }
}
