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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Money
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.CustomerEntity
import com.puncturepro.data.local.Methods
import com.puncturepro.data.local.ProductEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.ServiceEntity
import com.puncturepro.data.repository.CartLine
import com.puncturepro.data.repository.NewSale
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.Pressable
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.theme.Brand
import kotlin.math.roundToInt

@Composable
fun SaleComposerScreen(
    vm: AppViewModel,
    business: BusinessEntity,
    profile: ProfileEntity,
    onDone: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val cur = business.currency
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("service") }
    val servicePicks = remember { mutableStateMapOf<String, Int>() }
    val productPicks = remember { mutableStateMapOf<String, Int>() }

    val services by vm.services(business.id, activeOnly = true).collectAsStateWithLifecycle(initialValue = emptyList())
    val products by vm.products(business.id, activeOnly = true).collectAsStateWithLifecycle(initialValue = emptyList())
    val customers by vm.customers(business.id).collectAsStateWithLifecycle(initialValue = emptyList())

    var customerId by remember { mutableStateOf<String?>(null) }
    var customerName by rememberSaveable { mutableStateOf("") }
    var vehicleType by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var discountText by rememberSaveable { mutableStateOf("") }
    var paidText by rememberSaveable { mutableStateOf("") }
    var paymentMethod by rememberSaveable { mutableStateOf("cash") }
    var paidChip by rememberSaveable { mutableStateOf("full") }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val lines = remember(servicePicks.toMap(), productPicks.toMap(), services, products) {
        buildList {
            servicePicks.forEach { (id, qty) ->
                if (qty > 0) services.firstOrNull { it.id == id }?.let { s ->
                    add(CartLine("service", s.id, s.name, qty, s.price))
                }
            }
            productPicks.forEach { (id, qty) ->
                if (qty > 0) products.firstOrNull { it.id == id }?.let { p ->
                    add(CartLine("product", p.id, p.name, qty, p.sellPrice, p.costPrice))
                }
            }
        }
    }

    val subtotal = lines.sumOf { it.unitPrice * it.qty }
    val discount = Money.toMinor(discountText)?.coerceIn(0, subtotal) ?: 0
    val total = subtotal - discount
    val paid = when (paidChip) {
        "full" -> total
        "none" -> 0
        else -> (Money.toMinor(paidText) ?: 0).coerceIn(0, total)
    }
    val balance = total - paid

    val discountPct = if (subtotal > 0) (discount * 100.0 / subtotal) else 0.0
    val discountBlocked = discount > 0 && profile.role != "owner" &&
        (!profile.canApplyDiscount || discountPct.roundToInt() > profile.maxDiscountPercent)

    val insufficient = productPicks.entries.firstNotNullOfOrNull { entry ->
        val p = products.firstOrNull { it.id == entry.key }
        if (p != null && entry.value > p.stockQty) p else null
    }

    val selectedCustomer = customers.firstOrNull { it.customer.id == customerId }?.customer

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, null, tint = Brand.text) }
            Text("New sale", style = MaterialTheme.typography.titleLarge, color = Brand.text, modifier = Modifier.weight(1f))
            if (saving) Box(Modifier.size(24.dp)) { com.puncturepro.ui.LoadingScreen("") } 
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                GlassField(query, { query = it }, "Search services & products", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Services", kind == "service") { kind = "service" }
                    Chip("Products", kind == "product") { kind = "product" }
                }
            }

            if (kind == "service") {
                val shown = services.filter { query.isBlank() || it.name.contains(query, true) }
                if (shown.isEmpty()) item { com.puncturepro.ui.EmptyState("No services match.") }
                items(shown, key = { "s" + it.id }) { service ->
                    CatalogRow(
                        title = service.name,
                        subtitle = service.category,
                        price = service.price,
                        currency = cur,
                        qty = servicePicks[service.id] ?: 0,
                        onQty = { q -> if (q <= 0) servicePicks.remove(service.id) else servicePicks[service.id] = q },
                        stock = null,
                    )
                }
            } else {
                val shown = products.filter {
                    query.isBlank() || it.name.contains(query, true) || (it.sku?.contains(query, true) == true)
                }
                if (shown.isEmpty()) item { com.puncturepro.ui.EmptyState("No products match.") }
                items(shown, key = { "p" + it.id }) { product ->
                    CatalogRow(
                        title = product.name,
                        subtitle = listOfNotNull(product.sku, product.unit).joinToString(" · "),
                        price = product.sellPrice,
                        currency = cur,
                        qty = productPicks[product.id] ?: 0,
                        onQty = { q -> if (q <= 0) productPicks.remove(product.id) else productPicks[product.id] = q },
                        stock = product.stockQty,
                    )
                }
            }
        }

        // ------------------------------- checkout panel -----------------------
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Brand.inkSoft).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (lines.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    lines.forEach { line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${line.qty}× ${line.name}", style = MaterialTheme.typography.bodySmall, color = Brand.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(Money.format(line.lineTotal, cur), style = MaterialTheme.typography.bodySmall, color = Brand.text)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Pressable(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), onClick = { showCustomerPicker = true }) {
                        Row(Modifier.fillMaxWidth().background(Brand.panelStrong).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (selectedCustomer != null) Icons.Filled.CheckCircle else Icons.Filled.PersonAdd, null, tint = Brand.accent, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                selectedCustomer?.name ?: if (customerName.isNotBlank()) customerName else "Walk-in customer",
                                style = MaterialTheme.typography.bodySmall,
                                color = Brand.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    GlassField(vehicleType, { vehicleType = it }, "Vehicle / tyre", modifier = Modifier.fillMaxWidth())
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { GlassField(discountText, { discountText = it }, "Discount", modifier = Modifier.fillMaxWidth()) }
                Box(Modifier.weight(1f)) {
                    GlassField(
                        if (paidChip == "partial") paidText else Money.format(paid, cur, withSymbol = false),
                        { paidText = it; paidChip = "partial" },
                        "Amount paid",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Methods.all.size) { i ->
                    val m = Methods.all[i]
                    Chip(Methods.label(m), paymentMethod == m) { paymentMethod = m }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Paid in full", paidChip == "full") { paidChip = "full" }
                Chip("Part payment", paidChip == "partial") { paidChip = "partial"; if (paidText.isBlank()) paidText = Money.format(total / 2, cur, withSymbol = false) }
                Chip("Pay later", paidChip == "none") { paidChip = "none" }
            }

            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Brand.panel).padding(12.dp)) {
                TotalRow("Subtotal", Money.format(subtotal, cur), Brand.muted)
                if (discount > 0) TotalRow("Discount", "− " + Money.format(discount, cur), Brand.amber)
                TotalRow("Total", Money.format(total, cur), Brand.text, bold = true)
                TotalRow("Paid", Money.format(paid, cur), Brand.accent)
                TotalRow("Balance", Money.format(balance, cur), if (balance > 0) Brand.amber else Brand.accent)
            }

            when {
                insufficient != null -> Text("Not enough stock for ${insufficient.name}.", color = Brand.danger, style = MaterialTheme.typography.bodySmall)
                discountBlocked -> Text(
                    if (!profile.canApplyDiscount) "You are not allowed to give discounts." else "The maximum discount you can give is ${profile.maxDiscountPercent}%.",
                    color = Brand.danger, style = MaterialTheme.typography.bodySmall,
                )
                error != null -> Text(error ?: "", color = Brand.danger, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    error = null
                    when {
                        lines.isEmpty() -> error = "Add at least one service or product."
                        subtotal <= 0 -> error = "The sale total must be greater than zero."
                        discount > subtotal -> error = "Discount is larger than the subtotal."
                        insufficient != null -> error = "Not enough stock."
                        discountBlocked -> error = "Discount not permitted."
                        paid > total -> error = "Amount paid is more than the total."
                        else -> {
                            saving = true
                            vm.createSale(
                                NewSale(
                                    lines = lines,
                                    customerId = customerId,
                                    customerName = selectedCustomer?.name ?: customerName.ifBlank { null },
                                    vehicleType = vehicleType.ifBlank { null },
                                    discount = discount,
                                    paymentMethod = paymentMethod,
                                    amountPaid = paid,
                                    note = note.ifBlank { null },
                                ),
                                onCreated = { id ->
                                    saving = false
                                    onDone(id)
                                },
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(18.dp),
                enabled = !saving && lines.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = Brand.accent, contentColor = Brand.onAccent),
            ) {
                Text("Complete sale · ${Money.format(total, cur)}", style = MaterialTheme.typography.titleSmall)
            }
            Text(
                "Sales are saved on this device and synced to the shop when online.",
                style = MaterialTheme.typography.labelSmall,
                color = Brand.muted,
            )
        }
    }

    if (showCustomerPicker) {
        CustomerPicker(
            customers = customers,
            onDismiss = { showCustomerPicker = false },
            onSelect = { customer ->
                customerId = customer?.id
                customerName = customer?.name ?: ""
                showCustomerPicker = false
            },
            onCreate = { name, phone ->
                vm.saveCustomer(
                    CustomerEntity(id = "", businessId = business.id, name = name, phone = phone),
                ) { id -> customerId = id; customerName = name }
                showCustomerPicker = false
            },
            onWalkIn = { customerId = null; customerName = ""; showCustomerPicker = false },
        )
    }
}

@Composable
private fun TotalRow(label: String, value: String, color: Color, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        Text(value, style = MaterialTheme.typography.bodySmall, color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun CatalogRow(
    title: String,
    subtitle: String,
    price: Long,
    currency: String,
    qty: Int,
    onQty: (Int) -> Unit,
    stock: Int?,
) {
    GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Brand.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (stock != null) {
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (stock <= 0) Icon(Icons.Filled.Warning, null, tint = Brand.danger, modifier = Modifier.size(11.dp))
                        Text(
                            if (stock <= 0) "Out of stock" else "$stock in stock",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (stock <= 3) Brand.amber else Brand.muted,
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Money.format(price, currency), style = MaterialTheme.typography.titleSmall, color = Brand.text)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepperButton(Icons.Filled.Remove) { onQty(qty - 1) }
                    Text(qty.toString(), style = MaterialTheme.typography.titleSmall, color = Brand.text, modifier = Modifier.padding(horizontal = 10.dp))
                    StepperButton(Icons.Filled.Add, enabled = stock == null || qty < stock) { onQty(qty + 1) }
                }
            }
        }
    }
}

@Composable
private fun StepperButton(icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(if (enabled) Brand.panelStrong else Brand.panel),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(30.dp)) {
            Icon(icon, null, tint = if (enabled) Brand.text else Brand.muted, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun CustomerPicker(
    customers: List<com.puncturepro.data.local.CustomerWithStats>,
    onDismiss: () -> Unit,
    onSelect: (CustomerEntity?) -> Unit,
    onCreate: (String, String?) -> Unit,
    onWalkIn: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customer", color = Brand.text) },
        containerColor = Brand.inkSoft,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!creating) {
                    GlassField(search, { search = it }, "Search customers")
                    Column(Modifier.height(240.dp)) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            item {
                                Pressable(Modifier.fillMaxWidth(), RoundedCornerShape(12.dp), onClick = onWalkIn) {
                                    Box(Modifier.fillMaxWidth().padding(10.dp)) { Text("Walk-in customer", color = Brand.text, style = MaterialTheme.typography.bodySmall) }
                                }
                            }
                            val shown = customers.filter { c ->
                                search.isBlank() || c.customer.name.contains(search, true) || (c.customer.phone?.contains(search) == true)
                            }
                            items(shown, key = { it.customer.id }) { c ->
                                Pressable(Modifier.fillMaxWidth(), RoundedCornerShape(12.dp), onClick = { onSelect(c.customer) }) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                        Text(c.customer.name, color = Brand.text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (c.customer.phone != null) Text(c.customer.phone!!, color = Brand.muted, style = MaterialTheme.typography.labelSmall)
                                        if (c.outstanding > 0) Text("Owed " + com.puncturepro.core.Money.format(c.outstanding), color = Brand.amber, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text("Add new customer") }
                } else {
                    GlassField(name, { name = it }, "Name")
                    GlassField(phone, { phone = it }, "Phone")
                    Button(
                        onClick = { if (name.isNotBlank()) onCreate(name, phone.ifBlank { null }) },
                        enabled = name.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Add & select") }
                    OutlinedButton(onClick = { creating = false }, modifier = Modifier.fillMaxWidth()) { Text("Back") }
                }
            }
        },
        confirmButton = {},
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Close") } },
    )
}
