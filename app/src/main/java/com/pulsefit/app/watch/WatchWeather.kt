package com.pulsefit.app.watch

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class WeatherNow(val city: String, val tempC: Int, val code: Int, val days: List<Triple<Int, Int, Int>>, val at: Long)

/**
 * Weather for the watch, as My Health sends it (CRP `sendTodayWeather` + `sendFutureWeather`).
 * Forecast comes from Open-Meteo (free, no account), for the phone's last known location.
 */
object WatchWeather {
    private const val TAG = "PulseFitWeather"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _now = MutableStateFlow<WeatherNow?>(null)
    val now: StateFlow<WeatherNow?> = _now.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** WMO weather code → CRP weather id (0 cloudy, 1 fog, 2 overcast, 3 rain, 4 snow, 5 sunny, 6 sandstorm, 7 haze). */
    fun crpId(wmo: Int): Int = when (wmo) {
        0, 1 -> 5
        2 -> 0
        3 -> 2
        45, 48 -> 1
        in 71..77, 85, 86 -> 4
        in 51..67, in 80..82, in 95..99 -> 3
        else -> 0
    }

    fun refresh(context: Context) {
        scope.launch {
            runCatching { fetchAndSend(context.applicationContext) }
                .onFailure { Log.w(TAG, "weather failed", it); _error.value = it.message ?: "Weather unavailable" }
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchAndSend(ctx: Context) {
        val granted = ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) { _error.value = "Allow location to get local weather"; return }
        val lm = ctx.getSystemService(LocationManager::class.java)
        val loc = lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
            ?: run { _error.value = "Location not known yet"; return }

        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f".format(Locale.US, loc.latitude, loc.longitude) +
                "&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset" +
                "&timezone=auto&forecast_days=7",
        )
        val body = (url.openConnection() as HttpURLConnection).run {
            connectTimeout = 10_000; readTimeout = 10_000
            try { inputStream.bufferedReader().readText() } finally { disconnect() }
        }
        val j = JSONObject(body)
        val cur = j.getJSONObject("current")
        val daily = j.getJSONObject("daily")
        val temp = Math.round(cur.getDouble("temperature_2m")).toInt()
        val code = cur.getInt("weather_code")
        val codes = daily.getJSONArray("weather_code")
        val hi = daily.getJSONArray("temperature_2m_max")
        val lo = daily.getJSONArray("temperature_2m_min")
        val days = (0 until minOf(7, codes.length())).map { i ->
            Triple(crpId(codes.getInt(i)), Math.round(lo.getDouble(i)).toInt(), Math.round(hi.getDouble(i)).toInt())
        }
        fun hm(s: String) = s.substringAfter('T').split(":").let { (it[0].toIntOrNull() ?: 0) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        val (srH, srM) = hm(daily.getJSONArray("sunrise").getString(0))
        val (ssH, ssM) = hm(daily.getJSONArray("sunset").getString(0))

        val city = runCatching {
            @Suppress("DEPRECATION")
            Geocoder(ctx, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
                ?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
        }.getOrNull() ?: "Here"

        _now.value = WeatherNow(city, temp, code, days, System.currentTimeMillis())
        _error.value = null
        send(city, crpId(code), temp, srH, srM, ssH, ssM, days)
    }

    private fun send(city: String, id: Int, temp: Int, srH: Int, srM: Int, ssH: Int, ssM: Int, days: List<Triple<Int, Int, Int>>) {
        // Legacy today (0x43): [pm flag 0][id][temp][4-char lunar text UTF-16BE][city ≤4 chars UTF-16BE]
        val lunar = "    ".toByteArray(Charsets.UTF_16BE)
        val city16 = city.take(4).toByteArray(Charsets.UTF_16BE)
        MoYoungFeatures.sendRaw(0x43, byteArrayOf(0, id.toByte(), temp.toByte()) + lunar + city16)
        // Today (0xB5): [0][id][temp][pm2.5 BE16][sunrise h m][sunset h m][city UTF-8 ≤25 B]
        var c = city
        while (c.toByteArray(Charsets.UTF_8).size > 25) c = c.dropLast(1)
        MoYoungFeatures.sendRaw(
            0xB5,
            byteArrayOf(0, id.toByte(), temp.toByte(), 0, 0, srH.toByte(), srM.toByte(), ssH.toByte(), ssM.toByte()) + c.toByteArray(Charsets.UTF_8),
        )
        // Next days (0x42): 7 × [id low high]
        val f = ByteArray(21)
        days.take(7).forEachIndexed { i, (d, l, h) -> f[i * 3] = d.toByte(); f[i * 3 + 1] = l.toByte(); f[i * 3 + 2] = h.toByte() }
        MoYoungFeatures.sendRaw(0x42, f)
        MoYoungFeatures.markWeatherSent()
    }
}
