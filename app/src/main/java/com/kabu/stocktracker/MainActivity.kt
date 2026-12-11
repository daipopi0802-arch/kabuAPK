package com.kabu.stocktracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kabu.stocktracker.data.model.AppSettings
import com.kabu.stocktracker.data.repository.PopularStockCatalog
import com.kabu.stocktracker.ui.screens.HoldingDraft
import com.kabu.stocktracker.ui.screens.HoldingEditDialog
import com.kabu.stocktracker.ui.screens.PortfolioScreen
import com.kabu.stocktracker.ui.screens.SettingsScreen
import com.kabu.stocktracker.ui.screens.StockDetailScreen
import com.kabu.stocktracker.ui.screens.WatchlistScreen
import com.kabu.stocktracker.ui.theme.StockPulseTheme
import com.kabu.stocktracker.ui.viewmodel.MainViewModel
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

private enum class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    WATCHLIST("watchlist", "マーケット", Icons.Default.CandlestickChart),
    PORTFOLIO("portfolio", "ポートフォリオ", Icons.Default.AccountBalanceWallet),
    SETTINGS("settings", "設定", Icons.Default.Settings),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as StockPulseApp
        val factory = MainViewModel.Factory(app.repository)

        setContent {
            StockPulseTheme(darkTheme = true) {
                val vm: MainViewModel = viewModel(factory = factory)
                StockPulseRoot(vm)
            }
        }
    }
}

