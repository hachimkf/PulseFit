package com.pulsefit.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pulsefit.app.ui.PulseFitTheme

/** Shown by Health Connect when the user asks why PulseFit wants health permissions. */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PulseFitTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Column(
                        Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("Why PulseFit asks for health data", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "PulseFit uses Health Connect to show your steps, heart rate, sleep " +
                                "and blood oxygen on the Home screen, and (only when you tap the " +
                                "test-write button) to write a sample step entry so you can verify " +
                                "the connection. Your health data stays on this device in this " +
                                "test build — there is no PulseFit cloud sync.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { openHealthConnect() }) {
                            Text("Open Health Connect")
                        }
                        OutlinedButton(onClick = { finish() }) {
                            Text("Not now")
                        }
                    }
                }
            }
        }
    }

    private fun openHealthConnect() {
        val intent = packageManager.getLaunchIntentForPackage("com.google.android.apps.healthdata")
            ?: packageManager.getLaunchIntentForPackage("com.google.android.healthconnect.controller")
            ?: Intent(Intent.ACTION_VIEW).setClassName(
                "com.google.android.apps.healthdata",
                "androidx.health.platform.client.impl.ui.MainActivity",
            )
        runCatching { startActivity(intent) }
        finish()
    }
}
