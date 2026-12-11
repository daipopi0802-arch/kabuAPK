package com.kabu.stocktracker.data.remote

import com.kabu.stocktracker.data.model.CandlePoint
import com.kabu.stocktracker.data.model.ChartRange
import com.kabu.stocktracker.data.model.StockChartData
import com.kabu.stocktracker.data.model.StockQuote
import com.kabu.stocktracker.data.model.StockSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.ZoneOffset

class AlphaVantageClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = "https://www.alphavantage.co",
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    suspend fun fetchDailyChart(
        symbol: String,
        apiKey: String,
        range: ChartRange = ChartRange.ONE_MONTH,
    ): StockChartData = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            throw IOException("Alpha Vantage APIキーが未設定です")
        }
        val encodedSymbol = URLEncoder.encode(symbol.trim(), StandardCharsets.UTF_8.name())
        val outputSize = if (range == ChartRange.ONE_YEAR || range == ChartRange.FIVE_YEARS) "full" else "compact"
        val url =
            "$baseUrl/query?function=TIME_SERIES_DAILY&symbol=$encodedSymbol&outputsize=$outputSize&apikey=$apiKey"
        val body = executeGet(url)
        parseDailySeries(body, symbol.trim(), range)
    }

    suspend fun searchSymbols(query: String, apiKey: String): List<StockSearchResult> =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank() || query.isBlank()) return@withContext emptyList()
            val encodedQuery = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
            val url = "$baseUrl/query?function=SYMBOL_SEARCH&keywords=$encodedQuery&apikey=$apiKey"
            val body = executeGet(url)
            parseSearchResponse(body)
        }

    private fun executeGet(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Alpha Vantage HTTP ${response.code}: ${response.message}")
            }
            return response.body?.string()
                ?: throw IOException("Alpha Vantage returned empty body")
        }
    }

    internal fun parseDailySeries(
        jsonBody: String,
        requestedSymbol: String,
        range: ChartRange,
    ): StockChartData {
        val root = json.parseToJsonElement(jsonBody).jsonObject

        val errorMessage = (root["Error Message"] as? JsonPrimitive)?.content
            ?: (root["Note"] as? JsonPrimitive)?.content
            ?: (root["Information"] as? JsonPrimitive)?.content
        if (errorMessage != null) {
            throw IOException("Alpha Vantage: $errorMessage")
        }

        val timeSeries = root["Time Series (Daily)"]?.jsonObject
            ?: throw IOException("Alpha Vantage: 日足データが見つかりませんでした ($requestedSymbol)")

        val allCandles = timeSeries.entries.mapNotNull { (dateStr, elem) ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val epochSec = runCatching {
                LocalDate.parse(dateStr).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
            }.getOrNull() ?: return@mapNotNull null

            val open = obj.parseDouble("1. open") ?: return@mapNotNull null
            val high = obj.parseDouble("2. high") ?: return@mapNotNull null
            val low = obj.parseDouble("3. low") ?: return@mapNotNull null
            val close = obj.parseDouble("4. close") ?: return@mapNotNull null
            val volume = obj.parseLong("5. volume") ?: 0L

            CandlePoint(
                timestampSec = epochSec,
                open = open,
                high = high,
                low = low,
                close = close,
                volume = volume,
            )
        }.sortedBy { it.timestampSec }

        if (allCandles.isEmpty()) {
            throw IOException("Alpha Vantage returned empty candles for $requestedSymbol")
        }

        val sliceCount = when (range) {
            ChartRange.ONE_DAY -> 2
            ChartRange.FIVE_DAYS -> 5
            ChartRange.ONE_MONTH -> 22
            ChartRange.THREE_MONTHS -> 66
            ChartRange.SIX_MONTHS -> 130
            ChartRange.ONE_YEAR -> 252
            ChartRange.FIVE_YEARS -> 1260
        }
        val candles = allCandles.takeLast(sliceCount)
        val latest = candles.last()
        val prev = if (candles.size >= 2) candles[candles.size - 2] else latest

        val currency = if (requestedSymbol.endsWith(".T", ignoreCase = true) ||
            requestedSymbol.endsWith(".TYO", ignoreCase = true)
        ) {
            "JPY"
        } else {
            "USD"
        }

        val quote = StockQuote(
            symbol = requestedSymbol,
            name = requestedSymbol,
            currency = currency,
            exchangeName = "Alpha Vantage",
            currentPrice = latest.close,
            previousClose = prev.close,
            openPrice = latest.open,
            dayHigh = latest.high,
            dayLow = latest.low,
            volume = latest.volume,
            sparkline = candles.takeLast(24).map { it.close },
            isLive = true,
            lastUpdatedEpochMs = System.currentTimeMillis(),
        )

        return StockChartData(
            quote = quote,
            candles = candles,
            range = range,
        )
    }

    internal fun parseSearchResponse(jsonBody: String): List<StockSearchResult> {
        val root = json.parseToJsonElement(jsonBody).jsonObject
        val matches = root["bestMatches"] as? JsonArray ?: return emptyList()
        return matches.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val symbol = obj["1. symbol"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val name = obj["2. name"]?.jsonPrimitive?.content ?: symbol
            val region = obj["4. region"]?.jsonPrimitive?.content ?: ""
            val type = obj["3. type"]?.jsonPrimitive?.content ?: "EQUITY"
            StockSearchResult(
                symbol = symbol,
                shortName = name,
                longName = name,
                exchange = region,
                quoteType = type,
            )
        }
    }

    private fun JsonObject.parseDouble(key: String): Double? =
        (this[key] as? JsonPrimitive)?.content?.toDoubleOrNull()

    private fun JsonObject.parseLong(key: String): Long? =
        (this[key] as? JsonPrimitive)?.content?.toLongOrNull()
}
