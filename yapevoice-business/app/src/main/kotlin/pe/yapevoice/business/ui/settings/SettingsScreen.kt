package pe.yapevoice.business.ui.settings

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pe.yapevoice.business.data.settings.AppKind
import pe.yapevoice.business.data.settings.AudioChannel
import pe.yapevoice.business.data.settings.DiscoveredApp
import pe.yapevoice.business.data.settings.MonitoredApp
import pe.yapevoice.business.data.settings.PriorityMode
import pe.yapevoice.business.data.settings.ThemeMode
import pe.yapevoice.business.data.settings.UnknownMode
import pe.yapevoice.business.service.ReaderRuntime
import pe.yapevoice.business.speech.TtsStatus
import pe.yapevoice.business.ui.components.Chip
import pe.yapevoice.business.ui.home.PRIVACY_NOTICE
import pe.yapevoice.business.util.DeviceGuide
import pe.yapevoice.business.util.Formatters
import pe.yapevoice.business.util.ShareHelper
import pe.yapevoice.business.util.containerViewModel
import java.util.Locale

@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun SettingsScreen(onOpenGuide: () -> Unit, onOpenLab: () -> Unit) {
    val vm = containerViewModel { SettingsViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val discovered by vm.discovered.collectAsStateWithLifecycle()
    val voices by vm.voices.collectAsStateWithLifecycle()
    val tts by vm.ttsStatus.collectAsStateWithLifecycle()
    val count by vm.recordCount.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var tick by remember { mutableIntStateOf(0) }

    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var addPrefill by remember { mutableStateOf<DiscoveredApp?>(null) }

    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> if (uri != null) vm.exportTo(uri) }

    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    // tick fuerza releer permisos al volver de Ajustes del sistema
    val accessGranted = remember(tick) { ReaderRuntime.isAccessGranted(context) }
    val batteryOk = remember(tick) { ReaderRuntime.isIgnoringBatteryOptimizations(context) }
    val now = remember(tick, s.mutedUntil) { System.currentTimeMillis() }
    val muted = s.mutedUntil > now

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Configuración", fontWeight = FontWeight.ExtraBold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ------------------------------------------------------------ lector
            item {
                SettingsGroup("Lector de pagos") {
                    SwitchRow("Lector activo", "Si lo pausas, no se registran ni se leen pagos.", s.readerEnabled) { v -> vm.update { it.copy(readerEnabled = v) } }
                    RowDivider()
                    ClickRow(
                        "Permisos y guía de configuración",
                        if (accessGranted) "Acceso a notificaciones concedido" else "Falta el acceso a notificaciones",
                        Icons.Rounded.Notifications, onClick = onOpenGuide,
                    )
                }
            }

            // ------------------------------------------------------------ apps
            item {
                SettingsGroup("Aplicaciones compatibles") {
                    Text(
                        "Se identifican por su paquete Android, no por el nombre. Solo se leen las notificaciones de las apps activadas aquí.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                    )
                    s.monitoredApps.forEachIndexed { i, app ->
                        if (i > 0) RowDivider()
                        MonitoredAppRow(app, onToggle = { vm.toggleApp(app.packageName, it) }, onDelete = { dialog = Dialog.ConfirmRemoveApp(app) })
                    }
                    RowDivider()
                    ClickRow("Agregar aplicación", "Elige un paquete detectado o escríbelo", Icons.Rounded.Add) { addPrefill = null; dialog = Dialog.AddApp }
                }
            }
            item {
                SettingsGroup("Paquetes detectados en este teléfono") {
                    Text(
                        "Apps que publicaron notificaciones mientras el lector estaba activo (solo guardamos el nombre del paquete, nunca el contenido). Toca una para usarla.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                    )
                    if (discovered.isEmpty()) {
                        Text(
                            "Todavía no se detectó ninguna. Activa el acceso a notificaciones y recibe un pago de prueba.",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp),
                        )
                    } else {
                        discovered.take(15).forEachIndexed { i, d ->
                            if (i > 0) RowDivider()
                            val already = s.monitoredApps.any { it.packageName == d.packageName }
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(d.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(d.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (already) Chip("En uso", color = MaterialTheme.colorScheme.primary)
                                else TextButton(onClick = { addPrefill = d; dialog = Dialog.AddApp }) { Text("Usar") }
                            }
                        }
                        RowDivider()
                        ClickRow("Limpiar lista detectada", icon = Icons.Rounded.Delete) { vm.clearDiscovered() }
                    }
                }
            }

            // ------------------------------------------------------------ voz
            item {
                SettingsGroup("Voz") {
                    SwitchRow("Lectura automática", "Lee en voz alta cada pago nuevo.", s.autoVoice) { v -> vm.update { it.copy(autoVoice = v) } }
                    RowDivider()
                    SwitchRow("Leer el nombre", "«Yape recibido. María Pérez…»", s.readName) { v -> vm.update { it.copy(readName = v) } }
                    SwitchRow("Leer el monto", null, s.readAmount) { v -> vm.update { it.copy(readAmount = v) } }
                    SwitchRow("Leer la moneda", "«…50 soles» en lugar de «50»", s.readCurrency, enabled = s.readAmount) { v -> vm.update { it.copy(readCurrency = v) } }
                    SwitchRow("Leer la aplicación de origen", "«Yape recibido» / «Plin recibido»", s.readApp) { v -> vm.update { it.copy(readApp = v) } }
                    RowDivider()
                    SliderRow("Velocidad de la voz", s.speechRate, 0.5f..2.0f, 14, { String.format(Locale.US, "%.1fx", it) }) { v -> vm.update { it.copy(speechRate = v) } }
                    SliderRow("Tono", s.pitch, 0.5f..2.0f, 14, { String.format(Locale.US, "%.1f", it) }) { v -> vm.update { it.copy(pitch = v) } }
                    SliderRow("Volumen de la voz", s.volume, 0.1f..1.0f, 8, { "${(it * 100).toInt()} %" }) { v -> vm.update { it.copy(volume = v) } }
                    RowDivider()
                    ClickRow(
                        "Voz en español",
                        if (voices.isEmpty()) tts.label else "${voices.size} voz(es) disponibles",
                        Icons.Rounded.RecordVoiceOver,
                        value = s.voiceName?.let { n -> voices.firstOrNull { it.name == n }?.localeTag ?: "Elegida" } ?: "Automática",
                    ) { dialog = Dialog.Voice }
                    ClickRow("Canal de audio", AudioChannel.valueOf(s.audioChannel.name).hint, Icons.AutoMirrored.Rounded.VolumeUp, s.audioChannel.label) { dialog = Dialog.Channel }
                    ClickRow("Si llegan varios pagos juntos", s.priorityMode.hint, null, s.priorityMode.label) { dialog = Dialog.Priority }
                    ClickRow("Notificación de formato desconocido", "Qué decir si no se entiende el texto", null, s.unknownMode.label) { dialog = Dialog.Unknown }
                    RowDivider()
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::testVoice, Modifier.weight(1f)) { Text("Probar voz") }
                        OutlinedButton(onClick = vm::repeatLast, Modifier.weight(1f)) { Text("Repetir último") }
                        IconButton(onClick = vm::stopSpeaking) { Icon(Icons.Rounded.Stop, "Detener lectura") }
                    }
                    if (tts != TtsStatus.READY) {
                        Text(
                            tts.label + ". Revisa la guía de configuración para instalar una voz en español.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        )
                    }
                }
            }

            // ------------------------------------------------------------ silencio / alertas
            item {
                SettingsGroup("Silenciar y alertas") {
                    ClickRow(
                        if (muted) "Voz silenciada hasta las ${Formatters.time(s.mutedUntil)}" else "Silenciar temporalmente",
                        if (muted) "Toca para quitar el silencio" else "Los pagos se registran pero no se leen",
                        Icons.Rounded.VolumeOff,
                    ) { if (muted) vm.unmute() else dialog = Dialog.Mute }
                    RowDivider()
                    SwitchRow("Sonido de alerta", "Un breve aviso antes de la voz.", s.alertSound) { v -> vm.update { it.copy(alertSound = v) } }
                    SwitchRow("Vibración", "Vibra al llegar un pago.", s.vibration) { v -> vm.update { it.copy(vibration = v) } }
                }
            }

            // ------------------------------------------------------------ apariencia
            item {
                SettingsGroup("Apariencia") {
                    ClickRow("Modo nocturno", "Tema claro, oscuro o el del sistema", Icons.Rounded.Palette, s.themeMode.label) { dialog = Dialog.Theme }
                }
            }

            // ------------------------------------------------------------ datos
            item {
                SettingsGroup("Datos") {
                    ClickRow("Guardar historial en CSV", "$count registro(s). Eliges dónde guardarlo.", Icons.Rounded.FileDownload) { saveCsv.launch(ShareHelper.csvFileName()) }
                    ClickRow("Compartir historial en CSV", "Por WhatsApp, correo, Drive…", Icons.Rounded.Share) { vm.shareCsv() }
                    ClickRow("Borrar todo el historial", "Elimina los registros de este teléfono", Icons.Rounded.DeleteSweep) { dialog = Dialog.ConfirmClear }
                    RowDivider()
                    ClickRow("Probar analizador de notificaciones", "Pega un texto y mira cómo se interpreta; crea formatos propios", Icons.Rounded.Science, onClick = onOpenLab)
                }
            }

            // ------------------------------------------------------------ permisos
            item {
                SettingsGroup("Permisos") {
                    PermissionRow("Acceso a notificaciones", accessGranted, Icons.Rounded.Notifications) { DeviceGuide.openNotificationAccess(context) }
                    RowDivider()
                    PermissionRow("Batería sin restricciones", batteryOk, Icons.Rounded.BatteryChargingFull) { DeviceGuide.openBatteryOptimization(context) }
                    RowDivider()
                    ClickRow("Guía paso a paso", "Notificaciones, voz, batería e inicio automático", Icons.Rounded.Info, onClick = onOpenGuide)
                }
            }

            // ------------------------------------------------------------ privacidad / acerca de
            item {
                SettingsGroup("Privacidad") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Todo ocurre en tu teléfono", style = MaterialTheme.typography.titleMedium)
                        }
                        listOf(
                            "Esta app no tiene permiso de Internet: no puede enviar tus datos a ningún servidor.",
                            "El historial se guarda solo en una base de datos local y no se incluye en copias de seguridad en la nube.",
                            "Nunca pide claves, credenciales ni datos bancarios, no hace transferencias y no verifica operaciones.",
                            "Solo se leen las notificaciones de las apps activadas arriba. De las demás únicamente se anota el nombre del paquete para ayudarte a configurar.",
                            "Los CSV y resúmenes solo se comparten cuando tú lo pides.",
                        ).forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
                        Text(PRIVACY_NOTICE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                SettingsGroup("Acerca de") {
                    val (name, code) = remember { versionInfo(context) }
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("YAPEVOICE BUSINESS", style = MaterialTheme.typography.titleMedium)
                        Text("Versión $name (compilación $code)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Aplicación gratuita e independiente. No está afiliada ni respaldada por Yape, Plin, el BCP ni otras entidades financieras; esos nombres pertenecen a sus titulares y se usan solo para indicar compatibilidad.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- diálogos
    when (val d = dialog) {
        null -> Unit
        Dialog.Voice -> {
            val options = listOf<String?>(null) + voices.map { it.name }
            PickerDialog(
                "Voz en español", options, s.voiceName,
                label = { n -> if (n == null) "Automática (recomendada)" else voices.first { it.name == n }.label },
                hint = { n -> if (n == null) "Elige la mejor voz en español instalada" else null },
                onSelect = { n -> vm.update { it.copy(voiceName = n) } },
                onDismiss = { dialog = null },
            )
        }
        Dialog.Channel -> PickerDialog("Canal de audio", AudioChannel.entries, s.audioChannel, { it.label }, { it.hint }, { c -> vm.update { it.copy(audioChannel = c) } }, { dialog = null })
        Dialog.Priority -> PickerDialog("Varios pagos seguidos", PriorityMode.entries, s.priorityMode, { it.label }, { it.hint }, { c -> vm.update { it.copy(priorityMode = c) } }, { dialog = null })
        Dialog.Unknown -> PickerDialog("Formato desconocido", UnknownMode.entries, s.unknownMode, { it.label }, { null }, { c -> vm.update { it.copy(unknownMode = c) } }, { dialog = null })
        Dialog.Theme -> PickerDialog("Modo nocturno", ThemeMode.entries, s.themeMode, { it.label }, { null }, { c -> vm.update { it.copy(themeMode = c) } }, { dialog = null })
        Dialog.Mute -> PickerDialog(
            "Silenciar la voz", listOf(15 to "15 minutos", 60 to "1 hora", 240 to "4 horas", 720 to "12 horas"), null,
            { it.second }, { null }, { vm.mute(it.first) }, { dialog = null },
        )
        Dialog.ConfirmClear -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("¿Borrar todo el historial?") },
            text = { Text("Se eliminarán los $count registros guardados en este teléfono. No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { vm.clearHistory(); dialog = null }) { Text("Borrar todo", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } },
        )
        is Dialog.ConfirmRemoveApp -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("¿Quitar ${d.app.name}?") },
            text = { Text("Dejarán de leerse las notificaciones del paquete ${d.app.packageName}.") },
            confirmButton = { TextButton(onClick = { vm.removeApp(d.app.packageName); dialog = null }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } },
        )
        Dialog.AddApp -> AddAppDialog(
            prefill = addPrefill,
            onAdd = vm::addApp,
            onDismiss = { dialog = null },
        )
    }
}

private sealed interface Dialog {
    data object Voice : Dialog
    data object Channel : Dialog
    data object Priority : Dialog
    data object Unknown : Dialog
    data object Theme : Dialog
    data object Mute : Dialog
    data object ConfirmClear : Dialog
    data object AddApp : Dialog
    data class ConfirmRemoveApp(val app: MonitoredApp) : Dialog
}

@Composable
private fun MonitoredAppRow(app: MonitoredApp, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Chip(when (app.kind) { AppKind.YAPE -> "YAPE"; AppKind.PLIN -> "PLIN"; AppKind.OTHER -> "OTRA" })
            }
            Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Switch(checked = app.enabled, onCheckedChange = onToggle)
        IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, "Quitar ${app.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    ClickRow(title, if (granted) "Concedido" else "Pendiente: toca para abrir los ajustes", icon, value = if (granted) "✓" else "!", onClick = onClick)
}

@Composable
private fun AddAppDialog(prefill: DiscoveredApp?, onAdd: suspend (String, String, AppKind) -> String?, onDismiss: () -> Unit) {
    var pkg by remember { mutableStateOf(prefill?.packageName.orEmpty()) }
    var name by remember { mutableStateOf(prefill?.label.orEmpty()) }
    var kind by remember { mutableStateOf(AppKind.OTHER) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agregar aplicación") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    pkg, { pkg = it.trim(); error = null }, label = { Text("Paquete Android") }, singleLine = true,
                    placeholder = { Text("com.empresa.app") }, isError = error != null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Uri),
                    supportingText = { Text(error ?: "Lo ves en la lista de paquetes detectados o en la URL de Play Store (id=…).") },
                )
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nombre (se dice en voz alta)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(kind == AppKind.YAPE, { kind = AppKind.YAPE }, label = { Text("Yape") })
                    FilterChip(kind == AppKind.PLIN, { kind = AppKind.PLIN }, label = { Text("Plin") })
                    FilterChip(kind == AppKind.OTHER, { kind = AppKind.OTHER }, label = { Text("Otra") })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    val err = onAdd(pkg, name, kind)
                    if (err == null) onDismiss() else error = err
                }
            }) { Text("Agregar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

private fun versionInfo(context: Context): Pair<String, Long> = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    (info.versionName ?: "?") to androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)
}.getOrDefault("?" to 0L)
