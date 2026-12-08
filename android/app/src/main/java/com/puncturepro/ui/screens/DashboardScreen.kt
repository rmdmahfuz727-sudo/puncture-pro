package com.puncturepro.ui.screens

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Dates
import com.puncturepro.core.Money
import com.puncturepro.core.initials
import com.puncturepro.core.plural
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.ui.AnimatedAmount
import com.puncturepro.ui.AnimatedInt
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.BarChart
import com.puncturepro.ui.BarPoint
import com.puncturepro.ui.EmptyState
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.Pressable
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.ShareBar
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.SyncBadge
import com.puncturepro.ui.StatTile
import com.puncturepro.ui.allRange
import com.puncturepro.ui.last30Range
import com.puncturepro.ui.monthRange
import com.puncturepro.ui.salesStatusColor
import com.puncturepro.ui.theme.Brand
import com.puncturepro.ui.todayRange
import com.puncturepro.ui.weekRange

private enum class Range(val label: String, val factory: () -> Pair<Long, Long>) {
    Today("Today", ::todayRange),
    Week("Week", ::weekRange),
    Month("Month", ::monthRange),
    Last30("30 days", ::last30Range),
    AllTime("All time", ::allRange),
}

@Composable
fun DashboardScreen(
    vm: AppViewModel,
    business: BusinessEntity,
    profile: ProfileEntity,
    onNavigate: (String) -> Unit,
) {
    var rangeName by rememberSaveable { mutableStateOf(Range.Today.name) }
    val range = Range.valueOf(rangeName)
    val (fromMs, toMs) = remember(rangeName) { range.factory() }
    val cur = business.currency
    val businessId = business.id

    val totals by vm.dashboardTotals(businessId, fromMs, toMs).collectAsStateWithLifecycle(initialValue = com.puncturepro.data.local.DashboardTotals())
    val series by vm.dashboardSeries(businessId, fromMs, toMs).collectAsStateWithLifecycle(initialValue = emptyList())
    val recentSales by vm.recentSales(businessId).collectAsStateWithLifecycle(initialValue = emptyList())
    val lowStock by vm.lowStock(businessId).collectAsStateWithLifecycle(initialValue = emptyList())
    val unread by vm.unreadCount(businessId).collectAsStateWithLifecycle(initialValue = 0)
    val sync by vm.syncState.collectAsStateWithLifecycle()
    val employeeActivity by vm.employeeActivity(businessId, fromMs, toMs).collectAsStateWithLifecycle(initialValue = emptyList())

    val grossProfit = totals.sales - totals.cogs
    val netProfit = grossProfit - totals.expenses
    val paymentTotal = totals.cash + totals.card + totals.digital + totals.bank + totals.other

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Brand.accentSoft), contentAlignment = Alignment.Center) {
                    Text(profile.fullName.initials(), style = MaterialTheme.typography.titleSmall, color = Brand.accent)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(Dates.greeting(), style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                    Text(business.name, style = MaterialTheme.typography.titleLarge, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { onNavigate("notifications") }) {
                    Box {
                        Icon(Icons.Filled.Notifications, null, tint = Brand.muted, modifier = Modifier.size(22.dp))
                        if (unread > 0) Box(Modifier.size(8.dp).clip(CircleShape).background(Brand.danger).align(Alignment.TopEnd))
                    }
                }
                SyncBadge(sync.phase.name, sync.pending, onClick = { onNavigate("sync") })
            }
        }

        // Range picker
        item {
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Range.values().size) { i ->
                    val r = Range.values()[i]
                    val selected = r == range
                    Pressable(Modifier, CircleShape, onClick = { rangeName = r.name }) {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(if (selected) Brand.accent else Brand.panelStrong)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(r.label, style = MaterialTheme.typography.labelMedium, color = if (selected) Brand.onAccent else Brand.muted)
                        }
                    }
                }
            }
        }

        // Hero
        item {
            GlassCard(Modifier.fillMaxWidth(), accented = true) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Total sales · ${range.label.lowercase()}", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                        Spacer(Modifier.height(4.dp))
                        AnimatedAmount(totals.sales, cur, style = MaterialTheme.typography.displaySmall)
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusChip("${totals.txCount} ${totals.txCount.plural("transaction")}", Brand.accent2)
                            Spacer(Modifier.width(8.dp))
                            StatusChip("${totals.customers} ${totals.customers.plural("customer")}", Brand.violet)
                        }
                    }
                    Box(Modifier.size(52.dp).clip(CircleShape).background(Brand.accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PointOfSale, null, tint = Brand.onAccent, modifier = Modifier.size(26.dp))
                    }
                }
            }
        }

        // KPI grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Cash", Money.format(totals.cash, cur), Icons.Filled.AccountBalanceWallet, Modifier.weight(1f), Brand.accent)
                    StatTile("Card", Money.format(totals.card, cur), Icons.Filled.CreditCard, Modifier.weight(1f), Brand.accent2)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Digital", Money.format(totals.digital, cur), Icons.Filled.Payments, Modifier.weight(1f), Brand.violet)
                    StatTile("Bank", Money.format(totals.bank, cur), Icons.Filled.AccountBalance, Modifier.weight(1f), Brand.accent2)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Outstanding", Money.format(totals.outstanding, cur), Icons.Filled.Warning, Modifier.weight(1f), Brand.amber)
                    StatTile("Expenses", Money.format(totals.expenses, cur), Icons.Filled.TrendingDown, Modifier.weight(1f), Brand.danger)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Gross profit", Money.format(grossProfit, cur), Icons.Filled.TrendingUp, Modifier.weight(1f), Brand.accent, "after COGS")
                    StatTile("Net profit", Money.format(netProfit, cur), Icons.Filled.Savings, Modifier.weight(1f), if (netProfit >= 0) Brand.accent else Brand.danger, "revenue − COGS − expenses")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Services", totals.servicesQty.toString(), Icons.Filled.Description, Modifier.weight(1f), Brand.accent2)
                    StatTile("Products", totals.productsQty.toString(), Icons.Filled.Inventory, Modifier.weight(1f), Brand.amber)
                }
            }
        }

        // Quick actions
        item {
            SectionHeader("Quick actions")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickAction(Icons.Filled.Add, "New sale", Brand.accent, Modifier.weight(1f)) { onNavigate("sales/new") }
                    QuickAction(Icons.Filled.PersonAdd, "Customer", Brand.accent2, Modifier.weight(1f)) { onNavigate("customers/new") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickAction(Icons.Filled.Payments, "Expense", Brand.amber, Modifier.weight(1f)) { onNavigate("expenses") }
                    QuickAction(Icons.Filled.Inventory, "Stock", Brand.violet, Modifier.weight(1f)) { onNavigate("inventory") }
                }
                QuickAction(Icons.Filled.Refresh, "Sync now", Brand.muted, Modifier.fillMaxWidth()) { vm.syncNow() }
            }
        }

        // Daily chart
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader("Daily sales", range.label)
                BarChart(series.map { BarPoint(it.day.drop(5), it.revenue / 100.0) }, height = 150.dp, color = Brand.accent)
            }
        }

        // Payment breakdown
        if (paymentTotal > 0) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionHeader("Payment methods", Money.format(paymentTotal, cur))
                    ShareBar("Cash", totals.cash, paymentTotal, Brand.accent)
                    ShareBar("Card", totals.card, paymentTotal, Brand.accent2)
                    ShareBar("Digital", totals.digital, paymentTotal, Brand.violet)
                    ShareBar("Bank transfer", totals.bank, paymentTotal, Brand.accent2)
                    ShareBar("Other", totals.other, paymentTotal, Brand.muted)
                }
            }
        }

        // Profit split
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader("Profit", range.label)
                ShareBar("Cost of goods sold", totals.cogs, totals.sales.coerceAtLeast(1), Brand.amber)
                ShareBar("Operating expenses", totals.expenses, (totals.sales - totals.cogs).coerceAtLeast(1), Brand.danger)
                ShareBar("Net profit", netProfit.coerceAtLeast(0), totals.sales.coerceAtLeast(1), Brand.accent)
            }
        }

        // Low stock
        if (lowStock.isNotEmpty()) {
            item {
                SectionHeader("Low stock", action = { Pressable(Modifier, CircleShape, onClick = { onNavigate("inventory") }) { Text("View all", style = MaterialTheme.typography.labelSmall, color = Brand.accent) } })
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    lowStock.take(5).forEach { product ->
                        GlassCard(Modifier.fillMaxWidth(), padding = 12.dp, onClick = { onNavigate("inventory") }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Brand.amber.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.Warning, null, tint = Brand.amber, modifier = Modifier.size(17.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(product.name, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Threshold ${product.lowStockThreshold}", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                                }
                                Text("${product.stockQty} left", style = MaterialTheme.typography.titleSmall, color = if (product.stockQty <= 0) Brand.danger else Brand.amber)
                            }
                        }
                    }
                }
            }
        }

        // Recent sales
        item {
            SectionHeader("Recent sales", action = { Pressable(Modifier, CircleShape, onClick = { onNavigate("sales") }) { Text("See all", style = MaterialTheme.typography.labelSmall, color = Brand.accent) } })
            if (recentSales.isEmpty()) EmptyState("No sales yet. Record your first sale.", Icons.Filled.PointOfSale, "New sale") { onNavigate("sales/new") }
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { recentSales.take(6).forEach { row -> SaleListItem(row.sale, cur, onClick = { onNavigate("sales/detail/${row.sale.id}") }) } }
        }

        // Employee activity (owner-visible permissions)
        if (profile.isOwner && employeeActivity.isNotEmpty()) {
            item {
                SectionHeader("Employee activity", range.label)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    employeeActivity.take(6).forEach { e ->
                        GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(30.dp).clip(CircleShape).background(Brand.panelStrong), contentAlignment = Alignment.Center) {
                                    Text(e.name.initials(), style = MaterialTheme.typography.labelSmall, color = Brand.accent)
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(e.name, style = MaterialTheme.typography.titleSmall, color = Brand.text)
                                    Text("${e.salesCount} ${e.salesCount.plural("sale")}", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                                }
                                Text(Money.format(e.total, cur), style = MaterialTheme.typography.titleSmall, color = Brand.text)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QuickAction(icon: ImageVector, label: String, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Pressable(modifier, RoundedCornerShape(18.dp), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().background(Brand.panelStrong).borderGlass().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = Brand.text)
        }
    }
}

fun Modifier.borderGlass(): Modifier = this

@Composable
fun SaleListItem(sale: com.puncturepro.data.local.SaleEntity, currency: String, onClick: () -> Unit, showCustomer: Boolean = true) {
    val statusColor = salesStatusColor(sale.status)
    GlassCard(Modifier.fillMaxWidth(), padding = 13.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(sale.displayNo, style = MaterialTheme.typography.titleSmall, color = Brand.text, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    if (sale.syncState != com.puncturepro.data.local.SyncState.SYNCED) StatusChip(if (sale.syncState == com.puncturepro.data.local.SyncState.FAILED) "!" else "…", Brand.amber)
                }
                val createdMs = sale.createdAtMs
                val subtitle = listOfNotNull(
                    if (showCustomer) sale.customerName ?: "Walk-in" else null,
                    if (createdMs > 0) Dates.shortDate(createdMs) + " " + Dates.time(createdMs) else null,
                ).joinToString(" · ")
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Brand.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Money.format(sale.total, currency), style = MaterialTheme.typography.titleSmall, color = Brand.text)
                Spacer(Modifier.height(4.dp))
                StatusChip(sale.status, statusColor)
            }
        }
    }
}
