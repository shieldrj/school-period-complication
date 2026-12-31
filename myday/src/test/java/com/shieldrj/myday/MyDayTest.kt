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

    @Test fun `the wallpaper changes with the color and never over his own choice`() {
        fun plan(on: Boolean, set: Int?, now: Int, had: String?, want: String) = Mountains.plan(on, set, now, had, want).name
        assertEquals("BOX", plan(on = false, set = null, now = 8, had = null, want = "1 RED"))
        assertEquals("SET", plan(on = true, set = null, now = 8, had = null, want = "1 RED"))
        assertEquals("KEEP", plan(on = true, set = 9, now = 9, had = "1 RED", want = "1 RED"))
        assertEquals("SET", plan(on = true, set = 9, now = 9, had = "1 RED", want = "1 RAIN"))
        // He picked another wallpaper: leave it alone, even when the weather turns.
        assertEquals("BOX", plan(on = true, set = 9, now = 10, had = "1 RED", want = "1 RAIN"))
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
        assertEquals("Rain 77% now", w.rain(now, la))
        assertNull("too old to trust", w.at(at("2026-12-31T09:00")))
    }

    @Test fun `the rain on the card is this hour, or says when`() {
        val start = at("2026-12-31T12:00")
        fun rain(vararg chance: Int) = Weather(chance.mapIndexed { i, c -> Hour(start.plusSeconds(i * 3600L), 60, Sky.CLOUDY, "", true, c) }, start).rain(start.plusSeconds(600), la)
        // The weather screen says 93% this hour, so the card must not say 100%.
        assertEquals("Rain 93% now", rain(93, 96, 100, 100))
        assertEquals("Rain 60% 2 PM", rain(0, 20, 60, 60))
        assertEquals("Rain 80% 3 PM", rain(30, 40, 50, 80))
        assertEquals("Rain 20% now", rain(20, 20, 10))
        assertEquals("Rain 3%", rain(0, 3, 0))
        assertEquals("Rain 0%", rain(0, 0))
        assertEquals(null, rain())
    }

    @Test fun `the week skips today and the day that is cut off`() {
        // From 9 PM Wednesday to noon Saturday: only Thursday and Friday are whole.
        val hours = (0 until 64).map { i ->
            val t = LocalDateTime.parse("2026-12-30T21:00").plusHours(i.toLong())
            val wet = t.dayOfMonth == 31 && t.hour == 15
            Hour(t.atZone(la).toInstant(), 50 + t.hour, if (wet) Sky.RAIN else Sky.CLOUDY, if (wet) "Rain" else "Cloudy", t.hour in 6..17, if (wet) 80 else 5)
        }
        val w = Weather(hours, at("2026-12-30T21:05"))
        val week = w.week(LocalDateTime.parse("2026-12-30T21:05").toLocalDate(), la)
        assertEquals(listOf("2026-12-31", "2027-01-01"), week.map { "${it.date}" })
        assertEquals(listOf(Sky.RAIN, Sky.CLOUDY), week.map { it.sky })
        assertEquals(listOf(73, 50, 80), week[0].let { listOf(it.high, it.low, it.rain) })
        val dawn = Weather(hours.map { if (it.start == at("2027-01-01T03:00")) it.copy(rain = 90) else it }, w.fetched)
        assertEquals("rain before dawn is not the day's", 5, dawn.week(LocalDateTime.parse("2026-12-30T21:05").toLocalDate(), la)[1].rain)
        assertEquals("this hour comes first", 71, w.next(at("2026-12-30T21:30"), 24).first().temp)
    }

    @Test fun `a trip counts as a move and a wandering fix does not`() {
        assertTrue(Place.moved(null, "34.05,-117.75"))
        assertTrue("a kilometer or two", !Place.moved("34.05,-117.75", "34.06,-117.77"))
        assertTrue("the next town", Place.moved("34.05,-117.75", "34.10,-117.72"))
        assertEquals("Los Angeles to Cincinnati", 3050.0, Place.km("34.05,-118.24", "39.10,-84.51"), 30.0)
        assertTrue(Place.near("34.05,-117.75", "34.10,-117.72"))
        assertTrue(!Place.near("34.05,-117.75", "39.10,-84.51") && !Place.near(null, "34.05,-117.75"))
    }

    @Test fun `the rest of the world is read too`() {
        val w = Weather.parse(JSONObject("""{"timezone":"Europe/London","hourly":{"time":[1798704000,1798707600,1798711200],"temperature_2m":[53.5,51.4,null],
            "precipitation_probability":[null,80,10],"weather_code":[0,63,3],"is_day":[0,1,1],"wind_speed_10m":[4.6,12.2,3],"wind_direction_10m":[350,181,90]}}"""), Instant.EPOCH)
        assertEquals("Open-Meteo", w.source)
        assertEquals(listOf(Hour(Instant.ofEpochSecond(1798704000), 54, Sky.CLEAR, "Clear", false, 0, "5 mph N"),
            Hour(Instant.ofEpochSecond(1798707600), 51, Sky.RAIN, "Rain", true, 80, "12 mph S")), w.hours)
        assertEquals(Sky.STORM, Weather.code(96, true).first)
        assertEquals(Sky.SNOW, Weather.code(66, true).first)
    }

    private fun reading(vararg obs: String) = Reading.parse(JSONObject("""{"features":[${obs.joinToString(",") { """{"properties":$it}""" }}]}"""), "Airport")
    private fun obs(time: String, c: String, words: String = "Light Rain and Fog/Mist", icon: String = "\"x/land/night/rain?size=medium\"", qc: String = "V") =
        """{"timestamp":"${time}:00-08:00","temperature":{"value":$c,"qualityControl":"$qc"},"textDescription":"$words","icon":$icon}"""

    @Test fun `a station's reading beats the forecast for now`() {
        val hour = Hour(at("2026-12-30T21:00"), 60, Sky.CLOUDY, "Cloudy", false, 89, "15 mph S")
        val w = Weather(listOf(hour), hour.start)
        val now = at("2026-12-30T21:40")
        assertEquals(hour.copy(temp = 57, sky = Sky.RAIN, words = "Light rain"), w.now(now, reading(obs("2026-12-30T21:35", "14"))))
        assertEquals("a bare temperature keeps the forecast's sky", hour.copy(temp = 57), w.now(now, reading(obs("2026-12-30T21:35", "14", "", "null"))))
        assertEquals("too old", hour, w.now(now, reading(obs("2026-12-30T20:20", "14"))))
        assertEquals("no station", hour, w.now(now, null))
    }

    @Test fun `blank and rejected readings are skipped`() {
        val r = reading(obs("2026-12-30T21:35", "null"), obs("2026-12-30T21:30", "40", qc = "X"), obs("2026-12-30T20:55", "13.9"))
        assertEquals(57, r!!.temp)
        assertEquals(at("2026-12-30T20:55"), r.at)
        assertNull(reading(obs("2026-12-30T21:35", "null")))
    }

    @Test fun `thunder in the icon is in the words too`() {
        fun words(icon: String, said: String) = Weather.parse(JSONObject("""{"properties":{"periods":[
            {"startTime":"2026-12-30T22:00:00-08:00","temperature":58,"icon":"x/land/night/$icon,100","shortForecast":"$said","windSpeed":"15 mph","windDirection":"S"}]}}"""), Instant.EPOCH).hours.single()
        assertEquals("Rain and thunder", words("tsra", "Light Rain").words)
        assertEquals("Thunderstorms", words("tsra", "Showers And Thunderstorms").words)
        assertEquals("Light rain", words("rain", "Light Rain").words)
        assertEquals("15 mph S", words("rain", "Light Rain").wind)
    }

    private fun alert(event: String, severity: String, onset: String, ends: String?, urgency: String = "Expected", type: String = "Alert") =
        """{"properties":{"event":"$event","severity":"$severity","urgency":"$urgency","status":"Actual","messageType":"$type",
        "onset":"$onset:00-08:00","ends":${ends?.let { "\"$it:00-08:00\"" }},"expires":"2026-12-30T22:00:00-08:00","description":"Text.","instruction":null}}"""

    @Test fun `warnings are the ones still in force, the worst first`() {
        val now = at("2026-12-30T21:40")
        fun parse(vararg a: String) = Alert.parse(JSONObject("""{"features":[${a.joinToString(",")}]}"""), now)
        val found = parse(
            alert("Wind Advisory", "Moderate", "2026-12-31T14:00", "2027-01-02T03:30"),
            alert("Flood Watch", "Severe", "2026-12-30T14:00", "2027-01-02T04:00"),
            alert("Flash Flood Warning", "Severe", "2026-12-30T21:00", "2026-12-31T01:00"),
            alert("Winter Storm Watch", "Severe", "2026-12-31T16:00", "2027-01-02T10:00", urgency = "Past"),
            alert("High Surf Advisory", "Minor", "2026-12-30T01:00", "2026-12-30T20:00"),
            alert("Frost Advisory", "Minor", "2026-12-30T01:00", "2026-12-31T20:00", type = "Cancel"),
            alert("Special Weather Statement", "Moderate", "2026-12-30T21:34", null)
        )
        assertEquals(listOf("Flash Flood Warning", "Flood Watch", "Special Weather Statement", "Wind Advisory"), found.map { it.event })
        assertEquals(listOf("Until Thu 1 AM", "Until Sat 4 AM", "Until 10 PM", "Starts Thu 2 PM, ends Sat 3:30 AM"), found.map { it.time(now, la) })
        assertEquals("nothing out is an empty list", 0, parse().size)
    }

    @Test fun `a warning's text reads as paragraphs`() = assertEquals(
        "What: South winds 15 to 30 mph expected.\n\nAdditional details:\n- Limbs may fall.\n- Expect outages.\n\nUse extra caution. Stay in.",
        Alert.readable("* WHAT...South winds 15 to 30 mph\nexpected.\n\n* ADDITIONAL DETAILS...\n- Limbs may\nfall.\n- Expect outages.\n\nUse extra caution.\nStay in.")
    )

    @Test fun `the tank reads like the dashboard`() {
        assertEquals("54 mi", Data.tankWords(54, 130))
        assertEquals("on E", Data.tankWords(0, 70))
        assertEquals("130 mi", Data.tankWords(null, 130))
        assertNull(Data.tankWords(null, null))
    }
}
