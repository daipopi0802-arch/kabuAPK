package com.kabu.stocktracker.data.repository

import com.kabu.stocktracker.data.model.CandlePoint
import kotlin.math.sqrt

data class BollingerBandsResult(
    val middle: List<Double?>,
    val upper: List<Double?>,
    val lower: List<Double?>,
)

data class MacdResult(
    val macdLine: List<Double?>,
    val signalLine: List<Double?>,
    val histogram: List<Double?>,
)

data class IchimokuResult(
    val tenkan: List<Double?>,
    val kijun: List<Double?>,
    val spanA: List<Double?>,
    val spanB: List<Double?>,
)

object TechnicalIndicators {

    fun calculateSma(candles: List<CandlePoint>, period: Int): List<Double?> =
        calculateSmaFromDoubles(candles.map { it.close }, period)

    fun calculateSmaFromDoubles(values: List<Double>, period: Int): List<Double?> {
        if (period <= 0 || values.isEmpty()) return emptyList()
        val result = ArrayList<Double?>(values.size)
        var runningSum = 0.0
        for (i in values.indices) {
            runningSum += values[i]
            if (i >= period) runningSum -= values[i - period]
            result.add(if (i >= period - 1) runningSum / period else null)
        }
        return result
    }

    fun calculateEma(values: List<Double>, period: Int): List<Double?> {
        if (period <= 0 || values.isEmpty()) return emptyList()
        val result = MutableList<Double?>(values.size) { null }
        if (values.size < period) return result

        val multiplier = 2.0 / (period + 1.0)
        var ema = values.take(period).average()
        result[period - 1] = ema
        for (i in period until values.size) {
            ema = (values[i] - ema) * multiplier + ema
            result[i] = ema
        }
        return result
    }

    fun calculateBollingerBands(
        candles: List<CandlePoint>,
        period: Int = 20,
        stdDevMultiplier: Double = 2.0,
    ): BollingerBandsResult {
        val closes = candles.map { it.close }
        val middle = calculateSmaFromDoubles(closes, period)
        val upper = MutableList<Double?>(closes.size) { null }
        val lower = MutableList<Double?>(closes.size) { null }

        if (period > 0 && closes.size >= period) {
            for (i in (period - 1) until closes.size) {
                val mean = middle[i] ?: continue
                var varianceSum = 0.0
                for (j in (i - period + 1)..i) {
                    val diff = closes[j] - mean
                    varianceSum += diff * diff
                }
                val stdDev = sqrt(varianceSum / period)
                upper[i] = mean + stdDevMultiplier * stdDev
                lower[i] = mean - stdDevMultiplier * stdDev
            }
        }
        return BollingerBandsResult(middle = middle, upper = upper, lower = lower)
    }

    fun calculateRsi(candles: List<CandlePoint>, period: Int = 14): List<Double?> {
        val closes = candles.map { it.close }
        val result = MutableList<Double?>(closes.size) { null }
        if (period <= 0 || closes.size <= period) return result

        var gainSum = 0.0
        var lossSum = 0.0
        for (i in 1..period) {
            val change = closes[i] - closes[i - 1]
            if (change >= 0) gainSum += change else lossSum += -change
        }

        var avgGain = gainSum / period
        var avgLoss = lossSum / period
        result[period] = computeRsiValue(avgGain, avgLoss)

        for (i in (period + 1) until closes.size) {
            val change = closes[i] - closes[i - 1]
            val gain = if (change > 0) change else 0.0
            val loss = if (change < 0) -change else 0.0
            avgGain = ((avgGain * (period - 1)) + gain) / period
            avgLoss = ((avgLoss * (period - 1)) + loss) / period
            result[i] = computeRsiValue(avgGain, avgLoss)
        }
        return result
    }

    private fun computeRsiValue(avgGain: Double, avgLoss: Double): Double {
        if (avgLoss == 0.0) return if (avgGain == 0.0) 50.0 else 100.0
        val rs = avgGain / avgLoss
        return 100.0 - (100.0 / (1.0 + rs))
    }

