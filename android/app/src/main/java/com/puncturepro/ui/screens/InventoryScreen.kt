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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Ids
import com.puncturepro.core.Money
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProductEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.ServiceEntity
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.EmptyState
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.theme.Brand

private val productCategories = listOf("tyres", "tubes", "oil", "battery", "spare_part", "accessory", "fluid", "other")
private val serviceCategories = listOf("repair", "flat_tyre", "tyre_change", "wheel_align", "balancing", "brake", "oil_change", "diagnostic", "other")

@Composable
fun InventoryScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity, onEditProduct: (String) -> Unit, onAddProduct: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var lowOnly by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf("products") }
    val cur = business.currency
    val canManage = profile.isOwner || profile.canManageInventory

    val productsFlow = remember(business.id) { vm.products(business.id) }
    val products by productsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val servicesFlow = remember(business.id) { vm.services(business.id) }
    val services by servicesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val shown = products.filter { p ->
        (!lowOnly || p.isLowStock) && (query.isBlank() || p.name.contains(query, true) || (p.sku?.contains(query, true) == true) || p.category.contains(query, true))
    }.sortedWith(compareByDescending<ProductEntity> { it.isLowStock }.thenBy { it.name })

    val shownServices = services.filter { query.isBlank() || it.name.contains(query, true) || it.category.contains(query, true) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().systemBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Inventory", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
                Text("Stock, low-stock alerts, prices and services.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                Spacer(Modifier.height(10.dp))
                GlassField(query, { query = it }, "Search…", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Products", tab == "products") { tab = "products" }
                    Chip("Services", tab == "services") { tab = "services" }
                }
            }

            if (tab == "products") {
                item {
                    val stockValue = products.sumOf { it.stockQty.toLong() * it.costPrice }
                    val low = products.count { it.isLowStock }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        com.puncturepro.ui.StatTile("SKUs", products.size.toString(), Icons.Filled.Inventory, Modifier.weight(1f))
                        com.puncturepro.ui.StatTile("Low stock", low.toString(), Icons.Filled.Warning, Modifier.weight(1f), if (low > 0) Brand.amber else Brand.accent)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Chip("All stock", !lowOnly) { lowOnly = false }
                        Spacer(Modifier.width(8.dp))
                        Chip("Low stock", lowOnly) { lowOnly = true }
                        Spacer(Modifier.weight(1f))
                        Text(Money.format(stockValue, cur), style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                    }
                }
                if (shown.isEmpty()) {
                    item { EmptyState(if (query.isBlank()) "No products yet." else "No matches.", Icons.Filled.Inventory, if (canManage) "Add product" else null) { onAddProduct() } }
                } else items(shown, key = { it.id }) { product ->
                    ProductRow(product, cur, canManage) { onEditProduct(it.id) }
                }
            } else {
                item {
                    Text("Puncture services", style = MaterialTheme.typography.titleMedium, color = Brand.text)
                }
                if (shownServices.isEmpty()) item { EmptyState("No services match.") }
                else items(shownServices, key = { it.id }) { service ->
                    ServiceRow(service, cur, canEdit = profile.isOwner, onSave = { updated -> vm.saveService(updated) })
                }
                if (profile.isOwner) {
                    item {
                        GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
                            Text("Add a service", style = MaterialTheme.typography.titleSmall, color = Brand.text)
                            ServiceEditorInline(businessId = business.id) { vm.saveService(it); }
                        }
                    }
                }
            }
        }
        if (canManage && tab == "products") {
            FloatingActionButton(
                onClick = onAddProduct,
                modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp).padding(bottom = 84.dp),
                containerColor = Brand.accent,
                contentColor = Brand.onAccent,
            ) { Icon(Icons.Filled.Add, null) }
        }
    }
}

@Composable
private fun ProductRow(product: ProductEntity, currency: String, canManage: Boolean, onClick: (ProductEntity) -> Unit) {
    val stockColor = when {
        product.stockQty <= 0 -> Brand.danger
        product.isLowStock -> Brand.amber
        else -> Brand.accent
    }
    GlassCard(Modifier.fillMaxWidth(), padding = 13.dp, onClick = if (canManage) ({ onClick(product) }) else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Brand.panelStrong), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Inventory2, null, tint = Brand.muted, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(product.name, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(product.sku, product.category, product.supplier).joinToString(" · ").ifBlank { "No details" },
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(Money.format(product.sellPrice, currency), style = MaterialTheme.typography.labelSmall, color = Brand.muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${product.stockQty} ${product.unit}", style = MaterialTheme.typography.titleSmall, color = stockColor)
                Spacer(Modifier.height(4.dp))
                if (product.isLowStock) StatusChip(if (product.stockQty <= 0) "out of stock" else "low", stockColor)
                else StatusChip("in stock", Brand.accent)
            }
        }
    }
}

