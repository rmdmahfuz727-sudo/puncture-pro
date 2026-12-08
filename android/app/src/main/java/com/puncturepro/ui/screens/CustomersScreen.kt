package com.puncturepro.ui.screens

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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Dates
import com.puncturepro.core.Money
import com.puncturepro.core.initials
import com.puncturepro.core.plural
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.CustomerEntity
import com.puncturepro.data.local.CustomerWithStats
import com.puncturepro.data.local.Methods
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.EmptyState
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.StatTile
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.salesStatusColor
import com.puncturepro.ui.theme.Brand

@Composable
fun CustomersScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity, onNavigate: (String) -> Unit, onAdd: () -> Unit = {}) {
    var query by rememberSaveable { mutableStateOf("") }
    val cur = business.currency
    val canManage = profile.isOwner || profile.canManageCustomers

    val customersFlow = remember(business.id, query) { vm.customers(business.id, query) }
    val customers by customersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val totalOutstanding = customers.sumOf { it.outstanding }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().systemBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Customers", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
                Text("Vehicles, history, ledgers and debts.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                Spacer(Modifier.height(10.dp))
                GlassField(query, { query = it }, "Search name, phone, vehicle…")
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Customers", customers.size.toString(), Icons.Filled.People, Modifier.weight(1f))
                    StatTile("Outstanding", Money.format(totalOutstanding, cur), Icons.Filled.Receipt, Modifier.weight(1f), Brand.amber)
                }
            }
            if (customers.isEmpty()) {
                item { EmptyState(if (query.isBlank()) "No customers yet." else "No matches.", Icons.Filled.People, if (canManage) "Add customer" else null) { onAdd() } }
            } else {
                items(customers, key = { it.customer.id }) { stats ->
                    CustomerRow(stats, cur, onClick = { onNavigate("customers/detail/${stats.customer.id}") })
                }
            }
        }
        if (canManage) {
            FloatingActionButton(
                onClick = onAdd,
                modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp).padding(bottom = 84.dp),
                containerColor = Brand.accent,
                contentColor = Brand.onAccent,
            ) { Icon(Icons.Filled.Add, null) }
        }
    }
}

@Composable
private fun CustomerRow(stats: CustomerWithStats, currency: String, onClick: () -> Unit) {
    val c = stats.customer
    GlassCard(Modifier.fillMaxWidth(), padding = 13.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(Brand.accentSoft),
                contentAlignment = Alignment.Center,
            ) { Text(c.name.initials(), style = MaterialTheme.typography.titleSmall, color = Brand.accent) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(c.name, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = listOfNotNull(
                    c.phone,
                    c.vehicleType,
                    c.vehiclePlate,
                    if (stats.visits > 0) "${stats.visits} ${stats.visits.plural("visit")}" else null,
                ).joinToString(" · ").ifBlank { "No history" }
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Brand.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (stats.lastVisitMs != null && stats.lastVisitMs!! > 0) {
                    Text("Last visit ${Dates.shortDate(stats.lastVisitMs!!)}", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Money.format(stats.outstanding, currency), style = MaterialTheme.typography.titleSmall, color = if (stats.outstanding > 0) Brand.amber else Brand.muted)
                Spacer(Modifier.height(4.dp))
                StatusChip(if (stats.outstanding > 0) "owing" else "clear", if (stats.outstanding > 0) Brand.amber else Brand.accent)
            }
        }
    }
}

@Composable
fun CustomerEditorScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity, onDone: () -> Unit, onCancel: () -> Unit) {
    SaveCustomerForm(vm, business, customer = null, onSaved = { onDone() }, onCancel = onCancel)
}

