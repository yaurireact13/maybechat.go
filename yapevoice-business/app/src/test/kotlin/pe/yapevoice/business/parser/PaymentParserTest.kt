package pe.yapevoice.business.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentParserTest {
    private val parser = PaymentParser()

    private fun parse(title: String?, text: String?, big: String? = null) =
        parser.parse(NotificationContent(title = title, text = text, bigText = big))

    // ------------------------------------------------------------ pagos recibidos

    @Test fun yapeEnvioUnPago() {
        val r = parse("Yape", "Juan Pérez te envió un pago por S/ 10")
        assertEquals(Verdict.RECEIVED_PAYMENT, r.verdict)
        assertEquals("Juan Pérez", r.senderName)
        assertEquals(1000L, r.amountCents)
        assertEquals("PEN", r.currency)
        assertEquals("Yape", r.labelHint)
    }

    @Test fun nombreEnElTituloConAppEnElTexto() {
        val r = parse("¡Yape! María García Rojas te envió S/ 25.50", null)
        assertEquals(Verdict.RECEIVED_PAYMENT, r.verdict)
        assertEquals("María García Rojas", r.senderName)
        assertEquals(2550L, r.amountCents)
    }

    @Test fun recibisteDeConPlin() {
        val r = parse("Plin", "Recibiste S/ 50.00 de María García por Plin")
        assertEquals(Verdict.RECEIVED_PAYMENT, r.verdict)
        assertEquals("María García", r.senderName)
        assertEquals(5000L, r.amountCents)
        assertEquals("Plin", r.labelHint)
    }

    @Test fun plineoConInicial() {
        val r = parse(null, "Carlos R. te plineó S/ 120")
        assertEquals(Verdict.RECEIVED_PAYMENT, r.verdict)
        assertEquals("Carlos R", r.senderName)
        assertEquals(12_000L, r.amountCents)
        assertEquals("Plin", r.labelHint)
    }

    @Test fun nombreEnMayusculasSePasaATitulo() {
        val r = parse("Yape", "JUAN PEREZ te yapeó S/ 1,250.50")
        assertEquals("Juan Perez", r.senderName)
        assertEquals(125_050L, r.amountCents)
    }

    @Test fun importeEnSolesSinSimbolo() {
        val r = parse("Pago", "Te llegó un pago de 35 soles")
        assertEquals(Verdict.RECEIVED_PAYMENT, r.verdict)
        assertEquals(3500L, r.amountCents)
        assertNull(r.senderName)
    }

    @Test fun etiquetaRemitente() {
        val r = parse("Abono recibido", "Importe: S/ 80.00. Remitente: Ana Torres. Hoy 10:32")
        assertEquals(Verdict.RECEIVED_PAYMENT, r.verdict)
        assertEquals("Ana Torres", r.senderName)
        assertEquals(8000L, r.amountCents)
    }

    @Test fun usaBigTextSiTieneMasInformacion() {
        val r = parse("Yape", "Juan te envió…", "Juan Quispe Mamani te envió un pago por S/ 7.50")
        assertEquals(750L, r.amountCents)
    }

    @Test fun dolares() {
        val r = parse("Pago recibido", "Recibiste US$ 20.00 de Mark Smith")
        assertEquals(Verdict.RECEIVED_PAYMENT, r.verdict)
        assertEquals("USD", r.currency)
        assertEquals(2000L, r.amountCents)
        assertEquals("Mark Smith", r.senderName)
    }

    @Test fun ignoraSaldoYTomaElImporteDelPago() {
        val r = parse("Yape", "Rosa Díaz te envió S/ 15. Tu saldo disponible es S/ 1,200.00")
        assertEquals(1500L, r.amountCents)
    }

    // ------------------------------------------------------------ ignorados

    @Test fun envioPropioSeIgnora() {
        assertEquals(Verdict.IGNORED, parse("¡Yapeaste!", "Enviaste S/ 15 a María Pérez").verdict)
        assertEquals(Verdict.IGNORED, parse("Yape", "Pagaste S/ 20 a Bodega Luz").verdict)
    }

    @Test fun solicitudDePagoSeIgnora() {
        val r = parse("Yape", "Luis Vega te solicitó S/ 30")
        assertEquals(Verdict.IGNORED, r.verdict)
        assertEquals(Verdict.IGNORED, parse("Yape", "Solicitud de pago de S/ 20").verdict)
    }

    @Test fun operacionFallidaSeIgnora() {
        assertEquals(Verdict.IGNORED, parse("Yape", "Tu yape de S/ 10 fue rechazado").verdict)
    }

    @Test fun publicidadSeIgnora() {
        assertEquals(Verdict.IGNORED, parse("Yape", "Yapea y gana hasta S/ 100 de premio").verdict)
        assertEquals(Verdict.IGNORED, parse("Banco", "Tu saldo disponible es S/ 1,200.00").verdict)
    }

    @Test fun sinTextoSeIgnora() {
        assertEquals(Verdict.IGNORED, parse(null, "   ").verdict)
    }

    // ------------------------------------------------------------ formato desconocido (nunca inventa)

    @Test fun recibidoSinImporteEsDesconocidoYNoInventaMonto() {
        val r = parse("Yape", "Recibiste un pago de Juan Pérez")
        assertEquals(Verdict.UNKNOWN_FORMAT, r.verdict)
        assertNull(r.amountCents)
        assertNull(r.senderName)
    }

    @Test fun importeSinDireccionEsDesconocido() {
        val r = parse("Plin", "Movimiento Plin por S/ 40.00")
        assertEquals(Verdict.UNKNOWN_FORMAT, r.verdict)
        assertNull(r.amountCents) // no se suma: no se sabe si es un abono
    }

    // ------------------------------------------------------------ importes

    @Test fun variantesDelSimbolo() {
        for (txt in listOf("S/50", "S/ 50", "S/. 50", "s/ 50.00", "PEN 50.00")) {
            val r = parse("Yape", "Ana Ruiz te envió $txt")
            assertEquals("falló con «$txt»", 5000L, r.amountCents)
        }
    }

    @Test fun formatoEuropeoYMiles() {
        assertEquals(123_450L, parse("Yape", "Ana Ruiz te envió S/ 1.234,50").amountCents)
        assertEquals(123_400L, parse("Yape", "Ana Ruiz te envió S/ 1,234").amountCents)
    }

    // ------------------------------------------------------------ formatos personalizados

    @Test fun formatoPersonalizadoTienePrioridad() {
        val p = PaymentParser(listOf("""(?<name>[A-Za-zÁÉÍÓÚáéíóúñ ]+) abonó (?<amount>[\d.,]+) soles"""))
        val r = p.parse(NotificationContent(title = "Caja", text = "Pedro Salas abonó 45.50 soles"))
        assertEquals(Verdict.RECEIVED_PAYMENT, r.verdict)
        assertEquals(4550L, r.amountCents)
        assertEquals("custom", if (r.rule.contains("personalizado")) "custom" else r.rule)
    }

    @Test fun formatoPersonalizadoInvalidoSeValida() {
        assertNotNull(PaymentParser.validateCustom("(").error)
        assertNotNull(PaymentParser.validateCustom("sin grupo (\\d+)").error)
        assertNotNull(PaymentParser.validateCustom("").error)
        assertNotNull(PaymentParser.validateCustom("x".repeat(400)).error)
        assertNull(PaymentParser.validateCustom("(?<amount>\\d+)").error)
    }

    @Test fun regexCatastroficaNoCuelga() {
        val evil = "(?<amount>(a+)+)b"
        val p = PaymentParser(listOf(evil))
        val start = System.nanoTime()
        val r = p.parse(NotificationContent(text = "a".repeat(5000) + " te envió algo"))
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("tardó $ms ms", ms < 2000)
        assertNotNull(r)
    }

    // ------------------------------------------------------------ normalizador

    @Test fun plegadoConservaLongitud() {
        val s = TextNormalizer.clean("  Ñandú   Pérez Lópéz ")
        assertEquals(s.length, TextNormalizer.fold(s).length)
        assertEquals("nandu perez lopez", TextNormalizer.fold(s))
    }

    @Test fun nombreSeNormalizaParaBuscar() {
        assertEquals("maria perez", TextNormalizer.searchKey("MARÍA  Pérez"))
    }
}
