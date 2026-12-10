package com.pulsefit.app

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.Person
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.pulsefit.app.health.HrPoint
import com.pulsefit.app.ui.Bright
import com.pulsefit.app.ui.BrightActions
import com.pulsefit.app.ui.BrightData
import com.pulsefit.app.ui.FitnessScreen
import com.pulsefit.app.ui.HealthScreen
import com.pulsefit.app.ui.SleepScreen
import com.pulsefit.app.ui.TodayScreen
import com.pulsefit.app.watch.MoYoungLive
import kotlinx.coroutines.delay
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.PermissionController
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.pulsefit.app.ble.ConnectionState
import com.pulsefit.app.ble.WatchManager
import com.pulsefit.app.data.UserPrefs
import com.pulsefit.app.health.HealthConnectManager
import com.pulsefit.app.notify.NotificationHub
import com.pulsefit.app.sport.WorkoutStatus
import com.pulsefit.app.sport.WorkoutTracker
import com.pulsefit.app.ui.FaceData
import com.pulsefit.app.ui.GlassNavBar
import com.pulsefit.app.ui.HealthUiState
import com.pulsefit.app.ui.NavItem
import com.pulsefit.app.ui.NotificationsScreen
import com.pulsefit.app.ui.Palette
import com.pulsefit.app.ui.ProfileScreen
import com.pulsefit.app.ui.PulseFitTheme
import com.pulsefit.app.ui.SportsScreen
import com.pulsefit.app.ui.WatchScreen
import com.pulsefit.app.watch.FaceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

enum class Tab(val title: String) { Health("Health"), Sport("Sport"), Devices("Devices"), Me("Me") }
enum class SubPage { Watch, Profile, Workout, Notifications, Pair, Faces, Feature, Fitness, Sleep, Insights, Studio }

private val NAV = listOf(
    NavItem("Health", Icons.Filled.FavoriteBorder),
    NavItem("Sport", Icons.AutoMirrored.Filled.DirectionsRun),
    NavItem("Devices", Icons.Filled.Watch),
    NavItem("Me", Icons.Filled.Person),
)

class MainActivity : ComponentActivity() {
    /** Bumped on every resume so the UI re-reads Health Connect (data may have synced meanwhile). */
    private val resumeTick = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchManager.init(this)
        UserPrefs.init(this)
        NotificationHub.init(this)
        FaceStore.init(this)
        com.pulsefit.app.watch.FaceStudio.init(this)
        com.pulsefit.app.watch.MoYoungFeatures.init(this)
        handleDebugIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        setContent {
            PulseFitTheme {
                val tick by resumeTick.collectAsState()
                PulseFitApp(tick)
                com.pulsefit.app.update.UpdatePrompt()
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleDebugIntent(intent)
    }

    /** Debug builds only: `adb shell am start -a com.pulsefit.app.TEST_PUSH -n com.pulsefit.app/.MainActivity`. */
    private fun handleDebugIntent(intent: android.content.Intent?) {
        val debuggable = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (!debuggable) return
        if (intent?.action == "com.pulsefit.app.RAW") {
            // adb shell am start -a com.pulsefit.app.RAW -n com.pulsefit.app/.MainActivity --ei cmd 57 --es hex 1F01
            val cmd = intent.getIntExtra("cmd", -1)
            val hex = intent.getStringExtra("hex").orEmpty()
            val payload = hex.chunked(2).filter { it.length == 2 }.map { it.toInt(16).toByte() }.toByteArray()
            if (cmd >= 0) WatchManager.sendMoYoung(cmd, payload)
            return
        }
        if (intent?.action == "com.pulsefit.app.FACE_BIN") {
            // adb push face.bin /sdcard/Android/data/com.pulsefit.app/files/face.bin
            val f = java.io.File(getExternalFilesDir(null), intent.getStringExtra("name") ?: "face.bin")
            if (f.exists()) kotlinx.coroutines.MainScope().launch { com.pulsefit.app.watch.MoYoungFaceUpload.installFaceFile(f.readBytes()) }
            else android.util.Log.w("PulseFitFace", "no ${f.path}")
            return
        }
        if (intent?.action != "com.pulsefit.app.TEST_PUSH") return
        val text = intent.getStringExtra("text") ?: "Test notification - it works!"
        val ok = com.pulsefit.app.watch.WatchLink.stack.sendPushMessage(
            "PulseFit", text, com.pulsefit.app.watch.MessageType.Sms, "com.pulsefit.app",
        )
        android.util.Log.d("PulseFitBle", "debug test push queued=$ok via ${com.pulsefit.app.watch.WatchLink.stack.name}")
    }

    override fun onResume() {
        super.onResume()
        resumeTick.value++
        WatchManager.reconnectSaved()
    }
}

@Composable
fun PulseFitApp(resumeTick: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableStateOf(Tab.Health) }
    var feature by rememberSaveable { mutableStateOf(com.pulsefit.app.ui.WatchFeature.Measure) }
    var sub by rememberSaveable { mutableStateOf<SubPage?>(null) }
    var health by remember { mutableStateOf(HealthUiState()) }
    val watch by WatchManager.state.collectAsState()
    val live by MoYoungLive.live.collectAsState()
    val watchMeasure by com.pulsefit.app.watch.MoYoungFeatures.measure.collectAsState()
    val profile by UserPrefs.profile.collectAsState()
    val workout by WorkoutTracker.state.collectAsState()

