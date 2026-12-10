package com.pulsefit.app.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Today's health data, from Health Connect or demo values. */
data class HealthSnapshot(
    val steps: Int,
    val heartRateBpm: Int?,
    val heartRateAt: Instant?,
    val hrMin: Int? = null,
    val hrMax: Int? = null,
    val hrAvg: Int? = null,
    val sleepMinutes: Long?,
    val spo2Percent: Double?,
    val activeKcal: Long,
    val distanceKm: Double,
    val activeMinutes: Long,
    val source: Source,
) {
    enum class Source { HEALTH_CONNECT, DEMO }
}

data class HrPoint(val hour: Float, val bpm: Int)

data class SleepNight(
    val start: java.time.LocalDateTime,
    val end: java.time.LocalDateTime,
    val stages: List<com.pulsefit.app.watch.SleepSegment>,
)

data class HealthDetails(
    val hrToday: List<HrPoint> = emptyList(),
    val weekRestingHr: List<DayValue> = emptyList(),
    val weekActiveMin: List<DayValue> = emptyList(),
    val weekSleepMin: List<DayValue> = emptyList(),
    val lastNight: SleepNight? = null,
)

data class DayValue(val label: String, val value: Long, val isToday: Boolean)

data class Workout(
    val title: String,
    val type: Int,
    val start: Instant,
    val duration: Duration,
)

object HealthConnectManager {

    private val stepsRead = HealthPermission.getReadPermission(StepsRecord::class)

    val readPermissions: Set<String> = setOf(
        stepsRead,
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(OxygenSaturationRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
    )

    val writePermissions: Set<String> = setOf(
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
    )

    val workoutWritePermissions: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
    )

    val allPermissions: Set<String> get() = readPermissions + writePermissions

    fun sdkStatus(context: Context): Int = HealthConnectClient.getSdkStatus(context)

    fun isAvailable(context: Context): Boolean = sdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    fun needsUpdate(context: Context): Boolean =
        sdkStatus(context) == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED

