package com.shieldrj.schoolperiod.complication

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import com.shieldrj.schoolperiod.ui.MainActivity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

// The small pieces every data source in this app is built from.

/**
 * A countdown the watch face renders and refreshes itself.
 *
 * [pattern] may embed the countdown with `^1`; without it the text is just the remaining time.
 */
internal fun countdownText(
    target: Instant,
    pattern: String? = null,
    style: TimeDifferenceStyle = TimeDifferenceStyle.SHORT_SINGLE_UNIT
): ComplicationText =
    TimeDifferenceComplicationText.Builder(style, CountDownTimeReference(target))
        .setMinimumTimeUnit(TimeUnit.MINUTES)
        .apply { pattern?.let { setText(it) } }
        .build()

internal fun plainText(text: String): ComplicationText =
    PlainComplicationText.Builder(text).build()

internal fun instantOf(date: LocalDate, time: LocalTime, zone: ZoneId): Instant =
    time.atDate(date).atZone(zone).toInstant()

internal fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    },
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
)
