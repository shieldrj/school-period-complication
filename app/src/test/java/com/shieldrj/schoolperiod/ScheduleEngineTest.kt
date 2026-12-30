package com.shieldrj.schoolperiod

import com.shieldrj.schoolperiod.engine.ScheduleEngine
import com.shieldrj.schoolperiod.model.PeriodStatus
import com.shieldrj.schoolperiod.model.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ScheduleEngineTest {

    @Test
    fun testScheduleTypeResolution() {
        assertEquals(ScheduleType.REGULAR, ScheduleEngine.getScheduleType(DayOfWeek.MONDAY))
        assertEquals(ScheduleType.REGULAR, ScheduleEngine.getScheduleType(DayOfWeek.TUESDAY))
        assertEquals(ScheduleType.REGULAR, ScheduleEngine.getScheduleType(DayOfWeek.WEDNESDAY))
        assertEquals(ScheduleType.REGULAR, ScheduleEngine.getScheduleType(DayOfWeek.THURSDAY))
        assertEquals(ScheduleType.FRIDAY, ScheduleEngine.getScheduleType(DayOfWeek.FRIDAY))
        assertEquals(ScheduleType.WEEKEND, ScheduleEngine.getScheduleType(DayOfWeek.SATURDAY))
        assertEquals(ScheduleType.WEEKEND, ScheduleEngine.getScheduleType(DayOfWeek.SUNDAY))
    }

    @Test
    fun testMondayRegularScheduleProgression() {
        val monday = DayOfWeek.MONDAY

        // 7:00 AM - Before School
        val before = ScheduleEngine.getStatus(monday, LocalTime.of(7, 0))
        assertTrue(before is PeriodStatus.BeforeSchool)
        assertEquals(LocalTime.of(8, 25), (before as PeriodStatus.BeforeSchool).firstBell)
        assertEquals(LocalTime.of(8, 25), before.countdownTo)

        // 8:10 AM - Before school, counting down to the first bell at 8:25
        val hangout = ScheduleEngine.getStatus(monday, LocalTime.of(8, 10))
        assertTrue(hangout is PeriodStatus.Active)
        assertEquals("Bell", (hangout as PeriodStatus.Active).period.shortName)
        assertEquals(15L, hangout.minutesRemaining)

        // 8:27 AM - Passing to Period 1
        val passToP1 = ScheduleEngine.getStatus(monday, LocalTime.of(8, 27))
        assertTrue(passToP1 is PeriodStatus.Passing)
        assertEquals("P1", (passToP1 as PeriodStatus.Passing).nextPeriod.shortName)
        assertEquals(3L, passToP1.minutesRemaining)

        // 8:30 AM - Period 1 start
        val p1 = ScheduleEngine.getStatus(monday, LocalTime.of(8, 30))
        assertTrue(p1 is PeriodStatus.Active)
        assertEquals("P1", (p1 as PeriodStatus.Active).period.shortName)
        assertEquals(55L, p1.minutesRemaining)

        // 9:35 AM - Period 2
        val p2 = ScheduleEngine.getStatus(monday, LocalTime.of(9, 35))
        assertTrue(p2 is PeriodStatus.Active)
        assertEquals("P2", (p2 as PeriodStatus.Active).period.shortName)

        // 10:28 AM - Nutrition Break
        val ntr = ScheduleEngine.getStatus(monday, LocalTime.of(10, 28))
        assertTrue(ntr is PeriodStatus.Active)
        assertEquals("Ntr", (ntr as PeriodStatus.Active).period.shortName)
        assertEquals(7L, ntr.minutesRemaining)

        // 10:38 AM - Passing to Period 3
        val passToP3 = ScheduleEngine.getStatus(monday, LocalTime.of(10, 38))
        assertTrue(passToP3 is PeriodStatus.Passing)
        assertEquals("P3", (passToP3 as PeriodStatus.Passing).nextPeriod.shortName)

        // 11:00 AM - Period 3
        val p3 = ScheduleEngine.getStatus(monday, LocalTime.of(11, 0))
        assertTrue(p3 is PeriodStatus.Active)
        assertEquals("P3", (p3 as PeriodStatus.Active).period.shortName)

        // 12:00 PM - Period 4
        val p4 = ScheduleEngine.getStatus(monday, LocalTime.of(12, 0))
        assertTrue(p4 is PeriodStatus.Active)
        assertEquals("P4", (p4 as PeriodStatus.Active).period.shortName)

        // 12:45 PM - Advisory
        val adv = ScheduleEngine.getStatus(monday, LocalTime.of(12, 45))
        assertTrue(adv is PeriodStatus.Active)
        assertEquals("Adv", (adv as PeriodStatus.Active).period.shortName)
        assertEquals(15L, adv.minutesRemaining)

        // 1:15 PM - Lunch
        val lunch = ScheduleEngine.getStatus(monday, LocalTime.of(13, 15))
        assertTrue(lunch is PeriodStatus.Active)
        assertEquals("Lunch", (lunch as PeriodStatus.Active).period.shortName)
        assertEquals(15L, lunch.minutesRemaining)

        // 1:32 PM - Passing to Period 5
        val passToP5 = ScheduleEngine.getStatus(monday, LocalTime.of(13, 32))
        assertTrue(passToP5 is PeriodStatus.Passing)
        assertEquals("P5", (passToP5 as PeriodStatus.Passing).nextPeriod.shortName)

        // 2:00 PM - Period 5
        val p5 = ScheduleEngine.getStatus(monday, LocalTime.of(14, 0))
        assertTrue(p5 is PeriodStatus.Active)
        assertEquals("P5", (p5 as PeriodStatus.Active).period.shortName)

        // 2:32 PM - Passing to Period 6
        val passToP6 = ScheduleEngine.getStatus(monday, LocalTime.of(14, 32))
        assertTrue(passToP6 is PeriodStatus.Passing)
        assertEquals("P6", (passToP6 as PeriodStatus.Passing).nextPeriod.shortName)

        // 3:00 PM - Period 6
        val p6 = ScheduleEngine.getStatus(monday, LocalTime.of(15, 0))
        assertTrue(p6 is PeriodStatus.Active)
        assertEquals("P6", (p6 as PeriodStatus.Active).period.shortName)
        assertEquals(30L, p6.minutesRemaining)

        // 3:30 PM - After school, until 4:30
        val afterSchool = ScheduleEngine.getStatus(monday, LocalTime.of(15, 30))
        assertTrue(afterSchool is PeriodStatus.Active)
        assertEquals("After", (afterSchool as PeriodStatus.Active).period.shortName)
        assertEquals(60L, afterSchool.minutesRemaining)

        // 4:30 PM - Day done
        val done = ScheduleEngine.getStatus(monday, LocalTime.of(16, 30))
        assertTrue(done is PeriodStatus.AfterSchool)
        assertEquals(LocalTime.of(16, 30), (done as PeriodStatus.AfterSchool).dismissalTime)
    }

    @Test
    fun testFridayScheduleProgression() {
        val friday = DayOfWeek.FRIDAY

        // 7:15 AM - Before school. The Friday first bell is 8:55.
        val before = ScheduleEngine.getStatus(friday, LocalTime.of(7, 15))
        assertEquals(LocalTime.of(8, 55), (before as PeriodStatus.BeforeSchool).firstBell)

        // 8:20 AM - Teacher Collaboration
        val collab = ScheduleEngine.getStatus(friday, LocalTime.of(8, 20))
        assertTrue(collab is PeriodStatus.Active)
        assertEquals("Collab", (collab as PeriodStatus.Active).period.shortName)

        // 8:57 AM - Passing to Period 1
        val passToP1 = ScheduleEngine.getStatus(friday, LocalTime.of(8, 57))
        assertTrue(passToP1 is PeriodStatus.Passing)
        assertEquals("P1", (passToP1 as PeriodStatus.Passing).nextPeriod.shortName)
        assertEquals(3L, passToP1.minutesRemaining)

        // 9:10 AM - Period 1 (48m class: 9:00 - 9:48)
        val p1 = ScheduleEngine.getStatus(friday, LocalTime.of(9, 10))
        assertTrue(p1 is PeriodStatus.Active)
        assertEquals("P1", (p1 as PeriodStatus.Active).period.shortName)
        assertEquals(38L, p1.minutesRemaining)

        // 9:50 AM - Passing to Period 2 (9:48 - 9:53)
        val passToP2 = ScheduleEngine.getStatus(friday, LocalTime.of(9, 50))
        assertTrue(passToP2 is PeriodStatus.Passing)
        assertEquals("P2", (passToP2 as PeriodStatus.Passing).nextPeriod.shortName)

        // 10:00 AM - Period 2 (9:53 - 10:41)
        val p2 = ScheduleEngine.getStatus(friday, LocalTime.of(10, 0))
        assertTrue(p2 is PeriodStatus.Active)
        assertEquals("P2", (p2 as PeriodStatus.Active).period.shortName)

        // 10:45 AM - Nutrition (10:41 - 10:51)
        val ntr = ScheduleEngine.getStatus(friday, LocalTime.of(10, 45))
        assertTrue(ntr is PeriodStatus.Active)
        assertEquals("Ntr", (ntr as PeriodStatus.Active).period.shortName)
        assertEquals(6L, ntr.minutesRemaining)

        // 11:00 AM - Period 3 (10:56 - 11:44)
        val p3 = ScheduleEngine.getStatus(friday, LocalTime.of(11, 0))
        assertTrue(p3 is PeriodStatus.Active)
        assertEquals("P3", (p3 as PeriodStatus.Active).period.shortName)

        // 12:00 PM - Period 4 (11:49 - 12:37)
        val p4 = ScheduleEngine.getStatus(friday, LocalTime.of(12, 0))
        assertTrue(p4 is PeriodStatus.Active)
        assertEquals("P4", (p4 as PeriodStatus.Active).period.shortName)

        // 12:50 PM - Lunch (12:37 - 1:07)
        val lunch = ScheduleEngine.getStatus(friday, LocalTime.of(12, 50))
        assertTrue(lunch is PeriodStatus.Active)
        assertEquals("Lunch", (lunch as PeriodStatus.Active).period.shortName)
        assertEquals(17L, lunch.minutesRemaining)

        // 1:30 PM - Period 5 (1:12 - 2:00)
        val p5 = ScheduleEngine.getStatus(friday, LocalTime.of(13, 30))
        assertTrue(p5 is PeriodStatus.Active)
        assertEquals("P5", (p5 as PeriodStatus.Active).period.shortName)

        // 2:02 PM - Passing to Period 6 (2:00 - 2:05)
        val passToP6 = ScheduleEngine.getStatus(friday, LocalTime.of(14, 2))
        assertTrue(passToP6 is PeriodStatus.Passing)
        assertEquals("P6", (passToP6 as PeriodStatus.Passing).nextPeriod.shortName)

        // 2:10 PM - Period 6 (2:05 - 2:53)
        val p6 = ScheduleEngine.getStatus(friday, LocalTime.of(14, 10))
        assertTrue(p6 is PeriodStatus.Active)
        assertEquals("P6", (p6 as PeriodStatus.Active).period.shortName)
        assertEquals(43L, p6.minutesRemaining)

        // 2:53 PM - Dismissal on Friday! After school runs until 4:30.
        val after = ScheduleEngine.getStatus(friday, LocalTime.of(14, 53))
        assertTrue(after is PeriodStatus.Active)
        assertEquals("After", (after as PeriodStatus.Active).period.shortName)
        assertEquals(97L, after.minutesRemaining)
    }

    @Test
    fun testCountdownRoundsUpWithinTheFinalMinute() {
        // 9:24:30 AM, thirty seconds before Period 1 ends: a countdown reads "1m", not "0m".
        val nearBell = ScheduleEngine.getStatus(DayOfWeek.MONDAY, LocalTime.of(9, 24, 30))
        assertTrue(nearBell is PeriodStatus.Active)
        assertEquals(30L, (nearBell as PeriodStatus.Active).secondsRemaining)
        assertEquals(1L, nearBell.minutesRemaining)

        // Mid-period seconds are kept, so a progress ring can advance smoothly.
        val midPeriod = ScheduleEngine.getStatus(DayOfWeek.MONDAY, LocalTime.of(9, 0, 10))
        assertTrue(midPeriod is PeriodStatus.Active)
        assertEquals(1490L, (midPeriod as PeriodStatus.Active).secondsRemaining)
        assertEquals(25L, midPeriod.minutesRemaining)
    }

    @Test
    fun testNextStatusChangeLandsOnTheBell() {
        val monday = LocalDate.of(2026, 8, 31)
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)

        // During Period 1 (8:30 - 9:25): the next change is the end of the period.
        assertEquals(
            LocalDateTime.of(monday, LocalTime.of(9, 25)),
            ScheduleEngine.nextStatusChange(monday, LocalTime.of(9, 0))
        )

        // Passing (9:25 - 9:30): the next change is when Period 2 starts.
        assertEquals(
            LocalDateTime.of(monday, LocalTime.of(9, 30)),
            ScheduleEngine.nextStatusChange(monday, LocalTime.of(9, 27))
        )

        // Before school: the start of the day.
        assertEquals(
            LocalDateTime.of(monday, LocalTime.of(8, 0)),
            ScheduleEngine.nextStatusChange(monday, LocalTime.of(6, 0))
        )

        // After school: 4:30, then the start of the next school day.
        assertEquals(
            LocalDateTime.of(monday, LocalTime.of(16, 30)),
            ScheduleEngine.nextStatusChange(monday, LocalTime.of(16, 0))
        )
        assertEquals(
            LocalDateTime.of(monday.plusDays(1), LocalTime.of(8, 0)),
            ScheduleEngine.nextStatusChange(monday, LocalTime.of(16, 45))
        )
    }

    @Test
    fun testNextStatusChangeSkipsTheWeekend() {
        val friday = LocalDate.of(2026, 9, 4)
        assertEquals(DayOfWeek.FRIDAY, friday.dayOfWeek)

        // The Friday ends at 4:30 PM; the next change is Monday at 8:00 AM.
        assertEquals(
            LocalDateTime.of(friday.plusDays(3), LocalTime.of(8, 0)),
            ScheduleEngine.nextStatusChange(friday, LocalTime.of(16, 30))
        )

        val saturday = friday.plusDays(1)
        assertEquals(
            LocalDateTime.of(friday.plusDays(3), LocalTime.of(8, 0)),
            ScheduleEngine.nextStatusChange(saturday, LocalTime.of(12, 0))
        )
    }

    @Test
    fun testStatusWindowsCoverTheCountdown() {
        // The complication builds its live countdown from these two times.
        val active = ScheduleEngine.getStatus(DayOfWeek.MONDAY, LocalTime.of(9, 0)) as PeriodStatus.Active
        assertEquals(LocalTime.of(8, 30), active.windowStart)
        assertEquals(LocalTime.of(9, 25), active.windowEnd)

        val passing = ScheduleEngine.getStatus(DayOfWeek.MONDAY, LocalTime.of(9, 27)) as PeriodStatus.Passing
        assertEquals(LocalTime.of(9, 25), passing.windowStart)
        assertEquals(LocalTime.of(9, 30), passing.windowEnd)

        val weekend = ScheduleEngine.getStatus(DayOfWeek.SATURDAY, LocalTime.of(12, 0))
        assertEquals(null, weekend.windowEnd)
    }

    /** Robert starts at 8:00 and leaves at 4:30, and has no Period 0 or Period 7. */
    @Test
    fun testTheDayIsRobertsWorkday() {
        for (day in listOf(ScheduleEngine.regularSchedule, ScheduleEngine.fridaySchedule)) {
            assertEquals(LocalTime.of(8, 0), day.first().startTime)
            assertEquals(LocalTime.of(16, 30), day.last().endTime)
            assertEquals((1..6).map { "P$it" }, day.filter { it.isInstructional }.map { it.shortName })
            // The first bell rings five minutes before Period 1.
            assertEquals(day[1].startTime.minusMinutes(5), day.first().endTime)
        }
    }

    @Test
    fun testWeekendStatus() {
        val sat = ScheduleEngine.getStatus(DayOfWeek.SATURDAY, LocalTime.of(12, 0))
        assertEquals(PeriodStatus.Weekend, sat)

        val sun = ScheduleEngine.getStatus(DayOfWeek.SUNDAY, LocalTime.of(8, 0))
        assertEquals(PeriodStatus.Weekend, sun)
    }
}

