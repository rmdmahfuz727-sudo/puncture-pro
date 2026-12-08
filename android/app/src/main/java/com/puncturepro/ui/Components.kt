package com.puncturepro.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puncturepro.ui.theme.Brand
import com.puncturepro.ui.theme.CardShape
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

// ---------------------------------------------------------------------------
// Haptics + press spring
// ---------------------------------------------------------------------------
fun android.view.View.tick(strong: Boolean = false) {
    performHapticFeedback(
        if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY,
    )
}

@Composable
fun Pressable(
    modifier: Modifier = Modifier,
    shape: Shape = CardShape,
    haptic: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    val view = LocalView.current
    Box(
        modifier
            .scale(scale)
            .clip(shape)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null) {
                if (haptic) view.tick()
                onClick()
            },
        content = content,
    )
}

// ---------------------------------------------------------------------------
// Glass surfaces
// ---------------------------------------------------------------------------
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = CardShape,
    accented: Boolean = false,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tint = if (accented) Brand.accentSoft else Brand.panel
    val border = if (accented) Brand.accent.copy(alpha = 0.35f) else Brand.stroke
    val base = modifier
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(
                    tint.copy(alpha = if (accented) 0.55f else 0.5f),
                    Brand.panel,
                ),
            ),
        )
        .border(1.dp, border, shape)
    if (onClick != null) {
        Pressable(base, shape, onClick = onClick, content = {
            Column(Modifier.padding(padding), content = content)
        })
    } else {
        Box(base) { Column(Modifier.padding(padding), content = content) }
    }
}

typealias ColumnScope = androidx.compose.foundation.layout.ColumnScope

@Composable
fun StatTile(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = Brand.accent,
    subtitle: String? = null,
    trend: Double? = null,
) {
    GlassCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = Brand.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            if (trend != null && abs(trend) > 0.01) {
                Icon(
                    if (trend > 0) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                    contentDescription = null,
                    tint = if (trend > 0) Brand.accent else Brand.danger,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            color = Brand.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Brand.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------------------
// Animated number (spring odometer)
// ---------------------------------------------------------------------------
@Composable
fun AnimatedAmount(
    minor: Long,
    currency: String,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineMedium,
    color: Color = Brand.text,
) {
    val target = minor / 100.0
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) {
        anim.animateTo(target.toFloat(), animationSpec = spring(dampingRatio = 0.8f, stiffness = 40f))
    }
    val nf = remember { NumberFormat.getNumberInstance(Locale.US).apply { minimumFractionDigits = 2; maximumFractionDigits = 2 } }
    Text(currency + " " + nf.format(anim.value.toDouble()), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun AnimatedInt(value: Int, style: androidx.compose.ui.text.TextStyle, color: Color = Brand.text) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(value) { anim.animateTo(value.toFloat(), animationSpec = tween(500)) }
    Text(anim.value.toInt().toString(), style = style, color = color)
}

// ---------------------------------------------------------------------------
// Section header, chips, empty, status
// ---------------------------------------------------------------------------
@Composable
fun SectionHeader(title: String, subtitle: String? = null, action: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Brand.text)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        }
        action()
    }
}

@Composable
fun StatusChip(text: String, color: Color = Brand.accent, icon: ImageVector? = null) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.3f), CircleShape)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun EmptyState(message: String, icon: ImageVector = Icons.Filled.Inbox, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(Brand.panelStrong), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Brand.muted, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Brand.muted)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Pressable(Modifier, CircleShape, onClick = onAction) {
                Row(Modifier.background(Brand.accent).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Add, null, tint = Brand.onAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = Brand.onAccent)
                }
            }
        }
    }
}

@Composable
fun SyncBadge(phase: String, pending: Int, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val (icon, color, label) = when (phase) {
        "Syncing" -> Triple(Icons.Filled.CloudSync, Brand.accent2, "Syncing")
        "Offline" -> Triple(Icons.Filled.CloudOff, Brand.amber, "Offline")
        "Error" -> Triple(Icons.Filled.Warning, Brand.danger, "Sync issue")
        "NeedsSetup" -> Triple(Icons.Filled.Warning, Brand.amber, "Setup")
        else -> if (pending > 0) Triple(Icons.Filled.CloudSync, Brand.amber, "$pending pending") else Triple(Icons.Filled.CloudDone, Brand.accent, "Synced")
    }
    if (onClick != null) Pressable(modifier, CircleShape, onClick = onClick) { StatusChip(label, color, icon) } else StatusChip(label, color, icon)
}

// ---------------------------------------------------------------------------
// Tiny charts
// ---------------------------------------------------------------------------
data class BarPoint(val label: String, val value: Double, val secondary: Double = 0.0)

@Composable
fun BarChart(points: List<BarPoint>, modifier: Modifier = Modifier, height: Dp = 140.dp, color: Color = Brand.accent) {
    if (points.isEmpty()) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("No data yet", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        }
        return
    }
    val maxV = (points.maxOf { it.value }.takeIf { it > 0 } ?: 1.0)
    val shown = if (points.size > 14) points.takeLast(14) else points
    Row(modifier.fillMaxWidth().height(height).padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
        shown.forEach { p ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom, modifier = Modifier.weight(1f).padding(horizontal = 2.dp)) {
                Box(Modifier.fillMaxWidth(0.6f).height(((height.value - 22f) * (p.value / maxV)).coerceAtLeast(2.0).dp).clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)).background(color.copy(alpha = 0.85f)))
                Spacer(Modifier.height(4.dp))
                Text(p.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = Brand.muted, maxLines = 1)
            }
        }
    }
}

@Composable
fun ShareBar(label: String, value: Long, total: Long, color: Color, suffix: String = "") {
    val fraction = if (total > 0) value.toFloat() / total else 0f
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = Brand.text)
            Text("${(fraction * 100).toInt()}%$suffix", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Brand.panelStrong)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(7.dp).clip(CircleShape).background(color))
        }
    }
}

fun salesStatusColor(status: String?): Color = when (status) {
    "paid" -> Brand.accent
    "partial" -> Brand.amber
    "unpaid" -> Brand.danger
    "void" -> Brand.muted
    else -> Brand.accent2
}

@Composable
fun LoadingScreen(text: String = "Loading…") {
    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Brand.accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(12.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        }
    }
}
