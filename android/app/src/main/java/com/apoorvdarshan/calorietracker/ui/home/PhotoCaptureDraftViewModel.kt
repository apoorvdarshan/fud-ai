package com.apoorvdarshan.calorietracker.ui.home

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.apoorvdarshan.calorietracker.R
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Capture files are separate from logged-food photos, so diary cleanup cannot delete a draft. */
internal class CapturePhotoFiles(private val directory: File, private val saveError: String = "Could not save photo") {
    fun write(bytes: ByteArray): String {
        check(directory.isDirectory || directory.mkdirs()) { saveError }
        val name = "${UUID.randomUUID()}.jpg"
        val photo = File(directory, name)
        try { photo.writeBytes(bytes) } catch (error: Exception) {
            photo.delete()
            throw error
        }
        return name
    }

    fun read(name: String): ByteArray? = runCatching { file(name)?.takeIf { it.isFile }?.readBytes() }.getOrNull()
    fun delete(name: String) { file(name)?.delete() }
    private fun file(name: String): File? =
        name.takeIf { it == File(it).name && it.endsWith(".jpg") }?.let { File(directory, it) }
}

/** Retains captured bytes across rotation; saved state contains only small local filenames. */
internal class PhotoCaptureDraftViewModel(
    private val savedState: SavedStateHandle,
    private val files: CapturePhotoFiles,
    private val preferences: android.content.SharedPreferences? = null
) : ViewModel() {
    private val createdBeforeReset = resetGeneration
    private val _images = MutableStateFlow<List<ByteArray>>(emptyList())
    val images = _images.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    /** Bumped on [clear] so in-flight imports from a prior session never publish. */
    private var sessionGeneration = 0L
    /** Photo cap for the active AI setup; Groq's Qwen models accept three (#712). */
    private var maxImages = 10

    fun setMaxImages(value: Int) {
        maxImages = value.coerceAtLeast(1)
    }
    /** Ops queued before they acquire [mutex], so Analyze cannot race a pending import. */
    private var pendingOps = 0

    init {
        viewModelScope.launch {
            beginOp()
            mutex.withLock {
                try {
                    if (createdBeforeReset != resetGeneration) return@withLock
                    val restored = withContext(Dispatchers.IO) {
                        filenames().mapNotNull { name -> files.read(name)?.let { name to it } }
                    }
                    saveNames(restored.map { it.first })
                    _images.value = restored.map { it.second }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    _error.value = error.message
                } finally {
                    endOp()
                }
            }
        }
    }

    fun append(images: List<ByteArray>) = appendAsync { images }

    /**
     * Reads Photo Picker URIs on IO before persisting them. The picker can hand back cloud-only
     * photos that download on first open, so this must never run in the Activity Result callback.
     * Cap is applied inside the mutex against the active session's image list.
     *
     * @param failureMessage shown when a selected photo can't be read.
     * @param tooManyMessage shown when the batch is larger than the room the limit leaves.
     */
    fun importUris(resolver: ContentResolver, uris: List<Uri>, failureMessage: String, tooManyMessage: String) {
        if (uris.isEmpty()) return
        val generation = sessionGeneration
        appendAsync {
            if (generation != sessionGeneration) return@appendAsync emptyList()
            // The picker asks for at most the remaining slots, but the document picker some
            // devices fall back to ignores that. A larger batch is rejected whole with the
            // limit, before any photo is read, and never silently truncated (#801).
            if (uris.size > (maxImages - _images.value.size).coerceAtLeast(0)) {
                throw IllegalStateException(tooManyMessage)
            }
            val imported = withContext(Dispatchers.IO) {
                uris.map { uri -> ContentUriBytes.readBounded(resolver, uri) }
            }
            if (generation != sessionGeneration) return@appendAsync emptyList()
            // Reject the whole batch if any selected URI failed (oversized / unreadable)
            // so Analyze never runs on a silently truncated selection.
            if (imported.any { it == null } || imported.none { it != null && it.isNotEmpty() }) {
                throw IllegalStateException(failureMessage)
            }
            imported.filterNotNull()
        }
    }

    private fun appendAsync(load: suspend () -> List<ByteArray>) {
        beginOp()
        val generation = sessionGeneration
        viewModelScope.launch {
            mutex.withLock {
                try {
                    if (createdBeforeReset != resetGeneration || generation != sessionGeneration) return@withLock
                    val additions = load().filter { it.isNotEmpty() }
                    if (additions.isEmpty()) return@withLock
                    val addedNames = mutableListOf<String>()
                    try {
                        withContext(Dispatchers.IO) { additions.forEach { addedNames += files.write(it) } }
                        if (generation != sessionGeneration) {
                            withContext(Dispatchers.IO) { addedNames.forEach(files::delete) }
                            return@withLock
                        }
                        saveNames(filenames() + addedNames)
                        _images.value += additions
                    } catch (cancelled: CancellationException) {
                        withContext(NonCancellable + Dispatchers.IO) { addedNames.forEach(files::delete) }
                        throw cancelled
                    } catch (error: Exception) {
                        withContext(Dispatchers.IO) { addedNames.forEach(files::delete) }
                        _error.value = error.message
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    _error.value = error.message
                } finally {
                    endOp()
                }
            }
        }
    }

    fun remove(index: Int) {
        beginOp()
        viewModelScope.launch {
            mutex.withLock {
                try {
                    if (createdBeforeReset != resetGeneration) return@withLock
                    val names = filenames()
                    if (index !in names.indices) return@withLock
                    saveNames(names.filterIndexed { i, _ -> i != index })
                    _images.value = _images.value.filterIndexed { i, _ -> i != index }
                    withContext(Dispatchers.IO) { files.delete(names[index]) }
                } finally {
                    endOp()
                }
            }
        }
    }

    fun clear() {
        sessionGeneration += 1
        beginOp()
        viewModelScope.launch {
            mutex.withLock {
                try {
                    if (createdBeforeReset != resetGeneration) return@withLock
                    val old = filenames()
                    saveNames(emptyList())
                    _images.value = emptyList()
                    _error.value = null
                    withContext(Dispatchers.IO) { old.forEach(files::delete) }
                } finally {
                    endOp()
                }
            }
        }
    }

    fun dismissError() { _error.value = null }
    private fun filenames(): List<String> = preferences?.getString(PHOTO_FILES, null)?.split(',')
        ?.filter(String::isNotEmpty) ?: savedState[PHOTO_FILES] ?: emptyList()

    private fun saveNames(names: List<String>) {
        savedState[PHOTO_FILES] = names
        preferences?.edit()?.putString(PHOTO_FILES, names.joinToString(","))?.apply()
    }

    private fun beginOp() {
        pendingOps += 1
        _busy.value = true
    }

    private fun endOp() {
        pendingOps = (pendingOps - 1).coerceAtLeast(0)
        if (pendingOps == 0) _busy.value = false
    }

    companion object {
        private val mutex = Mutex()
        private var resetGeneration = 0L
        // Activity.recreate retains its ViewModelStore. Use a fresh owner key after a wipe.
        val ownerKey: String? get() = if (resetGeneration == 0L) null else "foodCapture.$resetGeneration"

        suspend fun deleteAll(context: Context) {
            mutex.withLock {
                resetGeneration++
                withContext(Dispatchers.IO) {
                    context.getSharedPreferences("food-entry-draft", Context.MODE_PRIVATE).edit().clear().commit()
                    File(context.filesDir, "food-capture-drafts").deleteRecursively()
                }
            }
        }

        private const val PHOTO_FILES = "capturePhotoFilenames"
        fun factory(context: Context) = viewModelFactory {
            initializer {
                PhotoCaptureDraftViewModel(createSavedStateHandle(),
                    CapturePhotoFiles(
                        File(context.applicationContext.filesDir, "food-capture-drafts"),
                        context.getString(R.string.camera_error_save)
                    ),
                    context.applicationContext.getSharedPreferences("food-entry-draft", Context.MODE_PRIVATE))
            }
        }
    }
}
