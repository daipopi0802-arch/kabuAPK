package com.kabu.stocktracker.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kabu.stocktracker.data.model.AccountType
import com.kabu.stocktracker.data.model.AlertConditionType
import com.kabu.stocktracker.data.model.ApiProvider
import com.kabu.stocktracker.data.model.AppSettings
import com.kabu.stocktracker.data.model.CandlePoint
import com.kabu.stocktracker.data.model.ChartRange
import com.kabu.stocktracker.data.model.ColorConvention
import com.kabu.stocktracker.data.model.PersistedUserData
import com.kabu.stocktracker.data.model.PortfolioSummary
import com.kabu.stocktracker.data.model.StockChartData
import com.kabu.stocktracker.data.model.StockQuote
import com.kabu.stocktracker.data.model.StockSearchResult
import com.kabu.stocktracker.data.repository.PopularStockCatalog
import com.kabu.stocktracker.data.repository.PortfolioCalculator
import com.kabu.stocktracker.data.repository.StockRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DetailUiState(
    val symbol: String = "",
    val range: ChartRange = ChartRange.ONE_MONTH,
    val isLoading: Boolean = false,
    val chartData: StockChartData? = null,
    val benchmarkSymbol: String? = null,
    val benchmarkCandles: List<CandlePoint> = emptyList(),
    val errorMessage: String? = null,
)

data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val results: List<StockSearchResult> = PopularStockCatalog.presets,
    val errorMessage: String? = null,
)