    /** Intent that opens Health Connect settings, or its Play Store page if it must be installed/updated. */
    fun settingsIntent(context: Context): Intent =
        if (isAvailable(context)) {
            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
        } else {
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"),
            )
        }

    private fun client(context: Context) = HealthConnectClient.getOrCreate(context)

    suspend fun grantedPermissions(context: Context): Set<String> = withContext(Dispatchers.IO) {
        if (!isAvailable(context)) return@withContext emptySet()
        runCatching { client(context).permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
    }

    /** Connected = at least step reading is allowed; other data types are shown when also allowed. */
    fun isConnected(granted: Set<String>) = stepsRead in granted

    suspend fun readToday(context: Context): HealthSnapshot? = withContext(Dispatchers.IO) {
        if (!isAvailable(context)) return@withContext null
        val hc = client(context)
        val zone = ZoneId.systemDefault()
        val startOfDay = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val now = Instant.now()
        val today = TimeRangeFilter.between(startOfDay, now)

        // Aggregates de-duplicate data written by several apps (phone + watch app), unlike summing raw records.
        val steps = runCatching {
            hc.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), today))[StepsRecord.COUNT_TOTAL]
        }.getOrNull()
        val kcal = runCatching {
            hc.aggregate(AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), today))[
                ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
        }.getOrNull()
        val distanceKm = runCatching {
            hc.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL), today))[DistanceRecord.DISTANCE_TOTAL]?.inKilometers
        }.getOrNull()
        val activeMinutes = runCatching {
            hc.aggregate(AggregateRequest(setOf(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL), today))[
                ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes()
        }.getOrNull()

        val latestHr = runCatching {
            hc.readRecords(
                ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(now.minus(Duration.ofHours(24)), now))
            ).records.flatMap { it.samples }.maxByOrNull { it.time }
        }.getOrNull()

        val hrRange = runCatching {
            hc.aggregate(
                AggregateRequest(setOf(HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX, HeartRateRecord.BPM_AVG), today)
            )
        }.getOrNull()

        val sleepMinutes = runCatching {
            hc.readRecords(
                ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(now.minus(Duration.ofHours(30)), now))
            ).records.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }.takeIf { it > 0 }
        }.getOrNull()

        val spo2 = runCatching {
            hc.readRecords(
                ReadRecordsRequest(OxygenSaturationRecord::class, TimeRangeFilter.between(now.minus(Duration.ofHours(24)), now))
            ).records.maxByOrNull { it.time }?.percentage?.value
        }.getOrNull()

        if (steps == null && latestHr == null && sleepMinutes == null && spo2 == null) return@withContext null

        val stepCount = (steps ?: 0L).toInt()
        HealthSnapshot(
            steps = stepCount,
            heartRateBpm = latestHr?.beatsPerMinute?.toInt(),
            heartRateAt = latestHr?.time,
            hrMin = hrRange?.get(HeartRateRecord.BPM_MIN)?.toInt(),
            hrMax = hrRange?.get(HeartRateRecord.BPM_MAX)?.toInt(),
            hrAvg = hrRange?.get(HeartRateRecord.BPM_AVG)?.toInt(),
            sleepMinutes = sleepMinutes,
            spo2Percent = spo2,
            activeKcal = kcal?.toLong() ?: 0L,
            // Fall back to a stride estimate only when no app recorded distance.
            distanceKm = distanceKm?.takeIf { it > 0 } ?: (stepCount * 0.00075),
            activeMinutes = activeMinutes ?: 0L,
            source = HealthSnapshot.Source.HEALTH_CONNECT,
        )
    }

    /** Steps per day for the last 7 days (oldest first). */
    suspend fun readWeekSteps(context: Context): List<DayValue>? = withContext(Dispatchers.IO) {
        if (!isAvailable(context)) return@withContext null
        val today = LocalDate.now()
        val start = today.minusDays(6)
        runCatching {
            val groups = client(context).aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(start.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                    timeRangeSlicer = Period.ofDays(1),
                )
            )
            val byDay = groups.associate { it.startTime.toLocalDate() to (it.result[StepsRecord.COUNT_TOTAL] ?: 0L) }
            (0L..6L).map { offset ->
                val day = start.plusDays(offset)
                DayValue(dayLabel(day), byDay[day] ?: 0L, day == today)
            }
        }.getOrNull()
    }

    suspend fun readRecentWorkouts(context: Context): List<Workout>? = withContext(Dispatchers.IO) {
        if (!isAvailable(context)) return@withContext null
        val now = Instant.now()
        runCatching {
            client(context).readRecords(
                ReadRecordsRequest(
                    ExerciseSessionRecord::class,
                    TimeRangeFilter.between(now.minus(Duration.ofDays(30)), now),
                    ascendingOrder = false,
                    pageSize = 20,
                )
            ).records.map {
                Workout(
                    title = it.title?.takeIf { t -> t.isNotBlank() } ?: exerciseName(it.exerciseType),
                    type = it.exerciseType,
                    start = it.startTime,
                    duration = Duration.between(it.startTime, it.endTime),
                )
            }
        }.getOrNull()
    }

    /** Saves a heart-rate reading taken from the watch over Bluetooth. */
    suspend fun writeHeartRate(context: Context, bpm: Int): Boolean = withContext(Dispatchers.IO) {
        if (!isAvailable(context)) return@withContext false
        val now = Instant.now()
        val record = HeartRateRecord(
            startTime = now.minusSeconds(1),
            startZoneOffset = null,
            endTime = now,
            endZoneOffset = null,
            samples = listOf(HeartRateRecord.Sample(now, bpm.toLong())),
            metadata = Metadata.manualEntry(),
        )
        runCatching { client(context).insertRecords(listOf(record)) }.isSuccess
    }

    /** Saves a finished PulseFit workout (session + distance + calories + steps). */
    suspend fun writeWorkout(
        context: Context,
        exerciseType: Int,
        title: String,
        start: Instant,
        end: Instant,
        distanceM: Double,
        kcal: Int,
        steps: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isAvailable(context) || !end.isAfter(start)) return@withContext false
        val records = buildList<androidx.health.connect.client.records.Record> {
            add(ExerciseSessionRecord(startTime = start, startZoneOffset = null, endTime = end, endZoneOffset = null, metadata = Metadata.manualEntry(), exerciseType = exerciseType, title = title))
            if (distanceM > 1) add(
                DistanceRecord(startTime = start, startZoneOffset = null, endTime = end, endZoneOffset = null, distance = androidx.health.connect.client.units.Length.meters(distanceM), metadata = Metadata.manualEntry())
            )
            if (kcal > 0) add(
                ActiveCaloriesBurnedRecord(startTime = start, startZoneOffset = null, endTime = end, endZoneOffset = null, energy = androidx.health.connect.client.units.Energy.kilocalories(kcal.toDouble()), metadata = Metadata.manualEntry())
            )
            if (steps > 0) add(StepsRecord(startTime = start, startZoneOffset = null, endTime = end, endZoneOffset = null, count = steps.toLong(), metadata = Metadata.manualEntry()))
        }
        runCatching { client(context).insertRecords(records) }.isSuccess
    }

    fun exerciseName(type: Int): String = when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Run"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Cycling"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hike"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Swim"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Strength"
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
        ExerciseSessionRecord.EXERCISE_TYPE_SOCCER -> "Football"
        ExerciseSessionRecord.EXERCISE_TYPE_BASKETBALL -> "Basketball"
        ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "Elliptical"
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "Rowing"
        else -> "Workout"
    }

    /** Richer history for the Today / Sleep / Health screens. Every list is empty when nothing is recorded. */
    suspend fun readDetails(context: Context): HealthDetails = withContext(Dispatchers.IO) {
        if (!isAvailable(context)) return@withContext HealthDetails()
        val hc = client(context)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val now = Instant.now()
        val startOfDay = today.atStartOfDay(zone).toInstant()

        val hrToday = runCatching {
            hc.readRecords(ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(startOfDay, now), pageSize = 1000))
                .records.flatMap { it.samples }
                .sortedBy { it.time }
                .map { s ->
                    val t = s.time.atZone(zone).toLocalTime()
                    HrPoint(t.hour + t.minute / 60f, s.beatsPerMinute.toInt())
                }
        }.getOrDefault(emptyList())

        val weekStart = today.minusDays(6)
        val dailyMinHr = runCatching {
            val groups = hc.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_AVG),
                    timeRangeFilter = TimeRangeFilter.between(weekStart.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                    timeRangeSlicer = Period.ofDays(1),
                )
            )
            val byDay = groups.associate { it.startTime.toLocalDate() to (it.result[HeartRateRecord.BPM_MIN] ?: 0L) }
            (0L..6L).map { o -> val d = weekStart.plusDays(o); DayValue(dayLabel(d), byDay[d] ?: 0L, d == today) }
        }.getOrDefault(emptyList())

        val weekActive = runCatching {
            val groups = hc.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(weekStart.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                    timeRangeSlicer = Period.ofDays(1),
                )
            )
            val byDay = groups.associate { it.startTime.toLocalDate() to (it.result[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes() ?: 0L) }
            (0L..6L).map { o -> val d = weekStart.plusDays(o); DayValue(dayLabel(d), byDay[d] ?: 0L, d == today) }
        }.getOrDefault(emptyList())

        val sessions = runCatching {
            hc.readRecords(
                ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(now.minus(Duration.ofDays(8)), now), pageSize = 100)
            ).records
        }.getOrDefault(emptyList())
        // A night belongs to the day it ends on.
        val sleepByDay = sessions.groupBy { it.endTime.atZone(zone).toLocalDate() }
            .mapValues { (_, list) -> list.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() } }
        val weekSleep = (0L..6L).map { o -> val d = weekStart.plusDays(o); DayValue(dayLabel(d), sleepByDay[d] ?: 0L, d == today) }
        val lastNight = sessions.filter { Duration.between(it.endTime, now) < Duration.ofHours(20) }.maxByOrNull { it.endTime }
        val night = lastNight?.let { s ->
            SleepNight(
                start = s.startTime.atZone(zone).toLocalDateTime(),
                end = s.endTime.atZone(zone).toLocalDateTime(),
                stages = s.stages.map { st ->
                    val stage = when (st.stage) {
                        SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> 0
                        SleepSessionRecord.STAGE_TYPE_DEEP -> 2
                        SleepSessionRecord.STAGE_TYPE_REM -> 3
                        else -> 1
                    }
                    com.pulsefit.app.watch.SleepSegment(stage, st.startTime.atZone(zone).toLocalDateTime(), st.endTime.atZone(zone).toLocalDateTime())
                },
            )
        }
        HealthDetails(hrToday = hrToday, weekRestingHr = dailyMinHr, weekActiveMin = weekActive, weekSleepMin = weekSleep, lastNight = night)
    }

    private fun dayLabel(day: LocalDate) = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

    // ---------- demo data (shown, clearly labelled, until Health Connect is connected) ----------

    fun demoSnapshot() = HealthSnapshot(
        steps = 7842,
        heartRateBpm = 72,
        heartRateAt = null,
        sleepMinutes = 7 * 60 + 24,
        spo2Percent = 98.0,
        activeKcal = 342,
        distanceKm = 5.9,
        activeMinutes = 28,
        source = HealthSnapshot.Source.DEMO,
    )

    fun demoWeek(): List<DayValue> {
        val today = LocalDate.now()
        val values = listOf(6210L, 9034, 5120, 11240, 8355, 10210, 7842)
        return values.mapIndexed { i, v ->
            val day = today.minusDays((6 - i).toLong())
            DayValue(dayLabel(day), v, i == 6)
        }
    }
}
