package com.apoorvdarshan.calorietracker.services.scale

import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.math.abs

/** Why a scale cannot be heard right now. */
enum class ScaleAvailability {
    /** Bluetooth has not been asked for yet. */
    UNKNOWN,
    READY,
    POWERED_OFF,

    /** Android 12 and later: the Nearby devices permission is missing. */
    UNAUTHORIZED,

    /** Android 11 and older: a Bluetooth search needs the Location permission. */
    NEEDS_LOCATION_PERMISSION,

    /** Android 11 and older: a Bluetooth search finds nothing while Location is off. */
    LOCATION_OFF,
    UNSUPPORTED,
}

/** What the app shows after a weigh-in. */
sealed interface ScaleNotice {
    data class Logged(val entryId: UUID, val weightKg: Double) : ScaleNotice

    /** Too far from the last known weight to log without asking. */
    data class NeedsConfirmation(val weightKg: Double) : ScaleNotice
}

/** Everything the Bluetooth scale screens show. */
data class BluetoothScaleState(
    val availability: ScaleAvailability = ScaleAvailability.UNKNOWN,
    val isEnabled: Boolean = false,
    val pairedScale: PairedScale? = null,
    val isSearching: Boolean = false,
    val candidates: List<ScaleCandidate> = emptyList(),
    /** The weight the chosen scale is showing while someone stands on it. */
    val liveWeightKg: Double? = null,
    /** True while the chosen scale is being heard: awake and in range, with or without anyone on it. */
    val hearsScale: Boolean = false,
    val notice: ScaleNotice? = null,
    /** The body fat logged with the weigh-in the notice is about, as a fraction. */
    val loggedBodyFat: Double? = null,
    /** True once everything the scale gives for this weigh-in is in: the moment to step off. */
    val weighInComplete: Boolean = false,
    /** True when the scale tried to measure the body for this weigh-in and could not (socks, shoes). */
    val bodyFatUnreadable: Boolean = false,
    /** True while the weigh-in sheet is open. It shows the notice itself, so the app-wide card stays away. */
    val weighInSheetOpen: Boolean = false,
)

/** The switch and the chosen scale, as they are saved. */
interface ScaleSettings {
    val enabled: Flow<Boolean>

    /** The chosen scale as [PairedScale.encode] wrote it; null when none is chosen. */
    val pairedScale: Flow<String?>
    suspend fun setEnabled(enabled: Boolean)
    suspend fun setPairedScale(encoded: String?)
}

/** The weight history a weigh-in is judged against and logged to. */
interface ScaleJournal {
    suspend fun weights(): List<WeightEntry>
    suspend fun profileWeightKg(): Double?
    suspend fun add(entry: WeightEntry)
    suspend fun delete(id: UUID)
    suspend fun setProfileWeightKg(weightKg: Double)

    /** What body fat is worked out with; null when there is no profile. */
    suspend fun body(): ScaleBody? = null
    suspend fun bodyFats(): List<BodyFatEntry> = emptyList()
    suspend fun addBodyFat(entry: BodyFatEntry) {}
    suspend fun deleteBodyFat(id: UUID) {}

    /** The body fat the profile holds, as a fraction; null when it holds none. */
    suspend fun profileBodyFat(): Double? = null
    suspend fun setProfileBodyFat(fraction: Double?) {}
}

/** The person on the scale, as far as working out body fat needs to know them. */
data class ScaleBody(
    val heightCm: Double,
    /** Null when the profile gives no sex. */
    val male: Boolean?,
    /** True for someone who trains regularly, who gets the equation built on athletes. */
    val trained: Boolean,
)

/** The Bluetooth side, behind an interface so that everything else runs without a radio. */
interface ScaleRadio {
    var events: ScaleRadioEvents?

    /** What stands in the way of hearing a scale right now. */
    fun availability(): ScaleAvailability

    /** Keeps an eye on Bluetooth being turned on or off while [watching]. */
    fun watchState(watching: Boolean)

    /**
     * Starts or stops hearing advertisements. [attentive] asks for the scan that misses
     * the least, for while someone is looking at the scale's screens or standing on it.
     */
    fun listen(listening: Boolean, attentive: Boolean)

    /** Opens a connection to the scale with this address. False when it cannot be tried. */
    fun connect(id: String): Boolean

    /** Lets go of the connection, whatever state it is in. */
    fun disconnect()
}

/** What the radio reports. Always called on the main thread. */
interface ScaleRadioEvents {
    fun advertised(advertisement: ScaleAdvertisement, id: String, connectable: Boolean, signal: Int)
    fun linkConnected()

    /** Something worth keeping about the connection, for the copied details. */
    fun linkNote(line: String)
    fun linkNotified(characteristic: String, value: ByteArray)

    /** The connection ended without being asked to. */
    fun linkClosed(reason: String)

    /** Bluetooth, Location or a permission changed. */
    fun radioChanged()
}

