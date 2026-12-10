package com.pulsefit.app.ui

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pulsefit.app.ble.ConnectionState
import com.pulsefit.app.ble.WatchManager
import com.pulsefit.app.watch.FaceDesign
import com.pulsefit.app.watch.FaceStudio
import com.pulsefit.app.watch.IconKind
import com.pulsefit.app.watch.Layer
import com.pulsefit.app.watch.LayerKind
import com.pulsefit.app.watch.LiveKind
import com.pulsefit.app.watch.MoYoungFaceUpload
import com.pulsefit.app.watch.NumberFace
import com.pulsefit.app.watch.NumberStyle
import com.pulsefit.app.watch.ShapeKind
import com.pulsefit.app.watch.StatAlign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Face studio: stack as many layers as you like (photo/PNG, shapes, text, icons) — they are flattened into the
 * face's background — and place live values (time, date, heart rate, steps, calories, battery) that the watch
 * keeps up to date. Built into a type-146 face file and installed like the Pixel faces.
 */
@Composable
fun FaceStudioScreen(onBack: () -> Unit, initialSelection: Long? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val design by FaceStudio.design.collectAsState()
    val watch by WatchManager.state.collectAsState()
    val connected = watch.connection == ConnectionState.Connected && watch.moYoung
    var selectedId by remember { mutableStateOf(initialSelection) }
    var rendered by remember { mutableStateOf<FaceStudio.Rendered?>(null) }
    var fileSize by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val status by MoYoungFaceUpload.status.collectAsState()

    LaunchedEffect(design) { rendered = withContext(Dispatchers.Default) { FaceStudio.render(context, design) } }
    LaunchedEffect(design) {
        delay(700) // only after editing pauses: encoding the file takes a moment
        fileSize = withContext(Dispatchers.Default) { runCatching { FaceStudio.build(context, design).file.size }.getOrNull() }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val name = FaceStudio.importImage(context, uri) ?: run { note = "Couldn't open that image."; return@launch }
            val layer = Layer(FaceStudio.newId(), LayerKind.Image, image = name)
            FaceStudio.update { d -> d.copy(layers = d.insertStatic(layer)) }
            selectedId = layer.id
        }
    }

    fun change(id: Long, f: (Layer) -> Layer) = FaceStudio.update { d -> d.copy(layers = d.layers.map { if (it.id == id) f(it) else it }) }
    fun add(layer: Layer) { FaceStudio.update { d -> d.copy(layers = if (layer.kind == LayerKind.Live) d.layers + layer else d.insertStatic(layer)) }; selectedId = layer.id }
    fun addLive(k: LiveKind) {
        val (icons, value) = FaceStudio.newLiveGroup(k)
        FaceStudio.update { d -> d.copy(layers = icons.fold(d) { acc, l -> acc.copy(layers = acc.insertStatic(l)) }.layers + value) }
        selectedId = value.id
    }
    fun moveBy(ids: Set<Long>, dx: Float, dy: Float) = FaceStudio.update { d ->
        d.copy(layers = d.layers.map { if (it.id in ids) it.copy(x = it.x + dx, y = it.y + dy) else it })
    }
    /** Union of the on-face bounds of these layers. */
    fun boundsOf(ids: Set<Long>): RectF? = unionBounds(ids.mapNotNull { rendered?.bounds?.get(it) })

    val selected = design.layers.firstOrNull { it.id == selectedId }

    PxPage(
        title = "Face studio", onBack = onBack,
        subtitle = "Layers become the background. Live values update on the watch.",
        actions = { PxIconButton(Icons.Filled.RestartAlt, "Start over", { FaceStudio.reset(); selectedId = null }) },
    ) {
        item {
            StudioCanvas(design, rendered, selectedId, onSelect = { selectedId = it }, onMove = ::moveBy)
        }
        item {
            val kb = fileSize?.let { (it + 1023) / 1024 }
            val max = FaceStudio.MAX_FILE / 1024
            Text(
                if (kb == null) "Measuring file size…" else "Face file: $kb KB of $max KB" + if (kb > max) " — too big, simplify the photo layers" else "",
                Modifier.fillMaxWidth().padding(top = 4.dp), style = PxType.Sub.copy(color = if ((kb ?: 0) > max) Color(0xFFB3261E) else Bright.Ink2),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }

        item { PxHeader("Add layer") }
        item {
            Chips {
                PxChip("Photo / PNG", false, { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Icons.Filled.Image)
                PxChip("Shape", false, { add(FaceStudio.newLayer(LayerKind.Shape)) }, Icons.Filled.Circle)
                PxChip("Text", false, { add(FaceStudio.newLayer(LayerKind.Text)) }, Icons.Filled.TextFields)
                PxChip("Icon", false, { add(FaceStudio.newLayer(LayerKind.Icon)) }, Icons.Filled.FavoriteBorder)
            }
        }
        val missing = LiveKind.entries.filter { !design.has(it) }
        if (missing.isNotEmpty()) {
            item { PxHeader("Add live value") }
            item { Chips { missing.forEach { k -> PxChip(k.title, false, { addLive(k) }, liveIcon(k)) } } }
        }

        if (selected != null) {
            item { PxHeader("Edit · ${selected.title}") }
            item {
                Inspector(
                    design, selected,
                    onChange = { f -> change(selected.id, f) },
                    onDesign = { f -> FaceStudio.update(f) },
                    onDelete = { FaceStudio.update { d -> d.copy(layers = d.layers.filter { it.id != selected.id }.dissolveLoneGroups()) }; selectedId = null },
                    onCentre = { horizontal ->
                        val ids = design.groupOf(selected.id)
                        boundsOf(ids)?.let { r -> if (horizontal) moveBy(ids, FaceStudio.C - r.centerX(), 0f) else moveBy(ids, 0f, FaceStudio.C - r.centerY()) }
                    },
                    onLink = { other ->
                        FaceStudio.update { d ->
                            val g = d.layers.firstOrNull { it.id == other }?.group ?: selected.group ?: FaceStudio.newId()
                            val old = selected.group
                            d.copy(layers = d.layers.map { if (it.id == selected.id || it.id == other || (old != null && it.group == old)) it.copy(group = g) else it })
                        }
                    },
                    onUnlink = {
                        FaceStudio.update { d -> d.copy(layers = d.layers.map { if (it.id == selected.id) it.copy(group = null) else it }.dissolveLoneGroups()) }
                    },
                    onDuplicate = {
                        val copy = selected.copy(id = FaceStudio.newId(), x = selected.x + 16, y = selected.y + 16, group = null)
                        FaceStudio.update { d -> d.copy(layers = d.layers.flatMap { if (it.id == selected.id) listOf(it, copy) else listOf(it) }) }
                        selectedId = copy.id
                    },
                )
            }
        }

        item { PxHeader("Layers") }
        item {
            LayerList(design, selectedId, onSelect = { selectedId = it }, onToggle = { id -> change(id) { it.copy(visible = !it.visible) } }, onMove = { id, up ->
                FaceStudio.update { d -> d.copy(layers = d.moved(id, up)) }
            })
        }

        item {
            Column(Modifier.padding(top = 8.dp)) {
                val sending = (status as? MoYoungFaceUpload.Status.Sending)?.percent
                PxButton(
                    when { busy && sending != null -> "Installing… $sending%"; busy -> "Preparing…"; else -> "Install on watch" },
                    {
                        busy = true; note = null
                        scope.launch {
                            val file = withContext(Dispatchers.Default) { FaceStudio.build(context, design).file }
                            if (file.size > FaceStudio.MAX_FILE) {
                                busy = false; note = "The face is ${file.size / 1024} KB; the watch takes up to ${FaceStudio.MAX_FILE / 1024} KB."
                                return@launch
                            }
                            val ok = MoYoungFaceUpload.installFaceFile(file)
                            busy = false
                            note = if (ok) "Your face is on the watch." else
                                "Couldn't install: " + ((MoYoungFaceUpload.status.value as? MoYoungFaceUpload.Status.Failed)?.reason ?: "unknown error")
                        }
                    },
                    Modifier.fillMaxWidth(), icon = Icons.Filled.Watch, enabled = connected && !busy, height = 52.dp,
                )
                Text(
                    note ?: if (connected) "Replaces the face in your watch's downloaded slot." else "Connect your watch to install.",
                    Modifier.padding(top = 10.dp, start = 4.dp), style = PxType.Sub,
                )
            }
        }
    }
}

// ---------- design list helpers ----------

private fun unionBounds(rs: List<RectF>): RectF? =
    if (rs.isEmpty()) null else RectF(rs.first()).also { u -> rs.drop(1).forEach { u.union(it) } }

/** A group with one layer left is no group. */
private fun List<Layer>.dissolveLoneGroups(): List<Layer> {
    val counts = mapNotNull { it.group }.groupingBy { it }.eachCount()
    return map { if (it.group != null && counts[it.group] == 1) it.copy(group = null) else it }
}

/** Static layers go just under the live ones (which the watch always draws on top). */
private fun FaceDesign.insertStatic(l: Layer): List<Layer> {
    val firstLive = layers.indexOfFirst { it.kind == LayerKind.Live }.let { if (it < 0) layers.size else it }
    return layers.take(firstLive) + l + layers.drop(firstLive)
}

/** Moves a layer one step up (towards the top) or down within its group; the background stays at the bottom. */
private fun FaceDesign.moved(id: Long, up: Boolean): List<Layer> {
    val i = layers.indexOfFirst { it.id == id }
    if (i < 0) return layers
    val j = if (up) i + 1 else i - 1
    if (j !in layers.indices) return layers
    val a = layers[i]; val b = layers[j]
    if (a.kind == LayerKind.Fill || b.kind == LayerKind.Fill) return layers
    if ((a.kind == LayerKind.Live) != (b.kind == LayerKind.Live)) return layers
    return layers.toMutableList().also { it[i] = b; it[j] = a }
}

// ---------- canvas ----------

@Composable
private fun StudioCanvas(
    design: FaceDesign,
    rendered: FaceStudio.Rendered?,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    onMove: (Set<Long>, Float, Float) -> Unit,
) {
    val current by rememberUpdatedState(rendered)
    val sel by rememberUpdatedState(selectedId)
    val latest by rememberUpdatedState(design)
    /** Guide lines showing what the dragged item snapped to (face px), while dragging. */
    var guideX by remember { mutableStateOf<Float?>(null) }
    var guideY by remember { mutableStateOf<Float?>(null) }
    var dragging by remember { mutableStateOf(false) }

    /** Topmost layer under a face point: live values first (always on top), then static layers top-down. */
    fun hit(x: Float, y: Float): Long? {
        val b = current?.bounds ?: return null
        val layers = latest.layers
        val order = layers.filter { it.kind == LayerKind.Live }.reversed() + layers.filter { it.kind != LayerKind.Live && it.kind != LayerKind.Fill }.reversed()
        return order.firstOrNull { it.visible && b[it.id]?.let { r -> RectF(r).apply { inset(-12f, -12f) }.contains(x, y) } == true }?.id
    }

    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            Modifier.size(300.dp).clip(CircleShape).background(Color.Black).border(8.dp, Color(0xFF2A2C30), CircleShape),
        ) {
            val k = FaceStudio.S / constraints.maxWidth.toFloat() // face px per screen px
            val snap = 10f // face px
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { o -> onSelect(hit(o.x * k, o.y * k)) } }
                    .pointerInput(Unit) {
                        var ids: Set<Long> = emptySet()
                        var start = RectF()          // group bounds when the drag began
                        var applied = Offset.Zero    // how far we have moved it so far
                        var raw = Offset.Zero        // how far the finger has moved
                        var xs = listOf<Float>(); var ys = listOf<Float>()
                        detectDragGestures(
                            onDragStart = { o ->
                                val id = hit(o.x * k, o.y * k) ?: sel
                                ids = id?.let { latest.groupOf(it) } ?: emptySet()
                                id?.let(onSelect)
                                start = unionBounds(ids.mapNotNull { current?.bounds?.get(it) }) ?: RectF()
                                applied = Offset.Zero; raw = Offset.Zero; dragging = ids.isNotEmpty()
                                // Snap targets: the face centre, plus the centres of every other item (group).
                                val others = latest.layers.filter { it.id !in ids && it.visible && it.kind != LayerKind.Fill }
                                    .groupBy { it.group ?: -it.id }.values
                                    .mapNotNull { g -> unionBounds(g.mapNotNull { current?.bounds?.get(it.id) }) }
                                xs = listOf(FaceStudio.C) + others.map { it.centerX() }
                                ys = listOf(FaceStudio.C) + others.map { it.centerY() }
                            },
                            onDrag = { change, d ->
                                if (ids.isEmpty()) return@detectDragGestures
                                change.consume()
                                raw += Offset(d.x * k, d.y * k)
                                val cx = start.centerX() + raw.x; val cy = start.centerY() + raw.y
                                val sx = xs.minByOrNull { kotlin.math.abs(it - cx) }?.takeIf { kotlin.math.abs(it - cx) < snap }
                                val sy = ys.minByOrNull { kotlin.math.abs(it - cy) }?.takeIf { kotlin.math.abs(it - cy) < snap }
                                guideX = sx; guideY = sy
                                val want = Offset((sx ?: cx) - start.centerX(), (sy ?: cy) - start.centerY())
                                val step = want - applied
                                if (step != Offset.Zero) { onMove(ids, step.x, step.y); applied = want }
                            },
                            onDragEnd = { ids = emptySet(); guideX = null; guideY = null; dragging = false },
                            onDragCancel = { ids = emptySet(); guideX = null; guideY = null; dragging = false },
                        )
                    },
            ) {
                rendered?.let { Image(it.preview.asImageBitmap(), "Face preview", Modifier.fillMaxSize()) }
                val group = selectedId?.let { design.groupOf(it) } ?: emptySet()
                val gb = unionBounds(group.mapNotNull { rendered?.bounds?.get(it) })
                val r = selectedId?.let { rendered?.bounds?.get(it) }
                Canvas(Modifier.fillMaxSize()) {
                    val s = size.width / FaceStudio.S
                    val blue = Color(0xFFA8C7FA)
                    // Faint centre cross while dragging, bright line when snapped.
                    if (dragging) {
                        val faint = Color.White.copy(alpha = 0.18f)
                        drawLine(faint, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 1.dp.toPx())
                        drawLine(faint, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
                    }
                    val snapColor = Color(0xFFFF6FB5)
                    guideX?.let { drawLine(snapColor, Offset(it * s, 0f), Offset(it * s, size.height), 1.5.dp.toPx()) }
                    guideY?.let { drawLine(snapColor, Offset(0f, it * s), Offset(size.width, it * s), 1.5.dp.toPx()) }
                    if (gb != null && group.size > 1) drawRect(
                        blue.copy(alpha = 0.6f), topLeft = Offset((gb.left - 10) * s, (gb.top - 10) * s), size = Size((gb.width() + 20) * s, (gb.height() + 20) * s),
                        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))),
                    )
                    if (r != null) drawRect(
                        blue, topLeft = Offset((r.left - 6) * s, (r.top - 6) * s), size = Size((r.width() + 12) * s, (r.height() + 12) * s),
                        style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                    )
                }
            }
        }
    }
}

