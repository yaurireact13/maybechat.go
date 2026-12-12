package pe.yapevoice.business.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pe.yapevoice.business.ui.theme.Emerald
import pe.yapevoice.business.ui.theme.Ink
import pe.yapevoice.business.ui.theme.extra

/** Tarjeta base: bordes redondeados, sombra sutil y filete fino. */
@Composable
fun YvCard(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    border: BorderStroke? = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.shadow(3.dp, MaterialTheme.shapes.large, clip = false, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f)),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = container),
        border = border,
        elevation = CardDefaults.cardElevation(0.dp),
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/** Logotipo: cinco barras de voz sobre un cuadrado redondeado negro. */
@Composable
fun AppLogo(size: Dp = 44.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        drawRoundRect(Ink, size = Size(s, s), cornerRadius = CornerRadius(s * 0.28f))
        val heights = floatArrayOf(0.22f, 0.4f, 0.58f, 0.4f, 0.22f)
        val gap = s * 0.14f
        val startX = s / 2 - gap * 2
        heights.forEachIndexed { i, h ->
            val x = startX + gap * i
            val half = s * h / 2
            drawLine(
                color = if (i == 2) Color.White else Emerald,
                start = Offset(x, s / 2 - half),
                end = Offset(x, s / 2 + half),
                strokeWidth = s * 0.075f,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Indicador circular con ondas cuando está activo. */
@Composable
fun PulseIndicator(active: Boolean, color: Color, modifier: Modifier = Modifier, size: Dp = 64.dp) {
    val t = rememberInfiniteTransition(label = "pulse")
    val phase by t.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Restart), label = "phase",
    )
    Canvas(modifier.size(size)) {
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val r = this.size.minDimension / 2
        if (active) {
            for (k in 0..1) {
                val p = (phase + k * 0.5f) % 1f
                drawCircle(color.copy(alpha = (1f - p) * 0.45f), radius = r * (0.45f + 0.55f * p), center = c, style = Stroke(width = 2.dp.toPx()))
            }
        }
        drawCircle(color.copy(alpha = if (active) 1f else 0.35f), radius = r * 0.36f, center = c)
        drawCircle(Ink.copy(alpha = 0.55f), radius = r * 0.15f, center = c)
    }
}

@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier, dot: Boolean = true) {
    Row(
        modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Chip(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, container: Color = MaterialTheme.colorScheme.surfaceContainerHighest) {
    Text(
        text,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(container).padding(horizontal = 8.dp, vertical = 3.dp),
        color = color,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** Aviso destacado (advertencia o información). */
@Composable
fun NoticeCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    warning: Boolean = true,
    icon: ImageVector = if (warning) Icons.Rounded.Warning else Icons.Rounded.Info,
    actions: @Composable (() -> Unit)? = null,
) {
    val container = if (warning) MaterialTheme.extra.warningContainer else MaterialTheme.colorScheme.primaryContainer
    val tint = if (warning) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val onC = if (warning) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer
    YvCard(modifier, container = container, border = null) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = onC)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = onC.copy(alpha = 0.85f))
                if (actions != null) {
                    Spacer(Modifier.size(4.dp))
                    actions()
                }
            }
        }
    }
}

@Composable
fun Modifier.dimmed(enabled: Boolean): Modifier = alpha(if (enabled) 1f else 0.5f)
