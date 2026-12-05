import AudioToolbox
import CoreBluetooth
import Foundation
import Observation
import UIKit

/// Reads the user's weight from their Bluetooth scale while the app is open, and
/// logs it.
///
/// It only ever listens. Scales that broadcast are read from their advertisements;
/// the others are connected to and their notifications subscribed to. No command
/// is ever sent to a scale, so its settings stay as they are, and a connected
/// scale is let go within seconds so its own app can reach it.
@MainActor
@Observable
final class BluetoothScaleManager: NSObject {
    static let enabledKey = "bluetoothScaleEnabled"
    /// The scale chosen on this phone. Its identifier means nothing on another
    /// device, so the key is left out of iCloud backups (`CloudBackupPolicy`).
    static let pairedScaleKey = "bluetoothScalePairedScale"

    struct PairedScale: Codable, Equatable {
        let id: UUID
        var name: String
        var family: ScaleFamily
        /// True once this scale's time stamps have agreed with the phone's clock,
        /// which is what lets a weigh-in it stored earlier be told from the one
        /// being taken now (see `ScaleClock`). Nil for a scale that sends no time
        /// stamp, or whose clock has never agreed.
        var clockAgrees: Bool? = nil
    }

    /// A scale heard during a search.
    struct Candidate: Identifiable, Equatable {
        let id: UUID
        var name: String
        var family: ScaleFamily
        /// The weight it is broadcasting right now; nil for scales that have to be
        /// connected to before they report one.
        var weightKg: Double?
        var signal: Int
    }

    enum Availability: Equatable {
        /// Bluetooth has not been asked for yet, or has not answered.
        case unknown
        case ready
        case poweredOff
        case unauthorized
        case unsupported
    }

    /// What the app shows after a weigh-in.
    enum Notice: Equatable {
        case logged(entryID: UUID, weightKg: Double)
        /// Too far from the last known weight to log without asking.
        case needsConfirmation(weightKg: Double)
    }

    private(set) var availability: Availability = .unknown
    private(set) var isEnabled: Bool
    private(set) var pairedScale: PairedScale?
    private(set) var isSearching = false
    private(set) var candidates: [Candidate] = []
    /// The weight the paired scale is showing while someone stands on it.
    private(set) var liveWeightKg: Double?
    /// True while the chosen scale is being heard: awake and in range, with or
    /// without anyone on it.
    private(set) var hearsScale = false
    private(set) var notice: Notice?
    /// The body fat logged with the weigh-in the notice is about, as a fraction.
    private(set) var loggedBodyFat: Double?
    /// True once everything the scale gives for this weigh-in is in: the weight, and
    /// the body measurement where the scale sends one. The moment to step off.
    private(set) var weighInComplete = false
    /// True when the scale tried to measure the body for this weigh-in and could
    /// not (socks, shoes).
    private(set) var bodyFatUnreadable = false
    @ObservationIgnored private var completion: Task<Void, Never>?
    /// How long a scale gets to follow the weight with its body measurement before
    /// the weigh-in counts as complete without one.
    static let bodyMeasurementPatience: TimeInterval = 4

