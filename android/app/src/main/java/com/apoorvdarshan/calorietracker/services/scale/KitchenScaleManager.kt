package com.apoorvdarshan.calorietracker.services.scale

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A kitchen scale by its Bluetooth address. */
data class KitchenScale(val id: String, val name: String, val model: KitchenScaleModel) {
    fun encode(): String = json.encodeToString(Saved.serializer(), Saved(id, name, model.storageName))

    @Serializable
    private data class Saved(val id: String, val name: String = "", val model: String)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The scale [encode] saved, or null for anything this build cannot use. */
        fun decode(encoded: String?): KitchenScale? {
            val saved = try {
                json.decodeFromString(Saved.serializer(), encoded ?: return null)
            } catch (_: Exception) {
                return null
            }
            return KitchenScaleModel.fromStorage(saved.model)?.let { KitchenScale(saved.id, saved.name, it) }
        }
    }
}

enum class KitchenScalePhase {
    SEARCHING,
    CONNECTING,

    /** Connected. The weight follows, unless the scale sends something Fud AI can't read. */
    CONNECTED,

    /** The connection ended by itself. The scale is connected to again once it is heard. */
    LOST,
}

data class KitchenScaleState(
    val availability: ScaleAvailability = ScaleAvailability.UNKNOWN,
    val phase: KitchenScalePhase = KitchenScalePhase.SEARCHING,
    /** The scale in use, or the one to look for. */
    val scale: KitchenScale? = null,
    /** The scales found while none is chosen. */
    val found: List<KitchenScale> = emptyList(),
    /** A scale nearby that Fud AI knows but can't read. */
    val unreadableName: String? = null,
    /** True once a search has gone on for a while without the scale. */
    val searchIsLong: Boolean = false,
    /** True when the scale is connected and has sent nothing that could be read. */
    val isUnreadable: Boolean = false,
    val weight: KitchenScaleWeight = KitchenScaleWeight(),
    val isSettled: Boolean = false,
)

/**
 * Reads a kitchen scale while the kitchen scale sheet is open, and lets go of it when it closes.
 * The Android counterpart of the iOS app's `KitchenScaleManager`.
 *
 * It only listens: apart from subscribing to the weight, nothing is sent to a scale. Every scale
 * it can read has to be connected to, one app at a time. Everything here runs on the main thread.
 *
 * @param remember saves the last scale used on this phone, or forgets it when given null.
 */
