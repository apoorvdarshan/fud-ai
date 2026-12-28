package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.FoodEmoji
import com.apoorvdarshan.calorietracker.models.FoodEmojiList
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.needsAutomaticEmoji
import com.apoorvdarshan.calorietracker.models.stillNeedsAutomaticEmoji
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gives a barcode or manual food an emoji after it was logged. The rules are in
 * shared/food-emoji; iOS has the same ones in Services/AutomaticFoodEmoji.swift.
 */
class AutomaticFoodEmoji(
    private val scope: CoroutineScope,
    private val isEnabled: suspend () -> Boolean,
    private val diary: suspend () -> List<FoodEntry>,
    private val save: suspend (emoji: String, entry: FoodEntry) -> Unit,
    /** One try. Null when there is no AI to ask, which hosted AI counts as. */
    private val askAi: suspend (name: String) -> String?,
    private val words: () -> FoodEmojiList,
    private val language: () -> String,
    /** How long the AI has to answer before the word list is used. */
    private val timeoutMillis: Long = 15_000
) {
    /** One food at a time, so copying a whole day doesn't send all its foods at once. */
    private val turn = Mutex()

    /** Returns at once; the emoji follows in the background. */
    fun entryLogged(entry: FoodEntry): Job? {
        if (!entry.needsAutomaticEmoji) return null
        return scope.launch {
            turn.withLock {
                // Nobody asked for this, so nobody is told what went wrong.
                quietly { fill(entry) }
            }
        }
    }

    private suspend fun fill(entry: FoodEntry) {
        // The user may have removed, renamed or changed the food while it waited its turn.
        if (!isEnabled()) return
        val entries = diary()
        if (!entries.stillNeedsAutomaticEmoji(entry)) return
        val emoji = FoodEmoji.used(entry.name, entries.map { Triple(it.name, it.emoji, it.timestamp) })
            ?: found(FoodEmoji.promptName(entry.name))
            ?: return
        save(emoji, entry)
    }

    private suspend fun found(name: String): String? {
        if (name.isEmpty()) return null
        val answer = quietly { withTimeoutOrNull(timeoutMillis) { askAi(name) } }
        return answer?.let(FoodEmoji::single)?.takeUnless(FoodEmoji::isFallback)
            ?: words().emoji(name, language())
    }

    private suspend fun <T> quietly(work: suspend () -> T): T? = try {
        work()
    } catch (_: CancellationException) {
        // Also what a timeout inside the work throws, which is only a failure.
        currentCoroutineContext().ensureActive()
        null
    } catch (_: Exception) {
        null
    }
}
