package com.puncturepro.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Dates
import com.puncturepro.core.Money
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ExpenseCategories
import com.puncturepro.data.local.ExpenseEntity
import com.puncturepro.data.local.Methods
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.Roles
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.EmptyState
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.StatTile
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.export.Csv
import com.puncturepro.ui.theme.Brand
import kotlinx.coroutines.launch
import java.time.LocalDate

private val expenseCategoriesForAdd = ExpenseCategories.all - "inventory_purchase"

@Composable
fun ExpensesScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity) {
    val cur = business.currency
    val canRecord = profile.isOwner || profile.canRecordExpense
    val isOwner = profile.role == Roles.OWNER
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var rangeName by rememberSaveable { mutableStateOf("Month") }
    var categoryFilter by rememberSaveable { mutableStateOf("all") }
    var voidTarget by remember { mutableStateOf<String?>(null) }

    val (fromMs, toMs) = when (rangeName) {
        "Today" -> com.puncturepro.ui.todayRange()
        "Week" -> com.puncturepro.ui.weekRange()
        "Month" -> com.puncturepro.ui.monthRange()
        "30 days" -> com.puncturepro.ui.last30Range()
        else -> com.puncturepro.ui.allRange()
    }

    val flow = remember(business.id, fromMs, toMs) { vm.expenses(business.id, fromMs, toMs) }
    val expenses by flow.collectAsStateWithLifecycle(initialValue = emptyList())

    val shown = expenses.filter { row -> categoryFilter == "all" || row.expense.category == categoryFilter }
    val operating = shown.filter { !it.expense.voided && !it.expense.capitalized }
    val totalOperating = operating.sumOf { it.expense.amount }
    val byCategory = operating.groupBy { it.expense.category }.mapValues { e -> e.value.sumOf { it.expense.amount } }.entries.sortedByDescending { it.value }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val rows = shown.map { row ->
                val e = row.expense
                listOf(
                    e.expenseDate ?: "",
                    ExpenseCategories.label(e.category),
                    if (e.capitalized) "capitalized" else "operating",
                    if (e.voided) "void" else "active",
                    e.amount.let { Money.decimal(it).toPlainString() },
                    e.description,
                    Methods.label(e.method),
                    row.employeeName ?: "",
                )
            }
            val bytes = Csv.render(listOf("Date", "Category", "Type", "Status", "Amount", "Description", "Method", "Employee"), rows)
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().systemBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Expenses", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
                        Text("Shop costs, with a full paper trail.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                    }
                    IconButton(onClick = { csvLauncher.launch("expenses-${LocalDate.now()}.csv") }) { Icon(Icons.Filled.FileDownload, null, tint = Brand.accent) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Today", "Week", "Month", "30 days", "All").forEach { label ->
                        Chip(label, rangeName == label) { rangeName = label }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Operating", Money.format(totalOperating, cur), Icons.Filled.Payments, Modifier.weight(1f), Brand.danger)
                    StatTile("Stock buy", Money.format(shown.filter { it.expense.capitalized && !it.expense.voided }.sumOf { it.expense.amount }, cur), Icons.Filled.Inventory, Modifier.weight(1f), Brand.amber)
                }
            }
            if (byCategory.isNotEmpty()) {
                item {
                    GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
                        SectionHeader("By category", rangeName)
                        val maxV = byCategory.first().value
                        byCategory.take(8).forEach { (category, amount) ->
                            com.puncturepro.ui.ShareBar(ExpenseCategories.label(category), amount, maxV, Brand.danger)
                        }
                    }
                }
            }
            item {
                val cats = listOf("all") + expenseCategoriesForAdd + listOf("inventory_purchase")
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(cats.size) { i ->
                        val c = cats[i]
                        Chip(if (c == "all") "All categories" else ExpenseCategories.label(c), categoryFilter == c) { categoryFilter = c }
                    }
                }
            }
            if (showAdd) item { AddExpenseCard(vm, business, onDone = { showAdd = false }) }
            if (shown.isEmpty()) item { EmptyState("No expenses in this period.", Icons.Filled.Payments, if (canRecord) "Add expense" else null) { showAdd = true } }
            else items(shown, key = { it.expense.id }) { row ->
                val e: ExpenseEntity = row.expense
                val typeColor = if (e.capitalized) Brand.amber else Brand.danger
                GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(typeColor.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                            Icon(if (e.capitalized) Icons.Filled.Inventory else Icons.Filled.Payments, null, tint = typeColor, modifier = Modifier.size(17.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ExpenseCategories.label(e.category), style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val whenMs = e.expenseDateMs.takeIf { it > 0 }
                            Text(
                                listOfNotNull(whenMs?.let { Dates.shortDate(it) } ?: e.expenseDate, e.description.ifBlank { null }, Methods.label(e.method)).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = Brand.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (e.capitalized) StatusChip("capitalized (not expense)", Brand.amber)
                                if (e.voided) StatusChip("void", Brand.danger)
                                row.employeeName?.let { StatusChip(it, Brand.accent2) }
                                if (e.syncState != com.puncturepro.data.local.SyncState.SYNCED) StatusChip("pending", Brand.amber)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Money.format(e.amount, cur), style = MaterialTheme.typography.titleSmall, color = if (e.voided) Brand.muted else Brand.text)
                            if (isOwner && !e.voided && !e.capitalized) {
                                IconButton(onClick = { voidTarget = e.id }, modifier = Modifier.size(30.dp)) { Icon(Icons.Filled.Block, null, tint = Brand.danger, modifier = Modifier.size(15.dp)) }
                            }
                        }
                    }
                }
            }
        }
        if (canRecord) {
            FloatingActionButton(
                onClick = { showAdd = !showAdd },
                modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp).padding(bottom = 84.dp),
                containerColor = Brand.accent,
                contentColor = Brand.onAccent,
            ) { Icon(Icons.Filled.Add, null) }
        }
    }

    val id = voidTarget
    if (id != null) {
        ReasonDialog(title = "Void expense", confirmLabel = "Void expense", onDismiss = { voidTarget = null }) { reason ->
            vm.voidExpense(id, reason)
            voidTarget = null
        }
    }
}

