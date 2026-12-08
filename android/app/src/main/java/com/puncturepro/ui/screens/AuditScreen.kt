package com.puncturepro.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.puncturepro.ui.theme.Brand

@Composable
fun AuditScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity, onBack: () -> Unit) {
    val logsFlow = androidx.compose.runtime.remember(business.id) { vm.auditLogs(business.id) }
    val logs by logsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("Audit trail", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
            Text("Every change, who made it, when. Nothing is quietly rewritten.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
            Spacer(Modifier.height(4.dp))
        }
        if (logs.isEmpty()) item { EmptyState("No audit entries downloaded.") }
        else items(logs, key = { it.id }) { log ->
            GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(log.action.replace('_', ' '), style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(if (log.createdAtMs > 0) Dates.shortDate(log.createdAtMs) + " " + Dates.time(log.createdAtMs) else "", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                }
                val summary = log.summary
                if (!summary.isNullOrBlank()) { Spacer(Modifier.height(3.dp)); Text(summary, style = MaterialTheme.typography.bodySmall, color = Brand.muted, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(3.dp))
                Text(
                    listOfNotNull(log.actorName, log.entity, log.entityId?.take(8)).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
