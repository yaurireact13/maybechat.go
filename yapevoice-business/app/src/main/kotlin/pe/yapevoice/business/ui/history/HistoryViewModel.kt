package pe.yapevoice.business.ui.history

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.yapevoice.business.AppContainer
import pe.yapevoice.business.data.HistoryFilter
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.export.SummaryFormatter
import pe.yapevoice.business.stats.StatsCalculator
import pe.yapevoice.business.util.DateRanges
import pe.yapevoice.business.util.ShareHelper
import java.time.LocalDate

enum class HistoryRange(val label: String) { TODAY("Hoy"), YESTERDAY("Ayer"), ALL("Todo"), DATE("Fecha") }

data class HistoryFilterUi(
    val range: HistoryRange = HistoryRange.TODAY,
    val date: LocalDate? = null,
    val query: String = "",
)

data class HistoryState(
    val items: List<PaymentEntity> = emptyList(),
    val loading: Boolean = true,
    val recognizedCount: Int = 0,
    val unknownCount: Int = 0,
    val penTotalCents: Long = 0,
)

/** Mensaje para la barra inferior; [canUndo] muestra «Deshacer». */
data class HistoryMessage(val text: String, val canUndo: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class HistoryViewModel(private val c: AppContainer) : ViewModel() {
    private val _filter = MutableStateFlow(HistoryFilterUi())
    val filter: StateFlow<HistoryFilterUi> = _filter

    private val _messages = MutableSharedFlow<HistoryMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<HistoryMessage> = _messages.asSharedFlow()
    private var lastDeleted: PaymentEntity? = null

    val state: StateFlow<HistoryState> = _filter
        .debounce(150)
        .flatMapLatest { f -> c.payments.observeFiltered(toRepoFilter(f)) }
        .map { list ->
            val recognized = list.filter { it.isRecognized }
            HistoryState(
                items = list,
                loading = false,
                recognizedCount = recognized.size,
                unknownCount = list.size - recognized.size,
                penTotalCents = recognized.filter { (it.currency ?: "PEN") == "PEN" }.sumOf { it.amountCents ?: 0L },
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryState())

    private fun toRepoFilter(f: HistoryFilterUi): HistoryFilter {
        val day: LocalDate? = when (f.range) {
            HistoryRange.TODAY -> LocalDate.now()
            HistoryRange.YESTERDAY -> LocalDate.now().minusDays(1)
            HistoryRange.DATE -> f.date ?: LocalDate.now()
            HistoryRange.ALL -> null
        }
        val range = day?.let { DateRanges.dayRange(it) }
        return HistoryFilter(range?.first, range?.second, f.query)
    }

    fun setRange(range: HistoryRange) { _filter.value = _filter.value.copy(range = range) }
    fun setDate(date: LocalDate) { _filter.value = _filter.value.copy(range = HistoryRange.DATE, date = date) }
    fun setQuery(q: String) { _filter.value = _filter.value.copy(query = q.take(60)) }

    fun delete(p: PaymentEntity) = viewModelScope.launch {
        if (c.payments.delete(p.id)) {
            lastDeleted = p
            _messages.emit(HistoryMessage("Registro eliminado", canUndo = true))
        }
    }

    fun undoDelete() = viewModelScope.launch {
        lastDeleted?.let { c.payments.restore(it) }
        lastDeleted = null
    }

    fun clearAll() = viewModelScope.launch {
        val n = c.payments.deleteAll()
        lastDeleted = null
        _messages.emit(HistoryMessage("Historial borrado ($n registros)"))
    }

    fun speak(p: PaymentEntity) = viewModelScope.launch {
        if (!c.speakPayment(p.id)) _messages.emit(HistoryMessage("Este registro no tiene nada que leer."))
    }

    fun exportTo(uri: Uri) = viewModelScope.launch {
        val items = state.value.items
        val ok = ShareHelper.writeCsv(c.appContext, uri, items)
        _messages.emit(HistoryMessage(if (ok) "CSV guardado (${items.size} registros)" else "No se pudo guardar el archivo"))
    }

    fun shareCsv() = viewModelScope.launch {
        val items = state.value.items
        if (items.isEmpty()) { _messages.emit(HistoryMessage("No hay registros para exportar")); return@launch }
        if (!ShareHelper.shareCsv(c.appContext, items)) _messages.emit(HistoryMessage("No se pudo preparar el archivo"))
    }

    /** Resumen del día mostrado (o de hoy si el filtro es «Todo»). */
    fun shareDailySummary() = viewModelScope.launch {
        val f = _filter.value
        val day = when (f.range) {
            HistoryRange.YESTERDAY -> LocalDate.now().minusDays(1)
            HistoryRange.DATE -> f.date ?: LocalDate.now()
            else -> LocalDate.now()
        }
        val summary = StatsCalculator.summarize(day, c.payments.getDay(day))
        val prev = StatsCalculator.summarize(day.minusDays(1), c.payments.getDay(day.minusDays(1)))
        val text = SummaryFormatter.daily(summary, StatsCalculator.compare(summary, prev))
        ShareHelper.shareText(c.appContext, text, "Resumen del día")
    }
}
