package com.kabu.stocktracker.data.model

import kotlinx.serialization.Serializable

enum class ChartRange(
    val label: String,
    val yahooRange: String,
    val yahooInterval: String,
) {
    ONE_DAY("1D", "1d", "5m"),
    FIVE_DAYS("5D", "5d", "15m"),
    ONE_MONTH("1M", "1mo", "1d"),
    THREE_MONTHS("3M", "3mo", "1d"),
    SIX_MONTHS("6M", "6mo", "1d"),
    ONE_YEAR("1Y", "1y", "1wk"),
    FIVE_YEARS("5Y", "5y", "1mo"),
}

data class CandlePoint(
    val timestampSec: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long,
)

data class DividendEvent(
    val timestampSec: Long,
    val amount: Double,
)

data class StockQuote(
    val symbol: String,
    val name: String,
    val currency: String,
    val exchangeName: String,
    val currentPrice: Double,
    val previousClose: Double,
    val openPrice: Double? = null,
    val dayHigh: Double? = null,
    val dayLow: Double? = null,
    val volume: Long? = null,
    val sparkline: List<Double> = emptyList(),
    val annualDividendPerShare: Double? = null,
    val dividendMonths: List<Int> = emptyList(),
    val isLive: Boolean = true,
    val lastUpdatedEpochMs: Long = System.currentTimeMillis(),
) {
    val changeAmount: Double
        get() = currentPrice - previousClose

    val changePercent: Double
        get() = if (previousClose > 0.0) (changeAmount / previousClose) * 100.0 else 0.0

    val dividendYieldPercent: Double?
        get() = if (annualDividendPerShare != null && annualDividendPerShare > 0.0 && currentPrice > 0.0) {
            (annualDividendPerShare / currentPrice) * 100.0
        } else {
            null
        }
}

data class StockChartData(
    val quote: StockQuote,
    val candles: List<CandlePoint>,
    val range: ChartRange,
    val dividends: List<DividendEvent> = emptyList(),
)

data class StockSearchResult(
    val symbol: String,
    val shortName: String,
    val longName: String? = null,
    val exchange: String = "",
    val quoteType: String = "EQUITY",
    val sector: String = "",
)

@Serializable
enum class AccountType(val label: String, val shortLabel: String) {
    NISA_GROWTH("NISA(成長投資枠)", "NISA成長"),
    NISA_TSUMITATE("NISA(つみたて)", "NISAつみ"),
    SPECIFIC("特定口座", "特定"),
    GENERAL("一般口座", "一般"),
}

@Serializable
data class PortfolioHolding(
    val id: String,
    val symbol: String,
    val name: String,
    val shares: Double,
    val averageCost: Double,
    val currency: String = "JPY",
    val note: String = "",
    val accountType: AccountType = AccountType.SPECIFIC,
    val sector: String = "",
    val annualDividendPerShare: Double = 0.0,
    val dividendMonths: List<Int> = emptyList(),
)

@Serializable
data class StockThesisNote(
    val symbol: String,
    val thesis: String = "",
    val targetSellPrice: Double? = null,
    val stopLossPrice: Double? = null,
)

@Serializable
enum class AlertConditionType(val label: String) {
    PRICE_ABOVE("指定価格以上"),
    PRICE_BELOW("指定価格以下"),
    DAILY_RISE_PCT("前日比上昇率(%)以上"),
    DAILY_DROP_PCT("前日比下落率(%)以上"),
}

@Serializable
data class PriceAlert(
    val id: String,
    val symbol: String,
    val name: String,
    val conditionType: AlertConditionType,
    val threshold: Double,
    val currency: String = "JPY",
    val enabled: Boolean = true,
    val lastTriggeredEpochMs: Long? = null,
)

@Serializable
data class PortfolioSnapshot(
    val epochDay: Long,
    val totalValueJpy: Double,
    val totalCostJpy: Double,
)

@Serializable
enum class ColorConvention {
    /** 日本市場スタイル: 上昇 = 赤 / 下落 = 緑 */
    JAPAN_RED_UP,

    /** 米国市場スタイル: 上昇 = 緑 / 下落 = 赤 */
    US_GREEN_UP,
}

@Serializable
enum class ApiProvider {
    YAHOO_FINANCE,
    ALPHA_VANTAGE,
}

@Serializable
data class AppSettings(
    val apiProvider: ApiProvider = ApiProvider.YAHOO_FINANCE,
    val alphaVantageApiKey: String = "",
    val colorConvention: ColorConvention = ColorConvention.JAPAN_RED_UP,
    val autoRefreshSeconds: Int = 60,
    val backgroundAlertsEnabled: Boolean = true,
)

@Serializable
data class PersistedUserData(
    val watchlistSymbols: List<String>,
    val holdings: List<PortfolioHolding>,
    val settings: AppSettings = AppSettings(),
    val snapshots: List<PortfolioSnapshot> = emptyList(),
    val alerts: List<PriceAlert> = emptyList(),
    val thesisNotes: List<StockThesisNote> = emptyList(),
)

data class HoldingValuation(
    val holding: PortfolioHolding,
    val currentPrice: Double?,
    val quoteCurrency: String,
    val marketValueNative: Double,
    val costBasisNative: Double,
    val unrealizedPnlNative: Double,
    val unrealizedPnlPercent: Double,
    val marketValueJpy: Double,
    val costBasisJpy: Double,
    val annualDividendPerShare: Double,
    val dividendMonths: List<Int>,
    val annualDividendJpy: Double,
    val yieldOnCostPercent: Double,
    val isLive: Boolean,
)

data class PortfolioSummary(
    val valuations: List<HoldingValuation>,
    val totalMarketValueJpy: Double,
    val totalCostBasisJpy: Double,
    val totalUnrealizedPnlJpy: Double,
    val totalUnrealizedPnlPercent: Double,
    val totalAnnualDividendJpy: Double,
    val averageYieldOnCostPercent: Double,
    val monthlyDividendsJpy: List<Double>,
    val usdJpyRate: Double,
)
