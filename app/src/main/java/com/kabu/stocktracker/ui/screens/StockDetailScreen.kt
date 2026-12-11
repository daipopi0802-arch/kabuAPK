package com.kabu.stocktracker.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kabu.stocktracker.alerts.AlertNotificationHelper
import com.kabu.stocktracker.data.model.AlertConditionType
import com.kabu.stocktracker.data.model.CandlePoint
import com.kabu.stocktracker.data.model.ChartRange
import com.kabu.stocktracker.data.model.ColorConvention
import com.kabu.stocktracker.data.model.PortfolioHolding
import com.kabu.stocktracker.data.model.PriceAlert
import com.kabu.stocktracker.data.model.StockThesisNote
import com.kabu.stocktracker.data.repository.MarketHoursHelper
import com.kabu.stocktracker.ui.components.ChartDisplayMode
import com.kabu.stocktracker.ui.components.InteractiveStockChart
import com.kabu.stocktracker.ui.components.MacdSubChart
import com.kabu.stocktracker.ui.components.RsiSubChart
import com.kabu.stocktracker.ui.format.PriceFormatter
import com.kabu.stocktracker.ui.theme.MarketColors
import com.kabu.stocktracker.ui.theme.Sky400
import com.kabu.stocktracker.ui.theme.Sma25Color
import com.kabu.stocktracker.ui.theme.Sma5Color
import com.kabu.stocktracker.ui.viewmodel.DetailUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StockDetailScreen(
    symbol: String,
    detailState: DetailUiState,
    isInWatchlist: Boolean,
    holding: PortfolioHolding?,
    thesisNote: StockThesisNote?,
    symbolAlerts: List<PriceAlert>,
    colorConvention: ColorConvention,
    onBack: () -> Unit,
    onLoadRange: (ChartRange, String?) -> Unit,
    onToggleWatchlist: () -> Unit,
    onOpenAddHolding: (symbol: String, name: String, price: Double, currency: String) -> Unit,
    onSaveThesisNote: (symbol: String, thesis: String, targetPrice: Double?, stopLossPrice: Double?) -> Unit,
    onAddAlert: (symbol: String, name: String, conditionType: AlertConditionType, threshold: Double, currency: String) -> Unit,
    onToggleAlert: (id: String, enabled: Boolean) -> Unit,
    onDeleteAlert: (id: String) -> Unit,
) {
    val context = LocalContext.current

    var displayMode by remember { mutableStateOf(ChartDisplayMode.CANDLE) }
    var showSma by remember { mutableStateOf(true) }
    var showBollinger by remember { mutableStateOf(false) }
    var showIchimoku by remember { mutableStateOf(false) }
    var showRsi by remember { mutableStateOf(false) }
    var showMacd by remember { mutableStateOf(false) }
    var showAvgCostLine by remember { mutableStateOf(true) }
    var benchmarkSymbol by remember { mutableStateOf<String?>(null) }
    var selectedCandle by remember { mutableStateOf<CandlePoint?>(null) }

    var showThesisDialog by remember { mutableStateOf(false) }
    var showAlertDialog by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    LaunchedEffect(symbol) {
        selectedCandle = null
        onLoadRange(ChartRange.ONE_MONTH, benchmarkSymbol)
    }

    val quote = detailState.chartData?.quote
    val currency = quote?.currency ?: if (symbol.endsWith(".T")) "JPY" else "USD"
    val changeColor = MarketColors.changeColor(quote?.changeAmount ?: 0.0, colorConvention)
    val marketStatus = remember(symbol) { MarketHoursHelper.getStatusForSymbol(symbol) }

    fun openExternalUrl(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(symbol, fontWeight = FontWeight.Bold)
                        if (quote != null) {
                            Text(
                                text = quote.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
                actions = {
                    IconButton(onClick = { showAlertDialog = true }) {
                        Icon(Icons.Default.AddAlert, contentDescription = "アラート追加")
                    }
                    IconButton(onClick = onToggleWatchlist) {
                        Icon(
                            imageVector = if (isInWatchlist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = "ウォッチリスト切替",
                            tint = if (isInWatchlist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Price Header
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (quote != null) {
                                PriceFormatter.formatPrice(quote.currentPrice, currency)
                            } else {
                                "---"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (marketStatus != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = "${marketStatus.marketName} ${marketStatus.state.label}",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            if (quote != null) {
                                Surface(
                                    color = if (quote.isLive) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = if (quote.isLive) "LIVE" else "CACHE",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (quote.isLive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }

                    if (quote != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${PriceFormatter.formatSignedPrice(quote.changeAmount, currency)} " +
                                    "(${PriceFormatter.formatSignedPercent(quote.changePercent)})",
                                style = MaterialTheme.typography.titleSmall,
                                color = changeColor,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = quote.exchangeName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (holding != null && quote != null) {
                        val diffPerShare = quote.currentPrice - holding.averageCost
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = Color(0xFFFACC15).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = "保有 ${PriceFormatter.formatShares(holding.shares)}株 | " +
                                    "取得単価 ${PriceFormatter.formatPrice(holding.averageCost, currency)} " +
                                    "(${PriceFormatter.formatSignedPrice(diffPerShare, currency)}/株)",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFDE047),
                            )
                        }
                    }

                    selectedCandle?.let { bar ->
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "選択足: ${PriceFormatter.formatTimestamp(bar.timestampSec, detailState.range)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "始 ${PriceFormatter.formatPrice(bar.open, currency)}  " +
                                        "高 ${PriceFormatter.formatPrice(bar.high, currency)}  " +
                                        "安 ${PriceFormatter.formatPrice(bar.low, currency)}  " +
                                        "終 ${PriceFormatter.formatPrice(bar.close, currency)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }

            // Chart Controls & Canvas
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = displayMode == ChartDisplayMode.CANDLE,
                            onClick = { displayMode = ChartDisplayMode.CANDLE },
                            label = { Text("ローソク足") },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.CandlestickChart,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                        FilterChip(
                            selected = displayMode == ChartDisplayMode.LINE,
                            onClick = { displayMode = ChartDisplayMode.LINE },
                            label = { Text("ライン") },
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Filled.ShowChart,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                        FilterChip(selected = showSma, onClick = { showSma = !showSma }, label = { Text("SMA") })
                        FilterChip(selected = showBollinger, onClick = { showBollinger = !showBollinger }, label = { Text("BB") })
                        FilterChip(selected = showIchimoku, onClick = { showIchimoku = !showIchimoku }, label = { Text("一目雲") })
                        FilterChip(selected = showRsi, onClick = { showRsi = !showRsi }, label = { Text("RSI") })
                        FilterChip(selected = showMacd, onClick = { showMacd = !showMacd }, label = { Text("MACD") })
                        if (holding != null) {
                            FilterChip(
                                selected = showAvgCostLine,
                                onClick = { showAvgCostLine = !showAvgCostLine },
                                label = { Text("買値線") },
                            )
                        }
                    }

                    // Benchmark comparison chips
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = benchmarkSymbol == null,
                            onClick = {
                                benchmarkSymbol = null
                                onLoadRange(detailState.range, null)
                            },
                            label = { Text("比較なし") },
                        )
                        if (symbol != "^N225") {
                            FilterChip(
                                selected = benchmarkSymbol == "^N225",
                                onClick = {
                                    benchmarkSymbol = "^N225"
                                    onLoadRange(detailState.range, "^N225")
                                },
                                label = { Text("vs 日経平均") },
                            )
                        }
                        if (symbol != "^GSPC") {
                            FilterChip(
                                selected = benchmarkSymbol == "^GSPC",
                                onClick = {
                                    benchmarkSymbol = "^GSPC"
                                    onLoadRange(detailState.range, "^GSPC")
                                },
                                label = { Text("vs S&P500") },
                            )
                        }
                    }

                    // Legend strip
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) {
                        if (benchmarkSymbol != null) {
                            Text("● $symbol", style = MaterialTheme.typography.labelSmall, color = Sky400)
                            Text(
                                "● ${if (benchmarkSymbol == "^N225") "日経平均" else "S&P500"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Sma5Color,
                            )
                        } else {
                            if (showSma) {
                                Text("● SMA5", style = MaterialTheme.typography.labelSmall, color = Sma5Color)
                                Text("● SMA25", style = MaterialTheme.typography.labelSmall, color = Sma25Color)
                            }
                            if (showBollinger) {
                                Text("● BB(20,2σ)", style = MaterialTheme.typography.labelSmall, color = Color(0xFFA78BFA))
                            }
                            if (showIchimoku) {
                                Text("■ 一目雲", style = MaterialTheme.typography.labelSmall, color = Color(0xFF10B981))
                            }
                            if (holding != null && showAvgCostLine) {
                                Text("--- 取得単価", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFACC15))
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            detailState.isLoading && detailState.chartData == null -> {
                                CircularProgressIndicator()
                            }
                            detailState.chartData != null -> {
                                InteractiveStockChart(
                                    candles = detailState.chartData.candles,
                                    currency = currency,
                                    range = detailState.range,
                                    displayMode = displayMode,
                                    showSma = showSma,
                                    showBollinger = showBollinger,
                                    showIchimoku = showIchimoku,
                                    averageCostPrice = if (showAvgCostLine) holding?.averageCost else null,
                                    targetSellPrice = thesisNote?.targetSellPrice,
                                    stopLossPrice = thesisNote?.stopLossPrice,
                                    benchmarkCandles = detailState.benchmarkCandles,
                                    benchmarkLabel = detailState.benchmarkSymbol,
                                    colorConvention = colorConvention,
                                    onSelectedCandleChanged = { selectedCandle = it },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            else -> {
                                Text(
                                    text = detailState.errorMessage ?: "データを取得できませんでした",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    // RSI / MACD sub-charts
                    val candles = detailState.chartData?.candles.orEmpty()
                    if (showRsi && candles.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        Spacer(modifier = Modifier.height(8.dp))
                        RsiSubChart(candles = candles, modifier = Modifier.fillMaxWidth())
                    }
                    if (showMacd && candles.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        Spacer(modifier = Modifier.height(8.dp))
                        MacdSubChart(
                            candles = candles,
                            colorConvention = colorConvention,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ChartRange.entries.forEach { range ->
                            FilterChip(
                                selected = detailState.range == range,
                                onClick = {
                                    selectedCandle = null
                                    onLoadRange(range, benchmarkSymbol)
                                },
                                label = { Text(range.label) },
                            )
                        }
                    }
                }
            }

            // Key Statistics & Dividends Grid
            if (quote != null) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "市場データ・配当",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(modifier = Modifier.fillMaxWidth()) {
                            StatCell("前日終値", PriceFormatter.formatPrice(quote.previousClose, currency), Modifier.weight(1f))
                            StatCell("始値", quote.openPrice?.let { PriceFormatter.formatPrice(it, currency) } ?: "-", Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            StatCell("高値", quote.dayHigh?.let { PriceFormatter.formatPrice(it, currency) } ?: "-", Modifier.weight(1f))
                            StatCell("安値", quote.dayLow?.let { PriceFormatter.formatPrice(it, currency) } ?: "-", Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            StatCell("出来高", PriceFormatter.formatVolume(quote.volume), Modifier.weight(1f))
                            val divText = quote.annualDividendPerShare?.let { div ->
                                val yld = quote.dividendYieldPercent?.let {
                                    " (${String.format(Locale.US, "%.2f%%", it)})"
                                }.orEmpty()
                                "${PriceFormatter.formatPrice(div, currency)}$yld"
                            } ?: "-"
                            StatCell("年間配当(実績参考)", divText, Modifier.weight(1f))
                        }
                    }
                }
            }

            // Investment Thesis & Target Prices Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "投資シナリオ・企業メモ",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        TextButton(onClick = { showThesisDialog = true }) {
                            Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("編集")
                        }
                    }
                    if (thesisNote == null || (thesisNote.thesis.isBlank() && thesisNote.targetSellPrice == null && thesisNote.stopLossPrice == null)) {
                        Text(
                            text = "購入理由・目標売値・損切りラインを記録してチャートに表示できます。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        if (thesisNote.thesis.isNotBlank()) {
                            Text(thesisNote.thesis, style = MaterialTheme.typography.bodySmall)
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            thesisNote.targetSellPrice?.let {
                                Text(
                                    text = "目標売値: ${PriceFormatter.formatPrice(it, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF38BDF8),
                                )
                            }
                            thesisNote.stopLossPrice?.let {
                                Text(
                                    text = "損切り目安: ${PriceFormatter.formatPrice(it, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFB7185),
                                )
                            }
                        }
                    }
                }
            }

            // Price Alerts Card for this Symbol
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "目標株価・急変動アラート (${symbolAlerts.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        TextButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !AlertNotificationHelper.hasNotificationPermission(context)
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                showAlertDialog = true
                            },
                        ) {
                            Icon(Icons.Default.AddAlert, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("追加")
                        }
                    }
                    if (symbolAlerts.isEmpty()) {
                        Text(
                            text = "条件を設定するとバックグラウンドで価格を監視し通知します。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        symbolAlerts.forEach { alert ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = alert.conditionType.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val valStr = if (alert.conditionType == AlertConditionType.DAILY_DROP_PCT ||
                                        alert.conditionType == AlertConditionType.DAILY_RISE_PCT
                                    ) {
                                        "${alert.threshold}%"
                                    } else {
                                        PriceFormatter.formatPrice(alert.threshold, currency)
                                    }
                                    Text(
                                        text = "しきい値: $valStr",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = alert.enabled,
                                    onCheckedChange = { onToggleAlert(alert.id, it) },
                                )
                                IconButton(onClick = { onDeleteAlert(alert.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "削除")
                                }
                            }
                        }
                    }
                }
            }

            // External Links Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "ニュース・適時開示・詳細サイト",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val isJpStock = symbol.endsWith(".T", ignoreCase = true)
                        val jpCode = symbol.removeSuffix(".T")
                        if (isJpStock) {
                            ExternalLinkButton("Yahoo!ファイナンス") {
                                openExternalUrl("https://finance.yahoo.co.jp/quote/$symbol")
                            }
                            ExternalLinkButton("株探 (Kabutan)") {
                                openExternalUrl("https://kabutan.jp/stock/?code=$jpCode")
                            }
                            ExternalLinkButton("みんかぶ") {
                                openExternalUrl("https://minkabu.jp/stock/$jpCode")
                            }
                            ExternalLinkButton("TradingView") {
                                openExternalUrl("https://www.tradingview.com/chart/?symbol=TSE:$jpCode")
                            }
                        } else {
                            ExternalLinkButton("Yahoo Finance") {
                                openExternalUrl("https://finance.yahoo.com/quote/$symbol")
                            }
                            ExternalLinkButton("TradingView") {
                                openExternalUrl("https://www.tradingview.com/chart/?symbol=$symbol")
                            }
                        }
                    }
                }
            }

            // Actions (no order placement, portfolio registration only)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onToggleWatchlist,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (isInWatchlist) "ウォッチ解除" else "ウォッチ追加")
                }
                Button(
                    onClick = {
                        onOpenAddHolding(
                            symbol,
                            quote?.name ?: symbol,
                            quote?.currentPrice ?: 0.0,
                            currency,
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        Icons.Default.AccountBalanceWallet,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("保有銘柄に登録")
                }
            }

            Text(
                text = "※ 本アプリは株価閲覧・ポートフォリオ管理専用です（売買発注機能はありません）。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showThesisDialog) {
        ThesisNoteEditDialog(
            initial = thesisNote,
            currency = currency,
            onSave = { thesis, target, stop ->
                onSaveThesisNote(symbol, thesis, target, stop)
                showThesisDialog = false
            },
            onDismiss = { showThesisDialog = false },
        )
    }

    if (showAlertDialog) {
        AddAlertDialog(
            symbol = symbol,
            currentPrice = quote?.currentPrice ?: 0.0,
            currency = currency,
            onSave = { cond, threshold ->
                onAddAlert(symbol, quote?.name ?: symbol, cond, threshold, currency)
                showAlertDialog = false
            },
            onDismiss = { showAlertDialog = false },
        )
    }
}