    fun refresh() {
        health = health.copy(loading = true, message = null)
        scope.launch {
            val available = HealthConnectManager.isAvailable(context)
            val needsUpdate = HealthConnectManager.needsUpdate(context)
            val granted = HealthConnectManager.grantedPermissions(context)
            val connected = HealthConnectManager.isConnected(granted)
            health = if (connected) {
                HealthUiState(
                    loading = false,
                    firstLoad = false,
                    available = true,
                    connected = true,
                    snapshot = HealthConnectManager.readToday(context) ?: HealthUiState.emptySnapshot(),
                    week = HealthConnectManager.readWeekSteps(context) ?: HealthUiState.emptyWeek(),
                    workouts = HealthConnectManager.readRecentWorkouts(context),
                    details = HealthConnectManager.readDetails(context),
                )
            } else {
                HealthUiState(
                    loading = false, firstLoad = false, available = available, needsUpdate = needsUpdate,
                    snapshot = HealthUiState.emptySnapshot(), week = HealthUiState.emptyWeek(),
                )
            }
        }
    }

    fun measureHr() {
        if (live.measuringHr) return
        if (MoYoungLive.measureHeartRate()) scope.launch {
            delay(60_000)
            MoYoungLive.clearMeasuring()
        }
    }

    LaunchedEffect(resumeTick) { refresh() }
    // Health Connect history: re-read every 2 minutes while the app is open.
    LaunchedEffect(Unit) { while (true) { delay(120_000); refresh() } }
    // Watch: poll steps (and sleep) every 30 s; FEE1 also pushes step changes on its own.
    val watchReady = watch.connection == ConnectionState.Connected && watch.moYoung
    LaunchedEffect(watchReady) {
        if (!watchReady) return@LaunchedEffect
        delay(2_500)
        // As My Health does on connect: clock, settings, goal and weather.
        com.pulsefit.app.watch.MoYoungFeatures.onConnected(profile.stepGoal, profile.heightCm, profile.weightKg, profile.age, profile.sex.takeIf { it.isNotBlank() }?.let { it == "Male" })
        if (MoYoungLive.firstMeasureDue()) measureHr()
        while (true) { MoYoungLive.refresh(); delay(30_000) }
    }
    // Every live heart-rate reading is also saved to Health Connect, so trends build up.
    LaunchedEffect(live.heartRateAt) {
        val bpm = live.heartRate ?: return@LaunchedEffect
        if (health.connected) HealthConnectManager.writeHeartRate(context, bpm)
    }
    LaunchedEffect(Unit) { if (workout.status == WorkoutStatus.Active || workout.status == WorkoutStatus.Paused) tab = Tab.Sport }

    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { refresh() }

