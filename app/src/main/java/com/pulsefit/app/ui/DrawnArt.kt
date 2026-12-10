package com.pulsefit.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Original illustrations drawn in code, so the app ships no third-party artwork.
 */

/** Sport hero scene: a soft sky, sun, layered hills and a path, with a big sport icon in motion. */
@Composable
fun SportHeroArt(icon: ImageVector, sky: Color, land: Color, modifier: Modifier = Modifier) {
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(sky.copy(alpha = 0.55f).compositeOverWhite(), sky.compositeOverWhite(), Color.White)))
            // Sun with a soft halo.
            val sun = Offset(size.width * 0.74f, size.height * 0.26f)
            drawCircle(Brush.radialGradient(listOf(Color(0x66FFD9A0), Color.Transparent), sun, size.width * 0.32f), size.width * 0.32f, sun)
            drawCircle(Color(0xFFFFE3B8), size.width * 0.085f, sun)
            // Three hill layers.
            fun hill(base: Float, amp: Float, freq: Float, phase: Float, color: Color) {
                val p = Path().apply {
                    moveTo(0f, size.height)
                    var x = 0f
                    while (x <= size.width) { lineTo(x, size.height * base + amp * sin(x / size.width * freq * 2 * PI.toFloat() + phase)); x += 6f }
                    lineTo(size.width, size.height); close()
                }
                drawPath(p, color)
            }
            hill(0.52f, 26f, 1.2f, 0.4f, land.copy(alpha = 0.28f).compositeOverWhite())
            hill(0.60f, 34f, 0.9f, 2.1f, land.copy(alpha = 0.45f).compositeOverWhite())
            hill(0.70f, 22f, 1.5f, 4.0f, land.copy(alpha = 0.7f).compositeOverWhite())
            // A winding path towards the horizon.
            val road = Path().apply {
                moveTo(size.width * 0.35f, size.height)
                cubicTo(size.width * 0.55f, size.height * 0.86f, size.width * 0.30f, size.height * 0.76f, size.width * 0.52f, size.height * 0.66f)
                lineTo(size.width * 0.55f, size.height * 0.66f)
                cubicTo(size.width * 0.40f, size.height * 0.76f, size.width * 0.70f, size.height * 0.86f, size.width * 0.62f, size.height)
                close()
            }
            drawPath(road, Color.White.copy(alpha = 0.75f))
            // Motion streaks behind the figure.
            for (i in 0 until 4) {
                val y = size.height * (0.34f + i * 0.05f)
                drawLine(land.copy(alpha = 0.35f), Offset(size.width * 0.10f, y), Offset(size.width * (0.30f - i * 0.03f), y), 6f, StrokeCap.Round)
            }
        }
        Icon(icon, null, tint = land, modifier = Modifier.align(Alignment.Center).offset(y = (-20).dp).fillMaxWidth(0.46f).aspectRatio(1f))
    }
}

private fun Color.compositeOverWhite(): Color = Color(
    red = red * alpha + (1 - alpha), green = green * alpha + (1 - alpha), blue = blue * alpha + (1 - alpha), alpha = 1f,
)

/** "More sports" illustration: a small stack of sport tokens on a plan card. */
@Composable
fun MoreSportsArt(accent: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(width = 112.dp, height = 84.dp)) {
        Box(
            Modifier.align(Alignment.CenterEnd).size(width = 78.dp, height = 70.dp).rotate(6f)
                .clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.14f)),
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(4) { i -> Box(Modifier.fillMaxWidth(if (i % 2 == 0) 0.9f else 0.6f).height(5.dp).clip(RoundedCornerShape(50)).background(accent.copy(alpha = 0.35f))) }
            }
        }
        val tokens = listOf(Icons.Filled.Hiking to Color(0xFF1E8E3E), Icons.Filled.FitnessCenter to accent, Icons.Filled.SelfImprovement to Color(0xFF7C5CF2))
        tokens.forEachIndexed { i, (ic, c) ->
            Box(
                Modifier.offset(x = (i * 22).dp, y = (if (i == 1) 6 else 30).dp).size(38.dp).clip(CircleShape).background(Color.White)
                    .padding(3.dp).clip(CircleShape).background(c.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(ic, null, tint = c, modifier = Modifier.size(20.dp)) }
        }
    }
}

