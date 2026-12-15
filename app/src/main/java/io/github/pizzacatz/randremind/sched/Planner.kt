package io.github.pizzacatz.randremind.sched

import io.github.pizzacatz.randremind.data.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Pure scheduling rules: no Android, no clock, no storage. */
object Planner {
    data class Plan(val times: List<LocalDateTime>, val through: LocalDate)

    private const val DAY = 24 * 60
    private const val MIN_GAP = 5.0
    private const val HORIZON_DAYS = 5 * 366L

    fun firstDay(s: Settings): DayOfWeek =
        if (s.firstDay in 1..7) DayOfWeek.of(s.firstDay) else WeekFields.of(Locale.getDefault()).firstDayOfWeek

    /** Length of the daily window. An end at or before the start runs past midnight; equal means all day. */
    fun windowMinutes(r: Reminder): Int {
        val d = (r.endTime.toSecondOfDay() - r.startTime.toSecondOfDay()) / 60
        return if (d <= 0) d + DAY else d
    }

    fun isValidDay(r: Reminder, d: LocalDate, weekStart: DayOfWeek): Boolean {
        if (r.filter == FilterType.DATES) return d in r.dates
        if (d < r.startDate || r.endDate?.let { d > it } == true) return false
        if (d.dayOfWeek.value !in r.daysOfWeek || d.dayOfMonth !in r.daysOfMonth || d.monthValue !in r.months) return false
        if (r.weeksOfMonth.isNotEmpty()) {
            val nth = (d.dayOfMonth - 1) / 7
            val last = d.dayOfMonth + 7 > d.lengthOfMonth()
            if (nth !in r.weeksOfMonth && !(last && 5 in r.weeksOfMonth)) return false
        }
        return isRepeatDay(r, d, weekStart)
    }

    /**
     * "Every 2 weeks" with no days picked means the start date's weekday; with days picked it means those
     * days in every second week. Months and years work the same way.
     */
    private fun isRepeatDay(r: Reminder, d: LocalDate, weekStart: DayOfWeek): Boolean {
        val n = max(1, r.repeatCount)
        val s = r.startDate
        val pickedDays = r.daysOfWeek.size < 7
        val pickedInMonth = pickedDays || r.daysOfMonth.size < 31 || r.weeksOfMonth.isNotEmpty()
        return when (r.repeatUnit) {
            RepeatUnit.DAY -> ChronoUnit.DAYS.between(s, d) % n == 0L
            RepeatUnit.WEEK -> {
                val a = s.with(TemporalAdjusters.previousOrSame(weekStart))
                val b = d.with(TemporalAdjusters.previousOrSame(weekStart))
                ChronoUnit.WEEKS.between(a, b) % n == 0L && (pickedDays || d.dayOfWeek == s.dayOfWeek)
            }
            RepeatUnit.MONTH ->
                ChronoUnit.MONTHS.between(YearMonth.from(s), YearMonth.from(d)) % n == 0L &&
                    (pickedInMonth || d.dayOfMonth == min(s.dayOfMonth, d.lengthOfMonth()))
            RepeatUnit.YEAR ->
                (d.year - s.year) % n == 0 &&
                    (pickedInMonth || r.months.size < 12 ||
                        d.month == s.month && d.dayOfMonth == min(s.dayOfMonth, d.lengthOfMonth()))
        }
    }

    private fun periodOf(r: Reminder, d: LocalDate, weekStart: DayOfWeek): Pair<LocalDate, LocalDate> {
        val spread = r.mode == TriggerMode.RANDOM || r.mode == TriggerMode.LESS_RANDOM || r.mode == TriggerMode.EVEN
        return when (if (spread) r.period else Period.DAY) {
            Period.DAY -> d to d
            Period.WEEK -> d.with(TemporalAdjusters.previousOrSame(weekStart)).let { it to it.plusDays(6) }
            Period.MONTH -> d.withDayOfMonth(1) to d.with(TemporalAdjusters.lastDayOfMonth())
        }
    }

    /** [count] offsets in 0..range, one per equal slot, each moved within its slot by up to [wiggle] (0..1). */
    fun spread(range: Int, count: Int, wiggle: Double, rng: Random): List<Int> {
        if (range <= 0 || count <= 0) return emptyList()
        val n = min(count, range)
        val slot = range.toDouble() / n
        val gap = min(MIN_GAP, slot / 2)
        var prev = -gap
        return List(n) { i ->
            val v = (i + 0.5) * slot + slot * wiggle * (rng.nextDouble() - 0.5)
            prev = max(v, prev + gap).coerceIn(0.0, range - 1.0)
            prev.toInt()
        }.distinct()
    }

    private fun timesFor(r: Reminder, days: List<LocalDate>, s: Settings, rng: Random): List<LocalDateTime> {
        val window = windowMinutes(r)
        return when (r.mode) {
            TriggerMode.SPECIFIC -> days.flatMap { d -> r.times.map { d.atTime(it) } }
            TriggerMode.INTERVAL -> days.flatMap { d ->
                (0..(if (window == DAY) DAY - 1 else window) step max(1, r.intervalMinutes)).map { d.atTime(r.startTime).plusMinutes(it.toLong()) }
            }
            else -> {
                val pct = when (r.mode) { TriggerMode.RANDOM -> s.randomPct; TriggerMode.LESS_RANDOM -> s.lessRandomPct; else -> s.evenPct }
                spread(window * days.size, r.count, pct / 100.0, rng).map { days[it / window].atTime(r.startTime).plusMinutes((it % window).toLong()) }
            }
        }.sorted()
    }

    /**
     * The next batch of times strictly after [now]. [after] is the last day already planned; pass null to plan
     * afresh (the current period is then generated whole and its elapsed part dropped). Null = never fires again.
     */
    fun next(r: Reminder, now: LocalDateTime, after: LocalDate?, s: Settings, rng: Random = Random): Plan? {
        val week = firstDay(s)
        val today = now.toLocalDate()
        // Yesterday's window may still be open if it runs past midnight.
        var day = if (after != null && after >= today.minusDays(1)) after.plusDays(1) else periodOf(r, today.minusDays(1), week).first
        val limit = today.plusDays(HORIZON_DAYS)
        while (day <= limit) {
            if (r.filter == FilterType.NORMAL && r.endDate?.let { day > it } == true) return null
            if (r.filter == FilterType.DATES && r.dates.none { it >= day }) return null
            val (start, end) = periodOf(r, day, week)
            val days = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.filter { isValidDay(r, it, week) }.toList()
            if (days.isNotEmpty()) {
                val times = timesFor(r, days, s, rng).filter { it > now }
                if (times.isNotEmpty()) return Plan(times, end)
            }
            day = end.plusDays(1)
        }
        return null
    }
}