class KitchenScaleManager(
    private val scope: CoroutineScope,
    private val radio: ScaleRadio,
    private val remembered: suspend () -> String?,
    private val remember: suspend (String?) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) : ScaleRadioEvents {
    private val _state = MutableStateFlow(KitchenScaleState())
    val state: StateFlow<KitchenScaleState> = _state.asStateFlow()

    private var isRunning = false
    private var retryAt = 0L
    private var starting: Job? = null
    private var searchWatch: Job? = null
    private var linkWatch: Job? = null
    private var settleWatch: Job? = null

    // -- What the sheet asks for ---------------------------------------------------------

    fun start() {
        if (isRunning) return
        isRunning = true
        starting = scope.launch {
            val scale = _state.value.scale ?: KitchenScale.decode(remembered())
            _state.update { it.copy(scale = scale) }
            radio.events = this@KitchenScaleManager
            radio.watchState(true)
            search()
        }
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        listOf(starting, searchWatch, linkWatch, settleWatch).forEach { it?.cancel() }
        radio.disconnect()
        radio.listen(listening = false, attentive = false)
        radio.watchState(false)
        radio.events = null
    }

    fun use(scale: KitchenScale) {
        _state.update { it.copy(scale = scale) }
        scope.launch { remember(scale.encode()) }
        search()
        connect(scale)
    }

    fun useAnotherScale() {
        linkWatch?.cancel()
        radio.disconnect()
        _state.update { it.copy(scale = null, found = emptyList()) }
        scope.launch { remember(null) }
        search()
    }

    fun tare() {
        _state.update { it.copy(weight = it.weight.tared()) }
        updateSettled()
    }

    // -- Searching and connecting ----------------------------------------------------------

    private fun search() {
        retryAt = 0
        _state.update { it.copy(phase = KitchenScalePhase.SEARCHING, unreadableName = null) }
        clearWeight()
        watchSearch()
        refresh()
    }

    /** Listens while there is a scale to find. */
    private fun refresh() {
        val phase = _state.value.phase
        val searching = phase == KitchenScalePhase.SEARCHING || phase == KitchenScalePhase.LOST
        _state.update { it.copy(availability = radio.availability()) }
        radio.listen(listening = isRunning && searching, attentive = true)
    }

    private fun watchSearch() {
        _state.update { it.copy(searchIsLong = false) }
        searchWatch?.cancel()
        searchWatch = scope.launch {
            delay(LONG_SEARCH_MILLIS)
            _state.update { it.copy(searchIsLong = true) }
        }
    }

    private fun clearWeight() {
        settleWatch?.cancel()
        _state.update { it.copy(weight = KitchenScaleWeight(), isSettled = false, isUnreadable = false) }
    }

    private fun connect(scale: KitchenScale) {
        if (!radio.connect(scale.id)) return
        _state.update { it.copy(phase = KitchenScalePhase.CONNECTING) }
        clearWeight()
        refresh()
        linkWatch?.cancel()
        linkWatch = scope.launch {
            delay(CONNECTION_TIMEOUT_MILLIS)
            radio.disconnect()
            linkClosed("no answer")
        }
    }

    private fun updateSettled() {
        val weight = _state.value.weight
        val settled = weight.isSettled(clock())
        _state.update { it.copy(isSettled = settled) }
        settleWatch?.cancel()
        if (settled || weight.scaleGrams == null) return
        // Some scales send nothing more once the weight stops changing.
        settleWatch = scope.launch {
            delay(KitchenScaleWeight.STEADY_MILLIS)
            updateSettled()
        }
    }

    // -- What the radio reports --------------------------------------------------------------

    override fun advertised(advertisement: ScaleAdvertisement, id: String, connectable: Boolean, signal: Int) {
        val state = _state.value
        val name = advertisement.localName
        val scale = state.scale
        if (scale != null) {
            val waiting = state.phase == KitchenScalePhase.SEARCHING || state.phase == KitchenScalePhase.LOST
            if (scale.id == id && waiting && clock() >= retryAt) connect(scale)
            return
        }
        val model = KitchenScaleDecoder.modelNamed(name)
        if (model != null) {
            if (state.found.none { it.id == id }) {
                _state.update { it.copy(found = it.found + KitchenScale(id, name.orEmpty().trim(), model)) }
            }
        } else if (KitchenScaleDecoder.isKnownButUnreadable(name)) {
            _state.update { it.copy(unreadableName = name) }
        }
    }

    override fun linkConnected() {
        searchWatch?.cancel()
        _state.update { it.copy(phase = KitchenScalePhase.CONNECTED) }
        linkWatch?.cancel()
        linkWatch = scope.launch {
            delay(SILENCE_MILLIS)
            if (_state.value.weight.scaleGrams == null) _state.update { it.copy(isUnreadable = true) }
        }
    }

    override fun linkNote(line: String) = Unit

    override fun linkNotified(characteristic: String, value: ByteArray) {
        val scale = _state.value.scale ?: return
        val reading = KitchenScaleDecoder.decode(value, scale.model) ?: return
        _state.update { it.copy(weight = it.weight.taking(reading, clock()), isUnreadable = false) }
        updateSettled()
    }

    override fun linkClosed(reason: String) {
        linkWatch?.cancel()
        clearWeight()
        retryAt = clock() + RETRY_PAUSE_MILLIS
        _state.update { it.copy(phase = KitchenScalePhase.LOST) }
        watchSearch()
        refresh()
    }

    override fun radioChanged() = refresh()

    companion object {
        const val LONG_SEARCH_MILLIS = 12_000L
        const val CONNECTION_TIMEOUT_MILLIS = 12_000L

        /** A connected scale that has sent no weight for this long can't be read. */
        const val SILENCE_MILLIS = 10_000L

        /** A scale that drops the connection isn't connected to again right away. */
        const val RETRY_PAUSE_MILLIS = 3_000L
    }
}
