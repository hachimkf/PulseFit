package com.pulsefit.app.watch

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.KeyEvent
import com.pulsefit.app.ble.WatchManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

data class WatchAlarm(val id: Int, val enabled: Boolean, val hour: Int, val minute: Int, val days: Int /* bit0 = Sun … bit6 = Sat, 0 = once */)

data class WatchSettings(
    val time24h: Boolean = true,
    val metric: Boolean = true,
    val raiseToWake: Boolean = true,
    val dndEnabled: Boolean = false,
    val dndStart: Int = 22 * 60,
    val dndEnd: Int = 7 * 60,
    val sedentary: Boolean = false,
    val autoHeartRate: Boolean = true,
    val screenOnSeconds: Int = 5,
    val brightness: Int = 3,
    val alarms: List<WatchAlarm> = listOf(
        WatchAlarm(0, false, 7, 0, 0b0111110),
        WatchAlarm(1, false, 8, 30, 0b1000001),
        WatchAlarm(2, false, 12, 0, 0),
    ),
)

data class WatchMeasurements(
    val spo2: Int? = null,
    val spo2At: Long? = null,
    val measuringSpo2: Boolean = false,
    val spo2Failed: Boolean = false,
    val bpSys: Int? = null,
    val bpDia: Int? = null,
    val bpAt: Long? = null,
    val measuringBp: Boolean = false,
    val bpFailed: Boolean = false,
    val findingPhone: Boolean = false,
    /** null = unknown; false once the watch refuses (TECNO Watch Neo firmware MOY-W6E2 refuses both). */
    val spo2Supported: Boolean? = null,
    val bpSupported: Boolean? = null,
    /** Stored one-off heart-rate readings (0xAB 00): local time millis → bpm. */
    val hrHistory: List<Pair<Long, Int>> = emptyList(),
    val lastWeatherSync: Long? = null,
)

/**
 * Everything else My Health does with the TECNO Watch Neo, re-implemented from the CRP SDK it ships
 * (`com.crrepa.ble` + TECNO's `CrpWatchConnection`). Command numbers and payloads are the SDK's:
 *
 *  measurements   0x6B SpO2 [00 start | FF stop] → reply 0x6B <percent>; 0x69 blood pressure [00 00 00] → reply 0x69 <x,sys,dia>
 *  time           0x31 <u32 BE: local wall clock read as GMT+8, seconds> 08 ; 0x17 time format [0 = 12 h, 1 = 24 h]
 *  settings       0x1A units [0 metric, 1 imperial] · 0x18 raise to wake · 0x71 Do Not Disturb [sh sm eh em]
 *                 0x1D sedentary on/off · 0x73 sedentary period · 0x1F automatic heart rate [interval, 0 = off]
 *                 0x7D screen-on seconds · 0x7F brightness · 0x12 user info [cm kg age sex] · 0x16 step goal u32 BE
 *  alarms         0x11 [id on mode hour min dateBE16 repeatMask]
 *  find           0x61 → watch rings; watch → 0x62 [00 start | else stop] asks the phone to ring
 *  media/calls    watch → 0x67 <op>: 0 play/pause · 1 previous · 2 next · 3 end call · 4 vol+ · 5 vol− · 6 play · 7 pause
 *                 phone → 0x7B [1 playing | 0 paused], 0x44 [00 <title UTF-8 ≤120 B>]
 *  weather        0x43 (legacy) + 0xB5 today, 0x42 next 7 days [id low high]×7; watch → 0x64 asks for an update
 */
object MoYoungFeatures {
    private const val TAG = "PulseFitWatch"

