package com.pulsefit.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pulsefit.app.watch.MoYoungFaceUpload
import com.pulsefit.app.watch.PixelFaces
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pick a Pixel-style design and accent, see it, and install it as a real face on the watch. */
@Composable
fun PixelFacesCard(connected: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var design by remember { mutableStateOf(PixelFaces.Design.Active) }
    var accent by remember { mutableStateOf(PixelFaces.Accent.Blue) }
    val previews = remember { mutableStateMapOf<Pair<PixelFaces.Design, PixelFaces.Accent>, Bitmap>() }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val status by MoYoungFaceUpload.status.collectAsState()

    LaunchedEffect(accent) {
        PixelFaces.Design.entries.forEach { d ->
            if (previews[d to accent] == null) previews[d to accent] = withContext(Dispatchers.Default) { PixelFaces.preview(context, d, accent) }
        }
    }

    PxCard(padding = 0.dp) {
        // Big preview of the selected face.
        Box(Modifier.fillMaxWidth().padding(top = 20.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(212.dp).clip(CircleShape).background(Color.Black).border(6.dp, Color(0xFF2A2C30), CircleShape)) {
                previews[design to accent]?.let { Image(it.asImageBitmap(), design.title, Modifier.fillMaxSize()) }
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(design.title, style = PxType.Title)
            Text(design.subtitle, style = PxType.Sub)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(PixelFaces.Design.entries.toList()) { d ->
                val sel = d == design
                Column(
                    Modifier.clip(RoundedCornerShape(18.dp)).clickable { design = d; note = null }.padding(2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(76.dp).clip(CircleShape).background(Color.Black)
                            .border(if (sel) 3.dp else 1.dp, if (sel) Bright.BlueDeep else Color(0xFFDDE1EA), CircleShape),
                    ) { previews[d to accent]?.let { Image(it.asImageBitmap(), d.title, Modifier.fillMaxSize().padding(3.dp).clip(CircleShape)) } }
                    Spacer(Modifier.height(6.dp))
                    Text(d.title, style = PxType.Small.copy(color = if (sel) Bright.BlueDeep else Bright.Ink2))
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PixelFaces.Accent.entries.forEach { a ->
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Color(a.color))
                        .border(if (a == accent) 3.dp else 0.dp, Bright.BlueDeep, CircleShape)
                        .clickable { accent = a; note = null },
                )
            }
        }
        Column(Modifier.padding(16.dp)) {
            val sending = (status as? MoYoungFaceUpload.Status.Sending)?.percent
            PxButton(
                when {
                    busy && sending != null -> "Installing… $sending%"
                    busy -> "Preparing…"
                    else -> "Install on watch"
                },
                {
                    busy = true; note = null
                    scope.launch {
                        val file = withContext(Dispatchers.Default) { PixelFaces.build(context, design, accent).file }
                        val ok = MoYoungFaceUpload.installFaceFile(file)
                        busy = false
                        note = if (ok) "${design.title} is on your watch" else
                            "Couldn't install: " + ((MoYoungFaceUpload.status.value as? MoYoungFaceUpload.Status.Failed)?.reason ?: "unknown error")
                    }
                },
                Modifier.fillMaxWidth(), icon = Icons.Filled.Watch, enabled = connected && !busy, height = 52.dp,
            )
            Text(
                note ?: if (connected) "Replaces the face in your watch's downloaded slot. Numbers update live on the watch."
                else "Connect your watch to install.",
                Modifier.padding(top = 10.dp, start = 4.dp), style = PxType.Sub,
            )
        }
    }
}
