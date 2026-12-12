package pe.yapevoice.business.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateRanges {
    /** Rango [inicio, fin) del día completo en epoch ms. */
    fun dayRange(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> =
        day.atStartOfDay(zone).toInstant().toEpochMilli() to day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun toLocalDate(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    /** Milisegundos hasta la próxima medianoche (para refrescar «hoy»). */
    fun msUntilMidnight(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Long {
        val next = toLocalDate(now, zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return (next - now).coerceAtLeast(1_000L)
    }

    val DATE_ISO: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
    val TIME_ISO: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)
}
