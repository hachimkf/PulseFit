package com.pulsefit.app.update

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pulsefit.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateUi {
    data object Hidden : UpdateUi
    data class Available(val info: UpdateInfo) : UpdateUi
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateUi
    data class Ready(val info: UpdateInfo, val apk: File) : UpdateUi
    data class Failed(val info: UpdateInfo, val reason: String) : UpdateUi
    /** Shown only after a manual check. */
    data object UpToDate : UpdateUi
}

/** App-wide in-app update state, checked against GitHub Releases. */
object Updates {
    private val _ui = MutableStateFlow<UpdateUi>(UpdateUi.Hidden)
    val ui: StateFlow<UpdateUi> = _ui.asStateFlow()
    private var job: Job? = null

    fun check(context: Context, scope: CoroutineScope, manual: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            val info = UpdateManager(context).check(force = manual)
            _ui.value = when {
                info != null -> UpdateUi.Available(info)
                manual -> UpdateUi.UpToDate
                else -> _ui.value
            }
        }
    }

    fun dismiss() { job?.cancel(); _ui.value = UpdateUi.Hidden }

    fun download(context: Context, scope: CoroutineScope, info: UpdateInfo) {
        job?.cancel()
        job = scope.launch {
            _ui.value = UpdateUi.Downloading(info, 0f)
            _ui.value = runCatching {
                UpdateManager(context).download(info) { p -> _ui.value = UpdateUi.Downloading(info, p) }
            }.fold(
                onSuccess = { UpdateUi.Ready(info, it) },
                onFailure = { UpdateUi.Failed(info, it.message ?: "Download failed") },
            )
        }
    }
}

/** Checks for an update when the app opens and shows the update dialog when there is one. */
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui by Updates.ui.collectAsState()
    LaunchedEffect(Unit) { Updates.check(context, scope) }

    val manager = UpdateManager(context)
    when (val s = ui) {
        UpdateUi.Hidden -> Unit
        UpdateUi.UpToDate -> AlertDialog(
            onDismissRequest = Updates::dismiss,
            title = { Text("PulseFit is up to date") },
            text = { Text("You have the latest version (${BuildConfig.VERSION_NAME}).") },
            confirmButton = { TextButton(onClick = Updates::dismiss) { Text("OK") } },
        )
        is UpdateUi.Available -> AlertDialog(
            onDismissRequest = Updates::dismiss,
            title = { Text("Update to PulseFit ${s.info.version}") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text("You have ${BuildConfig.VERSION_NAME}." + if (s.info.sizeBytes > 0) " Download: ${s.info.sizeBytes / 1_000_000} MB." else "")
                    if (s.info.notes.isNotBlank()) { Spacer(Modifier.height(10.dp)); Text(s.info.notes) }
                }
            },
            confirmButton = { TextButton(onClick = { Updates.download(context, scope, s.info) }) { Text("Update") } },
            dismissButton = { TextButton(onClick = Updates::dismiss) { Text("Later") } },
        )
        is UpdateUi.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading ${s.info.version}…") },
            text = { LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = Updates::dismiss) { Text("Cancel") } },
        )
        is UpdateUi.Ready -> AlertDialog(
            onDismissRequest = Updates::dismiss,
            title = { Text("Ready to install ${s.info.version}") },
            text = {
                Text(
                    if (manager.canInstall()) "Android will ask you to confirm the update."
                    else "Allow PulseFit to install apps (one time), then come back and tap Install."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val activity = context as? Activity ?: return@TextButton
                    if (manager.canInstall()) manager.install(activity, s.apk) else manager.openInstallPermissionSettings(activity)
                }) { Text(if (manager.canInstall()) "Install" else "Allow") }
            },
            dismissButton = { TextButton(onClick = Updates::dismiss) { Text("Later") } },
        )
        is UpdateUi.Failed -> AlertDialog(
            onDismissRequest = Updates::dismiss,
            title = { Text("Update failed") },
            text = { Text(s.reason) },
            confirmButton = { TextButton(onClick = { Updates.download(context, scope, s.info) }) { Text("Retry") } },
            dismissButton = { TextButton(onClick = Updates::dismiss) { Text("Close") } },
        )
    }
}
