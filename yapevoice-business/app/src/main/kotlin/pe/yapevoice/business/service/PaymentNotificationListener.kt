package pe.yapevoice.business.service

import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import pe.yapevoice.business.YapeVoiceApp

/**
 * Servicio que el sistema enlaza cuando el usuario concede «Acceso a notificaciones».
 * Solo reenvía el texto de las notificaciones al [PaymentProcessor]; este decide si pertenecen a
 * una app monitoreada. No pide ningún permiso adicional ni accede a otras apps.
 */
class PaymentNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        ReaderRuntime.setConnected(true)
        (application as YapeVoiceApp).container.speech.ensureInitialized()
    }

    override fun onListenerDisconnected() {
        ReaderRuntime.setConnected(false)
        // Pide al sistema que vuelva a enlazar el servicio (Android lo permite desde API 24).
        runCatching { requestRebind(ComponentName(this, PaymentNotificationListener::class.java)) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        val container = (application as YapeVoiceApp).container
        if (notification.packageName == packageName) return
        try {
            val incoming = NotificationExtractor.extract(notification) { info ->
                info?.let { runCatching { packageManager.getApplicationLabel(it).toString() }.getOrNull() }
            } ?: return
            container.processor.submit(incoming)
        } catch (t: Throwable) {
            Log.e(TAG, "No se pudo leer la notificación", t)
        }
    }

    private companion object {
        const val TAG = "PaymentListener"
    }
}
