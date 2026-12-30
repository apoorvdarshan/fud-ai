import Foundation
import CoreFoundation

/// Editable AI output. Constructing a draft never changes the diary.
struct WorkoutTextDraft: Codable {
    var date: String
    var exercises: [WorkoutTextExercise]

    func planned(library: [ExerciseLibraryItem], today: Date = .now) throws -> [StrengthPlannedExercise] {
        guard let day = StrengthWorkoutDate.date(for: date),
              StrengthWorkoutDate.key(for: day) == date,
              day <= Calendar.current.startOfDay(for: today) else {
            throw WorkoutTextError.invalid(String(localized: "Choose today or an earlier date (YYYY-MM-DD)."))
        }
        guard (1...30).contains(exercises.count) else { throw WorkoutTextError.invalid(String(localized: "Add between 1 and 30 exercises.")) }
        return try exercises.map { entry in
            let item = library.first { $0.id == entry.exerciseID }
            guard entry.exerciseID == nil || item != nil else { throw WorkoutTextError.invalid(String(localized: "Exercise not found. Describe the exercise again.")) }
            guard !entry.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, entry.name.count <= 120 else {
                throw WorkoutTextError.invalid(String(localized: "Enter an activity name."))
            }
            let minutes = try number(entry.minutes, range: Double.leastNonzeroMagnitude...1440, message: String(localized: "Duration must be between 0 and 1,440 minutes."))
            guard entry.sets.count <= 12, ["kg", "lbs"].contains(entry.unit) else {
                throw WorkoutTextError.invalid(String(localized: "Use at most 12 sets per exercise and choose kg or lbs."))
            }
            guard let intensity = StrengthWorkoutIntensity(rawValue: entry.intensity) else {
                throw WorkoutTextError.invalid(String(localized: "Choose light, moderate, or vigorous effort."))
            }
            let sets: [StrengthPlannedSet] = try entry.sets.map { set in
                guard let reps = Int(set.reps) else {
                    throw Self.missingDetails(name: entry.name, item: item)
                }
                guard (1...999).contains(reps) else {
                    throw WorkoutTextError.invalid(String(localized: "Enter 1–999 reps for each set."))
                }
                let weight = try number(set.weight, range: 0...1500, message: String(localized: "Enter a valid weight between 0 and 1,500."))
                var result = StrengthPlannedSet()
                result.reps = String(reps)
                result.weight = weight.map { String($0) } ?? ""
                result.weightUnit = entry.unit
                let rpe = try number(set.rpe, range: 1...10, message: String(localized: "Enter an RPE from 1 to 10."))
                result.rpe = rpe.map { String($0) } ?? ""
                result.rpeScale = rpe == nil ? nil : .strength
                return result
            }
            guard minutes != nil || !sets.isEmpty else {
                throw Self.missingDetails(name: entry.name, item: item)
            }
            guard item != nil || (minutes != nil && sets.isEmpty) else {
                throw WorkoutClarification(question: String(localized: "Which variation of \(entry.name) did you do?"),
                    options: ["Barbell", "Dumbbells", "Machine"])
            }
            let resolved = item ?? ExerciseLibraryItem(id: "custom_activity_\(entry.id.uuidString)", name: entry.name, category: "cardio")
            var exercise = StrengthPlannedExercise(item: resolved)
            guard !exercise.isCardio || minutes != nil else {
                throw Self.missingDetails(name: entry.name, item: item)
            }
            exercise.id = entry.id
            exercise.sets = sets
            exercise.timer = minutes.map { StrengthExerciseTimer(accumulatedSeconds: $0 * 60, savedDurationSeconds: $0 * 60, intensity: intensity) }
            exercise.distanceMeters = entry.distance
            return exercise
        }
    }

    private static func missingDetails(name: String, item: ExerciseLibraryItem?) -> WorkoutClarification {
        let label = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let display = label.isEmpty ? "that exercise" : label
        if item?.category.compare("cardio", options: .caseInsensitive) == .orderedSame {
            return WorkoutClarification(question: String(localized: "How many minutes of \(display) did you do?"), options: ["10", "20", "30", "45"])
        }
        return WorkoutClarification(question: String(localized: "How many sets and reps of \(display) did you do?"), options: ["3x10", "3x8", "3x12"])
    }

