package com.pulsefit.app.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pulsefit.app.ble.ConnectionState
import com.pulsefit.app.ble.FoundDevice
import com.pulsefit.app.ble.WatchManager
import com.pulsefit.app.ble.WatchState
import com.pulsefit.app.notify.NotificationHub
import com.pulsefit.app.watch.Complication
import com.pulsefit.app.watch.FaceId
import com.pulsefit.app.watch.FaceStore
import com.pulsefit.app.watch.MoYoungFaceUpload
import com.pulsefit.app.watch.MoYoungStack
import com.pulsefit.app.watch.TimePosition
import com.pulsefit.app.watch.WatchLink
import kotlinx.coroutines.launch

/** Watch page, laid out like the Pixel Watch app: the watch itself on top, then faces, then grouped settings. */
/** Full: everything. Pair: search and connect. Faces: the dial center (faces, photo face, Pixel faces). */
enum class WatchMode { Full, Pair, Faces }

@Composable
fun WatchScreen(
    faceData: FaceData,
    onOpenNotifications: () -> Unit,
    onBack: (() -> Unit)? = null,
    mode: WatchMode = WatchMode.Full,
    onOpenStudio: (() -> Unit)? = null,
) {
    val watch by WatchManager.state.collectAsState()
    val scanning by WatchManager.scanning.collectAsState()
    val devices by WatchManager.devices.collectAsState()
    val selectedFace by FaceStore.selected.collectAsState()
    val custom by FaceStore.custom.collectAsState()
    val photo by FaceStore.photo.collectAsState()
    val feed by NotificationHub.feed.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showUnnamed by rememberSaveable { mutableStateOf(false) }
    var showDevices by rememberSaveable { mutableStateOf(mode == WatchMode.Pair) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var btOn by remember { mutableStateOf(WatchManager.isBluetoothOn()) }
    var granted by remember { mutableStateOf(WatchManager.hasPermissions()) }
    var pendingScan by remember { mutableStateOf(false) }
    var faceNote by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }

    val enableBt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        btOn = WatchManager.isBluetoothOn()
        if (btOn && pendingScan) { pendingScan = false; WatchManager.startScan() }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = WatchManager.hasPermissions()
        btOn = WatchManager.isBluetoothOn()
        if (granted && pendingScan) {
            if (btOn) { pendingScan = false; WatchManager.startScan() }
            else runCatching { enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { FaceStore.setPhoto(context, uri) }
    }

    fun scan() {
        showDevices = true
        granted = WatchManager.hasPermissions()
        btOn = WatchManager.isBluetoothOn()
        when {
            !granted -> { pendingScan = true; permLauncher.launch(WatchManager.requiredPermissions()) }
            !btOn -> { pendingScan = true; runCatching { enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) } }
            else -> WatchManager.startScan()
        }
    }

    fun install() {
        val pic = photo
        faceNote = when {
            !WatchLink.isConnected -> "Connect your watch first."
            WatchLink.stack.canInstallFaces && selectedFace == FaceId.Photo && pic != null -> {
                uploading = true
                scope.launch {
                    val progress = launch {
                        MoYoungFaceUpload.status.collect { st ->
                            if (st is MoYoungFaceUpload.Status.Sending) faceNote = "Sending to your watch… ${st.percent}%"
                        }
                    }
                    val ok = MoYoungFaceUpload.upload(pic, custom.textColor.toInt())
                    progress.cancel()
                    uploading = false
                    faceNote = if (ok) "Installed. Your watch is showing your photo now."
                    else "Couldn't install: " + ((MoYoungFaceUpload.status.value as? MoYoungFaceUpload.Status.Failed)?.reason ?: "unknown error")
                }
                "Sending to your watch…"
            }
            WatchLink.stack.canInstallFaces && selectedFace == FaceId.Photo -> "Choose a photo first."
            watch.moYoung -> "This watch takes photo faces. Pick \"My photo\", choose a photo, then install."
            else -> "Installing faces on this watch isn't supported yet. Your choice is saved."
        }
    }

    DisposableEffect(Unit) { onDispose { WatchManager.stopScan() } }
    LaunchedEffect(watch.connection) { btOn = WatchManager.isBluetoothOn() }
    LaunchedEffect(watch.address) { if (watch.address == null) showDevices = true }

    val visible = devices.filter { showUnnamed || it.name != null || it.paired }
        .filter { it.address != watch.address || watch.connection == ConnectionState.Disconnected }
    val connected = watch.connection == ConnectionState.Connected

    val title = when (mode) { WatchMode.Pair -> "Search wearable device"; WatchMode.Faces -> "Dial center"; else -> "" }
    PxPage(title = title, onBack = onBack) {
        if (mode == WatchMode.Full) item {
            WatchHero(
                watch, selectedFace, faceData, custom, photo,
                onReconnect = { if (granted) WatchManager.reconnectSaved(force = true) else scan() },
                onPair = ::scan,
            )
        }

        if (!btOn && granted) item {
            PxBanner(
                Icons.Filled.BluetoothDisabled, "Bluetooth is off", "Turn it on to reach your watch.", Tone.Red,
                action = "Turn on", onAction = { runCatching { enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) } },
            )
        }

        if (mode != WatchMode.Pair && watch.moYoung && connected) item {
            PxGroup {
                PxBlock {
                    Text("Showing on your watch", style = PxType.Body)
                    Text("Switch between the faces already on ${watch.name ?: "your watch"}.", style = PxType.Sub)
                    Spacer(Modifier.height(12.dp))
                    val slots = listOf("Photo", "Face 1", "Face 2", "Face 3", "Face 4", "Installed")
                    val current = ((watch.faceSlot ?: 2) - 1).coerceIn(0, slots.lastIndex)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(slots.size) { i -> PxChip(slots[i], i == current, { MoYoungStack.showFace(i + 1) }) }
                    }
                }
            }
        }

        // ── Dial center: your own studio face first, then the ready-made faces ──
        if (mode != WatchMode.Pair && onOpenStudio != null && (watch.moYoung || mode == WatchMode.Faces)) {
            item { PxHeader("Design your own") }
            item { FaceStudioCard(onOpenStudio) }
        }
        if (mode != WatchMode.Pair && watch.moYoung) {
            item { PxHeader("Ready-made faces") }
            item { ReadyFacesGrid(connected) }
            item { PxHeader("Pixel faces") }
            item { PixelFacesCard(connected) }
        }

        // ── Watch faces (watch page only; the dial center uses the studio instead) ──
        if (mode == WatchMode.Full) item { PxHeader("Watch faces") }
        if (mode == WatchMode.Full) item {
            PxCard(padding = 0.dp) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(FaceId.entries.toList()) { f ->
                        val sel = f == selectedFace
                        Column(
                            Modifier.clip(RoundedCornerShape(20.dp)).clickable { FaceStore.select(f); faceNote = null }.padding(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(100.dp)
                                    .border(if (sel) 3.dp else 1.dp, if (sel) Bright.BlueDeep else Color(0xFFDDE1EA), CircleShape)
                                    .padding(6.dp),
                            ) { WatchFacePreview(f, faceData, 88.dp, custom = custom, photo = photo, bezel = false) }
                            Spacer(Modifier.height(8.dp))
                            Text(f.title, style = PxType.Label.copy(color = if (sel) Bright.BlueDeep else Bright.Ink2))
                        }
                    }
                }
                if (selectedFace == FaceId.Photo) {
                    PhotoFaceEditor(onPickPhoto = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                }
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    PxButton(
                        if (uploading) "Installing…" else "Install on watch", ::install,
                        Modifier.fillMaxWidth(), icon = Icons.Filled.Watch, enabled = !uploading, height = 52.dp,
                    )
                    faceNote?.let { Text(it, Modifier.padding(top = 10.dp, start = 4.dp), style = PxType.Sub) }
                }
            }
        }
        // ── Watch settings ──
        if (mode == WatchMode.Full) item { PxHeader("Watch") }
        if (mode == WatchMode.Full) item {
            PxGroup {
                PxRow(
                    "Notifications",
                    if (NotificationHub.hasAccess(context)) "Choose which apps reach your watch" else "Allow access to show them on your watch",
                    Icons.Filled.Notifications, Tone.Amber, onClick = onOpenNotifications,
                )
                PxRow(
                    "Battery",
                    watch.batteryPercent?.let { "$it% · reported by the watch" } ?: if (connected) "Waiting for the watch" else "Connect to see battery",
                    Icons.Filled.BatteryFull, Tone.Green,
                    trailing = watch.batteryPercent?.let { b -> { BatteryBar(b) } },
                )
                if (watch.address != null) PxRow(
                    "About this watch",
                    listOfNotNull(watch.model, watch.firmware).joinToString(" · ").ifBlank { watch.address },
                    Icons.Filled.Info, Tone.Grey,
                    onClick = { showDetails = !showDetails },
                    trailing = { Icon(if (showDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Bright.Ink3) },
                )
                AnimatedVisibility(showDetails && watch.address != null) {
                    PxBlock {
                        DetailRow("Address", watch.address ?: "-")
                        watch.manufacturer?.let { DetailRow("Maker", it) }
                        watch.model?.let { DetailRow("Model", it) }
                        watch.firmware?.let { DetailRow("Firmware", it) }
                        DetailRow("Protocol", if (watch.moYoung) "MoYoung (CRP)" else "Standard Bluetooth")
                        if (watch.services.isNotEmpty()) DetailRow("Services", watch.services.joinToString("\n"))
                    }
                }
            }
        }

        // ── Everything else My Health offers for this watch ──
        if (mode == WatchMode.Full && watch.moYoung) watchFeatureItems()

        // ── Devices ──
        if (mode != WatchMode.Faces) item { PxHeader(if (watch.address == null) "Pair your watch" else "Devices", action = if (watch.address != null) (if (showDevices) "Hide" else "Show") else null, onAction = { showDevices = !showDevices }) }
        if (mode != WatchMode.Faces && showDevices) {
            item {
                PxGroup {
                    PxRow(
                        if (scanning) "Scanning…" else "Pair a new watch",
                        "Wake your watch and keep it close",
                        Icons.Filled.Add, Tone.Blue,
                        onClick = { if (scanning) WatchManager.stopScan() else scan() },
                        trailing = if (scanning) ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Bright.BlueDeep) }) else null,
                    )
                    visible.forEach { d ->
                        DeviceRow(d, enabled = watch.connection == ConnectionState.Disconnected || watch.address != d.address) {
                            WatchManager.connect(d.device, d.name)
                        }
                    }
                    PxRow("Show unnamed devices", if (!showUnnamed && devices.size > visible.size) "${devices.size - visible.size} hidden" else null, Icons.Filled.Bluetooth, Tone.Grey,
                        trailing = { PxSwitch(showUnnamed) { showUnnamed = it } })
                }
            }
        }
        watch.message?.takeIf { watch.connection == ConnectionState.Disconnected }?.let { msg ->
            item { PxBanner(Icons.Filled.ErrorOutline, "Couldn't connect", msg, Tone.Red) }
        }
    }
}

