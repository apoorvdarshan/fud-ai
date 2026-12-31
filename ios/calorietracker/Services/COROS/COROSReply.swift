import Foundation

/// What came back when COROS was asked for workouts. Its text is only ever read as data: some of its
/// errors are written as instructions to an AI, so none of it is shown or passed on.
enum COROSReply: Equatable {
    /// `complete` when every record could be read. `listed` also counts the ones that couldn't.
    case workouts([COROSRecord], complete: Bool, listed: Int)
    /// Neither records nor "none": COROS may have changed its format.
    case unreadable
    case failed
    case limited
    /// The token was refused.
    case refused
    case offline

    init(status: Int, body: Data) {
        switch status {
        case 200..<300:
            guard let message = COROSMessage(body) else { self = .unreadable; return }
            self = message.isError ? Self.error(message.text ?? message.error ?? "") ?? .failed : Self(text: message.text ?? "")
        case 401, 403: self = .refused
        case 429: self = .limited
        default: self = .failed
        }
    }

    init(text raw: String) {
        var text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if text.hasPrefix("\""), let inner = try? JSONDecoder().decode(String.self, from: Data(text.utf8)) {
            text = inner.trimmingCharacters(in: .whitespacesAndNewlines)
        }

        var blocks: [(date: String, lines: [Substring])] = []
        for line in text.split(whereSeparator: { $0 == "\n" || $0 == "\r" || $0 == "\r\n" }) {
            if let header = line.prefixMatch(of: #/\s*[0-9]+\.\s.*[—–-]\s*([0-9]{4}-[0-9]{2}-[0-9]{2})\b/#) {
                blocks.append((String(header.1), [line]))
            } else if !blocks.isEmpty {
                blocks[blocks.count - 1].lines.append(line)
            }
        }
        let announced = text.firstMatch(of: #/\(([0-9]{1,6}) records?\)/#).flatMap { Int($0.1) }

        guard !blocks.isEmpty else {
            let lowered = text.lowercased()
            if let error = Self.error(lowered), error != .limited {
                self = error
            } else if announced == 0 || lowered.contains(#/^no .*(record|activit|workout).* found/#) {
                self = .workouts([], complete: true, listed: 0)
            } else if lowered == "null" || lowered.contains("not available yet") || lowered.contains(#/^no .*data.* found/#) {
                // COROS may just not be ready, so this must not delete anything.
                self = .workouts([], complete: false, listed: 0)
            } else {
                self = Self.error(lowered) ?? .unreadable
            }
            return
        }

        var records: [COROSRecord] = []
        var unread = max(0, (announced ?? 0) - blocks.count)
        for block in blocks {
            // The person names the location, so it could look like any other field.
            let lines = block.lines.filter { !$0.trimmingCharacters(in: .whitespaces).lowercased().hasPrefix("location:") }
            if lines.contains(where: { $0.lowercased().contains("in progress") }) { continue }
            if let record = Self.record(on: block.date, lines) { records.append(record) } else { unread += 1 }
        }
        self = records.isEmpty && unread > 0
            ? .unreadable
            : .workouts(records, complete: unread == 0, listed: max(blocks.count, announced ?? 0))
    }

    private static func error(_ text: String) -> COROSReply? {
        let text = text.lowercased()
        if text.contains(#/credential|unauthori[sz]ed|token.*(expired|invalid|missing)|(expired|invalid|missing).*token/#) { return .refused }
        if text.contains(#/\blimit|quota|too many requests/#) { return .limited }
        return text.contains(#/error|anomal|fail|exception|invalid|denied/#) ? .failed : nil
    }

    private static func record(on date: String, _ lines: [Substring]) -> COROSRecord? {
        var fields: [String: String] = [:]
        for part in lines.dropFirst().flatMap({ $0.split(separator: "|") }) {
            let pair = part.split(separator: ":", maxSplits: 1)
            guard pair.count == 2 else { continue }
            let name = pair[0].trimmingCharacters(in: .whitespaces).lowercased()
            if fields[name] == nil { fields[name] = pair[1].trimmingCharacters(in: .whitespaces) }
        }
        // The 45th of a month would otherwise become a day in the next one.
        guard StrengthWorkoutDate.date(for: date).map({ StrengthWorkoutDate.key(for: $0) }) == date,
              let id = fields["labelid"], id.wholeMatch(of: #/[0-9]+/#) != nil,
              let sport = fields["sporttype"].flatMap({ Int($0) }),
              let duration = seconds(fields["duration"]) else { return nil }

        let window = lines.joined(separator: "\n")
        let start = window.firstMatch(of: #/startTimestamp=([0-9]{1,11})\b/#).flatMap { Int($0.1) }.flatMap { $0 > 0 ? $0 : nil }
        let end = window.firstMatch(of: #/endTimestamp=([0-9]{1,11})\b/#).flatMap { Int($0.1) }
        let distance = number(fields["distance"]).flatMap { value, unit in
            CardioDistance.valid(unit == "km" ? value * 1_000 : unit == "m" ? value : nil)
        }
        let calories = number(fields["calories"]).flatMap { value, _ in
            value < 1_000_000 && value.rounded() > 0 ? Int(value.rounded()) : nil
        }
        return COROSRecord(
            id: id, sportType: sport, date: date, durationSeconds: duration, startTimestamp: start,
            endTimestamp: start.map { start in end.flatMap { $0 >= start ? $0 : nil } ?? start + duration },
            distanceMeters: distance, calories: calories
        )
    }

    /// "1:04:21" or "42:10".
    private static func seconds(_ text: String?) -> Int? {
        guard let match = text?.wholeMatch(of: #/(?:([0-9]{1,4}):)?([0-9]{1,4}):([0-9]{2})/#),
              let minutes = Int(match.2), let seconds = Int(match.3) else { return nil }
        let total = (match.1.flatMap { Int($0) } ?? 0) * 3_600 + minutes * 60 + seconds
        return total > 0 ? total : nil
    }

    /// "11.01 km", "1,250 m". A comma anywhere else would be a guess.
    private static func number(_ text: String?) -> (Double, String)? {
        guard let match = text?.wholeMatch(of: #/((?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(?:\.[0-9]+)?)\s*([A-Za-z]*)/#),
              let value = Double(match.1.replacing(",", with: "")) else { return nil }
        return (value, match.2.lowercased())
    }
}

/// The MCP answer around the text: plain JSON, or an event stream whose last `data:` line is it.
struct COROSMessage: Equatable {
    var text: String?
    var isError: Bool
    /// The message of a protocol error.
    var error: String?

    init?(_ body: Data) {
        struct Reply: Decodable {
            struct Result: Decodable {
                struct Part: Decodable { let type: String?; let text: String? }
                let content: [Part]?
                let isError: Bool?
            }
            struct Problem: Decodable { let message: String? }
            let result: Result?
            let error: Problem?
        }
        let decoder = JSONDecoder()
        var reply = try? decoder.decode(Reply.self, from: body)
        if reply == nil {
            let line = String(decoding: body, as: UTF8.self)
                .split(whereSeparator: { $0 == "\n" || $0 == "\r" || $0 == "\r\n" })
                .last { $0.hasPrefix("data:") }
            reply = line.flatMap { try? decoder.decode(Reply.self, from: Data($0.dropFirst(5).utf8)) }
        }
        guard let reply, reply.result != nil || reply.error != nil else { return nil }
        let parts = reply.result?.content?.filter { $0.type == "text" }.compactMap(\.text)
        text = parts.map { $0.joined(separator: "\n") }
        isError = reply.error != nil || reply.result?.isError == true
        error = reply.error?.message
    }
}
