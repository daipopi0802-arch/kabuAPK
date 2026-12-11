package com.kabu.stocktracker.data.repository

import com.kabu.stocktracker.data.local.PortfolioBackupManager
import com.kabu.stocktracker.data.local.UserDataStorage
import com.kabu.stocktracker.data.model.AccountType
import com.kabu.stocktracker.data.model.AlertConditionType
import com.kabu.stocktracker.data.model.ApiProvider
import com.kabu.stocktracker.data.model.AppSettings
import com.kabu.stocktracker.data.model.ChartRange
import com.kabu.stocktracker.data.model.PersistedUserData
import com.kabu.stocktracker.data.model.PortfolioHolding
import com.kabu.stocktracker.data.model.PortfolioSnapshot
import com.kabu.stocktracker.data.model.PriceAlert
import com.kabu.stocktracker.data.model.StockChartData
import com.kabu.stocktracker.data.model.StockQuote
import com.kabu.stocktracker.data.model.StockSearchResult
import com.kabu.stocktracker.data.model.StockThesisNote
import com.kabu.stocktracker.data.remote.AlphaVantageClient
import com.kabu.stocktracker.data.remote.YahooFinanceClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

object PopularStockCatalog {
    val presets: List<StockSearchResult> = listOf(
        StockSearchResult("7203.T", "トヨタ自動車", "Toyota Motor", "東証プライム", sector = "輸送用機器"),
        StockSearchResult("6758.T", "ソニーグループ", "Sony Group", "東証プライム", sector = "電気機器"),
        StockSearchResult("9984.T", "ソフトバンクグループ", "SoftBank Group", "東証プライム", sector = "情報・通信"),
        StockSearchResult("8306.T", "三菱UFJフィナンシャルG", "Mitsubishi UFJ Financial", "東証プライム", sector = "銀行"),
        StockSearchResult("8316.T", "三井住友フィナンシャルG", "Sumitomo Mitsui Financial", "東証プライム", sector = "銀行"),
        StockSearchResult("8411.T", "みずほフィナンシャルG", "Mizuho Financial Group", "東証プライム", sector = "銀行"),
        StockSearchResult("6861.T", "キーエンス", "Keyence", "東証プライム", sector = "電気機器"),
        StockSearchResult("7974.T", "任天堂", "Nintendo", "東証プライム", sector = "その他製品"),
        StockSearchResult("9432.T", "NTT (日本電信電話)", "Nippon Telegraph & Telephone", "東証プライム", sector = "情報・通信"),
        StockSearchResult("9433.T", "KDDI", "KDDI Corporation", "東証プライム", sector = "情報・通信"),
        StockSearchResult("9434.T", "ソフトバンク", "SoftBank Corp.", "東証プライム", sector = "情報・通信"),
        StockSearchResult("8035.T", "東京エレクトロン", "Tokyo Electron", "東証プライム", sector = "半導体・電気機器"),
        StockSearchResult("6857.T", "アドバンテスト", "Advantest", "東証プライム", sector = "半導体・電気機器"),
        StockSearchResult("6920.T", "レーザーテック", "Lasertec", "東証プライム", sector = "半導体・電気機器"),
        StockSearchResult("4063.T", "信越化学工業", "Shin-Etsu Chemical", "東証プライム", sector = "化学"),
        StockSearchResult("6501.T", "日立製作所", "Hitachi", "東証プライム", sector = "電気機器"),
        StockSearchResult("7011.T", "三菱重工業", "Mitsubishi Heavy Industries", "東証プライム", sector = "機械"),
        StockSearchResult("8058.T", "三菱商事", "Mitsubishi Corporation", "東証プライム", sector = "卸売業"),
        StockSearchResult("8001.T", "伊藤忠商事", "ITOCHU Corporation", "東証プライム", sector = "卸売業"),
        StockSearchResult("8031.T", "三井物産", "Mitsui & Co.", "東証プライム", sector = "卸売業"),
        StockSearchResult("9983.T", "ファーストリテイリング", "Fast Retailing (ユニクロ)", "東証プライム", sector = "小売業"),
        StockSearchResult("4502.T", "武田薬品工業", "Takeda Pharmaceutical", "東証プライム", sector = "医薬品"),
        StockSearchResult("6098.T", "リクルートホールディングス", "Recruit Holdings", "東証プライム", sector = "サービス"),
        StockSearchResult("4661.T", "オリエンタルランド", "Oriental Land (ディズニー)", "東証プライム", sector = "サービス"),
        StockSearchResult("4755.T", "楽天グループ", "Rakuten Group", "東証プライム", sector = "サービス"),
        StockSearchResult("2914.T", "JT (日本たばこ産業)", "Japan Tobacco", "東証プライム", sector = "食料品"),
        StockSearchResult("8591.T", "オリックス", "ORIX Corporation", "東証プライム", sector = "その他金融"),
        StockSearchResult("1321.T", "NF日経225 ETF", "NEXT FUNDS Nikkei 225 ETF", "東証ETF", quoteType = "ETF", sector = "日本株ETF"),
        StockSearchResult("1306.T", "NF TOPIX ETF", "NEXT FUNDS TOPIX ETF", "東証ETF", quoteType = "ETF", sector = "日本株ETF"),
        StockSearchResult("1489.T", "NF日経高配当50 ETF", "Nikkei High Dividend 50 ETF", "東証ETF", quoteType = "ETF", sector = "高配当ETF"),
        StockSearchResult("AAPL", "Apple Inc.", "Apple", "NASDAQ", sector = "米国テクノロジー"),
        StockSearchResult("NVDA", "NVIDIA Corp.", "NVIDIA", "NASDAQ", sector = "米国半導体"),
        StockSearchResult("MSFT", "Microsoft Corp.", "Microsoft", "NASDAQ", sector = "米国テクノロジー"),
        StockSearchResult("GOOGL", "Alphabet Inc.", "Google / Alphabet", "NASDAQ", sector = "米国テクノロジー"),
        StockSearchResult("AMZN", "Amazon.com Inc.", "Amazon", "NASDAQ", sector = "米国消費・クラウド"),
        StockSearchResult("META", "Meta Platforms Inc.", "Meta / Facebook", "NASDAQ", sector = "米国テクノロジー"),
        StockSearchResult("TSLA", "Tesla Inc.", "Tesla", "NASDAQ", sector = "EV・自動車"),
        StockSearchResult("AMD", "Advanced Micro Devices", "AMD", "NASDAQ", sector = "米国半導体"),
        StockSearchResult("SPY", "SPDR S&P 500 ETF", "S&P 500 ETF", "NYSE Arca", quoteType = "ETF", sector = "米国株ETF"),
        StockSearchResult("QQQ", "Invesco QQQ Trust", "NASDAQ 100 ETF", "NASDAQ", quoteType = "ETF", sector = "米国株ETF"),
        StockSearchResult("VOO", "Vanguard S&P 500 ETF", "Vanguard S&P 500", "NYSE Arca", quoteType = "ETF", sector = "米国株ETF"),
        StockSearchResult("VYM", "Vanguard High Dividend Yield", "米国高配当ETF", "NYSE Arca", quoteType = "ETF", sector = "米国高配当ETF"),
    )

