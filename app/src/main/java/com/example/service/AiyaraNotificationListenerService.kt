package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NotificationSummary(
    val key: String,
    val appLabel: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postedAtMillis: Long
)

/**
 * Privacy-conscious NotificationListenerService that only reads active notifications
 * when the user explicitly enables Notification Access in Android Settings and asks
 * AIYARA to read them. Stored strictly in memory and never uploaded automatically.
 */
class AiyaraNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        refreshActiveNotifications()
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshActiveNotifications()
    }

    private fun refreshActiveNotifications() {
        try {
            val pm = packageManager
            val items = activeNotifications.orEmpty()
                .filter { sbn ->
                    sbn.packageName != packageName && !sbn.isOngoing
                }
                .mapNotNull { sbn ->
                    val extras = sbn.notification.extras ?: return@mapNotNull null
                    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                    val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                        ?: extras.getCharSequence(Notification.EXTRA_TEXT))
                        ?.toString()?.trim().orEmpty()
                    if (title.isBlank() && text.isBlank()) return@mapNotNull null
                    val label = try {
                        val appInfo = pm.getApplicationInfo(sbn.packageName, 0)
                        pm.getApplicationLabel(appInfo).toString()
                    } catch (_: Exception) {
                        sbn.packageName.substringAfterLast('.')
                    }
                    NotificationSummary(
                        key = sbn.key,
                        appLabel = label,
                        packageName = sbn.packageName,
                        title = title,
                        text = text,
                        postedAtMillis = sbn.postTime
                    )
                }
                .sortedByDescending { it.postedAtMillis }
                .take(15)
            _recentNotifications.value = items
        } catch (_: Exception) {
            // Safe ignore if listener is tearing down
        }
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _recentNotifications = MutableStateFlow<List<NotificationSummary>>(emptyList())
        val recentNotifications: StateFlow<List<NotificationSummary>> = _recentNotifications.asStateFlow()

        fun isEnabledInSettings(context: Context): Boolean {
            return try {
                val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                    ?: return false
                val cn = ComponentName(context, AiyaraNotificationListenerService::class.java)
                flat.contains(cn.flattenToString()) || flat.contains(cn.flattenToShortString())
            } catch (_: Exception) {
                false
            }
        }
    }
}
