package com.shieldrj.myday

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class MyDayTest {
    private val la = ZoneId.of("America/Los_Angeles")
    private fun at(s: String): Instant = LocalDateTime.parse(s).atZone(la).toInstant()
    private fun moment(s: String, events: List<Event> = emptyList(), game: Game? = null, hour: Hour? = null) =
        Moment.of(LocalDateTime.parse(s).atZone(la), events, game, hour)
    private fun event(title: String, from: String, to: String) = Event(1, title, at(from), at(to), false)
    private fun allDay(title: String, from: String, to: String) = Event(
        2, title, LocalDateTime.parse("${from}T00:00").toInstant(ZoneOffset.UTC), LocalDateTime.parse("${to}T00:00").toInstant(ZoneOffset.UTC), true
    )
    private fun hour(sky: Sky, day: Boolean) = Hour(Instant.EPOCH, 60, sky, "", day, 0)

    // --- The poster ---

    @Test fun `a period counts down and names the next one`() {
        val m = moment("2027-01-12T10:56")
        assertEquals("39 min", m.big)
        assertEquals("left in Period 3", m.first)
        assertEquals("Period 4 at 11:40", m.second)
        assertEquals(listOf("8", "1", "2", "N", "3", "4", "A", "L", "5", "6", "Out"), m.marks)
        assertTrue("on the stretch after Period 3: ${m.at}", m.at!! > 4f && m.at!! < 5f)
    }

    @Test fun `passing time and the first bell read as sentences`() {
        assertEquals("to Period 4", moment("2027-01-12T11:37").first)
        assertEquals("3 min", moment("2027-01-12T11:37").big)
        assertEquals("to first bell", moment("2027-01-12T07:00").first)
        assertEquals("1h 25m", moment("2027-01-12T07:00").big)
        assertEquals("at 11:40", moment("2027-01-12T11:37").second)
        assertEquals("at 8:25", moment("2027-01-12T08:10").second)
        assertEquals(listOf("30 min", "left today", "Day ends at 4:30"), moment("2027-01-12T16:00").let { listOf(it.big, it.first, it.second) })
    }

    @Test fun `after work it is done and says what is next`() {
        val tue = moment("2027-01-12T17:40")
        assertEquals("Done", tue.big)
        assertEquals("School tomorrow", tue.second)
        // January 18 and 19 are off, so after Friday the 15th comes Wednesday the 20th.
        assertEquals("School Wed, Jan 20", moment("2027-01-15T17:40").second)
    }

    @Test fun `winter break has no bells`() {
        val m = moment("2026-12-30T10:00")
        assertEquals("Day off", m.big)
        assertEquals("School Mon, Jan 4", m.second)
        assertEquals(Moment.WEEK, m.marks)
        assertEquals(2.42f, m.at!!, 0.01f)
    }

    @Test fun `on a day off the next event counts down`() {
        val m = moment("2026-12-30T10:00", listOf(event("Lunch", "2026-12-30T12:30", "2026-12-30T13:00")))
        assertEquals(listOf("2h 30m", "to Lunch", "at 12:30"), listOf(m.big, m.first, m.second))
    }

    @Test fun `the color follows the sky`() {
        assertEquals(Theme.RED, moment("2026-12-30T10:00", hour = hour(Sky.CLOUDY, true)).theme)
        assertEquals(Theme.NIGHT, moment("2026-12-30T19:00", hour = hour(Sky.CLEAR, false)).theme)
        assertEquals(Theme.RAIN, moment("2026-12-30T19:00", hour = hour(Sky.RAIN, false)).theme)
        assertEquals("no forecast yet", Theme.NIGHT, moment("2026-12-30T22:00").theme)
    }

    // --- The game ---

    private fun game(state: String, name: String = "", extra: String = "", us: Int = 17, them: Int = 14, home: Boolean = true) = Game.parse(JSONObject("""
        {"id":"9","date":"2027-01-01T01:15Z","competitions":[{"timeValid":true,
        "status":{"period":3,"displayClock":"8:03","type":{"state":"$state","name":"$name"}},
        "situation":{$extra},
        "competitors":[{"homeAway":"${if (home) "away" else "home"}","score":"$them","team":{"id":"33","name":"Ravens","abbreviation":"BAL"}},
        {"homeAway":"${if (home) "home" else "away"}","score":"$us","team":{"id":"4","name":"Bengals","abbreviation":"CIN"}}]}]}"""))
    private val ball = """"possession":"4","yardLine":66,"shortDownDistanceText":"2nd & 6","possessionText":"BAL 34""""

    @Test fun `game day counts down to kickoff`() {
        val m = moment("2026-12-31T09:20", game = game("pre"))
        assertEquals(listOf("7h 55m", "to kickoff", "Ravens, 5:15 PM"), listOf(m.big, m.first, m.second))
        assertEquals("not the day before", "Day off", moment("2026-12-30T09:20", game = game("pre")).big)
    }

    @Test fun `a live game takes over the card`() {
        val m = moment("2026-12-31T18:48", listOf(event("Dinner", "2026-12-31T19:00", "2026-12-31T20:00")), game("in", extra = ball))
        assertEquals(listOf("Bengals, 3rd 8:03", "17–14", "Bengals lead", "2nd & 6, BAL 34"), listOf(m.top, m.big, m.first, m.second))
        assertEquals(3.3f, m.at!!, 0.01f)
        assertTrue(m.football)
        assertEquals("Ravens lead", moment("2026-12-31T18:48", game = game("in", us = 3)).first)
    }

    @Test fun `on the road the field turns around`() = assertEquals(34, game("in", extra = ball, home = false).ball)

    @Test fun `halftime has no ball`() {
        val g = game("in", "STATUS_HALFTIME", ball)
        assertEquals("Halftime", g.clock)
        assertNull(g.ball)
        assertNull(moment("2026-12-31T18:48", game = g).at)
    }

    @Test fun `the final score stays for the rest of the day`() {
        assertEquals("Bengals win", moment("2026-12-31T21:00", game = game("post", "STATUS_FINAL")).first)
        assertEquals("Day off", moment("2027-01-01T09:00", game = game("post", "STATUS_FINAL")).big)
        assertEquals("a postponed game is not a result", "Day off", moment("2026-12-31T21:00", game = game("post", "STATUS_POSTPONED")).big)
    }

    // --- The list ---

    @Test fun `a week-long event says which day it is`() {
        val lines = Agenda.lines(listOf(allDay("Service", "2026-12-29", "2027-01-05")), at("2026-12-31T09:00"), la, 7)
        assertEquals(listOf("day 3 of 7", "day 4 of 7", "day 5 of 7", "day 6 of 7", "day 7 of 7"), lines.map { it.time })
        assertEquals("Thu 31", lines[0].day)
    }

    @Test fun `an all-day event is on its own day, evening included`() {
        val one = listOf(allDay("Holiday", "2026-12-31", "2027-01-01"))
        assertEquals(listOf("Holiday"), Agenda.lines(one, at("2026-12-31T20:00"), la, 1).map { it.title })
        assertEquals(listOf("Nothing else today"), Agenda.lines(one, at("2026-12-30T20:00"), la, 1).map { it.title })
    }

    @Test fun `past events go, repeats merge, days are named once`() {
        val events = listOf(
            event("Early", "2026-12-31T08:00", "2026-12-31T08:30"), event("Game", "2026-12-31T17:15", "2026-12-31T20:15"),
            event("game ", "2026-12-31T17:15", "2026-12-31T20:15"), allDay("Closed", "2026-12-31", "2027-01-01")
        )
        val lines = Agenda.lines(events, at("2026-12-31T09:00"), la, 1)
        assertEquals(listOf("Closed" to "all day", "Game" to "5:15 PM"), lines.map { it.title to it.time })
        assertEquals(listOf("Thu 31", ""), lines.map { it.day })
    }

    // --- The weather ---

    @Test fun `icons become skies`() {
        fun sky(code: String) = Weather.sky("https://api.weather.gov/icons/land/night/$code?size=small", "")
        assertEquals(Sky.RAIN, sky("rain,80"))
        assertEquals(Sky.STORM, sky("tsra,100"))
        assertEquals(Sky.RAIN, sky("rain_showers,30/tsra,40"))
        assertEquals(Sky.PARTLY, sky("bkn"))
        assertEquals(Sky.CLEAR, sky("few"))
        assertEquals(Sky.CLOUDY, sky("ovc"))
        assertEquals(Sky.WIND, sky("wind_few"))
        assertEquals(Sky.RAIN, sky("wind_rain"))
    }

    @Test fun `the forecast is read by the hour`() {
        val periods = listOf("20:00" to 60, "21:00" to 57, "22:00" to 54).joinToString(",") { (h, t) ->
            """{"startTime":"2026-12-30T$h:00-08:00","temperature":$t,"isDaytime":false,"icon":"x/land/night/rain,80","shortForecast":"Light Rain","probabilityOfPrecipitation":{"value":${t + 20}}}"""
        }
        val w = Weather.parse(JSONObject("""{"properties":{"periods":[$periods]}}"""), at("2026-12-30T20:05"))
        val now = at("2026-12-30T21:30")
        assertEquals(57, w.at(now)!!.temp)
        assertEquals("Light rain", w.at(now)!!.words)
        assertEquals("the day was warmer earlier", 68, w.high(now.atZone(la).toLocalDate(), la, 68))
        assertEquals(54, w.low(now, la))
        assertEquals(77, w.rain(now))
        assertNull("too old to trust", w.at(at("2026-12-31T09:00")))
    }

    @Test fun `the tank reads like the dashboard`() {
        assertEquals("54 mi", Data.tankWords(54, 130))
        assertEquals("on E", Data.tankWords(0, 70))
        assertEquals("130 mi", Data.tankWords(null, 130))
        assertNull(Data.tankWords(null, null))
    }
}
