package com.kabu.stocktracker.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kabu.stocktracker.data.model.ColorConvention
import com.kabu.stocktracker.data.model.StockQuote
import com.kabu.stocktracker.data.model.StockSearchResult
import com.kabu.stocktracker.data.repository.MarketHoursHelper
import com.kabu.stocktracker.data.repository.MarketOpenState
import com.kabu.stocktracker.data.repository.MarketSessionStatus
import com.kabu.stocktracker.data.repository.PopularStockCatalog
import com.kabu.stocktracker.data.repository.StockRepository
import com.kabu.stocktracker.ui.components.SparklineChart
import com.kabu.stocktracker.ui.format.PriceFormatter
import com.kabu.stocktracker.ui.theme.MarketColors
import com.kabu.stocktracker.ui.viewmodel.SearchUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchlistScreen(
    watchlistSymbols: List<String>,
    quotes: Map<String, StockQuote>,
    activeAlertsCount: Int,
    autoRefreshSeconds: Int,
    colorConvention: ColorConvention,
    isRefreshing: Boolean,
    syncError: String?,
    searchState: SearchUiState,
    onRefresh: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onAddSymbol: (String) -> Unit,
    onRemoveSymbol: (String) -> Unit,
) {
    var showSearchDialog by remember { mutableStateOf(false) }

    val tokyoStatus = remember(quotes) { MarketHoursHelper.getTokyoMarketStatus() }
    val usStatus = remember(quotes) { MarketHoursHelper.getUsMarketStatus() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("マーケット & ウォッチ", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (autoRefreshSeconds > 0) {
                                "自動更新: ${autoRefreshSeconds}秒ごと (発注機能なし)"
                            } else {
                                "日本株・米国株 リアルタイム閲覧"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                actions = {
                    if (activeAlertsCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "$activeAlertsCount",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                    IconButton(onClick = { showSearchDialog = true }) {
                        Icon(Icons.Default.Search, contentDescription = "銘柄検索")
                    }
                    IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                        Icon(Icons.Default.Refresh, contentDescription = "更新")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showSearchDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Default.Add, contentDescription = "銘柄追加")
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

            // Market session pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MarketStatusPill(tokyoStatus, modifier = Modifier.weight(1f))
                MarketStatusPill(usStatus, modifier = Modifier.weight(1f))
            }

            if (syncError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = syncError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = 88.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        text = "主要指数・為替",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(StockRepository.MARKET_INDICES) { indexSymbol ->
                            MarketIndexCard(
                                symbol = indexSymbol,
                                quote = quotes[indexSymbol],
                                colorConvention = colorConvention,
                                onClick = { onOpenDetail(indexSymbol) },
                            )
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "ウォッチリスト (${watchlistSymbols.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "タップで詳細チャート",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (watchlistSymbols.isEmpty()) {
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
                                Text("ウォッチリストが空です")
                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(onClick = { showSearchDialog = true }) {
                                    Text("銘柄を検索して追加")
                                }
                            }
                        }
                    }
                } else {
                    items(watchlistSymbols, key = { it }) { symbol ->
                        WatchlistRowCard(
                            symbol = symbol,
                            quote = quotes[symbol],
                            colorConvention = colorConvention,
                            onClick = { onOpenDetail(symbol) },
                            onRemove = { onRemoveSymbol(symbol) },
                        )
                    }
                }
            }
        }
    }

    if (showSearchDialog) {
        StockSearchDialog(
            searchState = searchState,
            watchlistSymbols = watchlistSymbols,
            onQueryChange = onSearchQueryChange,
            onAddSymbol = onAddSymbol,
            onOpenDetail = { symbol ->
                showSearchDialog = false
                onOpenDetail(symbol)
            },
            onDismiss = { showSearchDialog = false },
        )
    }
}

