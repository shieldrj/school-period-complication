package com.shieldrj.myday

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// The list under the poster. No Android in this file.

/** One event as the phone's calendar stores it. All-day events run from midnight to midnight, UTC. */
data class Event(val id: Long, val title: String, val begin: Instant, val end: Instant, val allDay: Boolean) {
    fun firstDay(zone: ZoneId): LocalDate = begin.atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()

    /** The last day it touches. One that ends at midnight does not touch the next day. */
    fun lastDay(zone: ZoneId): LocalDate =
        maxOf(firstDay(zone), end.minusMillis(1).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate())
}

/** [day] is empty on every line but the first of a day. [event] is null on "Nothing planned". */
data class Line(val day: String, val title: String, val time: String, val event: Event?)

object Agenda {
    private val dayName = DateTimeFormatter.ofPattern("EEE d", Locale.US)
    private val clock = DateTimeFormatter.ofPattern("h:mm", Locale.US)
    private val amPm = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    fun lines(events: List<Event>, now: Instant, zone: ZoneId, days: Int = 14): List<Line> {
        val today = now.atZone(zone).toLocalDate()
        // The same event often sits on two of the family's calendars.
        val shown = events.filter { it.allDay || it.end > now }.distinctBy { listOf(it.title.trim().lowercase(), it.begin, it.end) }
        return (0 until days).flatMap { n ->
            val date = today.plusDays(n.toLong())
            val on = shown.filter { it.firstDay(zone) <= date && date <= it.lastDay(zone) }
                .sortedWith(compareBy({ !it.allDay }, { it.begin }, { it.title }))
            when {
                on.isNotEmpty() -> on.mapIndexed { i, e ->
                    Line(if (i == 0) date.format(dayName) else "", e.title.ifBlank { "(No title)" }, time(e, date, zone), e)
                }
                n == 0 -> listOf(Line(date.format(dayName), "Nothing else today", "", null))
                else -> emptyList()
            }
        }
    }

    private fun time(e: Event, date: LocalDate, zone: ZoneId): String {
        val first = e.firstDay(zone)
        val last = e.lastDay(zone)
        return when {
            e.allDay && first == last -> "all day"
            first != last && (e.allDay || date != first) ->
                "day ${ChronoUnit.DAYS.between(first, date) + 1} of ${ChronoUnit.DAYS.between(first, last) + 1}"
            else -> clock(e.begin, zone)
        }
    }

    /** "12:35" in school hours, where it cannot be misread, and "6:00 PM" outside them. */
    fun clock(at: Instant, zone: ZoneId): String = at.atZone(zone).let {
        it.format(if (it.hour in 8..16) clock else amPm)
    }

    /** The next event with a time that has not begun, if it is today. */
    fun nextToday(events: List<Event>, now: Instant, zone: ZoneId): Event? =
        events.filter { !it.allDay && it.begin > now && it.firstDay(zone) == now.atZone(zone).toLocalDate() }.minByOrNull { it.begin }
}
