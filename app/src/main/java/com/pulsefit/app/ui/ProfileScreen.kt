package com.pulsefit.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pulsefit.app.data.UserPrefs
import com.pulsefit.app.data.UserProfile
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Me: a big avatar, then grouped "label … value" lists, like a phone's health details page. */
@Composable
fun ProfileScreen(
    health: HealthUiState,
    profile: UserProfile,
    onConnectHealth: () -> Unit,
    onOpenHealthSettings: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    var editing by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }

    PxPage(title = "", onBack = onBack) {
        item {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(profile, 112)
                Spacer(Modifier.height(14.dp))
                Text(profile.fullName.ifBlank { "Your profile" }, style = PxType.Display.copy(fontWeight = FontWeight.Medium))
                Text(
                    listOfNotNull(profile.age?.let { "$it years" }, profile.sex.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { "Add your details" },
                    style = PxType.Sub,
                )
                Spacer(Modifier.height(14.dp))
                PxButton("Edit details", { editing = true }, style = PxButtonStyle.Tonal, height = 44.dp)
            }
        }

        item {
            DetailGroup {
                DetailRow("Name", profile.fullName.ifBlank { "Not set" }) { editing = true }
                DetailRow("Date of birth", birthLabel(profile)) { editing = true }
                DetailRow("Sex", profile.sex.ifBlank { "Not set" }) { editing = true }
                DetailRow("Height", profile.heightCm?.let { "$it cm" } ?: "Not set") { editing = true }
                DetailRow("Weight", profile.weightKg?.let { "$it kg" } ?: "Not set", last = true) { editing = true }
            }
        }
        item { Footnote("Your watch uses height, weight, age and sex to estimate distance and calories.") }

        item { SectionTitle("Daily goals") }
        item {
            DetailGroup {
                DetailRow("Steps", "%,d".format(profile.stepGoal)) { editing = true }
                DetailRow("Active calories", "${profile.calorieGoal} kcal") { editing = true }
                DetailRow("Workout duration", "${profile.activeMinutesGoal} min", last = true) { editing = true }
            }
        }

        item { SectionTitle("Health data") }
        item {
            DetailGroup {
                DetailRow(
                    "Health Connect",
                    when {
                        health.connected -> "On"
                        health.needsUpdate -> "Update"
                        !health.available -> "Install"
                        else -> "Connect"
                    },
                    last = !health.available,
                ) { if (health.connected) onOpenHealthSettings() else onConnectHealth() }
                if (health.available) DetailRow("Manage access", "", last = true, onClick = onOpenHealthSettings)
            }
        }
        item { Footnote("Sleep, heart-rate trends and workouts are read from Health Connect. Live numbers come from your watch.") }

        item {
            DetailGroup {
                DetailRow("About PulseFit", "Version 1.6", last = true) { about = true }
            }
        }
    }

    if (editing) HealthDetailsSheet(profile, onDismiss = { editing = false }) { UserPrefs.update(it); editing = false }
    if (about) AlertDialog(
        onDismissRequest = { about = false },
        title = { Text("PulseFit") },
        text = { Text("Version 1.6\n\nLive steps, heart rate, sleep and notifications come straight from your watch. History is read from Health Connect.") },
        confirmButton = { TextButton(onClick = { about = false }) { Text("Close") } },
        containerColor = Bright.Card,
    )
}

private fun birthLabel(p: UserProfile): String = runCatching {
    LocalDate.parse(p.birthDate).format(DateTimeFormatter.ofPattern("MMM d, yyyy")) + " (${p.age})"
}.getOrDefault("Not set")

@Composable
private fun Avatar(profile: UserProfile, size: Int) {
    val initials = profile.fullName.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFD0BCFF), Color(0xFF8E7CF0)))),
        contentAlignment = Alignment.Center,
    ) {
        if (initials.isNotEmpty()) Text(initials, style = TextStyle(fontSize = (size * 0.36f).sp, color = Color.White, fontWeight = FontWeight.Medium))
        else Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size((size * 0.5f).dp))
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, Modifier.padding(start = 20.dp, top = 12.dp), style = PxType.Label.copy(color = Bright.Ink3))

@Composable
private fun Footnote(text: String) =
    Text(text, Modifier.padding(horizontal = 20.dp), style = PxType.Small.copy(fontSize = 13.sp, lineHeight = 18.sp))

/** One rounded card whose rows are split by hairlines. */
@Composable
fun DetailGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Bright.Card), content = content)
}

@Composable
fun DetailRow(label: String, value: String, last: Boolean = false, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = PxType.Body.copy(fontSize = 17.sp))
            if (trailing != null) trailing() else Text(value, style = PxType.Body.copy(fontSize = 17.sp, color = Bright.BlueDeep), textAlign = TextAlign.End)
        }
        if (!last) HorizontalDivider(Modifier.padding(start = 20.dp, end = 20.dp), thickness = 0.6.dp, color = Bright.Track)
    }
}

/** Round button for sheet corners (✕ / ✓). */
@Composable
fun RoundAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).shadow(8.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.1f), spotColor = Color.Black.copy(alpha = 0.12f))
            .clip(CircleShape).background(Bright.Card).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (enabled) Bright.Ink else Bright.Ink3, modifier = Modifier.size(26.dp)) }
}

