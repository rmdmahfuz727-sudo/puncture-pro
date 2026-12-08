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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.initials
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.Roles
import com.puncturepro.data.repository.EmployeePermissions
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.EmptyState
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.theme.Brand

private data class PermDef(val key: String, val label: String, val description: String)

private val permissions = listOf(
    PermDef("view_reports", "View reports", "Owner-level profit, reports and costs"),
    PermDef("view_all_sales", "See all sales", "Not just own transactions"),
    PermDef("void_payment", "Void payments", "Correct payments with a reason"),
    PermDef("record_expense", "Record expenses", "Add operational expenses"),
    PermDef("manage_inventory", "Manage inventory", "Products, stock, restock"),
    PermDef("manage_customers", "Manage customers", "Add and edit customers"),
    PermDef("apply_discount", "Apply discounts", "Up to the cap below"),
    PermDef("view_costs", "View costs", "Cost prices and margins"),
)

fun permsOf(p: ProfileEntity) = EmployeePermissions(
    viewReports = p.canViewReports,
    viewAllSales = p.canViewAllSales,
    voidPayment = p.canVoidPayment,
    recordExpense = p.canRecordExpense,
    manageInventory = p.canManageInventory,
    manageCustomers = p.canManageCustomers,
    applyDiscount = p.canApplyDiscount,
    maxDiscountPercent = p.maxDiscountPercent,
    viewCosts = p.canViewCosts,
)

fun permsWith(current: EmployeePermissions, key: String, value: Boolean) = current.copy(
    viewReports = if (key == "view_reports") value else current.viewReports,
    viewAllSales = if (key == "view_all_sales") value else current.viewAllSales,
    voidPayment = if (key == "void_payment") value else current.voidPayment,
    recordExpense = if (key == "record_expense") value else current.recordExpense,
    manageInventory = if (key == "manage_inventory") value else current.manageInventory,
    manageCustomers = if (key == "manage_customers") value else current.manageCustomers,
    applyDiscount = if (key == "apply_discount") value else current.applyDiscount,
    viewCosts = if (key == "view_costs") value else current.viewCosts,
)

fun permValue(p: ProfileEntity, key: String): Boolean = when (key) {
    "view_reports" -> p.canViewReports
    "view_all_sales" -> p.canViewAllSales
    "void_payment" -> p.canVoidPayment
    "record_expense" -> p.canRecordExpense
    "manage_inventory" -> p.canManageInventory
    "manage_customers" -> p.canManageCustomers
    "apply_discount" -> p.canApplyDiscount
    "view_costs" -> p.canViewCosts
    else -> false
}

@Composable
fun EmployeesScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity) {
    val teamFlow = remember(business.id) { vm.team(business.id) }
    val team by teamFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var reloadTick by rememberSaveable { mutableStateOf(0) }
    var createdInvitationCode by rememberSaveable { mutableStateOf<String?>(null) }
    var invitations by remember { mutableStateOf<List<com.puncturepro.data.repository.EmployeeInvitation>>(emptyList()) }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(reloadTick) { runCatching { invitations = vm.listEmployeeInvitations() } }

    if (profile.role != Roles.OWNER) {
        EmptyState("Only the owner can manage employees.")
        return
    }

    val employees = team.filter { it.role != Roles.OWNER }

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Employees", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
                    Text("Give the right access, keep history safe.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                }
                Button(onClick = { showCreate = !showCreate }, shape = RoundedCornerShape(14.dp)) {
                    androidx.compose.material3.Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Add")
                }
            }
        }

        createdInvitationCode?.let { code ->
            item {
                GlassCard(Modifier.fillMaxWidth(), accented = true, padding = 14.dp) {
                    Text("Invitation created", style = MaterialTheme.typography.titleMedium, color = Brand.text)
                    Text("Share this secure code with your employee. It expires in 14 days and can only be claimed by the Google account invited.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                    Spacer(Modifier.height(8.dp))
                    Text(code, style = MaterialTheme.typography.titleSmall, color = Brand.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { clipboard.setText(AnnotatedString(code)) }, modifier = Modifier.weight(1f)) { Text("Copy code") }
                        OutlinedButton(onClick = { createdInvitationCode = null }, modifier = Modifier.weight(1f)) { Text("Done") }
                    }
                }
            }
        }

        if (showCreate) item { CreateInvitationCard(vm, onDone = { id -> createdInvitationCode = id; showCreate = false; reloadTick++ }) }

        if (invitations.any { it.status == "pending" }) {
            item { SectionHeader("Pending invitations") }
            invitations.filter { it.status == "pending" }.forEach { invitation ->
                item(key = invitation.id) {
                    GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(invitation.email, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(listOfNotNull(invitation.fullName, invitation.jobTitle).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
                            OutlinedButton(onClick = { vm.revokeEmployeeInvitation(invitation.id, onRevoked = { reloadTick++ }) }) { Text("Revoke") }
                        }
                        invitation.expiresAt?.let { Text("Expires $it", style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
                    }
                }
            }
        }

        if (employees.isEmpty()) item { EmptyState("No employees yet. Add your first team member.", Icons.Filled.People, "Invite employee") { showCreate = true } }
        else items(employees, key = { it.id }) { employee -> EmployeeCard(vm, employee) }
    }
}

