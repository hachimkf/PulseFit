package com.pulsefit.app.ui

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.pulsefit.app.R
import com.pulsefit.app.ble.ConnectionState
import com.pulsefit.app.ble.WatchManager
import com.pulsefit.app.sport.SportType
import com.pulsefit.app.sport.WorkoutTracker
import com.pulsefit.app.watch.MoYoungStack
import com.pulsefit.app.watch.FaceStore

/** Watch pages reachable from the Devices tab. */
enum class WatchFeature(val title: String) { Measure("Health measurements"), Controls("Controls"), Alarms("Smart alarms"), Settings("Watch settings") }

class TabNav(
    val fitness: () -> Unit,
    val sleep: () -> Unit,
    val insights: () -> Unit,
    val pair: () -> Unit,
    val faces: () -> Unit,
    val notifications: () -> Unit,
    val feature: (WatchFeature) -> Unit,
    val profile: () -> Unit,
)

/** Space the list leaves under the pinned header. */
@Composable
private fun TopGap() = Spacer(Modifier.statusBarsPadding().height(TabHeaderHeight))

private val Orange = Color(0xFFFF7A1A)
/** Text drawn over the bright sport photos stays dark in both themes. */
private val OnPhoto = Color(0xFF1B1C1F)

// ─────────────────────────────── Health ───────────────────────────────

@Composable
fun HealthHome(d: BrightData, a: BrightActions, nav: TabNav) {
    val heart = Color(0xFFE0315B); val sleepC = Color(0xFF7C5CF2); val o2 = Color(0xFF00A3BF)
    val stepsC = Color(0xFF1E8E3E); val distC = Color(0xFF2F6FED); val ins = Color(0xFFF29900)
    LazyColumn(
        Modifier.fillMaxSize().background(Bright.CanvasBottom),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 176.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { TopGap() }
        if (!d.connectedHealth) item { ConnectHealthCard(a) }
        item { RingsCard(d, nav.fitness) }
        item {
            TileRow(
                { Tile("Heart rate", Icons.Filled.Favorite, heart, d.heartRate?.toString() ?: "--", "bpm", d.heartRateAgo ?: "Measure on watch", nav.insights) {
                    DayBars(d.hrToday.map { it.hour to it.bpm.toFloat() }, heart, Modifier.fillMaxSize(), labels = false)
                } },
                { Tile("Sleep", Icons.Filled.Bedtime, sleepC, if (d.sleepMinutes > 0) hm(d.sleepMinutes) else "--", null, if (d.sleepMinutes > 0) "Last night" else "No sleep yet", nav.sleep) {
                    if (d.sleep.isNotEmpty()) SleepStrip(d.sleep, Modifier.fillMaxSize()) else EmptyBar()
                } },
            )
        }
        item {
            TileRow(
                { Tile("Steps", Icons.AutoMirrored.Filled.DirectionsWalk, stepsC, "%,d".format(d.steps), null, "of %,d".format(d.stepGoal), nav.fitness) {
                    WeekBars(d.weekSteps.map { it.value.toFloat() }, stepsC, Modifier.fillMaxSize())
                } },
                { Tile("Blood oxygen", Icons.Filled.WaterDrop, o2, d.spo2?.let { "%.0f".format(it) } ?: "--", "%", if (d.spo2 != null) "Latest" else "Not measured", nav.insights) {
                    MiniRing((d.spo2?.toFloat() ?: 0f) / 100f, o2, Modifier.fillMaxSize())
                } },
            )
        }
        item {
            TileRow(
                { Tile("Distance", Icons.Filled.Route, distC, "%.1f".format(d.distanceKm), "km", "Today", nav.fitness) {
                    MiniRing((d.distanceKm / 8.0).toFloat(), distC, Modifier.fillMaxSize())
                } },
                { Tile("Insights", Icons.Filled.AutoAwesome, ins, d.restingHr?.toString() ?: "--", "bpm", "Resting heart rate", nav.insights) {
                    InsightsArt(ins, Modifier.fillMaxSize())
                } },
            )
        }
    }
}

@Composable
private fun TileRow(left: @Composable () -> Unit, right: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) { left() }
        Box(Modifier.weight(1f)) { right() }
    }
}

