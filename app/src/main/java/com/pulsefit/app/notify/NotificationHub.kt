package com.pulsefit.app.notify

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import com.pulsefit.app.watch.MessageType
import com.pulsefit.app.watch.TransConnectStack
import com.pulsefit.app.watch.WatchLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AppNotice(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val time: Long,
    val type: MessageType,
    val delivered: Delivery,
    /** TransConnect `TCWatchPushMessage` bytes (HANDOVER §6A) this notice maps to. */
    val payload: ByteArray? = null,
)

enum class Delivery { Sent, Queued, Filtered, Duplicate, RateLimited }

data class NowPlaying(val title: String?, val artist: String?, val album: String?, val app: String, val time: Long)

data class AppRule(val packageName: String, val appName: String, val enabled: Boolean, val lastSeen: Long)

/**
 * Phone-side notification pipeline (HANDOVER §4):
 * listener → media divert → master switch → per-app allowlist → per-app min interval →
 * de-duplication → sanitising → WatchLink.sendPushMessage.
 */
object NotificationHub {
    private lateinit var prefs: SharedPreferences
    private lateinit var appContext: Context

    private const val MIN_INTERVAL_MS = 3_000L
    private const val MEDIA_DEDUPE_MS = 2_000L
    private const val MAX_FEED = 40

    private val _feed = MutableStateFlow<List<AppNotice>>(emptyList())
    val feed: StateFlow<List<AppNotice>> = _feed.asStateFlow()

    private val _apps = MutableStateFlow<List<AppRule>>(emptyList())
    val apps: StateFlow<List<AppRule>> = _apps.asStateFlow()

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    private val _mirroring = MutableStateFlow(true)
    val mirroring: StateFlow<Boolean> = _mirroring.asStateFlow()

    /** Listener service connected right now (access granted and bound). */
    val listenerConnected = MutableStateFlow(false)

    private val lastSentByApp = HashMap<String, Long>()
    private val lastBodyByApp = HashMap<String, String>()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences("notify", Context.MODE_PRIVATE)
        _mirroring.value = prefs.getBoolean("mirror", true)
        _apps.value = prefs.getStringSet("apps", emptySet()).orEmpty().mapNotNull { row ->
            val parts = row.split('|')
            if (parts.size < 3) null else AppRule(parts[0], parts[1], parts[2] == "1", parts.getOrNull(3)?.toLongOrNull() ?: 0L)
        }.sortedByDescending { it.lastSeen }
    }

    fun hasAccess(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(context, PulseNotificationListener::class.java).flattenToString()
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    fun setMirroring(on: Boolean) {
        _mirroring.value = on
        prefs.edit().putBoolean("mirror", on).apply()
    }

    fun setAppEnabled(pkg: String, on: Boolean) {
        _apps.update { list -> list.map { if (it.packageName == pkg) it.copy(enabled = on) else it } }
        saveApps()
    }

    private fun saveApps() {
        prefs.edit().putStringSet(
            "apps",
            _apps.value.map { "${it.packageName}|${it.appName.replace('|', ' ')}|${if (it.enabled) 1 else 0}|${it.lastSeen}" }.toSet(),
        ).apply()
    }

    private fun ruleFor(pkg: String, appName: String): AppRule {
        val existing = _apps.value.firstOrNull { it.packageName == pkg }
        val now = System.currentTimeMillis()
        val rule = existing?.copy(lastSeen = now, appName = appName) ?: AppRule(pkg, appName, enabled = true, lastSeen = now)
        _apps.update { list -> (listOf(rule) + list.filter { it.packageName != pkg }).sortedByDescending { it.lastSeen } }
        saveApps()
        return rule
    }

    // ---- ingress (called by PulseNotificationListener) ----

    fun onMedia(app: String, title: String?, artist: String?, album: String?) {
        val prev = _nowPlaying.value
        val now = System.currentTimeMillis()
        if (prev != null && prev.title == title && prev.artist == artist && now - prev.time < MEDIA_DEDUPE_MS) return
        _nowPlaying.value = NowPlaying(title, artist, album, app, now)
        if (WatchLink.isConnected) WatchLink.stack.sendNowPlaying(artist, title, album)
    }

    fun onMessage(key: String, pkg: String, appName: String, rawTitle: String, rawText: String, type: MessageType) {
        val rule = ruleFor(pkg, appName)
        val title = sanitize(rawTitle, 64)
        val text = sanitize(rawText, 240)
        if (title.isBlank() && text.isBlank()) return
        val now = System.currentTimeMillis()
        val body = "$title\u0000$text"

        val delivery = when {
            !_mirroring.value || !rule.enabled -> Delivery.Filtered
            lastBodyByApp[pkg] == body -> Delivery.Duplicate
            now - (lastSentByApp[pkg] ?: 0L) < MIN_INTERVAL_MS -> Delivery.RateLimited
            WatchLink.isConnected && WatchLink.stack.canPushMessages &&
                WatchLink.stack.sendPushMessage(title, text, type, pkg) -> Delivery.Sent
            else -> Delivery.Queued
        }
        if (delivery == Delivery.Sent || delivery == Delivery.Queued) {
            lastSentByApp[pkg] = now
            lastBodyByApp[pkg] = body
        }
        val payload = if (delivery == Delivery.Filtered) null else TransConnectStack.buildPayload(title, text, type, pkg)
        val notice = AppNotice(key, pkg, appName, title, text, now, type, delivery, payload)
        _feed.update { (listOf(notice) + it.filter { n -> n.key != key }).take(MAX_FEED) }
    }

    /** Strips control chars / emoji the watch fonts can't render and trims to the watch's limit. */
    private fun sanitize(s: String, max: Int): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length && sb.length < max) {
            val cp = s.codePointAt(i)
            val keep = when {
                Character.isISOControl(cp) && cp != '\n'.code -> false
                cp in 0x1F000..0x1FAFF -> false   // emoji / pictographs
                cp in 0x2600..0x27BF -> false     // misc symbols & dingbats
                cp in 0xFE00..0xFE0F || cp == 0x200D -> false // variation selectors / ZWJ
                else -> true
            }
            if (keep) sb.appendCodePoint(if (cp == '\n'.code) ' '.code else cp)
            i += Character.charCount(cp)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }
}
