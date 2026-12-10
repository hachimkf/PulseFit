package com.pulsefit.app.ui

import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.automirrored.filled.ArrowBack

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsefit.app.health.DayValue
import com.pulsefit.app.health.HealthConnectManager
import com.pulsefit.app.health.HrPoint
import com.pulsefit.app.health.Workout
import com.pulsefit.app.sport.SportType
import com.pulsefit.app.watch.SleepSegment
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Everything the bright screens show, merged from the watch (live) and Health Connect (history). */
data class BrightData(
    val connectedHealth: Boolean,
    val watchConnected: Boolean,
    val watchName: String?,
    val battery: Int?,
    val steps: Int,
    val stepGoal: Int,
    val stepsLive: Boolean,
    val distanceKm: Double,
    val kcal: Long,
    val kcalGoal: Int,
    val activeMin: Long,
    val activeGoal: Int,
    val heartRate: Int?,
    val heartRateAgo: String?,
    val heartLive: Boolean,
    val measuringHr: Boolean,
    val hrFailed: Boolean,
    val hrToday: List<HrPoint>,
    val hrMin: Int?,
    val hrMax: Int?,
    val spo2: Double?,
    val weekSteps: List<DayValue>,
    val weekActive: List<DayValue>,
    val weekRestingHr: List<DayValue>,
    val weekSleep: List<DayValue>,
    val sleep: List<SleepSegment>,
    val sleepMinutes: Long,
    val sleepFromWatch: Boolean,
    val workouts: List<Workout>,
    val lastSync: String?,
    val initials: String,
) {
    val sleepScore: Int get() = sleepScore(sleep, sleepMinutes)
    val restingHr: Int? get() = weekRestingHr.lastOrNull { it.value > 0 }?.value?.toInt() ?: hrMin
}

/** Set when a Bright screen is shown as a sub-page: its title and back action replace the app bar. */
val LocalSubPage = androidx.compose.runtime.compositionLocalOf<Pair<String, () -> Unit>?> { null }

class BrightActions(
    val openWatch: () -> Unit,
    val openProfile: () -> Unit,
    val openWorkout: (SportType?) -> Unit,
    val measureHr: () -> Unit,
    val connectHealth: () -> Unit,
    val refresh: () -> Unit,
)

private val BrightPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 176.dp)

@Composable
private fun BrightPage(d: BrightData, a: BrightActions, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    BrightCanvas {
        Column(Modifier.fillMaxSize()) {
            val sub = LocalSubPage.current
            if (sub != null) {
                Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 16.dp).height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                    PxIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", sub.second)
                    Spacer(Modifier.width(12.dp))
                    Text(sub.first, style = PxType.Title.copy(fontSize = 22.sp))
                }
            } else BrightTopBar("PulseFit", d.battery, d.watchConnected, d.initials, a.openWatch, a.openProfile)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = BrightPadding, verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
private fun SyncStrip(d: BrightData, a: BrightActions) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (d.watchConnected) Color(0xFF1E9E4A) else Bright.Ink3))
        Spacer(Modifier.width(6.dp))
        Text(
            when {
                d.watchConnected -> "Live from ${d.watchName ?: "your watch"}" + (d.lastSync?.let { " · $it" } ?: "")
                else -> "Watch not connected · showing Health Connect"
            },
            Modifier.weight(1f),
            style = TextStyle(fontSize = 12.sp, color = Bright.Ink2),
        )
        Icon(Icons.Filled.Sync, "Refresh", tint = Bright.BlueDeep, modifier = Modifier.size(20.dp).clip(CircleShape).clickable { a.refresh() })
    }
}

@Composable
internal fun ConnectHealthCard(a: BrightActions) {
    BCard {
        Text("Connect Health Connect", style = TextStyle(fontSize = 17.sp, color = Bright.Ink, fontWeight = FontWeight.Medium))
        Spacer(Modifier.height(4.dp))
        Text("History (sleep, heart-rate trends, workouts) comes from Health Connect. Live numbers come straight from your watch.", style = TextStyle(fontSize = 13.sp, color = Bright.Ink2))
        Spacer(Modifier.height(10.dp))
        BPillButton("Connect", null, filled = true, onClick = a.connectHealth)
    }
}

// ───────────────────────────── Today ─────────────────────────────

