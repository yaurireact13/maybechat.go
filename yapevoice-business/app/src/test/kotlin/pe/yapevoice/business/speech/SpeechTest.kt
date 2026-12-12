package pe.yapevoice.business.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.yapevoice.business.data.settings.AppSettings
import pe.yapevoice.business.data.settings.PriorityMode
import pe.yapevoice.business.data.settings.UnknownMode

class SpeechPhraseBuilderTest {
    private val all = AppSettings()

    @Test fun ejemplosDelEnunciado() {
        assertEquals("Yape recibido. María Pérez. 50 soles.", SpeechPhraseBuilder.payment("Yape", "María Pérez", 5000, "PEN", all))
        assertEquals("Plin recibido. Juan Carlos. 120 soles.", SpeechPhraseBuilder.payment("Plin", "Juan Carlos", 12000, "PEN", all))
        assertEquals(
            "Pago recibido de 35 soles.",
            SpeechPhraseBuilder.payment("Yape", null, 3500, "PEN", all.copy(readApp = false)),
        )
    }

    @Test fun centimosYSingular() {
        assertEquals("35 soles con 50 céntimos", SpeechPhraseBuilder.amountPhrase(3550, "PEN", true))
        assertEquals("1 sol", SpeechPhraseBuilder.amountPhrase(100, "PEN", true))
        assertEquals("50 céntimos", SpeechPhraseBuilder.amountPhrase(50, "PEN", true))
        assertEquals("1 sol con 1 céntimo", SpeechPhraseBuilder.amountPhrase(101, "PEN", true))
        assertEquals("20 dólares", SpeechPhraseBuilder.amountPhrase(2000, "USD", true))
        assertEquals("35 con 50", SpeechPhraseBuilder.amountPhrase(3550, "PEN", false))
        assertEquals("35", SpeechPhraseBuilder.amountPhrase(3500, "PEN", false))
    }

    @Test fun opcionesDeLectura() {
        val s = all.copy(readName = false)
        assertEquals("Yape recibido. 50 soles.", SpeechPhraseBuilder.payment("Yape", "María", 5000, "PEN", s))
        val s2 = all.copy(readAmount = false)
        assertEquals("Yape recibido. María.", SpeechPhraseBuilder.payment("Yape", "María", 5000, "PEN", s2))
        val s3 = all.copy(readCurrency = false)
        assertEquals("Yape recibido. María. 50.", SpeechPhraseBuilder.payment("Yape", "María", 5000, "PEN", s3))
        val s4 = all.copy(readName = false, readAmount = false, readApp = false)
        assertEquals("Pago recibido.", SpeechPhraseBuilder.payment("Yape", "María", 5000, "PEN", s4))
    }

    @Test fun formatoDesconocido() {
        val txt = "Yape — algo raro S/ ???"
        assertNull(SpeechPhraseBuilder.unknown("Yape", txt, UnknownMode.SILENT))
        assertEquals("Notificación de Yape con formato desconocido.", SpeechPhraseBuilder.unknown("Yape", txt, UnknownMode.WARN_ONLY))
        val read = SpeechPhraseBuilder.unknown("Yape", txt, UnknownMode.READ_ORIGINAL)!!
        assertTrue(read.startsWith("Notificación de Yape con formato desconocido. Yape. algo raro"))
        assertTrue(SpeechPhraseBuilder.unknown("Yape", "x".repeat(1000), UnknownMode.READ_ORIGINAL)!!.length < 260)
    }
}

class SpeechQueueTest {
    @Test fun ordenDeLlegada() {
        val q = SpeechQueue<String>()
        q.add("A", PriorityMode.QUEUE); q.add("B", PriorityMode.QUEUE); q.add("C", PriorityMode.QUEUE)
        assertEquals(listOf("A", "B", "C"), generateSequence { q.poll() }.toList())
    }

    @Test fun masRecientePrimeroNoInterrumpe() {
        val q = SpeechQueue<String>()
        q.add("A", PriorityMode.QUEUE)
        val r = q.add("B", PriorityMode.NEWEST_FIRST)
        assertEquals(false, r.interruptCurrent)
        assertEquals(listOf("B", "A"), generateSequence { q.poll() }.toList())
    }

    @Test fun interrumpirPideCortarYReencolaDetras() {
        val q = SpeechQueue<String>()
        val r = q.add("NUEVO", PriorityMode.INTERRUPT)
        assertTrue(r.interruptCurrent)
        q.requeueInterrupted("VIEJO")
        assertEquals(listOf("NUEVO", "VIEJO"), generateSequence { q.poll() }.toList())
    }

    @Test fun reencolarEnColaVaciaPonePrimero() {
        val q = SpeechQueue<String>()
        q.requeueInterrupted("X")
        assertEquals("X", q.poll())
    }

    @Test fun limiteDeTamano() {
        val q = SpeechQueue<Int>(maxSize = 3)
        val dropped = (1..5).flatMap { q.add(it, PriorityMode.QUEUE).dropped }
        assertEquals(listOf(4, 5), dropped)
        assertEquals(3, q.size)
    }
}
