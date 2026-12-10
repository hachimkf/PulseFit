package com.pulsefit.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsefit.app.health.DayValue
import com.pulsefit.app.watch.SleepSegment

/** Light "health dashboard" look: airy blue-tinted canvas, white cards, pastel stat pills. */
object Bright {
    /** Follows the phone's dark theme (set from PulseFitTheme). Reading it in composition recomposes on change. */
    private val darkState = androidx.compose.runtime.mutableStateOf(false)
    var dark: Boolean
        get() = darkState.value
        set(v) { darkState.value = v }
    private fun c(light: Long, night: Long) = if (dark) Color(night) else Color(light)

    val CanvasTop get() = c(0xFFE6EEFB, 0xFF101318)
    val CanvasBottom get() = c(0xFFF4F6FB, 0xFF0B0D10)
    val Card get() = c(0xFFFFFFFF, 0xFF1B1E24)
    val Tile get() = c(0xFFF0F3F9, 0xFF242830)
    val Ink get() = c(0xFF1B1C1F, 0xFFE8EAF0)
    val Ink2 get() = c(0xFF44474F, 0xFFC2C6D0)
    val Ink3 get() = c(0xFF74777F, 0xFF8E929C)
    val Blue get() = c(0xFF2F6FED, 0xFF7FA8F5)
    val BlueDeep get() = c(0xFF0B57D0, 0xFFA8C7FA)
    val BlueSoft get() = c(0xFFD3E3FD, 0xFF1F3760)
    val OnBlueSoft get() = c(0xFF0B3C8C, 0xFFD3E3FD)
    val Track get() = c(0xFFDCE3F1, 0xFF2C313A)
    val Mint get() = c(0xFF8DEFD7, 0xFF1D4A40)
    val MintInk get() = c(0xFF00513F, 0xFF8DEFD7)
    val Green get() = c(0xFFB2E8A8, 0xFF22442A)
    val GreenInk get() = c(0xFF0F5223, 0xFFB2E8A8)
    val Lilac get() = c(0xFFDCCBFF, 0xFF372B57)
    val LilacInk get() = c(0xFF3D2A7A, 0xFFDCCBFF)
    val Amber get() = c(0xFFFFE7A3, 0xFF4A3D14)
    val AmberInk get() = c(0xFF5C4300, 0xFFFFE7A3)
    val Good get() = c(0xFFC7EDCF, 0xFF22442A)
    val GoodInk get() = c(0xFF0F5223, 0xFFC7EDCF)
    val Heart = Color(0xFFE0315B)
    val StageAwake = Color(0xFFE0457B)
    val StageRem = Color(0xFF8AB4F8)
    val StageLight = Color(0xFF4C8DF6)
    val StageDeep get() = c(0xFF1B4DB1, 0xFF3A6FD8)

    fun stageColor(stage: Int) = when (stage) { 0 -> StageAwake; 3 -> StageRem; 2 -> StageDeep; else -> StageLight }
    fun stageName(stage: Int) = when (stage) { 0 -> "Awake"; 3 -> "REM"; 2 -> "Deep"; else -> "Light" }
}

private val CardShape = RoundedCornerShape(28.dp)
private val TileShape = RoundedCornerShape(20.dp)

@Composable
fun BrightCanvas(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Bright.CanvasTop, 0.45f to Bright.CanvasBottom)),
        content = content,
    )
}

/** Top bar: watch battery chip · title · avatar, like a health app header. */
@Composable
fun BrightTopBar(
    title: String,
    battery: Int?,
    connected: Boolean,
    initials: String,
    onWatch: () -> Unit,
    onAvatar: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Bright.Card).clickable(onClick = onWatch)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (connected) Color(0xFF1E9E4A) else Bright.Ink3))
            Spacer(Modifier.width(5.dp))
            Icon(Icons.Filled.Watch, null, tint = Bright.Ink2, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
            Text(if (connected && battery != null) "$battery%" else if (connected) "On" else "Off", style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Bright.Ink))
        }
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = TextStyle(fontSize = 21.sp, color = Bright.Ink, fontWeight = FontWeight.Normal, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        )
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFFFFC7A8), Color(0xFFE88A6B))))
                .clickable(onClick = onAvatar),
            contentAlignment = Alignment.Center,
        ) { Text(initials, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)) }
    }
}

@Composable
fun BCard(modifier: Modifier = Modifier, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(CardShape).background(Bright.Card).padding(padding), content = content)
}

@Composable
fun BTile(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(TileShape).background(Bright.Tile)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(14.dp),
        content = content,
    )
}

