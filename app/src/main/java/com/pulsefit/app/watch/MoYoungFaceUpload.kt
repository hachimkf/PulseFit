package com.pulsefit.app.watch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.pulsefit.app.ble.WatchManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

/**
 * Photo watch face upload for MoYoung/CRP watches with a Jieli chip (TECNO Watch Neo).
 *
 * Re-implemented from the CRP SDK in My Health 6.1.1.7 (`oxn` / `ysn`) and `libjl_bmp_convert.so`
 * (`br35_bmp_to_res_path_nopack`, mode ARGB_8565). The encoder output was checked byte for byte
 * against the native library.
 *
 *  1. Thumb 280×280 and photo 466×466 are encoded with [encodeJieli].
 *  2. Both go into a "UBG CODE" container ([buildContainer]).
 *  3. Command 0x6E + u32 BE size; the watch asks for chunks by index (0x6E replies), which go raw to FEE6;
 *     it ends with FFFF + CRC, answered by 0x6E 00000000 (ok) or FFFFFFFF.
 *  4. The layout (where time/date sit) is sent with 0xB4 26 03, then face slot 1 is shown.
 */
object MoYoungFaceUpload {
    private const val TAG = "PulseFitFace"
    const val FACE = 466
    const val THUMB = 280
    private const val CMD_FILE = 0x6E
    private const val CMD_FACE_FILE = 0x74
    private const val CMD_JIELI = 0xB4
    private const val CMD_PACKAGE_LENGTH = 0xBA
    private const val CRC_INIT = 0xFEEA

