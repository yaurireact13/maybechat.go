package pe.yapevoice.business.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.yapevoice.business.parser.NotificationContent
import pe.yapevoice.business.parser.PaymentParser
import pe.yapevoice.business.parser.Verdict
import pe.yapevoice.business.speech.SpeechPhraseBuilder
import pe.yapevoice.business.ui.components.NoticeCard
import pe.yapevoice.business.ui.components.SectionLabel
import pe.yapevoice.business.ui.components.StatusPill
import pe.yapevoice.business.ui.components.YvCard
import pe.yapevoice.business.util.Formatters
import pe.yapevoice.business.util.containerViewModel

/**
 * Laboratorio del analizador: pega el título y texto de una notificación real y mira cómo se interpreta.
 * Nada de lo que se escribe aquí se guarda ni se suma al historial.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LabScreen(onBack: () -> Unit) {
    val vm = containerViewModel { SettingsViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    var title by rememberSaveable { mutableStateOf("Yape") }
    var text by rememberSaveable { mutableStateOf("María Pérez te envió un pago por S/ 50.00") }
    var pattern by rememberSaveable { mutableStateOf("") }
    var patternError by remember { mutableStateOf<String?>(null) }

    val parsed = remember(title, text, s.customFormats) {
        PaymentParser(s.customFormats).parse(NotificationContent(title = title, text = text))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Probar analizador", fontWeight = FontWeight.ExtraBold) },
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
                    title = "Solo una prueba",
                    body = "Escribe o pega el texto de una notificación. No se guarda ni suma al historial. Si un formato real no se reconoce, crea abajo un formato propio.",
                    warning = false,
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(title, { title = it.take(200) }, label = { Text("Título de la notificación") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(text, { text = it.take(1000) }, label = { Text("Texto de la notificación") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            }
            item {
                YvCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val (label, color) = when (parsed.verdict) {
                            Verdict.RECEIVED_PAYMENT -> "PAGO RECIBIDO" to MaterialTheme.colorScheme.primary
                            Verdict.UNKNOWN_FORMAT -> "FORMATO DESCONOCIDO" to MaterialTheme.colorScheme.tertiary
                            Verdict.IGNORED -> "SE IGNORARÍA" to MaterialTheme.colorScheme.outline
                        }
                        StatusPill(label, color)
                        Field("Remitente", parsed.senderName ?: "—")
                        Field("Importe", parsed.amountCents?.let { Formatters.money(it, parsed.currency) } ?: "—")
                        Field("Moneda", parsed.currency ?: "—")
                        Field("App mencionada", parsed.labelHint ?: "—")
                        if (parsed.rule.isNotEmpty()) Field("Regla", parsed.rule)
                        if (parsed.reason.isNotEmpty()) Field("Motivo", parsed.reason)
                        if (parsed.verdict == Verdict.RECEIVED_PAYMENT && parsed.amountCents != null) {
                            val phrase = SpeechPhraseBuilder.payment(parsed.labelHint ?: "Pago", parsed.senderName, parsed.amountCents, parsed.currency, s)
                            Text("Se diría:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("«$phrase»", style = MaterialTheme.typography.bodyLarge)
                            OutlinedButton(onClick = { vm.speakText(phrase) }) { Text("Escuchar") }
                        }
                    }
                }
            }

            item { SectionLabel("Formatos personalizados") }
            item {
                Text(
                    "Una expresión regular con el grupo (?<amount>…) obligatorio y, opcionalmente, (?<name>…) y (?<currency>…). Se prueba antes que las reglas integradas, sin importar mayúsculas.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        pattern, { pattern = it.take(300); patternError = null },
                        label = { Text("Expresión regular") }, isError = patternError != null, modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        supportingText = { Text(patternError ?: "Ej.: (?<name>[\\p{L} ]+) abonó (?<amount>[\\d.,]+) soles") },
                        minLines = 2,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { patternError = vm.addCustomFormat(pattern); if (patternError == null) pattern = "" }) { Text("Guardar formato") }
                        OutlinedButton(onClick = { pattern = "(?<name>[\\p{L}.' ]+?) te envió (?<amount>[\\d.,]+) soles" }) { Text("Ver ejemplo") }
                    }
                }
            }
            items(s.customFormats.size) { i ->
                val p = s.customFormats[i]
                YvCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        SelectionContainer(Modifier.weight(1f)) {
                            Text(p, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                        }
                        IconButton(onClick = { vm.removeCustomFormat(p) }) { Icon(Icons.Rounded.Delete, "Eliminar formato") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp).fillMaxWidth(0.32f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
