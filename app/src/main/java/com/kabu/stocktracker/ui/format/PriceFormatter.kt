package com.kabu.stocktracker.ui.format

import com.kabu.stocktracker.data.model.ChartRange
import java.text.DecimalFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object PriceFormatter {
    private val intFormat = DecimalFormat("#,##0")
    private val oneDecFormat = DecimalFormat("#,##0.0")
    private val twoDecFormat = DecimalFormat("#,##0.00")

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.JAPAN)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("MM/dd", Locale.JAPAN)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.JAPAN)
    private val zoneId = ZoneId.of("Asia/Tokyo")

    fun formatPrice(value: Double, currency: String): String = when {
        currency.equals("JPY", ignoreCase = true) -> {
            if (abs(value) >= 1000.0) "¥${intFormat.format(value)}" else "¥${oneDecFormat.format(value)}"
        }
        currency.equals("USD", ignoreCase = true) -> "$${twoDecFormat.format(value)}"
        else -> twoDecFormat.format(value)
    }

    fun formatSignedPrice(value: Double, currency: String): String {
        val sign = if (value > 0) "+" else if (value < 0) "-" else ""
        val absFormatted = formatPrice(abs(value), currency)
        return "$sign$absFormatted"
    }

    fun formatSignedPercent(percent: Double): String {
        val sign = if (percent > 0) "+" else ""
        return "$sign${String.format(Locale.US, "%.2f", percent)}%"
    }

    fun formatJpy(value: Double): String = "¥${intFormat.format(value)}"

    fun formatSignedJpy(value: Double): String {
        val sign = if (value > 0) "+" else if (value < 0) "-" else ""
        return "${sign}¥${intFormat.format(abs(value))}"
    }

    fun formatShares(shares: Double): String {
        return if (shares % 1.0 == 0.0) {
            intFormat.format(shares)
        } else {
            twoDecFormat.format(shares)
        }
    }

    fun formatVolume(volume: Long?): String {
        if (volume == null || volume <= 0L) return "-"
        return when {
            volume >= 100_000_000L -> String.format(Locale.US, "%.2f億", volume / 100_000_000.0)
            volume >= 10_000L -> String.format(Locale.US, "%.1f万", volume / 10_000.0)
            else -> intFormat.format(volume)
        }
    }

    fun formatTimestamp(epochSec: Long, range: ChartRange): String {
        val instant = Instant.ofEpochSecond(epochSec).atZone(zoneId)
        return when (range) {
            ChartRange.ONE_DAY, ChartRange.FIVE_DAYS -> dateTimeFormatter.format(instant)
            else -> dateFormatter.format(instant)
        }
    }

    fun formatAxisTimestamp(epochSec: Long, range: ChartRange): String {
        val instant = Instant.ofEpochSecond(epochSec).atZone(zoneId)
        return when (range) {
            ChartRange.ONE_DAY -> DateTimeFormatter.ofPattern("HH:mm", Locale.JAPAN).format(instant)
            ChartRange.FIVE_DAYS -> dateTimeFormatter.format(instant)
            else -> shortDateFormatter.format(instant)
        }
    }
}
