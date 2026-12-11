package com.kabu.stocktracker.alerts

import com.kabu.stocktracker.data.model.AlertConditionType
import com.kabu.stocktracker.data.model.PriceAlert
import com.kabu.stocktracker.data.model.StockQuote
import com.kabu.stocktracker.ui.format.PriceFormatter
import kotlin.math.abs

data class TriggeredAlert(
    val alert: PriceAlert,
    val quote: StockQuote,
    val message: String,
)

object PriceAlertEvaluator {
    const val COOLDOWN_MS = 4L * 60L * 60L * 1000L

    fun evaluate(
        alerts: List<PriceAlert>,
        quotes: Map<String, StockQuote>,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): List<TriggeredAlert> {
        return alerts.mapNotNull { alert ->
            if (!alert.enabled) return@mapNotNull null
            val last = alert.lastTriggeredEpochMs
            if (last != null && (nowEpochMs - last) < COOLDOWN_MS) return@mapNotNull null

            val quote = quotes[alert.symbol] ?: return@mapNotNull null
            val triggered = when (alert.conditionType) {
                AlertConditionType.PRICE_ABOVE -> quote.currentPrice >= alert.threshold
                AlertConditionType.PRICE_BELOW -> quote.currentPrice <= alert.threshold
                AlertConditionType.DAILY_RISE_PCT -> quote.changePercent >= alert.threshold
                AlertConditionType.DAILY_DROP_PCT -> quote.changePercent <= -abs(alert.threshold)
            }
            if (!triggered) return@mapNotNull null

            val priceText = PriceFormatter.formatPrice(quote.currentPrice, quote.currency)
            val pctText = PriceFormatter.formatSignedPercent(quote.changePercent)
            val msg = when (alert.conditionType) {
                AlertConditionType.PRICE_ABOVE ->
                    "${alert.symbol} (${alert.name}) が目標上値 ${PriceFormatter.formatPrice(alert.threshold, quote.currency)} 以上に到達 (現在 $priceText / $pctText)"
                AlertConditionType.PRICE_BELOW ->
                    "${alert.symbol} (${alert.name}) が目標下値 ${PriceFormatter.formatPrice(alert.threshold, quote.currency)} 以下に到達 (現在 $priceText / $pctText)"
                AlertConditionType.DAILY_RISE_PCT ->
                    "${alert.symbol} (${alert.name}) が前日比 $pctText 急騰 (現在 $priceText)"
                AlertConditionType.DAILY_DROP_PCT ->
                    "${alert.symbol} (${alert.name}) が前日比 $pctText 急落 (現在 $priceText)"
            }
            TriggeredAlert(alert = alert, quote = quote, message = msg)
        }
    }
}
