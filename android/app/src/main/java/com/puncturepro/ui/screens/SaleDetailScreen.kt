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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Dates
import com.puncturepro.core.Money
import com.puncturepro.core.initials
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.Methods
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.Roles
import com.puncturepro.data.local.SaleEntity
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.salesStatusColor
import com.puncturepro.ui.theme.Brand

@Composable
fun SaleDetailScreen(
    vm: AppViewModel,
    business: BusinessEntity,
    profile: ProfileEntity,
    saleId: String,
    onBack: () -> Unit,
) {
    val cur = business.currency
    val sale by vm.sale(saleId).collectAsStateWithLifecycle(initialValue = null)
    val items by vm.saleItems(saleId).collectAsStateWithLifecycle(initialValue = emptyList())
    val payments by vm.salePayments(saleId).collectAsStateWithLifecycle(initialValue = emptyList())
    val team by vm.team(business.id).collectAsStateWithLifecycle(initialValue = emptyList())

    val s = sale
    if (s == null) { com.puncturepro.ui.EmptyState("Sale not found."); return }

    val livePayments = payments.filter { !it.voided }
    val voidedPayments = payments.filter { it.voided }
    val canVoidPayment = profile.isOwner || profile.canVoidPayment
    val isOwner = profile.role == Roles.OWNER
    val employeeName = team.firstOrNull { it.id == s.employeeId }?.fullName

    var paymentAmount by rememberSaveable(s.id, s.amountPaid) { mutableStateOf(Money.format(s.balance, cur, withSymbol = false)) }
    var paymentMethod by rememberSaveable { mutableStateOf("cash") }
    var reference by rememberSaveable { mutableStateOf("") }
    var paymentNote by rememberSaveable { mutableStateOf("") }
    var paymentError by remember { mutableStateOf<String?>(null) }
    var showVoidSale by remember { mutableStateOf(false) }
    var voidPaymentTarget by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            val bytes = com.puncturepro.ui.export.ReceiptPdf.render(
                shopName = business.name,
                sale = s,
                items = items,
                payments = payments,
                currency = cur,
                employeeName = employeeName,
            )
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Brand.text) }
                Column(Modifier.weight(1f)) {
                    Text(s.displayNo, style = MaterialTheme.typography.headlineSmall, color = Brand.text)
                    Text(
                        listOfNotNull(
                            s.customerName ?: "Walk-in",
                            s.vehicleType,
                            if (s.createdAtMs > 0) Dates.stamp(s.createdAtMs) else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Brand.muted,
                    )
                }
                StatusChip(s.status, salesStatusColor(s.status))
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth(), accented = s.balance > 0 && !s.isVoid) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column { Text("Total", style = MaterialTheme.typography.bodySmall, color = Brand.muted); Text(Money.format(s.total, cur), style = MaterialTheme.typography.titleLarge, color = Brand.text) }
                    Column(horizontalAlignment = Alignment.End) { Text("Paid", style = MaterialTheme.typography.bodySmall, color = Brand.muted); Text(Money.format(s.amountPaid, cur), style = MaterialTheme.typography.titleSmall, color = Brand.accent) }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (s.isVoid) "Voided" else "Balance", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                    Text(Money.format(s.balance, cur), style = MaterialTheme.typography.titleSmall, color = if (s.balance > 0) Brand.amber else Brand.accent)
                }
                if (s.discount > 0) { Spacer(Modifier.height(6.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Discount", style = MaterialTheme.typography.bodySmall, color = Brand.muted); Text(Money.format(s.discount, cur), style = MaterialTheme.typography.bodySmall, color = Brand.amber) } }
                if (s.isVoid && s.voidReason != null) { Spacer(Modifier.height(8.dp)); Text("Void: ${s.voidReason}", style = MaterialTheme.typography.bodySmall, color = Brand.danger) }
                if (s.syncState != com.puncturepro.data.local.SyncState.SYNCED) { Spacer(Modifier.height(6.dp)); StatusChip(if (s.syncState == "failed") "sync failed" else "waiting to sync", Brand.amber); s.syncError?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Brand.muted) } }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { pdfLauncher.launch("${s.displayNo}.pdf") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Description, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Receipt PDF")
                }
            }
        }

        item { SectionHeader("Items", "${items.sumOf { it.qty }} item(s)") }
        items(items, key = { it.id }) { item ->
            GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(if (item.kind == "service") Brand.accent2.copy(alpha = 0.15f) else Brand.amber.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Text(item.name.initials(), style = MaterialTheme.typography.labelSmall, color = if (item.kind == "service") Brand.accent2 else Brand.amber)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1)
                        Text(
                            "${item.qty} × ${Money.format(item.unitPrice, cur)} · ${if (item.kind == "service") "service" else "product"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Brand.muted,
                        )
                        if (item.discount > 0) Text("−${Money.format(item.discount, cur)}", style = MaterialTheme.typography.labelSmall, color = Brand.amber)
                    }
                    Text(Money.format(item.lineTotal - item.discount, cur), style = MaterialTheme.typography.titleSmall, color = Brand.text)
                }
            }
        }

        // Payment form
        if (!s.isVoid && s.balance > 0) {
            item {
                GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
                    SectionHeader("Record payment", "Remaining ${Money.format(s.balance, cur)}")
                    GlassField(paymentAmount, { paymentAmount = it; paymentError = null }, "Amount", modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(Methods.all.size) { i -> val m = Methods.all[i]; Chip(Methods.label(m), paymentMethod == m) { paymentMethod = m } }
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassField(reference, { reference = it }, "Reference / receipt number", modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    GlassField(paymentNote, { paymentNote = it }, "Note (optional)", modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Remaining", false) { paymentAmount = Money.format(s.balance, cur, withSymbol = false) }
                        Chip("Part", false) { paymentAmount = Money.format(s.balance / 2, cur, withSymbol = false) }
                        Chip("Full", false) { paymentAmount = Money.format(s.balance, cur, withSymbol = false) }
                    }
                    paymentError?.let { Spacer(Modifier.height(6.dp)); Text(it, color = Brand.danger, style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val amount = Money.toMinor(paymentAmount)
                            when {
                                amount == null || amount <= 0 -> paymentError = "Enter a payment amount."
                                amount > s.balance -> paymentError = "Payment is more than the remaining balance."
                                else -> {
                                    paymentError = null
                                    vm.recordPayment(s.id, amount, paymentMethod, reference.ifBlank { null }, paymentNote.ifBlank { null })
                                    paymentAmount = Money.format((s.balance - amount).coerceAtLeast(0), cur, withSymbol = false)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = true,
                    ) { Icon(Icons.Filled.Payments, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Add payment") }
                }
            }
        }

        // Payments history
        item { SectionHeader("Payments", "${livePayments.size} recorded", ) }
        if (payments.isEmpty()) item { com.puncturepro.ui.EmptyState("No payments yet.") }
        else items(payments, key = { it.id }) { payment ->
            GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Money.format(payment.amount, cur), style = MaterialTheme.typography.titleSmall, color = if (payment.voided) Brand.muted else Brand.accent)
                            if (payment.voided) { Spacer(Modifier.width(6.dp)); StatusChip("void", Brand.danger) }
                        }
                        Text(
                            listOfNotNull(
                                Methods.label(payment.method),
                                if (payment.createdAtMs > 0) Dates.stamp(payment.createdAtMs) else null,
                                payment.reference,
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = Brand.muted,
                        )
                        if (payment.voided && payment.voidReason != null) Text("Void: ${payment.voidReason}", style = MaterialTheme.typography.labelSmall, color = Brand.danger)
                        if (payment.syncState != com.puncturepro.data.local.SyncState.SYNCED) StatusChip("pending sync", Brand.amber)
                    }
                    if (!payment.voided && canVoidPayment) {
                        IconButton(onClick = { voidPaymentTarget = payment.id }) { Icon(Icons.Filled.Block, null, tint = Brand.danger, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }

        // Corrections
        if (!s.isVoid && (canVoidPayment || isOwner)) {
            item {
                SectionHeader("Corrections")
                GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
                    Text("Mistakes are corrected with a void + reason, never by editing history.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                    Spacer(Modifier.height(8.dp))
                    if (isOwner) {
                        OutlinedButton(
                            onClick = { showVoidSale = true },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = livePayments.isEmpty(),
                        ) {
                            Icon(Icons.Filled.Block, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                            Text(if (livePayments.isEmpty()) "Void sale" else "Void payments first")
                        }
                    }
                }
            }
        }
    }

    val paymentToVoid = voidPaymentTarget
    if (paymentToVoid != null) {
        ReasonDialog(
            title = "Void payment",
            confirmLabel = "Void payment",
            onDismiss = { voidPaymentTarget = null },
            onConfirm = { reason ->
                vm.voidPayment(paymentToVoid, reason)
                voidPaymentTarget = null
            },
        )
    }
    if (showVoidSale) {
        ReasonDialog(
            title = "Void sale",
            confirmLabel = "Void sale",
            onDismiss = { showVoidSale = false },
            onConfirm = { reason ->
                vm.voidSale(s.id, reason)
                showVoidSale = false
                onBack()
            },
        )
    }
}

@Composable
fun ReasonDialog(title: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Brand.inkSoft,
        title = { Text(title, color = Brand.text) },
        text = {
            Column {
                Text("A reason is recorded in the audit trail.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                Spacer(Modifier.height(10.dp))
                GlassField(reason, { reason = it }, "Reason", modifier = Modifier.fillMaxWidth(), singleLine = false)
            }
        },
        confirmButton = { Button(onClick = { if (reason.isNotBlank()) onConfirm(reason.trim()) }, enabled = reason.isNotBlank()) { Text(confirmLabel) } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
