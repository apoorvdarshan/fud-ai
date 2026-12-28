import Foundation

// Emojis for barcode and manual foods. The rules and their examples are in shared/food-emoji;
// Android has the same ones in models/FoodEmoji.kt.

/// What counts as an emoji, and which foods still need one.
nonisolated enum FoodEmoji {
    /// What a food without an emoji shows on its edit page.
    static let placeholder = "🍽️"

    /// The text when it is exactly one emoji, otherwise nil. Spaces around it don't count.
    static func single(_ text: String) -> String? {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let all = matches(in: text)
        return all.count == 1 && all[0] == text ? text : nil
    }

    /// The last emoji of what was typed, so a new one takes the place of the one before it.
    static func last(in text: String) -> String? { matches(in: text).last }

    /// Whether `emoji` is missing or only the stand-in a barcode lookup gives.
    static func isFallback(_ emoji: String?) -> Bool {
        let plain = plain(emoji ?? "")
        return plain.isEmpty || FoodEmojiList.bundled.fallbacks.contains { Self.plain($0) == plain }
    }

    /// The food's name as the AI gets it: one line of at most 100 characters. It can come from a
    /// product database, so nothing in it may look like a new line of the prompt.
    static func promptName(_ name: String) -> String {
        let line = name.unicodeScalars.map { scalar -> Character in
            switch scalar.properties.generalCategory {
            case .control, .format, .lineSeparator, .paragraphSeparator, .spaceSeparator: " "
            default: Character(scalar)
            }
        }
        let words = String(line).split(separator: " ").joined(separator: " ")
        return String(String.UnicodeScalarView(words.unicodeScalars.prefix(100))).trimmingCharacters(in: .whitespaces)
    }

    /// The newest emoji the diary has for the same food name, leaving out the stand-ins.
    static func used(for name: String, in diary: [(name: String, emoji: String?, timestamp: Date)]) -> String? {
        let key = FoodEmojiList.normalized(name)
        guard !key.isEmpty else { return nil }
        return diary
            .filter { !isFallback($0.emoji) && FoodEmojiList.normalized($0.name) == key }
            .max { $0.timestamp < $1.timestamp }?
            .emoji
    }

    private static func plain(_ emoji: String) -> String {
        String(String.UnicodeScalarView(emoji.unicodeScalars.filter { $0 != "\u{FE0F}" }))
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func matches(in text: String) -> [String] {
        pattern.matches(in: text, range: NSRange(text.startIndex..., in: text)).compactMap { match in
            Range(match.range, in: text).map { String(text[$0]) }
        }
    }

    /// Flags, keycaps, and pictures with a skin tone, a tag or others joined to them.
    private static let pattern: NSRegularExpression = {
        let picture = #"[\x{1F004}\x{1F0CF}\x{1F18E}\x{1F191}-\x{1F19A}\x{1F201}\x{1F21A}\x{1F22F}\x{1F232}-\x{1F23A}"#
            + #"\x{1F250}\x{1F251}\x{1F300}-\x{1F3FA}\x{1F400}-\x{1F64F}\x{1F680}-\x{1F6FF}\x{1F7E0}-\x{1F7F0}"#
            + #"\x{1F90C}-\x{1F9FF}\x{1FA70}-\x{1FAFF}\x{231A}\x{231B}\x{23E9}-\x{23EC}\x{23F0}\x{23F3}\x{25FD}\x{25FE}"#
            + #"\x{2614}\x{2615}\x{2648}-\x{2653}\x{267F}\x{2693}\x{26A1}\x{26AA}\x{26AB}\x{26BD}\x{26BE}\x{26C4}\x{26C5}"#
            + #"\x{26CE}\x{26D4}\x{26EA}\x{26F2}\x{26F3}\x{26F5}\x{26FA}\x{26FD}\x{2705}\x{270A}\x{270B}\x{2728}\x{274C}"#
            + #"\x{274E}\x{2753}-\x{2755}\x{2757}\x{2795}-\x{2797}\x{27B0}\x{27BF}\x{2B1B}\x{2B1C}\x{2B50}\x{2B55}]"#
        // Text symbols are an emoji only with the selector that says so.
        let symbol = #"[\x{A9}\x{AE}\x{203C}\x{2049}\x{2122}\x{2139}\x{2194}-\x{21AA}\x{2300}-\x{27BF}\x{2934}\x{2935}"#
            + #"\x{2B00}-\x{2BFF}\x{3030}\x{303D}\x{3297}\x{3299}]"#
        let extras = #"[\x{1F3FB}-\x{1F3FF}]?(?:[\x{E0020}-\x{E007E}]+\x{E007F})?"#
        let first = "(?:\(picture)\\x{FE0F}?|\(symbol)\\x{FE0F})\(extras)"
        let joined = "(?:\\x{200D}(?:\(picture)|\(symbol))\\x{FE0F}?\(extras))*"
        let flag = #"[\x{1F1E6}-\x{1F1FF}]{2}"#
        let keycap = #"[0-9#*]\x{FE0F}?\x{20E3}"#
        // The pattern is a constant, and the tests use every part of it.
        return try! NSRegularExpression(pattern: "\(flag)|\(keycap)|\(first)\(joined)")
    }()
}

/// The bundled food words, `food_emojis.json`: the emojis of the picker, and what a food's name
/// is matched with when no AI answers.
nonisolated struct FoodEmojiList: Sendable {
    let fallbacks: [String]
    let emojis: [String]

    private struct Word { let language: String; let index: Int }
    private let words: [String: [Word]]
    private let longest: Int

    /// Read once, on first use, from any thread. Empty when the file can't be read.
    static let bundled: FoodEmojiList = {
        let list = Bundle.main.url(forResource: "food_emojis", withExtension: "json")
            .flatMap { try? Data(contentsOf: $0) }
            .flatMap(FoodEmojiList.init(json:))
        assert(list != nil, "food_emojis.json could not be read")
        return list ?? FoodEmojiList(fallbacks: ["🏷️"], foods: [])
    }()

    private struct File: Decodable {
        struct Food: Decodable { let emoji: String; let words: [String: [String]] }
        let fallbacks: [String]
        let foods: [Food]
    }

    init?(json: Data) {
        guard let file = try? JSONDecoder().decode(File.self, from: json) else { return nil }
        self.init(fallbacks: file.fallbacks, foods: file.foods)
    }

    private init(fallbacks: [String], foods: [File.Food]) {
        self.fallbacks = fallbacks
        emojis = foods.map(\.emoji)
        var words: [String: [Word]] = [:]
        for (index, food) in foods.enumerated() {
            for (language, list) in food.words {
                for word in list { words[Self.normalized(word), default: []].append(Word(language: language, index: index)) }
            }
        }
        self.words = words
        longest = words.keys.map(\.unicodeScalars.count).max() ?? 0
    }

    /// The emoji of the longest listed word in `name`. Of two equally long ones the later counts
    /// ("rice milk" is milk), and the same word in several languages goes to the app's language,
    /// then English, then the first in the list.
    func emoji(for name: String, language: String) -> String? {
        let own = String(language.lowercased().prefix { $0 != "-" && $0 != "_" })
        let text = Array(Self.normalized(name).unicodeScalars)
        var best: (rank: [Int], index: Int)?
        for start in text.indices {
            for length in 1...max(1, min(longest, text.count - start)) {
                let part = text[start..<(start + length)]
                var key = String.UnicodeScalarView()
                key.append(contentsOf: part)
                guard let found = words[String(key)], Self.isWhole(part, in: text) else { continue }
                for word in found {
                    let isOwn = word.language == own
                    // Up to three letters are too often another word in another language.
                    guard isOwn || word.language == "en" || length > 3 || Self.runsOn(part.first!) else { continue }
                    let rank = [length, start, isOwn ? 2 : word.language == "en" ? 1 : 0, -word.index]
                    if best.map({ $0.rank.lexicographicallyPrecedes(rank) }) ?? true { best = (rank, word.index) }
                }
            }
        }
        return best.map { emojis[$0.index] }
    }

    /// Lowercase, without accents, and with single spaces for dashes: how words are compared.
    static func normalized(_ text: String) -> String {
        var result = String.UnicodeScalarView()
        for scalar in text.lowercased().decomposedStringWithCompatibilityMapping.unicodeScalars {
            switch scalar.value {
            // Accents, Arabic vowel signs and hamzas, the Hindi nukta.
            case 0x300...0x36F, 0x64B...0x655, 0x93C: continue
            default: result.append(contentsOf: (letters[scalar] ?? String(scalar)).unicodeScalars)
            }
        }
        return String(result).precomposedStringWithCanonicalMapping
            .split { $0.isWhitespace || "-‐‑–_".contains($0) }
            .joined(separator: " ")
    }

    private static let letters: [Unicode.Scalar: String] = [
        "ı": "i", "ł": "l", "ø": "o", "đ": "d", "ß": "ss", "æ": "ae", "œ": "oe", "’": "'", "‘": "'", "ʼ": "'", "`": "'",
    ]

    /// Whether the text around `part` lets it be a word of its own.
    private static func isWhole(_ part: ArraySlice<Unicode.Scalar>, in text: [Unicode.Scalar]) -> Bool {
        let alone = part.count == 1
        if alone || !runsOn(part.first!), part.startIndex > 0, isPartOfWord(text[part.startIndex - 1]) { return false }
        if alone || !runsOn(part.last!), part.endIndex < text.count, isPartOfWord(text[part.endIndex]) { return false }
        return true
    }

    /// Chinese characters, kana and Korean syllables, which are written without spaces between words.
    private static func runsOn(_ scalar: Unicode.Scalar) -> Bool {
        switch scalar.value {
        case 0x3040...0x30FF, 0x3400...0x4DBF, 0x4E00...0x9FFF, 0xAC00...0xD7A3: true
        default: false
        }
    }

    private static func isPartOfWord(_ scalar: Unicode.Scalar) -> Bool {
        switch scalar.properties.generalCategory {
        case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter,
             .decimalNumber, .nonspacingMark, .spacingMark: true
        default: false
        }
    }
}