    sealed interface Status {
        data object Idle : Status
        data class Sending(val percent: Int) : Status
        data object Done : Status
        data class Failed(val reason: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()

    /**
     * Element positions the watch reported for its photo face (`B4 26 04`): type, x, y.
     * 1 = time, 7 = date, 4 = steps-style complication, 0 = (none / second slot).
     */
    private val elements = listOf(intArrayOf(1, 152, 35), intArrayOf(7, 142, 73), intArrayOf(4, 189, 150), intArrayOf(0, 179, 188))

    // ---------- image encoding ----------

    /** Jieli RLE image (`br35_bmp_to_res_path_nopack`, RGB565 LE, 8×8 blocks). */
    fun encodeJieli(src: Bitmap): ByteArray {
        val w = src.width
        val h = src.height
        val argb = IntArray(w * h)
        src.getPixels(argb, 0, w, 0, 0, w, h)
        fun px(x: Int, y: Int): Int {
            val c = argb[y * w + x]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            return ((r shr 3) shl 11) or ((g shr 2) shl 5) or (b shr 3)
        }
        val bw = (w + 7) / 8
        val bh = (h + 7) / 8
        val header = ByteArrayOutputStream()
        val data = ByteArrayOutputStream()
        var off = bw * bh * 4
        val seq = IntArray(64)
        val rle = ByteArrayOutputStream()
        val lit = ArrayList<Int>(64)
        for (by in 0 until bh) for (bx in 0 until bw) {
            val lastX = minOf(bx * 8 + 7, w - 1)
            var n = 0
            for (r in 0 until 8) {
                val y = by * 8 + r
                for (k in 0 until 8) {
                    val c = if (r % 2 == 0) k else 7 - k
                    val x = bx * 8 + c
                    seq[n++] = if (y >= h) px(lastX, h - 1) else px(minOf(x, w - 1), y)
                }
            }
            rle.reset(); lit.clear()
            fun flush() {
                if (lit.isEmpty()) return
                rle.write(lit.size)
                lit.forEach { rle.write(it and 0xFF); rle.write(it shr 8) }
                lit.clear()
            }
            var i = 0
            while (i < 64) {
                var j = i
                while (j < 64 && seq[j] == seq[i]) j++
                if (j - i >= 2) {
                    flush()
                    rle.write(0x80 or (j - i)); rle.write(seq[i] and 0xFF); rle.write(seq[i] shr 8)
                    i = j
                } else {
                    lit.add(seq[i]); i++
                }
            }
            flush()
            val blk: ByteArray
            val raw: Int
            if (rle.size() < 128) {
                blk = rle.toByteArray(); raw = 0
            } else {
                blk = ByteArray(128).also { b -> for (p in 0 until 64) { b[p * 2] = seq[p].toByte(); b[p * 2 + 1] = (seq[p] shr 8).toByte() } }
                raw = 1
            }
            writeLe32(header, off or (blk.size shl 22) or (raw shl 31))
            data.write(blk)
            off += blk.size
        }
        return header.toByteArray() + data.toByteArray()
    }

    // ---------- container ----------

    fun buildContainer(thumb: ByteArray, photo: ByteArray, id: Int): ByteArray {
        val files = listOf(thumb, photo)
        val merged = ByteArrayOutputStream()
        val sizes = files.map { f ->
            merged.write(byteArrayOf(5, 2, 0, 0))
            writeLe32(merged, f.size)
            merged.write(f)
            val pad = (4 - f.size % 4) % 4
            repeat(pad) { merged.write(0xFF) }
            f.size + 8 + pad
        }
        val m = merged.toByteArray()
        val out = ByteArray(m.size + 258)
        "UBG CODE".toByteArray(Charsets.US_ASCII).copyInto(out, 0)
        putLe32(out, 8, m.size + 244)
        // 244-byte descriptor at 12: count, 3 pointer flags, x, y, ids, offsets of each photo in `merged`.
        out[12] = 1
        putLe32(out, 20, id)
        putLe32(out, 24, sizes[0])
        m.copyInto(out, 256)
        val crc = crc16(out, 12, out.size - 2)
        out[out.size - 2] = (crc and 0xFF).toByte()
        out[out.size - 1] = ((crc shr 8) and 0xFF).toByte()
        return out
    }

    /** CRP CRC (`h6o`), initial value 0xFEEA. */
    fun crc16(b: ByteArray, from: Int = 0, to: Int = b.size): Int {
        var i = CRC_INIT
        for (p in from until to) {
            val i3 = (((i and 255) shl 8) or ((i and 0xFF00) shr 8)) xor (b[p].toInt() and 255)
            val i4 = i3 xor ((i3 and 255) shr 4)
            val i5 = i4 xor ((i4 and 255) shl 12)
            i = i5 xor ((i5 and 255) shl 5)
        }
        return i and 0xFFFF
    }

    private fun writeLe32(o: ByteArrayOutputStream, v: Int) {
        o.write(v and 0xFF); o.write((v shr 8) and 0xFF); o.write((v shr 16) and 0xFF); o.write((v ushr 24) and 0xFF)
    }

    private fun putLe32(b: ByteArray, at: Int, v: Int) {
        b[at] = v.toByte(); b[at + 1] = (v shr 8).toByte(); b[at + 2] = (v shr 16).toByte(); b[at + 3] = (v ushr 24).toByte()
    }

    /** Square-crops [src], scales it to [side] and flattens any transparency onto black. */
    fun prepare(src: Bitmap, side: Int): Bitmap {
        val s = minOf(src.width, src.height)
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        val l = (src.width - s) / 2
        val t = (src.height - s) / 2
        canvas.drawBitmap(src, android.graphics.Rect(l, t, l + s, t + s), android.graphics.Rect(0, 0, side, side), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    // ---------- transfer ----------

    @Volatile private var busy = false

    /** Uploads [photo] as the watch's photo face (slot 1) with time/date in [textColor]; returns true on success. */
    suspend fun upload(photo: Bitmap, textColor: Int = Color.WHITE): Boolean {
        if (busy) return false
        if (!WatchManager.state.value.moYoung) { _status.value = Status.Failed("Watch not connected"); return false }
        busy = true
        _status.value = Status.Sending(0)
        try {
            val file = buildContainer(
                encodeJieli(prepare(photo, THUMB)),
                encodeJieli(prepare(photo, FACE)),
                (System.currentTimeMillis() / 1000).toInt(),
            )
            Log.d(TAG, "container ${file.size} bytes")
            val ok = transfer(file)
            if (!ok) return false
            sendLayout(textColor)
            Handler(Looper.getMainLooper()).postDelayed({ MoYoungStack.showFace(1) }, 800)
            _status.value = Status.Done
            return true
        } catch (e: Exception) {
            Log.w(TAG, "upload failed", e)
            _status.value = Status.Failed(e.message ?: "Upload failed")
            return false
        } finally {
            WatchManager.moYoungListener = null
            busy = false
        }
    }

    private suspend fun transfer(file: ByteArray, fileCmd: Int = CMD_FILE): Boolean {
        val result = CompletableDeferred<String?>() // null = ok, else error
        val crc = crc16(file)
        var packet = WatchManager.moYoungChunk
        var lastActivity = System.currentTimeMillis()
        WatchManager.moYoungListener = listener@{ f ->
            if (f.size < 5 || f[0] != 0xFE.toByte() || f[1] != 0xEA.toByte()) return@listener
            val cmd = f[4].toInt() and 0xFF
            val p = f.copyOfRange(5, f.size)
            when (cmd) {
                CMD_PACKAGE_LENGTH -> if (p.size >= 3 && p[0].toInt() == 1) {
                    packet = (p[1].toInt() and 0xFF) or ((p[2].toInt() and 0xFF) shl 8)
                    Log.d(TAG, "package length $packet")
                }
                fileCmd -> {
                    if (p.size < 2) return@listener
                    lastActivity = System.currentTimeMillis()
                    val idx = ((p[0].toInt() and 0xFF) shl 8) or (p[1].toInt() and 0xFF)
                    if (idx == 0xFFFF) {
                        val got = if (p.size >= 4) ((p[2].toInt() and 0xFF) shl 8) or (p[3].toInt() and 0xFF) else -1
                        Log.d(TAG, "watch crc %04X, ours %04X".format(got, crc))
                        val match = got == crc
                        WatchManager.sendMoYoung(fileCmd, if (match) ByteArray(4) else ByteArray(4) { -1 })
                        result.complete(if (match) null else "Checksum mismatch")
                    } else {
                        val start = idx * packet
                        if (start >= file.size) { result.complete("Watch asked past the end"); return@listener }
                        WatchManager.sendMoYoungData(file.copyOfRange(start, minOf(start + packet, file.size)))
                        _status.value = Status.Sending((idx * 100 / (file.size / packet + 1)).coerceIn(0, 99))
                    }
                }
            }
        }
        WatchManager.sendMoYoung(fileCmd, byteArrayOf((file.size ushr 24).toByte(), (file.size shr 16).toByte(), (file.size shr 8).toByte(), file.size.toByte()))
        // 30 s without a request from the watch = give up, as the SDK does.
        var err: String? = "Watch stopped responding"
        while (true) {
            val r = withTimeoutOrNull(1000) { result.await() }
            if (result.isCompleted) { err = r; break }
            if (System.currentTimeMillis() - lastActivity > 30_000) break
        }
        if (err != null) { _status.value = Status.Failed(err); Log.w(TAG, "transfer: $err") }
        return err == null
    }

    /**
     * Installs a complete MoYoung/Jieli face file (store format, "type 146" on the Watch Neo) into the
     * watch's downloaded-face slot: same transfer as the photo face, on command 0x74 (116).
     */
    suspend fun installFaceFile(file: ByteArray): Boolean {
        if (!WatchManager.state.value.moYoung) { _status.value = Status.Failed("Watch not connected"); return false }
        if (MoYoungFaceFile.isUntested(file)) {
            _status.value = Status.Failed("Analog faces are paused: they made the watch restart. Digital faces still work.")
            Log.w(TAG, "refused untested analog face file")
            return false
        }
        _status.value = Status.Sending(0)
        WatchManager.sendMoYoung(CMD_PACKAGE_LENGTH, byteArrayOf(1)) // as the SDK does before a Jieli face
        delay(300)
        val ok = transfer(file, CMD_FACE_FILE)
        WatchManager.moYoungListener = null
        if (ok) {
            // My Health then registers the downloaded face (sendJieliWatchFaceId(8, false)); without it the
            // watch sits on its green "installing" screen.
            WatchManager.sendMoYoung(CMD_JIELI, byteArrayOf(0x11, 0, 0, 0, 8))
            delay(1500)
            WatchManager.sendMoYoung(MoYoung.CMD_QUERY_FACE, ByteArray(0))
        }
        if (ok) _status.value = Status.Done
        Log.d(TAG, "face file install ok=$ok (${file.size} bytes)")
        return ok
    }

    private fun sendLayout(color: Int) {
        val p = ByteArrayOutputStream()
        p.write(byteArrayOf(0x26, 0x03, 1, 0, 0, 0))
        p.write(color ushr 24); p.write((color shr 16) and 0xFF); p.write((color shr 8) and 0xFF); p.write(color and 0xFF)
        elements.forEach { e -> p.write(e[0]); p.write(e[1] and 0xFF); p.write(e[1] shr 8); p.write(e[2] and 0xFF); p.write(e[2] shr 8) }
        WatchManager.sendMoYoung(CMD_JIELI, p.toByteArray())
    }
}
