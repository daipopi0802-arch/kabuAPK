package com.kabu.stocktracker.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kabu.stocktracker.data.model.AccountType
import com.kabu.stocktracker.data.model.ColorConvention
import com.kabu.stocktracker.data.model.HoldingValuation
import com.kabu.stocktracker.data.model.PortfolioHolding
import com.kabu.stocktracker.data.model.PortfolioSnapshot
import com.kabu.stocktracker.data.model.PortfolioSummary
import com.kabu.stocktracker.ui.components.AllocationSlice
import com.kabu.stocktracker.ui.components.GenericAllocationDonut
import com.kabu.stocktracker.ui.components.MonthlyDividendsBarChart
import com.kabu.stocktracker.ui.components.PortfolioHistoryChart
import com.kabu.stocktracker.ui.format.PriceFormatter
import com.kabu.stocktracker.ui.theme.MarketColors
import java.util.Locale

private enum class AllocationMode(val label: String) {
    SYMBOL("銘柄別"),
    CURRENCY("通貨別"),
    SECTOR("セクター別"),
    ACCOUNT("口座別"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PortfolioScreen(
    summary: PortfolioSummary,
    snapshots: List<PortfolioSnapshot>,
    colorConvention: ColorConvention,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onRequestAddHolding: () -> Unit,
    onRequestEditHolding: (PortfolioHolding) -> Unit,
    onDeleteHolding: (String) -> Unit,
) {
    var selectedAccountFilter by remember { mutableStateOf<AccountType?>(null) }
    var allocationMode by remember { mutableStateOf(AllocationMode.SYMBOL) }

    val filteredValuations = remember(summary.valuations, selectedAccountFilter) {
        if (selectedAccountFilter == null) {
            summary.valuations
        } else {
            summary.valuations.filter { it.holding.accountType == selectedAccountFilter }
        }
    }

    val filteredTotalValueJpy = remember(filteredValuations) { filteredValuations.sumOf { it.marketValueJpy } }
    val filteredCostBasisJpy = remember(filteredValuations) { filteredValuations.sumOf { it.costBasisJpy } }
    val filteredPnlJpy = filteredTotalValueJpy - filteredCostBasisJpy
    val filteredPnlPct = if (filteredCostBasisJpy > 0.0) (filteredPnlJpy / filteredCostBasisJpy) * 100.0 else 0.0
    val filteredDivJpy = remember(filteredValuations) { filteredValuations.sumOf { it.annualDividendJpy } }
    val filteredYocPct = if (filteredCostBasisJpy > 0.0) (filteredDivJpy / filteredCostBasisJpy) * 100.0 else 0.0

    val allocationSlices = remember(filteredValuations, allocationMode) {
        when (allocationMode) {
            AllocationMode.SYMBOL -> filteredValuations.map {
                AllocationSlice(it.holding.symbol, it.marketValueJpy)
            }
            AllocationMode.CURRENCY -> filteredValuations
                .groupBy { it.quoteCurrency.uppercase() }
                .map { (cur, list) ->
                    AllocationSlice(if (cur == "JPY") "日本円 (JPY)" else "米ドル ($cur)", list.sumOf { it.marketValueJpy })
                }
            AllocationMode.SECTOR -> filteredValuations
                .groupBy { it.holding.sector.ifBlank { "未分類" } }
                .map { (sec, list) -> AllocationSlice(sec, list.sumOf { it.marketValueJpy }) }
            AllocationMode.ACCOUNT -> filteredValuations
                .groupBy { it.holding.accountType.label }
                .map { (acc, list) -> AllocationSlice(acc, list.sumOf { it.marketValueJpy }) }
        }
    }

    val totalPnlColor = MarketColors.changeColor(filteredPnlJpy, colorConvention)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("ポートフォリオ", fontWeight = FontWeight.Bold)
                        Text(
                            text = "保有資産・口座区分・配当・推移管理",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                actions = {
                    IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                        Icon(Icons.Default.Refresh, contentDescription = "更新")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onRequestAddHolding,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Default.Add, contentDescription = "保有銘柄を追加")
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            if (isRefreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 88.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Account Filter Chips
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedAccountFilter == null,
                            onClick = { selectedAccountFilter = null },
                            label = { Text("すべて") },
                        )
                        AccountType.entries.forEach { acc ->
                            FilterChip(
                                selected = selectedAccountFilter == acc,
                                onClick = { selectedAccountFilter = acc },
                                label = { Text(acc.shortLabel) },
                            )
                        }
                    }
                }

                // Total Valuation Card
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (selectedAccountFilter == null) {
                                        "総評価額 (円換算)"
                                    } else {
                                        "${selectedAccountFilter?.label} 評価額"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "USD/JPY: ${String.format(Locale.US, "%.2f", summary.usdJpyRate)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = PriceFormatter.formatJpy(filteredTotalValueJpy),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text(
                                        text = "取得総額",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = PriceFormatter.formatJpy(filteredCostBasisJpy),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "評価損益",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "${PriceFormatter.formatSignedJpy(filteredPnlJpy)} " +
                                            "(${PriceFormatter.formatSignedPercent(filteredPnlPct)})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = totalPnlColor,
                                    )
                                }
                            }
                        }
                    }
                }

                // Dividend Tracker Card
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = "年間予想配当金 (円換算)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = PriceFormatter.formatJpy(filteredDivJpy),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF10B981),
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "取得利回り (YOC)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.2f%%", filteredYocPct),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "月平均 ${PriceFormatter.formatJpy(filteredDivJpy / 12.0)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (selectedAccountFilter == null && summary.totalAnnualDividendJpy > 0.0) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "月別予想受取イメージ",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                MonthlyDividendsBarChart(summary.monthlyDividendsJpy)
                            }
                        }
                    }
                }

                // Portfolio History Chart Card
                if (selectedAccountFilter == null) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "資産推移 (日次スナップショット)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                PortfolioHistoryChart(snapshots = snapshots)
                            }
                        }
                    }
                }

                // Allocation Donut Card (Symbol / Currency / Sector / Account)
                if (allocationSlices.isNotEmpty() && filteredTotalValueJpy > 0.0) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "資産配分・バランス",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AllocationMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = allocationMode == mode,
                                            onClick = { allocationMode = mode },
                                            label = { Text(mode.label) },
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                GenericAllocationDonut(
                                    slices = allocationSlices,
                                    centerTitle = "${allocationSlices.size}区分",
                                    centerSubtitle = allocationMode.label,
                                )
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "保有銘柄 (${filteredValuations.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                if (filteredValuations.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("該当する保有銘柄がありません")
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(onClick = onRequestAddHolding) {
                                    Text("銘柄を登録")
                                }
                            }
                        }
                    }
                } else {
                    items(filteredValuations, key = { it.holding.id }) { valuation ->
                        HoldingCard(
                            valuation = valuation,
                            colorConvention = colorConvention,
                            onClick = { onOpenDetail(valuation.holding.symbol) },
                            onEdit = { onRequestEditHolding(valuation.holding) },
                            onDelete = { onDeleteHolding(valuation.holding.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingCard(
    valuation: HoldingValuation,
    colorConvention: ColorConvention,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val holding = valuation.holding
    val currency = valuation.quoteCurrency
    val pnlColor = MarketColors.changeColor(valuation.unrealizedPnlNative, colorConvention)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = holding.symbol,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = "${PriceFormatter.formatShares(holding.shares)}株",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = holding.accountType.shortLabel,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            append(holding.name)
                            if (holding.sector.isNotBlank()) append(" · ${holding.sector}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "編集",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = "削除",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "現在値 / 取得単価",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${
                            valuation.currentPrice?.let { PriceFormatter.formatPrice(it, currency) } ?: "取得待"
                        } / ${PriceFormatter.formatPrice(holding.averageCost, currency)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                    if (valuation.annualDividendJpy > 0.0) {
                        Text(
                            text = "年配当 ${PriceFormatter.formatJpy(valuation.annualDividendJpy)} " +
                                "(YOC ${String.format(Locale.US, "%.2f%%", valuation.yieldOnCostPercent)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF10B981),
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "評価額 / 損益",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = PriceFormatter.formatPrice(valuation.marketValueNative, currency),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${PriceFormatter.formatSignedPrice(valuation.unrealizedPnlNative, currency)} " +
                            "(${PriceFormatter.formatSignedPercent(valuation.unrealizedPnlPercent)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = pnlColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (holding.note.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "メモ: ${holding.note}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

data class HoldingDraft(
    val id: String? = null,
    val symbol: String = "",
    val name: String = "",
    val shares: String = "",
    val averageCost: String = "",
    val currency: String = "JPY",
    val note: String = "",
    val accountType: AccountType = AccountType.SPECIFIC,
    val sector: String = "",
    val annualDividendPerShare: String = "",
    val dividendMonthsText: String = "",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HoldingEditDialog(
    initialDraft: HoldingDraft,
    onSave: (
        id: String?,
        symbol: String,
        name: String,
        shares: Double,
        averageCost: Double,
        currency: String,
        note: String,
        accountType: AccountType,
        sector: String,
        annualDividendPerShare: Double,
        dividendMonths: List<Int>,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    var symbol by remember(initialDraft) { mutableStateOf(initialDraft.symbol) }
    var name by remember(initialDraft) { mutableStateOf(initialDraft.name) }
    var sharesText by remember(initialDraft) { mutableStateOf(initialDraft.shares) }
    var costText by remember(initialDraft) { mutableStateOf(initialDraft.averageCost) }
    var currency by remember(initialDraft) { mutableStateOf(initialDraft.currency) }
    var accountType by remember(initialDraft) { mutableStateOf(initialDraft.accountType) }
    var sector by remember(initialDraft) { mutableStateOf(initialDraft.sector) }
    var dividendText by remember(initialDraft) { mutableStateOf(initialDraft.annualDividendPerShare) }
    var monthsText by remember(initialDraft) { mutableStateOf(initialDraft.dividendMonthsText) }
    var note by remember(initialDraft) { mutableStateOf(initialDraft.note) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialDraft.id == null) "保有銘柄を登録" else "保有銘柄を編集") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = symbol,
                    onValueChange = {
                        symbol = it.uppercase()
                        if (it.uppercase().endsWith(".T") || (it.length == 4 && it.all(Char::isDigit))) {
                            currency = "JPY"
                        } else if (it.isNotBlank() && !it.contains(".")) {
                            currency = "USD"
                        }
                    },
                    label = { Text("銘柄コード (例: 7203 / 7203.T / AAPL)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("銘柄名 (空欄なら自動取得)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sharesText,
                        onValueChange = { sharesText = it },
                        label = { Text("株数") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        label = { Text("平均取得単価") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("通貨:", style = MaterialTheme.typography.bodySmall)
                    FilterChip(selected = currency == "JPY", onClick = { currency = "JPY" }, label = { Text("JPY") })
                    FilterChip(selected = currency == "USD", onClick = { currency = "USD" }, label = { Text("USD") })
                }
                Text("口座区分:", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AccountType.entries.forEach { acc ->
                        FilterChip(
                            selected = accountType == acc,
                            onClick = { accountType = acc },
                            label = { Text(acc.shortLabel) },
                        )
                    }
                }
                OutlinedTextField(
                    value = sector,
                    onValueChange = { sector = it },
                    label = { Text("セクター・業種 (任意)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dividendText,
                        onValueChange = { dividendText = it },
                        label = { Text("1株年配当 (任意)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = monthsText,
                        onValueChange = { monthsText = it },
                        label = { Text("配当月 (例: 3,9)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("メモ (任意)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMsg?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmedSym = symbol.trim()
                    val shares = sharesText.toDoubleOrNull()
                    val cost = costText.toDoubleOrNull()
                    val divPerShare = dividendText.trim().toDoubleOrNull() ?: 0.0
                    val months = monthsText.split(",", "、", " ")
                        .mapNotNull { it.trim().toIntOrNull() }
                        .filter { it in 1..12 }
                        .distinct()
                        .sorted()
                    when {
                        trimmedSym.isEmpty() -> errorMsg = "銘柄コードを入力してください"
                        shares == null || shares <= 0.0 -> errorMsg = "株数は0より大きい数値を入力してください"
                        cost == null || cost < 0.0 -> errorMsg = "取得単価を正しく入力してください"
                        else -> {
                            onSave(
                                initialDraft.id,
                                trimmedSym,
                                name,
                                shares,
                                cost,
                                currency,
                                note,
                                accountType,
                                sector,
                                divPerShare,
                                months,
                            )
                            onDismiss()
                        }
                    }
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        },
    )
}