    /// How long the "Logged" notice and its Undo stay up.
    static let loggedNoticeDuration: TimeInterval = 8
    static let confirmationNoticeDuration: TimeInterval = 90
    /// After a weigh-in from a connected scale the link is dropped, and not
    /// reopened for a while, so the scale's own app can reach it.
    static let disconnectAfterReading: TimeInterval = 5
    static let reconnectCooldown: TimeInterval = 60
    static let connectionTimeout: TimeInterval = 12
    /// A connection that has brought no weight for this long is given up, with the
    /// same wait before the next one. A scale that waits to be asked for its
    /// weight, or speaks a format that is not read yet, is not kept from its own app.
    static let silentLinkDeadline: TimeInterval = 30
    /// However a connection ended, the next one waits at least this long, so a
    /// scale that drops the link straight away is not connected to over and over.
    static let retryPause: TimeInterval = 10
    /// How long a weigh-in whose time stamp does not say "now" waits for the scale
    /// to follow it with a newer one (see `ScaleClock`).
    static let stampedReadingPatience: TimeInterval = 8
    /// How many advertisements of a scale with nobody on it are heard before it
    /// is offered in a search.
    static let idleSightingsBeforeOffering = 3

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private weak var weightStore: WeightStore?
    @ObservationIgnored private weak var bodyFatStore: BodyFatStore?
    /// The weigh-in last logged from the scale, which a body measurement that
    /// follows it belongs to.
    @ObservationIgnored private var lastLogged: (entryID: UUID, weightKg: Double, at: Date)?
    /// The body measurement last heard. It can also come ahead of the weigh-in
    /// being logged, when that waits for the user's answer.
    /// `forKg` is the weight the scale was showing: the measurement is that weigh-in's.
    @ObservationIgnored private var lastImpedance: (ohms: Double, at: Date, forKg: Double?)?
    /// The weight in the scale's last frame.
    @ObservationIgnored private var lastHeardKg: Double?
    /// The weights this object added itself. Undo takes back only those; a weight
    /// that was in the history already stays.
    @ObservationIgnored private var addedWeights: Set<UUID> = []
    /// The body fat logged with a weigh-in, and what the profile held before it, by
    /// the weigh-in's id.
    @ObservationIgnored private var addedBodyFat: [UUID: (id: UUID, fraction: Double, profileBefore: Double?)] = [:]
    /// Weigh-ins whose body fat is settled: logged, or left alone because one was just logged.
    @ObservationIgnored private var bodyFatSettled: Set<UUID> = []
    @ObservationIgnored private var central: CBCentralManager?
    @ObservationIgnored private var isSceneActive = false
    @ObservationIgnored private var isScanning = false
    @ObservationIgnored private var link: CBPeripheral?
    /// When the connection last brought a weight (or was opened).
    @ObservationIgnored private var linkHeardAt = Date.distantPast
    @ObservationIgnored private var linkWatch: Task<Void, Never>?
    @ObservationIgnored private var reconnectAllowedAt = Date.distantPast
    @ObservationIgnored private var notifications = ScaleDecoder.Notifications()
    @ObservationIgnored private var detector = ScaleWeighInDetector()
    @ObservationIgnored private var heard: [UUID: HeardDevice] = [:]
    /// What the last connection found and received, and the scale it was to, for
    /// the details a user can copy when the scale connects but no weight is read.
    @ObservationIgnored private var linkNotes = LinkNotes()
    @ObservationIgnored private var linkNotesScale: UUID?
    @ObservationIgnored private var noticeExpiry: Task<Void, Never>?
    /// True while the question on screen is about a weigh-in the scale's clock
    /// called an old one.
    @ObservationIgnored private var questionIsAboutStoredWeighIn = false
    @ObservationIgnored private var liveWeightExpiry: Task<Void, Never>?
    @ObservationIgnored private var profileWeightBeforeLog: Double?
    /// A weigh-in whose time stamp did not say "now", waiting until `until` to see
    /// whether the scale follows it with a newer one.
    @ObservationIgnored private var held: (frame: ScaleFrame, stampedAt: Date, until: Date)?
    @ObservationIgnored private var heldPatience: Task<Void, Never>?
    /// When that wait ends; nil while nothing is held. Read by tests.
    var heldReadingDeadline: Date? { held?.until }
    @ObservationIgnored private var scaleHeardAt = Date.distantPast
    @ObservationIgnored private var scaleReadAt = Date.distantPast
    @ObservationIgnored private var presenceWatch: Task<Void, Never>?
    /// How long after its last advertisement the chosen scale still counts as heard.
    static let presenceTimeout: TimeInterval = 6
    /// A weight after this long without one starts a new record of what the scale sent.
    static let newTraceAfter: TimeInterval = 30

    /// What one device sent during a search, kept for the candidate list and for
    /// the details a user can copy when their scale is not recognised.
    struct HeardDevice: Equatable {
        var name: String
        var services: [String]
        var manufacturerData: String
        var serviceData: String
        var signal: Int
        var connectable: Bool
        var count = 0
        var decoded = 0
        /// Advertisements with the shape of a known scale format and nobody on the scale.
        var recognised = 0
        /// The last advertisement a weight was read from, and that weight.
        var lastRead = ""
    }

