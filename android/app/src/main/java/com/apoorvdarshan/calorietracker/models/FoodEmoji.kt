package com.apoorvdarshan.calorietracker.models

import java.text.Normalizer
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Emojis for barcode and manual foods. The rules and their examples are in shared/food-emoji;
// iOS has the same ones in Models/FoodEmoji.swift.

/** What counts as an emoji, and which foods still need one. */
object FoodEmoji {
    /** The stand-in a barcode lookup gives, without the invisible character that may follow it. */
    private const val STAND_IN = "🏷"

    /** What a food without an emoji shows on its edit page. */
    const val PLACEHOLDER = "🍽️"

    /** The text when it is exactly one emoji, otherwise null. Spaces around it don't count. */
    fun single(text: String): String? = text.trim().takeIf { pattern.matches(it) }

    /** The last emoji of what was typed, so a new one takes the place of the one before it. */
    fun last(text: String): String? = pattern.findAll(text).lastOrNull()?.value

    /** Whether [emoji] is missing or only the stand-in a barcode lookup gives. */
    fun isFallback(emoji: String?): Boolean {
        val plain = emoji.orEmpty().replace("\uFE0F", "").trim()
        return plain.isEmpty() || plain == STAND_IN
    }

    /**
     * The food's name as the AI gets it: one line of at most 100 characters. It can come from a
     * product database, so nothing in it may look like a new line of the prompt.
     */
    fun promptName(name: String): String {
        val line = name.replace(UNPRINTED, " ").split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        val points = line.codePoints().limit(100).toArray()
        return String(points, 0, points.size).trim()
    }

    /** The newest emoji the diary has for the same food name, leaving out the stand-ins. */
    fun used(name: String, diary: List<Triple<String, String?, Instant>>): String? {
        val key = FoodEmojiList.normalized(name)
        if (key.isEmpty()) return null
        return diary
            .filter { (other, emoji) -> !isFallback(emoji) && FoodEmojiList.normalized(other) == key }
            .maxByOrNull { it.third }
            ?.second
    }

    private val UNPRINTED = Regex("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}\\p{Zs}]")

    /** Flags, keycaps, and pictures with a skin tone, a tag or others joined to them. */
    private val pattern: Regex = run {
        val picture = """[\x{1F004}\x{1F0CF}\x{1F18E}\x{1F191}-\x{1F19A}\x{1F201}\x{1F21A}\x{1F22F}\x{1F232}-\x{1F23A}""" +
            """\x{1F250}\x{1F251}\x{1F300}-\x{1F3FA}\x{1F400}-\x{1F64F}\x{1F680}-\x{1F6FF}\x{1F7E0}-\x{1F7F0}""" +
            """\x{1F90C}-\x{1F9FF}\x{1FA70}-\x{1FAFF}\x{231A}\x{231B}\x{23E9}-\x{23EC}\x{23F0}\x{23F3}\x{25FD}\x{25FE}""" +
            """\x{2614}\x{2615}\x{2648}-\x{2653}\x{267F}\x{2693}\x{26A1}\x{26AA}\x{26AB}\x{26BD}\x{26BE}\x{26C4}\x{26C5}""" +
            """\x{26CE}\x{26D4}\x{26EA}\x{26F2}\x{26F3}\x{26F5}\x{26FA}\x{26FD}\x{2705}\x{270A}\x{270B}\x{2728}\x{274C}""" +
            """\x{274E}\x{2753}-\x{2755}\x{2757}\x{2795}-\x{2797}\x{27B0}\x{27BF}\x{2B1B}\x{2B1C}\x{2B50}\x{2B55}]"""
        // Text symbols are an emoji only with the selector that says so.
        val symbol = """[\x{A9}\x{AE}\x{203C}\x{2049}\x{2122}\x{2139}\x{2194}-\x{21AA}\x{2300}-\x{27BF}\x{2934}\x{2935}""" +
            """\x{2B00}-\x{2BFF}\x{3030}\x{303D}\x{3297}\x{3299}]"""
        val extras = """[\x{1F3FB}-\x{1F3FF}]?(?:[\x{E0020}-\x{E007E}]+\x{E007F})?"""
        val first = """(?:$picture\x{FE0F}?|$symbol\x{FE0F})$extras"""
        val joined = """(?:\x{200D}(?:$picture|$symbol)\x{FE0F}?$extras)*"""
        val flag = """[\x{1F1E6}-\x{1F1FF}]{2}"""
        val keycap = """[0-9#*]\x{FE0F}?\x{20E3}"""
        Regex("$flag|$keycap|$first$joined")
    }
}

/** A barcode or manual food without a photo that has no emoji of its own. */
val FoodEntry.needsAutomaticEmoji: Boolean
    get() = (source == FoodSource.BARCODE || source == FoodSource.MANUAL) &&
        allImageFilenames.isEmpty() && FoodEmoji.isFallback(emoji)

/** Whether the logged [entry] is still there as it was logged, without an emoji of its own. */
fun List<FoodEntry>.stillNeedsAutomaticEmoji(entry: FoodEntry): Boolean = any { it.isUntouched(entry) }

