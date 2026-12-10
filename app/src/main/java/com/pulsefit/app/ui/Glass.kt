package com.pulsefit.app.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

data class NavItem(val label: String, val icon: ImageVector)

/**
 * Floating liquid-glass navigation bar. The screen content is recorded into [backdrop]
 * (see `layerBackdrop` in MainActivity); this bar refracts (lens), blurs and saturates it,
 * the Compose equivalent of Flutter's liquid_glass_widgets bottom bar.
 */
@Composable
fun GlassNavBar(
    backdrop: LayerBackdrop,
    items: List<NavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    light: Boolean = false,
) {
    val density = LocalDensity.current
    val blurPx = with(density) { 14.dp.toPx() }
    val lensHeight = with(density) { 18.dp.toPx() }
    val lensAmount = with(density) { 36.dp.toPx() }
    val shape = RoundedCornerShape(36.dp)

    Box(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(72.dp)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(blurPx)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) lens(lensHeight, lensAmount)
                },
                onDrawSurface = { drawRect(if (light) Color(0xFFF8FAFF).copy(alpha = 0.62f) else Color(0xFF101214).copy(alpha = 0.42f)) },
            )
            .border(
                1.dp,
                if (light) Brush.verticalGradient(listOf(Color.White, Color(0x22B0B8D0))) else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.04f))),
                shape,
            ),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
            val itemWidth = maxWidth / items.size
            val indicatorX by animateDpAsState(
                itemWidth * selected,
                spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "indicator",
            )
            // Sliding glass "droplet" behind the selected tab.
            Box(
                Modifier
                    .offset(x = indicatorX)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(30.dp))
                    .background(
                        if (light) Brush.verticalGradient(listOf(Color(0xFFD3E3FD), Color(0xFFC2D7FA))) else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.08f)))
                    )
                    .border(1.dp, if (light) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.18f), RoundedCornerShape(30.dp)),
            )
            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { index, item ->
                    val active = index == selected
                    val tint by animateColorAsState(if (light) { if (active) Color(0xFF0B3C8C) else Color(0xFF44474F) } else { if (active) Color.White else Palette.TextSecondary }, label = "tint")
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(30.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onSelect(index) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(item.icon, item.label, tint = tint, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.height(2.dp))
                        Text(item.label, style = MaterialTheme.typography.labelSmall, color = tint)
                    }
                }
            }
        }
    }
}

/** Frosted glass pill button (translucent fill + top-lit rim). */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(height)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.05f))))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.05f))), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides if (enabled) Color.White else Palette.TextTertiary,
        ) { content() }
    }
}

/** Solid glowing accent button (coloured fill with a soft coloured shadow). */
@Composable
fun GlowButton(
    onClick: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(height)
            .shadow(if (enabled) 24.dp else 0.dp, shape, ambientColor = color, spotColor = color)
            .clip(shape)
            .background(
                if (enabled) Brush.verticalGradient(listOf(color, color.copy(alpha = 0.78f)))
                else Brush.verticalGradient(listOf(Palette.CardHigh, Palette.CardHigh))
            )
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides if (enabled) Color(0xFF0A0A0A) else Palette.TextTertiary,
        ) { content() }
    }
}

/** Round frosted icon button (e.g. the bell in the header). */
@Composable
fun GlassIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, badge: Boolean = false) {
    Box {
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.04f))), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        if (badge) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 9.dp).size(9.dp).background(Color(0xFFFF3B45), CircleShape))
        }
    }
}

/**
 * Card lit from inside by soft colour blobs — the "glow tile" look from the reference.
 */
@Composable
fun GlowTile(
    glow: Color,
    modifier: Modifier = Modifier,
    secondGlow: Color = glow,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier
            .clip(shape)
            .background(Palette.Card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(
                Brush.radialGradient(
                    listOf(glow.copy(alpha = 0.85f), glow.copy(alpha = 0.25f), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.95f),
                    radius = size.maxDimension * 0.95f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(secondGlow.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(size.width * 0.05f, size.height * 0.05f),
                    radius = size.maxDimension * 0.7f,
                ),
            )
            // Darken the top-left so labels stay readable.
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent)))
        }
        Box(
            Modifier
                .matchParentSize()
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.03f))), shape),
        )
        Box(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun PulsingDot(color: Color, size: Dp = 8.dp) {
    val t = rememberInfiniteTransition(label = "pulse")
    val halo by t.animateFloat(
        initialValue = 1f,
        targetValue = 2.4f,
        animationSpec = infiniteRepeatable(tween(1200)),
        label = "halo",
    )
    val alpha by t.animateFloat(0.55f, 0f, infiniteRepeatable(tween(1200)), label = "alpha")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).scale(halo).background(color.copy(alpha = alpha), CircleShape))
        Box(Modifier.size(size).background(color, CircleShape))
    }
}

/** Full-width glass segmented control (Day / Week / Month style). */
@Composable
fun GlassSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .padding(4.dp),
    ) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.75f), label = "seg")
        Box(
            Modifier.offset(x = x).width(w).fillMaxHeight().clip(shape)
                .background(Color.White.copy(alpha = 0.16f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, o ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(shape).clickable { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(o, style = MaterialTheme.typography.labelLarge, color = if (i == selected) Color.White else Palette.TextSecondary)
                }
            }
        }
    }
}
