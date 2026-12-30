package com.shieldrj.schoolperiod

import com.shieldrj.schoolperiod.airquality.AirGradientParser
import com.shieldrj.schoolperiod.airquality.AirQualityLevel
import com.shieldrj.schoolperiod.airquality.AirQualityReading
import com.shieldrj.schoolperiod.airquality.AirQualitySchedule
import com.shieldrj.schoolperiod.airquality.Co2Level
import com.shieldrj.schoolperiod.engine.ScheduleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class AirQualityTest {

    @Test
    fun testAirQualityScheduleWeekdayBoundaries() {
        val tuesday = DayOfWeek.TUESDAY

        assertTrue(AirQualitySchedule.isAirQualityActive(tuesday, LocalTime.of(0, 0)))
        assertTrue(AirQualitySchedule.isAirQualityActive(tuesday, LocalTime.of(5, 59)))
        assertFalse(AirQualitySchedule.isAirQualityActive(tuesday, LocalTime.of(6, 0)))
        assertFalse(AirQualitySchedule.isAirQualityActive(tuesday, LocalTime.of(12, 0)))
        assertFalse(AirQualitySchedule.isAirQualityActive(tuesday, LocalTime.of(17, 29)))
        assertTrue(AirQualitySchedule.isAirQualityActive(tuesday, LocalTime.of(17, 30)))
        assertTrue(AirQualitySchedule.isAirQualityActive(tuesday, LocalTime.of(22, 30)))
    }

    @Test
    fun testAirQualityScheduleWeekendsAlwaysActive() {
        for (day in listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) {
            assertTrue(AirQualitySchedule.isAirQualityActive(day, LocalTime.of(0, 0)))
            assertTrue(AirQualitySchedule.isAirQualityActive(day, LocalTime.of(8, 0)))
            assertTrue(AirQualitySchedule.isAirQualityActive(day, LocalTime.of(12, 0)))
            assertTrue(AirQualitySchedule.isAirQualityActive(day, LocalTime.of(23, 59)))
        }
    }

    @Test
    fun testNextRefreshSwitchesRightAt530PmAnd6Am() {
        val monday = LocalDate.of(2026, 8, 31)
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)

        // Mid-period (9:00 AM): stays on the bell schedule (9:25 AM).
        val midPeriodSchool = ScheduleEngine.nextStatusChange(monday, LocalTime.of(9, 0))
        assertEquals(
            LocalDateTime.of(monday, LocalTime.of(9, 25)),
            AirQualitySchedule.nextComplicationRefresh(monday, LocalTime.of(9, 0), midPeriodSchool)
        )

        // After school (4:00 PM): the day ends at 4:30 PM.
        assertEquals(
            LocalDateTime.of(monday, LocalTime.of(16, 30)),
            AirQualitySchedule.nextComplicationRefresh(
                monday, LocalTime.of(16, 0), ScheduleEngine.nextStatusChange(monday, LocalTime.of(16, 0))
            )
        )

        // Day done (4:45 PM): wakes right at 5:30 PM to switch to PM2.5.
        val afterSchoolNext = ScheduleEngine.nextStatusChange(monday, LocalTime.of(16, 45))
        assertEquals(
            LocalDateTime.of(monday, LocalTime.of(17, 30)),
            AirQualitySchedule.nextComplicationRefresh(monday, LocalTime.of(16, 45), afterSchoolNext)
        )

        // Evening air quality mode (5:30 PM): polls every 15 minutes.
        assertEquals(
            LocalDateTime.of(monday, LocalTime.of(17, 45)),
            AirQualitySchedule.nextComplicationRefresh(monday, LocalTime.of(17, 30), afterSchoolNext)
        )

        // Early morning (5:50 AM Tuesday): clamps to 6:00 AM to return to school mode.
        val tuesday = monday.plusDays(1)
        val tuesdayMorningNext = ScheduleEngine.nextStatusChange(tuesday, LocalTime.of(5, 50))
        assertEquals(
            LocalDateTime.of(tuesday, LocalTime.of(6, 0)),
            AirQualitySchedule.nextComplicationRefresh(tuesday, LocalTime.of(5, 50), tuesdayMorningNext)
        )
    }

    @Test
    fun testNextRefreshSpansWeekendToMondayMorning() {
        val saturday = LocalDate.of(2026, 9, 5)
        assertEquals(DayOfWeek.SATURDAY, saturday.dayOfWeek)

        val mondayStart = AirQualitySchedule.nextSchoolModeStart(saturday, LocalTime.of(12, 0))
        assertEquals(LocalDateTime.of(saturday.plusDays(2), LocalTime.of(6, 0)), mondayStart)

        val schoolNext = ScheduleEngine.nextStatusChange(saturday, LocalTime.of(12, 0))
        assertEquals(
            LocalDateTime.of(saturday, LocalTime.of(12, 15)),
            AirQualitySchedule.nextComplicationRefresh(saturday, LocalTime.of(12, 0), schoolNext)
        )
    }

    @Test
    fun testParserPrefersIndoorCalibratedPm25() {
        val sampleJson = """
            [
              {
                "locationId": 1001,
                "locationName": "Porch",
                "locationType": "outdoor",
                "serialno": "aaaaaaaaaaaa",
                "pm02": 11.4,
                "pm02_corrected": 9.8,
                "rco2": 420
              },
              {
                "locationId": 1002,
                "locationName": "Living Room",
                "locationType": "indoor",
                "serialno": "0123456789ab",
                "pm02": 1.2,
                "pm02_corrected": 2.3,
                "rco2": 975,
                "atmp": 21.3,
                "rhum": 52,
                "tvocIndex": 84,
                "noxIndex": 1,
                "timestamp": "2026-12-05T20:25:00Z"
              }
            ]
        """.trimIndent()

        val fetchedAt = 1_796_502_400_000L
        val reading = AirGradientParser.parseCurrentMeasures(sampleJson, fetchedAtEpochMillis = fetchedAt)
        assertNotNull(reading)
        reading!!

        assertEquals("Living Room", reading.locationName)
        assertEquals("0123456789ab", reading.serialNo)
        assertEquals(2.3, reading.pm25Calibrated, 0.001)
        assertEquals(1.2, reading.pm25Raw!!, 0.001)
        assertEquals(975, reading.co2Ppm)
        assertEquals(21.3, reading.tempCelsius!!, 0.001)
        assertEquals(70.34, reading.tempFahrenheit!!, 0.01)
        assertEquals(52, reading.humidityPercent)
        assertEquals(84, reading.tvocIndex)
        assertEquals(1, reading.noxIndex)
        assertEquals(Instant.parse("2026-12-05T20:25:00Z").toEpochMilli(), reading.measuredAtEpochMillis)
    }

    @Test
    fun testParserMatchesPreferredSerialNo() {
        val sampleJson = """
            [
              {"locationName": "Indoor A", "locationType": "indoor", "serialno": "111111", "pm02_corrected": 3.0},
              {"locationName": "Indoor B", "locationType": "indoor", "serialno": "0123456789ab", "pm02_corrected": 6.4}
            ]
        """.trimIndent()

        val reading = AirGradientParser.parseCurrentMeasures(
            sampleJson,
            preferredSerialNo = "0123456789AB",
            fetchedAtEpochMillis = 1000L
        )
        assertNotNull(reading)
        assertEquals("Indoor B", reading!!.locationName)
        assertEquals(6.4, reading.pm25Calibrated, 0.001)
    }

    @Test
    fun testParserHandlesInvalidAndFallbackInputs() {
        assertNull(AirGradientParser.parseCurrentMeasures("not json", fetchedAtEpochMillis = 1000L))
        assertNull(AirGradientParser.parseCurrentMeasures("[]", fetchedAtEpochMillis = 1000L))

        val rawOnly = """[{"locationName": "Room", "pm02": 4.7, "pm02_corrected": null}]"""
        val reading = AirGradientParser.parseCurrentMeasures(rawOnly, fetchedAtEpochMillis = 1000L)
        assertNotNull(reading)
        assertEquals(4.7, reading!!.pm25Calibrated, 0.001)
    }

    @Test
    fun testFormattingLevelsAndFreshness() {
        val baseTime = 10_000_000L
        val clean = AirQualityReading(
            locationName = "Home",
            serialNo = "0123456789ab",
            pm25Calibrated = 2.16,
            pm25Raw = 1.2,
            co2Ppm = 720,
            tempCelsius = 21.0,
            humidityPercent = 50,
            tvocIndex = 80,
            noxIndex = 1,
            measuredAtEpochMillis = baseTime,
            fetchedAtEpochMillis = baseTime
        )
        assertEquals("2.2", clean.formattedPm25())
        assertEquals(AirQualityLevel.GOOD, clean.pm25Level())
        assertEquals(Co2Level.FRESH, clean.co2Level())
        assertEquals("Just now", clean.ageLabel(baseTime + 30_000L))
        assertEquals("12m ago", clean.ageLabel(baseTime + 12L * 60_000L))
        assertTrue(clean.isFreshEnoughForComplication(baseTime + 60L * 60_000L))
        assertFalse(clean.isFreshEnoughForComplication(baseTime + 4L * 60L * 60_000L))

        val smoky = clean.copy(pm25Calibrated = 14.6, co2Ppm = 1350)
        assertEquals("15", smoky.formattedPm25())
        assertEquals(AirQualityLevel.MODERATE, smoky.pm25Level())
        assertEquals(Co2Level.STUFFY, smoky.co2Level())
        assertEquals((14.6 / 35.0).toFloat(), smoky.pm25ProgressFraction, 0.001f)
    }
}
