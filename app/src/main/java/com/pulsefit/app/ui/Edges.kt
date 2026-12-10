package com.pulsefit.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur

/** True inside a main tab: the title is drawn by [TabHeader] above the content, so pages leave room for it. */
val LocalTabPage = compositionLocalOf { false }

/** Height of the pinned tab header below the status bar. */
val TabHeaderHeight = 64.dp

/**
 * Progressive blur: several blurred copies of what's behind, each faded in further from the edge, so the blur
 * grows smoothly towards the edge (top: under the status bar and title; bottom: behind the nav bar).
 */
@Composable
fun ProgressiveBlur(backdrop: LayerBackdrop, height: Dp, fromTop: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val steps = listOf(2.dp, 6.dp, 12.dp, 22.dp)
    Box(modifier.fillMaxWidth().height(height)) {
        steps.forEachIndexed { i, r ->
            val start = i / steps.size.toFloat() // where this layer starts to appear (0 = far from edge)
            val px = with(density) { r.toPx() }
            Box(
                Modifier.matchParentSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val stops = arrayOf(
                            0f to Color.Black,
                            (1f - start).coerceIn(0.05f, 1f) * 0.9f to Color.Black,
                            1f to Color.Transparent,
                        )
                        val brush = if (fromTop) Brush.verticalGradient(*stops) else Brush.verticalGradient(*stops, startY = size.height, endY = 0f)
                        drawRect(brush, blendMode = BlendMode.DstIn)
                    }
                    .drawBackdrop(backdrop = backdrop, shape = { RectangleShape }, effects = { blur(px) }),
            )
        }
        // A soft wash of the page colour keeps titles and icons readable over busy content.
        Box(
            Modifier.matchParentSize().drawWithContent {
                val b = if (fromTop) Brush.verticalGradient(listOf(tint.copy(alpha = 0.78f), tint.copy(alpha = 0.35f), Color.Transparent))
                else Brush.verticalGradient(listOf(Color.Transparent, tint.copy(alpha = 0.2f), tint.copy(alpha = 0.55f)))
                drawRect(b)
            },
        )
    }
}

/** My Health-style pinned header: big title on the left, round "+" on the right. */
@Composable
fun TabHeader(title: String, onAdd: (() -> Unit)?, overPhoto: Boolean = false, modifier: Modifier = Modifier) {
    val ink = if (overPhoto) Color(0xFF1B1C1F) else Bright.Ink
    Row(
        modifier.fillMaxWidth().statusBarsPadding().height(TabHeaderHeight).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = PxType.Display.copy(fontSize = 32.sp, color = ink))
        if (onAdd != null) PxIconButton(Icons.Filled.Add, "Add", onAdd, tone = if (overPhoto) Color.White else Bright.Card, ink = if (overPhoto) Color(0xFF1B1C1F) else Bright.Ink)
    }
}

/** Horizontal fading edges for side-scrolling rows. */
fun Modifier.fadingEdges(width: Dp = 20.dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val f = (width.toPx() / size.width).coerceIn(0f, 0.3f)
        drawRect(
            Brush.horizontalGradient(0f to Color.Transparent, f to Color.Black, 1f - f to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
