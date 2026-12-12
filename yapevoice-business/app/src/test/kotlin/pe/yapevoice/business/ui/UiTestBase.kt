package pe.yapevoice.business.ui

import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import pe.yapevoice.business.AppContainer
import pe.yapevoice.business.YapeVoiceApp
import pe.yapevoice.business.parser.NotificationContent
import pe.yapevoice.business.service.IncomingNotification
import pe.yapevoice.business.service.Outcome
import pe.yapevoice.business.service.ReaderRuntime
import java.io.File

/** Base de las pruebas de interfaz: app real (Room, DataStore, servicios) sobre Robolectric con gráficos nativos. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class UiTestBase {
    @get:Rule
    val rule: AndroidComposeTestRule<androidx.test.ext.junit.rules.ActivityScenarioRule<MainActivity>, MainActivity> = createAndroidComposeRule<MainActivity>()

    val container: AppContainer
        get() = (ApplicationProvider.getApplicationContext<Application>() as YapeVoiceApp).container

    protected val yape = "com.bcp.innovacxion.yapeapp"
    private var counter = 1L

    /** Los Compose con animaciones infinitas (indicador pulsante) no se «aquietan»: se avanza el reloj a mano. */
    @Before
    fun freezeClock() {
        // DataStore es un singleton por proceso: en pruebas hay que limpiar lo que dejó la prueba anterior.
        runBlocking {
            container.settings.update { pe.yapevoice.business.data.settings.AppSettings() }
            container.settings.clearDiscovered()
        }
        ReaderRuntime.setConnected(false)
        Settings.Secure.putString(ApplicationProvider.getApplicationContext<Application>().contentResolver, "enabled_notification_listeners", "")
        rule.mainClock.autoAdvance = false
    }

    /** Simula que el usuario concedió el acceso a notificaciones y el sistema conectó el servicio. */
    protected fun grantNotificationAccess() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        Settings.Secure.putString(
            ctx.contentResolver, "enabled_notification_listeners",
            "${ctx.packageName}/pe.yapevoice.business.service.PaymentNotificationListener",
        )
        ReaderRuntime.setConnected(true)
    }

    protected fun notification(text: String, title: String = "Yape", pkg: String = yape): IncomingNotification {
        counter++
        return IncomingNotification(pkg, NotificationContent(title = title, text = text), 1_000L + counter, 1_000L + counter, "Yape")
    }

    /** Pasa una notificación por la tubería real (análisis → deduplicación → Room → cola de voz). */
    protected fun receive(text: String, title: String = "Yape", pkg: String = yape): Outcome =
        runBlocking { container.processor.process(notification(text, title, pkg)) }

    /** Deja correr corrutinas, Room y el reloj de Compose hasta [timeoutMs]. */
    protected fun settle(ms: Long = 600) {
        val steps = (ms / 50).toInt().coerceAtLeast(1)
        repeat(steps) {
            rule.mainClock.advanceTimeBy(50)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    protected fun awaitText(text: String, substring: Boolean = false, timeoutMs: Long = 8_000): SemanticsNodeInteraction {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            settle(100)
            val found = rule.onAllNodesWithTextSafe(text, substring)
            if (found) return rule.onNodeWithText(text, substring = substring)
        }
        throw AssertionError("No apareció el texto «$text» en ${timeoutMs}ms")
    }

    /** Para pantallas con LazyColumn: desplaza hasta que el texto se componga y lo devuelve. */
    protected fun scrollToText(text: String): SemanticsNodeInteraction {
        // con el reloj pausado el desplazamiento nunca termina: lo reactivamos solo durante el scroll
        rule.mainClock.autoAdvance = true
        try {
            rule.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst()
                .performScrollToNode(androidx.compose.ui.test.hasText(text))
        } finally {
            rule.mainClock.autoAdvance = false
        }
        settle(100)
        return rule.onNodeWithText(text)
    }

    private fun AndroidComposeTestRule<*, *>.onAllNodesWithTextSafe(text: String, substring: Boolean): Boolean =
        onAllNodes(androidx.compose.ui.test.hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    protected fun screenshot(name: String) {
        settle(300)
        // Se dibuja la jerarquía de vistas (Compose incluido) sobre un Bitmap con los gráficos nativos de Robolectric.
        val decor = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(decor.width.coerceAtLeast(1), decor.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        decor.draw(android.graphics.Canvas(bmp))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
