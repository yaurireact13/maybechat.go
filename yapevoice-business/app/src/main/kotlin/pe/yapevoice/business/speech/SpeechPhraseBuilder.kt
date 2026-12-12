package pe.yapevoice.business.speech

import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.data.db.ProcessStatus
import pe.yapevoice.business.data.settings.AppSettings
import pe.yapevoice.business.data.settings.UnknownMode

/** Construye las frases que se pronuncian. Función pura: fácil de probar. */
object SpeechPhraseBuilder {
    private const val MAX_ORIGINAL_CHARS = 180

    /** "35 soles", "35 soles con 50 céntimos", "50 céntimos", "1 sol". */
    fun amountPhrase(cents: Long, currency: String?, includeCurrency: Boolean): String {
        val whole = cents / 100
        val frac = (cents % 100).toInt()
        val unit = if (includeCurrency) currencyWord(currency, whole, frac) else null
        return when {
            whole == 0L && unit != null -> "$frac ${centWord(currency, frac)}"
            frac == 0 -> listOfNotNull(whole.toString(), unit).joinToString(" ")
            else -> listOfNotNull(whole.toString(), unit).joinToString(" ") + " con $frac" +
                if (unit != null) " ${centWord(currency, frac)}" else ""
        }
    }

    private fun currencyWord(currency: String?, whole: Long, frac: Int): String? = when (currency) {
        "PEN" -> if (whole == 1L) "sol" else "soles"
        "USD" -> if (whole == 1L) "dólar" else "dólares"
        else -> null
    }

    private fun centWord(currency: String?, frac: Int): String = when (currency) {
        "USD" -> if (frac == 1) "centavo" else "centavos"
        else -> if (frac == 1) "céntimo" else "céntimos"
    }

    fun payment(
        label: String,
        name: String?,
        cents: Long,
        currency: String?,
        s: AppSettings,
    ): String {
        val head = if (s.readApp) "$label recibido" else "Pago recibido"
        val who = name?.takeIf { s.readName && it.isNotBlank() }
        val amount = if (s.readAmount) amountPhrase(cents, currency, s.readCurrency) else null
        return if (!s.readApp && who == null && amount != null) {
            "Pago recibido de $amount."
        } else {
            listOfNotNull(head, who, amount).joinToString(". ") + "."
        }
    }

    /** Frase para una notificación de una app monitoreada que no se entendió. Null = no decir nada. */
    fun unknown(label: String, originalText: String, mode: UnknownMode): String? = when (mode) {
        UnknownMode.SILENT -> null
        UnknownMode.WARN_ONLY -> "Notificación de $label con formato desconocido."
        UnknownMode.READ_ORIGINAL -> {
            val text = originalText.replace(" — ", ". ").take(MAX_ORIGINAL_CHARS)
            "Notificación de $label con formato desconocido. $text"
        }
    }

    /** Frase para un registro ya guardado (repetir última, leer desde el historial). */
    fun forEntity(e: PaymentEntity, s: AppSettings): String? =
        if (e.status == ProcessStatus.RECOGNIZED && e.amountCents != null) {
            payment(e.sourceApp, e.senderName, e.amountCents, e.currency, s)
        } else {
            unknown(e.sourceApp, e.originalText, s.unknownMode.takeIf { it != UnknownMode.SILENT } ?: UnknownMode.WARN_ONLY)
        }
}
