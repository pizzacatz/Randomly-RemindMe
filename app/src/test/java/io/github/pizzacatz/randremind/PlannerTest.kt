package io.github.pizzacatz.randremind

import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.net.Updater
import io.github.pizzacatz.randremind.sched.Planner
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.zip.DeflaterOutputStream
import kotlin.random.Random

class PlannerTest {
    private val s = Settings(firstDay = 1)
    private val mon = LocalDate.of(2026, 12, 14) // a Monday
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m)
    private val base = Reminder(startDate = mon, startTime = LocalTime.of(9, 0), endTime = LocalTime.of(20, 0))

    /** Every time that would fire in the [n] days from [from], the way the engine chains plans. */
    private fun run(r: Reminder, from: LocalDateTime, n: Long, set: Settings = s): List<LocalDateTime> {
        val out = mutableListOf<LocalDateTime>()
        var now = from; var through: LocalDate? = null
        while (true) {
            val p = Planner.next(r, now, through, set, Random(out.size)) ?: break
            out += p.times; now = p.times.last(); through = p.through
            if (now > from.plusDays(n)) break
        }
        return out.filter { it <= from.plusDays(n) }
    }

    @Test fun randomStaysInWindowWithRightCount() = repeat(200) { seed ->
        val p = Planner.next(base, at(mon, 0), null, s, Random(seed))!!
        assertEquals(10, p.times.size)
        assertTrue(p.times.all { it.toLocalDate() == mon && it.toLocalTime() >= base.startTime && it.toLocalTime() < base.endTime })
        assertEquals(p.times, p.times.distinct().sorted())
    }

    @Test fun midDayPlanOnlyKeepsTheFuture() {
        val p = Planner.next(base, at(mon, 15), null, s, Random(1))!!
        assertTrue(p.times.size in 3..6 && p.times.all { it > at(mon, 15) })
    }

    @Test fun evenIsEven() {
        val p = Planner.next(base.copy(mode = TriggerMode.EVEN, count = 11), at(mon, 0), null, s)!!
        assertEquals(List(11) { LocalTime.of(9 + it, 30) }, p.times.map { it.toLocalTime() })
    }

    @Test fun overnightWindowCrossesMidnight() {
        val r = base.copy(startTime = LocalTime.of(22, 0), endTime = LocalTime.of(6, 0), mode = TriggerMode.EVEN, count = 8)
        val t = run(r, at(mon, 12), 1)
        assertEquals(8, t.size)
        assertTrue(t.any { it.toLocalDate() == mon.plusDays(1) })
        // Editing at 1 am must not lose the rest of the window that began yesterday.
        assertEquals(mon.plusDays(1), Planner.next(r, at(mon.plusDays(1), 1), null, s)!!.times.first().toLocalDate())
    }

    @Test fun weekPeriodSpreadsOverChosenDays() {
        val r = base.copy(period = Period.WEEK, count = 3, daysOfWeek = setOf(1, 3, 5))
        val t = run(r, at(mon, 0), 20)
        assertEquals(9, t.size)
        assertTrue(t.all { it.dayOfWeek.value in setOf(1, 3, 5) })
    }

    @Test fun repeatRules() {
        val one = base.copy(mode = TriggerMode.SPECIFIC, times = listOf(LocalTime.NOON))
        fun days(r: Reminder, n: Long) = run(r, at(mon, 0), n).map { it.toLocalDate() }
        assertEquals(listOf(mon, mon.plusDays(3), mon.plusDays(6)), days(one.copy(repeatCount = 3), 7))
        assertEquals(listOf(mon, mon.plusDays(14)), days(one.copy(repeatCount = 2, repeatUnit = RepeatUnit.WEEK), 20))
        assertEquals(listOf(mon, mon.plusDays(4), mon.plusDays(14), mon.plusDays(18)), days(one.copy(repeatCount = 2, repeatUnit = RepeatUnit.WEEK, daysOfWeek = setOf(1, 5)), 20))
        val jan31 = one.copy(startDate = LocalDate.of(2027, 1, 31), repeatUnit = RepeatUnit.MONTH)
        assertEquals(listOf(LocalDate.of(2027, 1, 31), LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31)), days(jan31, 120))
        assertEquals(LocalDate.of(2026, 12, 29), days(one.copy(weeksOfMonth = setOf(5), daysOfWeek = setOf(2)), 20).single())
    }

    @Test fun datesAndEnd() {
        val one = base.copy(mode = TriggerMode.SPECIFIC, times = listOf(LocalTime.NOON))
        assertEquals(1, run(one.copy(filter = FilterType.DATES, dates = listOf(mon.plusDays(400))), at(mon, 0), 500).size)
        assertEquals(3, run(one.copy(endDate = mon.plusDays(2)), at(mon, 0), 50).size)
        assertNull(Planner.next(one.copy(endDate = mon.minusDays(1)), at(mon, 0), null, s))
        assertNull(Planner.next(one.copy(months = setOf(2), daysOfMonth = setOf(30)), at(mon, 0), null, s)) // never
    }

    @Test fun interval() {
        val p = Planner.next(base.copy(mode = TriggerMode.INTERVAL, intervalMinutes = 120), at(mon, 0), null, s)!!
        assertEquals(listOf(9, 11, 13, 15, 17, 19), p.times.map { it.hour })
    }

    @Test fun absurdCountsAreSafe() {
        assertTrue(Planner.next(base.copy(count = 200, endTime = LocalTime.of(9, 10)), at(mon, 0), null, s)!!.times.size <= 10)
        assertEquals(24, Planner.next(base.copy(mode = TriggerMode.INTERVAL, intervalMinutes = 60, endTime = LocalTime.of(9, 0)), at(mon, 0), null, s)!!.times.size)
    }

    @Test fun versions() {
        assertTrue(Updater.isNewer("3.0.10", "3.0.9")); assertTrue(Updater.isNewer("v3.1", "3.0.9"))
        assertFalse(Updater.isNewer("3.0.0", "3.0.0")); assertFalse(Updater.isNewer("2.9.9", "3.0.0"))
    }

    private val legacy = """{"defaultReminder":{"uniqueName":"DEFAULT_REMINDER","startTime":{"hour":9,"minute":0}},"data":[{"uniqueName":"abc-1","title":"Water","enabled":true,
        "autoSnooze":"MIN_5","snooze":"DISABLED","daysOfWeek":[false,true,true,true,true,true,false],"weeksOfMonth":[true,false,false,false,false,false,false],
        "startDate":{"year":2026,"month":11,"dayOfMonth":14},"endEnable":false,"endDate":{"year":2026,"month":11,"dayOfMonth":14},"startTime":{"hour":8,"minute":30},"endTime":{"hour":20,"minute":0},
        "intervalCount":2,"intervalPeriod":"HOUR","repeatType":"DAY","triggerMode":"LESS_RANDOM","triggerPeriod":"WEEK","triggerCount":7,"messageList":["a","b"],"notificationIconIndex":3,"notificationVibratePattern":"PATTERN_2"}]}"""

    @Test fun importsOriginalAppData() {
        val zipped = ByteArrayOutputStream().also { o -> DeflaterOutputStream(o).use { it.write(legacy.toByteArray()) } }.toByteArray()
        for (bytes in listOf(legacy.toByteArray(), zipped)) {
            val r = Backup.parse(bytes).reminders.single()
            assertEquals("Water", r.title); assertEquals((1..5).toSet(), r.daysOfWeek); assertEquals(5, r.autoSnooze); assertEquals(0, r.snooze)
            assertEquals(LocalDate.of(2026, 12, 14), r.startDate); assertEquals(LocalTime.of(8, 30), r.startTime); assertEquals(TriggerMode.LESS_RANDOM, r.mode)
            assertEquals(Period.WEEK, r.period); assertEquals(7, r.count); assertEquals(120, r.intervalMinutes); assertEquals(4, r.icon); assertEquals("Pattern 2", r.vibrate)
            assertEquals(emptySet<Int>(), r.weeksOfMonth); assertNull(r.endDate)
        }
    }

    @Test fun modelSurvivesJson() {
        val d = AppData(reminders = listOf(base.copy(times = listOf(LocalTime.NOON), dates = listOf(mon))), state = mapOf("x" to RunState(plan = listOf(at(mon, 9)))))
        assertEquals(d, AppJson.decodeFromString(AppData.serializer(), AppJson.encodeToString(AppData.serializer(), d)))
    }
}