/** Square tile: icon chip + title on top, a small graphic, then a big number. */
@Composable
private fun Tile(
    title: String, icon: ImageVector, color: Color, value: String, unit: String?, caption: String, onClick: () -> Unit,
    graphic: @Composable BoxScope.() -> Unit,
) {
    val wash = if (Bright.dark) 0.16f else 0.09f
    Column(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp))
            .background(Bright.Card)
            .background(Brush.linearGradient(listOf(color.copy(alpha = wash), Color.Transparent), start = Offset.Zero, end = Offset(600f, 600f)))
            .clickable(onClick = onClick).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(color.copy(alpha = if (Bright.dark) 0.3f else 0.15f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = color, modifier = Modifier.size(17.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(title, Modifier.weight(1f), style = PxType.Label.copy(color = Bright.Ink, fontWeight = FontWeight.SemiBold), maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = 10.dp), content = graphic)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = PxType.Display.copy(fontSize = 28.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold))
            if (unit != null) Text(" $unit", Modifier.padding(bottom = 3.dp), style = PxType.Sub)
        }
        Text(caption, style = PxType.Small, maxLines = 1)
    }
}

@Composable
private fun MiniRing(p: Float, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val d = size.minDimension; val w = d * 0.14f
        val tl = Offset(size.width - d + w / 2, w / 2); val sz = Size(d - w, d - w)
        drawArc(color.copy(alpha = 0.16f), 0f, 360f, false, tl, sz, style = Stroke(w))
        if (p > 0f) drawArc(color, -90f, 360f * p.coerceIn(0f, 1f), false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable
private fun WeekBars(values: List<Float>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        if (values.isEmpty()) return@Canvas
        val max = values.max().takeIf { it > 0 } ?: 1f
        val bw = size.width / values.size
        values.forEachIndexed { i, v ->
            val h = (0.08f + 0.92f * v / max) * size.height
            drawRoundRect(
                if (i == values.lastIndex) color else color.copy(alpha = 0.3f),
                Offset(i * bw + bw * 0.18f, size.height - h), Size(bw * 0.64f, h), androidx.compose.ui.geometry.CornerRadius(bw * 0.32f),
            )
        }
    }
}

@Composable
private fun RingsCard(d: BrightData, onClick: () -> Unit) {
    PxCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val kcalP = d.kcal.toFloat() / d.kcalGoal.coerceAtLeast(1)
            val stepP = d.steps.toFloat() / d.stepGoal.coerceAtLeast(1)
            val minP = d.activeMin.toFloat() / d.activeGoal.coerceAtLeast(1)
            ActivityRings(listOf(kcalP to Orange, stepP to Color(0xFF34A853), minP to Color(0xFF4285F4)), Modifier.size(128.dp))
            Spacer(Modifier.width(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RingLegend(Orange, d.kcal.toString(), "/${d.kcalGoal} kcal", "Calories")
                RingLegend(Color(0xFF34A853), "%,d".format(d.steps), "/${"%,d".format(d.stepGoal)} steps", "Steps")
                RingLegend(Color(0xFF4285F4), d.activeMin.toString(), "/${d.activeGoal} min", "Workout duration")
            }
        }
    }
}

@Composable
fun ActivityRings(rings: List<Pair<Float, Color>>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.minDimension * 0.105f
        rings.forEachIndexed { i, (p, c) ->
            val inset = w / 2 + i * (w + 5.dp.toPx())
            val tl = Offset(inset, inset); val sz = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(c.copy(alpha = 0.16f), 0f, 360f, false, tl, sz, style = Stroke(w))
            drawArc(c, -90f, 360f * p.coerceIn(0f, 1f).coerceAtLeast(0.01f), false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun RingLegend(color: Color, value: String, goal: String, label: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 9.dp).size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, style = PxType.Title.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold))
                Text(" $goal", Modifier.padding(bottom = 3.dp), style = PxType.Small)
            }
            Text(label, style = PxType.Small)
        }
    }
}

