package com.kabu.stocktracker

import android.app.Application
import com.kabu.stocktracker.alerts.AlertNotificationHelper
import com.kabu.stocktracker.alerts.PriceAlertEvaluator
import com.kabu.stocktracker.alerts.PriceAlertWorker
import com.kabu.stocktracker.data.local.FileUserDataStorage
import com.kabu.stocktracker.data.remote.AlphaVantageClient
import com.kabu.stocktracker.data.remote.YahooFinanceClient
import com.kabu.stocktracker.data.repository.PortfolioCalculator
import com.kabu.stocktracker.data.repository.StockRepository
import com.kabu.stocktracker.widget.StockWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class StockPulseApp : Application() {
    lateinit var repository: StockRepository
        private set

    override fun onCreate() {
        super.onCreate()
        AlertNotificationHelper.ensureChannel(this)

        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        val storage = FileUserDataStorage(filesDir)

        lateinit var repoRef: StockRepository
        repoRef = StockRepository(
            yahooClient = YahooFinanceClient(okHttpClient),
            alphaVantageClient = AlphaVantageClient(okHttpClient),
            storage = storage,
            onAfterRefresh = { userData, quotes, usdJpyRate ->
                val summary = PortfolioCalculator.calculateSummary(
                    holdings = userData.holdings,
                    quotes = quotes,
                    usdJpyRate = usdJpyRate,
                )
                StockWidgetProvider.saveCacheAndNotify(
                    context = this@StockPulseApp,
                    totalValueJpy = summary.totalMarketValueJpy,
                    totalPnlJpy = summary.totalUnrealizedPnlJpy,
                    totalPnlPercent = summary.totalUnrealizedPnlPercent,
                    quotes = quotes,
                    convention = userData.settings.colorConvention,
                )

                val now = System.currentTimeMillis()
                val triggered = PriceAlertEvaluator.evaluate(userData.alerts, quotes, now)
                if (triggered.isNotEmpty()) {
                    triggered.forEach {
                        AlertNotificationHelper.postAlertNotification(this@StockPulseApp, it)
                    }
                    repoRef.markAlertsTriggered(triggered.map { it.alert.id }.toSet(), now)
                }
            },
        )
        repository = repoRef

        CoroutineScope(Dispatchers.IO).launch {
            val initial = storage.load()
            PriceAlertWorker.schedulePeriodic(
                this@StockPulseApp,
                initial.settings.backgroundAlertsEnabled,
            )
        }
    }
}
