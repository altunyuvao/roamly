package com.roamly.app.ui.aiplan

import com.roamly.app.model.AiTripPlan
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class DayPart { Morning, Afternoon, Evening }

data class PlanSlot(val part: DayPart, val lines: List<String>)

data class PlanDay(
    val number: Int,
    /** Text after "Gün N" on the heading line, e.g. "Tarihi Yarımada". */
    val title: String?,
    val slots: List<PlanSlot>,
    /** Lines that belong to the day but to none of the three parts. */
    val notes: List<String>,
)

/**
 * [days] is empty when the text has no recognisable day structure; [overview] then holds everything.
 * [warnings] are the validator's notes (e.g. suggestions that could not be verified on the map).
 */
data class ParsedPlan(
    val overview: List<String>,
    val days: List<PlanDay>,
    val warnings: List<String> = emptyList(),
)

/** Uses the structured JSON plan when there is one, otherwise falls back to splitting the text. */
fun parseAiPlan(plan: AiTripPlan): ParsedPlan = plan.json?.let { parsePlanJson(it) } ?: parsePlan(plan.text)

private val PlanJsonParser = Json { ignoreUnknownKeys = true }

@Serializable
private data class PlanJsonDto(
    val overview: List<String> = emptyList(),
    val days: List<PlanJsonDayDto> = emptyList(),
    val warnings: List<String> = emptyList(),
)

@Serializable
private data class PlanJsonDayDto(
    val day: Int? = null,
    val title: String? = null,
    val morning: List<String> = emptyList(),
    val afternoon: List<String> = emptyList(),
    val evening: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
)

/** Null when the JSON is malformed or has no days, so the caller can fall back to the text. */
fun parsePlanJson(json: String): ParsedPlan? = try {
    val dto = PlanJsonParser.decodeFromString<PlanJsonDto>(json)
    if (dto.days.isEmpty()) {
        null
    } else {
        ParsedPlan(
            overview = dto.overview.bullets(),
            days = dto.days.mapIndexed { index, d ->
                PlanDay(
                    number = d.day ?: (index + 1),
                    title = d.title?.trim()?.ifEmpty { null },
                    slots = listOf(
                        DayPart.Morning to d.morning,
                        DayPart.Afternoon to d.afternoon,
                        DayPart.Evening to d.evening,
                    ).mapNotNull { (part, items) ->
                        items.bullets().takeIf { it.isNotEmpty() }?.let { PlanSlot(part, it) }
                    },
                    notes = d.notes.bullets(),
                )
            },
            warnings = dto.warnings.map { it.trim() }.filter { it.isNotEmpty() },
        )
    }
} catch (e: IllegalArgumentException) {
    // SerializationException is an IllegalArgumentException.
    null
}

private fun List<String>.bullets(): List<String> = map { it.trim() }.filter { it.isNotEmpty() }.map { "• $it" }

private val DayHeading = Regex("""^(?:(\d+)\s*\.\s*gün|gün\s*(\d+))\s*[:\-–—.]?\s*(.*)$""", RegexOption.IGNORE_CASE)
private val PartHeading = Regex(
    """^(sabah|öğleden\s+sonra|öğle|akşam)(?:\s*\([^)]*\))?\s*[:\-–—]?\s*(.*)$""",
    RegexOption.IGNORE_CASE,
)

/**
 * Best-effort split of the model's Markdown-ish Turkish text into days and morning/afternoon/evening
 * parts. The text is never dropped: whatever isn't recognised stays visible as overview or notes lines.
 */
fun parsePlan(text: String): ParsedPlan {
    val overview = mutableListOf<String>()
    val days = mutableListOf<DayBuilder>()
    var day: DayBuilder? = null
    var part: DayPart? = null

    for (raw in text.lines()) {
        val line = raw.cleanLine()
        if (line.isEmpty()) continue

        val dayMatch = DayHeading.matchEntire(line.removePrefix("• "))
        if (dayMatch != null) {
            val number = (dayMatch.groupValues[1].ifEmpty { dayMatch.groupValues[2] }).toIntOrNull() ?: (days.size + 1)
            day = DayBuilder(number, dayMatch.groupValues[3].trim().trim('-', '–', '—', ':').trim().ifEmpty { null })
            days += day
            part = null
            continue
        }
        val current = day
        if (current == null) {
            overview += line
            continue
        }
        val partMatch = PartHeading.matchEntire(line.removePrefix("• "))
        if (partMatch != null) {
            part = partMatch.groupValues[1].toDayPart()
            val rest = partMatch.groupValues[2].trim()
            if (rest.isNotEmpty()) current.add(part, rest)
            continue
        }
        current.add(part, line)
    }
    return ParsedPlan(overview = overview, days = days.map { it.build() })
}

private class DayBuilder(val number: Int, val title: String?) {
    private val slots = linkedMapOf<DayPart, MutableList<String>>()
    private val notes = mutableListOf<String>()

    fun add(part: DayPart?, line: String) {
        if (part == null) notes += line else slots.getOrPut(part) { mutableListOf() } += line
    }

    fun build() = PlanDay(
        number = number,
        title = title,
        slots = DayPart.entries.mapNotNull { p -> slots[p]?.let { PlanSlot(p, it) } },
        notes = notes,
    )
}

private fun String.toDayPart(): DayPart {
    val key = lowercase(java.util.Locale.forLanguageTag("tr"))
    return when {
        key.startsWith("sabah") -> DayPart.Morning
        key.startsWith("akşam") -> DayPart.Evening
        else -> DayPart.Afternoon
    }
}

/** Removes Markdown heading/emphasis markers and turns list markers into a bullet. */
private fun String.cleanLine(): String {
    var s = trim()
    if (s.matches(Regex("""^[-*_=]{3,}$"""))) return ""
    s = s.trimStart('#').trim()
    val bullet = s.startsWith("* ") || s.startsWith("- ") || s.startsWith("• ")
    if (bullet) s = s.substring(2).trim()
    s = s.replace("**", "").replace("__", "").trim()
    // A lone "*" left over from emphasis.
    s = s.trim('*').trim()
    return if (bullet && s.isNotEmpty()) "• $s" else s
}