/** Compact sleep stages: one row, deep = tall dark bar, awake = short pink bar. */
@Composable
private fun SleepStrip(segs: List<com.pulsefit.app.watch.SleepSegment>, modifier: Modifier) {
    Canvas(modifier.padding(vertical = 4.dp)) {
        val total = segs.sumOf { it.minutes }.coerceAtLeast(1).toFloat()
        var x = 0f
        segs.forEach { sg ->
            val w = size.width * sg.minutes / total
            val (c, f) = when (sg.stage) { 0 -> Bright.StageAwake to 0.35f; 3 -> Bright.StageRem to 0.6f; 1 -> Bright.StageLight to 0.8f; else -> Bright.StageDeep to 1f }
            val h = size.height * f
            drawRoundRect(c, Offset(x + 1f, size.height - h), Size((w - 2f).coerceAtLeast(1f), h), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
            x += w
        }

    }
}

@Composable
private fun EmptyBar() = Box(Modifier.fillMaxSize().padding(vertical = 14.dp).clip(RoundedCornerShape(8.dp)).background(Bright.Tile))

/** A 24-hour strip of bars (hour → value), with "00:00 … 24:00" under it. */
@Composable
private fun DayBars(points: List<Pair<Float, Float>>, color: Color, modifier: Modifier, hours: Float = 24f, labels: Boolean = true) {
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val slots = 36
            val bw = size.width / slots
            val max = points.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1f
            for (i in 0 until slots) {
                val from = i * hours / slots; val to = (i + 1) * hours / slots
                val v = points.filter { it.first >= from && it.first < to }.maxOfOrNull { it.second }
                val h = if (v != null) (0.25f + 0.75f * v / max) * size.height else 3.dp.toPx()
                drawRoundRect(
                    if (v != null) color else Bright.Track, Offset(i * bw + bw * 0.2f, size.height - h), Size(bw * 0.6f, h),
                    androidx.compose.ui.geometry.CornerRadius(bw * 0.3f),
                )
            }
        }
        if (labels) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text("00:00", style = PxType.Small.copy(fontSize = 10.sp)); Spacer(Modifier.weight(1f)); Text("24:00", style = PxType.Small.copy(fontSize = 10.sp))
        }
    }
}

// ─────────────────────────────── Sport ───────────────────────────────

private enum class HeroSport(val label: String, val type: SportType, val sky: Color, val land: Color, val icon: ImageVector) {
    Running("Outdoor running", SportType.Run, Color(0xFFFFD2B0), Color(0xFFE8641B), Icons.AutoMirrored.Filled.DirectionsRun),
    Cycling("Outdoor cycling", SportType.Cycle, Color(0xFFBFDBFF), Color(0xFF2F6FED), Icons.AutoMirrored.Filled.DirectionsBike),
    Walking("Walking", SportType.Walk, Color(0xFFC8EBC9), Color(0xFF1E8E3E), Icons.AutoMirrored.Filled.DirectionsWalk),
}

