package pe.yapevoice.business.ui.guide

import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pe.yapevoice.business.service.ReaderRuntime
import pe.yapevoice.business.speech.SpeechPhraseBuilder
import pe.yapevoice.business.speech.TtsStatus
import pe.yapevoice.business.ui.components.NoticeCard
import pe.yapevoice.business.ui.components.YvCard
import pe.yapevoice.business.ui.theme.extra
import pe.yapevoice.business.util.DeviceGuide
import pe.yapevoice.business.util.containerViewModel
import androidx.compose.runtime.mutableStateOf

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GuideScreen(onBack: () -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val vm = containerViewModel { GuideViewModel(it) }
    val tts by vm.ttsStatus.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val connected by ReaderRuntime.listenerConnected.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }

    LifecycleResumeEffect(Unit) { tick++; vm.refreshVoice(); onPauseOrDispose { } }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val granted = remember(tick) { ReaderRuntime.isAccessGranted(context) }
    val battery = remember(tick) { ReaderRuntime.isIgnoringBatteryOptimizations(context) }
    val volumePct = remember(tick) {
        val am = context.getSystemService(AudioManager::class.java)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
    }
    val ttsOk = tts == TtsStatus.READY
    val enabledApps = settings.monitoredApps.count { it.enabled }
    val verifiable = listOf(granted, granted && connected, ttsOk, battery, enabledApps > 0)
    val done = verifiable.count { it }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Guía de configuración", fontWeight = FontWeight.ExtraBold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                NoticeCard(
                    title = "$done de ${verifiable.size} pasos verificados",
                    body = "Para que los pagos se lean con la pantalla apagada o mientras usas otras apps, Android exige que concedas estos permisos manualmente. Esta pantalla se actualiza sola cuando vuelves de Ajustes.",
                    warning = done < verifiable.size,
                    icon = if (done == verifiable.size) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                )
            }

            item {
                Step(1, "Activar el acceso a notificaciones", ok = granted, okText = "Concedido") {
                    Text(
                        "Es el permiso que permite leer los avisos de Yape y Plin. En «Ajustes → Acceso a notificaciones» activa YAPEVOICE BUSINESS.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Si el interruptor aparece gris o dice «Ajuste restringido» (Android 13 o superior, APK instalado fuera de Play Store): abre «Información de la app», toca el menú ⋮ de arriba a la derecha → «Permitir ajustes restringidos» y vuelve a intentarlo.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { DeviceGuide.openNotificationAccess(context) }) { Text("Abrir acceso a notificaciones") }
                        OutlinedButton(onClick = { DeviceGuide.openAppDetails(context) }) { Text("Información de la app") }
                    }
                }
            }

            item {
                Step(2, "Servicio de lectura conectado", ok = granted && connected, okText = "Conectado") {
                    Text(
                        if (!granted) "Primero concede el acceso del paso 1."
                        else "El sistema debe enlazar el servicio. Si dice «no conectado» tras conceder el acceso, reinícialo.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = { vm.restartService() }, enabled = granted) { Text("Reiniciar servicio") }
                }
            }

            item {
                Step(3, "Habilitar la lectura de voz", ok = ttsOk, okText = "Voz lista") {
                    Text("Estado: ${tts.label}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Se usa el motor de texto a voz de tu teléfono (por ejemplo Google). Necesitas una voz en español descargada; funciona sin internet una vez instalada.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Volumen multimedia actual: $volumePct %" + if (volumePct == 0) " — ¡está en silencio! Súbelo o cambia el canal de audio a «Alarma» en Configuración." else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (volumePct == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.testVoice() }) { Text("Probar voz") }
                        OutlinedButton(onClick = { DeviceGuide.openInstallTtsData(context) }) { Text("Instalar voces") }
                        OutlinedButton(onClick = { DeviceGuide.openTtsSettings(context) }) { Text("Ajustes de voz") }
                        OutlinedButton(onClick = { vm.reinitVoice() }) { Text("Reiniciar motor") }
                        OutlinedButton(onClick = { DeviceGuide.openSoundSettings(context) }) { Text("Volumen") }
                    }
                }
            }

            item {
                Step(4, "Revisar restricciones de batería", ok = battery, okText = "Sin restricciones") {
                    Text(
                        "Para que Android no «duerma» la app, ponla en «Sin restricciones» / «No optimizar». Es un permiso opcional del sistema: se concede desde su propia pantalla.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(DeviceGuide.vendorTip(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { DeviceGuide.openBatteryOptimization(context) }) { Text("Optimización de batería") }
                        OutlinedButton(onClick = { DeviceGuide.openAppDetails(context) }) { Text("Batería de la app") }
                    }
                }
            }

            item {
                Step(5, "Inicio automático del fabricante", ok = null) {
                    Text("Dispositivo: ${DeviceGuide.deviceName}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Algunas marcas (Xiaomi, Huawei, OPPO, vivo…) cierran las apps en segundo plano y tras reiniciar el teléfono. Android no permite saber si lo activaste, por eso este paso no se puede verificar automáticamente.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val scope = rememberCoroutineScope()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (DeviceGuide.hasVendorAutoStart()) {
                            Button(onClick = {
                                if (!DeviceGuide.openAutoStart(context)) {
                                    DeviceGuide.openAppDetails(context)
                                    scope.launch { snackbar.showSnackbar("No se encontró la pantalla de inicio automático; se abrió la información de la app.") }
                                }
                            }) { Text("Abrir inicio automático") }
                        }
                        OutlinedButton(onClick = { DeviceGuide.openAppDetails(context) }) { Text("Información de la app") }
                    }
                }
            }

            item {
                Step(6, "Elegir las apps que se leerán", ok = enabledApps > 0, okText = "$enabledApps activa(s)") {
                    Text(
                        "Por defecto se monitorea Yape. Si usas Plin desde la app de tu banco, agrégala en Configuración → Aplicaciones compatibles (la lista de «paquetes detectados» te dice el nombre exacto).",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = onOpenSettings) { Text("Ir a Configuración") }
                }
            }

            item {
                Text(
                    "Importante: aun con todo configurado, Android o el fabricante pueden bloquear notificaciones o detener servicios (ahorro de batería extremo, modo avión, app cerrada a la fuerza). La app no puede garantizar la lectura en esos casos: haz una prueba real cuando cambies de teléfono o actualices Android.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Tarjeta de paso numerada. [ok] = null cuando el paso no se puede verificar. */
@Composable
private fun Step(number: Int, title: String, ok: Boolean?, okText: String = "", content: @Composable () -> Unit) {
    YvCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape)
                        .background(if (ok == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    if (ok == true) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                    else Text(number.toString(), style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            when (ok) {
                true -> Text("✓ $okText", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.extra.success)
                false -> Text("Pendiente", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                null -> Text("No verificable", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}