@Composable
private fun EmployeeCard(vm: AppViewModel, employee: ProfileEntity) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var maxDiscountText by rememberSaveable(employee.id) { mutableStateOf(employee.maxDiscountPercent.toString()) }

    GlassCard(Modifier.fillMaxWidth(), padding = 14.dp, onClick = { expanded = !expanded }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Brand.accentSoft), contentAlignment = Alignment.Center) {
                Text(employee.fullName.initials(), style = MaterialTheme.typography.titleSmall, color = Brand.accent)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(employee.fullName, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val detail = listOfNotNull(employee.jobTitle, employee.phone).joinToString(" · ").ifBlank { "Employee" }
                Text(detail, style = MaterialTheme.typography.labelSmall, color = Brand.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            StatusChip(if (employee.active) "active" else "disabled", if (employee.active) Brand.accent else Brand.danger)
        }

        if (expanded) {
            Spacer(Modifier.height(12.dp))
            permissions.forEach { perm ->
                val enabled = permValue(employee, perm.key)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(perm.label, style = MaterialTheme.typography.bodySmall, color = Brand.text)
                        Text(perm.description, style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                    }
                    Chip(if (enabled) "On" else "Off", enabled) {
                        vm.updateEmployee(employee.id, permsWith(permsOf(employee), perm.key, !enabled))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Max discount %", style = MaterialTheme.typography.bodySmall, color = Brand.text); Text("0–100, enforced on the server", style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
                Box(Modifier.width(64.dp)) {
                    GlassField(maxDiscountText, { maxDiscountText = it.filter { c -> c.isDigit() }.take(3) }, "", modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = { vm.updateEmployee(employee.id, EmployeePermissions(maxDiscountPercent = (maxDiscountText.toIntOrNull() ?: 0).coerceIn(0, 100))) },
                    enabled = maxDiscountText != employee.maxDiscountPercent.toString(),
                ) { Text("Set") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { vm.setEmployeeActive(employee.id, !employee.active) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (employee.active) "Disable employee" else "Reactivate employee") }
        }
    }
}

@Composable
private fun CreateInvitationCard(vm: AppViewModel, onDone: (String) -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var jobTitle by rememberSaveable { mutableStateOf("") }
    var perms by remember { mutableStateOf(EmployeePermissions(manageCustomers = true, viewAllSales = true, recordExpense = true)) }
    var error by remember { mutableStateOf<String?>(null) }

    GlassCard(Modifier.fillMaxWidth(), accented = true, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Icon(Icons.Filled.Shield, null, tint = Brand.accent); Spacer(Modifier.width(8.dp)); Text("Invite employee", style = MaterialTheme.typography.titleMedium, color = Brand.text) }
        Spacer(Modifier.height(10.dp))
        GlassField(name, { name = it }, "Full name", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassField(email, { email = it }, "Employee Google account email", modifier = Modifier.fillMaxWidth(), keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        GlassField(phone, { phone = it }, "Phone (optional)", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassField(jobTitle, { jobTitle = it }, "Job title (optional)", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        Text("Permissions", style = MaterialTheme.typography.labelLarge, color = Brand.text)
        permissions.forEach { permDef ->
            val enabled = when (permDef.key) {
                "view_reports" -> perms.viewReports == true
                "view_all_sales" -> perms.viewAllSales == true
                "void_payment" -> perms.voidPayment == true
                "record_expense" -> perms.recordExpense == true
                "manage_inventory" -> perms.manageInventory == true
                "manage_customers" -> perms.manageCustomers == true
                "apply_discount" -> perms.applyDiscount == true
                "view_costs" -> perms.viewCosts == true
                else -> false
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(permDef.label, style = MaterialTheme.typography.bodySmall, color = Brand.text, modifier = Modifier.weight(1f))
                Chip(if (enabled) "On" else "Off", enabled) { perms = permsWith(perms, permDef.key, !enabled) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Max discount %", style = MaterialTheme.typography.bodySmall, color = Brand.text); Text("0–100", style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
            Box(Modifier.width(64.dp)) { GlassField((perms.maxDiscountPercent ?: 0).toString(), { value -> perms = perms.copy(maxDiscountPercent = value.filter { it.isDigit() }.take(3).toIntOrNull()?.coerceIn(0, 100) ?: 0) }, "", modifier = Modifier.fillMaxWidth()) }
        }
        error?.let { Spacer(Modifier.height(6.dp)); Text(it, color = Brand.danger, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    when {
                        name.isBlank() -> error = "Name is required."
                        !email.contains('@') -> error = "Enter a valid Google account email."
                        else -> { vm.createEmployeeInvitation(email, name, phone.ifBlank { null }, jobTitle.ifBlank { null }, perms, onCreated = onDone) }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Send invitation") }
        }
    }
}
