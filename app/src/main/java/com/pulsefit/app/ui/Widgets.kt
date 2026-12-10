package com.pulsefit.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsefit.app.health.DayValue
import com.pulsefit.app.sport.GeoPoint
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val springy = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow)

/** Small caps label + big number + unit, the widget header used everywhere. */
@Composable
fun WidgetHeader(
    label: String,
    value: String,
    unit: String = "",
    color: Color,
    trailing: String? = null,
    trailingColor: Color = Palette.TextSecondary,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = color)
            Text(
                buildAnnotatedString {
                    append(value)
                    if (unit.isNotEmpty()) withStyle(SpanStyle(fontSize = 15.sp, color = color, fontWeight = FontWeight.Bold)) { append(" $unit") }
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        if (trailing != null) Text(trailing.uppercase(), style = MaterialTheme.typography.labelMedium, color = trailingColor)
    }
}

/**
 * Glowing heart-rate range bar: min ↔ max track with a glowing heart pill at the latest value.
 */
@Composable
fun HeartRangeWidget(
    min: Int?, avg: Int?, max: Int?, current: Int?, live: Boolean, ago: String?,
    modifier: Modifier = Modifier,
) {
    val red = LocalMetricColors.current.heart
    val lo = (min ?: 50).coerceAtMost(current ?: 999)
    val hi = (max ?: 160).coerceAtLeast(current ?: 0)
    val scaleLo = 40f
    val scaleHi = max(200f, hi + 10f)
    PanelCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("DAILY AVG", style = MaterialTheme.typography.labelMedium, color = Palette.TextSecondary)
                Text(
                    buildAnnotatedString {
                        append(avg?.toString() ?: "--")
                        withStyle(SpanStyle(color = red, fontSize = 15.sp, fontWeight = FontWeight.Bold)) { append(" BPM") }
                    },
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
            if (live) LiveDot(red) else if (ago != null) Text(ago.uppercase(), style = MaterialTheme.typography.labelMedium, color = Palette.TextSecondary)
        }
        Spacer(Modifier.height(14.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.CenterStart) {
            val w = maxWidth
            fun xOf(v: Float): Dp = w * ((v - scaleLo) / (scaleHi - scaleLo)).coerceIn(0f, 1f)
            // track
            Box(Modifier.fillMaxWidth().height(10.dp).background(red.copy(alpha = 0.18f), RoundedCornerShape(50)))
            // today's range
            val start = xOf(lo.toFloat())
            val end = xOf(hi.toFloat())
            Box(
                Modifier.offset(x = start).width((end - start).coerceAtLeast(10.dp)).height(10.dp)
                    .shadow(12.dp, RoundedCornerShape(50), ambientColor = red, spotColor = red)
                    .background(Brush.horizontalGradient(listOf(red.copy(alpha = 0.7f), red)), RoundedCornerShape(50)),
            )
            // avg tick
            avg?.let { Box(Modifier.offset(x = xOf(it.toFloat())).width(2.dp).height(18.dp).background(Color.White.copy(alpha = 0.8f))) }
            // glowing current pill
            val cur = current ?: avg
            if (cur != null) {
                val pillW = 74.dp
                val x by animateFloatAsState(((cur - scaleLo) / (scaleHi - scaleLo)).coerceIn(0f, 1f), springy, label = "hr")
                Box(
                    Modifier.offset(x = (w * x - pillW / 2).coerceIn(0.dp, w - pillW)).width(pillW).height(36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxSize().blur(14.dp).background(red.copy(alpha = 0.9f), RoundedCornerShape(50)))
                    Row(
                        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFFF6A72), red)), RoundedCornerShape(50))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50)),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(cur.toString(), style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            Text("↓ ${min ?: "--"}", style = MaterialTheme.typography.titleSmall, color = Palette.TextSecondary, modifier = Modifier.weight(1f))
            Text("${max ?: "--"} ↑", style = MaterialTheme.typography.titleSmall, color = Palette.TextSecondary)
        }
    }
}

