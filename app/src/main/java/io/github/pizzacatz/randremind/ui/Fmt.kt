package io.github.pizzacatz.randremind.ui

import android.content.Context
import android.text.format.DateFormat
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.sched.Planner
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

object Fmt {
    fun time(c: Context, t: LocalTime): String = t.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm a"))
    /** "9 AM" instead of "9:00 AM", for tight lines. */
    private fun short(c: Context, t: LocalTime) = if (t.minute == 0 && !DateFormat.is24HourFormat(c)) hour(c, t.hour) else time(c, t)
    fun hour(c: Context, h: Int): String = LocalTime.of(h, 0).format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(c)) "HH" else "h a"))
    fun date(d: LocalDate): String = d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    fun day(d: LocalDate): String {
        val n = d.toEpochDay() - LocalDate.now().toEpochDay()
        return when {
            n == 0L -> "Today"
            n == 1L -> "Tomorrow"
            n == -1L -> "Yesterday"
            n in 2..6 -> d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
            else -> date(d)
        }
    }
    fun relative(c: Context, t: LocalDateTime) = if (t.toLocalDate() == LocalDate.now()) time(c, t.toLocalTime()) else "${day(t.toLocalDate())} ${time(c, t.toLocalTime())}"
    fun isSecret(s: Settings, r: Reminder) = s.hideRandomTimes && (r.mode == TriggerMode.RANDOM || r.mode == TriggerMode.LESS_RANDOM)
    /** When a reminder comes next, unless that is meant to be a surprise. */
    fun next(c: Context, s: Settings, r: Reminder, t: LocalDateTime) = if (isSecret(s, r)) "Some time " + day(t.toLocalDate()).let { if (it in setOf("Today", "Tomorrow")) it.lowercase() else it } else relative(c, t)
    fun weekday(iso: Int, style: TextStyle = TextStyle.SHORT): String = DayOfWeek.of(iso).getDisplayName(style, Locale.getDefault())
    fun month(m: Int, style: TextStyle = TextStyle.SHORT): String = Month.of(m).getDisplayName(style, Locale.getDefault())
    fun weekOrder(s: Settings) = Planner.firstDay(s).let { f -> (0L..6L).map { f.plus(it).value } }

    fun days(set: Set<Int>, s: Settings): String = when (set) {
        (1..7).toSet() -> "Every day"
        (1..5).toSet() -> "Weekdays"
        setOf(6, 7) -> "Weekends"
        emptySet<Int>() -> "No days"
        else -> weekOrder(s).filter { it in set }.joinToString { weekday(it) }
    }
    fun monthDays(set: Set<Int>) = if (set.size == 31) "All" else if (set.isEmpty()) "None" else set.sorted().joinToString()
    fun months(set: Set<Int>) = if (set.size == 12) "All" else if (set.isEmpty()) "None" else set.sorted().joinToString { month(it) }
    fun weeks(set: Set<Int>) = if (set.isEmpty()) "Every week" else set.sorted().joinToString { WEEKS_OF_MONTH[it] }
    fun every(n: Int, u: RepeatUnit) = if (n == 1) "Every ${u.one}" else "Every $n ${u.many}"
    fun minutes(m: Int) = when { m == 0 -> "Off"; m % 60 == 0 -> "${m / 60} hour${if (m == 60) "" else "s"}"; m == 1 -> "1 minute"; else -> "$m minutes" }

    /** One line describing when a reminder fires. */
    fun summary(c: Context, r: Reminder, s: Settings): String {
        val window = if (r.startTime == r.endTime) "all day" else "${short(c, r.startTime)} – ${short(c, r.endTime)}"
        val what = when (r.mode) {
            TriggerMode.SPECIFIC -> if (r.times.isEmpty()) "No times set" else r.times.joinToString { short(c, it) }
            TriggerMode.INTERVAL -> "Every ${minutes(r.intervalMinutes).removePrefix("1 ")}, $window"
            else -> "${if (r.count == 1) "Once" else "${r.count} times"} a ${r.period.label.lowercase()}, $window"
        }
        val days = if (r.filter == FilterType.DATES) (if (r.dates.size == 1) date(r.dates[0]) else "${r.dates.size} dates")
        else listOfNotNull(days(r.daysOfWeek, s), every(r.repeatCount, r.repeatUnit).lowercase().takeIf { r.repeatCount > 1 || r.repeatUnit != RepeatUnit.DAY }).joinToString(", ")
        return "$what\n$days"
    }
}
