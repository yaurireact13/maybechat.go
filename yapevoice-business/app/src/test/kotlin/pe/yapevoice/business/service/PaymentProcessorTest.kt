package pe.yapevoice.business.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.data.db.ProcessStatus
import pe.yapevoice.business.data.db.VoiceStatus
import pe.yapevoice.business.data.settings.AppSettings
import pe.yapevoice.business.data.settings.DiscoveredApp
import pe.yapevoice.business.parser.NotificationContent
import pe.yapevoice.business.speech.SpeechItem
import pe.yapevoice.business.speech.Speaker
import java.time.ZoneId

private class FakeStore : PaymentStore {
    val rows = mutableListOf<PaymentEntity>()
    override suspend fun insert(payment: PaymentEntity): Long {
        if (rows.any { it.dedupKey == payment.dedupKey }) return -1 // índice único de Room
        val id = rows.size + 1L
        rows += payment.copy(id = id)
        return id
    }
    override suspend fun setVoiceStatus(id: Long, status: VoiceStatus) {}
}

private class FakeSettings(var value: AppSettings = AppSettings()) : SettingsSource {
    val discovered = mutableListOf<DiscoveredApp>()
    override suspend fun current() = value
    override suspend fun recordDiscovered(app: DiscoveredApp) { discovered += app }
}

private class FakeSpeaker : Speaker {
    val items = mutableListOf<SpeechItem>()
    override fun enqueue(item: SpeechItem) { items += item }
}

class PaymentProcessorTest {
    private val yape = "com.bcp.innovacxion.yapeapp"
    private var now = 1_700_000_000_000L
    private val store = FakeStore()
    private val settings = FakeSettings()
    private val speaker = FakeSpeaker()
    private val processor = PaymentProcessor(
        store, settings, speaker, CoroutineScope(Dispatchers.Unconfined), "pe.yapevoice.business",
        clock = { now }, zone = { ZoneId.of("America/Lima") },
    )

    private fun notif(text: String, pkg: String = yape, whenMs: Long = 1L, title: String? = "Yape") =
        IncomingNotification(pkg, NotificationContent(title = title, text = text), whenMs, whenMs, "Yape")

    private fun process(n: IncomingNotification) = runBlocking { processor.process(n) }

    @Test fun pagoRecibidoSeGuardaYSeLee() {
        val out = process(notif("María Pérez te envió un pago por S/ 50"))
        val saved = (out as Outcome.Saved).payment
        assertEquals(5000L, saved.amountCents)
        assertEquals("María Pérez", saved.senderName)
        assertEquals("maria perez", saved.senderSearch)
        assertEquals(ProcessStatus.RECOGNIZED, saved.status)
        assertEquals("2023-11-14", saved.date) // 1_700_000_000 s = 2023-11-14 22:13:20 UTC → 17:13:20 Lima
        assertEquals("17:13:20", saved.time)
        assertEquals(1, speaker.items.size)
        assertEquals("Yape recibido. María Pérez. 50 soles.", speaker.items[0].text)
        assertEquals(saved.id, speaker.items[0].paymentId)
    }

    @Test fun mismaNotificacionDosVecesSeRegistraUnaSolaVez() {
        val n = notif("Ana Ruiz te envió S/ 10")
        assertTrue(process(n) is Outcome.Saved)
        assertEquals(Outcome.Duplicate, process(n))
        now += 60_000 // fuera de la ventana corta: la huella persistente sigue bloqueando
        assertEquals(Outcome.Duplicate, process(n))
        assertEquals(1, store.rows.size)
        assertEquals(1, speaker.items.size)
    }

    @Test fun dosPagosIgualesPeroDistintaNotificacionSonDosPagos() {
        assertTrue(process(notif("Ana Ruiz te envió S/ 10", whenMs = 111)) is Outcome.Saved)
        now += 60_000
        assertTrue(process(notif("Ana Ruiz te envió S/ 10", whenMs = 222)) is Outcome.Saved)
        assertEquals(2, store.rows.size)
    }

    @Test fun repeticionRapidaConOtroWhenSeBloqueaPorVentana() {
        assertTrue(process(notif("Ana Ruiz te envió S/ 10", whenMs = 111)) is Outcome.Saved)
        now += 1_000
        assertEquals(Outcome.Duplicate, process(notif("Ana Ruiz te envió S/ 10", whenMs = 222)))
    }

    @Test fun appNoMonitoreadaSeIgnoraPeroSeDescubre() {
        assertEquals(Outcome.NotMonitored, process(notif("Juan te envió S/ 5", pkg = "com.whatsapp")))
        assertEquals(listOf("com.whatsapp"), settings.discovered.map { it.packageName })
        assertTrue(store.rows.isEmpty())
    }

    @Test fun lectorPausadoNoRegistraNiLee() {
        settings.value = settings.value.copy(readerEnabled = false)
        assertEquals(Outcome.ReaderPaused, process(notif("Ana Ruiz te envió S/ 10")))
        assertTrue(store.rows.isEmpty() && speaker.items.isEmpty())
    }

    @Test fun silencioRegistraPeroNoLee() {
        settings.value = settings.value.copy(mutedUntil = now + 60_000)
        val saved = (process(notif("Ana Ruiz te envió S/ 10")) as Outcome.Saved).payment
        assertEquals(VoiceStatus.SKIPPED, saved.voiceStatus)
        assertTrue(speaker.items.isEmpty())
    }

    @Test fun vozAutomaticaDesactivadaRegistraSinLeer() {
        settings.value = settings.value.copy(autoVoice = false)
        assertTrue(process(notif("Ana Ruiz te envió S/ 10")) is Outcome.Saved)
        assertTrue(speaker.items.isEmpty())
    }

    @Test fun formatoDesconocidoSeGuardaSinMontoYSeLeeElOriginal() {
        val saved = (process(notif("Recibiste un pago de Juan Pérez")) as Outcome.Saved).payment
        assertEquals(ProcessStatus.UNKNOWN_FORMAT, saved.status)
        assertNull(saved.amountCents)
        assertNull(saved.senderName)
        assertTrue(speaker.items.single().text.startsWith("Notificación de Yape con formato desconocido."))
        assertTrue(speaker.items.single().text.contains("Recibiste un pago de Juan Pérez"))
    }

    @Test fun enviosPropiosNoSeRegistran() {
        assertTrue(process(notif("Enviaste S/ 20 a Bodega Luz")) is Outcome.Ignored)
        assertTrue(store.rows.isEmpty())
    }

    @Test fun appDesactivadaNoSeProcesa() {
        settings.value = settings.value.copy(monitoredApps = settings.value.monitoredApps.map { it.copy(enabled = false) })
        assertEquals(Outcome.NotMonitored, process(notif("Ana Ruiz te envió S/ 10")))
    }

    @Test fun prioridadConfiguradaSePasaALaCola() {
        settings.value = settings.value.copy(priorityMode = pe.yapevoice.business.data.settings.PriorityMode.INTERRUPT)
        process(notif("Ana Ruiz te envió S/ 10"))
        assertEquals(pe.yapevoice.business.data.settings.PriorityMode.INTERRUPT, speaker.items.single().priority)
    }
}
