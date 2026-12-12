package pe.yapevoice.business.parser

import java.text.Normalizer
import java.util.Locale

object TextNormalizer {
    private val SPACES = Regex("[\\s\\u00A0\\u2007\\u202F\\u200B\\u200C\\u200D\\u2060\\uFEFF]+")
    private val CONTROL = Regex("[\\p{Cc}&&[^\\n\\t]]")

    /** NFC + espacios colapsados + sin caracteres de control. Mantiene mayúsculas y tildes. */
    fun clean(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return Normalizer.normalize(raw, Normalizer.Form.NFC)
            .replace(CONTROL, " ")
            .replace(SPACES, " ")
            .trim()
    }

    /**
     * Minúsculas y sin tildes, **conservando la longitud** de la cadena (cada carácter se
     * reemplaza por otro) para poder recortar el texto original con los índices del plegado.
     * La entrada debe estar en NFC (ver [clean]).
     */
    fun fold(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val d = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
            sb.append(d[0].lowercaseChar())
        }
        return sb.toString()
    }

    /** Texto para búsquedas: sin tildes, minúsculas, espacios simples. */
    fun searchKey(s: String?): String = if (s.isNullOrBlank()) "" else fold(clean(s)).lowercase(Locale.ROOT)

    /** «JUAN PEREZ» → «Juan Perez». Si ya tiene minúsculas no se toca. */
    fun toDisplayName(name: String): String {
        val hasLower = name.any { it.isLowerCase() }
        if (hasLower) return name
        return name.lowercase(Locale.ROOT).split(' ').joinToString(" ") { w ->
            w.replaceFirstChar { c -> c.titlecase(Locale.ROOT) }
        }
    }
}