    fun connectHealth() {
        if (HealthConnectManager.isAvailable(context)) {
            runCatching { permissionLauncher.launch(HealthConnectManager.allPermissions) }
                .onFailure { health = health.copy(message = "Couldn't open Health Connect: ${it.message}") }
        } else {
            runCatching { context.startActivity(HealthConnectManager.settingsIntent(context)) }
                .onFailure { health = health.copy(message = "Install Health Connect from the Play Store.") }
        }
    }

    val s = health.snapshot
    val now = System.currentTimeMillis()
    val watchConnected = watch.connection == ConnectionState.Connected

    // Heart rate: the freshest of the watch measurement, the BLE heart-rate service and Health Connect.
    val hrCandidates = listOfNotNull(
        live.heartRate?.let { it to (live.heartRateAt ?: 0L) },
        watch.heartRateBpm?.let { it to (watch.heartRateAt ?: 0L) },
        s.heartRateBpm?.let { it to (s.heartRateAt?.toEpochMilli() ?: 0L) },
    )
    val hr = hrCandidates.maxByOrNull { it.second }
    val hrAgeMin = hr?.let { (now - it.second) / 60_000 }

    val liveSteps = live.steps ?: 0
    val steps = maxOf(liveSteps, s.steps)
    val weekSteps = health.week.map { if (it.isToday) it.copy(value = maxOf(it.value, steps.toLong())) else it }

    val details = health.details
    val watchSleepMin = live.sleep.sumOf { it.minutes }
    val useWatchSleep = watchSleepMin >= 60
    val sleepSegments = if (useWatchSleep) live.sleep else details.lastNight?.stages.orEmpty()
    val sleepMinutes = when {
        useWatchSleep -> watchSleepMin
        details.lastNight != null -> java.time.Duration.between(details.lastNight.start, details.lastNight.end).toMinutes()
        else -> s.sleepMinutes ?: 0L
    }
    val weekSleep = details.weekSleepMin.ifEmpty { HealthUiState.emptyWeek() }
        .map { if (it.isToday && sleepMinutes > 0) it.copy(value = sleepMinutes) else it }

    val hrToday = buildList {
        addAll(details.hrToday)
        // Readings stored on the watch itself (today only).
        val zone = java.time.ZoneId.systemDefault()
        watchMeasure.hrHistory.forEach { (t, bpm) ->
            val dt = java.time.Instant.ofEpochMilli(t).atZone(zone)
            if (dt.toLocalDate() == java.time.LocalDate.now(zone)) add(HrPoint(dt.hour + dt.minute / 60f, bpm))
        }
        if (live.heartRate != null && live.heartRateAt != null) {
            val t = java.time.Instant.ofEpochMilli(live.heartRateAt!!).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
            add(HrPoint(t.hour + t.minute / 60f, live.heartRate!!))
        }
    }.sortedBy { it.hour }