@Composable
private fun StockPulseRoot(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val userData by viewModel.userData.collectAsState()
    val quotes by viewModel.quotes.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val lastSyncError by viewModel.lastSyncError.collectAsState()
    val portfolioSummary by viewModel.portfolioSummary.collectAsState()
    val detailState by viewModel.detailState.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val backupMessage by viewModel.backupMessage.collectAsState()

    val settings = userData?.settings ?: AppSettings()
    val watchlistSymbols = userData?.watchlistSymbols.orEmpty()
    val holdings = userData?.holdings.orEmpty()
    val alerts = userData?.alerts.orEmpty()
    val snapshots = userData?.snapshots.orEmpty()
    val thesisNotes = userData?.thesisNotes.orEmpty()

    var activeHoldingDraft by remember { mutableStateOf<HoldingDraft?>(null) }

    val showBottomBar = TopTab.entries.any { it.route == currentRoute }

    fun navigateToDetail(symbol: String) {
        val encoded = URLEncoder.encode(symbol, StandardCharsets.UTF_8.name())
        navController.navigate("detail/$encoded")
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TopTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(TopTab.WATCHLIST.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            NavHost(
                navController = navController,
                startDestination = TopTab.WATCHLIST.route,
            ) {
                composable(TopTab.WATCHLIST.route) {
                    WatchlistScreen(
                        watchlistSymbols = watchlistSymbols,
                        quotes = quotes,
                        activeAlertsCount = alerts.count { it.enabled },
                        autoRefreshSeconds = settings.autoRefreshSeconds,
                        colorConvention = settings.colorConvention,
                        isRefreshing = isRefreshing,
                        syncError = lastSyncError,
                        searchState = searchState,
                        onRefresh = viewModel::refreshAll,
                        onOpenDetail = ::navigateToDetail,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onAddSymbol = viewModel::addToWatchlist,
                        onRemoveSymbol = viewModel::removeFromWatchlist,
                    )
                }

                composable(TopTab.PORTFOLIO.route) {
                    PortfolioScreen(
                        summary = portfolioSummary,
                        snapshots = snapshots,
                        colorConvention = settings.colorConvention,
                        isRefreshing = isRefreshing,
                        onRefresh = viewModel::refreshAll,
                        onOpenDetail = ::navigateToDetail,
                        onRequestAddHolding = {
                            activeHoldingDraft = HoldingDraft()
                        },
                        onRequestEditHolding = { holding ->
                            activeHoldingDraft = HoldingDraft(
                                id = holding.id,
                                symbol = holding.symbol,
                                name = holding.name,
                                shares = holding.shares.toString(),
                                averageCost = holding.averageCost.toString(),
                                currency = holding.currency,
                                note = holding.note,
                                accountType = holding.accountType,
                                sector = holding.sector,
                                annualDividendPerShare = if (holding.annualDividendPerShare > 0.0) {
                                    holding.annualDividendPerShare.toString()
                                } else {
                                    ""
                                },
                                dividendMonthsText = holding.dividendMonths.joinToString(","),
                            )
                        },
                        onDeleteHolding = viewModel::deleteHolding,
                    )
                }

                composable(TopTab.SETTINGS.route) {
                    SettingsScreen(
                        settings = settings,
                        alerts = alerts,
                        backupMessage = backupMessage,
                        onSaveApiSettings = viewModel::updateApiSettings,
                        onSelectColorConvention = viewModel::updateColorConvention,
                        onSelectAutoRefreshSeconds = viewModel::updateAutoRefreshSeconds,
                        onToggleBackgroundAlerts = viewModel::updateBackgroundAlertsEnabled,
                        onToggleAlertItem = viewModel::togglePriceAlert,
                        onDeleteAlertItem = viewModel::deletePriceAlert,
                        onExportJson = viewModel::exportJsonBackup,
                        onExportCsv = viewModel::exportHoldingsCsv,
                        onImportJson = viewModel::importJsonBackup,
                        onImportCsv = viewModel::importHoldingsCsv,
                        onClearBackupMessage = viewModel::clearBackupMessage,
                    )
                }

                composable(
                    route = "detail/{symbol}",
                    arguments = listOf(navArgument("symbol") { type = NavType.StringType }),
                ) { entry ->
                    val rawSymbol = entry.arguments?.getString("symbol").orEmpty()
                    val symbol = URLDecoder.decode(rawSymbol, StandardCharsets.UTF_8.name())
                    val isInWatchlist = watchlistSymbols.any { it.equals(symbol, ignoreCase = true) }
                    val holding = holdings.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }
                    val thesis = thesisNotes.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }
                    val symbolAlerts = alerts.filter { it.symbol.equals(symbol, ignoreCase = true) }

                    StockDetailScreen(
                        symbol = symbol,
                        detailState = detailState,
                        isInWatchlist = isInWatchlist,
                        holding = holding,
                        thesisNote = thesis,
                        symbolAlerts = symbolAlerts,
                        colorConvention = settings.colorConvention,
                        onBack = { navController.popBackStack() },
                        onLoadRange = { range, bench -> viewModel.loadStockDetail(symbol, range, bench) },
                        onToggleWatchlist = {
                            if (isInWatchlist) {
                                viewModel.removeFromWatchlist(symbol)
                            } else {
                                viewModel.addToWatchlist(symbol)
                            }
                        },
                        onOpenAddHolding = { sym, name, price, currency ->
                            val quote = quotes[sym]
                            activeHoldingDraft = HoldingDraft(
                                symbol = sym,
                                name = name,
                                shares = if (currency == "JPY") "100" else "1",
                                averageCost = if (price > 0.0) price.toString() else "",
                                currency = currency,
                                sector = PopularStockCatalog.sectorBySymbol[sym].orEmpty(),
                                annualDividendPerShare = quote?.annualDividendPerShare?.toString().orEmpty(),
                                dividendMonthsText = quote?.dividendMonths?.joinToString(",").orEmpty(),
                            )
                        },
                        onSaveThesisNote = viewModel::saveThesisNote,
                        onAddAlert = viewModel::addPriceAlert,
                        onToggleAlert = viewModel::togglePriceAlert,
                        onDeleteAlert = viewModel::deletePriceAlert,
                    )
                }
            }
        }
    }

    activeHoldingDraft?.let { draft ->
        HoldingEditDialog(
            initialDraft = draft,
            onSave = viewModel::upsertHolding,
            onDismiss = { activeHoldingDraft = null },
        )
    }
}