class MainViewModel(
    private val repository: StockRepository,
) : ViewModel() {

    val userData: StateFlow<PersistedUserData?> = repository.userData
    val quotes: StateFlow<Map<String, StockQuote>> = repository.quotes
    val usdJpyRate: StateFlow<Double> = repository.usdJpyRate
    val isRefreshing: StateFlow<Boolean> = repository.isRefreshing
    val lastSyncError: StateFlow<String?> = repository.lastSyncError

    val portfolioSummary: StateFlow<PortfolioSummary> = combine(
        repository.userData,
        repository.quotes,
        repository.usdJpyRate,
    ) { data, quoteMap, fx ->
        PortfolioCalculator.calculateSummary(
            holdings = data?.holdings.orEmpty(),
            quotes = quoteMap,
            usdJpyRate = fx,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PortfolioSummary(
            valuations = emptyList(),
            totalMarketValueJpy = 0.0,
            totalCostBasisJpy = 0.0,
            totalUnrealizedPnlJpy = 0.0,
            totalUnrealizedPnlPercent = 0.0,
            totalAnnualDividendJpy = 0.0,
            averageYieldOnCostPercent = 0.0,
            monthlyDividendsJpy = List(12) { 0.0 },
            usdJpyRate = StockRepository.DEFAULT_USD_JPY,
        ),
    )

    private val _detailState = MutableStateFlow(DetailUiState())
    val detailState: StateFlow<DetailUiState> = _detailState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage: StateFlow<String?> = _backupMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.initialize()
        }
        viewModelScope.launch {
            repository.userData
                .map { it?.settings?.autoRefreshSeconds ?: 0 }
                .distinctUntilChanged()
                .collectLatest { intervalSec ->
                    if (intervalSec > 0) {
                        while (true) {
                            delay(intervalSec * 1000L)
                            if (!repository.isRefreshing.value) {
                                repository.refreshAllQuotes()
                            }
                        }
                    }
                }
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            repository.refreshAllQuotes()
        }
    }

    fun loadStockDetail(
        symbol: String,
        range: ChartRange = ChartRange.ONE_MONTH,
        benchmarkSymbol: String? = _detailState.value.benchmarkSymbol,
    ) {
        viewModelScope.launch {
            _detailState.value = DetailUiState(
                symbol = symbol,
                range = range,
                isLoading = true,
                chartData = _detailState.value.chartData?.takeIf { it.quote.symbol == symbol },
                benchmarkSymbol = benchmarkSymbol,
                benchmarkCandles = emptyList(),
                errorMessage = null,
            )

            val primaryDeferred = async { repository.fetchStockChart(symbol, range) }
            val benchDeferred = if (benchmarkSymbol != null && benchmarkSymbol != symbol) {
                async { repository.fetchStockChart(benchmarkSymbol, range) }
            } else {
                null
            }

            val primaryResult = primaryDeferred.await()
            val benchCandles = benchDeferred?.await()?.getOrNull()?.candles.orEmpty()

            primaryResult
                .onSuccess { data ->
                    _detailState.value = DetailUiState(
                        symbol = symbol,
                        range = range,
                        isLoading = false,
                        chartData = data,
                        benchmarkSymbol = benchmarkSymbol,
                        benchmarkCandles = benchCandles,
                        errorMessage = if (!data.quote.isLive) "オフラインキャッシュを表示中" else null,
                    )
                }
                .onFailure { err ->
                    _detailState.value = _detailState.value.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "データ取得に失敗しました",
                    )
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchState.value = _searchState.value.copy(query = query, errorMessage = null)
        viewModelScope.launch {
            _searchState.value = _searchState.value.copy(isSearching = true)
            repository.searchStocks(query)
                .onSuccess { list ->
                    _searchState.value = _searchState.value.copy(
                        isSearching = false,
                        results = list,
                        errorMessage = null,
                    )
                }
                .onFailure { err ->
                    _searchState.value = _searchState.value.copy(
                        isSearching = false,
                        errorMessage = err.message ?: "検索に失敗しました",
                    )
                }
        }
    }

    fun addToWatchlist(symbol: String) {
        viewModelScope.launch {
            repository.addToWatchlist(symbol)
        }
    }

    fun removeFromWatchlist(symbol: String) {
        viewModelScope.launch {
            repository.removeFromWatchlist(symbol)
        }
    }

    fun upsertHolding(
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
    ) {
        viewModelScope.launch {
            repository.upsertHolding(
                id = id,
                symbol = symbol,
                name = name,
                shares = shares,
                averageCost = averageCost,
                currency = currency,
                note = note,
                accountType = accountType,
                sector = sector,
                annualDividendPerShare = annualDividendPerShare,
                dividendMonths = dividendMonths,
            )
        }
    }

    fun deleteHolding(id: String) {
        viewModelScope.launch {
            repository.deleteHolding(id)
        }
    }

    fun saveThesisNote(
        symbol: String,
        thesis: String,
        targetSellPrice: Double?,
        stopLossPrice: Double?,
    ) {
        viewModelScope.launch {
            repository.saveThesisNote(symbol, thesis, targetSellPrice, stopLossPrice)
        }
    }

    fun addPriceAlert(
        symbol: String,
        name: String,
        conditionType: AlertConditionType,
        threshold: Double,
        currency: String,
    ) {
        viewModelScope.launch {
            repository.addPriceAlert(symbol, name, conditionType, threshold, currency)
        }
    }

    fun togglePriceAlert(id: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.togglePriceAlert(id, enabled)
        }
    }

    fun deletePriceAlert(id: String) {
        viewModelScope.launch {
            repository.deletePriceAlert(id)
        }
    }

    fun updateApiSettings(provider: ApiProvider, apiKey: String) {
        val current = userData.value?.settings ?: AppSettings()
        viewModelScope.launch {
            repository.updateSettings(
                current.copy(apiProvider = provider, alphaVantageApiKey = apiKey.trim()),
            )
            repository.clearChartCache()
            repository.refreshAllQuotes()
        }
    }

    fun updateColorConvention(convention: ColorConvention) {
        val current = userData.value?.settings ?: AppSettings()
        viewModelScope.launch {
            repository.updateSettings(current.copy(colorConvention = convention))
        }
    }

    fun updateAutoRefreshSeconds(seconds: Int) {
        val current = userData.value?.settings ?: AppSettings()
        viewModelScope.launch {
            repository.updateSettings(current.copy(autoRefreshSeconds = seconds))
        }
    }

    fun updateBackgroundAlertsEnabled(enabled: Boolean) {
        val current = userData.value?.settings ?: AppSettings()
        viewModelScope.launch {
            repository.updateSettings(current.copy(backgroundAlertsEnabled = enabled))
        }
    }

    fun exportJsonBackup(): String? = repository.exportJsonBackup()

    fun exportHoldingsCsv(): String? = repository.exportHoldingsCsv()

    fun importJsonBackup(rawJson: String) {
        viewModelScope.launch {
            repository.importJsonBackup(rawJson)
                .onSuccess { _backupMessage.value = "JSONバックアップを復元しました" }
                .onFailure { _backupMessage.value = "JSON復元に失敗しました: ${it.message}" }
        }
    }

    fun importHoldingsCsv(rawCsv: String, replaceExisting: Boolean) {
        viewModelScope.launch {
            repository.importHoldingsCsv(rawCsv, replaceExisting)
                .onSuccess { count ->
                    _backupMessage.value = "${count}件の保有銘柄をCSVから取り込みました"
                }
                .onFailure {
                    _backupMessage.value = "CSV取込に失敗しました: ${it.message}"
                }
        }
    }

    fun clearBackupMessage() {
        _backupMessage.value = null
    }

    class Factory(private val repository: StockRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