/** Insights illustration: a heart with a pulse line and a couple of sparkles. */
@Composable
fun InsightsArt(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val d = size.minDimension
        val cx = size.width - d * 0.5f; val cy = size.height * 0.5f
        val s = d * 0.36f
        val heart = Path().apply {
            moveTo(cx, cy + s * 0.9f)
            cubicTo(cx - s * 1.3f, cy + s * 0.05f, cx - s * 0.9f, cy - s * 1.05f, cx, cy - s * 0.4f)
            cubicTo(cx + s * 0.9f, cy - s * 1.05f, cx + s * 1.3f, cy + s * 0.05f, cx, cy + s * 0.9f)
            close()
        }
        drawPath(heart, Brush.linearGradient(listOf(color.copy(alpha = 0.55f), color), Offset(cx - s, cy - s), Offset(cx + s, cy + s)))
        val pulse = Path().apply {
            moveTo(cx - s * 1.25f, cy); lineTo(cx - s * 0.45f, cy); lineTo(cx - s * 0.25f, cy - s * 0.45f)
            lineTo(cx, cy + s * 0.4f); lineTo(cx + s * 0.22f, cy - s * 0.2f); lineTo(cx + s * 0.4f, cy); lineTo(cx + s * 1.25f, cy)
        }
        drawPath(pulse, Color.White, style = Stroke(d * 0.05f, cap = StrokeCap.Round))
        fun sparkle(x: Float, y: Float, r: Float) {
            drawLine(color, Offset(x - r, y), Offset(x + r, y), r * 0.35f, StrokeCap.Round)
            drawLine(color, Offset(x, y - r), Offset(x, y + r), r * 0.35f, StrokeCap.Round)
        }
        sparkle(cx + s * 1.05f, cy - s * 0.95f, d * 0.07f)
        sparkle(cx - s * 1.1f, cy - s * 0.75f, d * 0.045f)
    }
}

/**
 * Stand-in for one of the watch's built-in faces (slots 1–5): a simple black face, alternately digital and
 * analog, numbered, so the row stays a quick switcher without copying the maker's artwork.
 */
@Composable
fun BuiltInFaceArt(slot: Int, modifier: Modifier = Modifier) {
    val accent = listOf(Color(0xFFFF8A3D), Color(0xFF8AB4F8), Color(0xFF81C995), Color(0xFFF28B82), Color(0xFFFDD663))[(slot - 1).coerceIn(0, 4)]
    Box(modifier.clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val c = Offset(size.width / 2, size.height / 2)
            for (i in 0 until 12) {
                val a = i * PI.toFloat() / 6
                val o = Offset(c.x + r * 0.86f * sin(a), c.y - r * 0.86f * cos(a))
                val in_ = Offset(c.x + r * (if (i % 3 == 0) 0.70f else 0.78f) * sin(a), c.y - r * (if (i % 3 == 0) 0.70f else 0.78f) * cos(a))
                drawLine(if (i == 0) accent else Color(0xFF9AA0A6), in_, o, r * 0.045f, StrokeCap.Round)
            }
            if (slot % 2 == 0) analogHands(c, r, accent)
            drawArc(accent, -90f, 60f + slot * 40f, false, Offset(c.x - r * 0.95f, c.y - r * 0.95f), Size(r * 1.9f, r * 1.9f), style = Stroke(r * 0.05f, cap = StrokeCap.Round))
        }
        if (slot % 2 == 1) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("10:08", style = PxType.Title.copy(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
            Text("FACE $slot", style = PxType.Small.copy(color = accent, fontSize = 8.sp, fontWeight = FontWeight.Bold))
        }
    }
}

private fun DrawScope.analogHands(c: Offset, r: Float, accent: Color) {
    fun hand(deg: Float, len: Float, w: Float, color: Color) {
        val a = Math.toRadians(deg.toDouble()).toFloat()
        drawLine(color, c, Offset(c.x + len * sin(a), c.y - len * cos(a)), w, StrokeCap.Round)
    }
    hand(304f, r * 0.45f, r * 0.08f, Color.White)
    hand(48f, r * 0.66f, r * 0.06f, Color.White)
    hand(180f, r * 0.7f, r * 0.025f, accent)
    drawCircle(accent, r * 0.06f, c)
}
