package com.example.data.model

import java.time.LocalTime
import java.util.Locale

/**
 * One tolerant parser for every class time in the app ("9:00", "09:00", "9.30 am", "1:00 PM", "1300").
 *
 * The old code required a strict "HH:mm" and silently replaced anything else with 9:00-10:00, which
 * made classes entered as "9:30" or "2:00" look like they were already over.
 */
object ClassTime {

    private val PATTERN = Regex("""^(\d{1,2})(?:[:.]?(\d{2}))?(?::\d{2})?\s*([AP])?\.?\s*M?\.?$""")

    fun parse(raw: String): LocalTime? {
        val match = PATTERN.matchEntire(raw.trim().uppercase(Locale.ROOT)) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: return null
        when (match.groupValues[3]) {
            "P" -> if (hour < 12) hour += 12
            "A" -> if (hour == 12) hour = 0
            // No AM/PM: nobody has a lecture at 2 in the morning, so 1-5 means the afternoon
            else -> if (hour in 1..5) hour += 12
        }
        return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
    }

    fun to24Hour(time: LocalTime): String = String.format(Locale.ROOT, "%02d:%02d", time.hour, time.minute)

    fun to12Hour(time: LocalTime): String {
        val hour = if (time.hour % 12 == 0) 12 else time.hour % 12
        return String.format(Locale.ROOT, "%d:%02d %s", hour, time.minute, if (time.hour >= 12) "PM" else "AM")
    }

    /** Canonical "HH:mm" start and end, or null if either is unreadable or the class would not end after it starts. */
    fun normalizeRange(start: String, end: String): Pair<String, String>? {
        val from = parse(start) ?: return null
        var to = parse(end) ?: return null
        // "11:00 - 7:00" with no AM/PM can only end in the evening
        val hasMeridiem = end.contains('m', ignoreCase = true)
        if (!to.isAfter(from) && !hasMeridiem && to.hour < 12) to = to.plusHours(12)
        return if (to.isAfter(from)) to24Hour(from) to to24Hour(to) else null
    }
}
