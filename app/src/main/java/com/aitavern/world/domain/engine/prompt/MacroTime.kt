package com.aitavern.world.domain.engine.prompt

import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

internal object MacroTime {
    fun format(name: String, args: List<String>, now: ZonedDateTime): String? = runCatching {
        when (name) {
            "time" -> when (args.size) {
                0 -> now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.US))
                1 -> {
                    val offset = UTC_OFFSET.matchEntire(args[0].trim()) ?: return now.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
                    val sign = if (offset.groupValues[1] == "-") -1 else 1
                    val hours = offset.groupValues[2].toInt()
                    val minutes = offset.groupValues[3].toIntOrNull()
                    val totalMinutes = if (minutes != null) hours * 60 + minutes else if (hours < 16) hours * 60 else hours
                    now.withZoneSameInstant(ZoneOffset.ofTotalSeconds(sign * totalMinutes * 60))
                        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
                }
                else -> null
            }
            "date" -> noArguments(args) { now.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)) }
            "weekday" -> noArguments(args) { now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US) }
            "isotime" -> noArguments(args) { now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US)) }
            "isodate" -> noArguments(args) { now.toLocalDate().toString() }
            "datetimeformat" -> args.singleOrNull()?.let { momentFormat(it, now) }
            "timediff" -> if (args.size != 2) null else {
                val left = parse(args[0].trim(), now.zone) ?: return "Invalid date"
                val right = parse(args[1].trim(), now.zone) ?: return "Invalid date"
                val difference = Duration.between(right, left)
                val duration = humanize(difference)
                if (difference.isNegative || difference.isZero) "$duration ago" else "in $duration"
            }
            else -> null
        }
    }.getOrNull()

    private inline fun noArguments(args: List<String>, render: () -> String): String? =
        if (args.isEmpty()) render() else null

    private fun momentFormat(pattern: String, now: ZonedDateTime): String = FORMAT_TOKEN.replace(pattern) { token ->
        val value = token.value
        if (value.startsWith('[')) value.drop(1).dropLast(1) else {
            val datePattern = FORMATS[value] ?: value
            val result = now.format(DateTimeFormatter.ofPattern(datePattern, Locale.US))
            if (value == "a") result.lowercase(Locale.US) else result
        }
    }

    private fun parse(text: String, zone: ZoneId): Instant? =
        runCatching { Instant.parse(text) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text.replace(' ', 'T')).atZone(zone).toInstant() }.getOrNull()
            ?: runCatching { LocalDate.parse(text).atStartOfDay(zone).toInstant() }.getOrNull()

    fun humanize(duration: Duration): String {
        val seconds = abs(duration.toMillis().toDouble()) / 1000
        val minutes = (seconds / 60).roundToLong()
        val hours = (seconds / 3600).roundToLong()
        val days = (seconds / 86400).roundToLong()
        val months = (seconds / 2629746).roundToLong()
        val years = (seconds / 31556952).roundToLong()
        return when {
            seconds < 45 -> "a few seconds"
            minutes <= 1 -> "a minute"
            minutes < 45 -> "$minutes minutes"
            hours <= 1 -> "an hour"
            hours < 22 -> "$hours hours"
            days <= 1 -> "a day"
            days < 26 -> "$days days"
            months <= 1 -> "a month"
            months < 11 -> "$months months"
            years <= 1 -> "a year"
            else -> "$years years"
        }
    }

    private val UTC_OFFSET = Regex("""UTC([+-])(\d{1,4})(?::(\d{2}))?""", RegexOption.IGNORE_CASE)
    private val FORMATS = mapOf(
        "YYYY" to "uuuu", "YY" to "uu", "D" to "d", "DD" to "dd", "ddd" to "EEE", "dddd" to "EEEE",
        "A" to "a", "ZZ" to "xx", "Z" to "xxx", "L" to "MM/dd/uuuu", "LL" to "MMMM d, uuuu",
        "LLL" to "MMMM d, uuuu h:mm a", "LLLL" to "EEEE, MMMM d, uuuu h:mm a", "LT" to "h:mm a", "LTS" to "h:mm:ss a",
    )
    private val FORMAT_TOKEN = Regex("""\[[^]]*]|YYYY|YY|M{1,4}|D{1,2}|d{3,4}|HH?|hh?|mm?|ss?|S{1,3}|[Aa]|ZZ?|LTS|LT|L{1,4}""")
}