    private func number(_ text: String, range: ClosedRange<Double>, message: @autoclosure () -> String) throws -> Double? {
        if text.isEmpty { return nil }
        guard let value = Double(text.replacingOccurrences(of: ",", with: ".")), value.isFinite, range.contains(value) else {
            throw WorkoutTextError.invalid(message())
        }
        return value
    }

    static func parse(_ response: String, library: [ExerciseLibraryItem], today: Date = .now) throws -> Self {
        guard let start = response.firstIndex(of: "{"), let end = response.lastIndex(of: "}"), start <= end,
              let data = String(response[start...end]).data(using: .utf8),
              let root = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw WorkoutTextError.invalid(String(localized: "Could not read the workout. Please try again."))
        }
        if let question = root["question"] as? String, !question.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            throw WorkoutClarification(question: question, options: root["options"] as? [String] ?? [])
        }
        guard let date = root["date"] as? String, let rows = root["exercises"] as? [[String: Any]] else {
            throw WorkoutTextError.invalid(String(localized: "Could not read the workout. Please try again."))
        }
        func field(_ value: Any?) throws -> String {
            if value == nil || value is NSNull { return "" }
            if let text = value as? String { return text }
            if let number = value as? NSNumber, CFGetTypeID(number) != CFBooleanGetTypeID() { return number.stringValue }
            throw WorkoutTextError.invalid(String(localized: "Could not read the workout. Please try again."))
        }
        let exercises = try rows.map { obj -> WorkoutTextExercise in
            let rawID = try field(obj["exercise_id"])
            let exerciseID = rawID.isEmpty ? nil : rawID
            let item = library.first { $0.id == exerciseID }
            guard let sets = obj["sets"] as? [[String: Any]] else { throw WorkoutTextError.invalid(String(localized: "Could not read the workout sets.")) }
            return WorkoutTextExercise(exerciseID: exerciseID, name: try item?.name ?? field(obj["name"]),
                minutes: try field(obj["minutes"]), unit: try field(obj["unit"]),
                intensity: (try field(obj["intensity"])).isEmpty ? "moderate" : try field(obj["intensity"]),
                sets: try sets.map { WorkoutTextSet(weight: try field($0["weight"]), reps: try field($0["reps"]), rpe: try field($0["rpe"])) },
                distanceMeters: CardioDistance.meters(fromKilometers: obj["distance_km"]))
        }
        let draft = Self(date: date, exercises: exercises)
        _ = try draft.planned(library: library, today: today)
        return draft
    }

    /// Bound the catalog for on-device context windows, ranking explicit names first.
    static func candidates(description: String, library: [ExerciseLibraryItem]) -> [ExerciseLibraryItem] {
        let expanded = description.lowercased().replacingOccurrences(of: "skipping", with: "rope jumping")
            .replacingOccurrences(of: "jogging", with: "running")
        let ignored: Set<String> = ["the", "and", "sets", "reps", "minutes", "hours", "yesterday", "today"]
        let words = Set(expanded.split(whereSeparator: { !$0.isLetter }).map(String.init).filter { $0.count >= 3 }).subtracting(ignored)
        let common = ["bench press", "squat", "deadlift", "push-up", "pull-up", "lunge", "plank", "dumbbell curl"]
        var ranked: [(item: ExerciseLibraryItem, score: Int, index: Int)] = []
        for (index, item) in library.enumerated() {
            let normalizedID = item.id.replacingOccurrences(of: "_", with: " ")
            let name = "\(item.name) \(normalizedID) \(item.rawEquipment) \(item.primaryMuscles.joined(separator: " "))".lowercased()
            var score = 0
            for word in words where name.contains(word) { score += word.count * 10 }
            if item.category.lowercased() == "cardio" { score += 2 }
            else if common.contains(where: { name.contains($0) }) { score += 1 }
            if score > 0 { ranked.append((item: item, score: score, index: index)) }
        }
        ranked.sort { lhs, rhs in
            if lhs.score == rhs.score { return lhs.index < rhs.index }
            return lhs.score > rhs.score
        }
        return ranked.prefix(60).map { $0.item }
    }

    static func searchPrompt(description: String) -> String {
        let encoded = (try? JSONEncoder().encode(description)).flatMap { String(data: $0, encoding: .utf8) } ?? ""
        return AIPrompts.text("workout.search", ["description_json": encoded])
    }

    static func searchQueries(_ response: String, fallback: String) -> [String] {
        guard let start = response.firstIndex(of: "{"), let end = response.lastIndex(of: "}"), start <= end,
              let data = String(response[start...end]).data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let queries = root["queries"] as? [String] else { return [fallback] }
        let result = queries.prefix(30).map { String($0.trimmingCharacters(in: .whitespacesAndNewlines).prefix(160)) }.filter { !$0.isEmpty }
        return result.isEmpty ? [fallback] : result
    }

    static func prompt(description: String, selectedDate: Date, unit: WeightUnit, library: [ExerciseLibraryItem], searchQueries: [String]? = nil) -> String {
        let encoded = (try? JSONEncoder().encode(description)).flatMap { String(data: $0, encoding: .utf8) } ?? ""
        var seen = Set<String>()
        let ranked = (searchQueries ?? [description]).prefix(30).map { Array(candidates(description: $0, library: library).prefix(12)) }
        let matches = (0..<12).flatMap { rank in ranked.compactMap { rank < $0.count ? $0[rank] : nil } }
            .filter { seen.insert($0.id).inserted }.prefix(60)
        let catalog = matches.map { "\($0.id) | \($0.name) | equipment: \($0.rawEquipment) | muscles: \($0.primaryMuscles.joined(separator: ", "))" }.joined(separator: "\n")
        return AIPrompts.text("workout.draft", [
            "today": StrengthWorkoutDate.key(for: .now),
            "selected_date": StrengthWorkoutDate.key(for: selectedDate),
            "weight_unit": unit.rawValue,
            "catalog": catalog,
            "description_json": encoded,
        ])
    }
}

