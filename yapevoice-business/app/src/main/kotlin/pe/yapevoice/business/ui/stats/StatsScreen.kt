package pe.yapevoice.business.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.yapevoice.business.stats.DaySummary
import pe.yapevoice.business.ui.components.Chip
import pe.yapevoice.business.ui.components.SectionLabel
import pe.yapevoice.business.ui.components.YvCard
import pe.yapevoice.business.ui.theme.Emerald
import pe.yapevoice.business.ui.theme.NumberStyle
import pe.yapevoice.business.ui.theme.extra
import pe.yapevoice.business.util.Formatters
import pe.yapevoice.business.util.containerViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen() {
    val vm = containerViewModel { StatsViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf(false) }
    val isToday = state.date == LocalDate.now()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                title = { Text("Resumen diario", fontWeight = FontWeight.ExtraBold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = { IconButton(onClick = vm::share) { Icon(Icons.Rounded.Share, "Compartir resumen") } },
            )
        },
    ) { inner ->
        val s = state.summary
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                YvCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = vm::previousDay) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Día anterior") }
                        Column(
                            Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable { picker = true }.padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(6.dp))
                                Text(Formatters.relativeDay(state.date), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Text(Formatters.dayLong(state.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = vm::nextDay, enabled = !isToday) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Día siguiente") }
                    }
                }
            }
            if (!isToday) item { TextButton(onClick = vm::today) { Text("Volver a hoy") } }

            item {
                Box(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                        .background(Brush.linearGradient(listOf(MaterialTheme.extra.heroStart, MaterialTheme.extra.heroEnd))).padding(22.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("TOTAL DEL DÍA", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.extra.onHeroMuted)
                        Text(
                            Formatters.money(s?.penTotalCents ?: 0),
                            style = MaterialTheme.typography.displayMedium.merge(NumberStyle).copy(fontSize = 40.sp),
                            color = MaterialTheme.extra.onHero, maxLines = 1,
                        )
                        s?.otherTotals?.forEach { Text("+ ${Formatters.money(it.cents, it.currency)}", color = MaterialTheme.extra.onHeroMuted) }
                        Text(
                            "${s?.count ?: 0} pago(s) detectado(s)",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.onHeroMuted,
                        )
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricTile("TOTAL DE PAGOS", (s?.count ?: 0).toString(), "reconocidos", Modifier.weight(1f))
                    MetricTile("PROMEDIO", s?.averagePenCents?.let { Formatters.money(it) } ?: "—", "por pago", Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricTile(
                        "MAYOR PAGO",
                        s?.largest?.amountCents?.let { Formatters.money(it, s.largest.currency) } ?: "—",
                        s?.largest?.let { it.senderName ?: "Remitente no identificado" } ?: "sin pagos",
                        Modifier.weight(1f),
                    )
                    MetricTile(
                        "ÚLTIMO PAGO",
                        s?.last?.amountCents?.let { Formatters.money(it, s.last.currency) } ?: "—",
                        s?.last?.let { Formatters.time(it.receivedAt) } ?: "sin pagos",
                        Modifier.weight(1f),
                    )
                }
            }

            item { ComparisonCard(state.summary, state.previous) }
            item { HourlyCard(s) }

            if ((s?.unknownCount ?: 0) > 0) {
                item {
                    Text(
                        "${s?.unknownCount} notificación(es) de este día no se pudieron reconocer y no están incluidas en las sumas.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            item {
                Text(
                    "La suma se calcula exclusivamente con los pagos detectados y reconocidos en este teléfono. No es una verificación bancaria.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (picker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : androidx.compose.material3.SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(LocalDate.now())
            },
        )
        DatePickerDialog(
            onDismissRequest = { picker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { vm.setDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    picker = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { picker = false }) { Text("Cancelar") } },
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun MetricTile(label: String, value: String, caption: String, modifier: Modifier = Modifier) {
    YvCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge.merge(NumberStyle), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ComparisonCard(current: DaySummary?, previous: DaySummary?) {
    YvCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("COMPARACIÓN CON EL DÍA ANTERIOR", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val cur = current?.penTotalCents ?: 0L
            val prev = previous?.penTotalCents ?: 0L
            val max = maxOf(cur, prev, 1L).toFloat()
            BarRow(Formatters.dayShort(current?.date ?: LocalDate.now()), cur, cur / max, MaterialTheme.colorScheme.primary)
            BarRow(Formatters.dayShort(previous?.date ?: LocalDate.now().minusDays(1)), prev, prev / max, MaterialTheme.colorScheme.outline)
            val diff = cur - prev
            val up = diff >= 0
            val color = if (up) MaterialTheme.extra.success else MaterialTheme.colorScheme.error
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (prev > 0 || cur > 0) {
                    Icon(if (up) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null, tint = color, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                }
                val pct = if (prev > 0) String.format(java.util.Locale.US, " (%.1f%%)", abs(diff) * 100.0 / prev) else ""
                Text(
                    when {
                        prev == 0L && cur == 0L -> "Sin pagos en ninguno de los dos días"
                        prev == 0L -> "El día anterior no tuvo pagos"
                        else -> "${if (up) "+" else "-"}${Formatters.money(abs(diff))}$pct"
                    },
                    style = MaterialTheme.typography.titleMedium, color = if (prev > 0) color else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "Pagos: ${current?.count ?: 0} hoy vs ${previous?.count ?: 0} el día anterior",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BarRow(label: String, cents: Long, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(Formatters.money(cents), style = MaterialTheme.typography.bodyMedium.merge(NumberStyle), fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.fillMaxWidth().height(10.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(10.dp).clip(MaterialTheme.shapes.small).background(color))
        }
    }
}

@Composable
private fun HourlyCard(s: DaySummary?) {
    YvCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PAGOS POR HORA (S/)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val values = s?.hourlyPenCents ?: LongArray(24)
            val peak = values.indices.maxByOrNull { values[it] }?.takeIf { values[it] > 0 }
            if (peak == null) {
                Text("Sin pagos para graficar", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val bar = MaterialTheme.colorScheme.primary
                val track = MaterialTheme.colorScheme.surfaceContainerHighest
                val desc = "Hora con más ventas: ${peak}:00, ${Formatters.money(values[peak])}"
                Canvas(Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = desc }) {
                    val gap = 4.dp.toPx()
                    val w = (size.width - gap * 23) / 24
                    val maxV = values.max().toFloat()
                    for (h in 0 until 24) {
                        val x = h * (w + gap)
                        drawRoundRect(track, Offset(x, 0f), Size(w, size.height), CornerRadius(w / 2))
                        val frac = values[h] / maxV
                        if (frac > 0f) {
                            val bh = (size.height * frac).coerceAtLeast(w)
                            drawRoundRect(bar, Offset(x, size.height - bh), Size(w, bh), CornerRadius(w / 2))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("0h", "6h", "12h", "18h", "23h").forEach {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Chip("Hora pico: ${peak}:00 – ${peak + 1}:00 · ${Formatters.money(values[peak])}", color = Emerald)
            }
        }
    }
}
