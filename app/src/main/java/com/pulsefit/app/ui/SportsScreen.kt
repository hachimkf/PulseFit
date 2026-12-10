package com.pulsefit.app.ui

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.records.ExerciseSessionRecord
import com.pulsefit.app.health.HealthConnectManager
import com.pulsefit.app.health.Workout
import com.pulsefit.app.sport.SportType
import com.pulsefit.app.sport.WorkoutStatus
import com.pulsefit.app.sport.WorkoutTracker
import com.pulsefit.app.sport.formatDuration
import com.pulsefit.app.sport.formatPace
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun SportType.icon(): ImageVector = when (this) {
    SportType.Run -> Icons.AutoMirrored.Filled.DirectionsRun
    SportType.Walk -> Icons.AutoMirrored.Filled.DirectionsWalk
    SportType.Cycle -> Icons.AutoMirrored.Filled.DirectionsBike
    SportType.Hike -> Icons.Filled.Terrain
    SportType.Strength -> Icons.Filled.FitnessCenter
    SportType.Yoga -> Icons.Filled.SelfImprovement
}

fun SportType.tone(): Tone = when (this) {
    SportType.Run -> Tone.Blue
    SportType.Walk -> Tone.Teal
    SportType.Cycle -> Tone.Amber
    SportType.Hike -> Tone.Green
    SportType.Strength -> Tone.Pink
    SportType.Yoga -> Tone.Violet
}

fun SportType.color(): Color = tone().ink

@Composable
fun SportsScreen(health: HealthUiState, onWorkoutSaved: () -> Unit, onBack: (() -> Unit)? = null) {
    val state by WorkoutTracker.state.collectAsState()
    AnimatedContent(
        targetState = state.status,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "sport",
        contentKey = { if (it == WorkoutStatus.Paused) WorkoutStatus.Active else it },
    ) { status ->
        when (status) {
            WorkoutStatus.Idle -> SportsHome(health, onBack)
            WorkoutStatus.Active, WorkoutStatus.Paused -> LiveWorkout()
            WorkoutStatus.Finished -> WorkoutSummary(onWorkoutSaved)
        }
    }
}

@Composable
private fun SportsHome(health: HealthUiState, onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val state by WorkoutTracker.state.collectAsState()
    val type = state.type
    var message by remember { mutableStateOf<String?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val locationOk = !type.usesGps ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (locationOk) WorkoutTracker.start(context, type)
        else message = "Location is needed to measure distance and pace. Allow it, or pick Strength / Yoga."
    }

    fun begin() {
        message = null
        val needed = WorkoutTracker.requiredPermissions(type).filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) WorkoutTracker.start(context, type) else permLauncher.launch(needed.toTypedArray())
    }

    val workouts = health.workouts.orEmpty()
    val weekStart = Instant.now().minusSeconds(7 * 86_400)
    val thisWeek = workouts.filter { it.start.isAfter(weekStart) }

    PxPage(title = "Workout", onBack = onBack, subtitle = "Tracked with your phone's GPS and sensors") {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SportType.entries.toList()) { t -> PxChip(t.label, t == type, { WorkoutTracker.selectType(t) }, icon = t.icon()) }
            }
        }
        item {
            PxCard(padding = 24.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(112.dp).clip(CircleShape).background(type.tone().bg), contentAlignment = Alignment.Center) {
                        Icon(type.icon(), null, tint = type.tone().ink, modifier = Modifier.size(56.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(type.label, style = PxType.Display)
                    Text(
                        if (type.usesGps) "Distance, pace and steps · voice update every km" else "Timer, steps and calories",
                        style = PxType.Sub,
                    )
                    Spacer(Modifier.height(20.dp))
                    PxButton("Start", ::begin, Modifier.fillMaxWidth(), icon = Icons.Filled.PlayArrow, height = 56.dp)
                    message?.let { Text(it, Modifier.padding(top = 10.dp), style = PxType.Sub.copy(color = Color(0xFFB3261E))) }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("Workouts", thisWeek.size.toString(), "this week", Modifier.weight(1f))
                StatTile("Active time", thisWeek.sumOf { it.duration.toMinutes() }.toString(), "min · 7 days", Modifier.weight(1f))
            }
        }
        item { PxHeader("History") }
        if (workouts.isEmpty()) {
            item {
                PxEmpty(
                    Icons.AutoMirrored.Filled.DirectionsRun,
                    if (health.connected) "No workouts yet" else "Workouts show here",
                    if (health.connected) "Start one above, or record it on your watch."
                    else "Connect Health Connect to see workouts from PulseFit and your watch.",
                )
            }
        } else {
            item { PxGroup { workouts.take(15).forEach { WorkoutRow(it) } } }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(Bright.Card).padding(18.dp)) {
        Text(label, style = PxType.Label)
        PxValue(value, size = 30)
        Text(unit, style = PxType.Small)
    }
}

@Composable
private fun LiveWorkout() {
    val context = LocalContext.current
    val s by WorkoutTracker.state.collectAsState()
    var now by remember { mutableLongStateOf(WorkoutTracker.currentActiveMs()) }
    var confirmStop by remember { mutableStateOf(false) }
    LaunchedEffect(s.status) {
        while (true) { now = WorkoutTracker.currentActiveMs(); delay(250) }
    }
    val tone = s.type.tone()
    val paused = s.status == WorkoutStatus.Paused

    PxPage(title = "", onBack = null) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PxIcon(s.type.icon(), tone, 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(s.type.label, style = PxType.Title)
                    Spacer(Modifier.width(10.dp))
                    PxStatus(if (paused) "Paused" else "Recording", if (paused) Tone.Grey else Tone.Red)
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    formatDuration(now),
                    style = TextStyle(fontSize = 72.sp, fontWeight = FontWeight.Normal, color = if (paused) Bright.Ink3 else Bright.Ink),
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LiveTile("Distance", "%.2f".format(s.distanceM / 1000), "km", Modifier.weight(1f))
                LiveTile("Pace", formatPace(s.currentPaceSecPerKm ?: s.avgPaceSecPerKm), "/km", Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LiveTile("Steps", s.steps.grouped(), "", Modifier.weight(1f))
                LiveTile("Calories", s.kcal.toString(), "kcal", Modifier.weight(1f))
            }
        }
        if (s.type.usesGps) {
            item {
                PxCard(padding = 0.dp) {
                    Box(Modifier.fillMaxWidth().height(200.dp).background(Color(0xFF1F2430))) {
                        RouteGlow(s.route, tone.bg, Modifier.fillMaxSize())
                        Row(Modifier.align(Alignment.TopStart).padding(12.dp)) {
                            PxStatus(
                                if (s.gpsLocked) "GPS ±${s.gpsAccuracyM?.toInt() ?: 0} m" else "Finding GPS… go outside",
                                if (s.gpsLocked) Tone.Green else Tone.Amber,
                            )
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 6.dp)) {
                PxButton(
                    if (paused) "Resume" else "Pause",
                    { if (paused) WorkoutTracker.resume() else WorkoutTracker.pause() },
                    Modifier.weight(1f), icon = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    style = PxButtonStyle.Tonal, height = 60.dp,
                )
                PxButton("Finish", { confirmStop = true }, Modifier.weight(1f), icon = Icons.Filled.Stop, style = PxButtonStyle.Danger, height = 60.dp)
            }
        }
    }
    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Finish workout?") },
            text = { Text("${formatDuration(now)} · ${"%.2f".format(s.distanceM / 1000)} km") },
            confirmButton = { TextButton(onClick = { confirmStop = false; WorkoutTracker.finish(context) }) { Text("Finish") } },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Keep going") } },
            containerColor = Bright.Card,
        )
    }
}

