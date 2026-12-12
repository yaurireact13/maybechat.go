package pe.yapevoice.business.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.data.db.ProcessStatus
import pe.yapevoice.business.data.db.VoiceStatus
import java.time.LocalDate
import java.time.ZoneId

class StatsCalculatorTest {
    private val zone = ZoneId.of("America/Lima")
    private val day = LocalDate.of(2025, 3, 10)

    private fun p(id: Long, cents: Long?, hour: Int, status: ProcessStatus = ProcessStatus.RECOGNIZED, cur: String? = "PEN") =
        PaymentEntity(
            id = id, senderName = "N$id", senderSearch = "n$id", amountCents = cents, currency = cur,
            sourceApp = "Yape", sourcePackage = "x.y", receivedAt = day.atTime(hour, 30).atZone(zone).toInstant().toEpochMilli(),
            date = day.toString(), time = "$hour:30:00", originalText = "t", status = status,
            voiceStatus = VoiceStatus.SPOKEN, dedupKey = "k$id",
        )

    @Test fun totalesPromedioMayorYUltimo() {
        val s = StatsCalculator.summarize(day, listOf(p(1, 1000, 9), p(2, 2550, 14), p(3, 500, 11)), zone)
        assertEquals(3, s.count)
        assertEquals(4050L, s.penTotalCents)
        assertEquals(1350L, s.averagePenCents)
        assertEquals(2L, s.largest?.id)
        assertEquals(2L, s.last?.id) // el más reciente por hora
        assertEquals(1000L, s.hourlyPenCents[9])
        assertEquals(2550L, s.hourlyPenCents[14])
        assertEquals(1, s.hourlyCount[11])
    }

    @Test fun formatoDesconocidoNuncaSuma() {
        val s = StatsCalculator.summarize(day, listOf(p(1, 1000, 9), p(2, null, 10, ProcessStatus.UNKNOWN_FORMAT)), zone)
        assertEquals(1, s.count)
        assertEquals(1000L, s.penTotalCents)
        assertEquals(1, s.unknownCount)
    }

    @Test fun diaVacio() {
        val s = StatsCalculator.summarize(day, emptyList(), zone)
        assertEquals(0, s.count)
        assertEquals(0L, s.penTotalCents)
        assertNull(s.averagePenCents)
        assertNull(s.largest)
        assertNull(s.last)
    }

    @Test fun monedasSeparadas() {
        val s = StatsCalculator.summarize(day, listOf(p(1, 1000, 9), p(2, 2000, 10, cur = "USD")), zone)
        assertEquals(1000L, s.penTotalCents)
        assertEquals(listOf("PEN", "USD"), s.totals.map { it.currency })
        assertEquals(2000L, s.otherTotals.single().cents)
    }

    @Test fun comparacionConDiaAnterior() {
        val today = StatsCalculator.summarize(day, listOf(p(1, 15_000, 9)), zone)
        val prev = StatsCalculator.summarize(day.minusDays(1), listOf(p(2, 10_000, 9)), zone)
        val c = StatsCalculator.compare(today, prev)
        assertEquals(5000L, c.diffCents)
        assertNotNull(c.diffPercent)
        assertEquals(50.0, c.diffPercent!!, 0.001)
    }

    @Test fun comparacionSinDiaAnteriorNoTienePorcentaje() {
        val today = StatsCalculator.summarize(day, listOf(p(1, 15_000, 9)), zone)
        val prev = StatsCalculator.summarize(day.minusDays(1), emptyList(), zone)
        assertNull(StatsCalculator.compare(today, prev).diffPercent)
    }
}