/** Lime "steps" capsule progress with a walking glyph riding the fill edge. */
@Composable
fun StepsCapsuleWidget(steps: Int, goal: Int, distanceKm: Double, modifier: Modifier = Modifier) {
    val lime = LocalMetricColors.current.steps
    val frac by animateFloatAsState((steps / goal.toFloat()).coerceIn(0f, 1f), springy, label = "steps")
    PanelCard(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("STEPS", style = MaterialTheme.typography.labelMedium, color = lime)
                Text(steps.grouped(), style = MaterialTheme.typography.displaySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("↔ %.2f KM".format(distanceKm), style = MaterialTheme.typography.titleSmall)
                Text("GOAL ${goal.grouped()}", style = MaterialTheme.typography.titleSmall, color = Palette.TextSecondary)
            }
        }
        Spacer(Modifier.height(14.dp))
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(40.dp).background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(50)),
            contentAlignment = Alignment.CenterStart,
        ) {
            val fillW = (maxWidth * frac).coerceAtLeast(40.dp)
            Box(
                Modifier.width(fillW).fillMaxHeight()
                    .background(Brush.horizontalGradient(listOf(lime.copy(alpha = 0.05f), lime.copy(alpha = 0.55f), lime)), RoundedCornerShape(50)),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    Modifier.padding(4.dp).size(32.dp).shadow(10.dp, CircleShape, ambientColor = lime, spotColor = lime)
                        .background(lime, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Filled.DirectionsWalk, null, tint = Color(0xFF1A2400), modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            Text("0", style = MaterialTheme.typography.labelSmall, color = Palette.TextTertiary, modifier = Modifier.weight(1f))
            Text("${(goal / 2000)}K", style = MaterialTheme.typography.labelSmall, color = Palette.TextTertiary, modifier = Modifier.weight(1f))
            Text("${goal / 1000}K", style = MaterialTheme.typography.labelSmall, color = Palette.TextTertiary)
        }
    }
}

/** Blood-oxygen half-gauge with coloured zones and a needle. */
@Composable
fun OxygenGaugeWidget(spo2: Double?, ago: String?, modifier: Modifier = Modifier) {
    val blue = LocalMetricColors.current.oxygen
    val v = spo2?.toFloat()
    val anim by animateFloatAsState(((v ?: 90f) - 80f) / 20f, springy, label = "o2")
    PanelCard(modifier, padding = 16.dp) {
        WidgetHeader("SpO₂", v?.let { "%.0f".format(it) } ?: "--", "%", blue, trailing = ago)
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().height(78.dp)) {
            val stroke = 16.dp.toPx()
            val d = min(size.width, size.height * 2) - stroke
            val topLeft = Offset((size.width - d) / 2, stroke / 2)
            val arc = Size(d, d)
            val zones = listOf(Color(0xFF7A1F2B) to 0.25f, Color(0xFF8A6A12) to 0.25f, blue.copy(alpha = 0.55f) to 0.25f, blue to 0.25f)
            var start = 180f
            zones.forEach { (c, f) ->
                drawArc(c, start + 1.5f, 180f * f - 3f, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Butt))
                start += 180f * f
            }
            if (v != null) {
                val ang = Math.toRadians((180.0 + 180.0 * anim.coerceIn(0f, 1f)))
                val c = Offset(size.width / 2, topLeft.y + d / 2)
                val r = d / 2
                val p1 = Offset(c.x + (r - stroke) * cos(ang).toFloat(), c.y + (r - stroke) * sin(ang).toFloat())
                val p2 = Offset(c.x + (r + stroke / 2) * cos(ang).toFloat(), c.y + (r + stroke / 2) * sin(ang).toFloat())
                drawLine(Color.Black, p1, p2, strokeWidth = 9.dp.toPx(), cap = StrokeCap.Round)
                drawLine(Color.White, p1, p2, strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}

/** Escalating bars (VO₂-style) — calories burned vs goal, the bar you're in glows. */
@Composable
fun CaloriesBarsWidget(kcal: Long, goal: Int, modifier: Modifier = Modifier) {
    val pink = LocalMetricColors.current.calories
    val frac = (kcal / goal.toFloat()).coerceIn(0f, 1f)
    val level = (frac * 5).toInt().coerceIn(0, 4)
    PanelCard(modifier, padding = 16.dp) {
        WidgetHeader(
            "Calories", kcal.grouped(), "kcal", pink,
            trailing = if (frac >= 1f) "Goal!" else "${(frac * 100).toInt()}%",
            trailingColor = pink,
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            (0..4).forEach { i ->
                val h = 0.35f + i * 0.16f
                val active = i == level
                val past = i < level
                Box(
                    Modifier.weight(1f).fillMaxHeight(h)
                        .then(if (active) Modifier.shadow(14.dp, RoundedCornerShape(6.dp), ambientColor = pink, spotColor = pink) else Modifier)
                        .background(
                            when {
                                active -> Brush.verticalGradient(listOf(Color.White, pink))
                                past -> Brush.verticalGradient(listOf(pink.copy(alpha = 0.55f), pink.copy(alpha = 0.35f)))
                                else -> Brush.verticalGradient(listOf(Color(0xFF3A2440), Color(0xFF2A1C30)))
                            },
                            RoundedCornerShape(6.dp),
                        ),
                )
            }
        }
    }
}

/** Capsule weekly bars (Apple "Exercise minutes" style). */
@Composable
fun WeekCapsuleWidget(
    title: String,
    days: List<DayValue>,
    goal: Long,
    color: Color,
    headline: String,
    sub: String,
    modifier: Modifier = Modifier,
) {
    val maxV = max(goal, days.maxOfOrNull { it.value } ?: 1L).coerceAtLeast(1L).toFloat()
    PanelCard(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = color)
                Text(headline, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
            Text(sub.uppercase(), style = MaterialTheme.typography.labelMedium, color = Palette.TextSecondary)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEachIndexed { i, d ->
                val f by animateFloatAsState((d.value / maxV).coerceIn(0f, 1f), springy, label = "w$i")
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.weight(1f).width(16.dp).background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(50)),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        val met = d.value >= goal
                        Box(
                            Modifier.fillMaxWidth().fillMaxHeight(f.coerceAtLeast(0.06f))
                                .then(if (d.isToday) Modifier.shadow(10.dp, RoundedCornerShape(50), ambientColor = color, spotColor = color) else Modifier)
                                .background(
                                    if (met || d.isToday) Brush.verticalGradient(listOf(color, color.copy(alpha = 0.7f)))
                                    else Brush.verticalGradient(listOf(color.copy(alpha = 0.45f), color.copy(alpha = 0.25f))),
                                    RoundedCornerShape(50),
                                ),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        d.label.take(1).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (d.isToday) Color.White else Palette.TextSecondary,
                    )
                }
            }
        }
    }
}

