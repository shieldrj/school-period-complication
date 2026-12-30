package com.shieldrj.schoolperiod.complication

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicFloat
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.PhotoImageComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.shieldrj.schoolperiod.airquality.AirQualityRepository
import com.shieldrj.schoolperiod.airquality.AirQualitySchedule
import com.shieldrj.schoolperiod.engine.SchoolDay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Everything the Next Stop and Foothills faces need to know about the day:
 *  - RANGED_VALUE: the minutes left, what they count to, and where the train is on the line;
 *  - LONG_TEXT: the next stop and its time;
 *  - PHOTO_IMAGE: the line itself.
 */
class SchoolDayService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        // A Tuesday in the middle of Period 3. Still text, because a preview does not tick.
        val day = SchoolDay.at(LocalDate.of(2027, 1, 12), LocalTime.of(10, 56))
        return build(type, day, plainText("39 mins"), day.label, day.next, day.trainFrom ?: NO_TRAIN)
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val now = ZonedDateTime.now()
        val date = now.toLocalDate()
        val time = now.toLocalTime()
        ComplicationRefreshScheduler.scheduleNextRefresh(this, now)

        val day = SchoolDay.at(date, time)
        val type = request.complicationType
        if (AirQualitySchedule.isAirQualityActive(date, time)) {
            val reading = if (type == ComplicationType.RANGED_VALUE) {
                val millis = now.toInstant().toEpochMilli()
                AirQualityRepository.getLatest(this, nowEpochMillis = millis)
                    ?.takeIf { it.isFreshEnoughForComplication(millis) }?.formattedPm25()
            } else {
                null
            }
            // Before 6:00 on a school morning the day has not begun, so nothing is reached yet.
            val line = if (time.isBefore(AirQualitySchedule.MORNING_END)) day.copy(reached = -1) else day
            return build(type, line, plainText("Home air ${reading ?: "--"}"), "PM2.5", "PM2.5", NO_TRAIN)
        }

        val target = day.countdownTo?.let { instantOf(date, it, now.zone) }
            ?: return build(type, day, plainText(day.label), "", day.next, NO_TRAIN)
        // "39 mins" reads best, but an hour or more needs both units: "1h 37m".
        val style = if (Duration.between(now.toInstant(), target).toMinutes() < 60) {
            TimeDifferenceStyle.SHORT_WORDS_SINGLE_UNIT
        } else {
            TimeDifferenceStyle.SHORT_DUAL_UNIT
        }
        val minutes = countdownText(target, style = style)
        val start = day.windowStart?.let { instantOf(date, it, now.zone) }
        val end = day.windowEnd?.let { instantOf(date, it, now.zone) }
        val from = day.trainFrom ?: NO_TRAIN
        val to = day.trainTo ?: from
        if (type == ComplicationType.RANGED_VALUE && start != null && end != null && to > from &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            val elapsed = Duration.between(start, now.toInstant()).seconds.toFloat() /
                Duration.between(start, end).seconds
            return RangedValueComplicationData.Builder(
                dynamicValue = ride(start, end, from, to),
                fallbackValue = from + (to - from) * elapsed,
                min = NO_TRAIN,
                max = 1f,
                contentDescription = minutes
            )
                .setText(minutes)
                .setTitle(plainText(day.label))
                .setTapAction(openAppIntent(this))
                .build()
        }
        return build(type, day, minutes, day.label, day.next, from)
    }

    private fun build(
        type: ComplicationType,
        day: SchoolDay,
        minutes: ComplicationText,
        label: String,
        next: String,
        train: Float
    ): ComplicationData? = when (type) {
        ComplicationType.RANGED_VALUE ->
            RangedValueComplicationData.Builder(train, NO_TRAIN, 1f, minutes)
                .setText(minutes)
                .setTitle(plainText(label))
                .setTapAction(openAppIntent(this))
                .build()

        ComplicationType.LONG_TEXT ->
            LongTextComplicationData.Builder(plainText(next), plainText(next))
                .setTapAction(openAppIntent(this))
                .build()

        ComplicationType.PHOTO_IMAGE ->
            PhotoImageComplicationData.Builder(SchoolDayArt.map(this, day), plainText("School day map"))
                .setTapAction(openAppIntent(this))
                .build()

        else -> null
    }

    /**
     * The train's place as an expression of the watch's clock, so it moves without waking this
     * app. Whole minutes on purpose: a minute is about half a pixel, so seconds would only cost battery.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun ride(start: Instant, end: Instant, from: Float, to: Float): DynamicFloat {
        val minutes = Duration.between(start, end).toMinutes().coerceAtLeast(1)
        return DynamicInstant.withSecondsPrecision(start)
            .durationUntil(DynamicInstant.platformTimeWithSecondsPrecision())
            .toIntMinutes()
            .asFloat()
            .times((to - from) / minutes)
            .plus(from)
    }

    private companion object {
        /** Left of the line, which the face reads as "do not draw a train". */
        const val NO_TRAIN = -1f
    }
}

/** The class periods as arcs in the sky, for the Foothills face. */
class SchoolSkyService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        build(type, SchoolDay.at(LocalDate.of(2027, 1, 12), LocalTime.of(10, 56)))

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val now = ZonedDateTime.now()
        ComplicationRefreshScheduler.scheduleNextRefresh(this, now)
        return build(request.complicationType, SchoolDay.at(now.toLocalDate(), now.toLocalTime()))
    }

    private fun build(type: ComplicationType, day: SchoolDay): ComplicationData? =
        if (type == ComplicationType.PHOTO_IMAGE) {
            PhotoImageComplicationData.Builder(SchoolDayArt.sky(day), plainText("School periods"))
                .setTapAction(openAppIntent(this))
                .build()
        } else {
            null
        }
}
