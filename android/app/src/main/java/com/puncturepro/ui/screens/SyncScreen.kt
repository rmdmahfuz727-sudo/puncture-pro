package com.puncturepro.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Dates
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.EmptyState
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.StatTile
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.theme.Brand

@Composable
fun SyncScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity) {
    val syncState by vm.syncState.collectAsStateWithLifecycle()
    val items by vm.outboxItems().collectAsStateWithLifecycle(initialValue = emptyList())
    val pending = items.count { it.status != "done" && it.status != "failed" }
    val failed = items.filter { it.status == "failed" }
    val waiting = items.filter { it.status == "pending" || it.status == "failed" }

    val phase = syncState.phase.name
    val icon = when (phase) {
        "Syncing" -> Icons.Filled.CloudSync
        "Offline" -> Icons.Filled.CloudOff
        "Error", "NeedsSetup" -> Icons.Filled.Warning
        else -> Icons.Filled.CloudDone
    }
    val tint = when (phase) {
        "Syncing" -> Brand.accent2
        "Offline", "NeedsSetup" -> Brand.amber
        "Error" -> Brand.danger
        else -> Brand.accent
    }
    val title = when (phase) {
        "Syncing" -> "Syncing"
        "Offline" -> "Offline"
        "Error" -> "Sync problem"
        "NeedsSetup" -> "Not configured"
        else -> "Up to date"
    }
    val subtitle = syncState.message ?: when (phase) {
        "Syncing" -> "Pushing and pulling shop data…"
        "Offline" -> "Changes are safe on this device. They'll sync when online."
        "Error" -> "Something needs attention."
        "NeedsSetup" -> "No server is connected."
        else -> "Everything is synced."
    }

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Sync", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
            Text("Offline-first. Nothing typed is lost.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        }

        item {
            GlassCard(Modifier.fillMaxWidth(), accented = syncState.phase.name != "Error", padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = tint, modifier = Modifier.padding(end = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, color = Brand.text)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Pending", pending.toString(), Icons.Filled.CloudSync, Modifier.weight(1f), Brand.amber)
                    StatTile("Failed", failed.size.toString(), Icons.Filled.Warning, Modifier.weight(1f), if (failed.isEmpty()) Brand.accent else Brand.danger)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (syncState.lastSyncedMs != null) "Last synced ${Dates.relative(syncState.lastSyncedMs!!)}" else "Not synced yet on this device",
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand.muted,
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.syncNow() }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.Refresh, null, modifier = Modifier.height(16.dp)); Spacer(Modifier.width(4.dp)); Text("Sync now") }
                    OutlinedButton(onClick = { vm.retryFailedSync() }, modifier = Modifier.weight(1f), enabled = failed.isNotEmpty()) { Text("Retry failed") }
                }
            }
        }

        item { SectionHeader("Queued changes", "${waiting.size} waiting") }
        if (waiting.isEmpty()) item { EmptyState("Nothing queued. Everything uploaded.", Icons.Filled.CheckCircle) }
        else items(waiting, key = { it.id }) { entry ->
            GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.entityType.replace('_', ' ') + " · " + entry.operation, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${entry.entityId.take(13)} · attempts ${entry.attempts} · ${Dates.relative(entry.createdAtMs)}", style = MaterialTheme.typography.labelSmall, color = Brand.muted, maxLines = 1)
                        if (entry.lastError != null) Text(entry.lastError!!, style = MaterialTheme.typography.labelSmall, color = if (entry.status == "failed") Brand.danger else Brand.amber, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    StatusChip(entry.status, if (entry.status == "failed") Brand.danger else Brand.amber)
                }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth(), padding = 13.dp) {
                SectionHeader("How sync stays safe")
                listOf(
                    "Sales, payments and expenses use client-generated ids — retries can never create duplicates.",
                    "Money moves only through server checks; nothing typed offline overwrites server truth.",
                    "Financial records are append-only; corrections are voids with reasons.",
                    "WorkManager retries with backoff; a periodic sync runs every 15 minutes.",
                    "Anything that cannot sync is listed above with its reason — nothing fails silently.",
                ).forEach { line -> Text("• $line", style = MaterialTheme.typography.bodySmall, color = Brand.muted, modifier = Modifier.padding(vertical = 2.dp)) }
            }
        }
    }
}
