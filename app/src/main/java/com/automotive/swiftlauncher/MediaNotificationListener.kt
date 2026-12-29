package com.automotive.swiftlauncher

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class MediaNotificationListener : NotificationListenerService() {
    companion object {
        private var service: MediaNotificationListener? = null
        private var selectedPackage: String? = null
        private var observer: ((String?) -> Unit)? = null

        fun observeRoute(pkg: String?, callback: ((String?) -> Unit)?) {
            selectedPackage = pkg
            observer = callback
            service?.refresh()
        }
    }

    override fun onListenerConnected() { service = this; refresh() }
    override fun onListenerDisconnected() { service = null; observer?.invoke(null) }
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if(sbn.packageName == selectedPackage) refresh()
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if(sbn.packageName == selectedPackage) refresh()
    }

    private fun refresh() {
        val pkg = selectedPackage ?: return
        val notify = observer ?: return
        val route = try {
            activeNotifications.filter { it.packageName == pkg && it.notification.category == Notification.CATEGORY_NAVIGATION }
                .maxByOrNull { it.postTime }?.notification
        } catch (_: SecurityException) { null }
        val text = route?.extras?.let { extras ->
            listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
                .mapNotNull { extras.getCharSequence(it)?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                .distinct().joinToString("\n")
        }
        notify(text?.takeIf(String::isNotBlank))
    }
}
