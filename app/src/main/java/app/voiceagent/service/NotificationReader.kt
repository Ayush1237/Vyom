package app.voiceagent.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

data class NotificationItem(val app: String, val title: String, val text: String)

/** Lets her read your notifications aloud ("what did I miss?"). Turned on once in Settings. */
class NotificationReader : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        instance = null
        super.onListenerDisconnected()
    }

    /** Newest first, skipping ongoing ones (music, downloads) and our own. */
    fun recent(max: Int = 8): List<NotificationItem> {
        val pm = packageManager
        return try {
            activeNotifications.orEmpty()
                .filter { !it.isOngoing && it.packageName != packageName }
                .sortedByDescending { it.postTime }
                .mapNotNull { sbn ->
                    val extras = sbn.notification.extras
                    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                    val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
                        ?.toString().orEmpty()
                    if (title.isBlank() && text.isBlank()) return@mapNotNull null
                    val app = try {
                        pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
                    } catch (e: Exception) {
                        sbn.packageName
                    }
                    NotificationItem(app, title, text)
                }
                .distinctBy { Triple(it.app, it.title, it.text) }
                .take(max)
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    companion object {
        @Volatile
        var instance: NotificationReader? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(context, NotificationReader::class.java).flattenToString()
            return enabled.split(':').any { it == me }
        }
    }
}
