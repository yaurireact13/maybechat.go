package pe.yapevoice.business.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pe.yapevoice.business.data.db.ProcessStatus
import pe.yapevoice.business.data.settings.ThemeMode
import pe.yapevoice.business.service.Outcome

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class AppFlowTest : UiTestBase() {

    private fun tab(label: String): androidx.compose.ui.test.SemanticsNodeInteraction {
        settle()
        return rule.onNode(hasText(label) and androidx.compose.ui.test.hasClickAction())
    }

    @Test
    fun homeShowsMissingAccessThenActiveWhenGranted() {
        settle()
        rule.onNodeWithText("YAPEVOICE").assertIsDisplayed()
        awaitText("FALTA ACCESO A NOTIFICACIONES")
        rule.onNodeWithText("Aún no se detectan pagos").assertIsDisplayed()
        screenshot("01_home_sin_acceso")

        grantNotificationAccess()
        // vuelve de Ajustes: la pantalla se actualiza al reanudar (aquí forzamos el ciclo de vida)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        awaitText("LECTOR DE PAGOS ACTIVO")
        rule.onNodeWithText("ACTIVAR LECTOR").assertIsNotEnabled()
        rule.onNodeWithText("PAUSAR LECTOR").assertIsEnabled()
        screenshot("02_home_activo_vacio")
    }

    @Test
    fun incomingPaymentUpdatesDashboardAndHistory() {
        grantNotificationAccess()
        settle()
        awaitText("LECTOR DE PAGOS ACTIVO")

        val out = receive("María Pérez te envió un pago por S/ 50.00")
        assertTrue(out is Outcome.Saved)
        receive("Carlos Ruiz te yapeó S/ 120.50")

        awaitText("S/ 170.50")
        rule.onNodeWithText("Carlos Ruiz").assertIsDisplayed() // el último pago es el de Carlos
        screenshot("03_home_con_pagos")

        // Historial
        tab("Historial").performClick()
        awaitText("Buscar por nombre o importe")
        awaitText("María Pérez")
        screenshot("04_historial")

        // Búsqueda por nombre (sin tildes) y por importe
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("maria")
        settle(800)
        rule.onNodeWithText("María Pérez").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText("Carlos Ruiz").fetchSemanticsNodes().size)
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextReplacement("120.50")
        settle(800)
        rule.onNodeWithText("Carlos Ruiz").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText("María Pérez").fetchSemanticsNodes().size)
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextReplacement("")
        settle(800)

        // Expandir, eliminar y deshacer
        rule.onNodeWithText("Carlos Ruiz").performClick()
        awaitText("Texto original")
        screenshot("05_historial_detalle")
        rule.onNodeWithText("Eliminar").performScrollTo().performClick()
        awaitText("Registro eliminado")
        assertEquals(0, rule.onAllNodesWithText("Carlos Ruiz").fetchSemanticsNodes().size)
        rule.onNodeWithText("Deshacer").performClick()
        awaitText("Carlos Ruiz")
    }

    @Test
    fun unknownFormatIsRecordedButNeverSummed() {
        grantNotificationAccess()
        val out = receive("Recibiste un pago de Juan Pérez")
        assertEquals(ProcessStatus.UNKNOWN_FORMAT, (out as Outcome.Saved).payment.status)
        receive("Ana Soto te envió S/ 30")
        settle()
        awaitText("S/ 30.00")
        awaitText("1 notificación(es) sin reconocer hoy")
        screenshot("06_home_formato_desconocido")
        tab("Historial").performClick()
        awaitText("Formato desconocido")
    }

    @Test
    fun statsScreenShowsTotalsAndComparison() {
        grantNotificationAccess()
        receive("Luis Vega te envió S/ 10.00")
        receive("Rosa Díaz te envió S/ 25.50")
        receive("Pedro Ríos te envió S/ 4.50")
        tab("Resumen").performClick()
        awaitText("Resumen diario")
        awaitText("S/ 40.00")
        rule.onNodeWithText("S/ 13.33").assertExists() // promedio
        screenshot("07_resumen")
    }

    @Test
    fun settingsAndGuideAndLabRender() {
        grantNotificationAccess()
        tab("Ajustes").performClick()
        awaitText("LECTOR DE PAGOS"); scrollToText("APLICACIONES COMPATIBLES")
        screenshot("08_ajustes")

        // Alta de una app monitorizada. El diálogo (ventana propia) no se puede conducir de forma fiable
        // con Robolectric + reloj pausado, así que se prueba el guardado y que la lista lo muestre.
        // La validación del paquete tiene su propio test unitario (MonitoredAppTest).
        runBlocking {
            container.settings.update { it.copy(monitoredApps = it.monitoredApps + pe.yapevoice.business.data.settings.MonitoredApp("com.ejemplo.caja", "Caja", pe.yapevoice.business.data.settings.AppKind.OTHER)) }
        }
        scrollToText("com.ejemplo.caja").assertIsDisplayed()

        // guía
        scrollToText("Permisos y guía de configuración").performClick()
        awaitText("Guía de configuración")
        screenshot("09_guia")
        rule.onNodeWithContentDescription("Volver").performClick()
        awaitText("LECTOR DE PAGOS"); scrollToText("APLICACIONES COMPATIBLES")

        // laboratorio del analizador
        scrollToText("Probar analizador de notificaciones").performClick()
        awaitText("Solo una prueba")
        awaitText("PAGO RECIBIDO")
        screenshot("10_laboratorio")
    }

    @Test
    fun pauseAndActivateReader() {
        grantNotificationAccess()
        awaitText("LECTOR DE PAGOS ACTIVO")
        rule.onNodeWithText("PAUSAR LECTOR").performClick()
        awaitText("LECTOR EN PAUSA")
        assertEquals(false, runBlocking { container.settings.current().readerEnabled })
        // en pausa no se registra nada
        assertTrue(receive("Ana Soto te envió S/ 30") is Outcome.ReaderPaused)
        screenshot("11_home_pausado")
        rule.onNodeWithText("ACTIVAR LECTOR").performClick()
        awaitText("LECTOR DE PAGOS ACTIVO")
        assertTrue(receive("Ana Soto te envió S/ 30") is Outcome.Saved)
    }

    @Test
    fun darkThemeScreens() {
        grantNotificationAccess()
        runBlocking { container.settings.update { it.copy(themeMode = ThemeMode.DARK) } }
        receive("María Pérez te envió un pago por S/ 50.00")
        awaitText("María Pérez")
        screenshot("12_home_oscuro")
        tab("Historial").performClick()
        awaitText("Buscar por nombre o importe")
        screenshot("13_historial_oscuro")
        tab("Resumen").performClick()
        awaitText("Resumen diario")
        screenshot("14_resumen_oscuro")
        tab("Ajustes").performClick()
        awaitText("LECTOR DE PAGOS"); scrollToText("APLICACIONES COMPATIBLES")
        screenshot("15_ajustes_oscuro")
    }

    @Test
    fun dataStaysAfterRecreatingTheActivity() {
        receive("María Pérez te envió un pago por S/ 50.00")
        rule.activityRule.scenario.recreate()
        awaitText("María Pérez")
        val count = runBlocking { container.payments.observeCount().first() }
        assertEquals(1, count)
    }
}