// ---------- inspector ----------

@Composable
private fun Inspector(
    design: FaceDesign,
    l: Layer,
    onChange: ((Layer) -> Layer) -> Unit,
    onDesign: ((FaceDesign) -> FaceDesign) -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onCentre: (horizontal: Boolean) -> Unit,
    onLink: (Long) -> Unit,
    onUnlink: () -> Unit,
) {
    PxCard(padding = 16.dp) {
        when (l.kind) {
            LayerKind.Fill -> {
                Label("Top colour"); Swatches(l.color) { c -> onChange { it.copy(color = c) } }
                Label("Bottom colour"); Swatches(l.color2) { c -> onChange { it.copy(color2 = c) } }
                SliderRow("Gradient angle", l.rotation, -180f..180f) { v -> onChange { it.copy(rotation = v) } }
            }
            LayerKind.Live -> LiveInspector(design, l.live!!, onDesign)
            else -> {
                when (l.kind) {
                    LayerKind.Image -> SliderRow("Size", l.scale, 0.1f..3f) { v -> onChange { it.copy(scale = v) } }
                    LayerKind.Shape -> {
                        Chips { ShapeKind.entries.forEach { s -> PxChip(s.title, l.shape == s, { onChange { it.copy(shape = s) } }) } }
                        SliderRow(if (l.shape == ShapeKind.Rect) "Width" else "Radius", l.size, 4f..240f) { v -> onChange { it.copy(size = v) } }
                        if (l.shape == ShapeKind.Rect) SliderRow("Height", l.height, 2f..240f) { v -> onChange { it.copy(height = v) } }
                        SliderRow(if (l.shape == ShapeKind.Circle || l.shape == ShapeKind.Rect) "Outline (0 = filled)" else "Thickness", l.stroke, 0f..60f) { v -> onChange { it.copy(stroke = v) } }
                        if (l.shape == ShapeKind.Arc) SliderRow("Arc length", l.sweep, 5f..360f) { v -> onChange { it.copy(sweep = v) } }
                    }
                    LayerKind.Text -> {
                        OutlinedTextField(l.text, { t -> onChange { it.copy(text = t.take(40)) } }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Text") })
                        Spacer(Modifier.height(8.dp))
                        FacePicker(l.face) { f -> onChange { it.copy(face = f) } }
                        SliderRow("Size", l.size, 8f..180f) { v -> onChange { it.copy(size = v) } }
                    }
                    LayerKind.Icon -> {
                        Chips { IconKind.entries.forEach { k -> PxChip(k.title, l.icon == k, { onChange { it.copy(icon = k) } }) } }
                        SliderRow("Size", l.size, 8f..200f) { v -> onChange { it.copy(size = v) } }
                    }
                    else -> Unit
                }
                if (l.kind != LayerKind.Image) {
                    Label("Colour"); Swatches(l.color) { c -> onChange { it.copy(color = c) } }
                }
                if (l.kind == LayerKind.Shape && l.shape == ShapeKind.Arc) {
                    Label("Track"); Swatches(l.color2, allowNone = true) { c -> onChange { it.copy(color2 = c) } }
                }
                SliderRow("Rotation", l.rotation, -180f..180f) { v -> onChange { it.copy(rotation = v) } }
                SliderRow("Opacity", l.opacity, 0f..1f, percent = true) { v -> onChange { it.copy(opacity = v) } }
            }
        }
        if (l.kind != LayerKind.Fill) {
            val mates = design.layers.filter { l.group != null && it.group == l.group && it.id != l.id }
            Label("Moves with")
            if (mates.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(mates.joinToString { it.title }, Modifier.weight(1f), style = PxType.Body)
                PxButton("Unlink", onUnlink, style = PxButtonStyle.Outlined, icon = Icons.Filled.LinkOff, height = 36.dp)
            } else {
                Text("Nothing yet. Link it to another item so they move and centre together:", Modifier.padding(bottom = 6.dp), style = PxType.Sub)
                Chips {
                    design.layers.filter { it.id != l.id && it.kind != LayerKind.Fill }.forEach { o ->
                        PxChip(o.title, false, { onLink(o.id) }, Icons.Filled.Link)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PxButton("Centre", { onCentre(true) }, style = PxButtonStyle.Tonal, icon = Icons.Filled.AlignHorizontalCenter, height = 40.dp)
                PxButton("Middle", { onCentre(false) }, style = PxButtonStyle.Tonal, icon = Icons.Filled.AlignVerticalCenter, height = 40.dp)
                Spacer(Modifier.weight(1f))
                if (l.kind != LayerKind.Live) PxIconButton(Icons.Filled.ContentCopy, "Duplicate", onDuplicate, tone = Bright.BlueSoft, ink = Bright.OnBlueSoft)
                PxIconButton(Icons.Filled.Delete, "Delete layer", onDelete, tone = Tone.Red.bg, ink = Tone.Red.ink)
            }
        }
    }
}

@Composable
private fun LiveInspector(design: FaceDesign, k: LiveKind, onDesign: ((FaceDesign) -> FaceDesign) -> Unit) {
    fun style(f: (NumberStyle) -> NumberStyle) = onDesign { d ->
        when {
            k == LiveKind.Time -> d.copy(time = f(d.time))
            k == LiveKind.Date -> d.copy(date = f(d.date))
            else -> d.copy(stats = f(d.stats))
        }
    }
    val s = when { k == LiveKind.Time -> design.time; k == LiveKind.Date -> design.date; else -> design.stats }
    if (k.isStat) Text(
        "Heart rate, steps, calories and battery share one number style: the watch file has one font for them.",
        Modifier.padding(bottom = 8.dp), style = PxType.Sub,
    )
    FacePicker(s.face) { f -> style { it.copy(face = f) } }
    SliderRow("Size", s.size, if (k == LiveKind.Time) 48f..200f else 14f..72f) { v -> style { it.copy(size = v) } }
    if (k == LiveKind.Time) {
        Label("Hours"); Swatches(s.color) { c -> style { it.copy(color = c) } }
        Label("Minutes"); Swatches(s.color2) { c -> style { it.copy(color2 = c) } }
        ToggleRow("Hours above minutes", design.timeStacked) { v -> onDesign { it.copy(timeStacked = v) } }
        if (!design.timeStacked) ToggleRow("Colon", design.colon) { v -> onDesign { it.copy(colon = v) } }
    } else {
        Label("Colour"); Swatches(s.color) { c -> style { it.copy(color = c, color2 = c) } }
    }
    if (k.isStat) {
        Label("Alignment")
        Chips { StatAlign.entries.forEach { a -> PxChip(a.title, design.statAlign == a, { onDesign { it.copy(statAlign = a) } }) } }
    }
}

// ---------- layer list ----------

@Composable
private fun LayerList(design: FaceDesign, selectedId: Long?, onSelect: (Long) -> Unit, onToggle: (Long) -> Unit, onMove: (Long, Boolean) -> Unit) {
    PxGroup {
        design.layers.reversed().forEach { l ->
            val sel = l.id == selectedId
            val inGroup = selectedId != null && l.group != null && design.layers.firstOrNull { it.id == selectedId }?.group == l.group
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (sel) Bright.BlueSoft else if (inGroup) Bright.BlueSoft.copy(alpha = 0.45f) else Bright.Card)
                    .clickable { onSelect(l.id) }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PxIcon(layerIcon(l), if (l.kind == LayerKind.Live) Tone.Green else Tone.Blue, size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(l.title, style = PxType.Body, maxLines = 1)
                    val mates = design.layers.filter { l.group != null && it.group == l.group && it.id != l.id }
                    val kind = if (l.kind == LayerKind.Live) "Live · always on top" else if (l.kind == LayerKind.Fill) "Bottom layer" else "Static"
                    Text(if (mates.isEmpty()) kind else "$kind · with ${mates.joinToString { it.title }}", style = PxType.Small, maxLines = 1)
                }
                if (l.kind != LayerKind.Fill) {
                    SmallIcon(Icons.Filled.KeyboardArrowUp, "Move up") { onMove(l.id, true) }
                    SmallIcon(Icons.Filled.KeyboardArrowDown, "Move down") { onMove(l.id, false) }
                    SmallIcon(if (l.visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, "Show or hide") { onToggle(l.id) }
                }
            }
        }
    }
}

private fun layerIcon(l: Layer): ImageVector = when (l.kind) {
    LayerKind.Fill -> Icons.Filled.Gradient
    LayerKind.Image -> Icons.Filled.Image
    LayerKind.Shape -> Icons.Filled.Circle
    LayerKind.Text -> Icons.Filled.TextFields
    LayerKind.Icon -> Icons.Filled.FavoriteBorder
    LayerKind.Live -> liveIcon(l.live!!)
}

private fun liveIcon(k: LiveKind): ImageVector = when (k) {
    LiveKind.Time -> Icons.Filled.Schedule
    LiveKind.Date -> Icons.Filled.CalendarToday
    LiveKind.HeartRate -> Icons.Filled.Favorite
    LiveKind.Steps -> Icons.Filled.DirectionsWalk
    LiveKind.Kcal -> Icons.Filled.LocalFireDepartment
    LiveKind.Battery -> Icons.Filled.BatteryFull
}

// ---------- small controls ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(top = 10.dp, bottom = 6.dp), style = PxType.Label)

@Composable
private fun SmallIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = Bright.Ink2, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Swatches(selected: Int, allowNone: Boolean = false, onPick: (Int) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (allowNone) item {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Bright.Tile)
                    .border(if (android.graphics.Color.alpha(selected) == 0) 3.dp else 1.dp, if (android.graphics.Color.alpha(selected) == 0) Bright.BlueDeep else Bright.Track, CircleShape)
                    .clickable { onPick(0) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Block, "None", tint = Bright.Ink3, modifier = Modifier.size(18.dp)) }
        }
        items(FaceStudio.Palette) { c ->
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) Bright.BlueDeep else Bright.Track, CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}