@Composable
private fun MarketStatusPill(
    status: MarketSessionStatus,
    modifier: Modifier = Modifier,
) {
    val dotColor = when (status.state) {
        MarketOpenState.OPEN -> Color(0xFF10B981)
        MarketOpenState.LUNCH_BREAK -> Color(0xFFF59E0B)
        MarketOpenState.CLOSED -> Color(0xFF64748B)
    }
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(8.dp),
                shape = CircleShape,
                color = dotColor,
            ) {}
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${status.marketName}: ${status.state.label}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MarketIndexCard(
    symbol: String,
    quote: StockQuote?,
    colorConvention: ColorConvention,
    onClick: () -> Unit,
) {
    val label = PopularStockCatalog.displayNameOverrides[symbol] ?: symbol
    val changeColor = MarketColors.changeColor(quote?.changeAmount ?: 0.0, colorConvention)

    Card(
        modifier = Modifier
            .width(156.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (quote != null) {
                    if (symbol == "JPY=X") {
                        String.format(Locale.US, "%.2f 円", quote.currentPrice)
                    } else {
                        String.format(Locale.US, "%,.2f", quote.currentPrice)
                    }
                } else {
                    "---"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (quote != null) {
                    PriceFormatter.formatSignedPercent(quote.changePercent)
                } else {
                    "読込中..."
                },
                style = MaterialTheme.typography.labelMedium,
                color = changeColor,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun WatchlistRowCard(
    symbol: String,
    quote: StockQuote?,
    colorConvention: ColorConvention,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val displayName = quote?.name
        ?: PopularStockCatalog.displayNameOverrides[symbol]
        ?: symbol
    val changeVal = quote?.changeAmount ?: 0.0
    val changeColor = MarketColors.changeColor(changeVal, colorConvention)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1.3f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = symbol,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    if (quote != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = quote.currency,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (quote != null && quote.sparkline.size >= 2) {
                SparklineChart(
                    points = quote.sparkline,
                    lineColor = changeColor,
                    modifier = Modifier
                        .width(64.dp)
                        .height(30.dp)
                        .padding(horizontal = 6.dp),
                )
            } else {
                Spacer(modifier = Modifier.width(64.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    text = if (quote != null) {
                        PriceFormatter.formatPrice(quote.currentPrice, quote.currency)
                    } else {
                        "---"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Surface(
                    color = changeColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = if (quote != null) {
                            PriceFormatter.formatSignedPercent(quote.changePercent)
                        } else {
                            "--"
                        },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = changeColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = "ウォッチ解除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun StockSearchDialog(
    searchState: SearchUiState,
    watchlistSymbols: List<String>,
    onQueryChange: (String) -> Unit,
    onAddSymbol: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("銘柄検索・追加") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = searchState.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("例: 7203 / トヨタ / NVDA / 半導体") },
                    trailingIcon = {
                        if (searchState.query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = "クリア")
                            }
                        }
                    },
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "※ 4桁コード（例: 7203）は自動で「.T（東証）」を補完します。日本語社名・業種検索にも対応。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))

                if (searchState.isSearching) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(270.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(searchState.results, key = { it.symbol }) { item ->
                            SearchResultItem(
                                item = item,
                                isAdded = item.symbol in watchlistSymbols,
                                onAdd = { onAddSymbol(item.symbol) },
                                onOpenDetail = { onOpenDetail(item.symbol) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (searchState.query.trim().isNotEmpty()) {
                TextButton(
                    onClick = {
                        onAddSymbol(searchState.query.trim().uppercase())
                    },
                ) {
                    Text("入力コードを追加")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        },
    )
}

@Composable
private fun SearchResultItem(
    item: StockSearchResult,
    isAdded: Boolean,
    onAdd: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.symbol,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (item.sector.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = item.sector,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    text = "${item.shortName} (${item.exchange})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onAdd, enabled = !isAdded) {
                Icon(
                    imageVector = if (isAdded) Icons.Default.Check else Icons.Default.Add,
                    contentDescription = if (isAdded) "追加済み" else "追加",
                    tint = if (isAdded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
