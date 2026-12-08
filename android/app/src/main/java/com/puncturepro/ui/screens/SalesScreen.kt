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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Dates
import com.puncturepro.core.Money
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.SaleStatus
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.EmptyState
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.Pressable
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.allRange
import com.puncturepro.ui.last30Range
import com.puncturepro.ui.monthRange
import com.puncturepro.ui.salesStatusColor
import com.puncturepro.ui.theme.Brand
import com.puncturepro.ui.todayRange
import com.puncturepro.ui.weekRange

@Composable
fun SalesScreen(vm: AppViewModel, business: BusinessEntity, onNavigate: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var statusFilter by rememberSaveable { mutableStateOf("all") }
    var rangeName by rememberSaveable { mutableStateOf("All") }
    val cur = business.currency

    val (fromMs, toMs) = when (rangeName) {
        "Today" -> todayRange()
        "Week" -> weekRange()
        "Month" -> monthRange()
        "30 days" -> last30Range()
        else -> allRange()
    }

    val salesFlow = remember(business.id, query, fromMs, toMs) { vm.sales(business.id, query, fromMs, toMs) }
    val sales by salesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val outstanding by vm.outstanding(business.id).collectAsStateWithLifecycle(initialValue = 0)

    val filtered = remember(sales, statusFilter) {
        when (statusFilter) {
            "all" -> sales
            "outstanding" -> sales.filter { it.sale.balance > 0 && !it.sale.isVoid }
            else -> sales.filter { it.sale.status == statusFilter || (statusFilter == "void" && it.sale.isVoid) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().systemBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Sales", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
                Text("Every sale, receipt and debt.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                Spacer(Modifier.height(10.dp))
                GlassField(query, { query = it }, "Search receipt, customer, vehicle…")
                Spacer(Modifier.height(8.dp))
            }
            item {
                GlassCard(Modifier.fillMaxWidth(), padding = 12.dp, accented = outstanding > 0, onClick = { statusFilter = "outstanding" }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Outstanding customer debts", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                        Text(Money.format(outstanding, cur), style = MaterialTheme.typography.titleMedium, color = if (outstanding > 0) Brand.amber else Brand.accent)
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val statuses = listOf("all" to "All", "unpaid" to "Unpaid", "partial" to "Partial", "paid" to "Paid", "outstanding" to "Outstanding", "void" to "Voided")
                    items(statuses.size) { i ->
                        val (key, label) = statuses[i]
                        Chip(label, statusFilter == key) { statusFilter = key }
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Today", "Week", "Month", "30 days").forEach { label ->
                        item { Chip(label, rangeName == label) { rangeName = label } }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item { EmptyState("No sales match.", Icons.Filled.Receipt, "New sale") { onNavigate("sales/new") } }
            } else {
                items(filtered, key = { it.sale.id }) { row ->
                    SaleListItem(row.sale, cur, onClick = { onNavigate("sales/detail/${row.sale.id}") })
                }
            }
        }
        FloatingActionButton(
            onClick = { onNavigate("sales/new") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp).padding(bottom = 84.dp),
            containerColor = Brand.accent,
            contentColor = Brand.onAccent,
        ) { Icon(Icons.Filled.Add, null) }
    }
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Pressable(Modifier, CircleShape, onClick = onClick) {
        Box(
            Modifier.clip(CircleShape).background(if (selected) Brand.accent else Brand.panelStrong).padding(horizontal = 13.dp, vertical = 7.dp),
        ) { Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) Brand.onAccent else Brand.muted) }
    }
}
