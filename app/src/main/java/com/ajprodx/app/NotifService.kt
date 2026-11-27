package com.ajprodx.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.*

class NotifService : NotificationListenerService() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var job: Job? = null

    override fun onListenerConnected() {
        Ble.start(this)
        job?.cancel()
        job = scope.launch {
            var n = 0
            while (true) {
                delay(60_000)
                if (Ble.ready) {
                    Sync.time(); Sync.battery(this@NotifService)
                    if (n % 30 == 0) Sync.weather(this@NotifService)
                    n++
                }
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
        if (title.isEmpty() && text.isEmpty()) return
        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) { sbn.packageName }
        fun clean(s: String, max: Int) = s.replace('\t', ' ').replace('\n', ' ').take(max)
        val msg = "${clean(app, 20)}\t${clean(title, 40)}\t${clean(text, 200)}"
        scope.launch { Ble.send(11, msg.toByteArray()) }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
