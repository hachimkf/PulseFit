package com.pulsefit.app.ui

import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pulsefit.app.watch.MoYoungFeatures
import com.pulsefit.app.watch.MoYoungLive
import com.pulsefit.app.watch.WatchAlarm
import com.pulsefit.app.watch.WatchWeather

private fun ago(at: Long?): String? = at?.let {
    val m = (System.currentTimeMillis() - it) / 60_000
    if (m < 1) "just now" else if (m < 60) "$m min ago" else "${m / 60} h ago"
}

private fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

private val DayLetters = listOf("S", "M", "T", "W", "T", "F", "S")
private fun daysLabel(mask: Int) = when (mask) {
    0 -> "Once"
    127 -> "Every day"
    0b0111110 -> "Weekdays"
    0b1000001 -> "Weekends"
    else -> (0..6).filter { mask and (1 shl it) != 0 }.joinToString(" ") { listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")[it] }
}

/** Sections that only make sense with a MoYoung/CRP watch connected: everything My Health offers. */
fun LazyListScope.watchFeatureItems() {
    item { PxHeader("Health measurements") }
    item { MeasurementsGroup() }
    item { PxHeader("Controls") }
    item { ControlsGroup() }
    item { PxHeader("Alarms") }
    item { AlarmsGroup() }
    item { PxHeader("Watch settings") }
    item { SettingsGroup() }
}

@Composable
private fun Spinner() = CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Bright.BlueDeep)

@Composable
internal fun MeasurementsGroup() {
    val live by MoYoungLive.live.collectAsState()
    val m by MoYoungFeatures.measure.collectAsState()
    PxGroup {
        PxRow(
            "Heart rate",
            when {
                live.measuringHr -> "Measuring… keep still"
                live.heartRate != null -> "${live.heartRate} bpm · ${ago(live.heartRateAt)}"
                live.hrFailed -> "No reading. Wear the watch snugly and try again"
                else -> "Measure now on your watch"
            },
            Icons.Filled.Favorite, Tone.Red,
            trailing = { if (live.measuringHr) Spinner() else PxButton("Measure", { MoYoungLive.measureHeartRate() }, style = PxButtonStyle.Tonal, height = 40.dp) },
        )
        if (m.spo2Supported == false) PxRow("Blood oxygen", "This watch doesn't measure SpO₂ when asked by the phone", Icons.Filled.WaterDrop, Tone.Grey)
        else PxRow(
            "Blood oxygen",
            when {
                m.measuringSpo2 -> "Measuring… keep your arm still"
                m.spo2 != null -> "${m.spo2}% · ${ago(m.spo2At)}"
                m.spo2Failed -> "No reading. Try again with the watch snug"
                else -> "SpO₂ measured on your watch"
            },
            Icons.Filled.WaterDrop, Tone.Blue,
            trailing = { if (m.measuringSpo2) Spinner() else PxButton("Measure", { MoYoungFeatures.measureSpO2() }, style = PxButtonStyle.Tonal, height = 40.dp) },
        )
        if (m.bpSupported == false) PxRow("Blood pressure", "This watch doesn't measure blood pressure when asked by the phone", Icons.Filled.MonitorHeart, Tone.Grey)
        else PxRow(
            "Blood pressure",
            when {
                m.measuringBp -> "Measuring… rest your arm at heart level"
                m.bpSys != null -> "${m.bpSys}/${m.bpDia} mmHg · ${ago(m.bpAt)}"
                m.bpFailed -> "No reading. This watch may not support it"
                else -> "Estimate from the watch sensor. Not a medical device"
            },
            Icons.Filled.MonitorHeart, Tone.Pink,
            trailing = { if (m.measuringBp) Spinner() else PxButton("Measure", { MoYoungFeatures.measureBloodPressure() }, style = PxButtonStyle.Tonal, height = 40.dp) },
        )
        if (m.hrHistory.isNotEmpty()) PxBlock {
            Text("Recent heart-rate readings from the watch", style = PxType.Label)
            Spacer(Modifier.height(10.dp))
            val f = java.time.format.DateTimeFormatter.ofPattern("EEE HH:mm")
            m.hrHistory.takeLast(7).reversed().forEach { (t, bpm) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).format(f), Modifier.weight(1f), style = PxType.Sub)
                    Text("$bpm bpm", style = PxType.Body)
                }
            }
        }
    }
}

