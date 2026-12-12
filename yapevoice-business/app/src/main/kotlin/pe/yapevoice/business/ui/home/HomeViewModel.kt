package pe.yapevoice.business.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.yapevoice.business.AppContainer
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.service.ReaderRuntime
import pe.yapevoice.business.speech.TtsStatus
import pe.yapevoice.business.stats.DayComparison
import pe.yapevoice.business.stats.DaySummary
import pe.yapevoice.business.stats.StatsCalculator
import pe.yapevoice.business.util.DateRanges
import java.time.LocalDate

enum class ReaderState { ACTIVE, PAUSED, NO_ACCESS, DISCONNECTED }

data class HomeState(
    val ready: Boolean = false,
    val today: DaySummary? = null,
    val comparison: DayComparison? = null,
    val last: PaymentEntity? = null,
    val reader: ReaderState = ReaderState.PAUSED,
    val mutedUntil: Long = 0L,
    val tts: TtsStatus = TtsStatus.INITIALIZING,
    val monitoredNames: List<String> = emptyList(),
)

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    private val accessTick = MutableStateFlow(0)
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _highlight = MutableStateFlow<Long?>(null)

    /** Id del pago recién llegado (se limpia solo a los segundos) para animar la tarjeta. */
    val highlightId: StateFlow<Long?> = _highlight.asStateFlow()
    private var baseline: Long? = null
    private var baselineSet = false

    private val dayTicker: Flow<LocalDate> = flow {
        while (true) {
            emit(LocalDate.now())
            delay(DateRanges.msUntilMidnight())
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val daySummaries: Flow<Pair<DaySummary, DaySummary>> = dayTicker.flatMapLatest { today ->
        val yesterday = today.minusDays(1)
        combine(c.payments.observeDay(today), c.payments.observeDay(yesterday)) { t, y ->
            StatsCalculator.summarize(today, t) to StatsCalculator.summarize(yesterday, y)
        }
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<HomeState> = combine(
        combine(daySummaries, c.payments.observeLatestRecognized(), c.settings.settings, ::Triple),
        ReaderRuntime.listenerConnected,
        c.speech.status,
        accessTick,
    ) { (days, last, settings), connected, tts, _ ->
        trackNewPayment(last)
        val granted = ReaderRuntime.isAccessGranted(c.appContext)
        HomeState(
            ready = true,
            today = days.first,
            comparison = StatsCalculator.compare(days.first, days.second),
            last = last,
            reader = when {
                !settings.readerEnabled -> ReaderState.PAUSED
                !granted -> ReaderState.NO_ACCESS
                !connected -> ReaderState.DISCONNECTED
                else -> ReaderState.ACTIVE
            },
            mutedUntil = settings.mutedUntil,
            tts = tts,
            monitoredNames = settings.monitoredApps.filter { it.enabled }.map { it.name },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    init {
        c.speech.ensureInitialized()
    }

    private fun trackNewPayment(last: PaymentEntity?) {
        if (!baselineSet) {
            baselineSet = true
            baseline = last?.id
            return
        }
        if (last != null && last.id > (baseline ?: 0L)) {
            baseline = last.id
            _highlight.value = last.id
            viewModelScope.launch {
                delay(6_000)
                if (_highlight.value == last.id) _highlight.value = null
            }
        }
    }

    /** Llamar al volver a la pantalla: el usuario pudo conceder permisos en Ajustes. */
    fun refresh() {
        accessTick.value++
        c.speech.ensureInitialized()
    }

    fun activate() = viewModelScope.launch { c.settings.update { it.copy(readerEnabled = true) } }

    fun pause() = viewModelScope.launch {
        c.settings.update { it.copy(readerEnabled = false) }
        c.speech.stopAll()
    }

    fun restartService() {
        ReaderRuntime.requestRebind(c.appContext)
        _messages.tryEmit("Se pidió al sistema reiniciar el servicio. Si sigue desconectado, desactiva y activa el acceso a notificaciones.")
    }

    fun repeatLast() = viewModelScope.launch {
        if (!c.repeatLast()) _messages.emit("Aún no hay ningún pago para repetir.")
    }

    fun mute(minutes: Int) = viewModelScope.launch {
        val until = System.currentTimeMillis() + minutes * 60_000L
        c.settings.update { it.copy(mutedUntil = until) }
        c.speech.stopAll()
    }

    fun muteUntilTomorrow() = viewModelScope.launch {
        val until = DateRanges.dayRange(LocalDate.now().plusDays(1)).first
        c.settings.update { it.copy(mutedUntil = until) }
        c.speech.stopAll()
    }

    fun unmute() = viewModelScope.launch { c.settings.update { it.copy(mutedUntil = 0L) } }
}
