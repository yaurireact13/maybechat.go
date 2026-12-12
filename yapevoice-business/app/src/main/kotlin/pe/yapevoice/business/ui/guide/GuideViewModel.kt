package pe.yapevoice.business.ui.guide

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.yapevoice.business.AppContainer
import pe.yapevoice.business.data.settings.AppSettings
import pe.yapevoice.business.service.ReaderRuntime
import pe.yapevoice.business.speech.SpeechPhraseBuilder
import pe.yapevoice.business.speech.TtsStatus

class GuideViewModel(private val c: AppContainer) : ViewModel() {
    val ttsStatus: StateFlow<TtsStatus> = c.speech.status
    val settings: StateFlow<AppSettings> =
        c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun refreshVoice() = c.speech.ensureInitialized()

    fun reinitVoice() {
        c.speech.reinitialize()
        _messages.tryEmit("Motor de voz reiniciado")
    }

    fun restartService() {
        ReaderRuntime.requestRebind(c.appContext)
        _messages.tryEmit("Se pidió al sistema reconectar el servicio")
    }

    fun testVoice() = viewModelScope.launch {
        val s = c.settings.current()
        c.speech.speakNow(SpeechPhraseBuilder.payment("Yape", "María Pérez", 5000, "PEN", s), alert = true)
    }
}
