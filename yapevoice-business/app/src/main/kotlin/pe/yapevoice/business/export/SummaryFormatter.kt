package pe.yapevoice.business.export

import pe.yapevoice.business.stats.DayComparison
import pe.yapevoice.business.stats.DaySummary
import pe.yapevoice.business.util.Formatters
import java.util.Locale

/** Texto del resumen diario para compartir. Solo agregados: no incluye nombres de clientes. */
object SummaryFormatter {
    fun daily(s: DaySummary, cmp: DayComparison?): String = buildString {
        appendLine("YAPEVOICE BUSINESS — Resumen del día")
        appendLine(Formatters.dayLong(s.date))
        appendLine()
        appendLine("Total recibido: ${Formatters.money(s.penTotalCents)}")
        s.otherTotals.forEach { appendLine("Total ${it.currency}: ${Formatters.money(it.cents, it.currency)}") }
        appendLine("Pagos detectados: ${s.count}")
        s.averagePenCents?.let { appendLine("Promedio por pago: ${Formatters.money(it)}") }
        s.largest?.let { l -> l.amountCents?.let { appendLine("Mayor pago: ${Formatters.money(it, l.currency)}") } }
        s.last?.let { l ->
            l.amountCents?.let { appendLine("Último pago: ${Formatters.money(it, l.currency)} a las ${Formatters.time(l.receivedAt)}") }
        }
        if (cmp != null) {
            val sign = if (cmp.diffCents >= 0) "+" else "-"
            val abs = Formatters.money(kotlin.math.abs(cmp.diffCents))
            val pct = cmp.diffPercent?.let { String.format(Locale.US, " (%s%.1f%%)", if (it >= 0) "+" else "-", kotlin.math.abs(it)) }.orEmpty()
            appendLine("Frente al día anterior (${Formatters.money(cmp.previousPenCents)}): $sign$abs$pct")
        }
        if (s.unknownCount > 0) appendLine("Notificaciones no reconocidas (no suman): ${s.unknownCount}")
        appendLine()
        append("Calculado solo con las notificaciones detectadas en este teléfono; no es una verificación bancaria.")
    }
}
