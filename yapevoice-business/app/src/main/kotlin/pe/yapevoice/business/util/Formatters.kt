package pe.yapevoice.business.util

import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Formatters {
    private val ES_PE = Locale.forLanguageTag("es-PE")

    /** 12345 → «123.45» (siempre con punto, para CSV y cálculos). */
    fun plainAmount(cents: Long): String = String.format(Locale.ROOT, "%d.%02d", cents / 100, cents % 100)

    fun symbol(currency: String?): String = when (currency) {
        "USD" -> "US$"
        "PEN", null -> "S/"
        else -> currency
    }

    /** «S/ 1,234.50» */
    fun money(cents: Long, currency: String? = "PEN"): String {
        val whole = cents / 100
        val frac = cents % 100
        return String.format(Locale.US, "%s %,d.%02d", symbol(currency), whole, frac)
    }

    private val DAY_LONG = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy", ES_PE)
    private val DAY_SHORT = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)
    private val TIME_12 = DateTimeFormatter.ofPattern("hh:mm a", Locale.US)
    private val TIME_SEC = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)

    fun dayLong(d: LocalDate): String = d.format(DAY_LONG).replaceFirstChar { it.titlecase(ES_PE) }
    fun dayShort(d: LocalDate): String = d.format(DAY_SHORT)

    fun time(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        java.time.Instant.ofEpochMilli(epochMs).atZone(zone).format(TIME_12).lowercase(Locale.ROOT)

    fun timeSeconds(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        java.time.Instant.ofEpochMilli(epochMs).atZone(zone).format(TIME_SEC)

    fun dateTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val z = java.time.Instant.ofEpochMilli(epochMs).atZone(zone)
        return "${z.toLocalDate().format(DAY_SHORT)} · ${z.format(TIME_12).lowercase(Locale.ROOT)}"
    }

    /** «Hoy», «Ayer» o fecha corta. */
    fun relativeDay(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (d) {
        today -> "Hoy"
        today.minusDays(1) -> "Ayer"
        else -> dayShort(d)
    }
}
