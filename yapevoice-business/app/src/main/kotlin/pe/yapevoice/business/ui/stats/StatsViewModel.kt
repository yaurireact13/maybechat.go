package pe.yapevoice.business.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.yapevoice.business.AppContainer
import pe.yapevoice.business.export.SummaryFormatter
import pe.yapevoice.business.stats.DayComparison
import pe.yapevoice.business.stats.DaySummary
import pe.yapevoice.business.stats.StatsCalculator
import pe.yapevoice.business.util.ShareHelper
import java.time.LocalDate

data class StatsState(
    val date: LocalDate,
    val summary: DaySummary? = null,
    val previous: DaySummary? = null,
    val comparison: DayComparison? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(private val c: AppContainer) : ViewModel() {
    private val _date = MutableStateFlow(LocalDate.now())
    val date: StateFlow<LocalDate> = _date

    val state: StateFlow<StatsState> = _date.flatMapLatest { d ->
        combine(c.payments.observeDay(d), c.payments.observeDay(d.minusDays(1))) { cur, prev ->
            val s = StatsCalculator.summarize(d, cur)
            val p = StatsCalculator.summarize(d.minusDays(1), prev)
            StatsState(d, s, p, StatsCalculator.compare(s, p))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsState(LocalDate.now()))

    fun setDate(d: LocalDate) { _date.value = if (d.isAfter(LocalDate.now())) LocalDate.now() else d }
    fun previousDay() { _date.value = _date.value.minusDays(1) }
    fun nextDay() { if (_date.value.isBefore(LocalDate.now())) _date.value = _date.value.plusDays(1) }
    fun today() { _date.value = LocalDate.now() }

    fun share() = viewModelScope.launch {
        val s = state.value
        val summary = s.summary ?: return@launch
        ShareHelper.shareText(c.appContext, SummaryFormatter.daily(summary, s.comparison), "Resumen del día")
    }
}
