package com.apoorvdarshan.calorietracker.services.chatgptlink

import android.util.Log
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkActions
import com.apoorvdarshan.calorietracker.services.voice.ToolResults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.time.Instant
import java.util.Base64

/**
 * Settings → Connect to ChatGPT: keeps an encrypted copy of the last 90 days on Fud AI's server for
 * ChatGPT, and makes the changes a person asked ChatGPT for. Off until it is turned on, and nothing
 * runs while it is off. shared/chatgpt-link/README.md describes the server.
 */
class ChatGptLink internal constructor(
    /** Away from the main thread. */
    private val scope: CoroutineScope,
    private val load: () -> String?,
    private val save: (String?) -> Unit,
    private val diary: suspend () -> ChatGptLinkSnapshot,
    /** Sends something when food, water or a goal changes. */
    private val diaryChanges: Flow<*>,
    /** Everything in the diary, for the names in the list of changes. */
    private val foods: suspend () -> List<FoodEntry>,
    makeActions: () -> ComputerLinkActions,
    private val schedule: ChatGptLinkSchedule,
    /** Reading the key store waits for this when the app opens. */
    private val firstFrame: suspend () -> Unit = {},
    private val server: ChatGptLinkServer = ChatGptLinkServer(),
    private val now: () -> Instant = Instant::now
) {
    data class Code(val code: String, val expires: Instant)

    data class State internal constructor(
        internal val saved: ChatGptLinkSaved = ChatGptLinkSaved(),
        val isLoaded: Boolean = false,
        /** Null when there is none, or it ran out. */
        val code: Code? = null,
        /** Turning on, or getting a code. */
        val isBusy: Boolean = false,
        /** The last thing the person asked for didn't reach the server. */
        val couldNotConnect: Boolean = false
    ) {
        val isOn: Boolean get() = saved.record != null
        val isConnected: Boolean get() = saved.record?.connected == true
        val lastUsed: Instant? get() = saved.record?.lastUsed?.let(::instant)
        val writes: Boolean get() = saved.record?.writes != false
        val changes: List<ChatGptLinkChange> get() = saved.record?.changes.orEmpty()
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private val actions by lazy(makeActions)
    private val json = Json { ignoreUnknownKeys = true }
    private val storing = Any()
    private val syncing = Mutex()
    private val deleting = Mutex()
    @Volatile private var isOnScreen = false
    /** Goes up when this is turned off, so a turning on that began before knows. */
    @Volatile private var turnedOff = 0
    /** The server asked to wait until then. */
    @Volatile private var notBefore = Instant.MIN

    private val saved: ChatGptLinkSaved get() = _state.value.saved
    private val hasWork: Boolean get() = saved.record != null || saved.deleting.isNotEmpty()

    private val loading by lazy {
        val stored = runCatching { load()?.let { json.decodeFromString<ChatGptLinkSaved>(it) } }.getOrNull() ?: ChatGptLinkSaved()
        _state.update { it.copy(saved = stored, isLoaded = true) }
        scope.launch {
            _state.map { it.isOn }.distinctUntilChanged().collectLatest { isOn -> if (isOn) watchDiary() }
        }
    }

    /** Reads what is kept. Until then this counts as off. */
    suspend fun start() = withContext(Dispatchers.IO) { loading }

    // MARK: - On and off

    /** The person agreed: makes the link, sends the copy and gets the first code. */
    fun turnOn(): Job = ask {
        if (saved.record != null) return@ask
        val before = turnedOff
        val created = server.create()
        val key = Base64.getEncoder().encodeToString(ChatGptLinkCrypto.randomBytes(ChatGptLinkCrypto.KEY_LENGTH))
        val record = ChatGptLinkRecord(created.link, created.token, key)
        keep { it.copy(record = record) }
        if (turnedOff != before) {
            forget(deletingCopy = true)
            return@ask schedule.soon(0)
        }
        schedule.start()
        if (!sync()) schedule.soon(0)
        getCode(record)
    }

    /**
     * Off at once, also without a connection: the job ends before the server is asked. The copy's
     * deletion is remembered until the server confirms it.
     */
    fun turnOff(): Job = scope.launch {
        start()
        forget(deletingCopy = true)
        scope.launch { if (!finishDeleting()) schedule.soon(0) }
    }

    /** Writes what is left to do again, after Delete All Data emptied the key store. */
    fun saveAgain() = synchronized(storing) { store() }

    private fun forget(deletingCopy: Boolean) {
        turnedOff++
        val before = keep { saved ->
            val record = saved.record ?: return@keep saved
            val left = if (deletingCopy) saved.deleting + ChatGptLinkSaved.Deletion(record.link, record.token) else saved.deleting
            ChatGptLinkSaved(deleting = left)
        }
        _state.update { it.copy(code = null, couldNotConnect = false) }
        if (before.record != null) schedule.stop()
    }

    /** Asks the server to delete the copies of links that were turned off. False when some are left. */
    private suspend fun finishDeleting(): Boolean = deleting.withLock {
        var isDone = true
        for (deletion in saved.deleting) {
            try {
                server.delete(deletion.link, deletion.token)
                keep { it.copy(deleting = it.deleting - deletion) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                isDone = false
            }
        }
        isDone
    }

    // MARK: - The page

    fun newCode(): Job = ask {
        val record = saved.record ?: return@ask
        // The copy may not have reached the server yet.
        sync()
        getCode(record)
    }

    private suspend fun getCode(record: ChatGptLinkRecord) {
        val answer = checking(record) { server.code(record.link, record.token, record.key) }
        val code = Code(answer.code, instant(answer.expiresAt) ?: now().plusSeconds(CODE_SECONDS))
        _state.update { if (it.saved.record?.link == record.link) it.copy(code = code) else it }
    }

    /** Runs while the page is open: gets a code if there is none, and notices when ChatGPT connects. */
    suspend fun watch() {
        start()
        dropOldCode()
        if (_state.value.isConnected) return refreshStatus()
        if (_state.value.isOn && _state.value.code == null) newCode().join()
        _state.map { if (it.isConnected) null else it.code }.distinctUntilChanged().collectLatest { code ->
            // Nobody can connect without a code.
            while (code != null && now() < code.expires) {
                delay(STATUS_MILLIS)
                refreshStatus()
            }
            dropOldCode()
        }
    }

    private fun dropOldCode() = _state.update { if (it.code != null && it.code.expires <= now()) it.copy(code = null) else it }

    private suspend fun refreshStatus() {
        val record = saved.record ?: return
        try {
            val status = checking(record) { server.status(record.link, record.token) }
            update(record) { it.copy(connected = status.connected, lastUsed = status.lastUsed ?: it.lastUsed) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The page asks again.
        }
    }

    /** Let ChatGPT Make Changes. */
    fun setWrites(allowed: Boolean): Job = scope.launch {
        update(saved.record ?: return@launch) { it.copy(writes = allowed) }
        if (!sync()) schedule.soon(0)
    }

    /** Does what the person asked for, one thing at a time. */
    private fun ask(action: suspend () -> Unit): Job = scope.launch {
        start()
        if (_state.getAndUpdate { it.copy(isBusy = true) }.isBusy) return@launch
        _state.update { it.copy(couldNotConnect = false) }
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            warn("The server didn't answer", error)
            // The page shows that this is off when the server no longer has the link.
            if ((error as? ChatGptLinkHttpException)?.isUnknownLink != true) _state.update { it.copy(couldNotConnect = true) }
        } finally {
            _state.update { it.copy(isBusy = false) }
        }
    }

    // MARK: - When to send

    fun setOnScreen(onScreen: Boolean) {
        isOnScreen = onScreen
        scope.launch {
            firstFrame()
            start()
            if (!hasWork) return@launch
            // Leaving the screen may close the app, so the rest is left to the worker.
            if (!onScreen || !catchUp()) schedule.soon(0)
        }
    }

    /** Asks for ChatGPT's changes and sends what changed here. False when it has to be tried again. */
    internal suspend fun catchUp(): Boolean {
        start()
        val hasDeleted = finishDeleting()
        return sync(gettingChanges = true) && hasDeleted
    }

    private suspend fun watchDiary() = diaryChanges.drop(1).collectLatest {
        if (isOnScreen || syncing.isLocked) {
            // A few changes in a row are sent together.
            delay(CHANGE_SECONDS * 1000)
            scope.launch { if (!sync()) schedule.soon(0) }
        } else {
            schedule.soon(CHANGE_SECONDS)
        }
    }

    // MARK: - Sending

    private class Call(val body: ChatGptLinkServer.Sync, val sent: Map<String, String>)

    /** [names] has the 90 days there are now, to forget older ones. */
    private class Upload(val calls: List<Call>, val names: Set<String>)

    /**
     * Sends what changed. With [gettingChanges] it asks for ChatGPT's changes even when nothing did.
     * False when it has to be tried again later.
     */
    internal suspend fun sync(gettingChanges: Boolean = false): Boolean = syncing.withLock {
        try {
            if (now() < notBefore) return@withLock false
            syncAll(gettingChanges)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            (error as? ChatGptLinkHttpException)?.retryAfterSeconds?.let { notBefore = now().plusSeconds(it) }
            warn("Sync will be tried again", error)
            // Nothing is left to send when the server no longer has the link.
            saved.record == null
        }
    }

    private suspend fun syncAll(gettingChanges: Boolean) {
        var asks = gettingChanges
        while (true) {
            val record = saved.record ?: return
            val upload = upload(diary(), record)
            val calls = upload.calls.ifEmpty { if (asks) listOf(Call(ChatGptLinkServer.Sync(), emptyMap())) else return }
            var ops = emptyList<ChatGptLinkServer.Op>()
            calls.forEachIndexed { index, call ->
                // Only once every day is there: the server then stops adding those changes itself.
                val body = if (index == calls.lastIndex) call.body.copy(applied = record.applied) else call.body
                val answer = checking(record) { server.sync(record.link, record.token, body) }
                val isCurrent = update(record) {
                    it.copy(connected = answer.connected, sent = (it.sent + call.sent).filterKeys(upload.names::contains))
                }
                if (!isCurrent) return
                ops = answer.ops
            }
            // Another turn tells the server they are done, and gets any that are left.
            if (!apply(ops, record)) return
            asks = true
        }
    }

    private fun upload(snapshot: ChatGptLinkSnapshot, record: ChatGptLinkRecord): Upload {
        val key = Base64.getDecoder().decode(record.key)
        val calls = mutableListOf<Call>()
        var days = mutableListOf<ChatGptLinkServer.Day>()
        var sent = mutableMapOf<String, String>()
        var state: String? = null
        var size = 0
        fun finishCall() {
            if (sent.isNotEmpty()) calls += Call(ChatGptLinkServer.Sync(days = days.ifEmpty { null }, state = state), sent)
            days = mutableListOf()
            sent = mutableMapOf()
            state = null
            size = 0
        }

        val stateText = ChatGptLinkContents.state(snapshot, record.writes)
        val stateHash = ChatGptLinkContents.fingerprint(stateText)
        if (record.sent[ChatGptLinkRecord.STATE] != stateHash) {
            state = ChatGptLinkCrypto.seal(stateText, key, record.link, ChatGptLinkRecord.STATE)
            sent[ChatGptLinkRecord.STATE] = stateHash
        }
        // Today first: it is what people ask about.
        val contents = ChatGptLinkContents.days(snapshot)
        for ((day, text) in contents.entries.sortedByDescending { it.key }) {
            val hash = ChatGptLinkContents.fingerprint(text)
            if (record.sent[day] == hash) continue
            val blob = ChatGptLinkCrypto.seal(text, key, record.link, "day:$day")
            if (days.size == DAYS_PER_CALL || (days.isNotEmpty() && size + blob.length > BYTES_PER_CALL)) finishCall()
            days += ChatGptLinkServer.Day(day, blob)
            sent[day] = hash
            size += blob.length
        }
        finishCall()
        return Upload(calls, contents.keys + ChatGptLinkRecord.STATE)
    }

    // MARK: - Changes from ChatGPT

    /** Runs them one at a time, in order, and remembers each. True when there were any. */
    private suspend fun apply(ops: List<ChatGptLinkServer.Op>, record: ChatGptLinkRecord): Boolean {
        val applied = saved.record?.applied ?: return false
        val waiting = ops.filter { it.seq > applied }.sortedBy { it.seq }
        for (op in waiting) {
            // A change and its number are saved together, also when the worker is stopped.
            val isCurrent = withContext(NonCancellable) {
                val current = saved.record?.takeIf { it.link == record.link } ?: return@withContext false
                // One that fails is dropped, and so is everything while changes are turned off.
                val changes = if (current.writes) run(op, record) else emptyList()
                update(record) {
                    it.copy(applied = op.seq, changes = (changes.reversed() + it.changes).take(ChatGptLinkRecord.KEPT_CHANGES))
                }
            }
            if (!isCurrent) return false
        }
        return waiting.isNotEmpty()
    }

    private suspend fun run(op: ChatGptLinkServer.Op, record: ChatGptLinkRecord): List<ChatGptLinkChange> {
        val call = runCatching {
            json.parseToJsonElement(ChatGptLinkCrypto.open(op.blob, Base64.getDecoder().decode(record.key), record.link, "op:${op.seq}")) as JsonObject
        }.getOrNull() ?: return emptyList()
        val name = call.text("name") ?: return emptyList()
        val arguments = call["arguments"] as? JsonObject ?: return emptyList()
        val at = (call.text("at")?.let(::instant) ?: now()).toEpochMilli()
        suspend fun entry(id: String?) = foods().firstOrNull { it.id.toString().equals(id, ignoreCase = true) }
        fun change(kind: ChatGptLinkChange.Kind, food: FoodEntry) = ChatGptLinkChange(kind, at, food.name, food.calories)

        val before = entry(arguments.text("entry_id"))
        val result = actions.runAgreed(name, arguments)
        if (name == "log_meal") {
            // Some can be saved even when the rest failed.
            val ids = (result["entry_ids"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull }
            return ids.mapNotNull { entry(it) }.map { change(ChatGptLinkChange.Kind.LOGGED, it) }
        }
        if (!ToolResults.isOk(result)) return emptyList()
        return when (name) {
            "log_water" -> (result["water_ml"] as? JsonPrimitive)?.intOrNull?.let { ChatGptLinkChange(ChatGptLinkChange.Kind.WATER, at, amount = it) }
            "update_food_entry" -> entry(arguments.text("entry_id"))?.let { change(ChatGptLinkChange.Kind.UPDATED, it) }
            else -> before?.let { change(ChatGptLinkChange.Kind.DELETED, it) }
        }.let(::listOfNotNull)
    }

    // MARK: - What is kept

    /** Asks the server something about [record], and turns this off when it no longer has the link. */
    private suspend fun <T> checking(record: ChatGptLinkRecord, call: suspend () -> T): T = try {
        call()
    } catch (error: ChatGptLinkHttpException) {
        if (error.isUnknownLink && saved.record?.link == record.link) forget(deletingCopy = false)
        throw error
    }

    /** False when [record]'s link was turned off meanwhile. Nothing changes then. */
    private fun update(record: ChatGptLinkRecord, change: (ChatGptLinkRecord) -> ChatGptLinkRecord): Boolean {
        var isCurrent = false
        keep { saved ->
            val current = saved.record?.takeIf { it.link == record.link } ?: return@keep saved
            isCurrent = true
            saved.copy(record = change(current))
        }
        return isCurrent
    }

    /** Returns what was kept before. */
    private fun keep(change: (ChatGptLinkSaved) -> ChatGptLinkSaved): ChatGptLinkSaved = synchronized(storing) {
        val before = saved
        val after = change(before)
        if (after != before) {
            _state.update { it.copy(saved = after, code = if (after.record?.connected == true) null else it.code) }
            store()
        }
        before
    }

    private fun store() = save(if (saved == ChatGptLinkSaved()) null else json.encodeToString(saved))

    private companion object {
        const val TAG = "ChatGptLink"
        const val CHANGE_SECONDS = 5L
        const val STATUS_MILLIS = 4_000L
        const val CODE_SECONDS = 600L
        const val DAYS_PER_CALL = 31
        /** A call can have 2 MB. This leaves room for the state. */
        const val BYTES_PER_CALL = 1_500_000

        /** Without the error's own text, which could quote the server's answer. Plain unit tests have no log. */
        fun warn(message: String, error: Exception) {
            val reason = (error as? ChatGptLinkHttpException)?.status?.toString() ?: error.javaClass.simpleName
            runCatching { Log.w(TAG, "$message ($reason)") }
        }

        fun instant(text: String): Instant? = runCatching { Instant.parse(text) }.getOrNull()
        fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    }
}