@Composable
fun SportHome(health: HealthUiState, onAllSports: () -> Unit) {
    val context = LocalContext.current
    val state by WorkoutTracker.state.collectAsState()
    var hero by rememberSaveable { mutableStateOf(HeroSport.entries.firstOrNull { it.type == state.type } ?: HeroSport.Running) }
    var message by remember { mutableStateOf<String?>(null) }
    val workouts = health.workouts.orEmpty()

    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val ok = ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (ok) WorkoutTracker.start(context, hero.type) else message = "Location is needed to measure distance and pace."
    }
    fun begin() {
        message = null
        WorkoutTracker.selectType(hero.type)
        val needed = WorkoutTracker.requiredPermissions(hero.type).filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isEmpty()) WorkoutTracker.start(context, hero.type) else perms.launch(needed.toTypedArray())
    }

    val mine = workouts.filter { com.pulsefit.app.health.HealthConnectManager.exerciseName(it.type).equals(hero.type.label, true) || it.type == hero.type.exerciseType }
    val totalMin = mine.sumOf { it.duration.toMinutes() }

    Column(Modifier.fillMaxSize().background(Bright.CanvasBottom).verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().aspectRatio(1080f / 1380f)) {
            Crossfade(hero, label = "hero") { h ->
                SportHeroArt(h.icon, h.sky, h.land, Modifier.fillMaxSize())
            }
            // Melt the photo into the page.
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(180.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Bright.CanvasBottom))))
            Column(Modifier.fillMaxWidth()) {
                TopGap()
                LazyRow(
                    Modifier.fadingEdges(16.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(HeroSport.entries.toList()) { h ->
                        val sel = h == hero
                        Text(
                            h.label,
                            Modifier.clip(RoundedCornerShape(50)).background(if (sel) Color.White else Color.White.copy(alpha = 0.45f))
                                .clickable { hero = h; WorkoutTracker.selectType(h.type) }.padding(horizontal = 14.dp, vertical = 8.dp),
                            style = PxType.Label.copy(color = if (sel) OnPhoto else OnPhoto.copy(alpha = 0.75f), fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium),
                        )
                    }
                }
                Column(Modifier.padding(start = 22.dp, top = 18.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(if (totalMin > 0) "$totalMin" else "--", style = PxType.Display.copy(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = OnPhoto))
                        Text(" min", Modifier.padding(bottom = 6.dp), style = PxType.Sub.copy(color = OnPhoto.copy(alpha = 0.75f)))
                    }
                    Text(
                        "Total time  ›",
                        Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.6f)).padding(horizontal = 10.dp, vertical = 4.dp),
                        style = PxType.Small.copy(color = OnPhoto.copy(alpha = 0.8f)),
                    )
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp),
            ) {
                SideButton(Icons.Filled.Tune, "All sports", onAllSports)
                Box(
                    Modifier.size(92.dp).shadow(16.dp, CircleShape, spotColor = Orange).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Color(0xFFFF9A3D), Orange))).clickable(onClick = ::begin),
                    contentAlignment = Alignment.Center,
                ) { Icon(hero.icon, "Start", tint = Color.White, modifier = Modifier.size(46.dp)) }
                SideButton(Icons.Filled.Flag, "Goal", onAllSports)
            }
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            message?.let { Text(it, style = PxType.Sub.copy(color = Color(0xFFB3261E))) }
            PxCard(onClick = onAllSports) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("More sports", style = PxType.Title.copy(fontSize = 17.sp))
                        Text("Hiking, strength training and yoga", style = PxType.Sub)
                        Spacer(Modifier.height(8.dp))
                        Text("Choose", style = PxType.Label.copy(color = Orange, fontWeight = FontWeight.SemiBold))
                    }
                    MoreSportsArt(Orange)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sport history", Modifier.weight(1f), style = PxType.Title.copy(fontSize = 17.sp))
                Text("All  ›", Modifier.clickable(onClick = onAllSports), style = PxType.Sub)
            }
            if (workouts.isEmpty()) Text("Your workouts appear here.", Modifier.padding(start = 4.dp), style = PxType.Sub)
            else PxGroup { workouts.take(8).forEach { WorkoutRow(it) } }
            Spacer(Modifier.height(176.dp))
        }
    }
}

@Composable
private fun SideButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(Bright.Card).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Bright.Ink, modifier = Modifier.size(24.dp)) }
}

// ─────────────────────────────── Devices ───────────────────────────────

/** The watch's own faces, slots 1–5 (shown with drawn stand-ins). */
private val NeoDials = listOf(1, 2, 3, 4, 5)

