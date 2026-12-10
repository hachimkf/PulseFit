package com.pulsefit.app.watch

import com.pulsefit.app.ble.ConnectionState
import com.pulsefit.app.ble.WatchManager

/**
 * Stack-agnostic phone→watch API (the "device manager" contract from HANDOVER §5).
 * Every feature talks to this interface; each watch family plugs in its own transport.
 *
 * [MoYoungStack] drives CRP-based watches such as the TECNO Watch Neo; [TransConnectStack]
 * stays a placeholder for TransConnect-native watches until their framing is known.
 */
interface WatchStack {
    val name: String
    val canPushMessages: Boolean
    val canInstallFaces: Boolean
    fun sendPushMessage(title: String, content: String, type: MessageType, pkg: String): Boolean
    fun sendNowPlaying(artist: String?, title: String?, album: String?): Boolean
}

enum class MessageType { App, Sms, Call, Social, Email, Other }

object PendingVendorStack : WatchStack {
    override val name = "Waiting for vendor SDK"
    override val canPushMessages = false
    override val canInstallFaces = false
    override fun sendPushMessage(title: String, content: String, type: MessageType, pkg: String) = false
    override fun sendNowPlaying(artist: String?, title: String?, album: String?) = false
}

object WatchLink {
    /** MoYoung/CRP watches (e.g. TECNO Watch Neo) are detected by their FEEA service; others wait on TransConnect. */
    val stack: WatchStack
        get() = if (WatchManager.state.value.moYoung) MoYoungStack else TransConnectStack

    val isConnected: Boolean get() = WatchManager.state.value.connection == ConnectionState.Connected
}
