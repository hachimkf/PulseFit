package com.pulsefit.app.ui

import com.pulsefit.app.health.DayValue
import com.pulsefit.app.health.HealthConnectManager
import com.pulsefit.app.health.HealthSnapshot
import com.pulsefit.app.health.Workout

/** Everything the screens need from Health Connect. Empty until Health Connect or the watch provide real data. */
data class HealthUiState(
    val loading: Boolean = true,
    val firstLoad: Boolean = true,
    val available: Boolean = false,
    val needsUpdate: Boolean = false,
    val connected: Boolean = false,
    val snapshot: HealthSnapshot = emptySnapshot(),
    val week: List<DayValue> = emptyWeek(),
    val workouts: List<Workout>? = null,
    val details: com.pulsefit.app.health.HealthDetails = com.pulsefit.app.health.HealthDetails(),
    val message: String? = null,
) {
    companion object {
        fun emptySnapshot() = HealthSnapshot(
            steps = 0, heartRateBpm = null, heartRateAt = null, sleepMinutes = null, spo2Percent = null,
            activeKcal = 0, distanceKm = 0.0, activeMinutes = 0, source = HealthSnapshot.Source.HEALTH_CONNECT,
        )
        fun emptyWeek() = HealthConnectManager.demoWeek().map { it.copy(value = 0) }
    }
}
