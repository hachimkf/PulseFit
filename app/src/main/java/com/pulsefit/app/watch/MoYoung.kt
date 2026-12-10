package com.pulsefit.app.watch

import com.pulsefit.app.ble.WatchManager

/**
 * MoYoung / CRP wire protocol, used by the TECNO Watch Neo (firmware `MOY-W6E2-*`).
 *
 * Taken from the CRP SDK that My Health 6.1.1.7 ships (`com.crrepa.ble`), not guessed:
 *  - GATT service `FEEA`; commands are written to `FEE2`, replies notify on `FEE3`.
 *  - Frame: `FE EA <ver> <len> <cmd> <payload…>` where len = payload + 5.
 *    ver = 0x10 when the chunk size is 20 (default MTU), otherwise 0x20 + (len >> 8).
 *  - A frame is written in chunks of min(MTU, 250) − 3, rounded down to a multiple of 4.
 *  - Notification = command 0x41: `<type byte><UTF-8 text>`, text cut to 230 bytes with "…".
 */
object MoYoung {
    const val CMD_MESSAGE = 0x41
    /** Show face in [slot]: 1 = custom photo face, 2.. = built-in faces (4 on Watch Neo), then downloaded ones. */
    const val CMD_DISPLAY_FACE = 0x19
    /** Ask which face slot is showing; the watch answers `FE EA 20 06 29 <slot>`. */
    const val CMD_QUERY_FACE = 0x29

    fun frame(cmd: Int, payload: ByteArray, chunkSize: Int): ByteArray {
        val len = payload.size + 5
        val out = ByteArray(len)
        out[0] = 0xFE.toByte()
        out[1] = 0xEA.toByte()
        out[2] = when {
            chunkSize == 20 -> 0x10
            len > 255 -> (len shr 8) + 0x20
            else -> 0x20
        }.toByte()
        out[3] = len.toByte()
        out[4] = cmd.toByte()
        payload.copyInto(out, 5)
        return out
    }

    /**
     * TransConnect category (HANDOVER §6A) → CRP message type, exactly as My Health maps it:
     * `MessageBuilder.getMessageType` then the SDK's firmware-version remap (version 200).
     */
    fun messageType(category: Int): Int {
        val sdk = when (category) {
            in 1..9 -> category
            10 -> 130; 11 -> 131; 12 -> 46; 13 -> 12; 14 -> 31
            15 -> 33; 16 -> 14; 17 -> 34
            else -> 128
        }
        return when (sdk) { 4 -> 8; 5 -> 2; 8 -> 10; 130 -> 4; 131 -> 5; else -> sdk }
    }

    private const val MAX_TEXT_BYTES = 230

    fun messagePayload(category: Int, text: String): ByteArray {
        var s = text
        var cut = false
        while (s.toByteArray(Charsets.UTF_8).size > MAX_TEXT_BYTES) { s = s.dropLast(1); cut = true }
        if (cut) s += "…"
        val bytes = s.toByteArray(Charsets.UTF_8)
        return byteArrayOf((messageType(category) and 0xFF).toByte()) + bytes
    }
}

/** Watch stack for MoYoung/CRP watches. Active whenever the connected watch exposes service FEEA. */
object MoYoungStack : WatchStack {
    override val name = "MoYoung (CRP) protocol"
    override val canPushMessages: Boolean get() = WatchManager.state.value.moYoung
    /** Photo faces only (slot 1), via [MoYoungFaceUpload]. */
    override val canInstallFaces: Boolean get() = WatchManager.state.value.moYoung

    override fun sendPushMessage(title: String, content: String, type: MessageType, pkg: String): Boolean {
        val text = TransConnect.formatContent(title, content)
        if (text.isBlank()) return false
        val category = TransConnect.categoryFor(pkg, type)
        return WatchManager.sendMoYoung(MoYoung.CMD_MESSAGE, MoYoung.messagePayload(category, text))
    }

    override fun sendNowPlaying(artist: String?, title: String?, album: String?): Boolean {
        MoYoungFeatures.sendSongTitle(listOfNotNull(title, artist).joinToString(" - ").ifBlank { null })
        return MoYoungFeatures.sendPlaying(title != null)
    }

    /** Switches the watch to face [slot] and reads it back so the UI shows what the watch confirms. */
    fun showFace(slot: Int): Boolean =
        WatchManager.sendMoYoung(MoYoung.CMD_DISPLAY_FACE, byteArrayOf(slot.toByte())) &&
            WatchManager.sendMoYoung(MoYoung.CMD_QUERY_FACE, ByteArray(0))
}
