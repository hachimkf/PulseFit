package com.pulsefit.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsefit.app.ble.ConnectionState
import com.pulsefit.app.ble.WatchState
import com.pulsefit.app.data.UserProfile
import java.time.Duration
import java.time.Instant
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    health: HealthUiState,
    watch: WatchState,
    profile: UserProfile,
    unreadNotifications: Boolean,
    onRefresh: () -> Unit,
    onConnectHealth: () -> Unit,
    onOpenWatch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    val m = LocalMetricColors.current
    val s = health.snapshot
    val watchHrLive = watch.connection == ConnectionState.Connected && watch.heartRateBpm != null &&
        System.currentTimeMillis() - (watch.heartRateAt ?: 0) < 60_000
    val hr = if (watchHrLive) watch.heartRateBpm else s.heartRateBpm

    PullToRefreshBox(isRefreshing = health.loading && !health.firstLoad, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = ScreenPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        ) {
            // Header
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(profile.name, onOpenProfile, size = 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(greeting(), style = MaterialTheme.typography.labelLarge, color = Palette.TextSecondary)
                        Text(
                            profile.name.ifBlank { "PulseFit" },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GlassIconButton(Icons.Filled.Notifications, "Notifications", onOpenNotifications, badge = unreadNotifications)
                }
            }

            item { WatchChip(watch, onOpenWatch) }

            item {
                Text(
                    buildAnnotatedString {
                        append("Real-time\n")
                        withStyle(SpanStyle(color = Palette.TextSecondary)) { append("health, ") }
                        append("today")
                    },
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 38.sp, lineHeight = 42.sp),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                )
            }

            // Glow tiles
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlowMetricTile(
                        "Heart rate", hr?.toString() ?: "--", "bpm", Icons.Filled.Favorite,
                        glow = m.heart, second = Color(0xFF2B6E5E),
                        caption = if (watchHrLive) "Live from watch" else s.heartRateAt?.let { ago(it) } ?: "No reading",
                        live = watchHrLive, modifier = Modifier.weight(1f),
                    )
                    GlowMetricTile(
                        "Blood oxygen", s.spo2Percent?.let { "%.0f".format(it) } ?: "--", "%", Icons.Filled.WaterDrop,
                        glow = m.oxygen, second = Color(0xFF6A2AD8),
                        caption = if (s.spo2Percent == null) "No reading" else "Latest",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlowMetricTile(
                        "Steps", s.steps.grouped(), "", Icons.AutoMirrored.Filled.DirectionsWalk,
                        glow = Color(0xFFFF7A2E), second = Color(0xFF7A1E1E),
                        caption = "${(s.steps * 100 / profile.stepGoal.coerceAtLeast(1))}% of goal",
                        modifier = Modifier.weight(1f),
                    )
                    GlowMetricTile(
                        "Sleep", s.sleepMinutes?.let { "${it / 60}h ${it % 60}" } ?: "--", if (s.sleepMinutes != null) "m" else "",
                        Icons.Filled.Bedtime,
                        glow = m.sleep, second = Color(0xFFC03A8A),
                        caption = if (s.sleepMinutes == null) "Not recorded" else "Last night",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (!health.connected) item { ConnectHealthCard(health, onConnectHealth) }

            if (health.firstLoad) {
                item {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            } else {
                item { SectionLabel("Live widgets") { if (!health.connected) SourcePill("Sample", Palette.TextSecondary) } }
                item {
                    HeartRangeWidget(
                        min = s.hrMin ?: if (!health.connected) 54 else null,
                        avg = s.hrAvg ?: if (!health.connected) 76 else s.heartRateBpm,
                        max = s.hrMax ?: if (!health.connected) 132 else null,
                        current = hr,
                        live = watchHrLive,
                        ago = s.heartRateAt?.let { ago(it) },
                    )
                }
                item { StepsCapsuleWidget(s.steps, profile.stepGoal, s.distanceKm) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OxygenGaugeWidget(s.spo2Percent, null, Modifier.weight(1f))
                        CaloriesBarsWidget(s.activeKcal, profile.calorieGoal, Modifier.weight(1f))
                    }
                }
                item {
                    val avg = health.week.map { it.value }.average().toLong()
                    WeekCapsuleWidget(
                        title = "Steps · 7 days",
                        days = health.week,
                        goal = profile.stepGoal.toLong(),
                        color = m.active,
                        headline = "${avg.grouped()} avg",
                        sub = "${health.week.count { it.value >= profile.stepGoal }}/7 goals",
                    )
                }
            }

            if (health.message != null) {
                item { Text(health.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun GlowMetricTile(
    label: String,
    value: String,
    unit: String,
    icon: ImageVector,
    glow: Color,
    second: Color,
    caption: String,
    modifier: Modifier = Modifier,
    live: Boolean = false,
) {
    GlowTile(glow = glow, secondGlow = second, modifier = modifier.height(158.dp)) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.92f), modifier = Modifier.weight(1f))
                if (live) PulsingDot(Color.White, 7.dp) else Icon(icon, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(
                buildAnnotatedString {
                    append(value)
                    if (unit.isNotEmpty()) withStyle(SpanStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium)) { append(" $unit") }
                },
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp),
                color = Color.White,
                maxLines = 1,
            )
            Text(caption, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
        }
    }
}

@Composable
private fun WatchChip(watch: WatchState, onClick: () -> Unit) {
    val m = LocalMetricColors.current
    val connected = watch.connection == ConnectionState.Connected
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f))), shape)
            .clickable(onClick = onClick)
            .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).background(Color.White.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Watch, null, tint = Color.White, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            watch.name ?: "Pair a watch",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(10.dp))
        when {
            connected -> {
                PulsingDot(m.battery, 7.dp)
                Spacer(Modifier.width(6.dp))
                Text(watch.batteryPercent?.let { "$it%" } ?: "On", style = MaterialTheme.typography.labelLarge, color = m.battery)
            }
            watch.connection == ConnectionState.Disconnected ->
                Text(if (watch.address != null) "Offline" else "Add", style = MaterialTheme.typography.labelLarge, color = Palette.TextSecondary)
            else -> Text("Linking…", style = MaterialTheme.typography.labelLarge, color = Palette.TextSecondary)
        }
    }
}

