package com.kabu.stocktracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.kabu.stocktracker.MainActivity
import com.kabu.stocktracker.R
import com.kabu.stocktracker.data.local.FileUserDataStorage
import com.kabu.stocktracker.data.model.ChartRange
import com.kabu.stocktracker.data.model.ColorConvention
import com.kabu.stocktracker.data.model.StockQuote
import com.kabu.stocktracker.data.remote.YahooFinanceClient
import com.kabu.stocktracker.data.repository.PortfolioCalculator
import com.kabu.stocktracker.data.repository.StockRepository
import com.kabu.stocktracker.ui.format.PriceFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@Serializable
data class WidgetSummaryCache(
    val totalValueJpy: Double = 0.0,
    val totalPnlJpy: Double = 0.0,
    val totalPnlPercent: Double = 0.0,
    val marketLine: String = "アプリを開いて株価を更新してください",
    val updatedAtText: String = "--:--",
    val isJapanRedUp: Boolean = true,
)

class StockWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (widgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    refreshAndPersistWidget(context)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.kabu.stocktracker.widget.ACTION_REFRESH"
        private const val CACHE_FILE = "stockpulse_widget_cache.json"
        private val json = Json { ignoreUnknownKeys = true }

        fun saveCacheAndNotify(
            context: Context,
            totalValueJpy: Double,
            totalPnlJpy: Double,
            totalPnlPercent: Double,
            quotes: Map<String, StockQuote>,
            convention: ColorConvention,
        ) {
            val nk = quotes["^N225"]
            val sp = quotes["^GSPC"]
            val fx = quotes["JPY=X"]

            val marketParts = buildList {
                nk?.let {
                    add("日経 ${PriceFormatter.formatJpy(it.currentPrice)} (${PriceFormatter.formatSignedPercent(it.changePercent)})")
                }
                sp?.let {
                    add("S&P ${String.format(Locale.US, "%,.0f", it.currentPrice)} (${PriceFormatter.formatSignedPercent(it.changePercent)})")
                }
                fx?.let {
                    add("ドル円 ${String.format(Locale.US, "%.2f", it.currentPrice)}")
                }
            }
            val marketLine = if (marketParts.isNotEmpty()) {
                marketParts.joinToString(" | ")
            } else {
                "アプリを開いて最新株価を取得"
            }

            val timeText = SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date())
            val cache = WidgetSummaryCache(
                totalValueJpy = totalValueJpy,
                totalPnlJpy = totalPnlJpy,
                totalPnlPercent = totalPnlPercent,
                marketLine = marketLine,
                updatedAtText = timeText,
                isJapanRedUp = convention == ColorConvention.JAPAN_RED_UP,
            )
            runCatching {
                File(context.filesDir, CACHE_FILE).writeText(json.encodeToString(cache))
            }

            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, StockWidgetProvider::class.java))
            for (id in ids) {
                updateSingleWidget(context, manager, id)
            }
        }

        private suspend fun refreshAndPersistWidget(context: Context) {
            val storage = FileUserDataStorage(context.filesDir)
            val userData = storage.load()
            val okHttp = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
            val yahoo = YahooFinanceClient(okHttp)

            val symbols = (StockRepository.MARKET_INDICES + userData.holdings.map { it.symbol }).distinct()
            val quotes = coroutineScope {
                symbols.map { symbol ->
                    async {
                        runCatching { yahoo.fetchChart(symbol, ChartRange.ONE_DAY).quote }.getOrNull()
                    }
                }.awaitAll().filterNotNull().associateBy { it.symbol }
            }
            val fx = quotes["JPY=X"]?.currentPrice ?: StockRepository.DEFAULT_USD_JPY
            val summary = PortfolioCalculator.calculateSummary(userData.holdings, quotes, fx)
            saveCacheAndNotify(
                context = context,
                totalValueJpy = summary.totalMarketValueJpy,
                totalPnlJpy = summary.totalUnrealizedPnlJpy,
                totalPnlPercent = summary.totalUnrealizedPnlPercent,
                quotes = quotes,
                convention = userData.settings.colorConvention,
            )
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
        ) {
            val cache = runCatching {
                val f = File(context.filesDir, CACHE_FILE)
                if (f.exists()) json.decodeFromString<WidgetSummaryCache>(f.readText()) else WidgetSummaryCache()
            }.getOrDefault(WidgetSummaryCache())

            val views = RemoteViews(context.packageName, R.layout.widget_stock_summary)
            views.setTextViewText(R.id.widget_total_value, PriceFormatter.formatJpy(cache.totalValueJpy))
            views.setTextViewText(
                R.id.widget_total_pnl,
                "評価損益 ${PriceFormatter.formatSignedJpy(cache.totalPnlJpy)} (${PriceFormatter.formatSignedPercent(cache.totalPnlPercent)})",
            )
            views.setTextViewText(R.id.widget_market_line, cache.marketLine)
            views.setTextViewText(R.id.widget_updated_at, cache.updatedAtText)

            val pnlColor = when {
                cache.totalPnlJpy > 0.0 -> if (cache.isJapanRedUp) Color.parseColor("#EF4444") else Color.parseColor("#10B981")
                cache.totalPnlJpy < 0.0 -> if (cache.isJapanRedUp) Color.parseColor("#10B981") else Color.parseColor("#EF4444")
                else -> Color.parseColor("#94A3B8")
            }
            views.setTextColor(R.id.widget_total_pnl, pnlColor)

            val launchIntent = Intent(context, MainActivity::class.java)
            val launchPending = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, launchPending)

            val refreshIntent = Intent(context, StockWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                1,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
