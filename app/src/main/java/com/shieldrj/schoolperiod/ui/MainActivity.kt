package com.shieldrj.schoolperiod.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.shieldrj.schoolperiod.BuildConfig
import com.shieldrj.schoolperiod.airquality.AirQualityLevel
import com.shieldrj.schoolperiod.airquality.AirQualityReading
import com.shieldrj.schoolperiod.airquality.AirQualityRepository
import com.shieldrj.schoolperiod.airquality.AirQualitySchedule
import com.shieldrj.schoolperiod.airquality.Co2Level
import com.shieldrj.schoolperiod.complication.ComplicationRefreshScheduler
import com.shieldrj.schoolperiod.engine.ScheduleEngine
import com.shieldrj.schoolperiod.model.BellPeriod
import com.shieldrj.schoolperiod.model.PeriodStatus
import com.shieldrj.schoolperiod.model.ScheduleType
import com.shieldrj.schoolperiod.ui.theme.SchoolPeriodTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SchoolPeriodTheme {
                SchoolPeriodApp()
            }
        }
    }
}

private enum class AppScreenMode {
    SCHOOL,
    AIR_QUALITY
}

@Composable
fun SchoolPeriodApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentTime by remember { mutableStateOf(LocalTime.now()) }
    var currentDate by remember { mutableStateOf(LocalDate.now()) }
    var selectedScheduleType by remember { mutableStateOf<ScheduleType?>(null) }
    var manualScreenOverride by remember { mutableStateOf<AppScreenMode?>(null) }

    var airReading by remember { mutableStateOf(AirQualityRepository.getCached(context)) }
    var isRefreshingAir by remember { mutableStateOf(false) }
    var airLoadFailed by remember { mutableStateOf(false) }

    val defaultMode = if (AirQualitySchedule.isAirQualityActive(currentDate, currentTime)) {
        AppScreenMode.AIR_QUALITY
    } else {
        AppScreenMode.SCHOOL
    }
    val activeMode = manualScreenOverride ?: defaultMode

    fun triggerAirRefresh(force: Boolean) {
        if (!AirQualityRepository.isConfigured()) return
        scope.launch {
            isRefreshingAir = true
            airLoadFailed = false
            val fetched = AirQualityRepository.getLatest(context, forceRefresh = force)
            if (fetched != null) {
                airReading = fetched
                ComplicationRefreshScheduler.requestUpdateNow(context)
            } else {
                airLoadFailed = true
            }
            isRefreshingAir = false
        }
    }

    // Live clock ticker, re-aligned to the top of each second so it cannot drift behind
    // the countdown the watch face is drawing.
    //
    // It ticks only while this screen is actually on screen. A LaunchedEffect is tied to the
    // composition rather than to the lifecycle, so on its own the loop kept running once a
    // second after the wrist was lowered, updating state nobody could see. Restarting on
    // STARTED re-reads the clock immediately, so the first frame after a wrist raise is
    // never stale.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = LocalTime.now()
                currentTime = now
                currentDate = LocalDate.now()
                delay(1000L - (now.nano / 1_000_000L))
            }
        }
    }

    // Pull fresh AirGradient data whenever the Home Air view is shown or the wrist raises onto it.
    LaunchedEffect(lifecycleOwner, activeMode) {
        if (activeMode == AppScreenMode.AIR_QUALITY) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                if (AirQualityRepository.isConfigured()) {
                    isRefreshingAir = true
                    airLoadFailed = false
                    val fetched = AirQualityRepository.getLatest(context, forceRefresh = true)
                    if (fetched != null) {
                        airReading = fetched
                        ComplicationRefreshScheduler.requestUpdateNow(context)
                    } else if (airReading == null) {
                        airLoadFailed = true
                    }
                    isRefreshingAir = false
                }
            }
        }
    }

    val currentStatus = remember(currentDate, currentTime) {
        ScheduleEngine.getStatus(currentDate, currentTime)
    }

    val effectiveScheduleType = selectedScheduleType ?: ScheduleEngine.getScheduleType(currentDate)
    val displayPeriods = remember(effectiveScheduleType) {
        ScheduleEngine.getSchedule(
            if (effectiveScheduleType == ScheduleType.WEEKEND) ScheduleType.REGULAR else effectiveScheduleType
        )
    }

    val listState = rememberScalingLazyListState()

    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
        ) {
            if (activeMode == AppScreenMode.AIR_QUALITY) {
                item {
                    AirQualityHeroCard(
                        reading = airReading,
                        isConfigured = AirQualityRepository.isConfigured(),
                        isRefreshing = isRefreshingAir,
                        loadFailed = airLoadFailed,
                        onRefresh = { triggerAirRefresh(force = true) }
                    )
                }

                if (airReading != null) {
                    val reading = airReading!!

                    reading.co2Ppm?.let { co2 ->
                        item {
                            Co2MetricCard(co2Ppm = co2, level = reading.co2Level())
                        }
                    }

                    if (reading.tempFahrenheit != null || reading.humidityPercent != null) {
                        item {
                            TempHumidityCard(
                                tempFahrenheit = reading.tempFahrenheit,
                                humidityPercent = reading.humidityPercent
                            )
                        }
                    }

                    if (reading.tvocIndex != null || reading.noxIndex != null) {
                        item {
                            VocNoxCard(
                                tvocIndex = reading.tvocIndex,
                                noxIndex = reading.noxIndex
                            )
                        }
                    }
                }

                if (AirQualityRepository.isConfigured()) {
                    item {
                        Button(
                            onClick = { triggerAirRefresh(force = true) },
                            enabled = !isRefreshingAir,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            colors = ButtonDefaults.filledTonalButtonColors()
                        ) {
                            Text(
                                text = if (isRefreshingAir) "Refreshing..." else "Refresh Now",
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                item {
                    Button(
                        onClick = { manualScreenOverride = AppScreenMode.SCHOOL },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        colors = ButtonDefaults.filledTonalButtonColors()
                    ) {
                        Text(
                            text = "View Bell Schedule",
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                // Header & Live Status Card
                item {
                    StatusHeroCard(status = currentStatus)
                }

                // Schedule Mode Selector Button
                item {
                    ScheduleModeButton(
                        currentType = effectiveScheduleType,
                        onToggle = {
                            selectedScheduleType = when (effectiveScheduleType) {
                                ScheduleType.REGULAR -> ScheduleType.FRIDAY
                                ScheduleType.FRIDAY -> ScheduleType.REGULAR
                                ScheduleType.WEEKEND -> ScheduleType.REGULAR
                            }
                        }
                    )
                }

                // Schedule Section Header
                item {
                    ListHeader(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (effectiveScheduleType == ScheduleType.FRIDAY) "Friday Schedule" else "Mon-Thu Schedule",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Full Bell Schedule Timeline
                items(displayPeriods) { period ->
                    val isCurrent = period.contains(currentTime) &&
                            (selectedScheduleType == null || selectedScheduleType == ScheduleEngine.getScheduleType(currentDate))

                    PeriodRowCard(
                        period = period,
                        isCurrentPeriod = isCurrent
                    )
                }

                item {
                    Button(
                        onClick = { manualScreenOverride = AppScreenMode.AIR_QUALITY },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        colors = ButtonDefaults.filledTonalButtonColors()
                    ) {
                        Text(
                            text = "Check Home Air",
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Which build is on the watch, readable without a computer.
            item {
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 24.dp)
                )
            }
        }
    }
}

@Composable
private fun AirQualityHeroCard(
    reading: AirQualityReading?,
    isConfigured: Boolean,
    isRefreshing: Boolean,
    loadFailed: Boolean,
    onRefresh: () -> Unit
) {
    val level = reading?.pm25Level()
    val accent = when (level) {
        AirQualityLevel.GOOD -> Color(0xFF34D399)
        AirQualityLevel.MODERATE -> Color(0xFFFBBF24)
        AirQualityLevel.SENSITIVE -> Color(0xFFFB923C)
        AirQualityLevel.UNHEALTHY -> Color(0xFFF87171)
        null -> MaterialTheme.colorScheme.primary
    }

    Card(
        onClick = onRefresh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = reading?.locationName ?: "Home Air",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (reading != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = reading.formattedPm25(),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Black,
                        color = accent
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "µg/m³",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                Text(
                    text = "PM2.5 · ${level?.label ?: ""}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )

                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { reading.pm25ProgressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                )

                Spacer(modifier = Modifier.height(4.dp))
                val rawNote = reading.pm25Raw
                    ?.takeIf { abs(it - reading.pm25Calibrated) >= 0.1 }
                    ?.let { "Calibrated (raw ${String.format(Locale.US, "%.1f", it)})" }
                if (rawNote != null) {
                    Text(
                        text = rawNote,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                val statusText = when {
                    isRefreshing -> "Refreshing..."
                    loadFailed -> "Offline · ${reading.ageLabel(System.currentTimeMillis())}"
                    else -> "Updated ${reading.ageLabel(System.currentTimeMillis())}"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        !isConfigured -> "No API Token"
                        isRefreshing -> "Loading..."
                        loadFailed -> "Unavailable"
                        else -> "PM2.5 --"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when {
                        !isConfigured -> "Add airgradient.token to local.properties"
                        isRefreshing -> "Fetching AirGradient..."
                        else -> "Tap to retry"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun Co2MetricCard(co2Ppm: Int, level: Co2Level?) {
    val badgeColor = when (level) {
        Co2Level.FRESH -> Color(0xFF34D399)
        Co2Level.FAIR -> Color(0xFFFBBF24)
        Co2Level.STUFFY -> Color(0xFFF87171)
        null -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "CO₂",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "$co2Ppm ppm",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (level != null) {
                Box(
                    modifier = Modifier
                        .background(badgeColor.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = level.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor
                    )
                }
            }
        }
    }
}

@Composable
private fun TempHumidityCard(tempFahrenheit: Double?, humidityPercent: Int?) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (tempFahrenheit != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Temp",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${String.format(Locale.US, "%.1f", tempFahrenheit)}°F",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (humidityPercent != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Humidity",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$humidityPercent%",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun VocNoxCard(tvocIndex: Int?, noxIndex: Int?) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (tvocIndex != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "TVOC",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$tvocIndex",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (noxIndex != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "NOx",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$noxIndex",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun StatusHeroCard(status: PeriodStatus) {
    Card(
        onClick = { },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = when (status) {
                is PeriodStatus.Active -> MaterialTheme.colorScheme.surfaceContainer
                is PeriodStatus.Passing -> Color(0xFF332A15) // Warm amber container
                else -> MaterialTheme.colorScheme.surfaceContainer
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (status) {
                is PeriodStatus.Active -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = status.period.shortName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${status.minutesRemaining}m left",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = status.period.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { status.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                }

                is PeriodStatus.Passing -> {
                    Text(
                        text = "Passing Period",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFBBF24)
                    )
                    Text(
                        text = "${status.minutesRemaining}m until ${status.nextPeriod.shortName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { status.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                }

                is PeriodStatus.BeforeSchool -> {
                    Text(
                        text = "Before School",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Starts ${status.firstPeriod.startTime} (${status.firstPeriod.shortName})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                is PeriodStatus.AfterSchool -> {
                    Text(
                        text = "School Dismissed",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Ended at ${status.dismissalTime}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                is PeriodStatus.Weekend -> {
                    Text(
                        text = "Weekend",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Enjoy your days off!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun ScheduleModeButton(
    currentType: ScheduleType,
    onToggle: () -> Unit
) {
    Button(
        onClick = onToggle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        colors = ButtonDefaults.filledTonalButtonColors()
    ) {
        Text(
            text = when (currentType) {
                ScheduleType.FRIDAY -> "Switch: Mon-Thu"
                else -> "Switch: Friday"
            },
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private val timeFormatter = DateTimeFormatter.ofPattern("h:mm")

@Composable
fun PeriodRowCard(
    period: BellPeriod,
    isCurrentPeriod: Boolean
) {
    val startStr = period.startTime.format(timeFormatter)
    val endStr = period.endTime.format(timeFormatter)

    val background = if (isCurrentPeriod) {
        Color(0xFF0C4A6E) // Deep Sky Highlight
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .background(background, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = period.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isCurrentPeriod) FontWeight.Bold else FontWeight.Medium,
                        color = if (isCurrentPeriod) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    if (isCurrentPeriod) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "NOW",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                fontWeight = FontWeight.Black,
                                color = Color.Black
                            )
                        }
                    }
                }
                Text(
                    text = "$startStr – $endStr (${period.durationMinutes}m)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