@Composable
internal fun ControlsGroup() {
    val context = LocalContext.current
    val m by MoYoungFeatures.measure.collectAsState()
    val weather by WatchWeather.now.collectAsState()
    val weatherError by WatchWeather.error.collectAsState()
    var timeSynced by remember { mutableStateOf(false) }
    var callsAllowed by remember {
        mutableStateOf(Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
            context.checkSelfPermission(android.Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED)
    }
    val callPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { callsAllowed = it }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) WatchWeather.refresh(context) }

    PxGroup {
        PxRow("Find my watch", "Makes your watch ring and vibrate", Icons.Filled.NotificationsActive, Tone.Amber, onClick = { MoYoungFeatures.findWatch() })
        if (m.findingPhone) PxRow(
            "Your watch is looking for this phone", "Tap to stop ringing", Icons.Filled.PhoneAndroid, Tone.Red,
            onClick = { MoYoungFeatures.stopFindPhone() },
            trailing = { PxButton("Stop", { MoYoungFeatures.stopFindPhone() }, style = PxButtonStyle.Danger, height = 40.dp) },
        )
        PxRow(
            "Weather",
            weather?.let { "${it.city} · ${it.tempC}° · sent ${ago(MoYoungFeatures.measure.value.lastWeatherSync) ?: ""}" }
                ?: weatherError ?: "Shows the forecast on your watch",
            Icons.Filled.WbSunny, Tone.Amber,
            onClick = {
                if (context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) WatchWeather.refresh(context)
                else locPerm.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            },
            trailing = { PxButton("Update", { WatchWeather.refresh(context) }, style = PxButtonStyle.Tonal, height = 40.dp) },
        )
        PxRow(
            "Sync time", if (timeSynced) "Watch clock set to this phone" else "Set the watch clock from this phone",
            Icons.Filled.Schedule, Tone.Teal, onClick = { timeSynced = MoYoungFeatures.syncTime() },
        )
        PxRow(
            "Music controls", "Play, pause, skip and volume from the watch work while music plays here",
            Icons.Filled.MusicNote, Tone.Violet, chevron = false,
        )
        PxRow(
            "Hang up from watch",
            if (callsAllowed) "The watch's end-call button can end calls" else "Allow PulseFit to end calls",
            Icons.Filled.CallEnd, Tone.Green,
            trailing = if (callsAllowed) null else ({ PxButton("Allow", { callPerm.launch(android.Manifest.permission.ANSWER_PHONE_CALLS) }, style = PxButtonStyle.Tonal, height = 40.dp) }),
            chevron = false,
        )
    }
}

@Composable
internal fun AlarmsGroup() {
    val context = LocalContext.current
    val s by MoYoungFeatures.settings.collectAsState()
    fun set(a: WatchAlarm) = MoYoungFeatures.update { st -> st.copy(alarms = st.alarms.map { if (it.id == a.id) a else it }) }
    PxGroup {
        s.alarms.forEach { a ->
            PxRow(
                clock(a.hour * 60 + a.minute), daysLabel(a.days),
                Icons.Filled.Alarm, if (a.enabled) Tone.Blue else Tone.Grey,
                onClick = {
                    TimePickerDialog(context, { _, h, m -> set(a.copy(hour = h, minute = m, enabled = true)) }, a.hour, a.minute, s.time24h).show()
                },
                chevron = false,
                trailing = { PxSwitch(a.enabled) { set(a.copy(enabled = it)) } },
            )
            if (a.enabled) PxBlock(padding = 12.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayLetters.forEachIndexed { i, d ->
                        val on = a.days and (1 shl i) != 0
                        PxChip(d, on, { set(a.copy(days = a.days xor (1 shl i))) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsGroup() {
    val context = LocalContext.current
    val s by MoYoungFeatures.settings.collectAsState()
    PxGroup {
        PxRow("Raise to wake", "Screen turns on when you lift your wrist", Icons.Filled.Visibility, Tone.Blue,
            trailing = { PxSwitch(s.raiseToWake) { v -> MoYoungFeatures.update { it.copy(raiseToWake = v) } } })
        PxRow("Do Not Disturb", if (s.dndEnabled) "${clock(s.dndStart)} – ${clock(s.dndEnd)} · tap to change" else "Silence the watch at night",
            Icons.Filled.DoNotDisturbOn, Tone.Violet,
            onClick = {
                TimePickerDialog(context, { _, h1, m1 ->
                    TimePickerDialog(context, { _, h2, m2 ->
                        MoYoungFeatures.update { it.copy(dndEnabled = true, dndStart = h1 * 60 + m1, dndEnd = h2 * 60 + m2) }
                    }, s.dndEnd / 60, s.dndEnd % 60, s.time24h).apply { setTitle("Ends at") }.show()
                }, s.dndStart / 60, s.dndStart % 60, s.time24h).apply { setTitle("Starts at") }.show()
            },
            chevron = false,
            trailing = { PxSwitch(s.dndEnabled) { v -> MoYoungFeatures.update { it.copy(dndEnabled = v) } } })
        PxRow("Move reminder", "Nudge after an hour with under 50 steps, 10:00–22:00", Icons.Filled.EventSeat, Tone.Green,
            trailing = { PxSwitch(s.sedentary) { v -> MoYoungFeatures.update { it.copy(sedentary = v) } } })
        PxRow("All-day heart rate", "The watch measures your pulse automatically", Icons.Filled.MonitorHeart, Tone.Red,
            trailing = { PxSwitch(s.autoHeartRate) { v -> MoYoungFeatures.update { it.copy(autoHeartRate = v) } } })
        PxRow("24-hour time", if (s.time24h) "13:00" else "1:00 PM", Icons.Filled.Schedule, Tone.Teal,
            trailing = { PxSwitch(s.time24h) { v -> MoYoungFeatures.update { it.copy(time24h = v) } } })
        PxRow("Metric units", if (s.metric) "Kilometres, kilograms" else "Miles, pounds", Icons.Filled.Straighten, Tone.Amber,
            trailing = { PxSwitch(s.metric) { v -> MoYoungFeatures.update { it.copy(metric = v) } } })
        PxBlock {
            Text("Screen on for", style = PxType.Label)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 20).forEach { sec -> PxChip("${sec}s", s.screenOnSeconds == sec, { MoYoungFeatures.update { it.copy(screenOnSeconds = sec) } }) }
            }
            Spacer(Modifier.height(14.dp))
            Text("Brightness", style = PxType.Label)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..5).forEach { lvl -> PxChip("$lvl", s.brightness == lvl, { MoYoungFeatures.update { it.copy(brightness = lvl) } }) }
            }
        }
    }
}
