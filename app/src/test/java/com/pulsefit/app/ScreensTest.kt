package com.pulsefit.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.pulsefit.app.health.DayValue
import com.pulsefit.app.health.HrPoint
import com.pulsefit.app.health.Workout
import com.pulsefit.app.ui.*
import com.pulsefit.app.watch.SleepSegment
import org.junit.Rule
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

/**
 * Renders every screen on the computer (no emulator, no phone) with sample data.
 * Run: ./gradlew :app:testDebugUnitTest — images land in app/build/outputs/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {

    private fun week(vararg v: Long) = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        .mapIndexed { i, l -> DayValue(l, v[i], i == 6) }

    private val night = LocalDateTime.of(2026, 12, 8, 23, 10)
    private val sleep = listOf(1 to 40, 2 to 55, 3 to 25, 1 to 50, 0 to 6, 2 to 40, 3 to 35, 1 to 60, 3 to 30, 0 to 4, 1 to 45)
        .let { segs -> var t = night; segs.map { (s, m) -> SleepSegment(s, t, t.plusMinutes(m.toLong())).also { t = t.plusMinutes(m.toLong()) } } }

    val data = BrightData(
        connectedHealth = true, watchConnected = true, watchName = "TECNO Watch Neo", battery = 82,
        steps = 6420, stepGoal = 8000, stepsLive = true, distanceKm = 4.7, kcal = 312, kcalGoal = 500,
        activeMin = 41, activeGoal = 60, heartRate = 72, heartRateAgo = "Just now", heartLive = true,
        measuringHr = false, hrFailed = false,
        hrToday = (0..60).map { HrPoint(7f + it * 0.2f, 62 + ((it * 37) % 29)) },
        hrMin = 58, hrMax = 121, spo2 = 97.0,
        weekSteps = week(7200, 9100, 5400, 8300, 10200, 4300, 6420),
        weekActive = week(35, 50, 22, 44, 61, 18, 41),
        weekRestingHr = week(60, 59, 61, 58, 60, 62, 59),
        weekSleep = week(420, 455, 390, 470, 400, 510, 434),
        sleep = sleep, sleepMinutes = sleep.sumOf { it.minutes }, sleepFromWatch = true,
        workouts = listOf(
            Workout("Running", 56, Instant.parse("2026-12-08T07:10:00Z"), Duration.ofMinutes(32)),
            Workout("Walking", 79, Instant.parse("2026-12-07T17:40:00Z"), Duration.ofMinutes(48)),
        ),
        lastSync = "09:41:12", initials = "SL",
    )
    val actions = BrightActions({}, {}, {}, {}, {}, {})
    private val face = FaceData(6420, 8000, 72, 82, 312, 500, 41, 60)

    @get:Rule val testName = org.junit.rules.TestName()

    @org.junit.Before fun setUp() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        runCatching { com.pulsefit.app.ble.WatchManager.init(app) }
        runCatching { com.pulsefit.app.watch.FaceStore.init(app) }
        runCatching { com.pulsefit.app.data.UserPrefs.init(app) }
        runCatching { com.pulsefit.app.notify.NotificationHub.init(app) }
        runCatching { com.pulsefit.app.watch.MoYoungFeatures.init(app) }
    }

    private fun shot(dark: Boolean = false, content: @Composable () -> Unit) = captureRoboImage("build/outputs/roborazzi/${testName.methodName}.png") {
        PulseFitTheme(dark = dark) { Box(Modifier.fillMaxSize().background(Bright.CanvasBottom)) { content() } }
    }

    @Test fun today() = shot { TodayScreen(data, actions) }
    @Test fun fitness() = shot { FitnessScreen(data, actions) }
    @Test fun sleep() = shot { SleepScreen(data, actions) }
    @Test fun health() = shot { HealthScreen(data, actions) }
    @Test fun watch() = shot { WatchScreen(face, onOpenNotifications = {}, onBack = {}) }
    @Test fun profile() = shot { ProfileScreen(health = HealthUiState(connected = true), profile = com.pulsefit.app.data.UserProfile(), onConnectHealth = {}, onOpenHealthSettings = {}) }
    @Test fun workout() = shot { SportsScreen(HealthUiState(connected = true), onWorkoutSaved = {}) }
    @Config(qualifiers = "w411dp-h2600dp-xxhdpi") @Test fun faceStudio() = shot {
        val time = com.pulsefit.app.watch.FaceStudio.design.value.layers.first { it.live == com.pulsefit.app.watch.LiveKind.Time }
        FaceStudioScreen(onBack = {}, initialSelection = time.id)
    }
    @Config(qualifiers = "w411dp-h2300dp-xxhdpi") @Test fun faceStudioShape() = shot {
        val arc = com.pulsefit.app.watch.FaceStudio.design.value.layers.first { it.kind == com.pulsefit.app.watch.LayerKind.Shape }
        FaceStudioScreen(onBack = {}, initialSelection = arc.id)
    }
    @Config(qualifiers = "w411dp-h2600dp-xxhdpi") @Test fun faceStudioGroup() = shot {
        com.pulsefit.app.watch.FaceStudio.reset()
        val hr = com.pulsefit.app.watch.FaceStudio.design.value.layers.first { it.live == com.pulsefit.app.watch.LiveKind.HeartRate }
        FaceStudioScreen(onBack = {}, initialSelection = hr.id)
    }
    @Test fun dialCenter() = shot { WatchScreen(face, onOpenNotifications = {}, onBack = {}, mode = WatchMode.Faces, onOpenStudio = {}) }
    @Test fun pixelFaces() = shot { PxPage("Pixel faces", onBack = {}) { item { PixelFacesCard(connected = true) } } }
    @Config(qualifiers = "w411dp-h2300dp-xxhdpi") @Test fun watchFeatures() = shot { PxPage("Watch features", onBack = {}) { watchFeatureItems() } }
    private val nav = TabNav({}, {}, {}, {}, {}, {}, {}, {})
    private fun tab(title: String, dark: Boolean = false, content: @Composable () -> Unit) = shot(dark) {
        androidx.compose.runtime.CompositionLocalProvider(LocalTabPage provides true) { content() }
        TabHeader(title, onAdd = {}, overPhoto = title == "Sport")
    }
    @Test fun tabHealth() = tab("Health") { HealthHome(data, actions, nav) }
    @Test fun tabSport() = tab("Sport") { SportHome(HealthUiState(connected = true)) {} }
    @Test fun tabDevices() = tab("Devices") { DevicesHome(face, nav) }
    @Test fun tabHealthDark() = tab("Health", dark = true) { HealthHome(data, actions, nav) }
    @Test fun tabDevicesDark() = tab("Devices", dark = true) { DevicesHome(face, nav) }
    @Test fun tabSportDark() = tab("Sport", dark = true) { SportHome(HealthUiState(connected = true)) {} }
    @Test fun tabMeDark() = tab("Me", dark = true) { ProfileScreen(health = HealthUiState(connected = true, available = true), profile = me, onConnectHealth = {}, onOpenHealthSettings = {}) }
    private val me = com.pulsefit.app.data.UserProfile(name = "Sam", lastName = "Lee", birthDate = "1995-04-22", sex = "Male", heightCm = 178, weightKg = 74)
    @Test fun tabMe() = tab("Me") { ProfileScreen(health = HealthUiState(connected = true, available = true), profile = me, onConnectHealth = {}, onOpenHealthSettings = {}) }
    @Test fun notifications() = shot { NotificationsScreen(onBack = {}) }
}
