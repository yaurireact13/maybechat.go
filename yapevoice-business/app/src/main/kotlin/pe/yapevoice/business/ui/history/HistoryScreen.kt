package pe.yapevoice.business.ui.history

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.HistoryToggleOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.ui.components.Chip
import pe.yapevoice.business.ui.components.YvCard
import pe.yapevoice.business.ui.theme.NumberStyle
import pe.yapevoice.business.util.DateRanges
import pe.yapevoice.business.util.Formatters
import pe.yapevoice.business.util.ShareHelper
import pe.yapevoice.business.util.containerViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen() {
    val vm = containerViewModel { HistoryViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var datePicker by remember { mutableStateOf(false) }
    var expandedId by rememberSaveable { mutableStateOf<Long?>(null) }

    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }

    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            val r = snackbar.showSnackbar(m.text, actionLabel = if (m.canUndo) "Deshacer" else null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.undoDelete()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Historial", fontWeight = FontWeight.ExtraBold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, "Más opciones") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Guardar CSV en el teléfono") },
                                leadingIcon = { Icon(Icons.Rounded.FileDownload, null) },
                                onClick = { menuOpen = false; saveCsv.launch(ShareHelper.csvFileName()) },
                            )
                            DropdownMenuItem(
                                text = { Text("Compartir CSV") },
                                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                onClick = { menuOpen = false; vm.shareCsv() },
                            )
                            DropdownMenuItem(
                                text = { Text("Compartir resumen diario") },
                                leadingIcon = { Icon(Icons.Rounded.Summarize, null) },
                                onClick = { menuOpen = false; vm.shareDailySummary() },
                            )
                            DropdownMenuItem(
                                text = { Text("Borrar historial…", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menuOpen = false; confirmClear = true },
                            )
                        }
                    }
                },
            )
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            OutlinedTextField(
                value = filter.query,
                onValueChange = vm::setQuery,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                placeholder = { Text("Buscar por nombre o importe") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (filter.query.isNotEmpty()) IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Rounded.Close, "Borrar búsqueda") }
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search),
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (r in listOf(HistoryRange.TODAY, HistoryRange.YESTERDAY, HistoryRange.ALL)) {
                    FilterChip(selected = filter.range == r, onClick = { vm.setRange(r) }, label = { Text(r.label) })
                }
                FilterChip(
                    selected = filter.range == HistoryRange.DATE,
                    onClick = { datePicker = true },
                    label = { Text(if (filter.range == HistoryRange.DATE) Formatters.dayShort(filter.date ?: LocalDate.now()) else "Elegir fecha") },
                    leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null, Modifier.size(18.dp)) },
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${state.items.size} registro(s)" + if (state.unknownCount > 0) " · ${state.unknownCount} sin reconocer" else "",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                Text(
                    Formatters.money(state.penTotalCents),
                    style = MaterialTheme.typography.titleMedium.merge(NumberStyle), color = MaterialTheme.colorScheme.primary,
                )
            }

            if (state.items.isEmpty() && !state.loading) {
                EmptyState(filter)
            } else {
                val grouped = state.items.groupBy { it.date }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    grouped.forEach { (date, list) ->
                        if (filter.range == HistoryRange.ALL) {
                            stickyHeader(key = "h-$date") {
                                val d = runCatching { LocalDate.parse(date) }.getOrNull()
                                Text(
                                    if (d != null) "${Formatters.relativeDay(d)} · ${Formatters.dayLong(d)}" else date,
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(vertical = 8.dp, horizontal = 4.dp),
                                )
                            }
                        }
                        items(list, key = { it.id }) { p ->
                            PaymentRow(
                                p = p,
                                expanded = expandedId == p.id,
                                onToggle = { expandedId = if (expandedId == p.id) null else p.id },
                                onSpeak = { vm.speak(p) },
                                onDelete = { vm.delete(p) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            icon = { Icon(Icons.Rounded.DeleteSweep, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("¿Borrar todo el historial?") },
            text = { Text("Se eliminarán todos los pagos guardados en este teléfono. Esta acción no se puede deshacer. Si lo necesitas, exporta antes un CSV.") },
            confirmButton = { TextButton(onClick = { vm.clearAll(); confirmClear = false }) { Text("Borrar todo", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
    if (datePicker) {
        val initial = (filter.date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { datePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { vm.setDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    datePicker = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { datePicker = false }) { Text("Cancelar") } },
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun EmptyState(filter: HistoryFilterUi) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.HistoryToggleOff, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.size(12.dp))
        Text(
            if (filter.query.isNotBlank()) "Sin resultados para «${filter.query}»" else when (filter.range) {
                HistoryRange.TODAY -> "Aún no hay pagos hoy"
                HistoryRange.YESTERDAY -> "No hubo pagos ayer"
                HistoryRange.DATE -> "No hay pagos en esa fecha"
                HistoryRange.ALL -> "El historial está vacío"
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "Los pagos detectados aparecerán aquí y se conservan aunque cierres la app o reinicies el teléfono.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun PaymentRow(p: PaymentEntity, expanded: Boolean, onToggle: () -> Unit, onSpeak: () -> Unit, onDelete: () -> Unit) {
    val known = p.isRecognized
    YvCard(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).clickable(onClick = onToggle).animateContentSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .background(if (known) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (known) {
                        Text(
                            p.senderName?.firstOrNull { it.isLetter() }?.uppercase() ?: "?",
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    } else {
                        Icon(Icons.Rounded.Warning, "Formato desconocido", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(22.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (known) (p.senderName ?: "Remitente no identificado") else "Formato desconocido",
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Chip(p.sourceApp)
                        Text(
                            Formatters.time(p.receivedAt),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (known && p.amountCents != null) {
                    Text(
                        Formatters.money(p.amountCents, p.currency),
                        style = MaterialTheme.typography.titleMedium.merge(NumberStyle), fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            AnimatedVisibility(expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Detail("Fecha y hora", "${p.date}  ${p.time}")
                    Detail("Estado", p.status.label)
                    Detail("Lectura en voz", p.voiceStatus.label)
                    Detail("Aplicación", "${p.sourceApp} (${p.sourcePackage})")
                    Text("Texto original", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SelectionContainer {
                        Text(
                            p.originalText,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(12.dp),
                        )
                    }
                    if (!known) {
                        Text(
                            "No se identificó el importe con seguridad, así que este registro no suma a los totales.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onSpeak) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp)); Text("Leer")
                        }
                        OutlinedButton(onClick = onDelete) {
                            Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(6.dp)); Text("Eliminar", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