@Composable
private fun AddExpenseCard(vm: AppViewModel, business: BusinessEntity, onDone: () -> Unit) {
    val cur = business.currency
    var category by rememberSaveable { mutableStateOf(expenseCategoriesForAdd.firstOrNull() ?: "other") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf("cash") }
    var dateMs by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var error by remember { mutableStateOf<String?>(null) }

    GlassCard(Modifier.fillMaxWidth(), accented = true, padding = 14.dp) {
        SectionHeader("Add expense", cur)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { GlassField(amountText, { amountText = it; error = null }, "Amount", modifier = Modifier.fillMaxWidth()) }
            Box(Modifier.weight(1f).height(56.dp).padding(top = 8.dp)) { Text(ExpenseCategories.label(category), style = MaterialTheme.typography.bodySmall, color = Brand.text) }
        }
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(expenseCategoriesForAdd.size) { i ->
                val c = expenseCategoriesForAdd[i]
                Chip(ExpenseCategories.label(c), category == c) { category = c }
            }
        }
        Spacer(Modifier.height(8.dp))
        GlassField(description, { description = it }, "Description", modifier = Modifier.fillMaxWidth(), singleLine = false)
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(Methods.all.size) { i -> val m = Methods.all[i]; Chip(Methods.label(m), method == m) { method = m } }
        }
        error?.let { Spacer(Modifier.height(6.dp)); Text(it, color = Brand.danger, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDone, modifier = Modifier.weight(1f)) { Text("Cancel") }
            Button(
                onClick = {
                    val amount = Money.toMinor(amountText)
                    when {
                        amount == null || amount <= 0 -> error = "Enter an amount."
                        else -> {
                            vm.createExpense(category, amount, description, method, dateMs)
                            amountText = ""; description = ""; onDone()
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text("Save") }
        }
    }
}