@Composable
fun BTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = TextStyle(fontSize = 20.sp, color = Bright.Ink, fontWeight = FontWeight.Medium))
        if (action != null) Text(
            action,
            Modifier.clip(RoundedCornerShape(50)).clickable { onAction?.invoke() }.padding(6.dp),
            style = TextStyle(fontSize = 13.sp, color = Bright.BlueDeep, fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
fun BLabel(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = TextStyle(fontSize = 13.sp, color = Bright.Ink2, fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
fun BValue(text: String, unit: String? = null, size: Int = 26) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(text, style = TextStyle(fontSize = size.sp, color = Bright.Ink, fontWeight = FontWeight.Normal))
        if (unit != null) Text(" $unit", Modifier.padding(bottom = 3.dp), style = TextStyle(fontSize = (size * 0.62f).sp, color = Bright.Ink, fontWeight = FontWeight.Normal))
    }
}

enum class ChipKind { Info, Good, Warn }

@Composable
fun BChip(text: String, kind: ChipKind = ChipKind.Info) {
    val (bg, fg) = when (kind) {
        ChipKind.Info -> Bright.BlueSoft to Bright.BlueDeep
        ChipKind.Good -> Bright.Good to Bright.GoodInk
        ChipKind.Warn -> Bright.Amber to Bright.AmberInk
    }
    Text(
        text,
        Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
        style = TextStyle(fontSize = 11.sp, color = fg, fontWeight = FontWeight.SemiBold),
    )
}

/** Tonal pill button ("+ Log", "Start"). */
@Composable
fun BPillButton(text: String, icon: ImageVector?, modifier: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(50))
            .background(if (filled) Bright.BlueDeep else Bright.BlueSoft)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val fg = if (filled) Color.White else Bright.OnBlueSoft
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = TextStyle(fontSize = 14.sp, color = fg, fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

/** Pastel stat pill with a soft progress fill, as in the Today header. */
@Composable
fun StatPill(icon: ImageVector, label: String, value: String, bg: Color, ink: Color, progress: Float, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700), label = "pill")
    Box(
        modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(18.dp)).background(bg.copy(alpha = 0.45f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Box(Modifier.fillMaxWidth(p.coerceAtLeast(0.001f)).height(58.dp).background(bg))
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = ink, modifier = Modifier.size(17.dp))
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(label, style = TextStyle(fontSize = 11.sp, color = ink, fontWeight = FontWeight.Medium), maxLines = 1)
                Text(value, style = TextStyle(fontSize = 19.sp, color = ink, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Big progress donut with a centred value and an optional "+N" badge. */
@Composable
fun DonutRing(progress: Float, top: String, center: String, bottom: String, badge: String?, modifier: Modifier = Modifier) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(900), label = "donut")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.17f
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(Bright.Track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            if (p > 0f) drawArc(
                Brush.sweepGradient(listOf(Color(0xFF5B8CFF), Bright.BlueDeep, Color(0xFF5B8CFF))),
                -90f, 360f * p, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(top, style = TextStyle(fontSize = 11.sp, color = Bright.Ink2, fontWeight = FontWeight.Medium))
            Text(center, style = TextStyle(fontSize = 30.sp, color = Bright.Ink, fontWeight = FontWeight.Medium))
            Text(bottom, style = TextStyle(fontSize = 11.sp, color = Bright.BlueDeep, fontWeight = FontWeight.Medium))
        }
        if (badge != null) Text(
            badge,
            Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(50)).background(Bright.BlueDeep)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            style = TextStyle(fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold),
        )
    }
}

/** Weekly dotted line: one dot per day, a dashed goal line, M T W … labels. Zero days are skipped. */
@Composable
fun WeekLine(values: List<DayValue>, goal: Float?, color: Color, modifier: Modifier = Modifier, warnBelowGoal: Boolean = false) {
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(46.dp)) {
            val present = values.map { it.value.toFloat() }.filter { it > 0 }
            val hi = maxOf(present.maxOrNull() ?: 1f, goal ?: 0f) * 1.08f
            val lo = minOf(present.minOrNull() ?: 0f, goal ?: Float.MAX_VALUE) * 0.85f
            fun y(v: Float) = size.height - (v - lo) / (hi - lo).coerceAtLeast(1f) * size.height
            val step = size.width / (values.size - 1).coerceAtLeast(1)
            if (goal != null) drawLine(
                Bright.Ink3.copy(alpha = 0.6f), Offset(0f, y(goal)), Offset(size.width, y(goal)), 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)),
            )
            var prev: Offset? = null
            values.forEachIndexed { i, d ->
                if (d.value <= 0) { prev = null; return@forEachIndexed }
                val pt = Offset(i * step, y(d.value.toFloat()))
                prev?.let { drawLine(color, it, pt, 5f, cap = StrokeCap.Round) }
                prev = pt
            }
            values.forEachIndexed { i, d ->
                if (d.value <= 0) return@forEachIndexed
                val c = if (warnBelowGoal && goal != null && d.value < goal) Color(0xFFE3A008) else color
                drawCircle(c, if (d.isToday) 9f else 7f, Offset(i * step, y(d.value.toFloat())))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            values.forEach {
                Text(it.label.take(1), style = TextStyle(fontSize = 10.sp, color = if (it.isToday) Bright.Ink else Bright.Ink3, fontWeight = if (it.isToday) FontWeight.Bold else FontWeight.Normal))
            }
        }
    }
}

