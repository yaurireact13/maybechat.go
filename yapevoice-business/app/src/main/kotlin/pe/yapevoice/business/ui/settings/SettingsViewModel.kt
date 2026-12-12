package pe.yapevoice.business.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.yapevoice.business.AppContainer
import pe.yapevoice.business.data.settings.AppKind
import pe.yapevoice.business.data.settings.AppSettings
import pe.yapevoice.business.data.settings.DiscoveredApp
import pe.yapevoice.business.data.settings.MonitoredApp
import pe.yapevoice.business.parser.PaymentParser
import pe.yapevoice.business.speech.SpeechPhraseBuilder
import pe.yapevoice.business.speech.TtsStatus
import pe.yapevoice.business.speech.VoiceOption
import pe.yapevoice.business.util.ShareHelper

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> =
        c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val discovered: StateFlow<List<DiscoveredApp>> =
        c.settings.discovered.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val voices: StateFlow<List<VoiceOption>> = c.speech.voices
    val ttsStatus: StateFlow<TtsStatus> = c.speech.status
    val recordCount: StateFlow<Int> = c.payments.observeCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        c.speech.ensureInitialized()
    }

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(transform) }

    // ---- voz
    fun testVoice() = viewModelScope.launch {
        val s = c.settings.current()
        c.speech.speakNow(SpeechPhraseBuilder.payment("Yape", "María Pérez", 5000, "PEN", s), alert = true)
    }

    fun repeatLast() = viewModelScope.launch {
        if (!c.repeatLast()) _messages.emit("Aún no hay ningún pago para repetir.")
    }

    fun stopSpeaking() = c.speech.stopAll()

    /** Lee un texto cualquiera con la voz configurada (laboratorio del analizador). */
    fun speakText(text: String) = c.speech.speakNow(text)

    fun reinitVoice() = c.speech.reinitialize()

    // ---- silencio
    fun mute(minutes: Int) = viewModelScope.launch {
        c.settings.update { it.copy(mutedUntil = System.currentTimeMillis() + minutes * 60_000L) }
        c.speech.stopAll()
    }

    fun unmute() = update { it.copy(mutedUntil = 0L) }

    // ---- apps monitoreadas
    /** @return mensaje de error o null si se agregó. */
    suspend fun addApp(packageName: String, name: String, kind: AppKind): String? {
        val pkg = packageName.trim()
        if (!MonitoredApp.isValidPackage(pkg)) return "El paquete no es válido. Ejemplo: com.empresa.app"
        if (pkg == c.appContext.packageName) return "No puedes monitorear esta misma app"
        val current = c.settings.current()
        if (current.monitoredApps.any { it.packageName == pkg }) return "Ese paquete ya está en la lista"
        val label = name.trim().ifEmpty { if (kind == AppKind.YAPE) "Yape" else if (kind == AppKind.PLIN) "Plin" else pkg.substringAfterLast('.') }
        c.settings.update { it.copy(monitoredApps = it.monitoredApps + MonitoredApp(pkg, label.take(40), kind, true)) }
        return null
    }

    fun toggleApp(pkg: String, enabled: Boolean) = update { s ->
        s.copy(monitoredApps = s.monitoredApps.map { if (it.packageName == pkg) it.copy(enabled = enabled) else it })
    }

    fun removeApp(pkg: String) = update { s -> s.copy(monitoredApps = s.monitoredApps.filterNot { it.packageName == pkg }) }

    fun clearDiscovered() = viewModelScope.launch { c.settings.clearDiscovered() }

    // ---- formatos personalizados
    fun addCustomFormat(pattern: String): String? {
        val v = PaymentParser.validateCustom(pattern)
        if (v.error != null) return v.error
        viewModelScope.launch { c.settings.update { it.copy(customFormats = (it.customFormats + pattern.trim()).distinct()) } }
        return null
    }

    fun removeCustomFormat(pattern: String) = update { s -> s.copy(customFormats = s.customFormats - pattern) }

    // ---- datos
    private suspend fun allPayments() = c.database.paymentDao().observeFiltered(null, null, null, null).first()

    fun exportTo(uri: Uri) = viewModelScope.launch {
        val items = allPayments()
        val ok = ShareHelper.writeCsv(c.appContext, uri, items)
        _messages.emit(if (ok) "CSV guardado (${items.size} registros)" else "No se pudo guardar el archivo")
    }

    fun shareCsv() = viewModelScope.launch {
        val items = allPayments()
        if (items.isEmpty()) { _messages.emit("No hay registros para exportar"); return@launch }
        if (!ShareHelper.shareCsv(c.appContext, items)) _messages.emit("No se pudo preparar el archivo")
    }

    fun clearHistory() = viewModelScope.launch {
        val n = c.payments.deleteAll()
        _messages.emit("Historial borrado ($n registros)")
    }
}
