package com.kabu.stocktracker

import com.kabu.stocktracker.alerts.PriceAlertEvaluator
import com.kabu.stocktracker.data.local.PortfolioBackupManager
import com.kabu.stocktracker.data.local.UserDataStorage
import com.kabu.stocktracker.data.model.AccountType
import com.kabu.stocktracker.data.model.AlertConditionType
import com.kabu.stocktracker.data.model.AppSettings
import com.kabu.stocktracker.data.model.CandlePoint
import com.kabu.stocktracker.data.model.ChartRange
import com.kabu.stocktracker.data.model.PersistedUserData
import com.kabu.stocktracker.data.model.PortfolioHolding
import com.kabu.stocktracker.data.model.PriceAlert
import com.kabu.stocktracker.data.model.StockQuote
import com.kabu.stocktracker.data.remote.AlphaVantageClient
import com.kabu.stocktracker.data.remote.YahooFinanceClient
import com.kabu.stocktracker.data.repository.MarketHoursHelper
import com.kabu.stocktracker.data.repository.MarketOpenState
import com.kabu.stocktracker.data.repository.PortfolioCalculator
import com.kabu.stocktracker.data.repository.StockRepository
import com.kabu.stocktracker.data.repository.TechnicalIndicators
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.nio.charset.Charset
import java.time.ZonedDateTime
import java.time.ZoneId

class StockApiAndPortfolioTest {

    private class FakeStorage(
        private var data: PersistedUserData = PersistedUserData(
            watchlistSymbols = listOf("7203.T"),
            holdings = emptyList(),
            settings = AppSettings(),
        ),
    ) : UserDataStorage {
        override suspend fun load(): PersistedUserData = data
        override suspend fun save(data: PersistedUserData) {
            this.data = data
        }
    }

    @Test
    fun yahooChartParser_handlesNullBarsDividendsAndComputesChange() {
        val sampleJson = """
            {
              "chart": {
                "result": [
                  {
                    "meta": {
                      "currency": "JPY",
                      "symbol": "7203.T",
                      "exchangeName": "JPX",
                      "shortName": "TOYOTA MOTOR CORP",
                      "regularMarketPrice": 2850.0,
                      "chartPreviousClose": 2800.0
                    },
                    "timestamp": [1733875200, 1733961600, 1734048000],
                    "indicators": {
                      "quote": [
                        {
                          "open": [2790.0, null, 2820.0],
                          "high": [2815.0, null, 2860.0],
                          "low": [2785.0, null, 2810.0],
                          "close": [2810.0, null, 2850.0],
                          "volume": [1000000, null, 1500000]
                        }
                      ]
                    },
                    "events": {
                      "dividends": {
                        "1727654400": {"amount": 45.0, "date": 1727654400},
                        "1711843200": {"amount": 40.0, "date": 1711843200}
                      }
                    }
                  }
                ],
                "error": null
              }
            }
        """.trimIndent()

        val client = YahooFinanceClient(OkHttpClient())
        val parsed = client.parseChartResponse(sampleJson, "7203.T", ChartRange.ONE_YEAR)

        assertEquals("7203.T", parsed.quote.symbol)
        assertEquals("JPY", parsed.quote.currency)
        assertEquals(2850.0, parsed.quote.currentPrice, 0.001)
        assertEquals(50.0, parsed.quote.changeAmount, 0.001)
        assertEquals(2, parsed.candles.size)
        assertEquals(2, parsed.dividends.size)
        assertEquals(85.0, parsed.quote.annualDividendPerShare!!, 0.001)
        assertEquals(listOf(3, 9), parsed.quote.dividendMonths)
    }

    @Test(expected = IOException::class)
    fun yahooChartParser_throwsOnApiError() {
        val errorJson = """
            {
              "chart": {
                "result": null,
                "error": {
                  "code": "Not Found",
                  "description": "No data found, symbol may be delisted"
                }
              }
            }
        """.trimIndent()

        YahooFinanceClient(OkHttpClient()).parseChartResponse(errorJson, "INVALID", ChartRange.ONE_MONTH)
    }

    @Test
    fun alphaVantageParser_parsesDailySeriesSortedChronologically() {
        val sampleJson = """
            {
              "Time Series (Daily)": {
                "2026-12-10": {
                  "1. open": "225.00",
                  "2. high": "231.00",
                  "3. low": "224.00",
                  "4. close": "230.00",
                  "5. volume": "45000000"
                },
                "2026-12-09": {
                  "1. open": "220.00",
                  "2. high": "226.00",
                  "3. low": "219.50",
                  "4. close": "225.00",
                  "5. volume": "38000000"
                }
              }
            }
        """.trimIndent()

        val client = AlphaVantageClient(OkHttpClient())
        val chart = client.parseDailySeries(sampleJson, "AAPL", ChartRange.ONE_MONTH)

        assertEquals(2, chart.candles.size)
        assertTrue(chart.candles[0].timestampSec < chart.candles[1].timestampSec)
        assertEquals(230.0, chart.quote.currentPrice, 0.001)
        assertEquals(5.0, chart.quote.changeAmount, 0.001)
    }

