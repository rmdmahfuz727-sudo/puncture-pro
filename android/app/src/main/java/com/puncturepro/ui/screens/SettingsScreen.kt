package com.puncturepro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.BuildConfig
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.Roles
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.theme.Brand

@Composable
fun SettingsScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity, onNavigate: (String) -> Unit) {
    val isOwner = profile.role == Roles.OWNER
    var signOutConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
            Text(if (isOwner) "Shop, team, sync, backups." else "Your profile and preferences.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        }

        item { ProfileSection(vm, profile) }
        if (isOwner) item { BusinessSection(vm, business) }
        item { NotificationPrefs(vm, profile) }

        if (isOwner) {
            item {
                SectionHeader("Shop administration")
                GlassCard(Modifier.fillMaxWidth(), padding = 4.dp) {
                    SettingsLink(Icons.Filled.Person, "Employees", "Roles and permissions") { onNavigate("employees") }
                    SettingsLink(Icons.Filled.Build, "Sync", "Pending, failed, retry") { onNavigate("sync") }
                    SettingsLink(Icons.Filled.Build, "Backup", "Cloud + local snapshot") { onNavigate("backup") }
                    SettingsLink(Icons.Filled.Build, "Audit trail", "What changed, by whom") { onNavigate("audit") }
                }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
                SectionHeader("App")
                KeyValue("Edition", if (BuildConfig.EDITION == "owner") "Puncture Pro Owner" else "Puncture Pro Shop")
                KeyValue("Role", if (isOwner) "Owner" else "Employee")
                KeyValue("Account", profile.fullName)
                KeyValue("Version", BuildConfig.VERSION_NAME + " · " + BuildConfig.VERSION_CODE)
                KeyValue("Application", BuildConfig.APPLICATION_ID)
                KeyValue("Money", "integer minor units, no floating-point errors")
                KeyValue("Mode", if (vm.syncState.value.phase.name == "Offline") "Offline — saved locally" else "Offline-first, cloud synced when online")
            }
        }

        item {
            if (signOutConfirm) {
                GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
                    Text("Sign out? Your local cache on this device will be cleared. Cloud data stays safe.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { signOutConfirm = false }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button(onClick = { vm.signOut() }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Brand.danger)) { Text("Sign out") }
                    }
                }
            } else {
                OutlinedButton(onClick = { signOutConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.material3.Icon(Icons.Filled.Logout, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Sign out")
                }
            }
        }
    }
}

@Composable
private fun ProfileSection(vm: AppViewModel, profile: ProfileEntity) {
    var name by rememberSaveable { mutableStateOf(profile.fullName) }
    var phone by rememberSaveable { mutableStateOf(profile.phone ?: "") }
    var jobTitle by rememberSaveable { mutableStateOf(profile.jobTitle ?: "") }

    GlassCard(Modifier.fillMaxWidth(), padding = 14.dp) {
        SectionHeader("Your profile")
        GlassField(name, { name = it }, "Name", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassField(phone, { phone = it }, "Phone", modifier = Modifier.fillMaxWidth())
        if (profile.isOwner) {
            Spacer(Modifier.height(8.dp))
            GlassField(jobTitle, { jobTitle = it }, "Job title", modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { vm.updateProfileSelf(profile.copy(fullName = name, phone = phone.ifBlank { null }, jobTitle = if (profile.isOwner) jobTitle.ifBlank { null } else profile.jobTitle)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = name.isNotBlank(),
        ) { Text("Save profile") }
    }
}

@Composable
private fun BusinessSection(vm: AppViewModel, business: BusinessEntity) {
    var name by rememberSaveable { mutableStateOf(business.name) }
    var phone by rememberSaveable { mutableStateOf(business.phone ?: "") }
    var address by rememberSaveable { mutableStateOf(business.address ?: "") }
    var currency by rememberSaveable { mutableStateOf(business.currency) }
    var timezone by rememberSaveable { mutableStateOf(business.timezone) }

    GlassCard(Modifier.fillMaxWidth(), padding = 14.dp) {
        SectionHeader("Shop", "name, contact, currency, timezone")
        GlassField(name, { name = it }, "Shop name", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassField(phone, { phone = it }, "Phone", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GlassField(address, { address = it }, "Address", modifier = Modifier.fillMaxWidth(), singleLine = false)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { GlassField(currency, { currency = it.uppercase().take(3) }, "Currency", modifier = Modifier.fillMaxWidth()) }
            androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { GlassField(timezone, { timezone = it }, "Timezone", modifier = Modifier.fillMaxWidth()) }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { vm.updateBusiness(name, phone.ifBlank { null }, address.ifBlank { null }, currency, timezone) },
            modifier = Modifier.fillMaxWidth(),
            enabled = name.isNotBlank(),
        ) { Text("Save shop settings") }
    }
}

@Composable
private fun NotificationPrefs(vm: AppViewModel, profile: ProfileEntity) {
    GlassCard(Modifier.fillMaxWidth(), padding = 14.dp) {
        SectionHeader("Notification preferences", "on this device + shop-wide account")
        ToggleRow(Icons.Filled.Notifications, "New sales", profile.notifyNewSale) { vm.updateNotificationPrefs(profile.copy(notifyNewSale = it)) }
        ToggleRow(Icons.Filled.Notifications, "Payments", profile.notifyPayment) { vm.updateNotificationPrefs(profile.copy(notifyPayment = it)) }
        ToggleRow(Icons.Filled.Notifications, "Expenses", profile.notifyExpense) { vm.updateNotificationPrefs(profile.copy(notifyExpense = it)) }
        ToggleRow(Icons.Filled.Notifications, "Low stock", profile.notifyLowStock) { vm.updateNotificationPrefs(profile.copy(notifyLowStock = it)) }
        ToggleRow(Icons.Filled.Build, "Sync errors", profile.notifySyncErrors) { vm.updateNotificationPrefs(profile.copy(notifySyncErrors = it)) }
    }
}

@Composable
private fun ToggleRow(icon: ImageVector, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(icon, null, tint = Brand.muted, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = Brand.text, modifier = Modifier.weight(1f))
        Chip(if (checked) "On" else "Off", checked) { onChange(!checked) }
    }
}

@Composable
private fun SettingsLink(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    com.puncturepro.ui.Pressable(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Icon(icon, null, tint = Brand.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Brand.text)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Brand.muted)
            }
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Build, null, tint = Brand.muted, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun KeyValue(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(key, style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        Text(value, style = MaterialTheme.typography.bodySmall, color = Brand.text, modifier = Modifier.padding(start = 12.dp))
    }
}