    val displayNameOverrides: Map<String, String> =
        presets.associate { it.symbol to it.shortName } + mapOf(
            "^N225" to "日経平均株価",
            "^GSPC" to "S&P 500",
            "JPY=X" to "米ドル/円",
        )

    val sectorBySymbol: Map<String, String> =
        presets.filter { it.sector.isNotBlank() }.associate { it.symbol to it.sector }
}

class StockRepository(
    private val yahooClient: YahooFinanceClient,
    private val alphaVantageClient: AlphaVantageClient,
    private val storage: UserDataStorage,
    private val onAfterRefresh: (suspend (PersistedUserData, Map<String, StockQuote>, Double) -> Unit)? = null,
) {
    companion object {
        val MARKET_INDICES = listOf("^N225", "^GSPC", "JPY=X")
        const val DEFAULT_USD_JPY = 152.0
    }

    private val _userData = MutableStateFlow<PersistedUserData?>(null)
    val userData: StateFlow<PersistedUserData?> = _userData.asStateFlow()

    private val _quotes = MutableStateFlow<Map<String, StockQuote>>(emptyMap())
    val quotes: StateFlow<Map<String, StockQuote>> = _quotes.asStateFlow()

    private val _usdJpyRate = MutableStateFlow(DEFAULT_USD_JPY)
    val usdJpyRate: StateFlow<Double> = _usdJpyRate.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val chartCache = mutableMapOf<Pair<String, ChartRange>, StockChartData>()

    suspend fun initialize() {
        if (_userData.value == null) {
            _userData.value = storage.load()
        }
        refreshAllQuotes()
    }

    suspend fun refreshAllQuotes() {
        val currentData = requireUserData()
        _isRefreshing.value = true
        _lastSyncError.value = null

        val allSymbols = (MARKET_INDICES + currentData.watchlistSymbols + currentData.holdings.map { it.symbol })
            .distinct()

        var failureCount = 0
        var lastErrorMsg: String? = null

        try {
            val fetched = coroutineScope {
                allSymbols.map { symbol ->
                    async {
                        runCatching {
                            fetchQuoteInternal(symbol, currentData.settings)
                        }.onFailure { err ->
                            failureCount++
                            lastErrorMsg = err.message
                        }.getOrNull()
                    }
                }.awaitAll().filterNotNull()
            }

            if (fetched.isNotEmpty()) {
                _quotes.update { existing ->
                    val mutable = existing.toMutableMap()
                    fetched.forEach { chartData ->
                        val quote = decorateQuoteName(chartData.quote)
                        mutable[quote.symbol] = quote
                        chartCache[quote.symbol to ChartRange.ONE_MONTH] = chartData.copy(quote = quote)
                    }
                    mutable
                }
                fetched.firstOrNull { it.quote.symbol == "JPY=X" }?.let { fx ->
                    if (fx.quote.currentPrice > 50.0) {
                        _usdJpyRate.value = fx.quote.currentPrice
                    }
                }
                recordDailySnapshot()
            }

            if (failureCount > 0 && fetched.isEmpty()) {
                _lastSyncError.value = "株価APIへの接続に失敗しました (${lastErrorMsg ?: "ネットワーク未接続"})"
            } else if (failureCount > 0) {
                _lastSyncError.value = "一部銘柄の取得に失敗しました ($failureCount 件)"
            }

            onAfterRefresh?.invoke(requireUserData(), _quotes.value, _usdJpyRate.value)
        } finally {
            _isRefreshing.value = false
        }
    }

    suspend fun fetchStockChart(symbol: String, range: ChartRange): Result<StockChartData> {
        val settings = _userData.value?.settings ?: AppSettings()
        return runCatching {
            val useAlphaVantage = settings.apiProvider == ApiProvider.ALPHA_VANTAGE &&
                settings.alphaVantageApiKey.isNotBlank() &&
                !symbol.startsWith("^") &&
                !symbol.endsWith("=X")

            val chart = if (useAlphaVantage) {
                alphaVantageClient.fetchDailyChart(symbol, settings.alphaVantageApiKey, range)
            } else {
                yahooClient.fetchChart(symbol, range, includeDividends = true)
            }
            val decorated = chart.copy(quote = decorateQuoteName(chart.quote))
            chartCache[symbol to range] = decorated
            _quotes.update { existing ->
                val prev = existing[symbol]
                val mergedQuote = if (decorated.quote.annualDividendPerShare == null && prev?.annualDividendPerShare != null) {
                    decorated.quote.copy(
                        annualDividendPerShare = prev.annualDividendPerShare,
                        dividendMonths = prev.dividendMonths,
                    )
                } else {
                    decorated.quote
                }
                existing + (symbol to mergedQuote)
            }
            decorated
        }.recoverCatching { error ->
            val cached = chartCache[symbol to range]
            if (cached != null) {
                cached.copy(quote = cached.quote.copy(isLive = false))
            } else {
                throw error
            }
        }
    }

    suspend fun searchStocks(query: String): Result<List<StockSearchResult>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.success(PopularStockCatalog.presets)

        val localMatches = filterLocalCatalog(trimmed)
        val autoJpCandidates = buildJapaneseCodeSuggestions(trimmed)

        val settings = _userData.value?.settings ?: AppSettings()
        return runCatching {
            val remote = if (settings.apiProvider == ApiProvider.ALPHA_VANTAGE &&
                settings.alphaVantageApiKey.isNotBlank()
            ) {
                alphaVantageClient.searchSymbols(trimmed, settings.alphaVantageApiKey)
            } else {
                val primary = yahooClient.searchSymbols(trimmed)
                val jpExtra = if (looksLikeJapaneseCode(trimmed) && !trimmed.uppercase().endsWith(".T")) {
                    runCatching { yahooClient.searchSymbols("${trimmed.uppercase()}.T") }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                (jpExtra + primary)
            }
            val combined = (localMatches + remote + autoJpCandidates)
                .distinctBy { it.symbol.uppercase() }
            combined
        }.recoverCatching { err ->
            val fallback = (localMatches + autoJpCandidates).distinctBy { it.symbol.uppercase() }
            if (fallback.isNotEmpty()) fallback else throw err
        }
    }

    private fun looksLikeJapaneseCode(q: String): Boolean {
        val s = q.trim().uppercase()
        return s.length == 4 && (s.all { it.isDigit() } || (s.first().isDigit() && s.last().isLetter()))
    }

    private fun buildJapaneseCodeSuggestions(query: String): List<StockSearchResult> {
        val s = query.trim().uppercase()
        if (!looksLikeJapaneseCode(s)) return emptyList()
        val sym = "$s.T"
        val known = PopularStockCatalog.presets.firstOrNull { it.symbol == sym }
        return if (known != null) {
            listOf(known)
        } else {
            listOf(StockSearchResult(sym, "東証銘柄 ($sym)", "Tokyo Stock Exchange $sym", "東証 (自動補完)"))
        }
    }

    private suspend fun requireUserData(): PersistedUserData =
        _userData.value ?: storage.load().also { _userData.value = it }

    suspend fun addToWatchlist(symbol: String) {
        val normalized = normalizeInputSymbol(symbol)
        if (normalized.isEmpty()) return
        val current = requireUserData()
        if (normalized in current.watchlistSymbols) return
        val updated = current.copy(watchlistSymbols = current.watchlistSymbols + normalized)
        persist(updated)
        runCatching {
            fetchStockChart(normalized, ChartRange.ONE_MONTH)
        }
    }

    suspend fun removeFromWatchlist(symbol: String) {
        val current = requireUserData()
        val updated = current.copy(
            watchlistSymbols = current.watchlistSymbols.filterNot { it.equals(symbol, ignoreCase = true) },
        )
        persist(updated)
    }

    suspend fun upsertHolding(
        id: String?,
        symbol: String,
        name: String,
        shares: Double,
        averageCost: Double,
        currency: String,
        note: String,
        accountType: AccountType = AccountType.SPECIFIC,
        sector: String = "",
        annualDividendPerShare: Double = 0.0,
        dividendMonths: List<Int> = emptyList(),
    ) {
        val current = requireUserData()
        val normalizedSymbol = normalizeInputSymbol(symbol)
        val finalName = name.trim().ifEmpty {
            _quotes.value[normalizedSymbol]?.name
                ?: PopularStockCatalog.displayNameOverrides[normalizedSymbol]
                ?: normalizedSymbol
        }
        val resolvedSector = sector.trim().ifEmpty {
            PopularStockCatalog.sectorBySymbol[normalizedSymbol] ?: ""
        }
        val item = PortfolioHolding(
            id = id ?: UUID.randomUUID().toString(),
            symbol = normalizedSymbol,
            name = finalName,
            shares = shares,
            averageCost = averageCost,
            currency = currency.uppercase(),
            note = note.trim(),
            accountType = accountType,
            sector = resolvedSector,
            annualDividendPerShare = annualDividendPerShare,
            dividendMonths = dividendMonths,
        )
        val newList = if (id == null) {
            current.holdings + item
        } else {
            current.holdings.map { if (it.id == id) item else it }
        }
        persist(current.copy(holdings = newList))
        if (_quotes.value[normalizedSymbol] == null) {
            runCatching { fetchStockChart(normalizedSymbol, ChartRange.ONE_MONTH) }
        }
        recordDailySnapshot()
    }

    suspend fun deleteHolding(id: String) {
        val current = requireUserData()
        persist(current.copy(holdings = current.holdings.filterNot { it.id == id }))
        recordDailySnapshot()
    }

    suspend fun saveThesisNote(
        symbol: String,
        thesis: String,
        targetSellPrice: Double?,
        stopLossPrice: Double?,
    ) {
        val current = requireUserData()
        val norm = normalizeInputSymbol(symbol)
        val filtered = current.thesisNotes.filterNot { it.symbol.equals(norm, ignoreCase = true) }
        val updatedNotes = if (thesis.isBlank() && targetSellPrice == null && stopLossPrice == null) {
            filtered
        } else {
            filtered + StockThesisNote(
                symbol = norm,
                thesis = thesis.trim(),
                targetSellPrice = targetSellPrice,
                stopLossPrice = stopLossPrice,
            )
        }
        persist(current.copy(thesisNotes = updatedNotes))
    }

    suspend fun addPriceAlert(
        symbol: String,
        name: String,
        conditionType: AlertConditionType,
        threshold: Double,
        currency: String,
    ) {
        val current = requireUserData()
        val norm = normalizeInputSymbol(symbol)
        val alert = PriceAlert(
            id = UUID.randomUUID().toString(),
            symbol = norm,
            name = name.ifBlank { PopularStockCatalog.displayNameOverrides[norm] ?: norm },
            conditionType = conditionType,
            threshold = threshold,
            currency = currency,
            enabled = true,
        )
        persist(current.copy(alerts = current.alerts + alert))
    }

    suspend fun togglePriceAlert(id: String, enabled: Boolean) {
        val current = requireUserData()
        val updated = current.alerts.map { if (it.id == id) it.copy(enabled = enabled) else it }
        persist(current.copy(alerts = updated))
    }

    suspend fun deletePriceAlert(id: String) {
        val current = requireUserData()
        persist(current.copy(alerts = current.alerts.filterNot { it.id == id }))
    }

    suspend fun markAlertsTriggered(triggeredIds: Set<String>, nowEpochMs: Long) {
        if (triggeredIds.isEmpty()) return
        val current = requireUserData()
        val updated = current.alerts.map { alert ->
            if (alert.id in triggeredIds) alert.copy(lastTriggeredEpochMs = nowEpochMs) else alert
        }
        persist(current.copy(alerts = updated))
    }

    suspend fun updateSettings(settings: AppSettings) {
        val current = requireUserData()
        persist(current.copy(settings = settings))
    }

    suspend fun importJsonBackup(rawJson: String): Result<Unit> = runCatching {
        val decoded = PortfolioBackupManager.importJson(rawJson)
        persist(decoded)
        refreshAllQuotes()
    }

    suspend fun importHoldingsCsv(rawCsv: String, replaceExisting: Boolean): Result<Int> = runCatching {
        val parsed = PortfolioBackupManager.parseBrokerageHoldingsCsv(rawCsv)
        if (parsed.isEmpty()) {
            throw IllegalArgumentException("有効な保有銘柄行が見つかりませんでした。銘柄コード・株数・取得単価列を確認してください。")
        }
        val current = requireUserData()
        val mergedHoldings = if (replaceExisting) parsed else current.holdings + parsed
        val newWatchlist = (current.watchlistSymbols + parsed.map { it.symbol }).distinct()
        persist(current.copy(holdings = mergedHoldings, watchlistSymbols = newWatchlist))
        refreshAllQuotes()
        parsed.size
    }

    fun exportJsonBackup(): String? = _userData.value?.let { PortfolioBackupManager.exportJson(it) }

    fun exportHoldingsCsv(): String? = _userData.value?.let { PortfolioBackupManager.exportHoldingsCsv(it.holdings) }

    fun clearChartCache() {
        chartCache.clear()
    }

    private suspend fun recordDailySnapshot() {
        val current = _userData.value ?: return
        if (current.holdings.isEmpty()) return
        val summary = PortfolioCalculator.calculateSummary(
            holdings = current.holdings,
            quotes = _quotes.value,
            usdJpyRate = _usdJpyRate.value,
        )
        if (summary.totalMarketValueJpy <= 0.0) return
        val today = LocalDate.now(ZoneId.of("Asia/Tokyo")).toEpochDay()
        val snap = PortfolioSnapshot(
            epochDay = today,
            totalValueJpy = summary.totalMarketValueJpy,
            totalCostJpy = summary.totalCostBasisJpy,
        )
        val existingIdx = current.snapshots.indexOfFirst { it.epochDay == today }
        val updatedSnapshots = if (existingIdx >= 0) {
            current.snapshots.toMutableList().apply { set(existingIdx, snap) }
        } else {
            (current.snapshots + snap).sortedBy { it.epochDay }.takeLast(365)
        }
        if (updatedSnapshots != current.snapshots) {
            persist(current.copy(snapshots = updatedSnapshots))
        }
    }

    private fun normalizeInputSymbol(raw: String): String {
        val trimmed = raw.trim().uppercase()
        return if (looksLikeJapaneseCode(trimmed)) "$trimmed.T" else trimmed
    }

    private suspend fun fetchQuoteInternal(symbol: String, settings: AppSettings): StockChartData {
        val useAlphaVantage = settings.apiProvider == ApiProvider.ALPHA_VANTAGE &&
            settings.alphaVantageApiKey.isNotBlank() &&
            !symbol.startsWith("^") &&
            !symbol.endsWith("=X")

        return if (useAlphaVantage) {
            alphaVantageClient.fetchDailyChart(symbol, settings.alphaVantageApiKey, ChartRange.ONE_MONTH)
        } else {
            yahooClient.fetchChart(symbol, ChartRange.ONE_MONTH)
        }
    }

    private fun decorateQuoteName(quote: StockQuote): StockQuote {
        val jpName = PopularStockCatalog.displayNameOverrides[quote.symbol]
        return if (jpName != null) quote.copy(name = jpName) else quote
    }

    private fun filterLocalCatalog(query: String): List<StockSearchResult> {
        val q = query.lowercase()
        return PopularStockCatalog.presets.filter {
            it.symbol.lowercase().contains(q) ||
                it.shortName.lowercase().contains(q) ||
                (it.longName?.lowercase()?.contains(q) == true) ||
                it.sector.lowercase().contains(q)
        }
    }

    private suspend fun persist(updated: PersistedUserData) {
        _userData.value = updated
        storage.save(updated)
    }
}