struct WorkoutTextExercise: Identifiable, Codable {
    var id = UUID()
    var exerciseID: String?
    var name: String
    var minutes = ""
    var unit = "kg"
    var intensity = "moderate"
    var sets: [WorkoutTextSet] = []
    var distanceMeters: Double?

    var cardioSport: CardioSport? { exerciseID.flatMap(CardioDistance.sport(itemID:)) }
    /// Nil for an exercise that has none, whatever the AI said.
    var distance: Double? { cardioSport == nil ? nil : CardioDistance.valid(distanceMeters) }
}
struct WorkoutTextSet: Identifiable, Codable {
    var id = UUID()
    var weight = ""
    var reps = ""
    var rpe = ""
}
enum WorkoutTextError: LocalizedError {
    case invalid(String)
    var errorDescription: String? {
        switch self { case .invalid(let message): return message }
    }
}

struct WorkoutClarification: LocalizedError {
    let question: String
    let options: [String]
    var errorDescription: String? { question }

    init(question: String, options: [String] = []) {
        self.question = String(question.prefix(500))
        var seen = Set<String>()
        let cleaned = options.map { String($0.trimmingCharacters(in: .whitespacesAndNewlines).prefix(80)) }
            .filter { !$0.isEmpty && seen.insert($0).inserted }
        self.options = cleaned.isEmpty
            ? ["Barbell", "Dumbbells", "Machine", "Seated", "Standing"].filter { question.localizedCaseInsensitiveContains($0) }.prefix(4).map { $0 }
            : Array(cleaned.prefix(4))
    }
}

struct WorkoutFollowUp: Codable, Equatable {
    let question: String
    let answer: String
}

struct WorkoutConversation: Codable {
    let original: String
    var turns: [WorkoutFollowUp] = []

    func answering(question: String, answer: String) throws -> Self {
        let reply = answer.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !reply.isEmpty, reply.count <= 500 else { throw WorkoutTextError.invalid(String(localized: "Reply in up to 500 characters.")) }
        guard turns.count < 6 else { throw WorkoutTextError.invalid(String(localized: "Please start over with the details gathered so far.")) }
        var result = self
        result.turns.append(WorkoutFollowUp(question: String(question.prefix(500)), answer: reply))
        return result
    }

    func requestDescription() throws -> String {
        guard !turns.isEmpty else { return original }
        let value: [String: Any] = ["original_workout": original,
            "follow_ups": turns.map { ["question": $0.question, "answer": $0.answer] }]
        return String(decoding: try JSONSerialization.data(withJSONObject: value), as: UTF8.self)
    }
}
