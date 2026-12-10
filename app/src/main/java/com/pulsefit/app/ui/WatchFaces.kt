package com.pulsefit.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsefit.app.watch.Complication
import com.pulsefit.app.watch.CustomDial
import com.pulsefit.app.watch.FaceId
import com.pulsefit.app.watch.TimePosition
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

/** Live values a watch face renders. */
data class FaceData(
    val steps: Int,
    val stepGoal: Int,
    val heartRate: Int?,
    val battery: Int?,
    val kcal: Long,
    val kcalGoal: Int,
    val activeMin: Long,
    val activeGoal: Int,
)

@Composable
private fun rememberNow(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = LocalDateTime.now() } }
    return now
}

/** A round watch with a bezel rendering [face] at [size]. Text scales with the size. */
@Composable
fun WatchFacePreview(
    face: FaceId,
    data: FaceData,
    size: Dp,
    modifier: Modifier = Modifier,
    custom: CustomDial = CustomDial(),
    photo: Bitmap? = null,
    bezel: Boolean = true,
) {
    val now = rememberNow()
    val k = size.value / 220f // text scale relative to a 220dp design
    Box(
        modifier
            .size(size)
            .then(
                if (bezel) Modifier
                    .background(Brush.linearGradient(listOf(Color(0xFF4A4F57), Color(0xFF15171A), Color(0xFF3A3E45))), CircleShape)
                    .padding(size * 0.035f)
                else Modifier,
            )
            .clip(CircleShape)
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when (face) {
            FaceId.Rings -> RingsFace(now, data, k)
            FaceId.Neon -> NeonFace(now, data, k)
            FaceId.Analog -> AnalogFace(now, data, k)
            FaceId.Aurora -> AuroraFace(now, data, k)
            FaceId.Sport -> SportFace(now, data, k)
            FaceId.Photo -> PhotoFace(now, data, k, custom, photo)
        }
    }
}

private fun sp(v: Float, k: Float): TextUnit = (v * k).sp

@Composable
private fun RingsFace(now: LocalDateTime, d: FaceData, k: Float) {
    val m = LocalMetricColors.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ActivityRings(
            listOf(d.kcal / d.kcalGoal.toFloat(), d.activeMin / d.activeGoal.toFloat(), d.steps / d.stepGoal.toFloat()),
            listOf(m.calories, m.active, m.steps),
            Modifier.fillMaxSize().padding((10 * k).dp),
            stroke = (13 * k).dp, gap = (3 * k).dp,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), style = TextStyle(fontSize = sp(40f, k), fontWeight = FontWeight.Bold, color = Color.White))
            Text(now.format(DateTimeFormatter.ofPattern("EEE d")).uppercase(), style = TextStyle(fontSize = sp(11f, k), color = m.calories, fontWeight = FontWeight.Bold, letterSpacing = 1.sp))
        }
    }
}

@Composable
private fun NeonFace(now: LocalDateTime, d: FaceData, k: Float) {
    val cyan = Color(0xFF2EF2E0)
    Box(
        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF0E2A33), Color.Black))),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(now.format(DateTimeFormatter.ofPattern("EEEE")).uppercase(), style = TextStyle(fontSize = sp(10f, k), color = cyan.copy(alpha = 0.8f), letterSpacing = 2.sp, fontWeight = FontWeight.Bold))
            Box(contentAlignment = Alignment.Center) {
                Text(
                    now.format(DateTimeFormatter.ofPattern("HH:mm")),
                    style = TextStyle(fontSize = sp(54f, k), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = cyan.copy(alpha = 0.35f)),
                    modifier = Modifier.padding(top = (2 * k).dp),
                )
                Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), style = TextStyle(fontSize = sp(52f, k), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Color.White))
            }
            Text(":%02d".format(now.second), style = TextStyle(fontSize = sp(14f, k), fontFamily = FontFamily.Monospace, color = cyan))
            Spacer(Modifier.height((8 * k).dp))
            Row(horizontalArrangement = Arrangement.spacedBy((14 * k).dp)) {
                FaceStat("♥", d.heartRate?.toString() ?: "--", Color(0xFFFF3B45), k)
                FaceStat("⚡", d.battery?.let { "$it%" } ?: "--", Color(0xFF34E07A), k)
                FaceStat("👣", if (d.steps >= 1000) "${d.steps / 1000}.${d.steps % 1000 / 100}k" else d.steps.toString(), Color(0xFFB7F34A), k)
            }
        }
    }
}

