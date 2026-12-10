package com.pulsefit.app.watch

import com.pulsefit.app.ble.WatchManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** One stretch of sleep as the watch reports it. stage: 0 awake, 1 light, 2 deep, 3 REM. */
data class SleepSegment(val stage: Int, val start: LocalDateTime, val end: LocalDateTime) {
    val minutes: Long get() = java.time.Duration.between(start, end).toMinutes()
}

data class WatchLive(
    val steps: Int? = null,
    val distanceM: Int? = null,
    val kcal: Int? = null,
    val stepsAt: Long? = null,
    val heartRate: Int? = null,
    val heartRateAt: Long? = null,
    val measuringHr: Boolean = false,
    val hrFailed: Boolean = false,
    val sleep: List<SleepSegment> = emptyList(),
)

/**
 * Live data read straight from a MoYoung/CRP watch (TECNO Watch Neo), decoded as the CRP SDK does:
 * - FEE1 value: steps, distance (m), kcal — three 3-byte little-endian numbers (lqo.b);
 * - reply 0x6D <bpm>: one-off heart-rate measurement (0xFF = no reading, e.g. not on the wrist);
 * - reply 0x32 <stage,hour,minute>*: today's sleep timeline (gpo.c).
 */
object MoYoungLive {
    const val CMD_HEART_ONCE = 0x6D
    const val CMD_SLEEP_TODAY = 0x32

    private val _live = MutableStateFlow(WatchLive())
    val live: StateFlow<WatchLive> = _live.asStateFlow()

    fun onSteps(data: ByteArray) {
        if (data.size < 9 || data.size % 3 != 0) return
        fun u24(o: Int) = (data[o].toInt() and 0xFF) or ((data[o + 1].toInt() and 0xFF) shl 8) or ((data[o + 2].toInt() and 0xFF) shl 16)
        _live.update { it.copy(steps = u24(0), distanceM = u24(3), kcal = u24(6), stepsAt = System.currentTimeMillis()) }
    }

    fun onReply(frame: ByteArray) {
        if (frame.size < 5 || frame[0] != 0xFE.toByte() || frame[1] != 0xEA.toByte()) return
        val cmd = frame[4].toInt() and 0xFF
        val payload = frame.copyOfRange(5, frame.size)
        when (cmd) {
            CMD_HEART_ONCE -> {
                val bpm = payload.firstOrNull()?.toInt()?.and(0xFF) ?: return
                if (bpm in 30..220) {
                    _live.update { it.copy(heartRate = bpm, heartRateAt = System.currentTimeMillis(), measuringHr = false, hrFailed = false) }
                } else {
                    _live.update { it.copy(measuringHr = false, hrFailed = true) }
                }
            }
            CMD_SLEEP_TODAY -> if (payload.isNotEmpty()) _live.update { it.copy(sleep = parseSleep(payload)) }
        }
    }

    /** Asks the watch for everything it can tell us right now. */
    fun refresh() {
        if (!WatchManager.state.value.moYoung) return
        WatchManager.readMoYoungSteps()
        WatchManager.sendMoYoung(CMD_SLEEP_TODAY, ByteArray(0))
    }

    /** Starts a one-off heart-rate measurement on the watch; the result arrives ~10–30 s later. */
    fun measureHeartRate(): Boolean {
        if (!WatchManager.state.value.moYoung) return false
        _live.update { it.copy(measuringHr = true, hrFailed = false) }
        val ok = WatchManager.sendMoYoung(CMD_HEART_ONCE, byteArrayOf(0))
        if (!ok) _live.update { it.copy(measuringHr = false) }
        return ok
    }

    fun clearMeasuring() = _live.update { if (it.measuringHr) it.copy(measuringHr = false, hrFailed = true) else it }

    private var measuredOnce = false
    /** True the first time it's asked in this app process: take one automatic reading on connect. */
    fun firstMeasureDue(): Boolean = !measuredOnce.also { measuredOnce = true }

    private fun parseSleep(p: ByteArray): List<SleepSegment> {
        if (p.size % 3 != 0) return emptyList()
        val today = LocalDate.now()
        val points = (p.indices step 3).map { i ->
            Triple(p[i].toInt() and 0xFF, (p[i + 1].toInt() and 0xFF) % 24, (p[i + 2].toInt() and 0xFF).coerceIn(0, 59))
        }
        if (points.isEmpty()) return emptyList()
        // Times are clock times; anything after the last entry's hour going backwards means "yesterday evening".
        val lastHour = points.last().second
        fun at(h: Int, m: Int): LocalDateTime =
            (if (h > lastHour + 1 && h >= 12) today.minusDays(1) else today).atTime(LocalTime.of(h, m))
        val out = mutableListOf<SleepSegment>()
        for (i in 0 until points.size - 1) {
            val (stage, h, m) = points[i]
            val (_, h2, m2) = points[i + 1]
            val s = at(h, m); val e = at(h2, m2)
            if (e.isAfter(s)) out += SleepSegment(stage.coerceIn(0, 3), s, e)
        }
        return out
    }
}