    @Test
    fun portfolioCalculator_convertsUsdAndComputesDividendsAndPnl() {
        val holdings = listOf(
            PortfolioHolding(
                id = "1",
                symbol = "7203.T",
                name = "トヨタ",
                shares = 100.0,
                averageCost = 2500.0,
                currency = "JPY",
                accountType = AccountType.NISA_GROWTH,
                annualDividendPerShare = 90.0,
                dividendMonths = listOf(3, 9),
            ),
            PortfolioHolding(
                id = "2",
                symbol = "AAPL",
                name = "Apple",
                shares = 10.0,
                averageCost = 200.0,
                currency = "USD",
                accountType = AccountType.SPECIFIC,
                annualDividendPerShare = 1.0,
                dividendMonths = listOf(3, 6, 9, 12),
            ),
        )
        val quotes = mapOf(
            "7203.T" to StockQuote("7203.T", "トヨタ", "JPY", "JPX", 2800.0, 2750.0),
            "AAPL" to StockQuote("AAPL", "Apple", "USD", "NMS", 220.0, 215.0),
        )

        val summary = PortfolioCalculator.calculateSummary(holdings, quotes, usdJpyRate = 150.0)

        assertEquals(610_000.0, summary.totalMarketValueJpy, 0.01)
        assertEquals(550_000.0, summary.totalCostBasisJpy, 0.01)
        assertEquals(60_000.0, summary.totalUnrealizedPnlJpy, 0.01)
        // Toyota annual div = 9,000 JPY; Apple = 10 * 1.0 * 150 = 1,500 JPY -> total 10,500 JPY
        assertEquals(10_500.0, summary.totalAnnualDividendJpy, 0.01)
        // March (index 2): 4500 + 375 = 4875
        assertEquals(4_875.0, summary.monthlyDividendsJpy[2], 0.01)
    }

    @Test
    fun technicalIndicators_computeSmaBollingerRsiMacdIchimoku() {
        val candles = (1..60).map { i ->
            val base = 100.0 + i * 1.5 + (if (i % 3 == 0) 2.0 else -1.0)
            CandlePoint(i.toLong() * 86400L, base - 1.0, base + 2.0, base - 2.0, base, 1000L * i)
        }

        val sma5 = TechnicalIndicators.calculateSma(candles, 5)
        assertEquals(60, sma5.size)
        assertNull(sma5[3])
        assertNotNull(sma5[4])

        val bb = TechnicalIndicators.calculateBollingerBands(candles, 20, 2.0)
        assertNotNull(bb.upper.last())
        assertNotNull(bb.lower.last())
        assertTrue(bb.upper.last()!! > bb.middle.last()!!)
        assertTrue(bb.lower.last()!! < bb.middle.last()!!)

        val rsi = TechnicalIndicators.calculateRsi(candles, 14)
        val lastRsi = rsi.last()!!
        assertTrue(lastRsi in 0.0..100.0)

        val macd = TechnicalIndicators.calculateMacd(candles)
        assertNotNull(macd.macdLine.last())
        assertNotNull(macd.signalLine.last())
        assertNotNull(macd.histogram.last())

        val ichi = TechnicalIndicators.calculateIchimokuCloud(candles)
        assertNotNull(ichi.spanA.last())
    }

    @Test
    fun benchmarkNormalization_alignsTimestampsAndStartsAtZeroPercent() {
        val primary = listOf(
            CandlePoint(100, 100.0, 100.0, 100.0, 100.0, 10),
            CandlePoint(200, 110.0, 110.0, 110.0, 110.0, 10),
        )
        val bench = listOf(
            CandlePoint(90, 200.0, 200.0, 200.0, 200.0, 10),
            CandlePoint(200, 210.0, 210.0, 210.0, 210.0, 10),
        )
        val (pPct, bPct) = TechnicalIndicators.normalizeBenchmarkComparison(primary, bench)
        assertEquals(0.0, pPct[0], 0.001)
        assertEquals(10.0, pPct[1], 0.001)
        assertEquals(0.0, bPct[0]!!, 0.001)
        assertEquals(5.0, bPct[1]!!, 0.001)
    }

