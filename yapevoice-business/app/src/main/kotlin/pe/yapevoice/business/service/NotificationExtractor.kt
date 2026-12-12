package pe.yapevoice.business.service

import android.app.Notification
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.service.notification.StatusBarNotification
import pe.yapevoice.business.parser.NotificationContent

/** Notificación ya reducida a lo que necesita el procesador (sin objetos de Android). */
data class IncomingNotification(
    val packageName: String,
    val content: NotificationContent,
    /** `Notification.when`: identifica la notificación (no cambia en las actualizaciones). */
    val whenMs: Long,
    val postTimeMs: Long,
    /** Etiqueta de la app emisora si el sistema la expone (solo para la lista de paquetes vistos). */
    val appLabel: String?,
)

object NotificationExtractor {
    /** Devuelve null para notificaciones que nunca son un pago (resúmenes de grupo, en curso). */
    fun extract(sbn: StatusBarNotification, labelOf: (ApplicationInfo?) -> String?): IncomingNotification? {
        val n = sbn.notification ?: return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return null
        val e = n.extras ?: Bundle.EMPTY
        fun cs(key: String): String? = e.getCharSequence(key)?.toString()

        val lines = e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }.orEmpty()
        // EXTRA_MESSAGES (MessagingStyle): cada elemento es un Bundle con la clave "text".
        val messages = runCatching {
            @Suppress("DEPRECATION")
            val arr = e.getParcelableArray(Notification.EXTRA_MESSAGES)
            arr.orEmpty().mapNotNull { (it as? Bundle)?.getCharSequence("text")?.toString() }
        }.getOrDefault(emptyList())

        @Suppress("DEPRECATION")
        val appInfo = runCatching { e.getParcelable<ApplicationInfo>("android.appInfo") }.getOrNull()

        return IncomingNotification(
            packageName = sbn.packageName,
            content = NotificationContent(
                title = cs(Notification.EXTRA_TITLE),
                text = cs(Notification.EXTRA_TEXT),
                bigText = cs(Notification.EXTRA_BIG_TEXT),
                subText = cs(Notification.EXTRA_SUB_TEXT),
                lines = lines + messages,
            ),
            whenMs = n.`when`,
            postTimeMs = sbn.postTime,
            appLabel = labelOf(appInfo),
        )
    }
}