@Composable
private fun WatchHero(
    watch: WatchState,
    face: FaceId,
    data: FaceData,
    custom: com.pulsefit.app.watch.CustomDial,
    photo: android.graphics.Bitmap?,
    onReconnect: () -> Unit,
    onPair: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(250.dp).background(Brush.radialGradient(listOf(Bright.BlueSoft, Color.Transparent)), CircleShape))
            WatchFacePreview(face, data, 200.dp, custom = custom, photo = photo)
        }
        Spacer(Modifier.height(12.dp))
        Text(watch.name ?: "No watch yet", style = PxType.Display)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (watch.connection) {
                ConnectionState.Connected -> PxStatus("Connected", Tone.Green)
                ConnectionState.Disconnected -> PxStatus(if (watch.address == null) "Not paired" else "Disconnected", Tone.Grey)
                else -> PxStatus(watch.message ?: "Connecting…", Tone.Amber)
            }
            watch.batteryPercent?.takeIf { watch.connection == ConnectionState.Connected }?.let { PxStatus("$it%", if (it <= 20) Tone.Red else Tone.Blue) }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                watch.address == null -> PxButton("Pair a watch", onPair, icon = Icons.Filled.Add)
                watch.connection == ConnectionState.Disconnected -> PxButton("Reconnect", onReconnect, icon = Icons.Filled.Refresh)
                else -> PxButton("Disconnect", { WatchManager.disconnect() }, style = PxButtonStyle.Tonal)
            }
            if (watch.address != null) PxButton("Forget", { WatchManager.forget() }, style = PxButtonStyle.Outlined)
        }
    }
}

