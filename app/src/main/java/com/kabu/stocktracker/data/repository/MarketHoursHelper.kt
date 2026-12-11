package com.kabu.stocktracker.data.repository

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

enum class MarketOpenState(val label: String) {
    OPEN("取引中"),
    LUNCH_BREAK("昼休み"),
    CLOSED("閉場中"),
}

data class MarketSessionStatus(
    val marketName: String,
    val state: MarketOpenState,
    val detail: String,
)

object MarketHoursHelper {
    private val tokyoZone = ZoneId.of("Asia/Tokyo")
    private val nyZone = ZoneId.of("America/New_York")

    fun getTokyoMarketStatus(now: Instant = Instant.now()): MarketSessionStatus {
        val zdt = now.atZone(tokyoZone)
        val dow = zdt.dayOfWeek
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return MarketSessionStatus("東証", MarketOpenState.CLOSED, "休場 (週末)")
        }
        val t = zdt.toLocalTime()
        val morningOpen = LocalTime.of(9, 0)
        val morningClose = LocalTime.of(11, 30)
        val afternoonOpen = LocalTime.of(12, 30)
        val afternoonClose = LocalTime.of(15, 30)

        return when {
            !t.isBefore(morningOpen) && t.isBefore(morningClose) ->
                MarketSessionStatus("東証", MarketOpenState.OPEN, "前場 9:00-11:30")
            !t.isBefore(morningClose) && t.isBefore(afternoonOpen) ->
                MarketSessionStatus("東証", MarketOpenState.LUNCH_BREAK, "昼休み 11:30-12:30")
            !t.isBefore(afternoonOpen) && t.isBefore(afternoonClose) ->
                MarketSessionStatus("東証", MarketOpenState.OPEN, "後場 12:30-15:30")
            else ->
                MarketSessionStatus("東証", MarketOpenState.CLOSED, "営業時間外 (9:00-15:30)")
        }
    }

    fun getUsMarketStatus(now: Instant = Instant.now()): MarketSessionStatus {
        val zdt = now.atZone(nyZone)
        val dow = zdt.dayOfWeek
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return MarketSessionStatus("米国", MarketOpenState.CLOSED, "休場 (週末)")
        }
        val t = zdt.toLocalTime()
        val open = LocalTime.of(9, 30)
        val close = LocalTime.of(16, 0)
        return if (!t.isBefore(open) && t.isBefore(close)) {
            MarketSessionStatus("米国", MarketOpenState.OPEN, "立会中 (NY 9:30-16:00)")
        } else {
            MarketSessionStatus("米国", MarketOpenState.CLOSED, "閉場中 (NY 9:30-16:00)")
        }
    }

    fun getStatusForSymbol(symbol: String, now: Instant = Instant.now()): MarketSessionStatus? = when {
        symbol.endsWith(".T", ignoreCase = true) || symbol == "^N225" -> getTokyoMarketStatus(now)
        symbol.endsWith("=X", ignoreCase = true) -> null
        else -> getUsMarketStatus(now)
    }
}
