package com.pulsefit.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pulsefit.app.notify.AppNotice
import com.pulsefit.app.notify.Delivery
import com.pulsefit.app.notify.NotificationHub
import com.pulsefit.app.watch.MessageType
import com.pulsefit.app.watch.WatchLink
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun NotificationsScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val feed by NotificationHub.feed.collectAsState()
    val apps by NotificationHub.apps.collectAsState()
    val mirroring by NotificationHub.mirroring.collectAsState()
    val nowPlaying by NotificationHub.nowPlaying.collectAsState()
    val connected by NotificationHub.listenerConnected.collectAsState()
    var access by remember { mutableStateOf(NotificationHub.hasAccess(context)) }
    LaunchedEffect(connected) { access = NotificationHub.hasAccess(context) }
    val canSend = WatchLink.isConnected && WatchLink.stack.canPushMessages

    PxPage(title = "Notifications", onBack = onBack, subtitle = "Choose what reaches your watch") {
        if (!access) {
            item {
                PxBanner(
                    Icons.Filled.NotificationsActive, "Allow notification access",
                    "PulseFit reads incoming notifications so it can show them on your watch. Nothing leaves your phone except to the watch.",
                    Tone.Amber, action = "Open settings",
                    onAction = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } },
                )
            }
        } else {
            item {
                PxGroup {
                    PxRow(
                        "Show on watch",
                        if (canSend) "On · sent straight to your watch" else if (WatchLink.isConnected) "Kept until a supported watch connects" else "Watch not connected",
                        Icons.Filled.Watch, Tone.Blue,
                        trailing = { PxSwitch(mirroring) { NotificationHub.setMirroring(it) } },
                    )
                }
            }
        }

        nowPlaying?.let { np ->
            item { PxHeader("Now playing") }
            item {
                PxGroup {
                    PxRow(np.title ?: "Unknown", listOfNotNull(np.artist, np.app).joinToString(" · "), Icons.Filled.MusicNote, Tone.Violet)
                }
            }
        }

        if (access) {
            if (apps.isNotEmpty()) {
                item { PxHeader("Apps") }
                item {
                    PxGroup {
                        apps.take(20).forEach { a ->
                            PxRow(
                                a.appName, if (a.enabled) "Shown on watch" else "Muted",
                                leading = { AppLetter(a.appName) },
                                onClick = { NotificationHub.setAppEnabled(a.packageName, !a.enabled) }, chevron = false,
                                trailing = { PxSwitch(a.enabled) { NotificationHub.setAppEnabled(a.packageName, it) } },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppLetter(name: String) {
    val tones = Tone.entries
    val tone = tones[(name.hashCode() and 0x7fffffff) % (tones.size - 1)]
    androidx.compose.foundation.layout.Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tone.bg),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) { Text(name.take(1).uppercase(), style = PxType.Title.copy(color = tone.ink)) }
}
