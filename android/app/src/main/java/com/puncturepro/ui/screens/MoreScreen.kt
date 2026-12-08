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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.Roles
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.Pressable
import com.puncturepro.ui.SyncBadge
import com.puncturepro.ui.theme.Brand

private data class MoreItem(val route: String, val title: String, val subtitle: String, val icon: ImageVector, val tint: Color, val ownerOnly: Boolean = false)

private val moreItems = listOf(
    MoreItem("expenses", "Expenses", "Costs, receipts, corrections", Icons.Filled.Payments, Brand.danger),
    MoreItem("reports", "Reports", "Profit, COGS, exports", Icons.Filled.TrendingUp, Brand.accent, ownerOnly = true),
    MoreItem("employees", "Employees", "Roles & permissions", Icons.Filled.People, Brand.accent2, ownerOnly = true),
    MoreItem("notifications", "Notifications", "Sales, payments, stock", Icons.Filled.Notifications, Brand.violet),
    MoreItem("settings", "Settings", "Shop & profile", Icons.Filled.Settings, Brand.muted),
    MoreItem("sync", "Sync", "Pending, retry, status", Icons.Filled.CloudSync, Brand.accent),
    MoreItem("backup", "Backup", "Cloud + local snapshot", Icons.Filled.Backup, Brand.amber, ownerOnly = true),
    MoreItem("audit", "Audit", "Who changed what", Icons.Filled.Shield, Brand.accent2, ownerOnly = true),
)

@Composable
fun MoreScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity, onNavigate: (String) -> Unit) {
    val sync by vm.syncState.collectAsStateWithLifecycle()
    val unread by remember0(vm, business).collectAsStateWithLifecycle(initialValue = 0)
    val isOwner = profile.role == Roles.OWNER
    val shopRoleNote = if (isOwner) "You have full owner access." else "Ask the owner for more permissions."

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("More", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
                    Text(business.name, style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                }
                SyncBadge(sync.phase.name, sync.pending, onClick = { onNavigate("sync") })
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), padding = 14.dp, accented = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Brand.accentSoft), contentAlignment = Alignment.Center) {
                        Text(profile.fullName.take(1).uppercase(), color = Brand.accent, style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile.fullName, style = MaterialTheme.typography.titleMedium, color = Brand.text, maxLines = 1)
                        Text(if (isOwner) "Owner" else "Employee", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                        Text(shopRoleNote, style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                    }
                }
            }
        }

        item {
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val active = listOf("sales", "customers", "inventory", "expenses", "reports").take(if (isOwner) 5 else 4)
                items(active.size) { i ->
                    val route = active[i]
                    Chip(route.replaceFirstChar { it.uppercase() }, false) { onNavigate(route) }
                }
            }
        }

        item {
            val visible = moreItems.filter { !it.ownerOnly || isOwner }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth().height((((visible.size + 1) / 2) * 118).dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                userScrollEnabled = false,
            ) {
                items(visible, key = { it.route }) { item ->
                    Pressable(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp), onClick = { onNavigate(item.route) }) {
                        GlassCard(Modifier.fillMaxWidth(), padding = 14.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(item.tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                                    Icon(item.icon, null, tint = item.tint, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1)
                                    Spacer(Modifier.height(3.dp))
                                    Text(item.subtitle, style = MaterialTheme.typography.labelSmall, color = Brand.muted, maxLines = 2)
                                }
                                if (item.route == "notifications" && unread > 0) {
                                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(Brand.danger))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun remember0(vm: AppViewModel, business: BusinessEntity): kotlinx.coroutines.flow.Flow<Int> =
    androidx.compose.runtime.remember(business.id) { vm.unreadCount(business.id) }