@Composable
private fun ExternalLinkButton(
    label: String,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick = onClick) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun ThesisNoteEditDialog(
    initial: StockThesisNote?,
    currency: String,
    onSave: (String, Double?, Double?) -> Unit,
    onDismiss: () -> Unit,
) {
    var thesis by remember(initial) { mutableStateOf(initial?.thesis.orEmpty()) }
    var targetText by remember(initial) { mutableStateOf(initial?.targetSellPrice?.toString().orEmpty()) }
    var stopText by remember(initial) { mutableStateOf(initial?.stopLossPrice?.toString().orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("投資シナリオ・企業メモ") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = thesis,
                    onValueChange = { thesis = it },
                    label = { Text("投資理由・注目ポイント") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it },
                    label = { Text("目標売値 ($currency・任意)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = stopText,
                    onValueChange = { stopText = it },
                    label = { Text("損切りライン ($currency・任意)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(thesis, targetText.toDoubleOrNull(), stopText.toDoubleOrNull())
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("キャンセル") }
        },
    )
}

@Composable
private fun AddAlertDialog(
    symbol: String,
    currentPrice: Double,
    currency: String,
    onSave: (AlertConditionType, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedCondition by remember { mutableStateOf(AlertConditionType.PRICE_ABOVE) }
    var thresholdText by remember {
        mutableStateOf(if (currentPrice > 0.0) String.format(Locale.US, "%.1f", currentPrice) else "")
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$symbol アラート追加") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AlertConditionType.entries.forEach { cond ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedCondition == cond,
                            onClick = {
                                selectedCondition = cond
                                thresholdText = when (cond) {
                                    AlertConditionType.DAILY_RISE_PCT, AlertConditionType.DAILY_DROP_PCT -> "5.0"
                                    else -> if (currentPrice > 0.0) String.format(Locale.US, "%.1f", currentPrice) else ""
                                }
                            },
                        )
                        Text(cond.label, style = MaterialTheme.typography.bodySmall)
                    }
                }
                val unitLabel = if (selectedCondition == AlertConditionType.DAILY_RISE_PCT ||
                    selectedCondition == AlertConditionType.DAILY_DROP_PCT
                ) {
                    "変化率 (%)"
                } else {
                    "目標価格 ($currency)"
                }
                OutlinedTextField(
                    value = thresholdText,
                    onValueChange = { thresholdText = it },
                    label = { Text(unitLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val v = thresholdText.toDoubleOrNull()
                    if (v == null || v <= 0.0) {
                        errorMsg = "0より大きい数値を入力してください"
                    } else {
                        onSave(selectedCondition, v)
                    }
                },
            ) {
                Text("設定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("キャンセル") }
        },
    )
}
