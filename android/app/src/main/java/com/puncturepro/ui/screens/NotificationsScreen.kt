package com.puncturepro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Dates
import com.puncturepro.core.Money
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.NotificationRow
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.EmptyState
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.theme.Brand

@Composable
fun NotificationsScreen(vm: AppViewModel, business: BusinessEntity, onNavigate: (String) -> Unit) {
    val cur = business.currency
    var unreadOnly by rememberSaveable { mutableStateOf(false) }
    val flow = remember(business.id) { vm.notifications(business.id) }
    val notifications by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    val unread by remember(business.id) { vm.unreadCount(business.id) }.collectAsStateWithLifecycle(initialValue = 0)

    val shown = if (unreadOnly) notifications.filter { !it.read } else notifications

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Notifications", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
                    Text(if (unread > 0) "$unread unread" else "All caught up", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                }
                OutlinedButton(onClick = { vm.markAllNotificationsRead() }, enabled = unread > 0) { Text("Mark all read") }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("All", !unreadOnly) { unreadOnly = false }
                Chip("Unread", unreadOnly) { unreadOnly = true }
            }
        }

        if (shown.isEmpty()) item { EmptyState(if (unreadOnly) "No unread notifications." else "No notifications yet.", Icons.Filled.Notifications) }
        else items(shown, key = { it.notification.id }) { row ->
            NotificationCard(row, cur, vm, onNavigate)
        }
    }
}

@Composable
private fun NotificationCard(row: NotificationRow, currency: String, vm: AppViewModel, onNavigate: (String) -> Unit) {
    val n = row.notification
    val (icon, tint) = when (n.type) {
        "sale" -> Icons.Filled.Receipt to Brand.accent
        "payment" -> Icons.Filled.Payments to Brand.accent2
        "expense" -> Icons.Filled.Payments to Brand.danger
        "low_stock" -> Icons.Filled.Warning to Brand.amber
        "sync_error" -> Icons.Filled.Warning to Brand.danger
        else -> Icons.Filled.Notifications to Brand.muted
    }
    val destination = when (n.entityType) {
        "sale" -> n.entityId?.let { "sales/detail/$it" }
        "product" -> "inventory"
        else -> null
    }
    GlassCard(
        Modifier.fillMaxWidth(),
        padding = 13.dp,
        onClick = {
            if (!row.read) vm.markNotificationRead(n.id)
            destination?.let(onNavigate)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(n.title, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.labelSmall, color = Brand.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    if (n.createdAtMs > 0) Dates.relative(n.createdAtMs) else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand.muted,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                if (n.amount != null && n.amount!! > 0) Text(Money.format(n.amount!!, currency), style = MaterialTheme.typography.titleSmall, color = Brand.text)
                if (!row.read) Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(Brand.accent)) else Icon(Icons.Filled.CheckCircle, null, tint = Brand.muted, modifier = Modifier.size(15.dp))
            }
        }
    }
}