@Composable
fun DevicesHome(faceData: FaceData, nav: TabNav) {
    val watch by WatchManager.state.collectAsState()
    val face by FaceStore.selected.collectAsState()
    val custom by FaceStore.custom.collectAsState()
    val photo by FaceStore.photo.collectAsState()
    val connected = watch.connection == ConnectionState.Connected

    LazyColumn(
        Modifier.fillMaxSize().background(Bright.CanvasBottom),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 176.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { TopGap() }
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.size(170.dp).background(Brush.radialGradient(listOf(Orange.copy(alpha = if (Bright.dark) 0.22f else 0.2f), Color.Transparent)), CircleShape))
                    WatchFacePreview(face, faceData, 140.dp, custom = custom, photo = photo)
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(watch.name ?: "No watch", style = PxType.Title.copy(fontSize = 20.sp))
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (connected) Color(0xFF1E8E3E) else Bright.Ink3))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when (watch.connection) {
                                ConnectionState.Connected -> "Connected"
                                ConnectionState.Disconnected -> if (watch.address == null) "Not paired" else "Disconnected"
                                else -> "Connecting…"
                            },
                            style = PxType.Sub.copy(color = if (connected) Color(0xFF1E8E3E) else Bright.Ink3),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    watch.batteryPercent?.takeIf { connected }?.let { BatteryRing(it) }
                    if (!connected) PxButton(if (watch.address == null) "Pair" else "Reconnect", {
                        if (watch.address == null) nav.pair() else WatchManager.reconnectSaved(force = true)
                    }, style = PxButtonStyle.Tonal, height = 40.dp)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Dial center", Modifier.weight(1f), style = PxType.Title.copy(fontSize = 17.sp))
                Text("More  ›", Modifier.clickable(onClick = nav.faces), style = PxType.Sub)
            }
        }
        item {
            LazyRow(Modifier.fadingEdges(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                items(NeoDials) { slot ->
                    val sel = watch.faceSlot == slot
                    BuiltInFaceArt(
                        slot,
                        Modifier.size(84.dp).clip(CircleShape)
                            .border(if (sel) 3.dp else 0.dp, if (sel) Orange else Color.Transparent, CircleShape)
                            .clickable(enabled = connected) { MoYoungStack.showFace(slot) },
                    )
                }
                item {
                    Box(
                        Modifier.size(84.dp).clip(CircleShape).background(Bright.Card).border(1.dp, Bright.Track, CircleShape).clickable(onClick = nav.faces),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Add, "More faces", tint = Bright.Ink2) }
                }
            }
        }
        item {
            Text("Ready-made faces", Modifier.padding(start = 4.dp, top = 8.dp), style = PxType.Title.copy(fontSize = 17.sp))
        }
        item { ReadyFacesGrid(connected) }
        item {
            PxGroup {
                PxRow("Push notifications", "Choose which apps reach your watch", Icons.Filled.Notifications, Tone.Red, onClick = nav.notifications)
                PxRow("Health measurements", "Heart rate, blood oxygen, blood pressure", Icons.Filled.MonitorHeart, Tone.Pink, onClick = { nav.feature(WatchFeature.Measure) })
                PxRow("Smart alarms", "Alarms that ring on your wrist", Icons.Filled.Alarm, Tone.Amber, onClick = { nav.feature(WatchFeature.Alarms) })
                PxRow("Find watch, weather & music", "Controls between phone and watch", Icons.Filled.WatchLater, Tone.Teal, onClick = { nav.feature(WatchFeature.Controls) })
                PxRow("Do Not Disturb & display", "Raise to wake, units, screen time", Icons.Filled.DoNotDisturbOn, Tone.Violet, onClick = { nav.feature(WatchFeature.Settings) })
                PxRow("Search wearable device", "Pair or switch watches", Icons.Filled.Search, Tone.Blue, onClick = nav.pair)
            }
        }
        if (watch.address != null) item {
            PxButton("Remove this watch", { WatchManager.forget() }, Modifier.fillMaxWidth().padding(top = 8.dp), style = PxButtonStyle.Danger, height = 52.dp)
        }
    }
}

@Composable
private fun BatteryRing(percent: Int) {
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 4.dp.toPx()
            drawArc(Bright.Track, 0f, 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
            drawArc(if (percent <= 20) Color(0xFFD93025) else Color(0xFF1E8E3E), -90f, 3.6f * percent, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
        }
        Text("$percent%", style = PxType.Small.copy(fontSize = 11.sp, color = Bright.Ink))
    }
}

/** A single watch feature page (from the Devices list). */
@Composable
fun WatchFeaturePage(feature: WatchFeature, onBack: () -> Unit) {
    PxPage(feature.title, onBack) {
        item {
            when (feature) {
                WatchFeature.Measure -> MeasurementsGroup()
                WatchFeature.Controls -> ControlsGroup()
                WatchFeature.Alarms -> AlarmsGroup()
                WatchFeature.Settings -> SettingsGroup()
            }
        }
    }
}

/** Every sport, for the gear / goal buttons and "More sports". */
@Composable
fun AllSportsPage(health: HealthUiState, onWorkoutSaved: () -> Unit, onBack: () -> Unit) = SportsScreen(health, onWorkoutSaved, onBack)