    /// A short running record of one connection: the services found and the frames
    /// received. A frame that repeats is counted instead of listed again. A long
    /// connection keeps its start (what the scale offers and says first) and its
    /// latest frames (where the settled weight is), and drops the middle.
    nonisolated struct LinkNotes: Equatable, Sendable {
        static let startLimit = 60
        static let latestLimit = 30
        private var start: [String] = []
        private var latest: [String] = []
        private var dropped = 0
        private var lastLine = ""
        private var repeats = 1

        var lines: [String] {
            dropped > 0 ? start + ["(\(dropped) more)"] + latest : start + latest
        }

        mutating func add(_ line: String) {
            if line == lastLine, !start.isEmpty {
                repeats += 1
                let counted = "\(line) x\(repeats)"
                if latest.isEmpty {
                    start[start.count - 1] = counted
                } else {
                    latest[latest.count - 1] = counted
                }
                return
            }
            lastLine = line
            repeats = 1
            if start.count < Self.startLimit {
                start.append(line)
            } else {
                latest.append(line)
                if latest.count > Self.latestLimit {
                    latest.removeFirst()
                    dropped += 1
                }
            }
        }
    }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        isEnabled = defaults.bool(forKey: Self.enabledKey)
        pairedScale = Self.savedScale(in: defaults)
        super.init()
    }

    private static func savedScale(in defaults: UserDefaults) -> PairedScale? {
        defaults.data(forKey: pairedScaleKey).flatMap { try? JSONDecoder().decode(PairedScale.self, from: $0) }
    }

    // MARK: - Wiring

    func attach(weightStore: WeightStore, bodyFatStore: BodyFatStore? = nil) {
        self.weightStore = weightStore
        self.bodyFatStore = bodyFatStore
    }

    /// The scale is only listened to while the app is in front. The caller counts
    /// "inactive" as in front: the Bluetooth permission prompt makes the app inactive,
    /// and a search must survive it.
    func setSceneActive(_ active: Bool) {
        guard isSceneActive != active else { return }
        isSceneActive = active
        if !active {
            endSearch()
            // A weigh-in still waiting for a newer one is decided now, not whenever
            // the app is next in front.
            stampedReadingPatienceEnded()
            liveWeightKg = nil
        }
        refresh()
    }

    // MARK: - Settings

    func setEnabled(_ enabled: Bool) {
        guard isEnabled != enabled else { return }
        defaults.set(enabled, forKey: Self.enabledKey)
        enabledChanged(to: enabled)
    }

    private func enabledChanged(to enabled: Bool) {
        isEnabled = enabled
        if !enabled {
            endSearch()
            liveWeightKg = nil
            dropUnansweredReadings()
        }
        refresh()
    }

    /// A restored backup rewrites the saved switch underneath this object. (The
    /// chosen scale is never part of a backup, but it is read again all the same.)
    func reloadFromDefaults() {
        let scale = Self.savedScale(in: defaults)
        if scale != pairedScale {
            pairedScale = scale
            chosenScaleChanged()
        }
        let enabled = defaults.bool(forKey: Self.enabledKey)
        if enabled != isEnabled {
            enabledChanged(to: enabled)
        } else {
            refresh()
        }
    }

    func beginSearch() {
        guard !isSearching else { return }
        heard = [:]
        candidates = []
        isSearching = true
        refresh()
    }

    func endSearch() {
        guard isSearching else { return }
        isSearching = false
        refresh()
    }

    private func remember(_ scale: PairedScale) {
        pairedScale = scale
        if let data = try? JSONEncoder().encode(scale) {
            defaults.set(data, forKey: Self.pairedScaleKey)
        }
    }

    func pair(_ candidate: Candidate) {
        remember(PairedScale(id: candidate.id, name: candidate.name, family: candidate.family))
        chosenScaleChanged()
        endSearch()
        refresh()
    }

    func forgetScale() {
        pairedScale = nil
        defaults.removeObject(forKey: Self.pairedScaleKey)
        chosenScaleChanged()
        refresh()
    }

    /// "Delete All Data" wipes the defaults; this clears what is held in memory.
    func resetAfterDeleteAllData() {
        isEnabled = false
        pairedScale = nil
        isSearching = false
        candidates = []
        heard = [:]
        chosenScaleChanged()
        clearNotice()
        refresh()
    }

    /// Whatever was being worked out about the previous scale ends with it.
    private func chosenScaleChanged() {
        detector = ScaleWeighInDetector()
        lastLogged = nil
        lastImpedance = nil
        liveWeightKg = nil
        hearsScale = false
        scaleHeardAt = .distantPast
        scaleReadAt = .distantPast
        dropUnansweredReadings()
        if let link {
            giveUp(on: link, "another scale was chosen, or none")
        }
        reconnectAllowedAt = .distantPast
        // The record of the last connection was the previous scale's.
        linkNotes = LinkNotes()
        linkNotesScale = nil
    }

    /// A question about a reading, and a reading still waiting to be judged, belong
    /// to the scale and the switch they came from, and end with them. A weigh-in
    /// that was already logged keeps its Undo.
    private func dropUnansweredReadings() {
        if case .needsConfirmation = notice { clearNotice() }
        heldPatience?.cancel()
        heldPatience = nil
        held = nil
    }

    // MARK: - Notices

    /// Logs the reading the user was asked about.
    func confirmPendingReading() {
        guard case .needsConfirmation(let weightKg) = notice else { return }
        let wasCalledOld = questionIsAboutStoredWeighIn
        clearNotice()
        // The user says a weigh-in the scale's clock called an old one is today's,
        // so that clock is no longer one to go by.
        if wasCalledOld { setClockAgrees(false) }
        // The question can stand for a while. If the same weigh-in reached the
        // history meanwhile (typed in, or imported), it is not logged again.
        // Its body measurement goes with the entry that is there.
        guard decision(for: weightKg, at: .now) != .alreadyLogged else {
            adoptExistingWeighIn(weightKg, at: .now)
            return
        }
        log(weightKg)
    }

    func dismissNotice() {
        // A weigh-in the user says is not theirs takes its body measurement with it.
        if case .needsConfirmation = notice { lastImpedance = nil }
        clearNotice()
    }

    func undoLoggedReading() {
        guard case .logged(let entryID, let weightKg) = notice else { return }
        clearNotice()
        // Stepping on again has to count, even at the same weight.
        detector.withdrawLastReading()
        // The body fat that was logged with it goes with it.
        if let logged = addedBodyFat.removeValue(forKey: entryID), let fats = bodyFatStore,
           let fat = fats.entries.first(where: { $0.id == logged.id }) {
            // Weighing again may log body fat for this entry afresh.
            bodyFatSettled.remove(entryID)
            fats.deleteEntry(fat)
            // The store leaves the profile alone when its last reading is deleted.
            if fats.entries.isEmpty, var profile = UserProfile.load(),
               let held = profile.bodyFatPercentage, abs(held - logged.fraction) < 0.0005 {
                profile.bodyFatPercentage = logged.profileBefore
                profile.save()
            }
        }
        if lastLogged?.entryID == entryID { lastLogged = nil }
        // What the scale measured belonged to the weigh-in that is being taken back.
        lastImpedance = nil
        guard addedWeights.remove(entryID) != nil else { return }
        guard let store = weightStore, let entry = store.entries.first(where: { $0.id == entryID }) else { return }
        store.deleteEntry(entry)
        // The store leaves the profile alone when its last reading is deleted.
        if store.entries.isEmpty, let previous = profileWeightBeforeLog,
           var profile = UserProfile.load(), abs(profile.weightKg - weightKg) < 0.01 {
            profile.weightKg = previous
            profile.save()
        }
    }

    private func clearNotice() {
        noticeExpiry?.cancel()
        noticeExpiry = nil
        notice = nil
        loggedBodyFat = nil
        weighInComplete = false
        bodyFatUnreadable = false
        completion?.cancel()
        completion = nil
        questionIsAboutStoredWeighIn = false
    }

    private func show(_ newNotice: Notice, for duration: TimeInterval, aboutStoredWeighIn: Bool = false) {
        noticeExpiry?.cancel()
        var sameWeighIn = false
        if case .logged(let previous, _) = notice, case .logged(let next, _) = newNotice { sameWeighIn = previous == next }
        if !sameWeighIn {
            // What was said about the weigh-in before this one does not carry over.
            completion?.cancel()
            completion = nil
            loggedBodyFat = nil
            weighInComplete = false
            bodyFatUnreadable = false
        }
        notice = newNotice
        questionIsAboutStoredWeighIn = aboutStoredWeighIn
        noticeExpiry = Task { [weak self] in
            try? await Task.sleep(for: .seconds(duration))
            guard !Task.isCancelled, let self, self.notice == newNotice else { return }
            self.clearNotice()
        }
    }

    // MARK: - Readings

    /// The chosen scale reported a weight. Everything the Bluetooth callbacks hear
    /// from it ends up here; it is not private so tests can stand in for a scale.
    func receive(_ frame: ScaleFrame, at now: Date = .now) {
        guard let stampedAt = frame.stampedAt else {
            take(frame, at: now)
            return
        }
        if ScaleClock.saysNow(stampedAt, at: now) {
            // The weigh-in happening now, so anything still held was stored earlier.
            setClockAgrees(true)
            heldPatience?.cancel()
            heldPatience = nil
            held = nil
            take(frame, at: now)
        } else if let waiting = held {
            // Of several weigh-ins only the one stamped last can be the one happening
            // now. The wait keeps running from the first of them, so a scale that goes
            // on repeating itself does not put the answer off.
            if stampedAt >= waiting.stampedAt {
                held = (frame, stampedAt, waiting.until)
            }
        } else {
            // It may be the weigh-in happening now, unless the scale follows it with a
            // newer one.
            held = (frame, stampedAt, now.addingTimeInterval(Self.stampedReadingPatience))
            heldPatience?.cancel()
            heldPatience = Task { [weak self] in
                try? await Task.sleep(for: .seconds(Self.stampedReadingPatience))
                guard !Task.isCancelled else { return }
                self?.stampedReadingPatienceEnded()
            }
        }
    }

    /// The scale sent nothing newer than the weigh-in that was held. Not private so
    /// tests can end the wait.
    func stampedReadingPatienceEnded(at now: Date = .now) {
        heldPatience?.cancel()
        heldPatience = nil
        guard let waiting = held else { return }
        held = nil
        if pairedScale?.clockAgrees == true {
            // This scale's clock has agreed with the phone's before, so the weigh-in
            // was stored earlier, unless the clock has been reset since (a battery
            // change). Only the user can tell which.
            askAboutStored(waiting.frame, at: now)
        } else {
            // A clock that has never agreed says nothing: taken as happening now.
            take(waiting.frame, at: now)
        }
    }

    private func take(_ frame: ScaleFrame, at now: Date) {
        lastHeardKg = frame.weightKg
        liveWeightKg = frame.weightKg
        liveWeightExpiry?.cancel()
        liveWeightExpiry = Task { [weak self] in
            try? await Task.sleep(for: .seconds(6))
            guard !Task.isCancelled else { return }
            self?.liveWeightKg = nil
        }
        guard let reading = detector.take(frame, at: now) else { return }
        finished(reading, at: now)
    }

    private func finished(_ reading: ScaleWeighInDetector.Reading, at now: Date) {
        if let peripheral = link {
            reconnectAllowedAt = now.addingTimeInterval(Self.reconnectCooldown)
            Task { [weak self] in
                try? await Task.sleep(for: .seconds(Self.disconnectAfterReading))
                guard let self, self.link === peripheral else { return }
                self.giveUp(on: peripheral, "let go after the weigh-in")
            }
        }
        let weightKg = Self.toTenGrams(reading.weightKg)
        switch decision(for: weightKg, at: now) {
        case .none:
            break
        case .alreadyLogged:
            // The weight is in the history already (typed in, imported, or read a few
            // minutes ago). The body measurement of this weigh-in still belongs to it.
            adoptExistingWeighIn(weightKg, at: now)
        case .log:
            log(weightKg, at: now)
        case .ask:
            show(.needsConfirmation(weightKg: weightKg), for: Self.confirmationNoticeDuration)
        }
    }

    /// The weigh-in is in the history under another entry. Its body measurement is
    /// logged with that one.
    private func adoptExistingWeighIn(_ weightKg: Double, at now: Date) {
        guard let existing = weightStore?.entries.first(where: {
            abs($0.date.timeIntervalSince(now)) <= ScaleLogDecision.duplicateWindow
                && abs($0.weightKg - weightKg) <= ScaleLogDecision.duplicateKg
        }) else { return }
        lastLogged = (existing.id, weightKg, now)
        logBodyFatIfMeasured(at: now)
    }

    private func askAboutStored(_ frame: ScaleFrame, at now: Date) {
        let weightKg = Self.toTenGrams(frame.weightKg)
        // A notice already on screen is about something more recent than this.
        guard notice == nil, let decision = decision(for: weightKg, at: now), decision != .alreadyLogged else { return }
        show(.needsConfirmation(weightKg: weightKg), for: Self.confirmationNoticeDuration, aboutStoredWeighIn: true)
    }

    /// Nil without a weight history to decide against.
    private func decision(for weightKg: Double, at now: Date) -> ScaleLogDecision? {
        guard let store = weightStore else { return nil }
        return ScaleLogDecision.decide(
            readingKg: weightKg,
            at: now,
            entries: store.entries.map { (date: $0.date, kg: $0.weightKg) },
            profileKg: UserProfile.load()?.weightKg
        )
    }

    nonisolated static func toTenGrams(_ weightKg: Double) -> Double {
        (weightKg * 100).rounded() / 100
    }

    private func setClockAgrees(_ agrees: Bool) {
        guard var scale = pairedScale, scale.clockAgrees != agrees else { return }
        scale.clockAgrees = agrees
        remember(scale)
    }

    private func log(_ weightKg: Double, at date: Date = .now) {
        guard let store = weightStore, !store.isPersistenceBlocked else { return }
        profileWeightBeforeLog = UserProfile.load()?.weightKg
        let entry = WeightEntry(date: date, weightKg: weightKg, source: WeightEntry.bluetoothScaleSource)
        store.addEntry(entry)
        guard store.entries.contains(where: { $0.id == entry.id }) else { return }
        AppHaptics.impact(.medium)
        lastLogged = (entry.id, weightKg, date)
        addedWeights.insert(entry.id)
        show(.logged(entryID: entry.id, weightKg: weightKg), for: Self.loggedNoticeDuration)
        completion = Task { [weak self] in
            try? await Task.sleep(for: .seconds(Self.bodyMeasurementPatience))
            guard !Task.isCancelled, let self else { return }
            // Only this weigh-in's card is called done.
            guard case .logged(let shown, _) = self.notice, shown == entry.id else { return }
            self.completeWeighIn()
        }
        logBodyFatIfMeasured(at: date)
    }

    /// The chosen scale broadcast its body measurement. Not private so tests can
    /// stand in for a scale.
    func receive(impedance ohms: Double, at now: Date = .now) {
        lastImpedance = (ohms, now, lastHeardKg)
        logBodyFatIfMeasured(at: now)
    }

    /// Logs body fat once for a weigh-in that was logged from the scale, when the
    /// scale's body measurement for it has been heard. Either can come first.
    private func logBodyFatIfMeasured(at now: Date) {
        guard let store = bodyFatStore, let weighIn = lastLogged, let measured = lastImpedance,
              !bodyFatSettled.contains(weighIn.entryID),
              abs(measured.at.timeIntervalSince(weighIn.at)) <= ScaleBodyFat.sameWeighIn,
              // Measured while the scale showed this weight; another person's, or
              // another visit's, is not this weigh-in's.
              let forKg = measured.forKg, abs(forKg - weighIn.weightKg) <= ScaleLogDecision.duplicateKg,
              let profile = UserProfile.load() else { return }
        let male: Bool? = profile.gender == .male ? true : (profile.gender == .female ? false : nil)
        guard let fraction = ScaleBodyFat.fraction(
            heightCm: profile.heightCm, weightKg: weighIn.weightKg, ohms: measured.ohms, male: male,
            trained: ScaleBodyFat.isTrained(profile.activityLevel)
        ) else { return }
        // One a weigh-in: a reading typed in or imported in the last minutes stands.
        // Used once: it is this weigh-in's, and no other's.
        lastImpedance = nil
        bodyFatSettled.insert(weighIn.entryID)
        guard !store.entries.contains(where: { abs($0.date.timeIntervalSince(now)) <= ScaleLogDecision.duplicateWindow }) else { return }
        let entry = BodyFatEntry(date: weighIn.at, bodyFatFraction: fraction, source: WeightEntry.bluetoothScaleSource)
        store.addEntry(entry)
        addedBodyFat[weighIn.entryID] = (entry.id, fraction, profile.bodyFatPercentage)
        // The card that is up for this weigh-in says so, and stays up a little longer.
        if case .logged(let entryID, _) = notice, entryID != weighIn.entryID { return }
        if case .needsConfirmation = notice { return }
        show(.logged(entryID: weighIn.entryID, weightKg: weighIn.weightKg), for: Self.loggedNoticeDuration)
        loggedBodyFat = fraction
        completeWeighIn()
    }

    /// The scale tried to measure the body and could not. Said beside the weigh-in
    /// that is up. Not private so tests can stand in for a scale.
    func bodyMeasurementFailed() {
        guard case .logged = notice, loggedBodyFat == nil, !bodyFatUnreadable else { return }
        bodyFatUnreadable = true
        completeWeighIn()
    }

    /// Everything is in: says so with a sound, once, so the user knows to step off
    /// without looking at the phone.
    private func completeWeighIn() {
        completion?.cancel()
        completion = nil
        // Only a weigh-in that was logged is finished; one still being asked about is not.
        guard !weighInComplete, case .logged = notice else { return }
        weighInComplete = true
        guard !SimulatorTestEnvironment.isRunningTests else { return }
        AudioServicesPlaySystemSound(1057)
        AppHaptics.impact(.medium)
    }

    // MARK: - Bluetooth

    /// Starts or stops listening to match what is wanted right now.
    private func refresh() {
        let wanted = isSceneActive && (isSearching || (isEnabled && pairedScale != nil))
        if wanted, central == nil, !SimulatorTestEnvironment.isRunningTests {
            // Creating the manager is what makes iOS ask for Bluetooth access, so it
            // waits until a scale is being searched for or one has been chosen.
            central = CBCentralManager(delegate: self, queue: .main, options: [CBCentralManagerOptionShowPowerAlertKey: false])
        }
        guard let central else { return }
        availability = Self.availability(for: central.state)
        if wanted, central.state == .poweredOn {
            if !isScanning {
                // Duplicates are wanted: a broadcast scale repeats its advertisement with a
                // new weight each time.
                central.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: true])
                isScanning = true
            }
        } else {
            if isScanning, central.state == .poweredOn {
                central.stopScan()
            }
            isScanning = false
            hearsScale = false
            if let link {
                giveUp(on: link, "stopped listening")
            }
        }
    }

    nonisolated static func availability(for state: CBManagerState) -> Availability {
        switch state {
        case .poweredOn: return .ready
        case .poweredOff: return .poweredOff
        case .unauthorized: return .unauthorized
        case .unsupported: return .unsupported
        default: return .unknown
        }
    }

    private func heardAdvertisement(from peripheral: CBPeripheral, _ advertisement: ScaleAdvertisement, connectable: Bool, signal: Int) {
        if heard(advertisement, from: peripheral.identifier, connectable: connectable, signal: signal) {
            open(peripheral)
        }
    }

    /// Everything an advertisement leads to short of opening a connection, which
    /// needs the peripheral itself: true when the chosen scale should be connected
    /// to. Not private so tests can stand in for the radio.
    @discardableResult
    func heard(_ advertisement: ScaleAdvertisement, from id: UUID, connectable: Bool, signal: Int, at now: Date = .now) -> Bool {
        let frame = ScaleDecoder.decode(advertisement: advertisement)
        let connectedFamily = connectable
            ? ScaleDecoder.connectedFamily(serviceUUIDs: advertisement.serviceUUIDs, localName: advertisement.localName)
            : nil
        if isSearching {
            // A scale that is awake with nobody on it is offered too, so it can be
            // chosen without standing on it.
            let idleFamily = frame == nil ? ScaleDecoder.recognise(advertisement: advertisement) : nil
            note(
                id, advertisement, frame: frame, idleFamily: idleFamily,
                connectedFamily: connectedFamily, connectable: connectable, signal: signal
            )
        }
        guard isEnabled, let paired = pairedScale, id == paired.id else { return false }
        heardChosenScale(advertisement, frame: frame, at: now)
        if frame == nil, let ohms = ScaleDecoder.impedance(advertisement: advertisement) {
            receive(impedance: ohms, at: now)
        } else if frame == nil, ScaleDecoder.bodyMeasurementFailed(advertisement: advertisement) {
            bodyMeasurementFailed()
        }
        if let frame {
            // Some boards advertise a connectable service and still only broadcast. Once
            // a broadcast has been read, the scale is remembered as one, and is never
            // connected to.
            if paired.family != frame.family {
                var broadcasting = paired
                broadcasting.family = frame.family
                remember(broadcasting)
            }
            receive(frame, at: now)
            return false
        }
        return connectable && paired.family.needsConnection && link == nil && now >= reconnectAllowedAt
    }

    /// The chosen scale said something, with or without a weight in it: it is awake
    /// and in range. What it said is kept for the copied details, a fresh record for
    /// each weigh-in, so a report shows the latest one whole.
    private func heardChosenScale(_ advertisement: ScaleAdvertisement, frame: ScaleFrame?, at now: Date) {
        scaleHeardAt = now
        if !hearsScale {
            hearsScale = true
            presenceWatch?.cancel()
            presenceWatch = Task { [weak self] in
                while true {
                    try? await Task.sleep(for: .seconds(2))
                    guard !Task.isCancelled, let self, self.hearsScale else { return }
                    if Date.now.timeIntervalSince(self.scaleHeardAt) > Self.presenceTimeout {
                        self.hearsScale = false
                        return
                    }
                }
            }
        }
        guard link == nil, let scale = pairedScale else { return }
        if linkNotesScale != scale.id || (frame != nil && now.timeIntervalSince(scaleReadAt) > Self.newTraceAfter) {
            linkNotes = LinkNotes()
            linkNotesScale = scale.id
        }
        if frame != nil { scaleReadAt = now }
        linkNotes.add(Self.traceLine(advertisement, frame: frame))
    }

    /// One advertisement as a line of the copied details: its bytes, and what was read from them.
    nonisolated static func traceLine(_ advertisement: ScaleAdvertisement, frame: ScaleFrame?) -> String {
        var parts = ["adv"]
        if let data = advertisement.manufacturerData { parts.append(hex(data)) }
        for (uuid, value) in advertisement.serviceData.sorted(by: { $0.key < $1.key }) {
            parts.append("\(uuid)=\(hex(value))")
        }
        if let frame {
            let state = frame.isStable.map { $0 ? "locked" : "settling" } ?? "unflagged"
            parts.append("\(frame.weightKg)kg \(state)")
        } else {
            parts.append("-")
        }
        return parts.joined(separator: " ")
    }

    private func note(
        _ id: UUID,
        _ advertisement: ScaleAdvertisement,
        frame: ScaleFrame?,
        idleFamily: ScaleFamily?,
        connectedFamily: ScaleFamily?,
        connectable: Bool,
        signal: Int
    ) {
        var device = heard[id] ?? HeardDevice(name: "", services: [], manufacturerData: "", serviceData: "", signal: signal, connectable: connectable)
        if let name = advertisement.localName, !name.isEmpty { device.name = name }
        if !advertisement.serviceUUIDs.isEmpty { device.services = advertisement.serviceUUIDs }
        if let data = advertisement.manufacturerData { device.manufacturerData = Self.hex(data) }
        if !advertisement.serviceData.isEmpty {
            device.serviceData = advertisement.serviceData.sorted { $0.key < $1.key }.map { "\($0.key)=\(Self.hex($0.value))" }.joined(separator: " ")
        }
        device.signal = signal
        device.connectable = device.connectable || connectable
        device.count += 1
        if let frame {
            device.decoded += 1
            device.lastRead = Self.traceLine(advertisement, frame: frame)
        }
        if idleFamily != nil { device.recognised += 1 }
        // Bound what a long search in a busy place can hold on to.
        guard heard[id] != nil || heard.count < 80 else { return }
        heard[id] = device

        // A broadcast has to be read twice before it is offered: one frame from some
        // other device can look like a scale by chance, two in a row do not. A scale
        // with nobody on it has only its shape to go by, so it takes one more.
        let family: ScaleFamily
        if let frame, device.decoded >= 2 {
            family = frame.family
        } else if let connectedFamily {
            family = connectedFamily
        } else if let idleFamily, device.recognised + device.decoded >= Self.idleSightingsBeforeOffering {
            family = idleFamily
        } else {
            return
        }
        let candidate = Candidate(id: id, name: device.name, family: family, weightKg: frame?.weightKg, signal: signal)
        if let index = candidates.firstIndex(where: { $0.id == id }) {
            // Keep the last weight on screen between frames that carry none.
            var updated = candidate
            if updated.weightKg == nil { updated.weightKg = candidates[index].weightKg }
            if candidates[index] != updated { candidates[index] = updated }
        } else {
            candidates.append(candidate)
        }
    }

    private func open(_ peripheral: CBPeripheral) {
        guard let central else { return }
        link = peripheral
        linkHeardAt = .now
        notifications = ScaleDecoder.Notifications()
        linkNotes = LinkNotes()
        linkNotesScale = peripheral.identifier
        linkNotes.add("connecting to \(peripheral.name ?? "-")")
        peripheral.delegate = self
        central.connect(peripheral, options: nil)
        // One watch per connection: first that it opens at all, then that it goes
        // on bringing weights. A weigh-in that finishes ends it sooner (`finished`).
        linkWatch?.cancel()
        linkWatch = Task { [weak self] in
            var wait = Self.connectionTimeout
            while true {
                try? await Task.sleep(for: .seconds(wait))
                guard !Task.isCancelled, let self, self.link === peripheral else { return }
                guard peripheral.state == .connected else {
                    self.giveUp(on: peripheral, "gave up connecting after \(Int(Self.connectionTimeout)) s")
                    return
                }
                let quiet = Date.now.timeIntervalSince(self.linkHeardAt)
                guard quiet < Self.silentLinkDeadline else {
                    self.reconnectAllowedAt = Date.now.addingTimeInterval(Self.reconnectCooldown)
                    self.giveUp(on: peripheral, "no weight for \(Int(Self.silentLinkDeadline)) s")
                    return
                }
                wait = Self.silentLinkDeadline - quiet
            }
        }
    }

    /// Lets go of the scale, whatever state the connection is in.
    private func giveUp(on peripheral: CBPeripheral, _ reason: String) {
        central?.cancelPeripheralConnection(peripheral)
        linkClosed(peripheral, reason)
    }

    private func linkClosed(_ peripheral: CBPeripheral, _ reason: String) {
        guard link === peripheral else { return }
        linkNotes.add(reason)
        link = nil
        linkWatch?.cancel()
        linkWatch = nil
        reconnectAllowedAt = max(reconnectAllowedAt, Date.now.addingTimeInterval(Self.retryPause))
    }

    // MARK: - Details for an unrecognised scale

    /// What was heard during the last search, as text a user can send when their
    /// scale is not recognised. Apple's own devices are left out.
    func searchDetails(now: Date = .now) -> String {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
        let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "?"
        return Self.searchDetails(
            heard: Array(heard.values),
            header: "Fud AI \(version) (\(build)) · \(ISO8601DateFormatter().string(from: now))",
            chosen: Self.chosenLines(scale: pairedScale, notes: linkNotes, notesScale: linkNotesScale)
        )
    }

    /// The chosen scale, then what its last connection found and received. A
    /// record of a connection to any other scale is not about it, and is left out.
    nonisolated static func chosenLines(scale: PairedScale?, notes: LinkNotes, notesScale: UUID?) -> [String] {
        guard let scale else { return [] }
        let clock = scale.clockAgrees.map { $0 ? "agrees" : "differs" } ?? "-"
        let title = "Chosen scale: name=\(scale.name.isEmpty ? "-" : scale.name) format=\(scale.family.rawValue) clock=\(clock)"
        return [title] + (notesScale == scale.id ? notes.lines : [])
    }

    nonisolated static func searchDetails(heard: [HeardDevice], header: String, chosen: [String] = []) -> String {
        let devices = heard
            .filter { !$0.manufacturerData.hasPrefix("4c00") }
            .sorted { $0.signal > $1.signal }
            .prefix(40)
        var lines = ["Bluetooth scale details", header, "Devices heard: \(devices.count)"]
        for (index, device) in devices.enumerated() {
            lines.append(
                "\(index + 1). name=\(device.name.isEmpty ? "-" : device.name) signal=\(device.signal) heard=\(device.count) "
                    + "read=\(device.decoded) connectable=\(device.connectable) services=\(device.services.joined(separator: ","))"
                    + " maker=\(device.manufacturerData) serviceData=\(device.serviceData)"
                    + " idle=\(device.recognised)" + (device.lastRead.isEmpty ? "" : " lastRead=[\(device.lastRead)]")
            )
        }
        return (lines + chosen).joined(separator: "\n")
    }

    // MARK: - Helpers

    nonisolated static func hex(_ data: Data) -> String {
        data.map { String(format: "%02x", $0) }.joined()
    }

    /// What a characteristic can do, as letters: r(ead), w(rite), n(otify), i(ndicate).
    nonisolated static func propertyLetters(_ properties: CBCharacteristicProperties) -> String {
        var letters = ""
        if properties.contains(.read) { letters += "r" }
        if properties.contains(.write) || properties.contains(.writeWithoutResponse) { letters += "w" }
        if properties.contains(.notify) { letters += "n" }
        if properties.contains(.indicate) { letters += "i" }
        return letters
    }

    /// "FFB0" for a short Bluetooth UUID however CoreBluetooth spells it; the
    /// uppercased full string for any other.
    nonisolated static func shortUUID(_ uuid: CBUUID) -> String {
        let text = uuid.uuidString.uppercased()
        if text.count == 36, text.hasPrefix("0000"), text.hasSuffix("-0000-1000-8000-00805F9B34FB") {
            return String(text.dropFirst(4).prefix(4))
        }
        return text
    }

    /// The parts of an advertisement the decoders read.
    nonisolated static func advertisement(from data: [String: Any], peripheralName: String?) -> ScaleAdvertisement {
        var advertisement = ScaleAdvertisement()
        advertisement.localName = (data[CBAdvertisementDataLocalNameKey] as? String) ?? peripheralName
        advertisement.manufacturerData = data[CBAdvertisementDataManufacturerDataKey] as? Data
        if let serviceData = data[CBAdvertisementDataServiceDataKey] as? [CBUUID: Data] {
            for (uuid, value) in serviceData {
                advertisement.serviceData[shortUUID(uuid)] = value
            }
        }
        let services = (data[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID] ?? [])
            + (data[CBAdvertisementDataOverflowServiceUUIDsKey] as? [CBUUID] ?? [])
        advertisement.serviceUUIDs = services.map(shortUUID)
        return advertisement
    }
}