@Composable
private fun FaceStat(glyph: String, value: String, color: Color, k: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(glyph, style = TextStyle(fontSize = sp(10f, k), color = color))
        Text(value, style = TextStyle(fontSize = sp(12f, k), color = Color.White, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun AnalogFace(now: LocalDateTime, d: FaceData, k: Float) {
    val accent = Color(0xFFFF5A5F)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.radialGradient(listOf(Color(0xFF26282C), Color(0xFF0A0A0B))))
            val r = size.minDimension / 2
            for (i in 0 until 60) {
                val major = i % 5 == 0
                val a = Math.toRadians(i * 6.0 - 90)
                val outer = r * 0.94f
                val inner = if (major) r * 0.80f else r * 0.88f
                drawLine(
                    if (major) Color.White else Color.White.copy(alpha = 0.35f),
                    Offset(center.x + inner * cos(a).toFloat(), center.y + inner * sin(a).toFloat()),
                    Offset(center.x + outer * cos(a).toFloat(), center.y + outer * sin(a).toFloat()),
                    strokeWidth = if (major) 3.dp.toPx() * k else 1.dp.toPx() * k,
                    cap = StrokeCap.Round,
                )
            }
            val h = (now.hour % 12) + now.minute / 60f
            val m = now.minute + now.second / 60f
            hand(h * 30f, r * 0.5f, 6.dp.toPx() * k, Color.White)
            hand(m * 6f, r * 0.74f, 4.dp.toPx() * k, Color.White)
            hand(now.second * 6f, r * 0.82f, 1.5.dp.toPx() * k, accent)
            drawCircle(accent, 5.dp.toPx() * k, center)
            drawCircle(Color.Black, 2.dp.toPx() * k, center)
        }
        Text(
            "${d.heartRate ?: "--"} BPM",
            style = TextStyle(fontSize = sp(10f, k), color = accent, fontWeight = FontWeight.Bold),
            modifier = Modifier.align(Alignment.Center).padding(top = (70 * k).dp),
        )
        Text(
            now.format(DateTimeFormatter.ofPattern("d")),
            style = TextStyle(fontSize = sp(12f, k), color = Color.White, fontWeight = FontWeight.Bold),
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = (44 * k).dp)
                .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape).padding(horizontal = (6 * k).dp, vertical = (2 * k).dp),
        )
    }
}

private fun DrawScope.hand(angleDeg: Float, length: Float, width: Float, color: Color) {
    rotate(angleDeg, center) {
        drawLine(color, center + Offset(0f, length * 0.15f), center - Offset(0f, length), strokeWidth = width, cap = StrokeCap.Round)
    }
}

@Composable
private fun AuroraFace(now: LocalDateTime, d: FaceData, k: Float) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color(0xFF05040A))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF8C7BFF), Color.Transparent), center = Offset(size.width * 0.2f, size.height * 0.25f), radius = size.width * 0.7f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFF5D8F), Color.Transparent), center = Offset(size.width * 0.85f, size.height * 0.8f), radius = size.width * 0.7f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF2EF2E0).copy(alpha = 0.7f), Color.Transparent), center = Offset(size.width * 0.75f, size.height * 0.15f), radius = size.width * 0.45f))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(now.format(DateTimeFormatter.ofPattern("HH")), style = TextStyle(fontSize = sp(62f, k), lineHeight = sp(58f, k), fontWeight = FontWeight.Light, color = Color.White))
            Text(now.format(DateTimeFormatter.ofPattern("mm")), style = TextStyle(fontSize = sp(62f, k), lineHeight = sp(58f, k), fontWeight = FontWeight.Bold, color = Color.White))
            Text(now.format(DateTimeFormatter.ofPattern("EEE, d MMM")), style = TextStyle(fontSize = sp(10f, k), color = Color.White.copy(alpha = 0.8f)))
        }
    }
}

@Composable
private fun SportFace(now: LocalDateTime, d: FaceData, k: Float) {
    val lime = Color(0xFFB7F34A)
    val frac = (d.steps / d.stepGoal.toFloat()).coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding((8 * k).dp)) {
            val stroke = 10.dp.toPx() * k
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(Color(0xFF1E2A0A), 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(lime, 135f, 270f * frac, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d.steps.toString(), style = TextStyle(fontSize = sp(14f, k), color = lime, fontWeight = FontWeight.Bold))
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), style = TextStyle(fontSize = sp(46f, k), color = Color.White, fontWeight = FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
            Row(horizontalArrangement = Arrangement.spacedBy((10 * k).dp)) {
                Text("${d.kcal} KCAL", style = TextStyle(fontSize = sp(10f, k), color = Color(0xFFFF5D8F), fontWeight = FontWeight.Bold))
                Text("${d.heartRate ?: "--"} BPM", style = TextStyle(fontSize = sp(10f, k), color = Color(0xFFFF3B45), fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun PhotoFace(now: LocalDateTime, d: FaceData, k: Float, c: CustomDial, photo: Bitmap?) {
    val textColor = Color(c.textColor)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (photo != null) {
            Image(photo.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
        } else {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF3A1E6E), Color(0xFFFF5A5F)))))
            Text("Add a photo", style = TextStyle(fontSize = sp(11f, k), color = Color.White.copy(alpha = 0.8f)), modifier = Modifier.align(Alignment.Center).padding(top = (70 * k).dp))
        }
        val align = when (c.timePosition) {
            TimePosition.Top -> Alignment.TopCenter
            TimePosition.Center -> Alignment.Center
            TimePosition.Bottom -> Alignment.BottomCenter
        }
        Column(
            Modifier.align(align).padding(vertical = (40 * k).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ComplicationText(c.top, now, d, textColor, k)
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), style = TextStyle(fontSize = sp(46f, k), color = textColor, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
            ComplicationText(c.bottom, now, d, textColor, k)
        }
    }
}

@Composable
private fun ComplicationText(c: Complication, now: LocalDateTime, d: FaceData, color: Color, k: Float) {
    val text = when (c) {
        Complication.Date -> now.format(DateTimeFormatter.ofPattern("EEE d MMM")).uppercase()
        Complication.Steps -> "${d.steps} STEPS"
        Complication.Heart -> "♥ ${d.heartRate ?: "--"} BPM"
        Complication.Battery -> "⚡ ${d.battery?.let { "$it%" } ?: "--"}"
        Complication.Off -> return
    }
    Text(text, style = TextStyle(fontSize = sp(11f, k), color = color, fontWeight = FontWeight.Bold, letterSpacing = 1.sp))
}

