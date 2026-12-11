package com.kabu.stocktracker.data.repository

import com.kabu.stocktracker.data.model.CandlePoint
import com.kabu.stocktracker.data.model.HoldingValuation
import com.kabu.stocktracker.data.model.PortfolioHolding
import com.kabu.stocktracker.data.model.PortfolioSummary
import com.kabu.stocktracker.data.model.StockQuote

object PortfolioCalculator {

    fun calculateSummary(
        holdings: List<PortfolioHolding>,
        quotes: Map<String, StockQuote>,
        usdJpyRate: Double,
    ): PortfolioSummary {
        val safeFx = if (usdJpyRate > 0.0) usdJpyRate else 150.0
        val monthlyTotals = DoubleArray(12) { 0.0 }

        val valuations = holdings.map { holding ->
            val quote = quotes[holding.symbol]
            val currency = quote?.currency ?: holding.currency
            val currentPrice = quote?.currentPrice
            val effectivePrice = currentPrice ?: holding.averageCost

            val marketValueNative = effectivePrice * holding.shares
            val costBasisNative = holding.averageCost * holding.shares
            val unrealizedPnlNative = marketValueNative - costBasisNative
            val unrealizedPnlPercent = if (costBasisNative > 0.0) {
                (unrealizedPnlNative / costBasisNative) * 100.0
            } else {
                0.0
            }

            val fxMultiplier = if (currency.equals("USD", ignoreCase = true)) safeFx else 1.0
            val marketValueJpy = marketValueNative * fxMultiplier
            val costBasisJpy = costBasisNative * fxMultiplier

            val annualDivPerShare = if (holding.annualDividendPerShare > 0.0) {
                holding.annualDividendPerShare
            } else {
                quote?.annualDividendPerShare ?: 0.0
            }

            val divMonths = when {
                holding.dividendMonths.isNotEmpty() -> holding.dividendMonths
                quote?.dividendMonths?.isNotEmpty() == true -> quote.dividendMonths
                currency.equals("JPY", ignoreCase = true) && annualDivPerShare > 0.0 -> listOf(3, 9)
                currency.equals("USD", ignoreCase = true) && annualDivPerShare > 0.0 -> listOf(3, 6, 9, 12)
                else -> emptyList()
            }

            val annualDivJpy = annualDivPerShare * holding.shares * fxMultiplier
            val yieldOnCost = if (holding.averageCost > 0.0 && annualDivPerShare > 0.0) {
                (annualDivPerShare / holding.averageCost) * 100.0
            } else {
                0.0
            }

            if (annualDivJpy > 0.0 && divMonths.isNotEmpty()) {
                val perPayment = annualDivJpy / divMonths.size
                divMonths.forEach { month ->
                    if (month in 1..12) {
                        monthlyTotals[month - 1] += perPayment
                    }
                }
            }

            HoldingValuation(
                holding = holding,
                currentPrice = currentPrice,
                quoteCurrency = currency,
                marketValueNative = marketValueNative,
                costBasisNative = costBasisNative,
                unrealizedPnlNative = unrealizedPnlNative,
                unrealizedPnlPercent = unrealizedPnlPercent,
                marketValueJpy = marketValueJpy,
                costBasisJpy = costBasisJpy,
                annualDividendPerShare = annualDivPerShare,
                dividendMonths = divMonths,
                annualDividendJpy = annualDivJpy,
                yieldOnCostPercent = yieldOnCost,
                isLive = quote?.isLive == true,
            )
        }

        val totalMarketValueJpy = valuations.sumOf { it.marketValueJpy }
        val totalCostBasisJpy = valuations.sumOf { it.costBasisJpy }
        val totalUnrealizedPnlJpy = totalMarketValueJpy - totalCostBasisJpy
        val totalUnrealizedPnlPercent = if (totalCostBasisJpy > 0.0) {
            (totalUnrealizedPnlJpy / totalCostBasisJpy) * 100.0
        } else {
            0.0
        }
        val totalAnnualDividendJpy = valuations.sumOf { it.annualDividendJpy }
        val avgYieldOnCost = if (totalCostBasisJpy > 0.0) {
            (totalAnnualDividendJpy / totalCostBasisJpy) * 100.0
        } else {
            0.0
        }

        return PortfolioSummary(
            valuations = valuations,
            totalMarketValueJpy = totalMarketValueJpy,
            totalCostBasisJpy = totalCostBasisJpy,
            totalUnrealizedPnlJpy = totalUnrealizedPnlJpy,
            totalUnrealizedPnlPercent = totalUnrealizedPnlPercent,
            totalAnnualDividendJpy = totalAnnualDividendJpy,
            averageYieldOnCostPercent = avgYieldOnCost,
            monthlyDividendsJpy = monthlyTotals.toList(),
            usdJpyRate = safeFx,
        )
    }

    fun calculateSma(candles: List<CandlePoint>, period: Int): List<Double?> =
        TechnicalIndicators.calculateSma(candles, period)
}
