package com.pulsefit.app.sport

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.pulsefit.app.MainActivity
import com.pulsefit.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Foreground service that keeps a workout recording with the screen off:
 * GPS distance/pace/route, step-counter steps, a live notification and
 * spoken announcements every kilometre (HANDOVER §9).
 */
class WorkoutService : Service(), LocationListener, SensorEventListener {

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var locationManager: LocationManager? = null
    private var sensorManager: SensorManager? = null
    private var lastLocation: Location? = null
    private val paceWindow = ArrayDeque<Pair<Long, Double>>() // (time, cumulative distance)
    private var stepBaseline: Float? = null
    private var lastStepTotal = 0
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var announcedKm = 0
    private var hadFix = false

    private val ticker = object : Runnable {
        override fun run() {
            WorkoutTracker.tick()
            updateNotification()
            main.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val type = WorkoutTracker.state.value.type
        val hasLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val fgsType = if (type.usesGps && hasLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        } else 0
        val started = runCatching { ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), fgsType) }
        if (started.isFailure) { stopSelf(); return }

        if (type.usesGps && hasLocation) startGps()
        startSteps()
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale.getDefault()
        }
        main.post(ticker)
        scope.launch {
            WorkoutTracker.state.collectLatest { s ->
                val km = (s.distanceM / 1000).toInt()
                if (km > announcedKm && s.status == WorkoutStatus.Active) {
                    announcedKm = km
                    speak("$km kilometre${if (km > 1) "s" else ""}. Time ${spokenDuration(s.activeMs)}. " +
                        (s.avgPaceSecPerKm?.let { "Average pace ${it / 60} minutes ${it % 60} seconds per kilometre." } ?: ""))
                }
            }
        }
        speak("${type.label} started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        runCatching { locationManager?.removeUpdates(this) }
        runCatching { sensorManager?.unregisterListener(this) }
        val s = WorkoutTracker.state.value
        if (s.status == WorkoutStatus.Finished) speak("Workout finished. ${"%.2f".format(s.distanceM / 1000)} kilometres.")
        main.postDelayed({ tts?.shutdown() }, 4000)
        scope.cancel()
        super.onDestroy()
    }

    // ---------- GPS ----------

    @SuppressLint("MissingPermission")
    private fun startGps() {
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        locationManager = lm
        val provider = when {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.allProviders.contains(LocationManager.FUSED_PROVIDER) ->
                LocationManager.FUSED_PROVIDER
            else -> LocationManager.NETWORK_PROVIDER
        }
        runCatching { lm.requestLocationUpdates(provider, 1000L, 0f, this, Looper.getMainLooper()) }
    }

    override fun onLocationChanged(loc: Location) {
        val point = GeoPoint(loc.latitude, loc.longitude)
        if (loc.accuracy > 30f) { WorkoutTracker.gpsFix(point, loc.accuracy, firstFix = false); return }
        val prev = lastLocation
        if (prev == null) {
            lastLocation = loc
            WorkoutTracker.gpsFix(point, loc.accuracy, firstFix = !hadFix)
            hadFix = true
            return
        }
        val d = prev.distanceTo(loc).toDouble()
        // Ignore jitter while standing still and impossible jumps (> 15 m/s ≈ 54 km/h for on-foot).
        val dt = ((loc.time - prev.time).coerceAtLeast(1)) / 1000.0
        if (d < 3.0 || d / dt > 15.0 && WorkoutTracker.state.value.type != SportType.Cycle) {
            WorkoutTracker.gpsFix(point, loc.accuracy, firstFix = false)
            return
        }
        lastLocation = loc
        val total = WorkoutTracker.state.value.distanceM + d
        val now = System.currentTimeMillis()
        paceWindow.addLast(now to total)
        while (paceWindow.size > 2 && now - paceWindow.first().first > 30_000) paceWindow.removeFirst()
        val pace = paceWindow.firstOrNull()?.let { (t0, d0) ->
            val dd = total - d0
            if (dd > 20) (((now - t0) / 1000.0) / (dd / 1000.0)).toInt() else null
        }
        WorkoutTracker.addSegment(d, point, pace, loc.accuracy)
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    // ---------- steps ----------

    private fun startSteps() {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        val sm = getSystemService(SENSOR_SERVICE) as SensorManager
        sensorManager = sm
        sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val total = event.values.firstOrNull() ?: return
        val base = stepBaseline ?: total.also { stepBaseline = it }
        val sinceStart = (total - base).toInt()
        WorkoutTracker.addSteps(sinceStart - lastStepTotal)
        lastStepTotal = sinceStart
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    // ---------- notification / voice ----------

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Workout in progress", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun buildNotification(): Notification {
        val s = WorkoutTracker.state.value
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val paused = s.status == WorkoutStatus.Paused
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("${s.type.label} · ${formatDuration(WorkoutTracker.currentActiveMs())}${if (paused) " · paused" else ""}")
            .setContentText("%.2f km · pace %s · %d steps".format(s.distanceM / 1000, formatPace(s.currentPaceSecPerKm ?: s.avgPaceSecPerKm), s.steps))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .build()
    }

    private fun updateNotification() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIF_ID, buildNotification()) }
    }

    private fun speak(text: String) {
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "pf${System.nanoTime()}")
        else main.postDelayed({ if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "pf") }, 1500)
    }

    private fun spokenDuration(ms: Long): String {
        val m = ms / 60000
        val s = (ms / 1000) % 60
        return "$m minutes $s seconds"
    }

    companion object {
        private const val CHANNEL = "workout"
        private const val NOTIF_ID = 42
    }
}