    private lateinit var prefs: SharedPreferences
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())

    private val _settings = MutableStateFlow(WatchSettings())
    val settings: StateFlow<WatchSettings> = _settings.asStateFlow()

    private val _measure = MutableStateFlow(WatchMeasurements())
    val measure: StateFlow<WatchMeasurements> = _measure.asStateFlow()

    fun init(context: Context) {
        app = context.applicationContext
        prefs = app.getSharedPreferences("watch_settings", Context.MODE_PRIVATE)
        _settings.value = load()
    }

    private val ready get() = WatchManager.state.value.moYoung

    private fun send(cmd: Int, vararg payload: Int): Boolean =
        ready && WatchManager.sendMoYoung(cmd, ByteArray(payload.size) { payload[it].toByte() })

    // ---------- on connect ----------

    /** What My Health does after connecting: set the clock, push settings, goals and weather. */
    fun onConnected(stepGoal: Int, heightCm: Int?, weightKg: Int?, age: Int?, male: Boolean?) {
        if (!ready) return
        syncTime()
        applyAll()
        sendStepGoal(stepGoal)
        if (heightCm != null && weightKg != null && age != null && male != null) {
            send(0x12, heightCm, weightKg, age, if (male) 0 else 1)
        }
        WatchWeather.refresh(app)
        queryHeartRateHistory()
    }

    /** Asks for the watch's stored one-off heart-rate readings (reply 0xAB 00 …). */
    fun queryHeartRateHistory() = send(0xAB, 0)

    fun syncTime(): Boolean {
        val secs = LocalDateTime.now().toEpochSecond(ZoneOffset.ofHours(8))
        return send(0x31, (secs ushr 24).toInt() and 0xFF, (secs ushr 16).toInt() and 0xFF, (secs ushr 8).toInt() and 0xFF, secs.toInt() and 0xFF, 8)
    }

    fun sendStepGoal(goal: Int) = send(0x16, (goal ushr 24) and 0xFF, (goal ushr 16) and 0xFF, (goal ushr 8) and 0xFF, goal and 0xFF)

    // ---------- settings ----------

    fun update(transform: (WatchSettings) -> WatchSettings) {
        val old = _settings.value
        val new = transform(old)
        _settings.value = new
        save(new)
        if (!ready) return
        if (new.time24h != old.time24h) send(0x17, if (new.time24h) 1 else 0)
        if (new.metric != old.metric) send(0x1A, if (new.metric) 0 else 1)
        if (new.raiseToWake != old.raiseToWake) send(0x18, if (new.raiseToWake) 1 else 0)
        if (new.dndEnabled != old.dndEnabled || new.dndStart != old.dndStart || new.dndEnd != old.dndEnd) sendDnd(new)
        if (new.sedentary != old.sedentary) sendSedentary(new.sedentary)
        if (new.autoHeartRate != old.autoHeartRate) send(0x1F, if (new.autoHeartRate) 1 else 0)
        if (new.screenOnSeconds != old.screenOnSeconds) send(0x7D, new.screenOnSeconds)
        if (new.brightness != old.brightness) send(0x7F, new.brightness)
        new.alarms.forEachIndexed { i, a -> if (old.alarms.getOrNull(i) != a) sendAlarm(a) }
    }

    private fun applyAll() {
        val s = _settings.value
        send(0x17, if (s.time24h) 1 else 0)
        send(0x1A, if (s.metric) 0 else 1)
        send(0x18, if (s.raiseToWake) 1 else 0)
        sendDnd(s)
        sendSedentary(s.sedentary)
        send(0x1F, if (s.autoHeartRate) 1 else 0)
        s.alarms.forEach(::sendAlarm)
    }

    private fun sendDnd(s: WatchSettings) {
        // Off = an empty window (start == end), as the SDK's "disable" does.
        if (s.dndEnabled) send(0x71, s.dndStart / 60, s.dndStart % 60, s.dndEnd / 60, s.dndEnd % 60)
        else send(0x71, 0, 0, 0, 0)
    }

    private fun sendSedentary(on: Boolean) {
        send(0x1D, if (on) 1 else 0)
        if (on) send(0x73, 60, 50, 10, 22) // every 60 min under 50 steps, 10:00–22:00 (My Health's defaults)
    }

    private fun sendAlarm(a: WatchAlarm) {
        val today = LocalDate.now()
        val date = ((today.year - 2015) shl 12) + (today.monthValue shl 8) + today.dayOfMonth
        val mode = when (a.days) { 0 -> 0; 127 -> 1; else -> 2 }
        send(0x11, a.id, if (a.enabled) 1 else 0, mode, a.hour, a.minute, (date shr 8) and 0xFF, date and 0xFF, a.days)
    }

    // ---------- measurements ----------

    fun measureSpO2(): Boolean {
        _measure.update { it.copy(measuringSpo2 = true, spo2Failed = false) }
        val ok = send(0x6B, 0)
        if (ok) main.postDelayed({ _measure.update { if (it.measuringSpo2) it.copy(measuringSpo2 = false, spo2Failed = true, spo2Supported = it.spo2Supported ?: false) else it } }, 60_000)
        else _measure.update { it.copy(measuringSpo2 = false) }
        return ok
    }

    fun measureBloodPressure(): Boolean {
        _measure.update { it.copy(measuringBp = true, bpFailed = false) }
        val ok = send(0x69, 0, 0, 0)
        if (ok) main.postDelayed({ _measure.update { if (it.measuringBp) it.copy(measuringBp = false, bpFailed = true, bpSupported = it.bpSupported ?: false) else it } }, 75_000)
        else _measure.update { it.copy(measuringBp = false) }
        return ok
    }

    // ---------- find ----------

    fun findWatch(): Boolean = send(0x61)

    private var ringtone: android.media.Ringtone? = null
    private val stopRinging = Runnable { stopFindPhone() }

    private fun startFindPhone() {
        if (ringtone?.isPlaying == true) return
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ringtone = RingtoneManager.getRingtone(app, uri)?.apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
            play()
        }
        val vib = app.getSystemService(Vibrator::class.java)
        vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0))
        _measure.update { it.copy(findingPhone = true) }
        main.removeCallbacks(stopRinging)
        main.postDelayed(stopRinging, 30_000)
    }

    fun stopFindPhone() {
        main.removeCallbacks(stopRinging)
        ringtone?.stop(); ringtone = null
        app.getSystemService(Vibrator::class.java)?.cancel()
        _measure.update { it.copy(findingPhone = false) }
    }

    // ---------- media ----------

    fun sendSongTitle(title: String?) {
        if (title.isNullOrBlank()) { send(0x44, 0xFF); return }
        var t: String = title
        while (t.toByteArray(Charsets.UTF_8).size > 120) t = t.dropLast(1)
        if (t != title) t += "…"
        if (ready) WatchManager.sendMoYoung(0x44, byteArrayOf(0) + t.toByteArray(Charsets.UTF_8))
    }

    fun sendPlaying(playing: Boolean) = send(0x7B, if (playing) 1 else 0)

    private fun mediaKey(code: Int) {
        val am = app.getSystemService(AudioManager::class.java) ?: return
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun onPhoneOperation(op: Int) {
        val am = app.getSystemService(AudioManager::class.java)
        Log.d(TAG, "watch phone op $op")
        when (op) {
            0 -> {
                val playing = am?.isMusicActive == true
                mediaKey(if (playing) KeyEvent.KEYCODE_MEDIA_PAUSE else KeyEvent.KEYCODE_MEDIA_PLAY)
                sendPlaying(!playing)
            }
            1 -> mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            2 -> mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            3 -> endCall()
            4 -> am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            5 -> am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            6 -> { mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY); sendPlaying(true) }
            7 -> { mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE); sendPlaying(false) }
        }
    }

    @Suppress("DEPRECATION")
    private fun endCall() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        if (app.checkSelfPermission(android.Manifest.permission.ANSWER_PHONE_CALLS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "end call: ANSWER_PHONE_CALLS not granted")
            return
        }
        runCatching { app.getSystemService(android.telecom.TelecomManager::class.java)?.endCall() }
    }

    // ---------- replies & watch-initiated events (FEE3) ----------

    fun onReply(frame: ByteArray) {
        if (frame.size < 5 || frame[0] != 0xFE.toByte() || frame[1] != 0xEA.toByte()) return
        val cmd = frame[4].toInt() and 0xFF
        val p = frame.copyOfRange(5, frame.size)
        fun u(i: Int) = p.getOrNull(i)?.toInt()?.and(0xFF)
        when (cmd) {
            0x6B -> {
                val v = u(0) ?: return
                _measure.update {
                    if (v in 70..100) it.copy(spo2 = v, spo2At = System.currentTimeMillis(), measuringSpo2 = false, spo2Failed = false, spo2Supported = true)
                    // An instant 0xFF answer to "start" means the firmware won't measure SpO2 on request.
                    else it.copy(measuringSpo2 = false, spo2Failed = true, spo2Supported = if (v == 0xFF && it.spo2Supported != true) false else it.spo2Supported)
                }
            }
            0x69 -> if (p.size == 3) {
                val sys = u(1) ?: return; val dia = u(2) ?: return
                _measure.update {
                    if (sys in 60..250 && dia in 30..180) it.copy(bpSys = sys, bpDia = dia, bpAt = System.currentTimeMillis(), measuringBp = false, bpFailed = false, bpSupported = true)
                    else it.copy(measuringBp = false, bpFailed = true)
                }
            }
            0xAB -> if (p.size >= 2 && p[0].toInt() == 0) {
                // [type 0 = heart rate][count] then count × [bpm][u32 LE seconds: wall clock stored as GMT+8]
                val n = u(1) ?: 0
                val list = (0 until n).mapNotNull { i ->
                    val o = 2 + i * 5
                    if (o + 5 > p.size) return@mapNotNull null
                    val bpm = u(o)!!
                    val ts = (u(o + 1)!!.toLong()) or (u(o + 2)!!.toLong() shl 8) or (u(o + 3)!!.toLong() shl 16) or (u(o + 4)!!.toLong() shl 24)
                    val wall = LocalDateTime.ofEpochSecond(ts, 0, ZoneOffset.ofHours(8))
                    val millis = wall.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                    if (bpm in 30..220) millis to bpm else null
                }
                _measure.update { it.copy(hrHistory = list.sortedBy { it.first }) }
            }
            0x62 -> main.post { if (p.isEmpty() || p[0].toInt() == 0) startFindPhone() else stopFindPhone() }
            0x67 -> u(0)?.let { op -> main.post { onPhoneOperation(op) } }
            0x64 -> main.post { WatchWeather.refresh(app) }
        }
    }

    // ---------- persistence ----------

    private fun load(): WatchSettings {
        val d = WatchSettings()
        val alarms = d.alarms.map { a ->
            WatchAlarm(
                a.id,
                prefs.getBoolean("alarm${a.id}_on", a.enabled),
                prefs.getInt("alarm${a.id}_h", a.hour),
                prefs.getInt("alarm${a.id}_m", a.minute),
                prefs.getInt("alarm${a.id}_days", a.days),
            )
        }
        return WatchSettings(
            time24h = prefs.getBoolean("time24h", android.text.format.DateFormat.is24HourFormat(app)),
            metric = prefs.getBoolean("metric", d.metric),
            raiseToWake = prefs.getBoolean("raise", d.raiseToWake),
            dndEnabled = prefs.getBoolean("dnd", d.dndEnabled),
            dndStart = prefs.getInt("dnd_start", d.dndStart),
            dndEnd = prefs.getInt("dnd_end", d.dndEnd),
            sedentary = prefs.getBoolean("sedentary", d.sedentary),
            autoHeartRate = prefs.getBoolean("auto_hr", d.autoHeartRate),
            screenOnSeconds = prefs.getInt("screen_on", d.screenOnSeconds),
            brightness = prefs.getInt("brightness", d.brightness),
            alarms = alarms,
        )
    }

    private fun save(s: WatchSettings) {
        prefs.edit().apply {
            putBoolean("time24h", s.time24h); putBoolean("metric", s.metric); putBoolean("raise", s.raiseToWake)
            putBoolean("dnd", s.dndEnabled); putInt("dnd_start", s.dndStart); putInt("dnd_end", s.dndEnd)
            putBoolean("sedentary", s.sedentary); putBoolean("auto_hr", s.autoHeartRate)
            putInt("screen_on", s.screenOnSeconds); putInt("brightness", s.brightness)
            s.alarms.forEach { a ->
                putBoolean("alarm${a.id}_on", a.enabled); putInt("alarm${a.id}_h", a.hour)
                putInt("alarm${a.id}_m", a.minute); putInt("alarm${a.id}_days", a.days)
            }
        }.apply()
    }

    internal fun markWeatherSent() = _measure.update { it.copy(lastWeatherSync = System.currentTimeMillis()) }
    internal fun sendRaw(cmd: Int, payload: ByteArray) = ready && WatchManager.sendMoYoung(cmd, payload)
}