/** The diary with the emoji of a food that was just logged filled in. Nothing else about it changes. */
fun List<FoodEntry>.withAutomaticEmoji(emoji: String, entry: FoodEntry): List<FoodEntry> =
    if (stillNeedsAutomaticEmoji(entry)) map { if (it.isUntouched(entry)) it.copy(emoji = emoji) else it } else this

private fun FoodEntry.isUntouched(logged: FoodEntry) = id == logged.id && name == logged.name && needsAutomaticEmoji

/**
 * The bundled food words, `food_emojis.json`: the emojis of the picker, and what a food's name
 * is matched with when no AI answers. Android reads the file from iOS's resources.
 */
class FoodEmojiList private constructor(foods: List<Food>) {
    val emojis: List<String> = foods.map { it.emoji }

    private class Word(val language: String, val index: Int)

    private val words: Map<String, List<Word>> = buildMap<String, MutableList<Word>> {
        foods.forEachIndexed { index, food ->
            food.words.forEach { (language, list) ->
                list.forEach { getOrPut(normalized(it)) { mutableListOf() }.add(Word(language, index)) }
            }
        }
    }
    private val longest = words.keys.maxOfOrNull { it.codePointCount(0, it.length) } ?: 0

    @Serializable
    private class Food(val emoji: String, val words: Map<String, List<String>>)

    @Serializable
    private class File(val foods: List<Food>)

    /**
     * The emoji of the longest listed word in [name]. Of two equally long ones the later counts
     * ("rice milk" is milk), and the same word in several languages goes to the app's [language],
     * then English, then the first in the list.
     */
    fun emoji(name: String, language: String): String? {
        val own = language.lowercase().substringBefore('-').substringBefore('_')
        val text = normalized(name).codePoints().toArray()
        var best: Pair<List<Int>, Int>? = null
        for (start in text.indices) {
            for (length in 1..minOf(longest, text.size - start)) {
                val found = words[String(text, start, length)] ?: continue
                if (!isWhole(text, start, length)) continue
                for (word in found) {
                    val isOwn = word.language == own
                    // Up to three letters are too often another word in another language.
                    if (!isOwn && word.language != "en" && length <= 3 && !runsOn(text[start])) continue
                    val rank = listOf(length, start, if (isOwn) 2 else if (word.language == "en") 1 else 0, -word.index)
                    if (best == null || isHigher(rank, best.first)) best = rank to word.index
                }
            }
        }
        return best?.let { emojis[it.second] }
    }

    companion object {
        const val ASSET_NAME = "food_emojis.json"

        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): FoodEmojiList = FoodEmojiList(json.decodeFromString<File>(text).foods)

        /** Lowercase, without accents, and with single spaces for dashes: how words are compared. */
        fun normalized(text: String): String {
            val plain = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFKD)
            val result = StringBuilder(plain.length)
            for (char in plain) {
                // Accents, Arabic vowel signs and hamzas, the Hindi nukta.
                if (char in '\u0300'..'\u036F' || char in '\u064B'..'\u0655' || char == '\u093C') continue
                result.append(LETTERS[char] ?: char)
            }
            return Normalizer.normalize(result, Normalizer.Form.NFC)
                .split(SPACES).filter { it.isNotEmpty() }.joinToString(" ")
        }

        private val SPACES = Regex("[\\s\\p{Z}\\-‐‑–_]+")

        private val LETTERS: Map<Char, String> = mapOf(
            'ı' to "i", 'ł' to "l", 'ø' to "o", 'đ' to "d", 'ß' to "ss", 'æ' to "ae", 'œ' to "oe",
            '’' to "'", '‘' to "'", 'ʼ' to "'", '`' to "'"
        )

        private fun isHigher(rank: List<Int>, other: List<Int>): Boolean {
            val difference = rank.indices.firstOrNull { rank[it] != other[it] } ?: return false
            return rank[difference] > other[difference]
        }

        /** Whether the text around the part lets it be a word of its own. */
        private fun isWhole(text: IntArray, start: Int, length: Int): Boolean {
            val alone = length == 1
            val end = start + length
            if ((alone || !runsOn(text[start])) && start > 0 && isPartOfWord(text[start - 1])) return false
            if ((alone || !runsOn(text[end - 1])) && end < text.size && isPartOfWord(text[end])) return false
            return true
        }

        /** Chinese characters, kana and Korean syllables, which are written without spaces between words. */
        private fun runsOn(point: Int): Boolean =
            point in 0x3040..0x30FF || point in 0x3400..0x4DBF || point in 0x4E00..0x9FFF || point in 0xAC00..0xD7A3

        private fun isPartOfWord(point: Int): Boolean = when (Character.getType(point).toByte()) {
            Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
            Character.MODIFIER_LETTER, Character.OTHER_LETTER, Character.DECIMAL_DIGIT_NUMBER,
            Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK -> true
            else -> false
        }
    }
}
