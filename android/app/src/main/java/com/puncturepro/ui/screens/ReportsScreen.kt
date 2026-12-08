package com.puncturepro.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.puncturepro.core.Dates
import com.puncturepro.core.Money
import com.puncturepro.core.initials
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.DashboardTotals
import com.puncturepro.data.local.DailySeriesRow
import com.puncturepro.data.local.ExpenseCategories
import com.puncturepro.data.local.Methods
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.BarChart
import com.puncturepro.ui.BarPoint
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.SectionHeader
import com.puncturepro.ui.ShareBar
import com.puncturepro.ui.StatTile
import com.puncturepro.ui.allRange
import com.puncturepro.ui.export.Csv
import com.puncturepro.ui.export.SimplePdf
import com.puncturepro.ui.export.Xls
import com.puncturepro.ui.last30Range
import com.puncturepro.ui.monthRange
import com.puncturepro.ui.theme.Brand
import com.puncturepro.ui.todayRange
import com.puncturepro.ui.weekRange
import java.time.LocalDate

data class TopItem(val name: String, val kind: String, val qty: Long, val revenue: Long, val cost: Long)
data class Bucket(val key: String, val value: Long, val count: Int = 0)

@Composable
fun ReportsScreen(vm: AppViewModel, business: BusinessEntity, profile: ProfileEntity) {
    val cur = business.currency
    var rangeName by rememberSaveable { mutableStateOf("Month") }
    val (fromMs, toMs) = remember(rangeName) {
        when (rangeName) {
            "Today" -> todayRange()
            "Week" -> weekRange()
            "Month" -> monthRange()
            "30 days" -> last30Range()
            "Last year" -> Dates.startOfDay(LocalDate.now().minusDays(364)) to Dates.endOfDay(LocalDate.now())
            else -> allRange()
        }
    }

    val totalsFlow = remember(business.id, fromMs, toMs) { vm.dashboardTotals(business.id, fromMs, toMs) }
    val totals by totalsFlow.collectAsStateWithLifecycle(initialValue = DashboardTotals())
    val seriesFlow = remember(business.id, fromMs, toMs) { vm.dashboardSeries(business.id, fromMs, toMs) }
    val series: List<DailySeriesRow> by seriesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val employeeActivity by remember(business.id, fromMs, toMs) { vm.employeeActivity(business.id, fromMs, toMs) }.collectAsStateWithLifecycle(initialValue = emptyList())

    var paymentMethods by remember { mutableStateOf<List<Bucket>>(emptyList()) }
    var expenseCategories by remember { mutableStateOf<List<Bucket>>(emptyList()) }
    var topProducts by remember { mutableStateOf<List<TopItem>>(emptyList()) }
    var topServices by remember { mutableStateOf<List<TopItem>>(emptyList()) }
    var salesCount by remember { mutableStateOf(0) }

    LaunchedEffect(business.id, fromMs, toMs, totals.txCount) {
        val salesList = vm.salesSnapshot(business.id, fromMs, toMs)
        val liveSales = salesList.filter { !it.isVoid }
        val liveIds = liveSales.map { it.id }.toSet()
        val salesCreated = liveSales.associate { it.id to it.createdAtMs }
        salesCount = liveSales.size

        val payments = vm.paymentsSnapshot(business.id, fromMs, toMs).filter { !it.voided && it.saleId in liveIds }
        paymentMethods = payments.groupBy { it.method }.map { (m, list) -> Bucket(Methods.label(m), list.sumOf { it.amount }, list.size) }.sortedByDescending { it.value }

        val expensesList = vm.expensesSnapshot(business.id, fromMs, toMs).filter { !it.voided && !it.capitalized }
        expenseCategories = expensesList.groupBy { it.category }.map { (c, list) -> Bucket(ExpenseCategories.label(c), list.sumOf { it.amount }, list.size) }.sortedByDescending { it.value }

        val allItems = vm.allItemsSnapshot(business.id).filter { it.saleId in liveIds }
        fun topOf(kind: String): List<TopItem> = allItems.filter { it.kind == kind }.groupBy { it.name }.map { (name, list) ->
            TopItem(
                name = name,
                kind = kind,
                qty = list.sumOf { it.qty.toLong() },
                revenue = list.sumOf { it.lineTotal - it.discount },
                cost = list.sumOf { it.unitCost.toLong() * it.qty },
            )
        }.sortedByDescending { it.revenue }.take(10)
        topProducts = topOf("product")
        topServices = topOf("service")
        @Suppress("UNUSED_VARIABLE") val created = salesCreated
    }

    val grossProfit = totals.sales - totals.cogs
    val netProfit = grossProfit - totals.expenses
    val paymentTotal = totals.cash + totals.card + totals.digital + totals.bank + totals.other
    val revenuePerSale = if (totals.txCount > 0) totals.sales / totals.txCount else 0

    val rangeLabel = rangeName
    val safeName = "puncturepro-report-${LocalDate.now()}"

    fun kvPairs(): List<Pair<String, String>> = listOf(
        "Shop" to business.name,
        "Period" to rangeLabel,
        "Generated" to Dates.stamp(System.currentTimeMillis()),
        "Total sales" to Money.format(totals.sales, cur),
        "Cash collected" to Money.format(totals.cash, cur),
        "Card collected" to Money.format(totals.card, cur),
        "Digital collected" to Money.format(totals.digital, cur),
        "Bank collected" to Money.format(totals.bank, cur),
        "Other payments" to Money.format(totals.other, cur),
        "Outstanding debts" to Money.format(totals.outstanding, cur),
        "Expenses (operating)" to Money.format(totals.expenses, cur),
        "Cost of goods sold" to Money.format(totals.cogs, cur),
        "Gross profit" to Money.format(grossProfit, cur),
        "Net profit" to Money.format(netProfit, cur),
        "Transactions" to totals.txCount.toString(),
        "Services sold" to totals.servicesQty.toString(),
        "Products sold" to totals.productsQty.toString(),
    )

    fun summaryRows(): List<List<String>> = kvPairs().map { listOf(it.first, it.second) }

    fun m(minor: Long): String = Money.format(minor, cur, withSymbol = false)

    fun reportSections(): List<SimplePdf.ReportSection> = listOf(
        SimplePdf.ReportSection("Payment methods", listOf("Method", cur, "Count"), paymentMethods.map { listOf(it.key, Money.format(it.value, cur, withSymbol = false), it.count.toString()) }),
        SimplePdf.ReportSection("Expense categories", listOf("Category", cur), expenseCategories.map { listOf(it.key, Money.format(it.value, cur, withSymbol = false)) }),
        SimplePdf.ReportSection("Daily", listOf("Day", "Revenue", "Collected", "Costs", "Expenses"), series.map { listOf(it.day, m(it.revenue), m(it.collected), m(it.cogs), m(it.expenses)) }),
        SimplePdf.ReportSection("Top products", listOf("Product", "Qty", "Revenue"), topProducts.map { listOf(it.name, it.qty.toString(), m(it.revenue)) }),
        SimplePdf.ReportSection("Top services", listOf("Service", "Qty", "Revenue"), topServices.map { listOf(it.name, it.qty.toString(), m(it.revenue)) }),
        SimplePdf.ReportSection("Employee activity", listOf("Employee", "Sales", "Total", "Collected"), employeeActivity.map { listOf(it.name, it.salesCount.toString(), m(it.total), m(it.collected)) }),
    )

    val context = LocalContext.current

    fun saveDocument(uri: android.net.Uri, bytes: ByteArray) {
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
    }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) saveDocument(uri, Csv.render(listOf("Metric", "Value"), summaryRows()))
    }
    val csvDailyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) saveDocument(
            uri,
            Csv.render(listOf("Day", "Revenue", "Collected", "COGS", "Expenses"), series.map { listOf(it.day, m(it.revenue), m(it.collected), m(it.cogs), m(it.expenses)) }),
        )
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) saveDocument(uri, SimplePdf.renderReport("PUNCTURE PRO · $rangeLabel report", business.name, kvPairs(), reportSections()))
    }
    val xlsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.ms-excel")) { uri ->
        if (uri != null) saveDocument(uri, Xls.render("Summary", listOf("Metric", "Value"), summaryRows() + listOf(listOf("", "")) + reportSections().flatMap { s -> listOf(listOf(s.title, "")) + s.rows.map { row -> listOf(row.firstOrNull() ?: "", row.drop(1).joinToString(" ")) } }))
    }

    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Reports", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
                    Text("Profit you can verify, periods you choose.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                }
                Icon(Icons.Filled.Assessment, null, tint = Brand.accent)
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Today", "Week", "Month", "30 days", "Last year", "All").forEach { label ->
                    item { Chip(label, rangeName == label) { rangeName = label } }
                }
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth(), accented = true) {
                Text(rangeLabel, style = MaterialTheme.typography.titleSmall, color = Brand.muted)
                Spacer(Modifier.height(4.dp))
                com.puncturepro.ui.AnimatedAmount(totals.sales, cur, style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(4.dp))
                Text("Total sales", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${totals.txCount} transactions", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                    Text("${Money.format(revenuePerSale, cur)} / sale", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Cash", Money.format(totals.cash, cur), Icons.Filled.Payments, Modifier.weight(1f), Brand.accent)
                    StatTile("Digital", Money.format(totals.digital + totals.card + totals.bank, cur), Icons.Filled.Payments, Modifier.weight(1f), Brand.accent2)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Outstanding", Money.format(totals.outstanding, cur), Icons.Filled.TrendingDown, Modifier.weight(1f), Brand.amber)
                    StatTile("Expenses", Money.format(totals.expenses, cur), Icons.Filled.TrendingDown, Modifier.weight(1f), Brand.danger)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("COGS", Money.format(totals.cogs, cur), Icons.Filled.TrendingDown, Modifier.weight(1f), Brand.amber)
                    StatTile("Gross profit", Money.format(grossProfit, cur), Icons.Filled.TrendingUp, Modifier.weight(1f), Brand.accent)
                }
                StatTile("Net profit", Money.format(netProfit, cur), Icons.Filled.TrendingUp, Modifier.fillMaxWidth(), if (netProfit >= 0) Brand.accent else Brand.danger, "sales − COGS − operating expenses")
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader("Revenue by day")
                BarChart(series.map { BarPoint(it.day.drop(5), it.revenue / 100.0) }, color = Brand.accent, height = 150.dp)
            }
        }

        item {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader("Costs by day")
                BarChart(series.map { BarPoint(it.day.drop(5), (it.cogs + it.expenses) / 100.0) }, color = Brand.danger, height = 150.dp)
            }
        }

        if (paymentMethods.isNotEmpty()) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionHeader("Payment methods", Money.format(paymentTotal, cur))
                    paymentMethods.forEach { ShareBar(it.key, it.value, paymentMethods.sumOf { p -> p.value }, Brand.accent2) }
                }
            }
        }

        if (expenseCategories.isNotEmpty()) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionHeader("Expense categories", Money.format(totals.expenses, cur))
                    val maxV = expenseCategories.maxOf { it.value }
                    expenseCategories.take(10).forEach { ShareBar(it.key, it.value, maxV, Brand.danger) }
                }
            }
        }

        if (topProducts.isNotEmpty()) {
            item {
                SectionHeader("Top products")
                topProducts.forEachIndexed { i, p ->
                    GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box { Text(p.name.initials()) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall, color = Brand.text, maxLines = 1)
                                Text("${p.qty} sold", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Money.format(p.revenue, cur), style = MaterialTheme.typography.titleSmall, color = Brand.text)
                                Text("COGS ${Money.format(p.cost, cur)}", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                            }
                        }
                    }
                }
            }
        }

        if (topServices.isNotEmpty()) {
            item {
                SectionHeader("Top services")
                topServices.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${p.qty}× ${p.name}", style = MaterialTheme.typography.bodySmall, color = Brand.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(Money.format(p.revenue, cur), style = MaterialTheme.typography.bodySmall, color = Brand.text)
                    }
                }
            }
        }

        if (employeeActivity.isNotEmpty() && (profile.isOwner || profile.canViewAllSales)) {
            item {
                SectionHeader("Employee performance", rangeLabel)
                employeeActivity.forEach { e ->
                    GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box { Text(e.name.initials(), color = Brand.accent) }
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) { Text(e.name, style = MaterialTheme.typography.titleSmall, color = Brand.text); Text("${e.salesCount} sales", style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
                            Column(horizontalAlignment = Alignment.End) { Text(Money.format(e.total, cur), style = MaterialTheme.typography.titleSmall, color = Brand.text); Text("${Money.format(e.collected, cur)} in", style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
                        }
                    }
                }
            }
        }

        item {
            SectionHeader("Export", "PDF · CSV · Excel")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pdfLauncher.launch("$safeName.pdf") }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.FileDownload, null, modifier = Modifier.height(14.dp)); Spacer(Modifier.width(4.dp)); Text("PDF") }
                OutlinedButton(onClick = { csvLauncher.launch("$safeName.csv") }, modifier = Modifier.weight(1f)) { Text("CSV") }
                OutlinedButton(onClick = { xlsLauncher.launch("$safeName.xls") }, modifier = Modifier.weight(1f)) { Text("Excel") }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = { csvDailyLauncher.launch("$safeName-daily.csv") }, modifier = Modifier.fillMaxWidth()) { Text("Daily CSV") }
            Spacer(Modifier.height(4.dp))
            Text("Amounts are exported in shop currency ($cur); no money is ever exported as a floating-point rounding error.", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
        }
    }
}
