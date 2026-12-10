package com.pulsefit.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * PulseFit's one design kit, modelled on the Pixel Watch companion app (Material 3 Expressive, light):
 * airy canvas, white containers, grouped lists whose rows are split by a hairline gap, tonal icon circles,
 * pill buttons. Every screen and sub-page uses these, so nothing looks out of place.
 */

object PxType {
    val Display get() = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, color = Bright.Ink, fontWeight = FontWeight.Normal)
    val Headline get() = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, color = Bright.Ink, fontWeight = FontWeight.Normal)
    val Title get() = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, color = Bright.Ink, fontWeight = FontWeight.Medium)
    val Body get() = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, color = Bright.Ink)
    val Sub get() = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = Bright.Ink2)
    val Small get() = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, color = Bright.Ink3)
    val Label get() = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = Bright.Ink2, fontWeight = FontWeight.Medium)
}

/** Tonal accents for icon circles: soft background + deep ink, like the Pixel app's coloured setting icons. */
enum class Tone(private val lightBg: Color, private val lightInk: Color) {
    Blue(Color(0xFFD3E3FD), Color(0xFF0B57D0)),
    Green(Color(0xFFC4EED0), Color(0xFF146C2E)),
    Pink(Color(0xFFFFD8E4), Color(0xFFB3164D)),
    Amber(Color(0xFFFFE7A3), Color(0xFF7A5900)),
    Violet(Color(0xFFE8DEFF), Color(0xFF5B3FC4)),
    Teal(Color(0xFFC2EFEA), Color(0xFF006A60)),
    Grey(Color(0xFFE3E6EC), Color(0xFF44474F)),
    Red(Color(0xFFFFDAD6), Color(0xFFB3261E));

    /** In dark mode the pastel becomes the ink and the deep colour a dim container. */
    val bg: Color get() = if (Bright.dark) lightInk.copy(alpha = 0.28f).compositeOver(Color(0xFF1B1E24)) else lightBg
    val ink: Color get() = if (Bright.dark) lightBg else lightInk
}

private val GroupShape = RoundedCornerShape(24.dp)
private val RowShape = RoundedCornerShape(6.dp)

/** Sub-page frame: round back button, large title, scrolling content that clears the floating nav bar. */
@Composable
fun PxPage(
    title: String,
    onBack: (() -> Unit)?,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val tabPage = LocalTabPage.current
    Box(Modifier.fillMaxSize().background(Bright.CanvasBottom)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 176.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (tabPage) item { Spacer(Modifier.statusBarsPadding().height(TabHeaderHeight)) }
            else item {
                Column(Modifier.statusBarsPadding()) {
                    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (onBack != null) PxIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
                        Spacer(Modifier.weight(1f))
                        actions()
                    }
                    if (title.isNotBlank()) Text(title, Modifier.padding(start = 4.dp, top = 8.dp), style = PxType.Display)
                    if (subtitle != null) Text(subtitle, Modifier.padding(start = 4.dp, top = 2.dp), style = PxType.Sub)
                    Spacer(Modifier.height(4.dp))
                }
            }
            content()
        }
    }
}

@Composable
fun PxIconButton(icon: ImageVector, description: String, onClick: () -> Unit, tone: Color = Bright.Card, ink: Color = Bright.Ink) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(tone).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = ink, modifier = Modifier.size(22.dp)) }
}

/** White rounded container. */
@Composable
fun PxCard(modifier: Modifier = Modifier, padding: Dp = 20.dp, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Bright.Card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Section caption above a group, Pixel-style (small, medium weight, indented). */
@Composable
fun PxHeader(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = PxType.Label.copy(color = Bright.BlueDeep))
        if (action != null) Text(
            action,
            Modifier.clip(RoundedCornerShape(50)).clickable { onAction?.invoke() }.padding(horizontal = 10.dp, vertical = 4.dp),
            style = PxType.Label.copy(color = Bright.BlueDeep),
        )
    }
}

/** Grouped list: rows sit in one rounded block, separated by a 2 dp gap of canvas. */
@Composable
fun PxGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(GroupShape), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

/** Tonal circle holding an icon. */
@Composable
fun PxIcon(icon: ImageVector, tone: Tone, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(tone.bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tone.ink, modifier = Modifier.size(size * 0.55f))
    }
}

