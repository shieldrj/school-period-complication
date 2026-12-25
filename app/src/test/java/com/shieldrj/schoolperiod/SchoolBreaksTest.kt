package com.shieldrj.schoolperiod

import com.shieldrj.schoolperiod.airquality.AirQualitySchedule
import com.shieldrj.schoolperiod.engine.ScheduleEngine
import com.shieldrj.schoolperiod.model.PeriodStatus
import com.shieldrj.schoolperiod.model.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class SchoolBreaksTest {

    private val midMorning = LocalTime.of(10, 0)
    private val firstDayOff = LocalDate.of(2026, 12, 25)
    private val lastDayOff = LocalDate.of(2027, 1, 3)
    private val backToWork = LocalDate.of(2027, 1, 4)

    @Test
    fun everyDayOfWinterBreakIsADayOff() {
        var day = firstDayOff
        while (!day.isAfter(lastDayOff)) {
            assertTrue("$day", AirQualitySchedule.isAirQualityActive(day, midMorning))
            assertEquals("$day", PeriodStatus.Weekend, ScheduleEngine.getStatus(day, midMorning))
            assertEquals("$day", ScheduleType.WEEKEND, ScheduleEngine.getScheduleType(day))
            day = day.plusDays(1)
        }
    }

    @Test
    fun bellsReturnOnTheFirstDayBack() {
        assertTrue(AirQualitySchedule.isAirQualityActive(backToWork, LocalTime.of(5, 59)))
        assertFalse(AirQualitySchedule.isAirQualityActive(backToWork, LocalTime.of(6, 0)))
        val status = ScheduleEngine.getStatus(backToWork, midMorning) as PeriodStatus.Active
        assertEquals("P2", status.period.shortName)
    }

    @Test
    fun wakeUpsSkipTheWholeBreak() {
        assertEquals(
            LocalDateTime.of(backToWork, LocalTime.of(6, 0)),
            AirQualitySchedule.nextSchoolModeStart(firstDayOff, midMorning)
        )
        assertEquals(
            LocalDateTime.of(backToWork, LocalTime.of(7, 30)),
            ScheduleEngine.nextStatusChange(firstDayOff, midMorning)
        )
    }

    @Test
    fun airReadingKeepsRefreshingDuringTheBreak() {
        val wednesday = LocalDate.of(2026, 12, 30)
        val schoolNext = ScheduleEngine.nextStatusChange(wednesday, midMorning)
        assertEquals(
            LocalDateTime.of(wednesday, LocalTime.of(10, 15)),
            AirQualitySchedule.nextComplicationRefresh(wednesday, midMorning, schoolNext)
        )
    }

    /** The district counts the student days in each school month; the watch must agree. */
    @Test
    fun schoolDaysMatchTheDistrictCountForEachSchoolMonth() {
        val districtCounts = listOf(
            Triple(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 15), 10),
            Triple(LocalDate.of(2027, 1, 18), LocalDate.of(2027, 2, 12), 17),
            Triple(LocalDate.of(2027, 2, 15), LocalDate.of(2027, 3, 12), 19),
            Triple(LocalDate.of(2027, 3, 15), LocalDate.of(2027, 4, 9), 15),
            Triple(LocalDate.of(2027, 4, 12), LocalDate.of(2027, 5, 7), 20),
            Triple(LocalDate.of(2027, 5, 10), LocalDate.of(2027, 6, 1), 15)
        )
        for ((first, last, expected) in districtCounts) {
            val schoolDays = generateSequence(first) { it.plusDays(1) }
                .takeWhile { !it.isAfter(last) }
                .count { ScheduleEngine.getScheduleType(it) != ScheduleType.WEEKEND }
            assertEquals("$first to $last", expected, schoolDays)
        }
    }
}