@Composable
private fun ServiceRow(service: ServiceEntity, currency: String, canEdit: Boolean, onSave: (ServiceEntity) -> Unit) {
    var name by rememberSaveable(service.id) { mutableStateOf(service.name) }
    var priceText by rememberSaveable(service.id) { mutableStateOf(Money.format(service.price, currency, withSymbol = false)) }
    var category by rememberSaveable(service.id) { mutableStateOf(service.category) }
    var active by rememberSaveable(service.id) { mutableStateOf(service.active) }

    GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
        if (!canEdit) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(service.name, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(service.category.replace('_', ' '), style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                }
                Text(Money.format(service.price, currency), style = MaterialTheme.typography.titleSmall, color = Brand.text)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassField(name, { name = it }, "Service name", modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { GlassField(priceText, { priceText = it }, "Price", modifier = Modifier.fillMaxWidth()) }
                    Box(Modifier.weight(1f)) { GlassField(category, { category = it }, "Category", modifier = Modifier.fillMaxWidth()) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Chip(if (active) "Active" else "Inactive", active) { active = !active }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            val minor = Money.toMinor(priceText) ?: 0
                            if (name.isNotBlank() && minor >= 0) {
                                onSave(service.copy(name = name.trim(), price = minor, category = category.ifBlank { "repair" }, active = active))
                            }
                        },
                        enabled = name.isNotBlank(),
                    ) { Text("Save") }
                }
            }
        }
    }
}

@Composable
private fun ServiceEditorInline(businessId: String, onSave: (ServiceEntity) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var priceText by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("repair") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(4.dp))
        GlassField(name, { name = it }, "Service name", modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { GlassField(priceText, { priceText = it }, "Price", modifier = Modifier.fillMaxWidth()) }
            Box(Modifier.weight(1f)) { GlassField(category, { category = it }, "Category", modifier = Modifier.fillMaxWidth()) }
        }
        androidx.compose.material3.OutlinedButton(
            onClick = {
                val minor = Money.toMinor(priceText) ?: 0
                if (name.isNotBlank() && minor > 0) {
                    onSave(
                        ServiceEntity(id = "", businessId = businessId, name = name.trim(), category = category, price = minor),
                    )
                    name = ""; priceText = ""; category = "repair"
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = name.isNotBlank(),
        ) { Text("Add service") }
    }
}