@Composable
fun TodayScreen(d: BrightData, a: BrightActions) = BrightPage(d, a) {
    item { SyncStrip(d, a) }
    item {
        val weekTotal = d.weekSteps.sumOf { it.value }
        val weekGoal = d.stepGoal * 7L
        Row(verticalAlignment = Alignment.CenterVertically) {
            DonutRing(
                progress = weekTotal / weekGoal.toFloat(),
                top = "Weekly steps",
                center = "${(weekTotal * 100 / weekGoal.coerceAtLeast(1))}%",
                bottom = "${(weekTotal / 1000)}k of ${weekGoal / 1000}k",
                badge = when { d.steps >= 1000 -> "+%.1fk".format(d.steps / 1000.0); d.steps > 0 -> "+${d.steps}"; else -> null },
                modifier = Modifier.size(158.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill(Icons.AutoMirrored.Filled.DirectionsWalk, if (d.stepsLive) "Steps · live" else "Steps", d.steps.grouped(), Bright.Mint, Bright.MintInk, d.steps / d.stepGoal.toFloat())
                StatPill(
                    Icons.Filled.Favorite,
                    when { d.measuringHr -> "Measuring…"; d.heartLive -> "Heart rate · live"; else -> "Heart rate" },
                    d.heartRate?.let { "$it bpm" } ?: "--",
                    Bright.Green, Bright.GreenInk,
                    ((d.heartRate ?: 0) / 180f),
                    onClick = a.measureHr,
                )
                StatPill(
                    Icons.Filled.Bedtime, "Sleep" + if (d.sleepMinutes > 0) " · ${d.sleepScore}" else "",
                    if (d.sleepMinutes > 0) hm(d.sleepMinutes) else "--",
                    Bright.Lilac, Bright.LilacInk, d.sleepMinutes / 480f,
                )
            }
        }
    }
    item {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BPillButton(if (d.measuringHr) "Measuring…" else "Measure", Icons.Filled.Favorite, Modifier.weight(1f), onClick = a.measureHr)
            Gap(8.dp)
            BPillButton("Start", Icons.AutoMirrored.Filled.DirectionsRun, Modifier.weight(1f)) { a.openWorkout(null) }
            Gap(8.dp)
            Box(Modifier.size(44.dp).clip(CircleShape).background(Bright.Card).clickable(onClick = a.openProfile), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Edit, "Goals", tint = Bright.Ink2, modifier = Modifier.size(18.dp))
            }
        }
        if (d.hrFailed) Text(
            "No reading — wear the watch snugly and try again.",
            Modifier.padding(start = 6.dp, top = 6.dp),
            style = TextStyle(fontSize = 12.sp, color = Bright.Heart),
        )
    }
    if (!d.connectedHealth) item { ConnectHealthCard(a) }
    item { SleepSummaryCard(d) }
    item {
        BCard {
            BTitle("Today's activity")
            Spacer(Modifier.height(10.dp))
            Row {
                MiniStat("Distance", "%.2f".format(d.distanceKm), "km", Modifier.weight(1f))
                Gap(8.dp)
                MiniStat("Calories", d.kcal.toString(), "kcal", Modifier.weight(1f))
                Gap(8.dp)
                MiniStat("Active", d.activeMin.toString(), "min", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            BLabel("Steps this week")
            Spacer(Modifier.height(6.dp))
            WeekLine(d.weekSteps, d.stepGoal.toFloat(), Bright.Blue, Modifier.fillMaxWidth(), warnBelowGoal = true)
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    BTile(modifier) {
        BLabel(label)
        Spacer(Modifier.height(4.dp))
        BValue(value, unit, size = 22)
    }
}

@Composable
private fun SleepSummaryCard(d: BrightData) {
    BCard {
        val end = d.sleep.maxOfOrNull { it.end }
        Text(end?.format(DateTimeFormatter.ofPattern("h:mm a")) ?: "Last night", style = TextStyle(fontSize = 12.sp, color = Bright.Ink2))
        Spacer(Modifier.height(2.dp))
        BTitle(if (d.sleepMinutes > 0) "Here's how you slept" else "No sleep recorded yet")
        Spacer(Modifier.height(10.dp))
        if (d.sleepMinutes <= 0) {
            Text("Wear your watch to bed — your night will appear here in the morning.", style = TextStyle(fontSize = 13.sp, color = Bright.Ink2))
            return@BCard
        }
        SleepTiles(d)
        if (d.sleep.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            BTile(Modifier.fillMaxWidth()) { Hypnogram(d.sleep, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun SleepTiles(d: BrightData, withWeek: Boolean = false) {
    val (label, kind) = scoreLabel(d.sleepScore)
    Row {
        BTile(Modifier.weight(1f)) {
            BLabel("Sleep score")
            BValue(d.sleepScore.toString())
            if (withWeek) WeekLine(d.weekSleep.map { it.copy(value = if (it.value > 0) sleepScore(emptyList(), it.value).toLong() else 0) }, null, Bright.BlueDeep, Modifier.padding(vertical = 6.dp))
            Spacer(Modifier.height(4.dp))
            BChip(label, kind)
        }
        Gap(8.dp)
        BTile(Modifier.weight(1f)) {
            BLabel("Sleep duration")
            BValue(hm(d.sleepMinutes))
            if (withWeek) WeekLine(d.weekSleep, 480f, Color(0xFF2E9D57), Modifier.padding(vertical = 6.dp), warnBelowGoal = true)
            Spacer(Modifier.height(4.dp))
            if (d.sleepMinutes >= 420) BChip("Goal met", ChipKind.Good) else BChip("Goal not met", ChipKind.Warn)
        }
    }
}

// ───────────────────────────── Fitness ─────────────────────────────

@Composable
fun FitnessScreen(d: BrightData, a: BrightActions) = BrightPage(d, a) {
    item {
        BCard {
            BTitle("Start a workout")
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    SportType.Run to Icons.AutoMirrored.Filled.DirectionsRun,
                    SportType.Walk to Icons.AutoMirrored.Filled.DirectionsWalk,
                    SportType.Cycle to Icons.Filled.DirectionsBike,
                    SportType.Strength to Icons.Filled.FitnessCenter,
                    SportType.Hike to Icons.Filled.Hiking,
                    SportType.Yoga to Icons.Filled.SelfImprovement,
                ).forEach { (t, icon) -> BPillButton(t.label, icon) { a.openWorkout(t) } }
            }
            Spacer(Modifier.height(16.dp))
            BTitle("Workout library", action = "See all") { a.openWorkout(null) }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LibraryCard("Outdoor run", Icons.AutoMirrored.Filled.DirectionsRun, listOf(Color(0xFF6E8BFF), Color(0xFF2B3FA8))) { a.openWorkout(SportType.Run) }
                LibraryCard("Strength", Icons.Filled.FitnessCenter, listOf(Color(0xFFF2B8A0), Color(0xFFB4533A))) { a.openWorkout(SportType.Strength) }
                LibraryCard("Cardio ride", Icons.Filled.DirectionsBike, listOf(Color(0xFF4FB3A6), Color(0xFF14524C))) { a.openWorkout(SportType.Cycle) }
                LibraryCard("Mindful yoga", Icons.Filled.SelfImprovement, listOf(Color(0xFFC6A8F0), Color(0xFF5B3B9A))) { a.openWorkout(SportType.Yoga) }
            }
        }
    }
    item {
        BCard {
            BTitle("Recent activities")
            Spacer(Modifier.height(10.dp))
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now()
            val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
            val active = d.workouts.map { it.start.atZone(zone).toLocalDate() }.toSet()
            BTile(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    days.forEach { day ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(30.dp).clip(CircleShape).background(if (day in active) Color(0xFF1F7A6B) else Color(0xFFDCE1EA)),
                                contentAlignment = Alignment.Center,
                            ) { if (day in active) Icon(Icons.AutoMirrored.Filled.DirectionsRun, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                            Spacer(Modifier.height(4.dp))
                            Text(day.dayOfWeek.name.take(1), style = TextStyle(fontSize = 11.sp, color = if (day == today) Bright.Ink else Bright.Ink3, fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (d.workouts.isEmpty()) {
                Text(if (d.connectedHealth) "No workouts in the last 30 days." else "Connect Health Connect to see your workouts.", style = TextStyle(fontSize = 13.sp, color = Bright.Ink2), modifier = Modifier.padding(6.dp))
            }
            d.workouts.take(8).forEach { w ->
                Spacer(Modifier.height(8.dp))
                BTile(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFFCDEBE5)), contentAlignment = Alignment.Center) {
                            Icon(workoutIcon(w.type), null, tint = Color(0xFF1F7A6B), modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(w.title, style = TextStyle(fontSize = 15.sp, color = Bright.Ink, fontWeight = FontWeight.Medium))
                            Text(
                                w.start.atZone(zone).format(DateTimeFormatter.ofPattern("EEEE · HH:mm")) + " · ${w.duration.toMinutes()} min",
                                style = TextStyle(fontSize = 12.sp, color = Bright.Ink2),
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${w.duration.toMinutes()}", style = TextStyle(fontSize = 20.sp, color = Bright.Ink))
                            Text("min", style = TextStyle(fontSize = 11.sp, color = Bright.Ink2))
                        }
                    }
                }
            }
        }
    }
    item {
        BCard {
            BTitle("Active minutes")
            Spacer(Modifier.height(4.dp))
            BValue(d.weekActive.sumOf { it.value }.toString(), "min this week", size = 24)
            Spacer(Modifier.height(8.dp))
            WeekLine(d.weekActive, d.activeGoal.toFloat(), Bright.Blue, Modifier.fillMaxWidth(), warnBelowGoal = true)
        }
    }
}

private fun workoutIcon(type: Int): ImageVector = when (HealthConnectManager.exerciseName(type)) {
    "Walk" -> Icons.AutoMirrored.Filled.DirectionsWalk
    "Cycling" -> Icons.Filled.DirectionsBike
    "Strength" -> Icons.Filled.FitnessCenter
    "Hike" -> Icons.Filled.Hiking
    "Yoga" -> Icons.Filled.SelfImprovement
    else -> Icons.AutoMirrored.Filled.DirectionsRun
}

@Composable
private fun LibraryCard(title: String, icon: ImageVector, colors: List<Color>, onClick: () -> Unit) {
    Box(
        Modifier.width(112.dp).height(136.dp).clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(colors)).clickable(onClick = onClick),
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(64.dp).align(Alignment.Center).padding(bottom = 14.dp))
        Text(title, Modifier.align(Alignment.BottomStart).padding(10.dp), style = TextStyle(fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold))
    }
}

// ───────────────────────────── Sleep ─────────────────────────────

@Composable
fun SleepScreen(d: BrightData, a: BrightActions) = BrightPage(d, a) {
    item {
        Row {
            BCard(Modifier.weight(1f), padding = 14.dp) {
                BLabel("Sleep score")
                BValue(if (d.sleepMinutes > 0) d.sleepScore.toString() else "--")
                WeekLine(d.weekSleep.map { it.copy(value = if (it.value > 0) sleepScore(emptyList(), it.value).toLong() else 0) }, null, Bright.BlueDeep, Modifier.padding(vertical = 6.dp))
                if (d.sleepMinutes > 0) scoreLabel(d.sleepScore).let { BChip(it.first, it.second) }
            }
            Gap(8.dp)
            BCard(Modifier.weight(1f), padding = 14.dp) {
                BLabel("Sleep duration")
                BValue(if (d.sleepMinutes > 0) hm(d.sleepMinutes) else "--")
                WeekLine(d.weekSleep, 480f, Color(0xFF2E9D57), Modifier.padding(vertical = 6.dp), warnBelowGoal = true)
                if (d.sleepMinutes >= 420) BChip("Goal met", ChipKind.Good) else BChip("Goal not met", ChipKind.Warn)
            }
        }
    }
    item {
        BCard {
            Text(
                "Sleep",
                Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, Bright.Track, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                style = TextStyle(fontSize = 11.sp, color = Bright.Ink2, fontWeight = FontWeight.SemiBold),
            )
            Spacer(Modifier.height(10.dp))
            val score = d.sleepScore
            Text(
                when {
                    d.sleepMinutes <= 0 -> "No night recorded yet"
                    score >= 85 -> "A great night's sleep"
                    score >= 70 -> "A good night's sleep"
                    score >= 50 -> "A fair night"
                    else -> "A short night"
                },
                style = TextStyle(fontSize = 22.sp, color = Bright.Ink),
            )
            Spacer(Modifier.height(4.dp))
            Text(sleepInsight(d), style = TextStyle(fontSize = 13.sp, color = Bright.Ink2))
            if (d.sleepMinutes > 0) {
                Spacer(Modifier.height(12.dp))
                SleepTiles(d)
            }
            if (d.sleep.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                BTile(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth()) {
                        BLabel("Total awake · ${hm(d.sleep.filter { it.stage == 0 }.sumOf { it.minutes })}", Modifier.weight(1f))
                        Text(if (d.sleepFromWatch) "From watch" else "Health Connect", style = TextStyle(fontSize = 11.sp, color = Bright.Ink3))
                    }
                    Hypnogram(d.sleep, Modifier.fillMaxWidth())
                }
            }
        }
    }
    if (!d.connectedHealth) item { ConnectHealthCard(a) }
}

private fun sleepInsight(d: BrightData): String {
    if (d.sleepMinutes <= 0) return "Wear your watch to bed. PulseFit reads your night from the watch and from Health Connect."
    val deep = d.sleep.filter { it.stage == 2 }.sumOf { it.minutes }
    val rem = d.sleep.filter { it.stage == 3 }.sumOf { it.minutes }
    val avg = d.weekSleep.filter { it.value > 0 }.map { it.value }.average().takeIf { !it.isNaN() }?.toLong()
    return buildString {
        append("You slept ${hm(d.sleepMinutes)}")
        if (avg != null && avg > 0) append(if (d.sleepMinutes >= avg) ", above your weekly average of ${hm(avg)}" else ", below your weekly average of ${hm(avg)}")
        append(".")
        if (deep + rem > 0) append(" Deep + REM: ${hm(deep + rem)} — the restorative part of your night.")
    }
}

// ───────────────────────────── Health ─────────────────────────────

@Composable
fun HealthScreen(d: BrightData, a: BrightActions) = BrightPage(d, a) {
    item {
        BCard {
            BTitle("Health status")
            Spacer(Modifier.height(10.dp))
            val checks = listOfNotNull(
                d.heartRate?.let { it in 40..100 },
                d.restingHr?.let { it in 40..90 },
                d.spo2?.let { it >= 95.0 },
                d.sleepMinutes.takeIf { it > 0 }?.let { it >= 360 },
                d.steps.takeIf { it > 0 }?.let { it >= d.stepGoal / 2 },
            )
            BTile(Modifier.fillMaxWidth()) {
                BLabel("Vitals")
                BValue(if (checks.isEmpty()) "--" else "${checks.count { it }} of ${checks.size}")
                Spacer(Modifier.height(4.dp))
                if (checks.isNotEmpty()) {
                    if (checks.all { it }) BChip("In range", ChipKind.Good) else BChip("${checks.count { !it }} to watch", ChipKind.Warn)
                }
            }
        }
    }
    item {
        BCard {
            BTitle("Key metrics", action = if (d.watchConnected) "Measure" else null) { a.measureHr() }
            Spacer(Modifier.height(10.dp))
            Row {
                BTile(Modifier.weight(1f).height(170.dp), onClick = a.measureHr) {
                    BLabel("Heart rate")
                    BValue(d.heartRate?.toString() ?: "--", "bpm", size = 22)
                    HeartTrace(d.hrToday, Modifier.fillMaxWidth().weight(1f).padding(vertical = 6.dp))
                    when {
                        d.measuringHr -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp, color = Bright.Heart); Spacer(Modifier.width(6.dp))
                            Text("Measuring", style = TextStyle(fontSize = 11.sp, color = Bright.Ink2))
                        }
                        d.heartRate == null -> BChip("Tap to measure")
                        d.heartRate in 50..100 -> BChip(if (d.heartLive) "Live" else (d.heartRateAgo ?: "Normal"), ChipKind.Good)
                        else -> BChip(d.heartRateAgo ?: "Check", ChipKind.Warn)
                    }
                }
                Gap(8.dp)
                BTile(Modifier.weight(1f).height(170.dp)) {
                    BLabel("Steps")
                    BValue(d.steps.grouped(), size = 22)
                    Spark(d.weekSteps.map { it.value.toFloat() }, Bright.Blue, Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp))
                    val left = d.stepGoal - d.steps
                    if (left > 0) BChip("${left.grouped()} to goal") else BChip("Goal met", ChipKind.Good)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row {
                BTile(Modifier.weight(1f)) {
                    BLabel("Resting HR")
                    BValue(d.restingHr?.toString() ?: "--", "bpm", size = 22)
                    WeekLine(d.weekRestingHr, null, Color(0xFF2E9D57), Modifier.padding(vertical = 6.dp))
                    d.restingHr?.let { if (it in 40..90) BChip("In range", ChipKind.Good) else BChip("Out of range", ChipKind.Warn) }
                }
                Gap(8.dp)
                BTile(Modifier.weight(1f)) {
                    BLabel("Heart range today")
                    BValue(if (d.hrMin != null && d.hrMax != null) "${d.hrMin}–${d.hrMax}" else "--", "bpm", size = 22)
                    WeekLine(d.weekActive, d.activeGoal.toFloat(), Bright.Blue, Modifier.padding(vertical = 6.dp))
                    BChip("Active ${d.weekActive.sumOf { it.value }} min / wk")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row {
                BTile(Modifier.weight(1f)) {
                    BLabel("Blood oxygen (SpO2)")
                    BValue(d.spo2?.let { "%.0f".format(it) } ?: "--", "%", size = 22)
                    Spacer(Modifier.height(4.dp))
                    d.spo2?.let { if (it >= 95) BChip("In range", ChipKind.Good) else BChip("Low", ChipKind.Warn) }
                }
                Gap(8.dp)
                BTile(Modifier.weight(1f)) {
                    BLabel("Calories")
                    BValue(d.kcal.toString(), "kcal", size = 22)
                    Spacer(Modifier.height(4.dp))
                    BChip("${(d.kcal * 100 / d.kcalGoal.coerceAtLeast(1))}% of goal")
                }
            }
        }
    }
    if (!d.connectedHealth) item { ConnectHealthCard(a) }
}
