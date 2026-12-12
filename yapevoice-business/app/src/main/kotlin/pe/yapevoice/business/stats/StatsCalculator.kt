package pe.yapevoice.business.stats

import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.data.db.ProcessStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class CurrencyTotal(val currency: String, val cents: Long)

data class DaySummary(
    val date: LocalDate,
    /** Pagos reconocidos (todas las monedas). */
    val count: Int,
    /** Totales por moneda; soles primero. */
    val totals: List<CurrencyTotal>,
    val penTotalCents: Long,
    val penCount: Int,
    val averagePenCents: Long?,
    val largest: PaymentEntity?,
    val last: PaymentEntity?,
    /** Notificaciones del día que no se entendieron (no suman). */
    val unknownCount: Int,
    val hourlyPenCents: LongArray,
    val hourlyCount: IntArray,
) {
    /** Totales en otras monedas distintas de soles. */
    val otherTotals: List<CurrencyTotal> get() = totals.filter { it.currency != "PEN" }
}

data class DayComparison(
    val previousPenCents: Long,
    val previousCount: Int,
    val diffCents: Long,
    /** null cuando el día anterior no tiene pagos (no se puede calcular un porcentaje). */
    val diffPercent: Double?,
)

/**
 * Estadísticas del día. La suma sale **únicamente** de los registros detectados y reconocidos;
 * las notificaciones de formato desconocido nunca se suman.
 */
object StatsCalculator {
    fun summarize(date: LocalDate, payments: List<PaymentEntity>, zone: ZoneId = ZoneId.systemDefault()): DaySummary {
        val recognized = payments.filter { it.status == ProcessStatus.RECOGNIZED && it.amountCents != null }
        val pen = recognized.filter { (it.currency ?: "PEN") == "PEN" }
        val byCurrency = recognized.groupBy { it.currency ?: "PEN" }
            .map { (cur, list) -> CurrencyTotal(cur, list.sumOf { it.amountCents ?: 0L }) }
            .sortedWith(compareBy<CurrencyTotal>({ it.currency != "PEN" }, { it.currency }))
        val penTotal = pen.sumOf { it.amountCents ?: 0L }

        val hourly = LongArray(24)
        val hourlyCount = IntArray(24)
        for (p in pen) {
            val h = Instant.ofEpochMilli(p.receivedAt).atZone(zone).hour
            hourly[h] += p.amountCents ?: 0L
            hourlyCount[h]++
        }

        val ranking = pen.ifEmpty { recognized }
        return DaySummary(
            date = date,
            count = recognized.size,
            totals = byCurrency,
            penTotalCents = penTotal,
            penCount = pen.size,
            averagePenCents = if (pen.isEmpty()) null else penTotal / pen.size,
            largest = ranking.maxByOrNull { it.amountCents ?: 0L },
            last = recognized.maxWithOrNull(compareBy({ it.receivedAt }, { it.id })),
            unknownCount = payments.count { it.status == ProcessStatus.UNKNOWN_FORMAT },
            hourlyPenCents = hourly,
            hourlyCount = hourlyCount,
        )
    }

    fun compare(current: DaySummary, previous: DaySummary): DayComparison {
        val diff = current.penTotalCents - previous.penTotalCents
        val pct = if (previous.penTotalCents > 0) diff * 100.0 / previous.penTotalCents else null
        return DayComparison(previous.penTotalCents, previous.penCount, diff, pct)
    }
}