/** Glowing GPS route drawn without map tiles (equirectangular fit). */
@Composable
fun RouteGlow(route: List<GeoPoint>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        // faint grid
        val step = 24.dp.toPx()
        var x = 0f
        while (x < size.width) { drawLine(Color.White.copy(alpha = 0.04f), Offset(x, 0f), Offset(x, size.height)); x += step }
        var y = 0f
        while (y < size.height) { drawLine(Color.White.copy(alpha = 0.04f), Offset(0f, y), Offset(size.width, y)); y += step }
        if (route.size < 2) return@Canvas
        val minLat = route.minOf { it.lat }; val maxLat = route.maxOf { it.lat }
        val minLon = route.minOf { it.lon }; val maxLon = route.maxOf { it.lon }
        val latScale = cos(Math.toRadians((minLat + maxLat) / 2))
        val spanX = ((maxLon - minLon) * latScale).coerceAtLeast(1e-6)
        val spanY = (maxLat - minLat).coerceAtLeast(1e-6)
        val pad = 18.dp.toPx()
        val s = min((size.width - pad * 2) / spanX, (size.height - pad * 2) / spanY)
        val ox = (size.width - spanX * s) / 2
        val oy = (size.height - spanY * s) / 2
        fun p(g: GeoPoint) = Offset((ox + (g.lon - minLon) * latScale * s).toFloat(), (oy + (maxLat - g.lat) * s).toFloat())
        val path = Path().apply {
            moveTo(p(route.first()).x, p(route.first()).y)
            route.drop(1).forEach { lineTo(p(it).x, p(it).y) }
        }
        drawPath(path, color.copy(alpha = 0.25f), style = Stroke(14.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, color, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Color.White, 6.dp.toPx(), p(route.first()))
        drawCircle(color, 9.dp.toPx(), p(route.last()))
        drawCircle(Color.White, 4.dp.toPx(), p(route.last()))
    }
}

/** Three concentric progress rings (used on Today and watch faces). */
@Composable
fun ActivityRings(
    fractions: List<Float>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    stroke: Dp = 14.dp,
    gap: Dp = 4.dp,
) {
    val animated = fractions.mapIndexed { i, f ->
        animateFloatAsState(f.coerceIn(0f, 1f), springy, label = "ring$i").value
    }
    Canvas(modifier) {
        val strokePx = stroke.toPx()
        val stepPx = strokePx + gap.toPx()
        animated.forEachIndexed { i, value ->
            val radius = size.minDimension / 2 - strokePx / 2 - stepPx * i
            if (radius <= 0) return@forEachIndexed
            val topLeft = Offset(center.x - radius, center.y - radius)
            drawCircle(colors[i].copy(alpha = 0.18f), radius = radius, style = Stroke(strokePx))
            if (value > 0f) {
                drawArc(colors[i], -90f, 360f * value.coerceAtLeast(0.01f), false, topLeft, Size(radius * 2, radius * 2), style = Stroke(strokePx, cap = StrokeCap.Round))
            }
        }
    }
}