@Composable
private fun ConnectHealthCard(health: HealthUiState, onConnect: () -> Unit) {
    GlowTile(glow = Color(0xFF14B8A6), secondGlow = Color(0xFF1E3A8A), modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.HealthAndSafety, null, tint = Color.White)
                Spacer(Modifier.width(10.dp))
                Text("Show your real numbers", style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    health.needsUpdate -> "Health Connect needs an update first."
                    !health.available -> "Install Health Connect to see data your watch app syncs."
                    else -> "These are samples. Connect Health Connect for steps, sleep and heart rate from your watch app."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(12.dp))
            GlassButton(onClick = onConnect, height = 44.dp) {
                Text(
                    when {
                        health.needsUpdate -> "Update Health Connect"
                        !health.available -> "Get Health Connect"
                        else -> "Connect"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
fun Avatar(name: String, onClick: () -> Unit, size: androidx.compose.ui.unit.Dp = 44.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFFFF5A5F), Color(0xFF8C7BFF))))
            .border(1.5.dp, Color.White.copy(alpha = 0.3f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString()
        if (initial != null) {
            Text(initial, style = MaterialTheme.typography.titleMedium, color = Color.White)
        } else {
            Icon(Icons.Filled.Person, contentDescription = "Profile", tint = Color.White)
        }
    }
}

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

fun ago(instant: Instant): String {
    val mins = Duration.between(instant, Instant.now()).toMinutes()
    return when {
        mins < 1 -> "Just now"
        mins < 60 -> "$mins min ago"
        mins < 24 * 60 -> "${mins / 60} h ago"
        else -> "${mins / (24 * 60)} d ago"
    }
}