/** Full-screen editor with ✕ and ✓ in round buttons, every value edited in place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HealthDetailsSheet(profile: UserProfile, onDismiss: () -> Unit, onSave: (UserProfile) -> Unit) {
    var first by remember { mutableStateOf(profile.name) }
    var last by remember { mutableStateOf(profile.lastName) }
    var birth by remember { mutableStateOf(profile.birthDate) }
    var sex by remember { mutableStateOf(profile.sex) }
    var height by remember { mutableStateOf(profile.heightCm?.toString() ?: "") }
    var weight by remember { mutableStateOf(profile.weightKg?.toString() ?: "") }
    var steps by remember { mutableStateOf(profile.stepGoal.toString()) }
    var kcal by remember { mutableStateOf(profile.calorieGoal.toString()) }
    var active by remember { mutableStateOf(profile.activeMinutesGoal.toString()) }
    var pickDate by remember { mutableStateOf(false) }
    var pickSex by remember { mutableStateOf(false) }

    fun inRange(v: String, r: IntRange) = v.toIntOrNull()?.let { it in r } == true
    fun optional(v: String, r: IntRange) = v.isBlank() || inRange(v, r)
    val ok = inRange(steps, 500..100_000) && inRange(kcal, 50..5_000) && inRange(active, 5..600) &&
        optional(height, 80..250) && optional(weight, 20..300)

    val draft = profile.copy(
        name = first.trim(), lastName = last.trim(), birthDate = birth, sex = sex,
        heightCm = height.toIntOrNull(), weightKg = weight.toIntOrNull(),
        stepGoal = steps.toIntOrNull() ?: profile.stepGoal, calorieGoal = kcal.toIntOrNull() ?: profile.calorieGoal,
        activeMinutesGoal = active.toIntOrNull() ?: profile.activeMinutesGoal,
    )

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Bright.CanvasBottom)) {
            LazyColumn(
                Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RoundAction(Icons.Filled.Close, "Cancel", onClick = onDismiss)
                        Text("Health details", Modifier.weight(1f), style = PxType.Title.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
                        RoundAction(Icons.Filled.Check, "Save", enabled = ok) { onSave(draft) }
                    }
                }
                item { Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) { Avatar(draft, 120) } }
                item {
                    DetailGroup {
                        EditRow("First name", first, "Add") { first = it.take(30) }
                        EditRow("Last name", last, "Add") { last = it.take(30) }
                        DetailRow("Date of birth", birthLabel(draft).takeIf { birth.isNotBlank() } ?: "Add") { pickDate = true }
                        DetailRow("Sex", sex.ifBlank { "Add" }, onClick = { pickSex = true }, trailing = {
                            Box {
                                Text(sex.ifBlank { "Add" }, Modifier.clickable { pickSex = true }, style = PxType.Body.copy(fontSize = 17.sp, color = Bright.BlueDeep))
                                DropdownMenu(pickSex, { pickSex = false }) {
                                    listOf("Male", "Female", "").forEach { o ->
                                        DropdownMenuItem(text = { Text(o.ifBlank { "Not set" }) }, onClick = { sex = o; pickSex = false })
                                    }
                                }
                            }
                        })
                        EditRow("Height", height, "cm", number = true, suffix = " cm", error = !optional(height, 80..250)) { height = it.filter(Char::isDigit).take(3) }
                        EditRow("Weight", weight, "kg", number = true, suffix = " kg", error = !optional(weight, 20..300), last = true) { weight = it.filter(Char::isDigit).take(3) }
                    }
                }
                item { Footnote("Sent to your watch the next time it connects, so distance and calories match you.") }
                item { SectionTitle("Daily goals") }
                item {
                    DetailGroup {
                        EditRow("Steps", steps, "8000", number = true, error = !inRange(steps, 500..100_000)) { steps = it.filter(Char::isDigit).take(6) }
                        EditRow("Active calories", kcal, "400", number = true, suffix = " kcal", error = !inRange(kcal, 50..5_000)) { kcal = it.filter(Char::isDigit).take(4) }
                        EditRow("Workout duration", active, "30", number = true, suffix = " min", error = !inRange(active, 5..600), last = true) { active = it.filter(Char::isDigit).take(3) }
                    }
                }
            }
        }
    }

    if (pickDate) {
        val initial = runCatching { LocalDate.parse(birth) }.getOrDefault(LocalDate.now().minusYears(30))
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { birth = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

/** Label on the left, value typed in place on the right (accent colour, right aligned). */
@Composable
private fun EditRow(
    label: String, value: String, hint: String, number: Boolean = false, suffix: String = "",
    error: Boolean = false, last: Boolean = false, onChange: (String) -> Unit,
) {
    DetailRow(label, value, last = last, trailing = {
        val color = if (error) Color(0xFFD93025) else Bright.BlueDeep
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.CenterEnd) {
                if (value.isEmpty()) Text(hint, style = PxType.Body.copy(fontSize = 17.sp, color = Bright.Ink3))
                BasicTextField(
                    value, onChange, singleLine = true,
                    modifier = Modifier.widthIn(min = 40.dp, max = 180.dp).width(IntrinsicSize.Min),
                    textStyle = PxType.Body.copy(fontSize = 17.sp, color = color, textAlign = TextAlign.End),
                    cursorBrush = SolidColor(Bright.BlueDeep),
                    keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
                )
            }
            if (suffix.isNotEmpty() && value.isNotEmpty()) Text(suffix, style = PxType.Body.copy(fontSize = 17.sp, color = color))
        }
    })
}
