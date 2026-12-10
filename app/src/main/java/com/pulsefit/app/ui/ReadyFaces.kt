package com.pulsefit.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pulsefit.app.watch.MoYoungFaceUpload
import com.pulsefit.app.watch.StyleDials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Previews are drawn once per app run and shared by every screen showing the gallery. */
private object ReadyFaceCache {
    val previews = mutableStateMapOf<String, Bitmap>()
    val lock = Mutex()
}

/**
 * Ready-made analog faces (real moving hands), three to a row. Tapping one builds its face file and installs it
 * on the watch straight away.
 */
@Composable
fun ReadyFacesGrid(connected: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installing by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val status by MoYoungFaceUpload.status.collectAsState()

    LaunchedEffect(Unit) {
        ReadyFaceCache.lock.withLock {
            StyleDials.presets.forEach { p ->
                if (ReadyFaceCache.previews[p.id] == null) {
                    val bmp = withContext(Dispatchers.Default) {
                        Bitmap.createScaledBitmap(StyleDials.preview(context, p), 240, 240, true)
                    }
                    ReadyFaceCache.previews[p.id] = bmp
                }
            }
        }
    }

    fun apply(p: StyleDials.Preset) {
        if (installing != null) return
        if (!connected) { note = "Connect your watch to apply a face."; return }
        installing = p.id; note = null
        scope.launch {
            val file = withContext(Dispatchers.Default) { StyleDials.build(context, p).file }
            val ok = MoYoungFaceUpload.installFaceFile(file)
            installing = null
            note = if (ok) "${p.title} is on your watch." else
                "Couldn't apply: " + ((MoYoungFaceUpload.status.value as? MoYoungFaceUpload.Status.Failed)?.reason ?: "unknown error")
        }
    }

    Column(modifier) {
        StyleDials.presets.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { p ->
                    val busy = installing == p.id
                    Column(
                        Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).clickable { apply(p) }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(Color.Black)
                                .border(if (busy) 3.dp else 1.dp, if (busy) Bright.BlueDeep else Bright.Track, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            ReadyFaceCache.previews[p.id]?.let { Image(it.asImageBitmap(), p.title, Modifier.fillMaxSize().padding(3.dp).clip(CircleShape)) }
                                ?: CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Bright.Ink3)
                            if (busy) Box(Modifier.fillMaxSize().clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                                val pct = (status as? MoYoungFaceUpload.Status.Sending)?.percent
                                Text(if (pct != null) "$pct%" else "…", style = PxType.Title.copy(color = Color.White))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(p.title, style = PxType.Small.copy(color = Bright.Ink2), textAlign = TextAlign.Center, maxLines = 1)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text(
            note ?: if (connected) "Tap a face to apply it. The watch moves the hands and shows the date live."
            else "Connect your watch, then tap a face to apply it.",
            Modifier.padding(top = 6.dp, start = 4.dp), style = PxType.Sub,
        )
    }
}
