package com.kabu.stocktracker.data.remote

import com.kabu.stocktracker.data.model.CandlePoint
import com.kabu.stocktracker.data.model.ChartRange
import com.kabu.stocktracker.data.model.DividendEvent
import com.kabu.stocktracker.data.model.StockChartData
import com.kabu.stocktracker.data.model.StockQuote
import com.kabu.stocktracker.data.model.StockSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId

class YahooFinanceClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = "https://query1.finance.yahoo.com",
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    suspend fun fetchChart(
        symbol: String,
        range: ChartRange,
        includeDividends: Boolean = false,
    ): StockChartData = withContext(Dispatchers.IO) {
        val encodedSymbol = URLEncoder.encode(symbol.trim(), StandardCharsets.UTF_8.name())
        val eventsParam = if (includeDividends || range == ChartRange.ONE_YEAR || range == ChartRange.FIVE_YEARS) {
            "&events=div"
        } else {
            ""
        }
        val url =
            "$baseUrl/v8/finance/chart/$encodedSymbol" +
                "?range=${range.yahooRange}&interval=${range.yahooInterval}&includePrePost=false$eventsParam"

        val body = executeGet(url)
        parseChartResponse(body, symbol, range)
    }

    suspend fun searchSymbols(query: String): List<StockSearchResult> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            val encodedQuery = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
            val url = "$baseUrl/v1/finance/search?q=$encodedQuery&quotesCount=14&newsCount=0"
            val body = executeGet(url)
            parseSearchResponse(body)
        }

    private fun executeGet(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
            )
            .header("Accept", "application/json")
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Yahoo Finance HTTP ${response.code}: ${response.message}")
            }
            return response.body?.string()
                ?: throw IOException("Yahoo Finance returned empty response body")
        }
    }

    internal fun parseChartResponse(
        jsonBody: String,
        requestedSymbol: String,
        range: ChartRange,
    ): StockChartData {
        val root = json.parseToJsonElement(jsonBody).jsonObject
        val chart = root["chart"]?.jsonObject
            ?: throw IOException("Missing 'chart' object in Yahoo Finance response")

        val errorObj = chart["error"]
        if (errorObj != null && errorObj !is JsonPrimitive) {
            val desc = errorObj.jsonObject["description"]?.jsonPrimitive?.content ?: "Unknown API error"
            throw IOException("Yahoo Finance error: $desc")
        }

        val resultArray = chart["result"]?.jsonArray
            ?: throw IOException("No chart results for $requestedSymbol")
        val result = resultArray.firstOrNull()?.jsonObject
            ?: throw IOException("Empty chart results for $requestedSymbol")

        val meta = result["meta"]?.jsonObject
            ?: throw IOException("Missing meta for $requestedSymbol")

        val symbol = meta.stringOrNull("symbol") ?: requestedSymbol
        val shortName = meta.stringOrNull("shortName")
            ?: meta.stringOrNull("longName")
            ?: symbol
        val currency = meta.stringOrNull("currency") ?: if (symbol.endsWith(".T")) "JPY" else "USD"
        val exchangeName = meta.stringOrNull("exchangeName") ?: ""

        val timestamps = result["timestamp"]?.jsonArray?.mapNotNull { it.jsonPrimitive.longOrNull }
            ?: emptyList()
        val indicators = result["indicators"]?.jsonObject
        val quoteIndicator = indicators?.get("quote")?.jsonArray?.firstOrNull()?.jsonObject

        val opens = quoteIndicator?.doubleList("open") ?: emptyList()
        val highs = quoteIndicator?.doubleList("high") ?: emptyList()
        val lows = quoteIndicator?.doubleList("low") ?: emptyList()
        val closes = quoteIndicator?.doubleList("close") ?: emptyList()
        val volumes = quoteIndicator?.longList("volume") ?: emptyList()

        val candles = buildList {
            for (i in timestamps.indices) {
                val closeVal = closes.getOrNull(i) ?: continue
                val openVal = opens.getOrNull(i) ?: closeVal
                val highVal = highs.getOrNull(i) ?: maxOf(openVal, closeVal)
                val lowVal = lows.getOrNull(i) ?: minOf(openVal, closeVal)
                val volVal = volumes.getOrNull(i) ?: 0L
                add(
                    CandlePoint(
                        timestampSec = timestamps[i],
                        open = openVal,
                        high = highVal,
                        low = lowVal,
                        close = closeVal,
                        volume = volVal,
                    ),
                )
            }
        }

        val dividends = parseDividends(result["events"] as? JsonObject)
        val latestTimestampSec = candles.lastOrNull()?.timestampSec ?: (System.currentTimeMillis() / 1000L)
        val oneYearAgoSec = latestTimestampSec - 365L * 24L * 3600L
        val trailingYearDividends = dividends.filter { it.timestampSec >= oneYearAgoSec }
        val annualDividend = trailingYearDividends.sumOf { it.amount }.takeIf { it > 0.0 }
        val dividendMonths = trailingYearDividends
            .map { Instant.ofEpochSecond(it.timestampSec).atZone(ZoneId.of("Asia/Tokyo")).monthValue }
            .distinct()
            .sorted()

        val regularPrice = meta.doubleOrNull("regularMarketPrice")
            ?: candles.lastOrNull()?.close
            ?: throw IOException("No price data for $symbol")

        val prevClose = meta.doubleOrNull("chartPreviousClose")
            ?: meta.doubleOrNull("previousClose")
            ?: candles.firstOrNull()?.open
            ?: regularPrice

        val quote = StockQuote(
            symbol = symbol,
            name = shortName,
            currency = currency,
            exchangeName = exchangeName,
            currentPrice = regularPrice,
            previousClose = prevClose,
            openPrice = meta.doubleOrNull("regularMarketOpen") ?: candles.lastOrNull()?.open,
            dayHigh = meta.doubleOrNull("regularMarketDayHigh") ?: candles.maxOfOrNull { it.high },
            dayLow = meta.doubleOrNull("regularMarketDayLow") ?: candles.minOfOrNull { it.low },
            volume = meta.longOrNull("regularMarketVolume") ?: candles.lastOrNull()?.volume,
            sparkline = candles.takeLast(24).map { it.close },
            annualDividendPerShare = annualDividend,
            dividendMonths = dividendMonths,
            isLive = true,
            lastUpdatedEpochMs = System.currentTimeMillis(),
        )

        return StockChartData(
            quote = quote,
            candles = candles,
            range = range,
            dividends = dividends,
        )
    }

    private fun parseDividends(eventsObj: JsonObject?): List<DividendEvent> {
        val divsObj = eventsObj?.get("dividends") as? JsonObject ?: return emptyList()
        return divsObj.values.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val amount = obj.doubleOrNull("amount") ?: return@mapNotNull null
            val date = obj.longOrNull("date") ?: return@mapNotNull null
            DividendEvent(timestampSec = date, amount = amount)
        }.sortedBy { it.timestampSec }
    }

    internal fun parseSearchResponse(jsonBody: String): List<StockSearchResult> {
        val root = json.parseToJsonElement(jsonBody).jsonObject
        val quotes = root["quotes"] as? JsonArray ?: return emptyList()
        val allowedTypes = setOf("EQUITY", "ETF", "INDEX", "CURRENCY", "CRYPTOCURRENCY")

        return quotes.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val symbol = obj.stringOrNull("symbol") ?: return@mapNotNull null
            val quoteType = obj.stringOrNull("quoteType") ?: "EQUITY"
            if (quoteType !in allowedTypes) return@mapNotNull null
            val shortName = obj.stringOrNull("shortname")
                ?: obj.stringOrNull("longname")
                ?: symbol
            StockSearchResult(
                symbol = symbol,
                shortName = shortName,
                longName = obj.stringOrNull("longname"),
                exchange = obj.stringOrNull("exchDisp") ?: obj.stringOrNull("exchange") ?: "",
                quoteType = quoteType,
                sector = obj.stringOrNull("sectorDisp") ?: obj.stringOrNull("sector") ?: "",
            )
        }
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val el = this[key] as? JsonPrimitive ?: return null
        return if (el.isString) el.content else null
    }

    private fun JsonObject.doubleOrNull(key: String): Double? {
        val el = this[key] as? JsonPrimitive ?: return null
        return el.doubleOrNull
    }

    private fun JsonObject.longOrNull(key: String): Long? {
        val el = this[key] as? JsonPrimitive ?: return null
        return el.longOrNull
    }

    private fun JsonObject.doubleList(key: String): List<Double?> {
        val arr = this[key] as? JsonArray ?: return emptyList()
        return arr.map { (it as? JsonPrimitive)?.doubleOrNull }
    }

    private fun JsonObject.longList(key: String): List<Long?> {
        val arr = this[key] as? JsonArray ?: return emptyList()
        return arr.map { (it as? JsonPrimitive)?.longOrNull }
    }
}
