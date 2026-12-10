package com.pulsefit.app.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.provider.Telephony
import com.pulsefit.app.watch.MessageType

/** Receives every posted notification once the user grants Notification Access. */
class PulseNotificationListener : NotificationListenerService() {

    override fun onCreate() {
        super.onCreate()
        NotificationHub.init(this)
    }

    override fun onListenerConnected() {
        NotificationHub.listenerConnected.value = true
    }

    override fun onListenerDisconnected() {
        NotificationHub.listenerConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        // Ongoing system/progress notifications and group summaries are noise on a watch.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        val appName = appLabel(sbn.packageName)

        val isMedia = n.category == Notification.CATEGORY_TRANSPORT ||
            extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
            n.extras.getString(Notification.EXTRA_TEMPLATE)?.contains("MediaStyle") == true
        if (isMedia) {
            val album = extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()
                ?: extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()
            NotificationHub.onMedia(appName, title.ifBlank { null }, text.ifBlank { null }, album)
            return
        }
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0 && n.category != Notification.CATEGORY_CALL) return

        NotificationHub.onMessage(sbn.key, sbn.packageName, appName, title, text, classify(sbn.packageName, n))
    }

    private fun classify(pkg: String, n: Notification): MessageType {
        val smsPkg = runCatching { Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull()
        return when {
            n.category == Notification.CATEGORY_CALL -> MessageType.Call
            pkg == smsPkg || n.category == Notification.CATEGORY_MESSAGE && pkg.contains("messag") -> MessageType.Sms
            n.category == Notification.CATEGORY_EMAIL -> MessageType.Email
            pkg.contains("whatsapp") || pkg.contains("telegram") || pkg.contains("instagram") ||
                pkg.contains("facebook") || pkg.contains("twitter") || pkg.contains("snapchat") -> MessageType.Social
            else -> MessageType.App
        }
    }

    private fun appLabel(pkg: String): String = runCatching {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrElse { pkg.substringAfterLast('.') }
}
