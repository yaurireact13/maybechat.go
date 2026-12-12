package pe.yapevoice.business.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import pe.yapevoice.business.data.db.PaymentEntity
import pe.yapevoice.business.speech.TtsStatus
import pe.yapevoice.business.ui.components.AppLogo
import pe.yapevoice.business.ui.components.Chip
import pe.yapevoice.business.ui.components.NoticeCard
import pe.yapevoice.business.ui.components.PulseIndicator
import pe.yapevoice.business.ui.components.StatusPill
import pe.yapevoice.business.ui.components.YvCard
import pe.yapevoice.business.ui.theme.NumberStyle
import pe.yapevoice.business.ui.theme.extra
import pe.yapevoice.business.util.Formatters
import pe.yapevoice.business.util.containerViewModel
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

const val PRIVACY_NOTICE =
    "YAPEVOICE BUSINESS lee las notificaciones recibidas en tu dispositivo. No verifica directamente las transacciones bancarias ni garantiza que una notificación represente un abono confirmado."

@Composable
fun HomeScreen(
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    val vm = containerViewModel { HomeViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val highlight by vm.highlightId.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showMuteDialog by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(state.mutedUntil) {
        now = System.currentTimeMillis()
        while (state.mutedUntil > now) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    val muted = state.mutedUntil > now

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { Header(state.reader) }
            item {
                ReaderCard(
                    state = state,
                    muted = muted,
                    onActivate = {
                        vm.activate()
                        if (state.reader == ReaderState.NO_ACCESS) onOpenGuide()
                    },
                    onPause = vm::pause,
                    onRestart = vm::restartService,
                    onUnmute = vm::unmute,
                    onOpenGuide = onOpenGuide,
                )
            }
            item { TodayCard(state) }
            item { LastPaymentCard(state.last, highlighted = highlight == state.last?.id && highlight != null, onRepeat = vm::repeatLast) }

            val unknown = state.today?.unknownCount ?: 0
            if (unknown > 0) {
                item {
                    NoticeCard(
                        title = "$unknown notificación(es) sin reconocer hoy",
                        body = "No se pudo identificar el importe con seguridad, por eso no suman al total. Revísalas en el historial.",
                    ) { TextButton(onClick = onOpenHistory) { Text("Abrir historial") } }
                }
            }
            if (state.tts == TtsStatus.LANGUAGE_MISSING || state.tts == TtsStatus.UNAVAILABLE) {
                item {
                    NoticeCard(
                        title = state.tts.label,
                        body = "Sin una voz en español los nombres se leerán mal o no se leerán. Instálala desde la guía de configuración.",
                    ) { TextButton(onClick = onOpenGuide) { Text("Configurar voz") } }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = onOpenHistory, Modifier.weight(1f).heightIn(min = 52.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                        Icon(Icons.Rounded.History, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("VER HISTORIAL", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 15.sp))
                    }
                    FilledTonalButton(onClick = onOpenSettings, Modifier.weight(1f).heightIn(min = 52.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                        Icon(Icons.Rounded.Settings, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("CONFIGURACIÓN", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 15.sp))
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = vm::repeatLast, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Repetir último", maxLines = 1)
                    }
                    OutlinedButton(onClick = { if (muted) vm.unmute() else showMuteDialog = true }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(if (muted) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.VolumeOff, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (muted) "Quitar silencio" else "Silenciar", maxLines = 1)
                    }
                }
            }
            item {
                Text(
                    PRIVACY_NOTICE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    if (showMuteDialog) {
        AlertDialog(
            onDismissRequest = { showMuteDialog = false },
            title = { Text("Silenciar la voz") },
            text = {
                Column {
                    Text("Los pagos se seguirán registrando, pero no se leerán en voz alta.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.size(8.dp))
                    listOf("15 minutos" to 15, "1 hora" to 60, "4 horas" to 240).forEach { (label, min) ->
                        TextButton(onClick = { vm.mute(min); showMuteDialog = false }, Modifier.fillMaxWidth()) { Text(label) }
                    }
                    TextButton(onClick = { vm.muteUntilTomorrow(); showMuteDialog = false }, Modifier.fillMaxWidth()) { Text("Hasta mañana") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMuteDialog = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Header(reader: ReaderState) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AppLogo(46.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("YAPEVOICE", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            Text("BUSINESS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, letterSpacing = 4.sp)
        }
        val active = reader == ReaderState.ACTIVE
        StatusPill(if (active) "ACTIVO" else "INACTIVO", if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun ReaderCard(
    state: HomeState,
    muted: Boolean,
    onActivate: () -> Unit,
    onPause: () -> Unit,
    onRestart: () -> Unit,
    onUnmute: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    val extra = MaterialTheme.extra
    val active = state.reader == ReaderState.ACTIVE
    val title = when (state.reader) {
        ReaderState.ACTIVE -> "LECTOR DE PAGOS ACTIVO"
        ReaderState.PAUSED -> "LECTOR EN PAUSA"
        ReaderState.NO_ACCESS -> "FALTA ACCESO A NOTIFICACIONES"
        ReaderState.DISCONNECTED -> "LECTOR SIN CONEXIÓN"
    }
    val subtitle = when (state.reader) {
        ReaderState.ACTIVE -> "Escuchando ${state.monitoredNames.joinToString(", ").ifEmpty { "ninguna app" }}. Cada pago recibido se lee en voz alta."
        ReaderState.PAUSED -> "No se registran ni se leen pagos hasta que lo actives."
        ReaderState.NO_ACCESS -> "Android no permite leer notificaciones hasta que concedas el acceso."
        ReaderState.DISCONNECTED -> "El acceso está concedido pero el servicio no está conectado todavía."
    }
    Box(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(extra.heroStart, extra.heroEnd)))
            .padding(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PulseIndicator(active = active, color = if (active) pe.yapevoice.business.ui.theme.Emerald else extra.onHeroMuted)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, color = extra.onHero, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
                    Text(subtitle, color = extra.onHeroMuted, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (muted) {
                Row(
                    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.VolumeOff, null, tint = extra.onHero, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Voz silenciada hasta las ${Formatters.time(state.mutedUntil)}", color = extra.onHero, style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = onUnmute, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text("Quitar", color = pe.yapevoice.business.ui.theme.Emerald)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onActivate,
                    enabled = state.reader != ReaderState.ACTIVE,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = pe.yapevoice.business.ui.theme.Emerald,
                        contentColor = Color(0xFF02150B),
                        disabledContainerColor = Color.White.copy(alpha = 0.10f),
                        disabledContentColor = Color.White.copy(alpha = 0.45f),
                    ),
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("ACTIVAR LECTOR", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 15.sp))
                }
                OutlinedButton(
                    onClick = onPause,
                    enabled = state.reader != ReaderState.PAUSED,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.45f)),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = if (state.reader != ReaderState.PAUSED) 0.5f else 0.15f)),
                ) {
                    Icon(Icons.Rounded.Pause, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PAUSAR LECTOR", maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 15.sp))
                }
            }
            if (state.reader == ReaderState.NO_ACCESS) {
                TextButton(onClick = onOpenGuide) {
                    Icon(Icons.Rounded.NotificationsOff, null, tint = pe.yapevoice.business.ui.theme.Emerald, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Abrir guía de configuración", color = pe.yapevoice.business.ui.theme.Emerald)
                }
            }
            if (state.reader == ReaderState.DISCONNECTED) {
                TextButton(onClick = onRestart) { Text("Reiniciar servicio", color = pe.yapevoice.business.ui.theme.Emerald) }
            }
        }
    }
}

@Composable
private fun TodayCard(state: HomeState) {
    val today = state.today
    val total = today?.penTotalCents ?: 0L
    YvCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("TOTAL RECIBIDO HOY", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AnimatedMoney(total, style = MaterialTheme.typography.displayMedium.copy(fontSize = 38.sp))
                    today?.otherTotals?.forEach {
                        Text("+ ${Formatters.money(it.cents, it.currency)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("PAGOS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        (today?.count ?: 0).toString(),
                        style = MaterialTheme.typography.displayMedium.copy(fontSize = 38.sp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { contentDescription = "${today?.count ?: 0} pagos detectados hoy" },
                    )
                }
            }
            val cmp = state.comparison
            if (cmp != null && today != null) {
                val up = cmp.diffCents >= 0
                val color = if (up) MaterialTheme.extra.success else MaterialTheme.colorScheme.error
                val pct = cmp.diffPercent?.let { String.format(java.util.Locale.US, "%.0f%%", abs(it)) }
                val text = when {
                    cmp.previousPenCents == 0L && today.penTotalCents == 0L -> "Sin pagos hoy ni ayer"
                    cmp.previousPenCents == 0L -> "Ayer no hubo pagos"
                    else -> "${if (up) "+" else "-"}${Formatters.money(abs(cmp.diffCents))}${pct?.let { " ($it)" }.orEmpty()} frente a ayer"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (cmp.previousPenCents > 0) {
                        Icon(if (up) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null, tint = color, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (cmp.previousPenCents > 0) color else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Importe que «cuenta» hacia el nuevo valor; al terminar muestra la cifra exacta. */
@Composable
private fun AnimatedMoney(cents: Long, style: androidx.compose.ui.text.TextStyle) {
    val anim = remember { Animatable(cents.toFloat()) }
    LaunchedEffect(cents) { anim.animateTo(cents.toFloat(), tween(700)) }
    val shown = if (abs(anim.value - cents.toFloat()) < 1f) cents else anim.value.toLong()
    Text(
        Formatters.money(shown),
        style = style.merge(NumberStyle),
        maxLines = 1,
        modifier = Modifier.semantics { contentDescription = "Total recibido hoy ${Formatters.money(cents)}" },
    )
}

@Composable
private fun LastPaymentCard(last: PaymentEntity?, highlighted: Boolean, onRepeat: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val flash by animateColorAsState(if (highlighted) primary else MaterialTheme.colorScheme.outlineVariant, tween(500), label = "flash")
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(highlighted, last?.id) {
        if (highlighted) {
            pulse.animateTo(1.035f, tween(180))
            pulse.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }
    YvCard(
        Modifier.fillMaxWidth().scale(pulse.value),
        border = BorderStroke(if (highlighted) 2.dp else 1.dp, flash),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ÚLTIMO PAGO RECIBIDO", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                AnimatedVisibility(highlighted, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                    StatusPill("NUEVO", primary, dot = false)
                }
                if (last != null) {
                    IconButton(onClick = onRepeat) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Repetir en voz alta", tint = primary)
                    }
                }
            }
            if (last == null || last.amountCents == null) {
                Text("Aún no se detectan pagos", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Cuando llegue un Yape o Plin aparecerá aquí y se leerá en voz alta.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            (last.senderName?.firstOrNull { it.isLetter() }?.uppercase() ?: "?"),
                            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(last.senderName ?: "Remitente no identificado", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            Formatters.dateTime(last.receivedAt),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        Formatters.money(last.amountCents, last.currency),
                        style = MaterialTheme.typography.headlineLarge.merge(NumberStyle),
                        color = primary,
                        modifier = Modifier.weight(1f),
                    )
                    Chip(last.sourceApp)
                }
            }
        }
    }
}
