package pe.yapevoice.business.parser

import java.math.BigDecimal
import java.math.RoundingMode

/** Conversión de importes escritos de formas distintas («1,234.50», «1.234,50», «50», «S/ 5,5»). */
object AmountParser {
    /** Importe máximo aceptado (evita cifras absurdas por un mal análisis): 99 999 999,99. */
    private const val MAX_CENTS = 9_999_999_999L

    /** @return importe en céntimos, o null si el texto no es un importe válido y mayor que cero. */
    fun toCents(raw: String): Long? {
        val s = raw.trim()
        if (s.isEmpty() || !s.all { it.isDigit() || it == '.' || it == ',' }) return null
        if (s.first() !in '0'..'9' || s.last() !in '0'..'9') return null

        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')
        val decimalSep: Char? = when {
            lastDot >= 0 && lastComma >= 0 -> if (lastDot > lastComma) '.' else ','
            lastDot >= 0 || lastComma >= 0 -> {
                val sep = if (lastDot >= 0) '.' else ','
                val count = s.count { it == sep }
                val after = s.length - s.lastIndexOf(sep) - 1
                val before = s.substringBefore(sep).length
                when {
                    count > 1 -> null // 1.234.567 → separador de miles
                    after in 1..2 -> sep // 50.5 / 50.25 → decimales
                    after == 3 && before in 1..3 -> null // 1.234 → miles
                    else -> return null // 1234.567: ambiguo, no se adivina
                }
            }
            else -> null
        }

        val normalized = buildString {
            for (ch in s) when {
                ch.isDigit() -> append(ch)
                ch == decimalSep -> append('.')
                // cualquier otro separador se considera de miles y se descarta
            }
        }
        val value = runCatching { BigDecimal(normalized) }.getOrNull() ?: return null
        if (value.scale() > 2) return null
        val cents = value.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).toBigInteger()
        if (cents.bitLength() > 62) return null
        val result = cents.toLong()
        return if (result in 1..MAX_CENTS) result else null
    }
}