@Composable
private fun LiveTile(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(Bright.Card).padding(18.dp)) {
        Text(label, style = PxType.Label)
        PxValue(value, unit, size = 32)
    }
}

@Composable
private fun WorkoutSummary(onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by WorkoutTracker.state.collectAsState()
    val tone = s.type.tone()

    fun save() {
        scope.launch {
            val ok = HealthConnectManager.writeWorkout(
                context, s.type.exerciseType, "PulseFit ${s.type.label}",
                Instant.ofEpochMilli(s.startedAt), Instant.ofEpochMilli(s.endedAt.coerceAtLeast(s.startedAt + 1000)),
                s.distanceM, s.kcal, s.steps,
            )
            WorkoutTracker.markSaved(ok)
            if (ok) onSaved()
        }
    }
    val hcPermissions = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { save() }
    LaunchedEffect(Unit) { if (s.saved == null && s.activeMs > 10_000) save() }

    PxPage(title = "Nice work", onBack = null, subtitle = "${s.type.label} complete") {
        item {
            PxCard(padding = 24.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PxIcon(s.type.icon(), tone, 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Duration", style = PxType.Label)
                        Text(formatDuration(s.activeMs), style = PxType.Display)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row {
                    SummaryValue("%.2f".format(s.distanceM / 1000), "km", Modifier.weight(1f))
                    SummaryValue(formatPace(s.avgPaceSecPerKm), "avg pace", Modifier.weight(1f))
                    SummaryValue("${s.kcal}", "kcal", Modifier.weight(1f))
                }
            }
        }
        if (s.route.size > 1) {
            item {
                PxCard(padding = 0.dp) {
                    Box(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFF1F2430))) { RouteGlow(s.route, tone.bg, Modifier.fillMaxSize()) }
                }
            }
        }
        item {
            PxGroup {
                PxRow(
                    when (s.saved) {
                        true -> "Saved to Health Connect"
                        false -> "Not saved"
                        null -> if (s.activeMs <= 10_000) "Too short to save" else "Saving…"
                    },
                    if (s.saved == false) "Allow PulseFit to write workouts" else null,
                    Icons.Filled.CheckCircle,
                    when (s.saved) { true -> Tone.Green; false -> Tone.Red; null -> Tone.Grey },
                    trailing = if (s.saved == false) ({
                        PxButton("Allow", { runCatching { hcPermissions.launch(HealthConnectManager.workoutWritePermissions) } }, style = PxButtonStyle.Tonal, height = 40.dp)
                    }) else null,
                )
            }
        }
        item { PxButton("Done", { WorkoutTracker.reset() }, Modifier.fillMaxWidth(), height = 56.dp) }
    }
}

@Composable
private fun SummaryValue(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = PxType.Headline)
        Text(label, style = PxType.Small)
    }
}

@Composable
fun WorkoutRow(w: Workout) {
    val zone = ZoneId.systemDefault()
    val date = w.start.atZone(zone)
    val day = when (date.toLocalDate()) {
        LocalDate.now(zone) -> "Today"
        LocalDate.now(zone).minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    }
    val type = SportType.entries.firstOrNull { it.exerciseType == w.type }
    val icon = type?.icon() ?: when (w.type) {
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> Icons.Filled.Pool
        else -> Icons.AutoMirrored.Filled.DirectionsRun
    }
    val mins = w.duration.toMinutes()
    PxRow(
        w.title, "$day · ${date.format(DateTimeFormatter.ofPattern("HH:mm"))}", icon, type?.tone() ?: Tone.Teal,
        trailing = { Text(if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "$mins min", style = PxType.Body) },
    )
}