/** One list row: icon circle · title/subtitle · trailing (chevron by default). */
@Composable
fun PxRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    tone: Tone = Tone.Blue,
    onClick: (() -> Unit)? = null,
    chevron: Boolean = onClick != null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().clip(RowShape).background(Bright.Card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            leading != null -> { leading(); Spacer(Modifier.width(16.dp)) }
            icon != null -> { PxIcon(icon, tone); Spacer(Modifier.width(16.dp)) }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = PxType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = PxType.Sub, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
        else if (chevron) { Spacer(Modifier.width(8.dp)); Icon(Icons.Filled.ChevronRight, null, tint = Bright.Ink3) }
    }
}

/** Free-form block inside a [PxGroup], same white surface and inner radius as a row. */
@Composable
fun PxBlock(padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RowShape).background(Bright.Card).padding(padding), content = content)
}

@Composable
fun PxSwitch(checked: Boolean, onChange: (Boolean) -> Unit) = Switch(
    checked, onChange,
    colors = SwitchDefaults.colors(
        checkedTrackColor = Bright.BlueDeep, checkedThumbColor = Bright.Card,
        uncheckedTrackColor = Bright.Track, uncheckedThumbColor = Bright.Ink3, uncheckedBorderColor = Bright.Ink3,
    ),
)

enum class PxButtonStyle { Filled, Tonal, Outlined, Danger }

@Composable
fun PxButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: PxButtonStyle = PxButtonStyle.Filled,
    enabled: Boolean = true,
    height: Dp = 48.dp,
) {
    val (bg, fg) = when (style) {
        PxButtonStyle.Filled -> Bright.BlueDeep to Bright.Card
        PxButtonStyle.Tonal -> Bright.BlueSoft to Bright.OnBlueSoft
        PxButtonStyle.Outlined -> Color.Transparent to Bright.BlueDeep
        PxButtonStyle.Danger -> Color(0xFFB3261E) to Color.White
    }
    Row(
        modifier.height(height).clip(RoundedCornerShape(50)).background(if (enabled) bg else Bright.Track)
            .then(if (style == PxButtonStyle.Outlined) Modifier.border(BorderStroke(1.dp, Color(0xFF74777F)), RoundedCornerShape(50)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val c = if (enabled) fg else Bright.Ink3
        if (icon != null) { Icon(icon, null, tint = c, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = TextStyle(fontSize = 15.sp, color = c, fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

/** Selectable pill (filter chip). */
@Composable
fun PxChip(text: String, selected: Boolean, onClick: () -> Unit, icon: ImageVector? = null) {
    Row(
        Modifier.height(40.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) Bright.BlueSoft else Bright.Card)
            .border(1.dp, if (selected) Color.Transparent else Bright.Track, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = if (selected) Bright.OnBlueSoft else Bright.Ink2, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (selected) Bright.OnBlueSoft else Bright.Ink2))
    }
}

/** Status pill: dot + text. */
@Composable
fun PxStatus(text: String, tone: Tone) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(tone.bg).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(tone.ink))
        Spacer(Modifier.width(6.dp))
        Text(text, style = TextStyle(fontSize = 13.sp, color = tone.ink, fontWeight = FontWeight.Medium))
    }
}

/** Tinted notice card (info / warning) with an optional action. */
@Composable
fun PxBanner(icon: ImageVector, title: String, body: String?, tone: Tone = Tone.Blue, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(tone.bg.copy(alpha = 0.55f)).padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, null, tint = tone.ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = PxType.Body.copy(fontWeight = FontWeight.Medium))
            if (body != null) Text(body, style = PxType.Sub)
            if (action != null) {
                Spacer(Modifier.height(10.dp))
                PxButton(action, { onAction?.invoke() }, style = PxButtonStyle.Tonal, height = 40.dp)
            }
        }
    }
}

/** Centered empty state inside a white card. */
@Composable
fun PxEmpty(icon: ImageVector, title: String, body: String) {
    PxCard {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            PxIcon(icon, Tone.Grey, 52.dp)
            Spacer(Modifier.height(12.dp))
            Text(title, style = PxType.Title, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(body, style = PxType.Sub, textAlign = TextAlign.Center)
        }
    }
}

/** Big number with a small unit, for stat tiles. */
@Composable
fun PxValue(value: String, unit: String? = null, size: Int = 28, color: Color = Bright.Ink) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, style = TextStyle(fontSize = size.sp, color = color, fontWeight = FontWeight.Normal))
        if (!unit.isNullOrEmpty()) Text(" $unit", Modifier.padding(bottom = (size * 0.12f).dp), style = TextStyle(fontSize = (size * 0.55f).sp, color = Bright.Ink2))
    }
}