@Composable
fun ProductEditorScreen(
    vm: AppViewModel,
    business: BusinessEntity,
    profile: ProfileEntity,
    productId: String?,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val all by vm.products(business.id).collectAsStateWithLifecycle(initialValue = emptyList())
    val current = all.firstOrNull { it.id == productId }

    var name by rememberSaveable(productId) { mutableStateOf(current?.name ?: "") }
    var sku by rememberSaveable(productId) { mutableStateOf(current?.sku ?: "") }
    var category by rememberSaveable(productId) { mutableStateOf(current?.category ?: "tyres") }
    var unit by rememberSaveable(productId) { mutableStateOf(current?.unit ?: "pcs") }
    var costText by rememberSaveable(productId) { mutableStateOf(current?.costPrice?.let { Money.format(it, business.currency, withSymbol = false) } ?: "") }
    var sellText by rememberSaveable(productId) { mutableStateOf(current?.sellPrice?.let { Money.format(it, business.currency, withSymbol = false) } ?: "") }
    var thresholdText by rememberSaveable(productId) { mutableStateOf((current?.lowStockThreshold ?: 5).toString()) }
    var supplier by rememberSaveable(productId) { mutableStateOf(current?.supplier ?: "") }
    var initialStockText by rememberSaveable(productId) { mutableStateOf("") }
    var active by rememberSaveable(productId) { mutableStateOf(current?.active ?: true) }
    var error by remember { mutableStateOf<String?>(null) }
    val isNew = productId == null || current == null

    // Hydrate once the products list arrives.
    androidx.compose.runtime.LaunchedEffect(current?.id) {
        current?.let {
            name = it.name; sku = it.sku ?: ""; category = it.category; unit = it.unit
            costText = Money.format(it.costPrice, business.currency, withSymbol = false)
            sellText = Money.format(it.sellPrice, business.currency, withSymbol = false)
            thresholdText = it.lowStockThreshold.toString(); supplier = it.supplier ?: ""; active = it.active
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(Icons.Filled.ArrowBack, null, tint = Brand.text) }
            Text(if (isNew) "New product" else "Edit product", style = MaterialTheme.typography.headlineMedium, color = Brand.text, modifier = Modifier.weight(1f))
        }
        androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Spacer(Modifier.height(8.dp)); GlassField(name, { name = it }, "Name", modifier = Modifier.fillMaxWidth()) }
            item { GlassField(sku, { sku = it }, "SKU / barcode", modifier = Modifier.fillMaxWidth()) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { GlassField(category, { category = it }, "Category", modifier = Modifier.fillMaxWidth()) }
                    Box(Modifier.weight(1f)) { GlassField(unit, { unit = it }, "Unit", modifier = Modifier.fillMaxWidth()) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { GlassField(costText, { costText = it }, "Cost price", modifier = Modifier.fillMaxWidth()) }
                    Box(Modifier.weight(1f)) { GlassField(sellText, { sellText = it }, "Sell price", modifier = Modifier.fillMaxWidth()) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { GlassField(thresholdText, { thresholdText = it }, "Low-stock alert", modifier = Modifier.fillMaxWidth()) }
                    Box(Modifier.weight(1f)) { GlassField(supplier, { supplier = it }, "Supplier", modifier = Modifier.fillMaxWidth()) }
                }
            }
            if (isNew) item { GlassField(initialStockText, { initialStockText = it }, "Opening stock", modifier = Modifier.fillMaxWidth()) }
            item { Text("Suggested categories: ${productCategories.take(6).joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
            error?.let { item { Text(it, color = Brand.danger, style = MaterialTheme.typography.bodySmall) } }
            item {
                Button(
                    onClick = {
                        val cost = Money.toMinor(costText) ?: 0
                        val sell = Money.toMinor(sellText) ?: 0
                        val threshold = thresholdText.toIntOrNull() ?: 0
                        val initialStock = initialStockText.toIntOrNull() ?: 0
                        when {
                            name.isBlank() -> error = "Product name is required."
                            cost < 0 || sell < 0 -> error = "Prices cannot be negative."
                            threshold < 0 -> error = "Alert level cannot be negative."
                            initialStock < 0 -> error = "Opening stock cannot be negative."
                            else -> vm.saveProduct(
                                ProductEntity(
                                    id = current?.id ?: Ids.new(),
                                    businessId = business.id,
                                    name = name.trim(),
                                    sku = sku.ifBlank { null },
                                    category = category.ifBlank { "other" },
                                    unit = unit.ifBlank { "pcs" },
                                    costPrice = cost,
                                    sellPrice = sell,
                                    stockQty = if (isNew) initialStock else (current?.stockQty ?: 0),
                                    lowStockThreshold = threshold,
                                    supplier = supplier.ifBlank { null },
                                    active = active,
                                    createdAt = current?.createdAt,
                                    updatedAt = current?.updatedAt,
                                ),
                                isNew = isNew,
                                onSaved = { onDone() },
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Save product") }
            }

            if (!isNew) {
                item { SectionHeader("Stock", "currently ${current?.stockQty ?: 0}") }
                item { StockControls(vm, current, onDone) }
                item { StockMovements(vm, current?.id) }
            }
        }
    }
}

@Composable
private fun StockControls(vm: AppViewModel, product: ProductEntity?, onDone: () -> Unit) {
    var purchaseQty by rememberSaveable { mutableStateOf("") }
    var purchaseCost by rememberSaveable { mutableStateOf(product?.costPrice?.let { Money.format(it, withSymbol = false) } ?: "") }
    var adjustQty by rememberSaveable { mutableStateOf("") }
    var adjustReason by rememberSaveable { mutableStateOf("") }
    if (product == null) return

    GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
        Text("Add stock purchase", style = MaterialTheme.typography.titleSmall, color = Brand.text)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { GlassField(purchaseQty, { purchaseQty = it }, "Quantity", modifier = Modifier.fillMaxWidth()) }
            Box(Modifier.weight(1f)) { GlassField(purchaseCost, { purchaseCost = it }, "Unit cost", modifier = Modifier.fillMaxWidth()) }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val qty = purchaseQty.toIntOrNull() ?: 0
                val cost = Money.toMinor(purchaseCost) ?: 0
                if (qty > 0 && cost >= 0) {
                    vm.purchaseStock(product.id, qty, cost, null, null)
                    purchaseQty = ""
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Icon(Icons.Filled.ArrowUpward, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Add stock (not counted as expense twice)") }
    }
    Spacer(Modifier.height(8.dp))
    GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
        Text("Adjust stock", style = MaterialTheme.typography.titleSmall, color = Brand.text)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { GlassField(adjustQty, { adjustQty = it }, "+/− change", modifier = Modifier.fillMaxWidth()) }
            Box(Modifier.weight(1f)) { GlassField(adjustReason, { adjustReason = it }, "Reason", modifier = Modifier.fillMaxWidth()) }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val qty = adjustQty.toIntOrNull() ?: 0
                if (qty != 0 && adjustReason.isNotBlank()) {
                    vm.adjustStock(product.id, qty, adjustReason)
                    adjustQty = ""; adjustReason = ""
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = adjustReason.isNotBlank(),
        ) { Icon(Icons.Filled.ArrowDownward, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Adjust stock") }
    }
}

@Composable
private fun StockMovements(vm: AppViewModel, productId: String?) {
    if (productId == null) return
    val flow = remember(productId) { vm.productMovements(productId) }
    val movements by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    if (movements.isEmpty()) return
    SectionHeader("Stock history")
    movements.take(12).forEach { m ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(m.kind.replace('_', ' '), style = MaterialTheme.typography.bodySmall, color = Brand.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text((if (m.qtyDelta > 0) "+${m.qtyDelta}" else m.qtyDelta.toString()), style = MaterialTheme.typography.bodySmall, color = if (m.qtyDelta > 0) Brand.accent else Brand.danger)
        }
    }
}