    fun calculateMacd(
        candles: List<CandlePoint>,
        fastPeriod: Int = 12,
        slowPeriod: Int = 26,
        signalPeriod: Int = 9,
    ): MacdResult {
        val closes = candles.map { it.close }
        val fastEma = calculateEma(closes, fastPeriod)
        val slowEma = calculateEma(closes, slowPeriod)

        val macdLine = MutableList<Double?>(closes.size) { null }
        val validMacdValues = mutableListOf<Double>()
        val validMacdIndices = mutableListOf<Int>()

        for (i in closes.indices) {
            val f = fastEma.getOrNull(i)
            val s = slowEma.getOrNull(i)
            if (f != null && s != null) {
                val diff = f - s
                macdLine[i] = diff
                validMacdValues.add(diff)
                validMacdIndices.add(i)
            }
        }

        val signalLine = MutableList<Double?>(closes.size) { null }
        val histogram = MutableList<Double?>(closes.size) { null }
        val signalEma = calculateEma(validMacdValues, signalPeriod)

        for (k in validMacdIndices.indices) {
            val idx = validMacdIndices[k]
            val sig = signalEma.getOrNull(k)
            val macdVal = macdLine[idx]
            if (sig != null && macdVal != null) {
                signalLine[idx] = sig
                histogram[idx] = macdVal - sig
            }
        }

        return MacdResult(macdLine = macdLine, signalLine = signalLine, histogram = histogram)
    }

    fun calculateIchimokuCloud(
        candles: List<CandlePoint>,
        conversionPeriod: Int = 9,
        basePeriod: Int = 26,
        spanBPeriod: Int = 52,
        displacement: Int = 26,
    ): IchimokuResult {
        val n = candles.size
        val tenkan = MutableList<Double?>(n) { null }
        val kijun = MutableList<Double?>(n) { null }
        val spanA = MutableList<Double?>(n) { null }
        val spanB = MutableList<Double?>(n) { null }

        fun midpoint(endIdx: Int, period: Int): Double? {
            if (endIdx < period - 1) return null
            var maxH = Double.NEGATIVE_INFINITY
            var minL = Double.POSITIVE_INFINITY
            for (j in (endIdx - period + 1)..endIdx) {
                if (candles[j].high > maxH) maxH = candles[j].high
                if (candles[j].low < minL) minL = candles[j].low
            }
            return (maxH + minL) / 2.0
        }

        for (i in 0 until n) {
            tenkan[i] = midpoint(i, conversionPeriod)
            kijun[i] = midpoint(i, basePeriod)
            val t = tenkan[i]
            val k = kijun[i]
            val targetIdx = i + displacement - 1
            if (targetIdx in 0 until n && t != null && k != null) {
                spanA[targetIdx] = (t + k) / 2.0
            }
            val spanBMid = midpoint(i, spanBPeriod)
            if (targetIdx in 0 until n && spanBMid != null) {
                spanB[targetIdx] = spanBMid
            }
        }

        return IchimokuResult(tenkan = tenkan, kijun = kijun, spanA = spanA, spanB = spanB)
    }

    /**
     * 銘柄とベンチマークを先頭基準からの騰落率 (%) に正規化して返す。
     */
    fun normalizeBenchmarkComparison(
        primary: List<CandlePoint>,
        benchmark: List<CandlePoint>,
    ): Pair<List<Double>, List<Double?>> {
        if (primary.isEmpty()) return emptyList<Double>() to emptyList()
        val basePrimary = primary.first().close.takeIf { it > 0.0 } ?: 1.0
        val primaryPct = primary.map { ((it.close - basePrimary) / basePrimary) * 100.0 }

        if (benchmark.isEmpty()) return primaryPct to List(primary.size) { null }

        var bIdx = 0
        val matched = ArrayList<Double?>(primary.size)
        var baseBench: Double? = null

        for (p in primary) {
            while (bIdx + 1 < benchmark.size && benchmark[bIdx + 1].timestampSec <= p.timestampSec) {
                bIdx++
            }
            val benchCandle = benchmark[bIdx]
            if (baseBench == null && benchCandle.close > 0.0) {
                baseBench = benchCandle.close
            }
            val b0 = baseBench
            if (b0 != null && b0 > 0.0) {
                matched.add(((benchCandle.close - b0) / b0) * 100.0)
            } else {
                matched.add(null)
            }
        }
        return primaryPct to matched
    }
}