    @Test
    fun brokerageCsvParser_parsesShiftJisAndAutoAppendsDotT() {
        val csv = """
            SBI証券 保有証券一覧
            銘柄コード,銘柄名,保有株数,平均取得単価,口座区分
            7203,トヨタ自動車,"100","2,650",NISA(成長投資枠)
            AAPL,Apple Inc.,5,210.00,特定口座
        """.trimIndent()

        val shiftJisBytes = csv.toByteArray(Charset.forName("MS932"))
        val decoded = PortfolioBackupManager.decodeBytesAutoCharset(shiftJisBytes)
        val parsed = PortfolioBackupManager.parseBrokerageHoldingsCsv(decoded)

        assertEquals(2, parsed.size)
        assertEquals("7203.T", parsed[0].symbol)
        assertEquals("JPY", parsed[0].currency)
        assertEquals(AccountType.NISA_GROWTH, parsed[0].accountType)
        assertEquals(2650.0, parsed[0].averageCost, 0.001)

        assertEquals("AAPL", parsed[1].symbol)
        assertEquals("USD", parsed[1].currency)
        assertEquals(AccountType.SPECIFIC, parsed[1].accountType)
    }

    @Test
    fun priceAlertEvaluator_triggersMatchingConditionsAndRespectsCooldown() {
        val alerts = listOf(
            PriceAlert("a1", "7203.T", "トヨタ", AlertConditionType.PRICE_ABOVE, 3000.0),
            PriceAlert("a2", "AAPL", "Apple", AlertConditionType.DAILY_DROP_PCT, 5.0),
            PriceAlert(
                id = "a3",
                symbol = "NVDA",
                name = "NVIDIA",
                conditionType = AlertConditionType.PRICE_ABOVE,
                threshold = 100.0,
                lastTriggeredEpochMs = 1_000_000L,
            ),
        )
        val quotes = mapOf(
            "7203.T" to StockQuote("7203.T", "トヨタ", "JPY", "JPX", 3050.0, 2900.0),
            "AAPL" to StockQuote("AAPL", "Apple", "USD", "NMS", 190.0, 200.0), // -5.0%
            "NVDA" to StockQuote("NVDA", "NVIDIA", "USD", "NMS", 130.0, 120.0),
        )

        val triggered = PriceAlertEvaluator.evaluate(alerts, quotes, nowEpochMs = 1_500_000L)
        assertEquals(2, triggered.size)
        assertEquals(setOf("a1", "a2"), triggered.map { it.alert.id }.toSet())
    }

    @Test
    fun marketHoursHelper_reportsTokyoSessionsCorrectly() {
        val jst = ZoneId.of("Asia/Tokyo")
        val morning = ZonedDateTime.of(2026, 12, 11, 10, 0, 0, 0, jst).toInstant() // Friday 10:00
        val lunch = ZonedDateTime.of(2026, 12, 11, 12, 0, 0, 0, jst).toInstant() // Friday 12:00
        val weekend = ZonedDateTime.of(2026, 12, 12, 10, 0, 0, 0, jst).toInstant() // Saturday

        assertEquals(MarketOpenState.OPEN, MarketHoursHelper.getTokyoMarketStatus(morning).state)
        assertEquals(MarketOpenState.LUNCH_BREAK, MarketHoursHelper.getTokyoMarketStatus(lunch).state)
        assertEquals(MarketOpenState.CLOSED, MarketHoursHelper.getTokyoMarketStatus(weekend).state)
    }

    @Test
    fun repository_fetchesQuoteFromMockServerAndUpdatesPortfolioAndNotes() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val mockBody = """
                {
                  "chart": {
                    "result": [
                      {
                        "meta": {
                          "currency": "JPY",
                          "symbol": "7203.T",
                          "exchangeName": "JPX",
                          "shortName": "Toyota",
                          "regularMarketPrice": 2900.0,
                          "chartPreviousClose": 2800.0
                        },
                        "timestamp": [1733961600],
                        "indicators": {
                          "quote": [{"open": [2850.0], "high": [2910.0], "low": [2840.0], "close": [2900.0], "volume": [1000]}]
                        }
                      }
                    ],
                    "error": null
                  }
                }
            """.trimIndent()
            server.enqueue(MockResponse().setBody(mockBody).setResponseCode(200))

            val yahoo = YahooFinanceClient(OkHttpClient(), baseUrl = server.url("/").toString().trimEnd('/'))
            val alpha = AlphaVantageClient(OkHttpClient(), baseUrl = server.url("/").toString().trimEnd('/'))
            val repo = StockRepository(yahoo, alpha, FakeStorage())

            val result = repo.fetchStockChart("7203.T", ChartRange.ONE_MONTH)
            assertTrue(result.isSuccess)
            assertEquals(2900.0, result.getOrThrow().quote.currentPrice, 0.001)

            repo.upsertHolding(
                id = null,
                symbol = "6758",
                name = "ソニーG",
                shares = 100.0,
                averageCost = 3000.0,
                currency = "JPY",
                note = "",
                accountType = AccountType.NISA_GROWTH,
            )
            assertEquals(1, repo.userData.value?.holdings?.size)
            assertEquals("6758.T", repo.userData.value?.holdings?.first()?.symbol)

            repo.saveThesisNote("6758", "ゲームとイメージセンサーの成長に期待", 4000.0, 2600.0)
            assertEquals(1, repo.userData.value?.thesisNotes?.size)
        } finally {
            server.shutdown()
        }
    }
}
