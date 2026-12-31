package com.apoorvdarshan.calorietracker.services.coros

import com.apoorvdarshan.calorietracker.models.CardioDistance
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** What a reply of COROS's `querySportRecords` says, by the rules in shared/coros/README.md. */
class CorosReply(
    val outcome: Outcome,
    val records: List<CorosRecord> = emptyList(),
    /** Whether every workout of the reply could be read, so one that isn't in it is gone. */
    val complete: Boolean = false,
    /** Workouts in the reply, readable or not. */
    val count: Int = 0
) {
    enum class Outcome { RECORDS, EMPTY, UNREADABLE, FAILED, LIMITED, REFUSED }

    /** [text] is null when the body had none; [error] is the protocol's own error message. */
    class Body(val text: String?, val isError: Boolean, val error: String? = null)

    companion object {
        private val header = Regex("""^\s*\d+\.\s+.+?\s+[—–-]\s+(\d{4}-\d{2}-\d{2})\s*$""")
        private val timestamp = Regex("""\b(startTimestamp|endTimestamp)\s*[=:]\s*(\d{1,18})\b""")
        private val duration = Regex("""^(?:(\d{1,4}):)?(\d{1,3}):(\d{2})$""")
        private val distance = Regex("""^(\d+(?:\.\d+)?)\s*(km|m)$""", RegexOption.IGNORE_CASE)
        private val calories = Regex("""^(\d+(?:\.\d+)?)\s*(?:kcal|cal)?$""", RegexOption.IGNORE_CASE)

        private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
        private val refused = words("""credential|unauthori[sz]ed|authenticat|(invalid|expired|missing) (access )?token|token (is |has )?(invalid|expired|missing)""")
        private val limited = words("""limit|quota|too many requests""")
        private val none = words("""^no\b.*\b(record|activit|workout).*\bfound\b|\(0 records\)""")
        private val empty = words("""^no\b.*\bfound\b|\(0 records\)|not available yet|^null$""")
        private val failed = words("""error|fail|anomal|exception|invalid|denied|forbidden|unavailable|timed? ?out""")

        /** The body is JSON, or an event stream whose last `data:` line is that JSON. */
        fun body(body: String): Body {
            val json = json(body) ?: body.lineSequence().lastOrNull { it.startsWith("data:") }?.let { json(it.removePrefix("data:")) }
            val error = json?.get("error") as? JsonObject
            val result = json?.get("result") as? JsonObject
            if (error != null || result == null) return Body(null, true, (error?.get("message") as? JsonPrimitive)?.contentOrNull)
            val text = (result["content"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
                .mapNotNull { (it["text"] as? JsonPrimitive)?.contentOrNull }
            return Body(
                text.takeIf { it.isNotEmpty() }?.joinToString("\n"),
                (result["isError"] as? JsonPrimitive)?.booleanOrNull == true
            )
        }

        fun of(body: Body): CorosReply {
            val reply = parse(body.text ?: body.error.orEmpty())
            val explained = reply.outcome == Outcome.REFUSED || reply.outcome == Outcome.LIMITED
            return if (!body.isError || explained) reply else CorosReply(Outcome.FAILED)
        }

        fun parse(raw: String): CorosReply {
            val text = (raw.trim().takeIf { it.startsWith('"') }?.let { quoted ->
                runCatching { (Json.parseToJsonElement(quoted) as? JsonPrimitive)?.contentOrNull }.getOrNull()
            } ?: raw).trim()

            val blocks = mutableListOf<MutableList<String>>()
            for (line in text.lineSequence()) {
                if (header.matches(line)) blocks += mutableListOf(line) else blocks.lastOrNull()?.add(line)
            }
            if (blocks.isEmpty()) {
                return when {
                    refused.containsMatchIn(text) -> CorosReply(Outcome.REFUSED)
                    limited.containsMatchIn(text) -> CorosReply(Outcome.LIMITED)
                    // "null" or "not available yet" can mean COROS is not ready, so it must not delete anything.
                    empty.containsMatchIn(text) -> CorosReply(Outcome.EMPTY, complete = none.containsMatchIn(text))
                    failed.containsMatchIn(text) -> CorosReply(Outcome.FAILED)
                    else -> CorosReply(Outcome.UNREADABLE)
                }
            }

            // "Location" holds the name the person gave the workout, which can say anything.
            val described = blocks.map { block -> block.filterNot { it.trimStart().startsWith("Location:", ignoreCase = true) } }
            val finished = described.filterNot { block -> block.any { it.contains("in progress", ignoreCase = true) } }
            val records = finished.mapNotNull(::record)
            if (records.isEmpty() && finished.isNotEmpty()) return CorosReply(Outcome.UNREADABLE, count = blocks.size)
            return CorosReply(Outcome.RECORDS, records.distinctBy { it.id }, records.size == finished.size, blocks.size)
        }

        private fun record(lines: List<String>): CorosRecord? {
            val date = header.find(lines.first())?.groupValues?.get(1) ?: return null
            val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
            val fields = HashMap<String, String>()
            val times = HashMap<String, Long>()
            for (line in lines.drop(1)) {
                timestamp.findAll(line).forEach { times.putIfAbsent(it.groupValues[1], it.groupValues[2].toLong()) }
                for (part in line.split('|')) {
                    val name = part.substringBefore(':', "").trim().ifEmpty { continue }
                    fields.putIfAbsent(name.lowercase(java.util.Locale.ROOT), part.substringAfter(':').trim())
                }
            }
            val seconds = fields["duration"]?.let(duration::find)?.groupValues?.let { (_, h, m, s) ->
                (h.toIntOrNull() ?: 0) * 3_600 + m.toInt() * 60 + s.toInt()
            }?.takeIf { it > 0 } ?: return null
            // A time far from the workout's own date isn't in seconds, or isn't its start.
            val start = times["startTimestamp"]?.takeIf { abs(it / DAY_SECONDS - day.toEpochDay()) <= 2 }
            return CorosRecord(
                id = fields["labelid"]?.takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) } ?: return null,
                sportType = fields["sporttype"]?.toIntOrNull() ?: return null,
                date = date,
                durationSeconds = seconds,
                startTimestamp = start,
                endTimestamp = start?.let { from ->
                    times["endTimestamp"]?.takeIf { it > from && it - from <= MAX_LENGTH_SECONDS } ?: (from + seconds)
                },
                distanceMeters = fields["distance"]?.let(distance::find)?.groupValues?.let { (_, amount, unit) ->
                    CardioDistance.valid(amount.toBigDecimal().movePointRight(if (unit.equals("km", ignoreCase = true)) 3 else 0).toDouble())
                },
                calories = fields["calories"]?.let(calories::find)?.groupValues?.get(1)?.toDouble()?.roundToInt()?.takeIf { it > 0 }
            )
        }

        private fun json(text: String): JsonObject? = runCatching { Json.parseToJsonElement(text.trim()) as? JsonObject }.getOrNull()

        private const val DAY_SECONDS = 86_400L
        private const val MAX_LENGTH_SECONDS = 30 * DAY_SECONDS
    }
}
