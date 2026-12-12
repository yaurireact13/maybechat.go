package pe.yapevoice.business.parser

import java.util.Locale

/** Texto de una notificación, ya extraído del sistema. */
data class NotificationContent(
    val title: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val subText: String? = null,
    val lines: List<String> = emptyList(),
) {
    /** Fragmentos únicos, limpios y no vacíos, en orden de importancia. */
    fun segments(): List<String> {
        val body = bigText?.takeIf { it.isNotBlank() } ?: text
        return listOf(title, body, text.takeIf { body != text }, subText)
            .plus(lines)
            .map { TextNormalizer.clean(it) }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    /** Texto original legible, tal como se guarda en el historial. */
    fun originalText(): String = segments().joinToString(" — ")
}

enum class Verdict {
    /** Es un pago recibido y se entendió el importe. */
    RECEIVED_PAYMENT,

    /** Parece de pago pero el formato no se entendió (sin importe fiable o dirección dudosa). */
    UNKNOWN_FORMAT,

    /** No es un pago recibido (envío propio, solicitud, error, publicidad…). No se registra. */
    IGNORED,
}

data class ParsedNotification(
    val verdict: Verdict,
    val senderName: String? = null,
    val amountCents: Long? = null,
    val currency: String? = null,
    /** «Yape» / «Plin» si el propio texto lo menciona. */
    val labelHint: String? = null,
    /** Regla que produjo el resultado (para depuración en «Probar analizador»). */
    val rule: String = "",
    /** Motivo cuando no es un pago reconocido. */
    val reason: String = "",
)

/**
 * Analizador adaptable de notificaciones de pagos recibidos.
 *
 * - Trabaja sobre una copia «plegada» (minúsculas, sin tildes) con la misma longitud que el original.
 * - Nunca inventa datos: si no hay importe fiable devuelve [Verdict.UNKNOWN_FORMAT] con importe nulo.
 * - [customFormats]: expresiones regulares del usuario con los grupos con nombre `amount`
 *   (obligatorio), `name` y `currency` (opcionales). Se prueban antes que las reglas integradas.
 */
class PaymentParser(customFormats: List<String> = emptyList()) {

    private val custom: List<Regex> = customFormats.mapNotNull { compileCustom(it) }

    fun parse(content: NotificationContent): ParsedNotification {
        val segments = content.segments()
        if (segments.isEmpty()) return ParsedNotification(Verdict.IGNORED, reason = "La notificación no tiene texto")
        val joined = segments.joinToString(" • ")
        val folded = TextNormalizer.fold(joined)
        val label = when {
            "plin" in folded -> "Plin"
            "yape" in folded -> "Yape"
            else -> null
        }

        // 1) Formatos personalizados del usuario
        for (rx in custom) {
            val r = runCatching { matchCustom(rx, joined) }.getOrNull() ?: continue
            return r.copy(labelHint = label)
        }

        // 2) Rechazos explícitos
        FAILURE.find(folded)?.let {
            return ParsedNotification(Verdict.IGNORED, labelHint = label, reason = "Operación fallida o rechazada («${it.value}»)")
        }
        REQUEST.find(folded)?.let {
            return ParsedNotification(Verdict.IGNORED, labelHint = label, reason = "Solicitud de pago, no es un abono («${it.value}»)")
        }

        val amount = findAmount(folded)
        val received = RECEIVED.find(folded)
        val outgoing = OUTGOING.find(folded)

        if (received == null && outgoing != null) {
            return ParsedNotification(Verdict.IGNORED, labelHint = label, reason = "Es un envío tuyo («${outgoing.value}»)")
        }

        if (received != null) {
            if (amount == null) {
                return ParsedNotification(
                    Verdict.UNKNOWN_FORMAT, labelHint = label, rule = "recibido-sin-importe",
                    reason = "Parece un pago recibido pero no se identificó el importe",
                )
            }
            val name = extractName(segments)
            return ParsedNotification(
                Verdict.RECEIVED_PAYMENT,
                senderName = name,
                amountCents = amount.cents,
                currency = amount.currency,
                labelHint = label,
                rule = "recibido («${received.value}») + importe (${amount.rule})",
            )
        }

        // Sin indicador claro de dirección
        val paymentish = PAYMENTISH.containsMatchIn(folded)
        val promo = PROMO.containsMatchIn(folded)
        return if (paymentish && amount != null && !promo) {
            ParsedNotification(
                Verdict.UNKNOWN_FORMAT, labelHint = label, rule = "importe-sin-direccion",
                reason = "Hay un importe pero no queda claro que sea un pago recibido",
            )
        } else {
            ParsedNotification(Verdict.IGNORED, labelHint = label, reason = "No parece un pago recibido")
        }
    }

    // ---------------------------------------------------------------- importes

    private data class AmountHit(val cents: Long, val currency: String, val rule: String)

    private fun findAmount(f: String): AmountHit? {
        val hits = ArrayList<Pair<Int, AmountHit>>()
        for (m in PREFIX_AMOUNT.findAll(f)) {
            val cents = AmountParser.toCents(m.groupValues[2]) ?: continue
            hits += m.range.first to AmountHit(cents, currencyOf(m.groupValues[1]), "prefijo ${m.groupValues[1].trim()}")
        }
        for (m in SUFFIX_AMOUNT.findAll(f)) {
            val cents = AmountParser.toCents(m.groupValues[1]) ?: continue
            hits += m.range.first to AmountHit(cents, currencyOf(m.groupValues[2]), "sufijo ${m.groupValues[2]}")
        }
        // Se descartan importes que son saldos, comisiones o límites; se toma el primero del texto.
        return hits.sortedBy { it.first }.firstOrNull { (pos, _) ->
            val before = f.substring(maxOf(0, pos - 22), pos)
            !NOT_A_PAYMENT_AMOUNT.containsMatchIn(before)
        }?.second
    }

    private fun currencyOf(token: String): String {
        val t = token.replace(" ", "")
        return when {
            t.startsWith("s/") || t == "pen" || t.startsWith("sol") || t.startsWith("nuevos") -> "PEN"
            else -> "USD"
        }
    }

    // ---------------------------------------------------------------- remitente

    private fun extractName(segments: List<String>): String? {
        for (rule in NAME_RULES) {
            for (seg in segments) {
                val f = TextNormalizer.fold(seg)
                val m = rule.find(f) ?: continue
                val g = m.groups["name"] ?: continue
                val cleaned = cleanName(seg.substring(g.range.first, g.range.last + 1))
                if (cleaned != null) return cleaned
            }
        }
        return null
    }

    private fun cleanName(raw: String): String? {
        var words = raw.trim().trim('.', ',', ';', ':', '!', '¡', '-', '\'').split(' ').filter { it.isNotBlank() }
        // «Yape Juan Pérez te envió…» → se descarta la palabra de la app inicial
        while (words.isNotEmpty() && TextNormalizer.fold(words.first()).trim('.', '!', '¡') in LEADING_NOISE) {
            words = words.drop(1)
        }
        val name = words.joinToString(" ").trim()
        if (name.length !in 2..60) return null
        if (name.none { it.isLetter() }) return null
        if (TextNormalizer.fold(name) in NAME_BLACKLIST) return null
        return TextNormalizer.toDisplayName(name)
    }

    // ---------------------------------------------------------------- personalizados

    private fun compileCustom(pattern: String): Regex? = validateCustom(pattern).regex

    private fun matchCustom(rx: Regex, joined: String): ParsedNotification? {
        val m = rx.find(TimeLimitedCharSequence(joined)) ?: return null
        // Acceder a un grupo con nombre que el patrón no declara lanza excepción: se consulta con cuidado.
        fun group(name: String): String? = runCatching { m.groups[name]?.value }.getOrNull()
        val amountGroup = group("amount") ?: return null
        val cents = AmountParser.toCents(amountGroup) ?: return null
        val name = group("name")?.let { cleanName(TextNormalizer.clean(it)) }
        val currency = group("currency")?.let { currencyOf(TextNormalizer.fold(it)) } ?: "PEN"
        return ParsedNotification(
            Verdict.RECEIVED_PAYMENT, senderName = name, amountCents = cents, currency = currency,
            rule = "formato personalizado",
        )
    }

    class CustomValidation(val regex: Regex?, val error: String?)

    companion object {
        private const val NUM = """\d{1,3}(?:[.,]\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?"""
        private val PREFIX_AMOUNT = Regex("""(?<![a-z0-9])(s\s*/\s*\.?|pen|us\s*\$|usd|\$)\s*($NUM)(?![\d])""")
        private val SUFFIX_AMOUNT = Regex("""(?<![\d.,])($NUM)\s*(soles|sol|nuevos\s+soles|dolares|dolar|usd|pen)\b""")
        private val NOT_A_PAYMENT_AMOUNT = Regex("""(saldo|disponible|comision|limite|tope|maximo|minimo|restante)""")

        private val RECEIVED = Regex(
            """\b(?:te\s+(?:ha\s+|han\s+)?(?:envi(?:o|aron|ado)|yape(?:o|aron|ado)|plin(?:eo|earon|eado)|transfiri(?:o|eron)|transferido|deposit(?:o|aron|ado)|abon(?:o|aron|ado)|pag(?:o|aron|ado)|mand(?:o|aron|ado)|hizo|hicieron)|recibiste|has\s+recibido|ha\s+recibido|recibio|(?:yape|plin|pago|dinero|abono|deposito|transferencia)\s+recibid[oa]|recibid[oa]|te\s+llego|ingreso\s+de)\b"""
        )
        private val OUTGOING = Regex(
            """\b(?:enviaste|yapeaste|plineaste|pagaste|transferiste|realizaste|compraste|retiraste|depositaste|has\s+enviado|has\s+yapeado|has\s+pagado|has\s+realizado|tu\s+(?:yape|plin|pago|transferencia)\s+(?:fue\s+)?(?:enviad\w*|exitos\w*)|enviado\s+a|yapeo\s+exitoso|pago\s+exitoso|operacion\s+exitosa|constancia\s+de)\b"""
        )
        private val REQUEST = Regex(
            """\b(?:te\s+(?:ha\s+)?(?:solicit(?:o|ado|aron)|pid(?:io|ieron|ido)|cobr(?:o|ado|aron))|solicitud\s+de\s+(?:pago|yape|plin|cobro)|te\s+pide|te\s+solicita|te\s+esta\s+cobrando)\b"""
        )
        private val FAILURE = Regex(
            """\b(?:rechaz\w*|fallid\w*|fallo|no\s+se\s+pudo|no\s+fue\s+posible|error|expir\w*|cancelad\w*|anulad\w*|denegad\w*|insuficiente)\b"""
        )
        private val PAYMENTISH = Regex("""\b(?:yape\w*|plin\w*|pago|transfer\w*|deposit\w*|abono|recib\w*|dinero)\b""")
        private val PROMO = Regex("""\b(?:gana\w*|promo\w*|descuento|oferta|sorteo|premio|cupon|cashback|invita\w*|bono|regalo|publicidad|campana)\b""")

        private val LEADING_NOISE = setOf("yape", "plin", "yapeo", "plineo", "nuevo", "nueva", "pago", "recibido", "alerta", "hola")
        private val NAME_BLACKLIST = setOf("s", "un", "una", "pago", "yape", "plin", "tu", "cuenta", "dinero", "ti", "usted", "alguien")

        // Palabra de nombre: «Juan», «O'Neil», «Pérez-Gil» o inicial «P.». Hasta 6 palabras.
        private const val STOP = """(?:por|via|mediante|con|desde|traves|hoy|ayer|el|en|se|ha|te|al)"""
        private const val WORD = """(?!$STOP\b)(?:[a-z][a-z'\-]+|[a-z]\.)"""
        private const val NAME = """(?<name>$WORD(?:\s+$WORD){0,5})"""
        private const val END =
            """(?=\s+(?:por|via|mediante|con|desde|a\s+traves|el|en|a\s+las|a\s+tu|hoy|ayer|se|ha|te|al)\b|\s*[,;:!|•]|\s*\.\s|\s*\.?\s*$)"""

        private val NAME_RULES: List<Regex> = listOf(
            // Remitente: Juan Pérez
            Regex("""\b(?:remitente|origen|enviado\s+por|de\s+parte\s+de|ordenante|emisor)\s*[:\-]?\s*$NAME$END"""),
            // Juan Pérez te envió / te yapeó / te plineó …
            Regex(
                """(?:^|[:!¡|•]\s*|\s)$NAME\s+te\s+(?:ha\s+|han\s+)?(?:envi(?:o|aron|ado)|yape(?:o|aron|ado)|plin(?:eo|earon|eado)|transfiri(?:o|eron)|transferido|deposit(?:o|aron|ado)|abon(?:o|aron|ado)|pag(?:o|aron|ado)|mand(?:o|aron|ado)|hizo|hicieron)\b"""
            ),
            // Recibiste S/ 50 de Juan Pérez por Plin
            Regex("""\b(?:recibiste|has\s+recibido|ha\s+recibido|recibio|recibido)\b.*?\bde\s+$NAME$END"""),
            // Yape recibido de Juan / Plin de Juan
            Regex("""\b(?:yape|plin|yapeo|transferencia|pago)\s+(?:recibido\s+)?(?:de|por\s+parte\s+de)\s+$NAME$END"""),
            // S/ 50.00 de Juan Pérez
            Regex("""(?:s\s*/\s*\.?\s*[\d.,]+|[\d.,]+\s*soles)\s+de\s+$NAME$END"""),
        )

        /**
         * Valida una expresión propia: debe compilar, ser corta y contener el grupo `amount`.
         */
        fun validateCustom(pattern: String): CustomValidation {
            val p = pattern.trim()
            if (p.isEmpty()) return CustomValidation(null, "El patrón está vacío")
            if (p.length > 300) return CustomValidation(null, "El patrón es demasiado largo (máximo 300 caracteres)")
            if (!p.contains("(?<amount>")) return CustomValidation(null, "Falta el grupo (?<amount>…) con el importe")
            return try {
                CustomValidation(Regex(p, setOf(RegexOption.IGNORE_CASE)), null)
            } catch (e: Exception) {
                CustomValidation(null, "Expresión inválida: ${e.message?.lineSequence()?.firstOrNull() ?: "error de sintaxis"}")
            }
        }

        /** Normaliza el monto para mostrar «50,00» en logs de depuración. */
        fun describe(cents: Long?): String = cents?.let { String.format(Locale.ROOT, "%d.%02d", it / 100, it % 100) } ?: "—"
    }
}
