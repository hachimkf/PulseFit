package com.pulsefit.app.watch

import java.io.ByteArrayOutputStream

/**
 * TransConnect message contract (HANDOVER §6A, layers 1–3).
 *
 * Fully specified and implemented here: app-category codes, notify kinds, and the
 * `TCWatchPushMessage` protobuf payload. NOT specified (and therefore not implemented):
 * the layer-4 BLE framing — which characteristic carries it, packet header, chunking and
 * any auth handshake. [TransConnectStack] stays disabled until that framing is known
 * (traffic capture or the partner SDK); then only [TransConnectStack.frame] needs writing.
 */
object TransConnect {

    /** Layer 1 app-category codes, keyed by source package. Anything unmapped → 128 (Other). */
    private val CATEGORY_BY_PACKAGE = mapOf(
        "com.tencent.mm" to 2,
        "com.tencent.mobileqq" to 3,
        "com.whatsapp" to 4,
        "com.instagram.android" to 6,
        "com.skype.raider" to 7,
        "com.kakao.talk" to 8,
        "jp.naver.line.android" to 9,
        "com.facebook.katana" to 10,
        "com.twitter.android" to 11,
        "com.whatsapp.w4b" to 12,
        "com.facebook.orca" to 13,
        "com.snapchat.android" to 14,
        "com.google.android.youtube" to 15,
        "org.telegram.messenger" to 16,
        "com.linkedin.android" to 17,
        "com.vkontakte.android" to 18,
    )
    const val CATEGORY_SMS = 1
    const val CATEGORY_MISSED_CALL = 19
    const val CATEGORY_OTHER = 128

    enum class NotifyKind(val code: Int) { Unknown(0), Text(1), TextReply(2), Image(3), ImageReply(4) }

    fun categoryFor(pkg: String, type: MessageType): Int = when (type) {
        MessageType.Sms -> CATEGORY_SMS
        MessageType.Call -> CATEGORY_MISSED_CALL
        else -> CATEGORY_BY_PACKAGE[pkg] ?: CATEGORY_OTHER
    }

    /**
     * Layer 2 formatting: the adapter sends an empty title and the pipeline pre-formats `content`
     * (sender + text), with `pkg` identifying the source app.
     */
    fun formatContent(title: String, text: String): String =
        if (title.isBlank()) text else if (text.isBlank()) title else "$title: $text"

    /** Layer 3 wire model: `TCWatchPushMessage { 1:title string, 2:content string, 3:type int32, 4:pkg string }`. */
    fun encodePushMessage(title: String, content: String, type: Int, pkg: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun varint(v: Long) {
            var x = v
            while (true) {
                if (x and 0x7FL.inv() == 0L) { out.write(x.toInt()); return }
                out.write(((x and 0x7F) or 0x80).toInt())
                x = x ushr 7
            }
        }
        fun string(field: Int, s: String) {
            if (s.isEmpty()) return // proto3: default values are omitted
            val b = s.toByteArray(Charsets.UTF_8)
            varint(((field shl 3) or 2).toLong()); varint(b.size.toLong()); out.write(b)
        }
        string(1, title)
        string(2, content)
        if (type != 0) { varint(((3 shl 3) or 0).toLong()); varint(type.toLong()) }
        string(4, pkg)
        return out.toByteArray()
    }
}

/**
 * TransConnect watch stack. Builds the exact §6A payload; [frame] is the only missing piece.
 * Exposed so the Notifications screen can show the payload that *would* be sent.
 */
object TransConnectStack : WatchStack {
    override val name = "TransConnect (framing pending)"
    override val canPushMessages: Boolean get() = FRAMING_KNOWN
    override val canInstallFaces = false

    /** Flip to true once the layer-4 framing is implemented and verified against a capture. */
    private const val FRAMING_KNOWN = false

    @Volatile var lastPayload: ByteArray? = null
        private set

    fun buildPayload(title: String, content: String, type: MessageType, pkg: String): ByteArray =
        TransConnect.encodePushMessage(
            title = "",
            content = TransConnect.formatContent(title, content),
            type = TransConnect.categoryFor(pkg, type),
            pkg = pkg,
        ).also { lastPayload = it }

    override fun sendPushMessage(title: String, content: String, type: MessageType, pkg: String): Boolean = false
    override fun sendNowPlaying(artist: String?, title: String?, album: String?) = false

    /** Layer 4 — to implement from a btsnoop capture: header, chunking to MTU, target characteristic. */
    @Suppress("unused")
    private fun frame(payload: ByteArray): List<ByteArray> = TODO("TransConnect BLE framing not yet known")
}