/** Today's heart-rate trace; samples above [high] are drawn in red. */
@Composable
fun HeartTrace(points: List<com.pulsefit.app.health.HrPoint>, modifier: Modifier = Modifier, high: Int = 100) {
    Canvas(modifier) {
        if (points.size < 2) {
            drawLine(Bright.Track, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 3f)
            return@Canvas
        }
        val hi = (points.maxOf { it.bpm } + 5).toFloat()
        val lo = (points.minOf { it.bpm } - 5).toFloat()
        val t0 = points.first().hour
        val t1 = maxOf(points.last().hour, t0 + 0.5f)
        fun pt(p: com.pulsefit.app.health.HrPoint) = Offset((p.hour - t0) / (t1 - t0) * size.width, size.height - (p.bpm - lo) / (hi - lo) * size.height)
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            if (b.hour - a.hour > 1f) continue // gap: watch was off
            drawLine(if (b.bpm > high) Color(0xFFE53935) else Color(0xFF2E9D57), pt(a), pt(b), 3.5f, cap = StrokeCap.Round)
        }
    }
}

/** Sleep-stage timeline (hypnogram) with one lane per stage. */
@Composable
fun Hypnogram(segments: List<SleepSegment>, modifier: Modifier = Modifier) {
    val lanes = listOf(0, 3, 1, 2) // Awake, REM, Light, Deep — top to bottom
    Column(modifier) {
        val start = segments.minOfOrNull { it.start }
        val end = segments.maxOfOrNull { it.end }
        lanes.forEach { stage ->
            val total = segments.filter { it.stage == stage }.sumOf { it.minutes }
            Text(
                "${Bright.stageName(stage)} · ${hm(total)}",
                style = TextStyle(fontSize = 12.sp, color = Bright.Ink2, fontWeight = FontWeight.Medium),
                modifier = Modifier.padding(top = 6.dp, bottom = 3.dp),
            )
            Canvas(Modifier.fillMaxWidth().height(18.dp)) {
                drawRoundRect(Bright.Tile, cornerRadius = CornerRadius(9f, 9f))
                if (start == null || end == null) return@Canvas
                val span = java.time.Duration.between(start, end).toMinutes().coerceAtLeast(1).toFloat()
                segments.filter { it.stage == stage }.forEach { s ->
                    val x = java.time.Duration.between(start, s.start).toMinutes() / span * size.width
                    val w = (s.minutes / span * size.width).coerceAtLeast(3f)
                    drawRoundRect(Bright.stageColor(stage), Offset(x, 0f), Size(w, size.height), CornerRadius(7f, 7f))
                }
            }
        }
        if (start != null && end != null) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            val f = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
            Text(start.format(f), Modifier.weight(1f), style = TextStyle(fontSize = 10.sp, color = Bright.Ink3))
            Text(end.format(f), style = TextStyle(fontSize = 10.sp, color = Bright.Ink3))
        }
    }
}

/** Smooth area sparkline for small metric tiles. */
@Composable
fun Spark(values: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val v = values.filter { it > 0 }
        if (v.size < 2) { drawLine(Bright.Track, Offset(0f, size.height * 0.6f), Offset(size.width, size.height * 0.6f), 3f); return@Canvas }
        val hi = v.max(); val lo = v.min()
        val step = size.width / (v.size - 1)
        val path = Path()
        v.forEachIndexed { i, x ->
            val pt = Offset(i * step, size.height - (x - lo) / (hi - lo).coerceAtLeast(1f) * size.height * 0.9f - 2f)
            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }
        drawPath(path, color, style = Stroke(4f, cap = StrokeCap.Round))
    }
}

@Composable
fun RowScope.Gap(w: Dp = 10.dp) = Spacer(Modifier.width(w))

fun hm(minutes: Long): String = if (minutes <= 0) "0m" else if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${"%02d".format(minutes % 60)}m"

/**
 * PulseFit's sleep score (0–100): duration vs. 8 h (up to 70), deep+REM share (up to 20),
 * little time awake (up to 10). Without stage data, duration alone scales to 90.
 */
fun sleepScore(segments: List<SleepSegment>, totalMinutes: Long): Int {
    if (totalMinutes <= 0) return 0
    val asleep = segments.filter { it.stage != 0 }.sumOf { it.minutes }.takeIf { it > 0 } ?: totalMinutes
    val durationPart = (asleep / 480f).coerceAtMost(1f)
    if (segments.isEmpty()) return (durationPart * 90).toInt()
    val restorative = segments.filter { it.stage == 2 || it.stage == 3 }.sumOf { it.minutes } / asleep.toFloat()
    val awake = segments.filter { it.stage == 0 }.sumOf { it.minutes } / totalMinutes.toFloat()
    return (durationPart * 70 + (restorative / 0.4f).coerceAtMost(1f) * 20 + (1f - awake * 4).coerceIn(0f, 1f) * 10).toInt()
}

fun scoreLabel(score: Int): Pair<String, ChipKind> = when {
    score >= 85 -> "Excellent" to ChipKind.Good
    score >= 70 -> "Good" to ChipKind.Info
    score >= 50 -> "Fair" to ChipKind.Warn
    else -> "Poor" to ChipKind.Warn
}