@Composable
fun SaveCustomerForm(vm: AppViewModel, business: BusinessEntity, customer: CustomerEntity?, onSaved: (String) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(customer?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(customer?.phone ?: "") }
    var vehicleType by rememberSaveable { mutableStateOf(customer?.vehicleType ?: "") }
    var vehiclePlate by rememberSaveable { mutableStateOf(customer?.vehiclePlate ?: "") }
    var notes by rememberSaveable { mutableStateOf(customer?.notes ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (customer == null) "New customer" else "Edit customer", style = MaterialTheme.typography.headlineMedium, color = Brand.text, modifier = Modifier.weight(1f))
            IconButton(onClick = onCancel) { Icon(Icons.Filled.Edit, null, tint = Brand.muted) }
        }
        Spacer(Modifier.height(16.dp))
        GlassField(name, { name = it }, "Name", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassField(phone, { phone = it }, "Phone", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassField(vehicleType, { vehicleType = it }, "Vehicle type", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassField(vehiclePlate, { vehiclePlate = it }, "Vehicle plate", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassField(notes, { notes = it }, "Notes", modifier = Modifier.fillMaxWidth(), singleLine = false)
        error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Brand.danger, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(16.dp))
        androidx.compose.material3.Button(
            onClick = {
                if (name.isBlank()) error = "Name is required." else {
                    vm.saveCustomer(
                        (customer ?: CustomerEntity(id = "", businessId = business.id, name = name)).copy(
                            name = name.trim(),
                            phone = phone.ifBlank { null },
                            vehicleType = vehicleType.ifBlank { null },
                            vehiclePlate = vehiclePlate.ifBlank { null },
                            notes = notes.ifBlank { null },
                        ),
                        onSaved = { id -> onSaved(id) },
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Save customer") }
    }
}

@Composable
fun CustomerDetailScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity, customerId: String, onNavigate: (String) -> Unit, onBack: () -> Unit) {
    val cur = business.currency
    val customer by vm.customer(customerId).collectAsStateWithLifecycle(initialValue = null)
    val sales by vm.customerSales(customerId).collectAsStateWithLifecycle(initialValue = emptyList())
    val payments by vm.customerPayments(customerId).collectAsStateWithLifecycle(initialValue = emptyList())
    val balance by vm.customerBalance(customerId).collectAsStateWithLifecycle(initialValue = 0)
    var editing by rememberSaveable { mutableStateOf(false) }
    var showPayments by rememberSaveable { mutableStateOf(true) }

    val c = customer
    if (c == null) { EmptyState("Customer not found."); return }
    if (editing) { SaveCustomerForm(vm, business, c, onSaved = { editing = false }, onCancel = { editing = false }); return }

    val liveSales = sales.filter { !it.sale.isVoid }
    val totalSpent = liveSales.sumOf { it.sale.total }

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, null, tint = Brand.text) }
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.headlineSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(c.phone, c.vehicleType, c.vehiclePlate).joinToString(" · ").ifBlank { "No contact info" },
                        style = MaterialTheme.typography.bodySmall,
                        color = Brand.muted,
                    )
                }
                if (profile.isOwner || profile.canManageCustomers) IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, null, tint = Brand.accent) }
                if (c.phone != null) Icon(Icons.Filled.Call, null, tint = Brand.accent)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Outstanding", Money.format(balance, cur), Icons.Filled.Receipt, Modifier.weight(1f), if (balance > 0) Brand.amber else Brand.accent)
                StatTile("Total spent", Money.format(totalSpent, cur), Icons.Filled.Receipt, Modifier.weight(1f))
            }
        }
        if (c.notes != null) item { GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) { Text("Notes", style = MaterialTheme.typography.labelMedium, color = Brand.muted); Spacer(Modifier.height(4.dp)); Text(c.notes!!, style = MaterialTheme.typography.bodySmall, color = Brand.text) } }

        if (balance > 0) {
            item {
                GlassCard(Modifier.fillMaxWidth(), accented = true, padding = 13.dp) {
                    Text("Collect payment", style = MaterialTheme.typography.titleSmall, color = Brand.text)
                    Spacer(Modifier.height(4.dp))
                    Text("This customer owes ${Money.format(balance, cur)}.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.material3.Button(
                        onClick = {
                            val firstOutstanding = sales.firstOrNull { it.sale.balance > 0 && !it.sale.isVoid }
                            if (firstOutstanding != null) onNavigate("sales/detail/${firstOutstanding.sale.id}")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open first unpaid sale") }
                }
            }
        }

        item { SectionHeader("Sales", "${liveSales.size} transactions") }
        if (liveSales.isEmpty()) item { EmptyState("No sales yet.") }
        else items(liveSales.take(50), key = { it.sale.id }) { row ->
            SaleListItem(row.sale, cur, onClick = { onNavigate("sales/detail/${row.sale.id}") }, showCustomer = false)
        }

        item {
            SectionHeader("Payments ledger", if (showPayments) "all" else "hidden", action = {
                Chip(if (showPayments) "Hide" else "Show", false) { showPayments = !showPayments }
            })
        }
        if (showPayments) {
            val livePayments = payments.filter { !it.voided }
            if (livePayments.isEmpty()) item { EmptyState("No payments yet.") }
            else items(livePayments.take(60), key = { it.id }) { payment ->
                GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Money.format(payment.amount, cur), style = MaterialTheme.typography.titleSmall, color = Brand.accent)
                            Text(
                                listOf(Methods.label(payment.method), payment.createdAtMs.takeIf { it > 0 }?.let { Dates.shortDate(it) } ?: "").filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = Brand.muted,
                            )
                        }
                        StatusChip(Methods.label(payment.method), Brand.accent2)
                    }
                }
            }
            val voided = payments.filter { it.voided }
            if (voided.isNotEmpty()) item { Text("${voided.size} voided payment(s) in history.", style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
        }
    }
}
