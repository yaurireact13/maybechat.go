package pe.yapevoice.business.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.data.db.ProcessStatus
import pe.yapevoice.business.data.db.VoiceStatus

class CsvExporterTest {
    private fun entity(name: String?, text: String, cents: Long? = 1250) = PaymentEntity(
        id = 7, senderName = name, senderSearch = "", amountCents = cents, currency = "PEN", sourceApp = "Yape",
        sourcePackage = "com.bcp.innovacxion.yapeapp", receivedAt = 0, date = "2025-03-10", time = "09:15:00",
        originalText = text, status = ProcessStatus.RECOGNIZED, voiceStatus = VoiceStatus.SPOKEN, dedupKey = "k",
    )

    @Test fun cabeceraYFilaBasica() {
        val csv = CsvExporter.toString(listOf(entity("Ana Ruiz", "Ana Ruiz te envió S/ 12.50")))
        val lines = csv.removePrefix(CsvExporter.BOM).split("\r\n").filter { it.isNotEmpty() }
        assertEquals("ID,Fecha,Hora,Remitente,Monto,Moneda,Aplicación,Paquete,Estado,Estado de voz,Texto original", lines[0])
        assertEquals("7,2025-03-10,09:15:00,Ana Ruiz,12.50,PEN,Yape,com.bcp.innovacxion.yapeapp,Reconocido,Leído,Ana Ruiz te envió S/ 12.50", lines[1])
        assertTrue(csv.startsWith(CsvExporter.BOM))
    }

    @Test fun escapaComillasComasYSaltos() {
        assertEquals("\"a,b\"", CsvExporter.escape("a,b"))
        assertEquals("\"di \"\"hola\"\"\"", CsvExporter.escape("di \"hola\""))
        assertEquals("\"l1\nl2\"", CsvExporter.escape("l1\nl2"))
    }

    @Test fun neutralizaInyeccionDeFormulas() {
        assertEquals("'=HYPERLINK(\"http://x\")".let { "\"" + it.replace("\"", "\"\"") + "\"" }, CsvExporter.escape("=HYPERLINK(\"http://x\")"))
        assertEquals("'+cmd", CsvExporter.escape("+cmd"))
        assertEquals("'@SUM(A1)", CsvExporter.escape("@SUM(A1)"))
        assertEquals("'-1", CsvExporter.escape("-1"))
    }

    @Test fun montoDesconocidoQuedaVacio() {
        val csv = CsvExporter.toString(listOf(entity(null, "algo", cents = null)))
        assertTrue(csv.contains("7,2025-03-10,09:15:00,,,PEN,"))
    }
}
