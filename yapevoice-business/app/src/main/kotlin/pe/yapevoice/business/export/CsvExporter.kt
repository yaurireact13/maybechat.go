package pe.yapevoice.business.export

import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.util.Formatters
import java.io.Writer

/** Exportación a CSV (UTF-8 con BOM para que Excel respete las tildes). */
object CsvExporter {
    val BOM: String = 0xFEFF.toChar().toString()
    private const val EOL = "\r\n"

    val HEADER = listOf(
        "ID", "Fecha", "Hora", "Remitente", "Monto", "Moneda", "Aplicación", "Paquete",
        "Estado", "Estado de voz", "Texto original",
    )

    fun write(payments: List<PaymentEntity>, out: Writer) {
        out.write(BOM)
        out.write(HEADER.joinToString(",") { escape(it) })
        out.write(EOL)
        for (p in payments) {
            val row = listOf(
                p.id.toString(),
                p.date,
                p.time,
                p.senderName.orEmpty(),
                p.amountCents?.let { Formatters.plainAmount(it) }.orEmpty(),
                p.currency.orEmpty(),
                p.sourceApp,
                p.sourcePackage,
                p.status.label,
                p.voiceStatus.label,
                p.originalText,
            )
            out.write(row.joinToString(",") { escape(it) })
            out.write(EOL)
        }
        out.flush()
    }

    fun toString(payments: List<PaymentEntity>): String = java.io.StringWriter().also { write(payments, it) }.toString()

    /**
     * Escapa comillas/comas/saltos y neutraliza «inyección de fórmulas»: un remitente como
     * `=HYPERLINK(...)` no debe ejecutarse al abrir el CSV en Excel o Sheets.
     */
    fun escape(value: String): String {
        var v = value
        if (v.isNotEmpty() && v[0] in "=+-@\t\r") v = "'$v"
        val needsQuotes = v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }
}
