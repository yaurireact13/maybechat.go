package pe.yapevoice.business.service

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Estado en memoria del servicio de notificaciones (lo actualiza el propio servicio). */
object ReaderRuntime {
    private val _connected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _connected.asStateFlow()

    fun setConnected(value: Boolean) {
        _connected.value = value
    }

    /** ¿El usuario concedió «Acceso a notificaciones» a esta app? */
    fun isAccessGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** Pide al sistema que vuelva a enlazar el servicio (si no está conectado). */
    fun requestRebind(context: Context) {
        runCatching {
            android.service.notification.NotificationListenerService.requestRebind(
                android.content.ComponentName(context, PaymentNotificationListener::class.java)
            )
        }
    }

    /** Intento para abrir la pantalla del sistema donde se concede el acceso a notificaciones. */
    fun accessSettingsIntent(): Intent = Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