// CoreBluetooth calls back on the main queue this manager was created with, so each
// callback steps straight onto the main actor.
extension BluetoothScaleManager: CBCentralManagerDelegate {
    nonisolated func centralManagerDidUpdateState(_ central: CBCentralManager) {
        MainActor.assumeIsolated {
            isScanning = false
            if central.state != .poweredOn, let link {
                linkClosed(link, "Bluetooth is no longer on")
            }
            refresh()
        }
    }

    nonisolated func centralManager(
        _ central: CBCentralManager,
        didDiscover peripheral: CBPeripheral,
        advertisementData: [String: Any],
        rssi RSSI: NSNumber
    ) {
        let advertisement = Self.advertisement(from: advertisementData, peripheralName: peripheral.name)
        let connectable = (advertisementData[CBAdvertisementDataIsConnectable] as? NSNumber)?.boolValue ?? false
        let signal = RSSI.intValue
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            heardAdvertisement(from: peripheral, advertisement, connectable: connectable, signal: signal)
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            linkNotes.add("connected")
            linkHeardAt = .now
            // Every service is looked at, so the copied details show what the scale
            // offers; only the characteristics that are read get subscribed to.
            peripheral.discoverServices(nil)
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        let reason = "could not connect: \(error?.localizedDescription ?? "no reason given")"
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated { linkClosed(peripheral, reason) }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        let reason = "disconnected: \(error?.localizedDescription ?? "by request")"
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated { linkClosed(peripheral, reason) }
    }
}

