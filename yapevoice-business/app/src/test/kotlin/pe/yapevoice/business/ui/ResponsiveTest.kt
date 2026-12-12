package pe.yapevoice.business.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsNodeInteraction
import org.robolectric.RobolectricTestRunner
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Renderiza Inicio, Historial y Ajustes en anchos de 320 a 1024 dp y verifica que lo esencial se vea. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ResponsiveTest : UiTestBase() {

    private fun tab(label: String): SemanticsNodeInteraction {
        settle()
        return rule.onNode(hasText(label) and hasClickAction())
    }

    private fun run(tag: String) {
        grantNotificationAccess()
        receive("María Pérez te envió un pago por S/ 1250.50")
        awaitText("LECTOR DE PAGOS ACTIVO")
        rule.onNodeWithText("ACTIVAR LECTOR").assertIsDisplayed()
        rule.onNodeWithText("PAUSAR LECTOR").assertIsDisplayed()
        screenshot("r_${tag}_inicio")
        // en pantallas bajas la tarjeta del último pago queda más abajo: se desplaza hasta ella
        scrollToText("María Pérez").assertIsDisplayed()
        screenshot("r_${tag}_inicio_abajo")
        tab("Historial").performClick()
        awaitText("Buscar por nombre o importe")
        screenshot("r_${tag}_historial")
        tab("Ajustes").performClick()
        awaitText("LECTOR DE PAGOS")
        screenshot("r_${tag}_ajustes")
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun w320() = run("320")
    @Test @Config(qualifiers = "w375dp-h667dp-xhdpi") fun w375() = run("375")
    @Test @Config(qualifiers = "w430dp-h932dp-xxhdpi") fun w430() = run("430")
    @Test @Config(qualifiers = "w768dp-h1024dp-xhdpi") fun w768() = run("768")
    @Test @Config(qualifiers = "w1024dp-h768dp-xhdpi") fun w1024() = run("1024")
}