@Composable
private fun BatteryBar(percent: Int) {
    Box(Modifier.width(44.dp).height(8.dp).clip(RoundedCornerShape(50)).background(Bright.Track)) {
        Box(
            Modifier.fillMaxWidth(percent.coerceIn(0, 100) / 100f).height(8.dp).clip(RoundedCornerShape(50))
                .background(if (percent <= 20) Color(0xFFB3261E) else Color(0xFF1E8E3E)),
        )
    }
}

@Composable
private fun PhotoFaceEditor(onPickPhoto: () -> Unit) {
    val c by FaceStore.custom.collectAsState()
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEDEFF4)))
        Spacer(Modifier.height(16.dp))
        PxButton(if (c.hasPhoto) "Change photo" else "Choose photo", onPickPhoto, icon = Icons.Filled.Photo, style = PxButtonStyle.Tonal)
        Spacer(Modifier.height(16.dp))
        Text("Time position", style = PxType.Label)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimePosition.entries.forEach { p -> PxChip(p.name, c.timePosition == p, { FaceStore.updateCustom(c.copy(timePosition = p)) }) }
        }
        Spacer(Modifier.height(14.dp))
        ComplicationPicker("Above the time", c.top) { FaceStore.updateCustom(c.copy(top = it)) }
        Spacer(Modifier.height(14.dp))
        ComplicationPicker("Below the time", c.bottom) { FaceStore.updateCustom(c.copy(bottom = it)) }
        Spacer(Modifier.height(14.dp))
        Text("Text colour", style = PxType.Label)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(0xFFFFFFFF, 0xFF000000, 0xFFB7F34A, 0xFF2EF2E0, 0xFFFF5D8F, 0xFFFFB13B).forEach { col ->
                val sel = c.textColor == col
                Box(
                    Modifier.size(36.dp).border(if (sel) 2.dp else 0.dp, if (sel) Bright.BlueDeep else Color.Transparent, CircleShape).padding(3.dp)
                        .clip(CircleShape).background(Color(col)).border(1.dp, Color(0xFFC4C6D0), CircleShape)
                        .clickable { FaceStore.updateCustom(c.copy(textColor = col)) },
                )
            }
        }
    }
}

@Composable
private fun ComplicationPicker(label: String, value: Complication, onPick: (Complication) -> Unit) {
    Text(label, style = PxType.Label)
    Spacer(Modifier.height(8.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(Complication.entries.toList()) { c -> PxChip(c.label, c == value, { onPick(c) }) }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = PxType.Sub, modifier = Modifier.width(96.dp))
        Text(value, style = PxType.Sub.copy(color = Bright.Ink))
    }
}

@Composable
private fun DeviceRow(d: FoundDevice, enabled: Boolean, onConnect: () -> Unit) {
    val level = d.rssi?.let { r -> when { r >= -60 -> "Very close"; r >= -70 -> "Close"; r >= -80 -> "Nearby"; else -> "Far" } }
    PxRow(
        d.name ?: "Unnamed device",
        listOfNotNull(if (d.paired) "Paired" else null, level).joinToString(" · ").ifBlank { null },
        Icons.Filled.Watch, if (d.paired) Tone.Teal else Tone.Grey,
        trailing = { PxButton("Connect", onConnect, style = PxButtonStyle.Tonal, enabled = enabled, height = 40.dp) },
    )
}