    val data = BrightData(
        connectedHealth = health.connected,
        watchConnected = watchConnected,
        watchName = watch.name,
        battery = watch.batteryPercent,
        steps = steps,
        stepGoal = profile.stepGoal,
        stepsLive = live.steps != null && liveSteps >= s.steps,
        distanceKm = maxOf((live.distanceM ?: 0) / 1000.0, s.distanceKm),
        kcal = maxOf((live.kcal ?: 0).toLong(), s.activeKcal),
        kcalGoal = profile.calorieGoal,
        activeMin = s.activeMinutes,
        activeGoal = profile.activeMinutesGoal,
        heartRate = hr?.first,
        heartRateAgo = hrAgeMin?.let { if (it < 1) "Just now" else if (it < 60) "${it}m ago" else "${it / 60}h ago" },
        heartLive = hrAgeMin != null && hrAgeMin < 3,
        measuringHr = live.measuringHr,
        hrFailed = live.hrFailed,
        hrToday = hrToday,
        hrMin = listOfNotNull(s.hrMin, live.heartRate).minOrNull(),
        hrMax = listOfNotNull(s.hrMax, live.heartRate).maxOrNull(),
        spo2 = watchMeasure.spo2?.toDouble() ?: s.spo2Percent,
        weekSteps = weekSteps,
        weekActive = details.weekActiveMin.ifEmpty { HealthUiState.emptyWeek() },
        weekRestingHr = details.weekRestingHr.ifEmpty { HealthUiState.emptyWeek() },
        weekSleep = weekSleep,
        sleep = sleepSegments,
        sleepMinutes = sleepMinutes,
        sleepFromWatch = useWatchSleep,
        workouts = health.workouts.orEmpty(),
        lastSync = live.stepsAt?.let { java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(it)) },
        initials = profile.name.trim().split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "Me" },
    )
    val actions = BrightActions(
        openWatch = { sub = SubPage.Watch },
        openProfile = { sub = SubPage.Profile },
        openWorkout = { type -> type?.let { WorkoutTracker.selectType(it) }; sub = SubPage.Workout },
        measureHr = ::measureHr,
        connectHealth = ::connectHealth,
        refresh = { refresh(); MoYoungLive.refresh() },
    )
    val faceData = FaceData(
        steps = steps,
        stepGoal = profile.stepGoal,
        heartRate = hr?.first,
        battery = watch.batteryPercent.takeIf { watchConnected },
        kcal = data.kcal,
        kcalGoal = profile.calorieGoal,
        activeMin = s.activeMinutes,
        activeGoal = profile.activeMinutesGoal,
    )

    val nav = com.pulsefit.app.ui.TabNav(
        fitness = { sub = SubPage.Fitness },
        sleep = { sub = SubPage.Sleep },
        insights = { sub = SubPage.Insights },
        pair = { sub = SubPage.Pair },
        faces = { sub = SubPage.Faces },
        notifications = { sub = SubPage.Notifications },
        feature = { feature = it; sub = SubPage.Feature },
        profile = { tab = Tab.Me; sub = null },
    )

    BackHandler(enabled = sub != null) { sub = if (sub == SubPage.Studio) SubPage.Faces else null }
    // On a main tab: the first back goes to Health, then a second back within 2 s leaves the app.
    var exitArmedAt by remember { mutableStateOf(0L) }
    BackHandler(enabled = sub == null) {
        val now2 = System.currentTimeMillis()
        when {
            tab != Tab.Health -> tab = Tab.Health
            now2 - exitArmedAt < 2_000 -> (context as? android.app.Activity)?.finish()
            else -> {
                exitArmedAt = now2
                android.widget.Toast.makeText(context, "Swipe back again to exit", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    // Status-bar icons follow the theme.
    val view = LocalView.current
    val dark = Bright.dark
    LaunchedEffect(dark) {
        (context as? android.app.Activity)?.window?.let { w ->
            val c = androidx.core.view.WindowCompat.getInsetsController(w, view)
            c.isAppearanceLightStatusBars = !dark
            c.isAppearanceLightNavigationBars = !dark
        }
    }

    val backdrop = rememberLayerBackdrop()

    Box(Modifier.fillMaxSize().background(Bright.CanvasBottom)) {
        // Everything drawn here is recorded into the backdrop the glass bar refracts.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                label = "tab",
            ) { current ->
                CompositionLocalProvider(com.pulsefit.app.ui.LocalTabPage provides true) {
                    when (current) {
                        Tab.Health -> com.pulsefit.app.ui.HealthHome(data, actions, nav)
                        Tab.Sport -> if (workout.status == WorkoutStatus.Idle) com.pulsefit.app.ui.SportHome(health) { sub = SubPage.Workout }
                            else SportsScreen(health, onWorkoutSaved = ::refresh)
                        Tab.Devices -> com.pulsefit.app.ui.DevicesHome(faceData, nav)
                        Tab.Me -> ProfileScreen(
                            health = health, profile = profile, onConnectHealth = ::connectHealth,
                            onOpenHealthSettings = { runCatching { context.startActivity(HealthConnectManager.settingsIntent(context)) } },
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = sub != null,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                Box(Modifier.fillMaxSize().background(Bright.CanvasBottom)) {
                    val back = { sub = null }
                    when (sub) {
                        SubPage.Watch -> WatchScreen(faceData, onOpenNotifications = { sub = SubPage.Notifications }, onBack = back, onOpenStudio = { sub = SubPage.Studio })
                        SubPage.Pair -> WatchScreen(faceData, onOpenNotifications = { sub = SubPage.Notifications }, onBack = back, mode = com.pulsefit.app.ui.WatchMode.Pair)
                        SubPage.Faces -> WatchScreen(faceData, onOpenNotifications = { sub = SubPage.Notifications }, onBack = back, mode = com.pulsefit.app.ui.WatchMode.Faces, onOpenStudio = { sub = SubPage.Studio })
                        SubPage.Studio -> com.pulsefit.app.ui.FaceStudioScreen(onBack = { sub = SubPage.Faces })
                        SubPage.Feature -> com.pulsefit.app.ui.WatchFeaturePage(feature, back)
                        SubPage.Profile -> ProfileScreen(
                            health = health, profile = profile, onConnectHealth = ::connectHealth,
                            onOpenHealthSettings = { runCatching { context.startActivity(HealthConnectManager.settingsIntent(context)) } },
                            onBack = back,
                        )
                        SubPage.Workout -> SportsScreen(health, onWorkoutSaved = ::refresh, onBack = back)
                        SubPage.Notifications -> NotificationsScreen(onBack = back)
                        SubPage.Fitness -> CompositionLocalProvider(com.pulsefit.app.ui.LocalSubPage provides ("Activity" to back)) { FitnessScreen(data, actions) }
                        SubPage.Sleep -> CompositionLocalProvider(com.pulsefit.app.ui.LocalSubPage provides ("Sleep" to back)) { SleepScreen(data, actions) }
                        SubPage.Insights -> CompositionLocalProvider(com.pulsefit.app.ui.LocalSubPage provides ("Health insights" to back)) { HealthScreen(data, actions) }
                        null -> Unit
                    }
                }
            }
        }

        // Progressive blur under the status bar / title, and behind the nav bar.
        val onPhoto = sub == null && tab == Tab.Sport && workout.status == WorkoutStatus.Idle
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        com.pulsefit.app.ui.ProgressiveBlur(
            backdrop, height = topInset + (if (sub == null) com.pulsefit.app.ui.TabHeaderHeight + 14.dp else 18.dp),
            fromTop = true, tint = if (onPhoto) Color(0xFFF4F6FB) else Bright.CanvasBottom, modifier = Modifier.align(Alignment.TopCenter),
        )
        com.pulsefit.app.ui.ProgressiveBlur(
            backdrop, height = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 104.dp, fromTop = false, tint = Bright.CanvasBottom, modifier = Modifier.align(Alignment.BottomCenter),
        )
        if (sub == null) com.pulsefit.app.ui.TabHeader(
            tab.title,
            onAdd = when (tab) { Tab.Health, Tab.Devices -> nav.pair; Tab.Sport -> ({ sub = SubPage.Workout }); Tab.Me -> null },
            overPhoto = onPhoto,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        GlassNavBar(
            backdrop = backdrop,
            items = NAV,
            selected = tab.ordinal,
            onSelect = { tab = Tab.entries[it]; sub = null },
            modifier = Modifier.align(Alignment.BottomCenter),
            light = !Bright.dark,
        )
    }
}

@Suppress("unused")
private fun toast(context: android.content.Context, msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