/**
 * Reads the user's weight from their Bluetooth scale while the app is open, and logs it.
 * The Android counterpart of the iOS app's `BluetoothScaleManager`.
 *
 * It only ever listens. Scales that broadcast are read from their advertisements; the
 * others are connected to and their notifications subscribed to. No command is ever sent
 * to a scale, so its settings stay as they are, and a connected scale is let go within
 * seconds so its own app can reach it.
 *
 * Everything here runs on the main thread ([scope] has to be confined to it).
 */
class BluetoothScaleManager(
    private val scope: CoroutineScope,
    private val settings: ScaleSettings,
    private val journal: ScaleJournal,
    private val radio: ScaleRadio,
    private val clock: () -> Instant = Instant::now,
) : ScaleRadioEvents {
    private val _state = MutableStateFlow(BluetoothScaleState())
    val state: StateFlow<BluetoothScaleState> = _state.asStateFlow()

    private val _logged = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    /** One event for every weigh-in that is logged, for the haptic that marks it. */
    val logged: SharedFlow<Unit> = _logged.asSharedFlow()

    private val _completed = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    /** One event when a weigh-in is complete, for the sound that says to step off. */
    val completed: SharedFlow<Unit> = _completed.asSharedFlow()

    private class LoggedWeighIn(val entryId: UUID, val weightKg: Double, val at: Instant)

    /** The weights this object added itself. Undo takes back only those; a weight that was
     *  in the history already stays, whatever has happened to the scale since. */
    private val addedWeights = mutableSetOf<UUID>()

    /** The body fat logged with a weigh-in, and what the profile held before it, by the weigh-in's id. */
    private class AddedBodyFat(val id: UUID, val fraction: Double, val profileBefore: Double?)

    private val addedBodyFat = mutableMapOf<UUID, AddedBodyFat>()

    /** Weigh-ins whose body fat is settled: logged, or left alone because one was just logged. */
    private val bodyFatSettled = mutableSetOf<UUID>()

    /** The weigh-in last logged from the scale, which a body measurement that follows it belongs to. */
    private var lastLogged: LoggedWeighIn? = null

    /** The body measurement last heard, and when. It can also come ahead of the weigh-in being logged. */
    private var lastImpedance: Impedance? = null

    /** What the scale measured, when, and the weight it was showing: the measurement is that weigh-in's. */
    private class Impedance(val ohms: Double, val at: Instant, val forKg: Double?)

    /** The weight in the scale's last frame. */
    private var lastHeardKg: Double? = null

    private var completion: Job? = null

    private var isForeground = false

    /** True once a scale has been searched for or chosen. Until then Bluetooth is not looked at. */
    private var radioAsked = false
    private var watchers = 0
    private var attentiveUntil = Instant.EPOCH
    private var attentionEnd: Job? = null

    /** Saves of the switch or the scale that have not reached the store yet. */
    private var pendingWrites = 0

    /** The scale a connection is open to, or being opened to. */
    private var linkId: String? = null
    private var linkSerial = 0
    private var linkIsConnected = false

    /** When the connection last brought a weight (or was opened). */
    private var linkHeardAt = Instant.EPOCH
    private var linkWatch: Job? = null
    private var reconnectAllowedAt = Instant.EPOCH
    private var notifications = ScaleDecoder.Notifications()
    private var detector = ScaleWeighInDetector()
    private val search = ScaleSearch()

    /** What the last connection or weigh-in sent, and the scale it was from, for the copied details. */
    private var notes = ScaleNotes()
    private var notesScale: String? = null
    private var noticeExpiry: Job? = null

    /** True while the question on screen is about a weigh-in the scale's clock called an old one. */
    private var questionIsAboutStoredWeighIn = false
    private var liveWeightExpiry: Job? = null
    private var profileWeightBeforeLog: Double? = null

    /** A weigh-in whose time stamp did not say "now", waiting to see whether the scale follows it with a newer one. */
    private class Held(val frame: ScaleFrame, val stampedAt: Instant, val until: Instant)

    private var held: Held? = null
    private var heldPatience: Job? = null

    /** When that wait ends; null while nothing is held. Read by tests. */
    val heldReadingDeadline: Instant? get() = held?.until
    private var scaleHeardAt = Instant.EPOCH
    private var scaleReadAt = Instant.EPOCH
    private var presenceWatch: Job? = null

    /** One weigh-in is judged and logged at a time. */
    private val journalLock = Mutex()

    /** Counts up whenever unanswered readings are dropped, so one still being judged is dropped with them. */
    private var readingsEpoch = 0

    init {
        radio.events = this
        // The saved switch and scale are followed, not just read once: a restored backup and
        // Delete All Data rewrite them underneath this object.
        scope.launch {
            settings.enabled.distinctUntilChanged().collect { saved ->
                if (pendingWrites == 0 && saved != _state.value.isEnabled) enabledChanged(saved)
            }
        }
        scope.launch {
            settings.pairedScale.distinctUntilChanged().collect { encoded ->
                if (pendingWrites > 0) return@collect
                val scale = PairedScale.decode(encoded)
                if (scale != _state.value.pairedScale) {
                    _state.update { it.copy(pairedScale = scale) }
                    chosenScaleChanged()
                    refresh()
                }
            }
        }
    }

    // -- Wiring ------------------------------------------------------------------------

    /** The scale is only listened to while the app is in front. */
    fun setForeground(active: Boolean) {
        if (isForeground == active) return
        isForeground = active
        if (active) {
            // Someone who opens the app to weigh themselves does it straight away.
            attend(ATTENTION_AFTER_FOREGROUND_MS)
        } else {
            endSearch()
            // A weigh-in still waiting for a newer one is decided now, not whenever the app
            // is next in front.
            stampedReadingPatienceEnded()
            _state.update { it.copy(liveWeightKg = null) }
            attentionEnd?.cancel()
            attentiveUntil = Instant.EPOCH
        }
        refresh()
    }

    /** A screen that shows the scale live is on screen (or no longer is). */
    fun setWatched(watched: Boolean) {
        watchers = (watchers + if (watched) 1 else -1).coerceAtLeast(0)
        refresh()
    }

    /** The weigh-in sheet is open (or no longer is). It counts as watching. */
    fun setWeighInSheetOpen(open: Boolean) {
        if (_state.value.weighInSheetOpen == open) return
        _state.update { it.copy(weighInSheetOpen = open) }
        setWatched(open)
    }

    // -- Settings ----------------------------------------------------------------------

    fun setEnabled(enabled: Boolean) {
        if (_state.value.isEnabled == enabled) return
        persist { settings.setEnabled(enabled) }
        enabledChanged(enabled)
    }

    private fun enabledChanged(enabled: Boolean) {
        _state.update { it.copy(isEnabled = enabled) }
        if (!enabled) {
            endSearch()
            _state.update { it.copy(liveWeightKg = null) }
            dropUnansweredReadings()
        }
        refresh()
    }

    fun beginSearch() {
        if (_state.value.isSearching) return
        search.clear()
        _state.update { it.copy(candidates = emptyList(), isSearching = true) }
        refresh()
    }

    fun endSearch() {
        if (!_state.value.isSearching) return
        _state.update { it.copy(isSearching = false) }
        refresh()
    }

    private fun remember(scale: PairedScale) {
        _state.update { it.copy(pairedScale = scale) }
        persist { settings.setPairedScale(scale.encode()) }
    }

    fun pair(candidate: ScaleCandidate) {
        remember(PairedScale(candidate.id, candidate.name, candidate.family))
        chosenScaleChanged()
        endSearch()
        refresh()
    }

    fun forgetScale() {
        _state.update { it.copy(pairedScale = null) }
        persist { settings.setPairedScale(null) }
        chosenScaleChanged()
        refresh()
    }

    /** "Delete All Data" wipes what is saved; this clears what is held in memory. */
    fun resetAfterDeleteAllData() {
        search.clear()
        _state.update { it.copy(isEnabled = false, pairedScale = null, isSearching = false, candidates = emptyList()) }
        chosenScaleChanged()
        clearNotice()
        refresh()
    }

    /** Whatever was being worked out about the previous scale ends with it. */
    private fun chosenScaleChanged() {
        detector = ScaleWeighInDetector()
        lastLogged = null
        lastImpedance = null
        _state.update { it.copy(liveWeightKg = null, hearsScale = false) }
        scaleHeardAt = Instant.EPOCH
        scaleReadAt = Instant.EPOCH
        dropUnansweredReadings()
        if (linkId != null) giveUp("another scale was chosen, or none")
        reconnectAllowedAt = Instant.EPOCH
        // The record of the last connection was the previous scale's.
        notes = ScaleNotes()
        notesScale = null
    }

    /**
     * A question about a reading, and a reading still waiting to be judged, belong to the
     * scale and the switch they came from, and end with them. A weigh-in that was already
     * logged keeps its Undo.
     */
    private fun dropUnansweredReadings() {
        readingsEpoch += 1
        if (_state.value.notice is ScaleNotice.NeedsConfirmation) clearNotice()
        heldPatience?.cancel()
        heldPatience = null
        held = null
    }

    /** Saves in the background. What the store reports meanwhile is this object's own doing. */
    private fun persist(write: suspend () -> Unit) {
        pendingWrites += 1
        scope.launch {
            try {
                attempt { write() }
            } finally {
                pendingWrites -= 1
            }
        }
    }

    // -- Notices -----------------------------------------------------------------------

    /** Logs the reading the user was asked about. */
    fun confirmPendingReading() {
        val notice = _state.value.notice as? ScaleNotice.NeedsConfirmation ?: return
        val wasCalledOld = questionIsAboutStoredWeighIn
        clearNotice()
        // The user says a weigh-in the scale's clock called an old one is today's, so that
        // clock is no longer one to go by.
        if (wasCalledOld) setClockAgrees(false)
        val now = clock()
        scope.launch {
            journalLock.withLock {
                // The question can stand for a while. If the same weigh-in reached the
                // history meanwhile (typed in, or imported), it is not logged again, and its
                // body measurement goes with the entry that is there.
                if (decision(notice.weightKg, now) != ScaleLogDecision.ALREADY_LOGGED) {
                    log(notice.weightKg, now)
                } else {
                    adoptExistingWeighIn(notice.weightKg, now)
                }
            }
        }
    }

    fun dismissNotice() {
        // A weigh-in the user says is not theirs takes its body measurement with it.
        if (_state.value.notice is ScaleNotice.NeedsConfirmation) lastImpedance = null
        clearNotice()
    }

    fun undoLoggedReading() {
        val notice = _state.value.notice as? ScaleNotice.Logged ?: return
        clearNotice()
        // Stepping on again has to count, even at the same weight.
        detector.withdrawLastReading()
        val previousProfileKg = profileWeightBeforeLog
        val bodyFat = addedBodyFat.remove(notice.entryId)
        // Weighing again may log body fat for this entry afresh.
        if (bodyFat != null) bodyFatSettled -= notice.entryId
        val addedWeight = addedWeights.remove(notice.entryId)
        if (lastLogged?.entryId == notice.entryId) lastLogged = null
        // What the scale measured belonged to the weigh-in that is being taken back.
        lastImpedance = null
        scope.launch {
            journalLock.withLock {
                attempt {
                    // The body fat that was logged with it goes with it.
                    if (bodyFat != null) {
                        journal.deleteBodyFat(bodyFat.id)
                        // The history leaves the profile alone when its last reading is deleted.
                        val held = journal.profileBodyFat()
                        if (journal.bodyFats().isEmpty() && held != null && abs(held - bodyFat.fraction) < 0.0005) {
                            journal.setProfileBodyFat(bodyFat.profileBefore)
                        }
                    }
                    // A weight that was in the history before this weigh-in stays there.
                    if (!addedWeight) return@attempt
                    if (journal.weights().none { it.id == notice.entryId }) return@attempt
                    journal.delete(notice.entryId)
                    // The history leaves the profile alone when its last reading is deleted.
                    if (previousProfileKg != null && journal.weights().isEmpty()) {
                        val profileKg = journal.profileWeightKg()
                        if (profileKg != null && abs(profileKg - notice.weightKg) < 0.01) {
                            journal.setProfileWeightKg(previousProfileKg)
                        }
                    }
                }
            }
        }
    }

    private fun clearNotice() {
        noticeExpiry?.cancel()
        noticeExpiry = null
        _state.update { it.copy(notice = null, loggedBodyFat = null, weighInComplete = false, bodyFatUnreadable = false) }
        completion?.cancel()
        completion = null
        questionIsAboutStoredWeighIn = false
    }

    private fun show(notice: ScaleNotice, forMs: Long, aboutStoredWeighIn: Boolean = false) {
        noticeExpiry?.cancel()
        val previous = _state.value.notice
        val sameWeighIn = previous is ScaleNotice.Logged && notice is ScaleNotice.Logged && previous.entryId == notice.entryId
        if (!sameWeighIn) {
            // What was said about the weigh-in before this one does not carry over.
            completion?.cancel()
            completion = null
            _state.update { it.copy(loggedBodyFat = null, weighInComplete = false, bodyFatUnreadable = false) }
        }
        _state.update { it.copy(notice = notice) }
        questionIsAboutStoredWeighIn = aboutStoredWeighIn
        noticeExpiry = scope.launch {
            delay(forMs)
            if (_state.value.notice == notice) clearNotice()
        }
    }

    // -- Readings ----------------------------------------------------------------------

    /**
     * The chosen scale reported a weight. Everything the radio hears from it ends up here;
     * it is not private so tests can stand in for a scale.
     */
    fun receive(frame: ScaleFrame, now: Instant = clock()) {
        val stampedAt = frame.stampedAt
        if (stampedAt == null) {
            take(frame, now)
            return
        }
        val waiting = held
        if (ScaleClock.saysNow(stampedAt, now)) {
            // The weigh-in happening now, so anything still held was stored earlier.
            setClockAgrees(true)
            heldPatience?.cancel()
            heldPatience = null
            held = null
            take(frame, now)
        } else if (waiting != null) {
            // Of several weigh-ins only the one stamped last can be the one happening now.
            // The wait keeps running from the first of them, so a scale that goes on
            // repeating itself does not put the answer off.
            if (!stampedAt.isBefore(waiting.stampedAt)) held = Held(frame, stampedAt, waiting.until)
        } else {
            // It may be the weigh-in happening now, unless the scale follows it with a newer one.
            held = Held(frame, stampedAt, now.plusMillis(STAMPED_READING_PATIENCE_MS))
            heldPatience?.cancel()
            heldPatience = scope.launch {
                delay(STAMPED_READING_PATIENCE_MS)
                stampedReadingPatienceEnded()
            }
        }
    }

    /** The scale sent nothing newer than the weigh-in that was held. Not private so tests can end the wait. */
    fun stampedReadingPatienceEnded(now: Instant = clock()) {
        heldPatience?.cancel()
        heldPatience = null
        val waiting = held ?: return
        held = null
        if (_state.value.pairedScale?.clockAgrees == true) {
            // This scale's clock has agreed with the phone's before, so the weigh-in was
            // stored earlier, unless the clock has been reset since (a battery change).
            // Only the user can tell which.
            askAboutStored(waiting.frame, now)
        } else {
            // A clock that has never agreed says nothing: taken as happening now.
            take(waiting.frame, now)
        }
    }

    private fun take(frame: ScaleFrame, now: Instant) {
        lastHeardKg = frame.weightKg
        _state.update { it.copy(liveWeightKg = frame.weightKg) }
        liveWeightExpiry?.cancel()
        liveWeightExpiry = scope.launch {
            delay(LIVE_WEIGHT_MS)
            _state.update { it.copy(liveWeightKg = null) }
        }
        val reading = detector.take(frame, now) ?: return
        finished(reading, now)
    }

    private fun finished(reading: ScaleWeighInDetector.Reading, now: Instant) {
        if (linkId != null) {
            // The scale is let go, and not reached for again for a while, so its own app can have it.
            val serial = linkSerial
            reconnectAllowedAt = now.plusMillis(RECONNECT_COOLDOWN_MS)
            scope.launch {
                delay(DISCONNECT_AFTER_READING_MS)
                if (linkId != null && linkSerial == serial) giveUp("let go after the weigh-in")
            }
        }
        val weightKg = toTenGrams(reading.weightKg)
        val epoch = readingsEpoch
        scope.launch {
            journalLock.withLock {
                val decision = decision(weightKg, now)
                if (epoch != readingsEpoch) return@withLock
                when (decision) {
                    ScaleLogDecision.LOG -> log(weightKg, now)
                    ScaleLogDecision.ASK -> show(ScaleNotice.NeedsConfirmation(weightKg), CONFIRMATION_NOTICE_MS)
                    ScaleLogDecision.ALREADY_LOGGED -> {
                        // The weight is in the history already (typed in, imported, or read a
                        // few minutes ago). The body measurement of this weigh-in still belongs to it.
                        adoptExistingWeighIn(weightKg, now)
                    }
                    null -> Unit
                }
            }
        }
    }

    private fun askAboutStored(frame: ScaleFrame, now: Instant) {
        val weightKg = toTenGrams(frame.weightKg)
        val epoch = readingsEpoch
        scope.launch {
            journalLock.withLock {
                val decision = decision(weightKg, now) ?: return@withLock
                // A notice already on screen is about something more recent than this.
                if (decision == ScaleLogDecision.ALREADY_LOGGED || epoch != readingsEpoch || _state.value.notice != null) return@withLock
                show(ScaleNotice.NeedsConfirmation(weightKg), CONFIRMATION_NOTICE_MS, aboutStoredWeighIn = true)
            }
        }
    }

    /** Null when the weight history cannot be read. */
    private suspend fun decision(weightKg: Double, now: Instant): ScaleLogDecision? = attempt {
        ScaleLogDecision.decide(weightKg, now, journal.weights().map { it.date to it.weightKg }, journal.profileWeightKg())
    }

    private fun setClockAgrees(agrees: Boolean) {
        val scale = _state.value.pairedScale ?: return
        if (scale.clockAgrees != agrees) remember(scale.copy(clockAgrees = agrees))
    }

    /** The weigh-in is in the history under another entry. Its body measurement is logged with that one. */
    private suspend fun adoptExistingWeighIn(weightKg: Double, now: Instant) {
        val existing = attempt { journal.weights() }.orEmpty().firstOrNull {
            Duration.between(it.date, now).abs() <= ScaleLogDecision.duplicateWindow &&
                abs(it.weightKg - weightKg) <= ScaleLogDecision.DUPLICATE_KG
        } ?: return
        lastLogged = LoggedWeighIn(existing.id, weightKg, now)
        logBodyFatIfMeasured(now)
    }

    private suspend fun log(weightKg: Double, date: Instant) {
        val entry = WeightEntry(date = date, weightKg = weightKg, source = WeightEntry.BLUETOOTH_SCALE_SOURCE)
        val previousProfileKg = attempt { journal.profileWeightKg() }
        attempt { journal.add(entry) } ?: return
        profileWeightBeforeLog = previousProfileKg
        _logged.tryEmit(Unit)
        addedWeights += entry.id
        lastLogged = LoggedWeighIn(entry.id, weightKg, date)
        show(ScaleNotice.Logged(entry.id, weightKg), LOGGED_NOTICE_MS)
        // A scale that sends a body measurement does so within a few seconds. Without
        // one the weigh-in is complete as it is.
        completion?.cancel()
        completion = scope.launch {
            delay(BODY_MEASUREMENT_PATIENCE_MS)
            completeWeighIn()
        }
        logBodyFatIfMeasured(date)
    }

    /** The chosen scale broadcast its body measurement. Not private so tests can stand in for a scale. */
    fun receiveImpedance(ohms: Double, now: Instant = clock()) {
        lastImpedance = Impedance(ohms, now, lastHeardKg)
        scope.launch { journalLock.withLock { logBodyFatIfMeasured(now) } }
    }

    /**
     * Logs body fat once for a weigh-in that was logged from the scale, when the scale's
     * body measurement for it has been heard. Either can come first. Called with the lock held.
     */
    private suspend fun logBodyFatIfMeasured(now: Instant) {
        val weighIn = lastLogged ?: return
        val measured = lastImpedance ?: return
        val ohms = measured.ohms
        val measuredAt = measured.at
        if (weighIn.entryId in bodyFatSettled) return
        if (Duration.between(weighIn.at, measuredAt).abs() > ScaleBodyFat.sameWeighIn) return
        // Measured while the scale showed this weight; another person's, or another visit's, is not this weigh-in's.
        val forKg = measured.forKg ?: return
        if (abs(forKg - weighIn.weightKg) > ScaleLogDecision.DUPLICATE_KG) return
        val body = attempt { journal.body() } ?: return
        val fraction = ScaleBodyFat.fraction(body.heightCm, weighIn.weightKg, ohms, body.male, body.trained) ?: return
        // One a weigh-in: a reading typed in or imported in the last minutes stands.
        val recent = attempt { journal.bodyFats() }.orEmpty().any { Duration.between(it.date, now).abs() <= ScaleLogDecision.duplicateWindow }
        // Used once: it is this weigh-in's, and no other's.
        if (recent) {
            lastImpedance = null
            bodyFatSettled += weighIn.entryId
            return
        }
        val entry = BodyFatEntry(date = weighIn.at, bodyFatFraction = fraction, source = WeightEntry.BLUETOOTH_SCALE_SOURCE)
        val profileBefore = attempt { journal.profileBodyFat() }
        // Settled only once it is saved: a write that failed can be tried again.
        attempt { journal.addBodyFat(entry) } ?: return
        lastImpedance = null
        bodyFatSettled += weighIn.entryId
        addedBodyFat[weighIn.entryId] = AddedBodyFat(entry.id, fraction, profileBefore)
        // The card for this weigh-in says so, unless something else is being asked or shown.
        val notice = _state.value.notice
        if (notice is ScaleNotice.NeedsConfirmation || (notice is ScaleNotice.Logged && notice.entryId != weighIn.entryId)) return
        show(ScaleNotice.Logged(weighIn.entryId, weighIn.weightKg), LOGGED_NOTICE_MS)
        _state.update { it.copy(loggedBodyFat = fraction) }
        completeWeighIn()
    }

    /** The scale tried to measure the body and could not. Said beside the weigh-in that is up. */
    fun bodyMeasurementFailed() {
        val current = _state.value
        if (current.notice !is ScaleNotice.Logged || current.loggedBodyFat != null || current.bodyFatUnreadable) return
        _state.update { it.copy(bodyFatUnreadable = true) }
        completeWeighIn()
    }

    /** Everything is in: said once, so the user knows to step off without looking. */
    private fun completeWeighIn() {
        completion?.cancel()
        completion = null
        val current = _state.value
        // Only a weigh-in that was logged is finished; one still being asked about is not.
        if (current.weighInComplete || current.notice !is ScaleNotice.Logged) return
        _state.update { it.copy(weighInComplete = true) }
        _completed.tryEmit(Unit)
    }

    // -- Bluetooth ---------------------------------------------------------------------

    /** Starts or stops listening to match what is wanted right now. */
    private fun refresh() {
        val current = _state.value
        val wanted = isForeground && (current.isSearching || (current.isEnabled && current.pairedScale != null))
        if (wanted) radioAsked = true
        // Until a scale is searched for or chosen, there is nothing to say about Bluetooth.
        if (!radioAsked) return
        radio.watchState(isForeground)
        val availability = radio.availability()
        if (availability != current.availability) _state.update { it.copy(availability = availability) }
        if (wanted && availability == ScaleAvailability.READY) {
            radio.listen(true, isAttentive())
        } else {
            radio.listen(false, false)
            if (_state.value.hearsScale) _state.update { it.copy(hearsScale = false) }
            if (linkId != null) giveUp("stopped listening")
        }
    }

    private fun isAttentive(): Boolean =
        _state.value.isSearching || watchers > 0 || clock().isBefore(attentiveUntil)

    /** Keeps the scan that misses the least going for a while longer. */
    private fun attend(forMs: Long) {
        val until = clock().plusMillis(forMs)
        if (!until.isAfter(attentiveUntil)) return
        attentiveUntil = until
        attentionEnd?.cancel()
        attentionEnd = scope.launch {
            delay(forMs)
            attentiveUntil = Instant.EPOCH
            refresh()
        }
    }

    /**
     * Everything an advertisement leads to short of opening a connection: true when the
     * chosen scale should be connected to. Not private so tests can stand in for the radio.
     */
    fun heard(advertisement: ScaleAdvertisement, id: String, connectable: Boolean, signal: Int, now: Instant = clock()): Boolean {
        val current = _state.value
        val isChosenScale = current.isEnabled && id == current.pairedScale?.id
        // Outside a search, only the chosen scale is looked at. Everything else nearby is passed over unread.
        if (!current.isSearching && !isChosenScale) return false
        val frame = ScaleDecoder.decode(advertisement)
        val connectedFamily = if (connectable) ScaleDecoder.connectedFamily(advertisement.serviceUuids, advertisement.localName) else null
        if (current.isSearching) {
            // A scale that is awake with nobody on it is offered too, so it can be chosen
            // without standing on it.
            val idleFamily = if (frame == null) ScaleDecoder.recognise(advertisement) else null
            if (search.note(id, advertisement, frame, idleFamily, connectedFamily, connectable, signal)) {
                _state.update { it.copy(candidates = search.candidates) }
            }
        }
        val paired = current.pairedScale
        if (!isChosenScale || paired == null) return false
        heardChosenScale(advertisement, frame, now)
        if (frame == null) {
            ScaleDecoder.impedance(advertisement)?.let { receiveImpedance(it, now) }
            if (ScaleDecoder.bodyMeasurementFailed(advertisement)) bodyMeasurementFailed()
        }
        if (frame != null) {
            // Some boards advertise a connectable service and still only broadcast. Once a
            // broadcast has been read, the scale is remembered as one, and is never connected to.
            if (paired.family != frame.family) remember(paired.copy(family = frame.family))
            receive(frame, now)
            return false
        }
        return connectable && paired.family.needsConnection && linkId == null && !now.isBefore(reconnectAllowedAt)
    }

    /**
     * The chosen scale said something, with or without a weight in it: it is awake and in
     * range. What it said is kept for the copied details, a fresh record for each weigh-in,
     * so a report shows the latest one whole.
     */
    private fun heardChosenScale(advertisement: ScaleAdvertisement, frame: ScaleFrame?, now: Instant) {
        scaleHeardAt = now
        if (!_state.value.hearsScale) {
            _state.update { it.copy(hearsScale = true) }
            presenceWatch?.cancel()
            presenceWatch = scope.launch {
                while (_state.value.hearsScale) {
                    delay(PRESENCE_CHECK_MS)
                    if (millis(scaleHeardAt, clock()) > PRESENCE_TIMEOUT_MS) {
                        _state.update { it.copy(hearsScale = false) }
                    }
                }
            }
        }
        // Someone is at the scale: no frame of theirs should be missed.
        val wasAttentive = isAttentive()
        attend(ATTENTION_AFTER_HEARING_MS)
        if (!wasAttentive) refresh()

        val scale = _state.value.pairedScale ?: return
        if (linkId != null) return
        if (notesScale != scale.id || (frame != null && millis(scaleReadAt, now) > NEW_TRACE_AFTER_MS)) {
            notes = ScaleNotes()
            notesScale = scale.id
        }
        if (frame != null) scaleReadAt = now
        notes.add(scaleTraceLine(advertisement, frame))
    }

    private fun open(id: String) {
        linkId = id
        linkSerial += 1
        linkIsConnected = false
        linkHeardAt = clock()
        notifications = ScaleDecoder.Notifications()
        notes = ScaleNotes()
        notesScale = id
        notes.add("connecting to ${_state.value.pairedScale?.name?.ifEmpty { null } ?: "-"}")
        if (!radio.connect(id)) {
            closeLink("could not start connecting")
            return
        }
        // One watch per connection: first that it opens at all, then that it goes on
        // bringing weights. A weigh-in that finishes ends it sooner (see `finished`).
        val serial = linkSerial
        linkWatch?.cancel()
        linkWatch = scope.launch {
            var wait = CONNECTION_TIMEOUT_MS
            while (true) {
                delay(wait)
                if (linkId == null || linkSerial != serial) return@launch
                if (!linkIsConnected) {
                    giveUp("gave up connecting after ${CONNECTION_TIMEOUT_MS / 1000} s")
                    return@launch
                }
                val quiet = millis(linkHeardAt, clock())
                if (quiet >= SILENT_LINK_DEADLINE_MS) {
                    // A scale that waits to be asked for its weight, or speaks a format that
                    // is not read yet, is not kept from its own app.
                    reconnectAllowedAt = clock().plusMillis(RECONNECT_COOLDOWN_MS)
                    giveUp("no weight for ${SILENT_LINK_DEADLINE_MS / 1000} s")
                    return@launch
                }
                wait = SILENT_LINK_DEADLINE_MS - quiet
            }
        }
    }

    /** Lets go of the scale, whatever state the connection is in. */
    private fun giveUp(reason: String) {
        radio.disconnect()
        closeLink(reason)
    }

    private fun closeLink(reason: String) {
        if (linkId == null) return
        notes.add(reason)
        linkId = null
        val watch = linkWatch
        linkWatch = null
        // However a connection ended, the next one waits, so a scale that drops the link
        // straight away is not connected to over and over.
        val retryAt = clock().plusMillis(RETRY_PAUSE_MS)
        if (retryAt.isAfter(reconnectAllowedAt)) reconnectAllowedAt = retryAt
        watch?.cancel()
    }

    // -- What the radio reports --------------------------------------------------------

    override fun advertised(advertisement: ScaleAdvertisement, id: String, connectable: Boolean, signal: Int) {
        if (heard(advertisement, id, connectable, signal)) open(id)
    }

    override fun linkConnected() {
        if (linkId == null) return
        linkIsConnected = true
        notes.add("connected")
        linkHeardAt = clock()
    }

    override fun linkNote(line: String) {
        if (linkId != null) notes.add(line)
    }

    override fun linkNotified(characteristic: String, value: ByteArray) {
        if (linkId == null) return
        notes.add("$characteristic ${value.hex()}")
        val frame = notifications.decode(value, characteristic) ?: return
        linkHeardAt = clock()
        receive(frame)
    }

    override fun linkClosed(reason: String) = closeLink(reason)

    override fun radioChanged() = refresh()

    // -- Details for an unrecognised scale ------------------------------------------------

    /**
     * What was heard during the last search, as text a user can send when their scale is
     * not recognised, followed by what the chosen scale last sent.
     */
    fun searchDetails(header: String): String =
        search.details(header, ScaleSearch.chosenLines(_state.value.pairedScale, notes, notesScale))

    companion object {
        /** How long the "Logged" notice and its Undo stay up. */
        const val LOGGED_NOTICE_MS = 8_000L
        const val CONFIRMATION_NOTICE_MS = 90_000L

        /** After a weigh-in from a connected scale the link is dropped, and not reopened
         *  for a while, so the scale's own app can reach it. */
        const val DISCONNECT_AFTER_READING_MS = 5_000L
        const val RECONNECT_COOLDOWN_MS = 60_000L
        const val CONNECTION_TIMEOUT_MS = 12_000L

        /** A connection that has brought no weight for this long is given up, with the same
         *  wait before the next one. */
        const val SILENT_LINK_DEADLINE_MS = 30_000L

        /** However a connection ended, the next one waits at least this long. */
        const val RETRY_PAUSE_MS = 10_000L

        /** How long a weigh-in whose time stamp does not say "now" waits for the scale to
         *  follow it with a newer one (see [ScaleClock]). */
        const val STAMPED_READING_PATIENCE_MS = 8_000L

        /** How long after its last advertisement the chosen scale still counts as heard. */
        const val PRESENCE_TIMEOUT_MS = 6_000L
        const val PRESENCE_CHECK_MS = 2_000L

        /** A weight after this long without one starts a new record of what the scale sent. */
        const val NEW_TRACE_AFTER_MS = 30_000L

        /** How long the weight a scale is showing stays on screen after its last frame. */
        const val LIVE_WEIGHT_MS = 6_000L

        /** How long a scale gets to follow the weight with its body measurement before
         *  the weigh-in counts as complete without one. */
        const val BODY_MEASUREMENT_PATIENCE_MS = 4_000L

        /**
         * How long the scan that misses the least is kept up after the app comes to the
         * front, and after the chosen scale is heard. The rest of the time a gentler scan
         * runs, which shares the radio better with Wi-Fi and Bluetooth audio while the app
         * stays open (during a workout, say) and still hears a scale that wakes up.
         */
        const val ATTENTION_AFTER_FOREGROUND_MS = 180_000L
        const val ATTENTION_AFTER_HEARING_MS = 60_000L

        fun toTenGrams(weightKg: Double): Double = Math.round(weightKg * 100) / 100.0

        private fun millis(from: Instant, to: Instant): Long = Duration.between(from, to).toMillis()

        /** [block]'s result, or null when it fails. Being cancelled is not a failure. */
        private inline fun <T> attempt(block: () -> T): T? = try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