extension BluetoothScaleManager: CBPeripheralDelegate {
    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        let services = peripheral.services ?? []
        let found = "services: " + services.map { Self.shortUUID($0.uuid) }.joined(separator: ",")
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            linkNotes.add(found)
        }
        for service in services {
            peripheral.discoverCharacteristics(nil, for: service)
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        let serviceUUID = Self.shortUUID(service.uuid)
        let characteristics = service.characteristics ?? []
        let found = "\(serviceUUID): " + characteristics.map { "\(Self.shortUUID($0.uuid))[\(Self.propertyLetters($0.properties))]" }.joined(separator: " ")
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            linkNotes.add(found)
        }
        // Subscribing is the only thing ever sent to a scale, and only for the
        // characteristics whose format is known.
        let wanted = ScaleDecoder.notifyCharacteristics[serviceUUID] ?? []
        for characteristic in characteristics
        where wanted.contains(Self.shortUUID(characteristic.uuid))
            && (characteristic.properties.contains(.notify) || characteristic.properties.contains(.indicate)) {
            peripheral.setNotifyValue(true, for: characteristic)
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard let value = characteristic.value else { return }
        let uuid = Self.shortUUID(characteristic.uuid)
        nonisolated(unsafe) let peripheral = peripheral
        MainActor.assumeIsolated {
            guard link === peripheral else { return }
            linkNotes.add("\(uuid) \(Self.hex(value))")
            guard let frame = notifications.decode(value, characteristic: uuid) else { return }
            linkHeardAt = .now
            receive(frame)
        }
    }
}
