package com.apoorvdarshan.calorietracker

import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One value of a `shared/<topic>/examples.json`, the examples both apps' tests follow. */
class SharedExample(val value: JsonElement) {
    /** A field every example has. A missing one fails the test, so a typo can't pass as null. */
    operator fun get(key: String): SharedExample = optional(key) ?: error("no \"$key\" in $value")
    operator fun get(index: Int): SharedExample = list[index]

    /** A field that may be left out. */
    fun optional(key: String): SharedExample? = value.jsonObject[key]?.let(::SharedExample)

    val orNull: SharedExample? get() = takeUnless { value is JsonNull }
    val list: List<SharedExample> get() = value.jsonArray.map(::SharedExample)
    val fields: Map<String, SharedExample> get() = value.jsonObject.mapValues { SharedExample(it.value) }
    val strings: List<String> get() = list.map { it.string }
    val string: String get() = value.jsonPrimitive.also { check(it.isString) { "$it is no text" } }.content
    val int: Int get() = value.jsonPrimitive.int
    val double: Double get() = value.jsonPrimitive.double
    val bool: Boolean get() = value.jsonPrimitive.boolean
    val date: LocalDate get() = LocalDate.parse(string)
    val dateTime: LocalDateTime get() = LocalDateTime.parse(string)
    override fun toString(): String = value.toString()

    companion object {
        fun load(topic: String, file: String = "examples.json"): SharedExample {
            val path = "shared/$topic/$file"
            var dir = File("").absoluteFile
            while (!File(dir, path).exists()) dir = dir.parentFile ?: error("$path not found")
            return SharedExample(Json.parseToJsonElement(File(dir, path).readText()))
        }
    }
}

/** The rows of a list that has to have some, so an emptied file can't pass. */
fun SharedExample.rows(key: String): List<SharedExample> = this[key].list.also { check(it.isNotEmpty()) { "no $key" } }

/** "streakMaster" for STREAK_MASTER, as the examples and the iOS app spell it. */
val Enum<*>.sharedName: String
    get() = name.lowercase().split("_").reduce { all, word -> all + word.replaceFirstChar(Char::uppercase) }
