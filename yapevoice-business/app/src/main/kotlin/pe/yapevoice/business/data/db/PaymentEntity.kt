package pe.yapevoice.business.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Resultado del análisis de la notificación. */
enum class ProcessStatus(val label: String) {
    /** Importe y remitente (si existe) se identificaron: cuenta para los totales. */
    RECOGNIZED("Reconocido"),

    /** Notificación de una app monitoreada cuyo formato no se entendió: NO suma a los totales. */
    UNKNOWN_FORMAT("Formato desconocido"),
}

/** Estado de la lectura en voz alta. */
enum class VoiceStatus(val label: String) {
    PENDING("En cola"),
    SPOKEN("Leído"),
    SKIPPED("Sin lectura"),
    FAILED("Error de voz"),
}

/**
 * Pago detectado. Montos en céntimos (Long) para no usar coma flotante con dinero.
 * [amountCents] es null cuando el formato no se reconoció: jamás se inventa un monto.
 */
@Entity(
    tableName = "payments",
    indices = [Index(value = ["dedupKey"], unique = true), Index(value = ["receivedAt"])],
)
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val senderName: String?,
    /** Nombre en minúsculas y sin tildes, para buscar. */
    val senderSearch: String,
    val amountCents: Long?,
    /** "PEN", "USD" o null si no se identificó. */
    val currency: String?,
    /** Etiqueta mostrada: Yape, Plin, nombre del banco… */
    val sourceApp: String,
    val sourcePackage: String,
    /** Momento de recepción (epoch ms). */
    val receivedAt: Long,
    /** yyyy-MM-dd en la zona horaria del teléfono al recibirse. */
    val date: String,
    /** HH:mm:ss en la zona horaria del teléfono al recibirse. */
    val time: String,
    val originalText: String,
    val status: ProcessStatus,
    val voiceStatus: VoiceStatus,
    /** Huella única de la notificación (evita registrarla dos veces). */
    val dedupKey: String,
) {
    val isRecognized: Boolean get() = status == ProcessStatus.RECOGNIZED && amountCents != null
}
