import CryptoKit
import Foundation
import Network
import Testing
@testable import calorietracker

/// Settings → Connect to Computer: the encryption every platform shares, and what a computer may
/// change with and without a tap on the phone.
@MainActor
struct ComputerLinkTests {
    // MARK: Encryption

    @Test func encryptionMatchesTheSharedExample() throws {
        let example = try SharedExample.load("computer-link")
        func data(_ value: SharedExample) throws -> Data {
            let text = try #require(value.string)
            return try #require(Data(base64Encoded: text))
        }
        func raw(_ key: SymmetricKey) -> Data { key.withUnsafeBytes { Data($0) } }
        let phone = try P256.KeyAgreement.PrivateKey(rawRepresentation: data(example.phonePrivateKey))
        let phoneKey = phone.publicKey.x963Representation, computerKey = try data(example.computerKey)
        #expect(phoneKey == (try data(example.phoneKey)))
        let shared = try ComputerLinkCrypto.sharedSecret(phone, with: computerKey)

        let pair = example.pair
        let phoneNonce = try data(pair.phoneNonce)
        #expect(ComputerLinkCrypto.commitment(phoneKey: phoneKey, computerKey: computerKey, phoneNonce: phoneNonce) == (try data(pair.commit)))
        #expect(ComputerLinkCrypto.code(
            computerKey: computerKey, phoneKey: phoneKey, computerNonce: try data(pair.computerNonce), phoneNonce: phoneNonce
        ) == pair.code.string)
        let pairKeys = ComputerLinkCrypto.keys(input: shared, plainMessages: pair.plain.list.map { Data($0.string!.utf8) }, info: "fudai pair")
        #expect(raw(pairKeys.fromComputer) == (try data(pair.toPhone)))
        #expect(raw(pairKeys.toComputer) == (try data(pair.toComputer)))

        let session = example.session
        let keys = ComputerLinkCrypto.keys(
            input: shared + (try data(session.secret)), plainMessages: session.plain.list.map { Data($0.string!.utf8) }, info: "fudai session"
        )
        #expect(raw(keys.fromComputer) == (try data(session.toPhone)))
        #expect(raw(keys.toComputer) == (try data(session.toComputer)))
        for message in session.sealed.list {
            let index = try #require(message.counter.value as? Int), text = try #require(message.plain.string)
            let counter = UInt64(index), plain = Data(text.utf8)
            let sealed = try data(message.sealed)
            #expect(try ComputerLinkCrypto.seal(plain, key: keys.fromComputer, counter: counter) == sealed)
            #expect(try ComputerLinkCrypto.open(sealed, key: keys.fromComputer, counter: counter) == plain)
            // A repeated or changed message doesn't open.
            #expect(throws: (any Error).self) { try ComputerLinkCrypto.open(sealed, key: keys.fromComputer, counter: counter + 1) }
        }
    }

    @Test func aComputersNameIsOneShortLine() {
        #expect(ComputerLink.cleanName("  Zoë’s\nMacBook\u{202E} ") == "Zoë’sMacBook")
        #expect(ComputerLink.cleanName(String(repeating: "a", count: 90)).count == 40)
        #expect(!ComputerLink.cleanName("\u{200B}\n").isEmpty)
    }

    @Test func tailscaleAddressesAreTold() throws {
        for (text, isTailscale) in [
            ("100.64.0.1", true), ("100.127.255.254", true), ("::ffff:100.100.1.2", true), ("fd7a:115c:a1e0::ca33:8f36", true),
            ("100.63.0.1", false), ("100.128.0.1", false), ("192.168.1.4", false), ("fd7a:115c:a1e1::1", false),
        ] {
            #expect(ComputerLinkAddress.isTailscale(NWEndpoint.Host(text)) == isTailscale, "\(text)")
        }
    }

    // MARK: Actions

    @MainActor
    private final class Phone {
        let harness = VoiceAssistantHarness(confirmSaves: true)
        let measurements = BodyMeasurementStore()
        var answer = ComputerLinkAnswer.allowed
        var asked: [String] = []
        var hasWorkouts = true
        lazy var actions = ComputerLinkActions(
            stores: harness.executor.stores, measurements: measurements, defaults: harness.defaults,
            workoutDiaryEnabled: { [unowned self] in hasWorkouts }, now: { [harness] in harness.now }
        )

        func run(_ name: String, _ arguments: [String: Any] = [:]) async -> [String: Any] {
            await actions.run(name, arguments) { text, _ in
                self.asked.append(text)
                return self.answer
            }
        }
    }

    @Test func everyToolRunsAndNutrientsAreKnown() async {
        let catalog = ComputerLinkCatalog.bundled
        #expect(catalog.tools.count == 43)
        #expect(Set(catalog.nutrients) == ComputerLinkActions.nutrientFieldNames)
        #expect(Set(catalog.supplementalNutrients).count == 12)
        #expect(catalog.tools.allSatisfy { $0.asks == [.delete, .setting].contains($0.kind) })
        let phone = Phone()
        phone.answer = .declined
        // The pretend app has no Health or insights for `CoachAppData`; its own tests cover those tools.
        for tool in catalog.tools where tool.kind != .show && !CoachAppData.toolNames.contains(tool.name) {
            let result = await phone.run(tool.name)
            #expect((result["message"] as? String)?.hasPrefix("Unknown tool") != true, "\(tool.name) has no handler")
        }
        phone.hasWorkouts = false
        #expect(phone.actions.availableTools.allSatisfy { !$0.needsWorkoutDiary })
        #expect(await phone.run("log_cardio", ["activity": "running", "minutes": 20])["error"] as? String == "workout_diary_off")
    }

    @Test func aMealIsLoggedWithItsNutrientsAndCorrected() async throws {
        let phone = Phone()
        let food: [String: Any] = [
            "name": "Dal", "calories": 240, "protein_g": 14.5, "carbs_g": 35, "fat_g": 5, "grams": 300, "emoji": "🍲",
            "nutrients": ["fiber": 9, "sodium": 480, "thiamin": 0.3],
        ]
        let logged = await phone.run("log_meal", ["foods": [food, ["name": "Rice", "calories": 200, "protein_g": 4, "carbs_g": 44, "fat_g": 0.5]], "meal": "lunch"])
        #expect(logged["ok"] as? Bool == true)
        #expect((logged["day_totals"] as? [String: Any])?["calories"] as? Int == 440)
        #expect(phone.asked.isEmpty)
        let dal = try #require(phone.harness.food.entries.first { $0.name == "Dal" })
        #expect(dal.mealType == .lunch && dal.fiber == 9 && dal.sodium == 480 && dal.servingSizeGrams == 300)
        #expect(dal.supplementalNutrients["thiamin"] == 0.3)

        let updated = await phone.run("update_food_entry", ["entry_id": dal.id.uuidString, "servings": 2, "nutrients": ["fiber": 20]])
        #expect(updated["ok"] as? Bool == true)
        let doubled = try #require(phone.harness.food.entries.first { $0.id == dal.id })
        #expect(doubled.calories == 480 && doubled.fiber == 20 && doubled.sodium == 960)

        // One bad food saves none of them.
        let bad = await phone.run("log_meal", ["foods": [food, ["name": "Tea", "calories": -1]]])
        #expect(bad["error"] as? String == "invalid_arguments")
        #expect(phone.harness.food.entries.count == 2)
    }

    @Test func deletesWaitForATapThatOnlyThePhoneCanGive() async throws {
        let phone = Phone()
        let toast = phone.harness.addFood("Toast", calories: 120)
        phone.answer = .declined
        let refused = await phone.run("delete_food_entry", ["entry_id": toast.id.uuidString, "user_confirmed": true])
        #expect(refused["error"] as? String == "declined")
        #expect(phone.harness.food.entries.count == 1)
        #expect(phone.asked.count == 1)
        phone.answer = .allowed
        #expect(await phone.run("delete_food_entry", ["entry_id": toast.id.uuidString])["ok"] as? Bool == true)
        #expect(phone.harness.food.entries.isEmpty)

        _ = await phone.run("log_water", ["amount": 500, "unit": "ml"])
        let today = VoiceAssistantParsing.isoDay(phone.harness.now)
        let list = await phone.run("list_entries", ["kind": "water", "from": today, "to": today])
        let id = try #require((list["entries"] as? [[String: Any]])?.first?["entry_id"] as? String)
        phone.answer = .noAnswer
        #expect(await phone.run("delete_entry", ["kind": "water", "entry_id": id])["error"] as? String == "timeout")
        #expect(phone.harness.water.entries.count == 1)
        phone.answer = .allowed
        #expect(await phone.run("delete_entry", ["kind": "water", "entry_id": id])["ok"] as? Bool == true)
        #expect(phone.harness.water.entries.isEmpty)
    }

    @Test func settingsAndProfileAskAndFollowTheAppsRules() async throws {
        let phone = Phone()
        phone.answer = .declined
        #expect(await phone.run("update_setting", ["key": "water_tracking", "value": "true"])["error"] as? String == "declined")
        #expect(!phone.harness.defaults.bool(forKey: WaterSettings.enabledKey))
        phone.answer = .allowed
        #expect(await phone.run("update_setting", ["key": "water_tracking", "value": "true"])["ok"] as? Bool == true)
        #expect(phone.harness.defaults.bool(forKey: WaterSettings.enabledKey))
        #expect(await phone.run("update_setting", ["key": "assistant_confirm_saves", "value": "false"])["error"] as? String == "unsupported")

        let weight = phone.harness.profile.weightKg
        #expect(await phone.run("update_profile", ["field": "goal", "value": "lose"])["ok"] as? Bool == true)
        #expect(await phone.run("update_profile", ["field": "goal_weight_kg", "value": "\(weight + 5)"])["error"] as? String == "invalid_arguments")
        #expect(await phone.run("update_profile", ["field": "goal_weight_kg", "value": "\(weight - 5)"])["ok"] as? Bool == true)
        #expect(phone.harness.profile.goalWeightKg == weight - 5)
        // The old target no longer fits.
        #expect(await phone.run("update_profile", ["field": "goal", "value": "gain"])["ok"] as? Bool == true)
        #expect(phone.harness.profile.goalWeightKg == nil && phone.harness.profile.weeklyChangeKg != nil)
        let settings = await phone.run("get_settings")
        #expect((settings["profile"] as? [String: Any])?["goal"] as? String == "gain")
    }

    @Test func aWorkoutIsLoggedWithoutThePhonesAI() async throws {
        let phone = Phone()
        let library = phone.harness.workouts.exerciseLibrary.exercises
        let bench = try #require(library.first { $0.name.contains("Bench Press") })
        let result = await phone.run("log_workout", ["exercises": [
            ["catalog_id": bench.id, "sets": [["reps": 8, "weight": 60], ["reps": 6, "weight": 65, "rpe": 8]]],
            ["name": "Garden work", "minutes": 25],
        ]])
        #expect(result["ok"] as? Bool == true, "\(result)")
        #expect(phone.harness.workouts.exercises(for: phone.harness.now).count == 2)
        // Sets of an exercise that isn't in the library are refused with a question.
        #expect(await phone.run("log_workout", ["exercises": [["name": "Bench", "sets": [["reps": 8]]]]])["ok"] as? Bool == false)
    }
}
