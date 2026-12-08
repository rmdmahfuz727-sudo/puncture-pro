package com.puncturepro.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Dates
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.StatTile
import com.puncturepro.ui.theme.Brand
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun BackupScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity) {
    val sync by vm.syncState.collectAsStateWithLifecycle()
    val outbox by vm.outboxItems().collectAsStateWithLifecycle(initialValue = emptyList())
    var confirmCloudRestore by remember { mutableStateOf(false) }
    var localResult by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val bytes = vm.exportLocalBackup()
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            localResult = "Local snapshot saved."
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Backup & restore", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
            Text("Cloud backup on every change. Local snapshots for portability.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Cloud", if (sync.phase.name == "Idle") "backed up" else sync.phase.name.lowercase(), Icons.Filled.CloudDone, Modifier.weight(1f), Brand.accent)
                StatTile("Queued", outbox.count { it.status != "done" }.toString(), Icons.Filled.Backup, Modifier.weight(1f), if (outbox.isEmpty()) Brand.accent else Brand.amber)
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth(), padding = 14.dp) {
                SectionHeader("Cloud backup", business.name)
                listOf(
                    "Every sale, payment, expense, correction and stock change syncs to your secured shop database.",
                    "Financial records are append-only; voids keep history instead of deleting it.",
                    "All devices share the same source of truth; offline changes upload when back online.",
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = Brand.muted, modifier = Modifier.padding(vertical = 2.dp)) }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (sync.lastSyncedMs != null) "Last synced ${Dates.relative(sync.lastSyncedMs!!)}" else "Waiting for first sync",
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand.muted,
                )
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth(), padding = 14.dp, accented = true) {
                SectionHeader("Restore from cloud", "re-download everything")
                Text(
                    "Rebuilds this device's cache from the cloud copy: shop, team, catalog, customers, sales, payments, expenses, stock and audit. " +
                        "Local cache is replaced; cloud data itself is untouched.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Brand.muted,
                )
                Spacer(Modifier.height(10.dp))
                if (confirmCloudRestore) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { confirmCloudRestore = false }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button(onClick = { confirmCloudRestore = false; vm.restoreFromCloud() }, modifier = Modifier.weight(1f)) { Text("Restore") }
                    }
                } else {
                    Button(onClick = { confirmCloudRestore = true }, modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.material3.Icon(Icons.Filled.Restore, null, modifier = Modifier.width(16.dp)); Spacer(Modifier.width(6.dp)); Text("Restore from cloud")
                    }
                }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth(), padding = 14.dp) {
                SectionHeader("Local snapshot", "JSON")
                Text(
                    "Exports a portable snapshot of shop, products, customers, services, sales, payments and operating expenses cached on this device. " +
                        "For full recovery, restore from cloud.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Brand.muted,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { exportLauncher.launch("puncturepro-${LocalDate.now()}.json") }, modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.material3.Icon(Icons.Filled.FileDownload, null, modifier = Modifier.width(16.dp)); Spacer(Modifier.width(6.dp)); Text("Export local snapshot")
                }
                localResult?.let { Spacer(Modifier.height(6.dp)); Text(it, style = MaterialTheme.typography.labelSmall, color = Brand.accent) }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
                SectionHeader("Good habits")
                listOf(
                    "Export a local snapshot before device changes or big corrections.",
                    "Keep cloud sync on; check Sync for anything stuck.",
                    "Voids, not deletions: history stays recoverable and auditable.",
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = Brand.muted, modifier = Modifier.padding(vertical = 2.dp)) }
            }
        }
    }
}
