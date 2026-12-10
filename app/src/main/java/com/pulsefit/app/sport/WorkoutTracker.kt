package com.pulsefit.app.sport

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.health.connect.client.records.ExerciseSessionRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class SportType(val label: String, val exerciseType: Int, val met: Double, val usesGps: Boolean) {
    Run("Run", ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, 9.8, true),
    Walk("Walk", ExerciseSessionRecord.EXERCISE_TYPE_WALKING, 3.8, true),
    Cycle("Cycle", ExerciseSessionRecord.EXERCISE_TYPE_BIKING, 7.5, true),
    Hike("Hike", ExerciseSessionRecord.EXERCISE_TYPE_HIKING, 6.0, true),
    Strength("Strength", ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, 5.0, false),
    Yoga("Yoga", ExerciseSessionRecord.EXERCISE_TYPE_YOGA, 2.8, false),
}

enum class WorkoutStatus { Idle, Active, Paused, Finished }

data class GeoPoint(val lat: Double, val lon: Double)

data class WorkoutState(
    val status: WorkoutStatus = WorkoutStatus.Idle,
    val type: SportType = SportType.Run,
    val startedAt: Long = 0L,
    val endedAt: Long = 0L,
    val activeMs: Long = 0L,
    val distanceM: Double = 0.0,
    val steps: Int = 0,
    val route: List<GeoPoint> = emptyList(),
    val currentPaceSecPerKm: Int? = null,
    val gpsAccuracyM: Float? = null,
    val gpsLocked: Boolean = false,
    val saved: Boolean? = null,
) {
    val kcal: Int get() = (type.met * 70.0 * (activeMs / 3_600_000.0)).toInt()
    val avgPaceSecPerKm: Int? get() = if (distanceM > 50) ((activeMs / 1000.0) / (distanceM / 1000.0)).toInt() else null
    val speedKmh: Double get() = if (activeMs > 0) (distanceM / 1000.0) / (activeMs / 3_600_000.0) else 0.0
}

/** Single source of truth for the running workout; [WorkoutService] feeds it sensor data. */
object WorkoutTracker {
    private val _state = MutableStateFlow(WorkoutState())
    val state: StateFlow<WorkoutState> = _state.asStateFlow()

    private var resumedAt = 0L

    fun start(context: Context, type: SportType) {
        val now = System.currentTimeMillis()
        resumedAt = now
        _state.value = WorkoutState(status = WorkoutStatus.Active, type = type, startedAt = now)
        val intent = Intent(context, WorkoutService::class.java)
        ContextCompat.startForegroundService(context, intent)
    }

    fun pause() {
        val s = _state.value
        if (s.status != WorkoutStatus.Active) return
        _state.value = s.copy(status = WorkoutStatus.Paused, activeMs = currentActiveMs(), currentPaceSecPerKm = null)
    }

    fun resume() {
        val s = _state.value
        if (s.status != WorkoutStatus.Paused) return
        resumedAt = System.currentTimeMillis()
        _state.value = s.copy(status = WorkoutStatus.Active)
    }

    fun finish(context: Context) {
        val s = _state.value
        if (s.status != WorkoutStatus.Active && s.status != WorkoutStatus.Paused) return
        _state.value = s.copy(status = WorkoutStatus.Finished, activeMs = currentActiveMs(), endedAt = System.currentTimeMillis())
        context.stopService(Intent(context, WorkoutService::class.java))
    }

    fun markSaved(ok: Boolean) = _state.update { it.copy(saved = ok) }

    fun reset() { _state.value = WorkoutState(type = _state.value.type) }

    fun selectType(type: SportType) = _state.update { if (it.status == WorkoutStatus.Idle) it.copy(type = type) else it }

    /** Elapsed active time including the current running segment. */
    fun currentActiveMs(): Long {
        val s = _state.value
        return if (s.status == WorkoutStatus.Active) s.activeMs + (System.currentTimeMillis() - resumedAt) else s.activeMs
    }

    // ---- fed by WorkoutService ----

    internal fun tick() {
        val s = _state.value
        if (s.status != WorkoutStatus.Active) return
        val now = System.currentTimeMillis()
        _state.value = s.copy(activeMs = s.activeMs + (now - resumedAt))
        resumedAt = now
    }

    internal fun addSegment(meters: Double, point: GeoPoint, paceSecPerKm: Int?, accuracy: Float) {
        _state.update {
            if (it.status != WorkoutStatus.Active) it.copy(gpsAccuracyM = accuracy, gpsLocked = true)
            else it.copy(
                distanceM = it.distanceM + meters,
                route = it.route + point,
                currentPaceSecPerKm = paceSecPerKm,
                gpsAccuracyM = accuracy,
                gpsLocked = true,
            )
        }
    }

    internal fun gpsFix(point: GeoPoint, accuracy: Float, firstFix: Boolean) {
        _state.update {
            it.copy(
                gpsAccuracyM = accuracy,
                gpsLocked = true,
                route = if (firstFix && it.status == WorkoutStatus.Active) it.route + point else it.route,
            )
        }
    }

    internal fun addSteps(delta: Int) {
        if (delta <= 0) return
        _state.update { if (it.status == WorkoutStatus.Active) it.copy(steps = it.steps + delta) else it }
    }

    fun requiredPermissions(type: SportType): Array<String> = buildList {
        if (type.usesGps) {
            add(android.Manifest.permission.ACCESS_FINE_LOCATION)
            add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(android.Manifest.permission.ACTIVITY_RECOGNITION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(android.Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()
}

fun formatDuration(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

fun formatPace(secPerKm: Int?): String =
    if (secPerKm == null || secPerKm <= 0 || secPerKm > 60 * 30) "--'--\"" else "%d'%02d\"".format(secPerKm / 60, secPerKm % 60)
