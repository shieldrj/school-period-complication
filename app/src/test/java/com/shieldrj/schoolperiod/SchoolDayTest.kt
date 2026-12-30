package com.shieldrj.schoolperiod

import com.shieldrj.schoolperiod.engine.SchoolDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** What the Foothills and Next Stop faces are told at each point of the day. */
class SchoolDayTest {

    private val tuesday = LocalDate.of(2027, 1, 12)
    private val friday = LocalDate.of(2027, 1, 15)

    private fun check(date: LocalDate, h: Int, m: Int, label: String, next: String, until: LocalTime?) {
        val day = SchoolDay.at(date, LocalTime.of(h, m))
        assertEquals("$h:$m", label, day.label)
        assertEquals("$h:$m", next, day.next)
        assertEquals("$h:$m", until, day.countdownTo)
    }

    @Test
    fun wordsThroughARegularDay() {
        check(tuesday, 7, 0, "to first bell", "First bell, 8:25", LocalTime.of(8, 25))
        check(tuesday, 8, 10, "to first bell", "First bell, 8:25", LocalTime.of(8, 25))
        check(tuesday, 8, 27, "to Period 1", "Period 1, 8:30", LocalTime.of(8, 30))
        check(tuesday, 10, 0, "Period 2", "Nutrition, 10:25", LocalTime.of(10, 25))
        check(tuesday, 10, 30, "Nutrition", "Period 3, 10:40", LocalTime.of(10, 35))
        check(tuesday, 10, 56, "Period 3", "Period 4, 11:40", LocalTime.of(11, 35))
        check(tuesday, 12, 0, "Period 4", "Advisory, 12:35", LocalTime.of(12, 35))
        check(tuesday, 15, 0, "Period 6", "School out, 3:30", LocalTime.of(15, 30))
        check(tuesday, 15, 50, "to 4:30", "Day ends, 4:30", LocalTime.of(16, 30))
        check(tuesday, 16, 45, "Day done", "First bell, 8:25", null)
    }

    @Test
    fun fridayHasItsOwnBells() {
        check(friday, 8, 10, "to first bell", "First bell, 8:55", LocalTime.of(8, 55))
        check(friday, 14, 30, "Period 6", "School out, 2:53", LocalTime.of(14, 53))
        check(friday, 15, 30, "to 4:30", "Day ends, 4:30", LocalTime.of(16, 30))
        // Thursday evening looks ahead to Friday's later bell.
        check(friday.minusDays(1), 17, 0, "Day done", "First bell, 8:55", null)
    }

    @Test
    fun stopsAreNamedInOrder() {
        fun stops(date: LocalDate) = SchoolDay.at(date, LocalTime.NOON).periods
            .mapIndexed { i, p -> SchoolDay.stopLabel(p, i == 0) }
        assertEquals(listOf("8:00", "1", "2", "N", "3", "4", "A", "L", "5", "6", "Out"), stops(tuesday))
        assertEquals(listOf("8:00", "1", "2", "N", "3", "4", "L", "5", "6", "Out"), stops(friday))
    }

    /** The train must never go backward, jump past a stop, or leave the line. */
    @Test
    fun trainOnlyMovesForward() {
        for (date in listOf(tuesday, friday)) {
            var place = 0f
            var time = LocalTime.of(6, 0)
            while (time.isBefore(LocalTime.of(16, 30))) {
                val day = SchoolDay.at(date, time)
                val from = day.trainFrom!!
                val to = day.trainTo!!
                assertTrue("$date $time", from >= place - 0.0001f && to >= from && to <= 1f)
                assertTrue("$date $time", from * day.periods.lastIndex >= day.reached)
                place = from
                time = time.plusMinutes(1)
            }
            assertEquals(1f, place, 0.0001f)
        }
    }

    @Test
    fun noTrainOutsideTheDay() {
        assertNull(SchoolDay.at(tuesday, LocalTime.of(16, 30)).trainFrom)
        val breakDay = SchoolDay.at(LocalDate.of(2026, 12, 30), LocalTime.NOON)
        assertTrue(breakDay.periods.isEmpty())
        assertNull(breakDay.trainFrom)
    }
}
