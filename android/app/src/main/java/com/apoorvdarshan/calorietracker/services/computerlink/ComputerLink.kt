package com.apoorvdarshan.calorietracker.services.computerlink

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import com.apoorvdarshan.calorietracker.BuildConfig
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.AppLocalization
import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.services.voice.ToolError
import com.apoorvdarshan.calorietracker.services.voice.ToolResults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.interfaces.ECPublicKey
import java.util.Base64
import java.util.UUID

enum class ComputerLinkAnswer {
    ALLOWED, DECLINED,
    /** Nobody tapped in time. */
    NO_ANSWER
}

/** A question on the phone's screen. */
sealed interface ComputerLinkQuestion {
    val computer: String

    data class Connect(override val computer: String, val code: String) : ComputerLinkQuestion
    data class Change(override val computer: String, val change: ComputerLinkChange) : ComputerLinkQuestion
}

/**
 * Settings → Connect to Computer: lets the AI on a computer the person approved use the app over
 * the local network or the person's Tailscale network, while Fud AI is on screen, or always with
 * Work in the Background. Off until it is turned on, and nothing listens while it is off.
 * shared/computer-link/README.md describes the messages.
 *
 * Everything here runs on [scope]'s main thread; only the blocking socket calls leave it.
 */
class ComputerLink internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    keyStore: () -> KeyStore,
    private val makeActions: () -> ComputerLinkActions
) {
    enum class Status { OFF, STARTING, READY, FAILED }

    data class State(
        val status: Status = Status.OFF,
        val port: Int = PREFERRED_PORT,
        val enabled: Boolean = false,
        val asksFirst: Boolean = true,
        /** Computers in the person's Tailscale network can connect too. */
        val usesTailscale: Boolean = false,
        /** A computer keeps what it logs while the phone is away, and sends it later. */
        val savesForLater: Boolean = false,
        /** Computers can use the app while it isn't on screen, with [ComputerLinkService] running. */
        val runsInBackground: Boolean = false,
        val computers: List<LinkedComputer> = emptyList(),
        /** The computers connected right now. */
        val connectedIds: Set<String> = emptySet()
    )

    private val store = ComputerLinkStore(keyStore)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _question = MutableStateFlow<ComputerLinkQuestion?>(null)
    val question: StateFlow<ComputerLinkQuestion?> = _question.asStateFlow()
    private var answer: CompletableDeferred<ComputerLinkAnswer>? = null

    /** A new computer can ask only while the settings page is open. */
    var isPageOpen = false

    private class Connection(val wire: ComputerLinkWire, var computerId: String? = null)

    private var savedCalls = emptyList<String>()
    /** Keeps the phone from going back to sleep in the middle of an answer. */
    private val wakeLock by lazy {
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FudAI:ComputerLink").apply { setReferenceCounted(false) }
    }

    private var isLoaded = false
    private var isOnScreen = false
    private var isPairing = false
    private var actions: ComputerLinkActions? = null
    private var listening: Job? = null
    private var server: ServerSocket? = null
    private var announcement: NsdManager.RegistrationListener? = null
    private val connections = mutableSetOf<Connection>()
    /** Calls run one at a time, in the order they came. */
    private val calls = Mutex()

    /** Nothing listens in the background, unless the person turned that on. */
    fun setOnScreen(onScreen: Boolean) {
        isOnScreen = onScreen
        if (onScreen) ComputerLinkService.hideQuestion(context)
        resume()
    }

    /** After a restart of the phone or the app, too. */
    fun resume() {
        scope.launch {
            load()
            update()
        }
    }

    fun setEnabled(enabled: Boolean) = change { it.copy(enabled = enabled) }

    fun setAsksFirst(asksFirst: Boolean) = change { it.copy(asksFirst = asksFirst) }

    fun setUsesTailscale(uses: Boolean) {
        change { it.copy(usesTailscale = uses) }
        if (!uses) connections.filter { isFromTailscale(it.wire.localAddress) }.forEach { it.wire.close() }
    }

    fun setSavesForLater(saves: Boolean) {
        change { it.copy(savesForLater = saves) }
        // Connected computers come straight back, and `hello` tells them.
        connections.filter { it.computerId != null }.forEach { it.wire.close() }
    }

    fun setRunsInBackground(runs: Boolean) = change { it.copy(runsInBackground = runs) }

    /** Android dropped the notification that was shown before the person allowed them. */
    fun onNotificationsAllowed() {
        if (_state.value.runsInBackground) ComputerLinkService.start(context, isOnScreen, showAgain = true)
    }

    fun remove(computer: LinkedComputer) {
        change { saved -> saved.copy(computers = saved.computers.filterNot { it.id == computer.id }) }
        connections.filter { it.computerId == computer.id }.forEach { it.wire.close() }
    }

    /** Delete All Data emptied the encrypted store; forget what is still in memory. */
    fun reset() {
        savedCalls = emptyList()
        change { State() }
    }

    fun answer(answer: ComputerLinkAnswer) {
        this.answer?.complete(answer)
    }

    private suspend fun load() {
        if (isLoaded) return
        val saved = withContext(Dispatchers.IO) { store.load() }
        if (isLoaded) return
        isLoaded = true
        savedCalls = saved.savedCalls
        _state.update {
            it.copy(
                enabled = saved.enabled, asksFirst = saved.asksFirst, usesTailscale = saved.usesTailscale,
                savesForLater = saved.savesForLater, runsInBackground = saved.runsInBackground, computers = saved.computers
            )
        }
    }

    private fun change(transform: (State) -> State) {
        scope.launch {
            load()
            _state.update(transform)
            save()
            update()
        }
    }

    private suspend fun save() {
        val state = _state.value
        val saved = ComputerLinkStore.Saved(
            state.enabled, state.asksFirst, state.usesTailscale, state.savesForLater, state.runsInBackground, state.computers, savedCalls
        )
        withContext(Dispatchers.IO) { store.save(saved) }
    }

    // MARK: - Listening

    private fun update() {
        val runsInBackground = _state.value.enabled && _state.value.runsInBackground
        if (runsInBackground) ComputerLinkService.start(context, isOnScreen) else ComputerLinkService.stop(context)
        val shouldListen = _state.value.enabled && isOnScreen || runsInBackground
        if (shouldListen && listening == null) listening = scope.launch { listen() }
        if (!shouldListen) stop()
    }

    private fun stop() {
        listening?.cancel()
        listening = null
        server?.let { runCatching { it.close() } }
        server = null
        announcement?.let { runCatching { nsd?.unregisterService(it) } }
        announcement = null
        connections.toList().forEach { it.wire.close() }
        answer(ComputerLinkAnswer.NO_ANSWER)
        actions = null
        _state.update { it.copy(status = Status.OFF) }
    }

    private suspend fun listen() {
        _state.update { it.copy(status = Status.STARTING) }
        var opened: ServerSocket? = null
        try {
            withContext(Dispatchers.IO) { opened = runCatching { open(PREFERRED_PORT) }.recoverCatching { open(0) }.getOrNull() }
            val socket = opened
            if (socket != null) {
                server = socket
                _state.update { it.copy(status = Status.READY, port = socket.localPort) }
                announce(socket.localPort)
                while (true) {
                    val client = withContext(Dispatchers.IO) { socket.accept() }
                    if (connections.size >= MAXIMUM_CONNECTIONS || !mayConnect(client.localAddress)) client.close()
                    else scope.launch { serve(client) }
                }
            }
        } catch (closed: IOException) {
            // `stop` closed it, or the port went away.
        } finally {
            opened?.close()
        }
        if (listening?.isActive == true) _state.update { it.copy(status = Status.FAILED) }
    }

    private fun open(port: Int) = ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(port))
    }

    private val nsd get() = context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    /** Best effort: the settings page also shows the address to type. */
    private fun announce(port: Int) {
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {
                Log.w(TAG, "The phone could not be announced: $code")
            }
        }
        val info = NsdServiceInfo().apply {
            serviceName = "Fud AI on ${phoneName()}"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        runCatching { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onSuccess { announcement = listener }
            .onFailure { Log.w(TAG, "The phone could not be announced", it) }
    }

    // MARK: - Messages

    private suspend fun serve(socket: Socket) {
        val wire = try {
            withContext(Dispatchers.IO) {
                socket.tcpNoDelay = true
                ComputerLinkWire(socket)
            }
        } catch (failure: IOException) {
            runCatching { socket.close() }
            return
        }
        stayAwake(HANDSHAKE_MILLIS)
        val connection = Connection(wire)
        connections += connection
        val tooSlow = scope.launch {
            delay(HANDSHAKE_MILLIS)
            wire.close()
        }
        try {
            talk(connection, tooSlow)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Closed, or a message that didn't open or make sense: the connection just ends.
        } finally {
            tooSlow.cancel()
            wire.close()
            connections -= connection
            refreshConnected()
        }
    }

    private suspend fun talk(connection: Connection, tooSlow: Job) {
        val wire = connection.wire
        val first = wire.next()
        if ((first["v"] as? JsonPrimitive)?.intOrNull != ComputerLinkCrypto.VERSION) return wire.refuse("version")
        when (first.text("mode")) {
            "pair" -> pair(connection, first, tooSlow)
            "session" -> {
                val computer = computer(first.text("id")) ?: return wire.refuse("unknown_computer")
                val computerKey = first.bytes("key", ComputerLinkCrypto.KEY_LENGTH)
                val pair = ComputerLinkCrypto.newKeyPair()
                val shared = ComputerLinkCrypto.sharedSecret(pair.private, computerKey)
                wire.put(buildJsonObject {
                    put("v", ComputerLinkCrypto.VERSION)
                    put("key", base64(ComputerLinkCrypto.encode(pair.public as ECPublicKey)))
                    put("nonce", base64(ComputerLinkCrypto.randomBytes()))
                })
                val secret = Base64.getDecoder().decode(computer.secret)
                wire.secure(ComputerLinkCrypto.keys(shared + secret, wire.plainMessages, "fudai session"))
                // Only the computer that knows the secret can send a message that opens.
                var request = wire.next()
                tooSlow.cancel()
                connection.computerId = computer.id
                refreshConnected()
                markUsed(computer.id)
                while (true) {
                    val result = answerRequest(request, computer)
                    wire.put(buildJsonObject {
                        put("id", request["id"] ?: JsonNull)
                        put("result", result)
                    })
                    request = wire.next()
                }
            }
            else -> wire.refuse("version")
        }
    }

    private suspend fun pair(connection: Connection, first: JsonObject, tooSlow: Job) {
        val wire = connection.wire
        if (!isPageOpen || !isOnScreen) return wire.refuse("not_pairing")
        if (isPairing) return wire.refuse("busy")
        isPairing = true
        try {
            val computerKey = first.bytes("key", ComputerLinkCrypto.KEY_LENGTH)
            val name = cleanName(first.text("name"), text(R.string.computer_link_unnamed))
            val pair = ComputerLinkCrypto.newKeyPair()
            val phoneKey = ComputerLinkCrypto.encode(pair.public as ECPublicKey)
            val shared = ComputerLinkCrypto.sharedSecret(pair.private, computerKey)
            val phoneNonce = ComputerLinkCrypto.randomBytes()
            wire.put(buildJsonObject {
                put("v", ComputerLinkCrypto.VERSION)
                put("key", base64(phoneKey))
                put("commit", base64(ComputerLinkCrypto.commitment(phoneKey, computerKey, phoneNonce)))
            })
            val computerNonce = wire.next().bytes("nonce", ComputerLinkCrypto.NONCE_LENGTH)
            wire.put(buildJsonObject { put("nonce", base64(phoneNonce)) })
            wire.secure(ComputerLinkCrypto.keys(shared, wire.plainMessages, "fudai pair"))
            tooSlow.cancel()

            val code = ComputerLinkCrypto.code(computerKey, phoneKey, computerNonce, phoneNonce)
            if (ask(ComputerLinkQuestion.Connect(name, code)) != ComputerLinkAnswer.ALLOWED) return wire.refuse("declined")
            if (!_state.value.enabled) return
            val computer = LinkedComputer(
                id = UUID.randomUUID().toString(), name = name,
                secret = base64(ComputerLinkCrypto.randomBytes()), lastUsedMillis = System.currentTimeMillis()
            )
            // Told first: a computer that gave up while the question was open isn't kept.
            wire.put(buildJsonObject {
                putJsonObject("paired") {
                    put("id", computer.id)
                    put("secret", computer.secret)
                    put("phone", phoneName())
                }
            })
            _state.update { it.copy(computers = it.computers + computer) }
            save()
        } finally {
            isPairing = false
        }
    }

    private suspend fun answerRequest(request: JsonObject, computer: LinkedComputer): JsonObject = when (request.text("method")) {
        "hello" -> buildJsonObject {
            put("app", BuildConfig.VERSION_NAME)
            put("platform", "android")
            put("phone", phoneName())
            put("later", _state.value.savesForLater)
            put("tools", JsonArray(currentActions().availableTools().map { it.mcp }))
            if (_state.value.usesTailscale) tailscaleAddress()?.let { put("tailscale", "$it:${_state.value.port}") }
        }
        "call" -> {
            val params = request["params"] as? JsonObject ?: JsonObject(emptyMap())
            val name = params.text("name").orEmpty()
            val key = params.text("key")?.take(64)
            calls.withLock {
                stayAwake(ANSWER_MILLIS + HANDSHAKE_MILLIS)
                // The person may have removed the computer or turned this off while it waited.
                if (!_state.value.enabled || listening == null || computer(computer.id) == null) {
                    ToolResults.error(ToolError.CANCELLED, "Connect to Computer was turned off.")
                } else if (key != null && key in savedCalls) {
                    // The computer didn't hear back the first time.
                    ToolResults.ok { put("already_saved", true) }
                } else if (!isOnScreen && currentActions().needsScreen(name)) {
                    ToolResults.error(ToolError.UNSUPPORTED, "Fud AI isn't open on the phone's screen. Ask the user to open it first.")
                } else {
                    currentActions().run(name, params["arguments"] as? JsonObject ?: JsonObject(emptyMap())) { change ->
                        if (_state.value.asksFirst) ask(ComputerLinkQuestion.Change(computer.name, change)) else ComputerLinkAnswer.ALLOWED
                    }.also { if (key != null && ToolResults.isOk(it)) markSaved(key) }
                }.also { stayAwake(AFTERWARDS_MILLIS) }
            }.also { markUsed(computer.id) }
        }
        else -> JsonObject(emptyMap())
    }

    /** One question at a time; a second one meanwhile isn't answered. */
    private suspend fun ask(question: ComputerLinkQuestion): ComputerLinkAnswer {
        if (answer != null || listening == null) return ComputerLinkAnswer.NO_ANSWER
        val waiting = CompletableDeferred<ComputerLinkAnswer>()
        answer = waiting
        _question.value = question
        if (!isOnScreen) ComputerLinkService.showQuestion(context, question.computer)
        return try {
            withTimeoutOrNull(ANSWER_MILLIS) { waiting.await() } ?: ComputerLinkAnswer.NO_ANSWER
        } finally {
            answer = null
            _question.value = null
            ComputerLinkService.hideQuestion(context)
        }
    }

    private suspend fun markSaved(key: String) {
        savedCalls = (savedCalls + key).takeLast(KEPT_CALLS)
        save()
    }

    private fun stayAwake(millis: Long) {
        if (!isOnScreen) wakeLock.acquire(millis)
    }

    private fun currentActions(): ComputerLinkActions = actions ?: makeActions().also { actions = it }

    private fun computer(id: String?): LinkedComputer? = _state.value.computers.firstOrNull { it.id == id }

    private fun refreshConnected() {
        _state.update { state -> state.copy(connectedIds = connections.mapNotNull { it.computerId }.toSet()) }
    }

    private suspend fun markUsed(id: String) {
        val now = System.currentTimeMillis()
        if (now - (computer(id)?.lastUsedMillis ?: return) <= 60_000) return
        _state.update { state -> state.copy(computers = state.computers.map { if (it.id == id) it.copy(lastUsedMillis = now) else it }) }
        save()
    }

    private suspend fun ComputerLinkWire.next(): JsonObject = withContext(Dispatchers.IO) { receive() }
    private suspend fun ComputerLinkWire.put(message: JsonObject) = withContext(Dispatchers.IO) { send(message) }
    private suspend fun ComputerLinkWire.refuse(error: String) = put(buildJsonObject { put("error", error) })

    // MARK: - Values

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.bytes(key: String, count: Int): ByteArray =
        Base64.getDecoder().decode(text(key) ?: throw IOException("Bad message"))
            .also { if (it.size != count) throw IOException("Bad message") }

    private fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun text(id: Int): String = AppLocalization.context(context).getString(id)

    private fun phoneName(): String {
        val named = runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
        // Bonjour separates names with dots.
        return (named?.takeIf { it.isNotBlank() } ?: Build.MODEL).replace('.', ' ')
    }

    /** This phone's address on the Wi-Fi, for when the computer can't find it. */
    fun wifiAddress(): String? =
        addresses(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_ETHERNET)
            .firstOrNull { it is Inet4Address }?.hostAddress

    /** This phone's address in the person's Tailscale network, while the Tailscale app is on. */
    fun tailscaleAddress(): String? =
        addresses(NetworkCapabilities.TRANSPORT_VPN).firstOrNull { it is Inet4Address && isTailscale(it) }?.hostAddress

    /** [address] is the one on this phone the computer connected to. A mobile network must not reach the app. */
    private fun mayConnect(address: InetAddress): Boolean =
        address !in addresses(NetworkCapabilities.TRANSPORT_CELLULAR) && (_state.value.usesTailscale || !isFromTailscale(address))

    private fun isFromTailscale(address: InetAddress): Boolean =
        isTailscale(address) && address in addresses(NetworkCapabilities.TRANSPORT_VPN)

    @Suppress("DEPRECATION") // The one way to list networks without following every change.
    private fun addresses(vararg transports: Int) = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        manager.allNetworks.filter { network ->
            manager.getNetworkCapabilities(network)?.let { can ->
                // A VPN also has the transports it runs over.
                can.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == (NetworkCapabilities.TRANSPORT_VPN in transports) &&
                    transports.any(can::hasTransport)
            } == true
        }.flatMap { network -> manager.getLinkProperties(network)?.linkAddresses.orEmpty().map { it.address } }
    }.getOrDefault(emptyList())

    companion object {
        private const val TAG = "ComputerLink"
        private const val SERVICE_TYPE = "_fudai._tcp"
        const val PREFERRED_PORT = 47820
        private const val MAXIMUM_CONNECTIONS = 8
        private const val HANDSHAKE_MILLIS = 10_000L
        private const val ANSWER_MILLIS = 45_000L
        private const val AFTERWARDS_MILLIS = 3_000L
        private const val KEPT_CALLS = 300

        private val TAILSCALE_IPV6 = listOf(0xFD, 0x7A, 0x11, 0x5C, 0xA1, 0xE0).map { it.toByte() }

        /** Tailscale gives every device an address from 100.64.0.0/10 and fd7a:115c:a1e0::/48. */
        internal fun isTailscale(address: InetAddress): Boolean {
            val bytes = address.address
            return if (bytes.size == 4) bytes[0].toInt() == 100 && bytes[1].toInt() and 0xC0 == 0x40
            else bytes.take(TAILSCALE_IPV6.size) == TAILSCALE_IPV6
        }

        /** The computer chose this text, so it is one short line before a person sees it. */
        internal fun cleanName(name: String?, unnamed: String): String {
            val hidden = setOf(CharCategory.CONTROL, CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR)
            return name.orEmpty().filter { it.category !in hidden }.trim().take(40).ifEmpty { unnamed }
        }
    }
}