@Composable
private fun FacePicker(face: NumberFace, onPick: (NumberFace) -> Unit) {
    Label("Font")
    Chips { NumberFace.entries.forEach { f -> PxChip(f.title, f == face, { onPick(f) }) } }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, percent: Boolean = false, onChange: (Float) -> Unit) {
    Column(Modifier.padding(top = 6.dp)) {
        Row {
            Text(label, Modifier.weight(1f), style = PxType.Label)
            Text(if (percent) "${(value * 100).toInt()}%" else if (range.endInclusive <= 5f) "%.2f×".format(value) else value.toInt().toString(), style = PxType.Sub)
        }
        Slider(
            value.coerceIn(range), onChange, valueRange = range,
            colors = SliderDefaults.colors(thumbColor = Bright.BlueDeep, activeTrackColor = Bright.BlueDeep, inactiveTrackColor = Bright.Track),
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = PxType.Body)
        PxSwitch(checked, onChange)
    }
}

/** Entry card for the dial center: preview of the current studio design and a button into the studio. */
@Composable
fun FaceStudioCard(onOpen: () -> Unit) {
    val context = LocalContext.current
    val design by FaceStudio.design.collectAsState()
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(design) { preview = withContext(Dispatchers.Default) { FaceStudio.render(context, design).preview } }
    PxCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(84.dp).clip(CircleShape).background(Color.Black)) {
                preview?.let { Image(it.asImageBitmap(), "Your studio face", Modifier.fillMaxSize()) }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Face studio", style = PxType.Title)
                Text("Stack photos, shapes, text and icons, then place live time, heart rate, steps and more.", style = PxType.Sub)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = Bright.Ink3)
        }
    }
}
