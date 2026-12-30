import Foundation

/// Private challenge groups (#867). shared/challenge/GROUPS.md has the rules and the API.
enum ChallengeGroupsL10n {
    static func text(_ value: String.LocalizationValue) -> String {
        String(localized: value, table: "ChallengeGroups")
    }

    /// For texts with numbered arguments.
    static func format(_ key: String, _ arguments: CVarArg...) -> String {
        String(
            format: Bundle.main.localizedString(forKey: key, value: key, table: "ChallengeGroups"),
            locale: .current, arguments: arguments
        )
    }
}

struct ChallengeGroup: Codable, Equatable, Identifiable {
    let groupId: String
    var name: String
    var code: String
    var memberCount: Int
    let isOwner: Bool
    let joinedAt: String
    /// The person's place this week, nil with no points.
    let viewerRank: Int?

    var id: String { groupId }
}

struct ChallengeGroupMember: Codable, Equatable, Identifiable {
    let participantId: String
    let displayName: String
    let isViewer: Bool
    let isOwner: Bool
    let rank: Int?
    let totalPoints: Int
    let points: WeeklyChallengePoints

    var id: String { participantId }
}

struct ChallengeGroupBoard: Codable, Equatable {
    let group: ChallengeGroup
    let weekStart: String
    let updatedAt: String
    var members: [ChallengeGroupMember]
}

struct ChallengeGroupPreview: Codable, Equatable {
    let name: String
    let memberCount: Int
    let alreadyMember: Bool
}

/// A group's code: 10 characters without the ones that look alike, shown as `ABCDE-FGHJK`.
enum ChallengeGroupCode {
    static let length = 10
    private static let alphabet = Set("ABCDEFGHJKMNPQRSTVWXYZ23456789")

    /// The code in what someone typed or pasted, which can be a whole invite message. Nil unless it is complete.
    static func normalized(_ input: String) -> String? {
        let link = input.firstMatch(of: /join-challenge\/?#(\S+)/.ignoresCase())
        let code = String((link.map { String($0.1) } ?? input).uppercased().unicodeScalars.filter {
            // Messages in right-to-left languages carry invisible direction marks.
            !$0.properties.isWhitespace && ![.dashPunctuation, .format].contains($0.properties.generalCategory)
        }.map(Character.init))
        return code.count == length && code.allSatisfy(alphabet.contains) ? code : nil
    }

    static func display(_ code: String) -> String {
        code.count == length ? "\(code.prefix(5))-\(code.suffix(5))" : code
    }

    // MARK: - Invites

    private static let page = "join-challenge"

    /// The code stays behind the "#", so it never reaches a server log.
    static func inviteLink(_ code: String) -> String {
        "https://\(MealShare.webHost)/\(page)#\(code)"
    }

    /// The code of an invite link, nil for every other link and for a malformed code. Empty for the
    /// website's button on a page without a code, which opens the join screen to type one.
    static func code(from url: URL) -> String? {
        let isAppLink = url.scheme?.lowercased() == MealShare.scheme
        let isInvite = switch url.scheme?.lowercased() {
        case "https": [MealShare.webHost, "fud-ai.app"].contains(url.host()?.lowercased() ?? "") && ["/\(page)", "/\(page)/"].contains(url.path())
        case MealShare.scheme: url.host() == page
        default: false
        }
        guard isInvite else { return nil }
        let fragment = url.fragment(percentEncoded: false) ?? ""
        return fragment.isEmpty && isAppLink ? "" : normalized(fragment)
    }

    static func inviteText(_ group: ChallengeGroup) -> String {
        ChallengeGroupsL10n.format(
            "Join my group “%1$@” in Fud AI:\n%2$@\n\nOr enter this code: %3$@", group.name, inviteLink(group.code), display(group.code)
        )
    }
}

enum ChallengeGroupName {
    static let maximumLength = 40

    /// The name as it is sent, nil when it is empty or too long. What else a name can't have is left to the server.
    static func validated(_ input: String) -> String? {
        let name = WeeklyChallengeProfileValidator.normalizedDisplayName(input)
        return (1...maximumLength).contains(name.unicodeScalars.count) ? name : nil
    }
}

/// Why a request about a group didn't work, in words for the person.
enum ChallengeGroupFailure: Error, Equatable {
    case offline, signedOut, invalidName, invalidCode, groupNotFound, groupFull, tooManyGroups, notOwner, memberNotFound
    case tooManyRequests, other
    /// The screen was closed or the profile changed: nothing to say.
    case cancelled

    /// - Parameter rejected: what a refused body means for this request.
    init(_ error: Error, rejected: Self = .other) {
        switch error {
        case let failure as Self:
            self = failure
        case is CancellationError:
            self = .cancelled
        case WeeklyChallengeAPIError.transport:
            self = .offline
        case WeeklyChallengeAPIError.server(let status, let code, _):
            self = switch (code, status) {
            case ("group_not_found", _): .groupNotFound
            case ("invalid_code", _): .invalidCode
            case ("group_full", _): .groupFull
            case ("too_many_groups", _): .tooManyGroups
            case ("not_group_owner", _): .notOwner
            case ("member_not_found", _): .memberNotFound
            case (_, 401): .signedOut
            case (_, 429): .tooManyRequests
            case (_, 400), (_, 422): rejected
            default: .other
            }
        default:
            self = .other
        }
    }

    var message: String? {
        switch self {
        case .offline: String(localized: "Check your connection and try again.")
        case .signedOut: ChallengeGroupsL10n.text("Your challenge profile is no longer active. Set it up again to use groups.")
        case .invalidName: ChallengeGroupsL10n.text("Choose a different group name, up to 40 characters.")
        case .invalidCode: ChallengeGroupsL10n.text("That code doesn't work. Check it, or ask for a new one.")
        case .groupNotFound: ChallengeGroupsL10n.text("This group is gone, or you're no longer in it.")
        case .groupFull: ChallengeGroupsL10n.text("This group is full. Up to 50 people can be in a group.")
        case .tooManyGroups: ChallengeGroupsL10n.text("You're in 20 groups, which is the most you can be in. Leave one first.")
        case .notOwner: ChallengeGroupsL10n.text("Only the group's owner can do that.")
        case .memberNotFound: ChallengeGroupsL10n.text("This person is no longer in the group.")
        case .tooManyRequests: ChallengeGroupsL10n.text("Too many tries. Wait a minute and try again.")
        case .other: ChallengeGroupsL10n.text("Something went wrong. Try again.")
        case .cancelled: nil
        }
    }
}
