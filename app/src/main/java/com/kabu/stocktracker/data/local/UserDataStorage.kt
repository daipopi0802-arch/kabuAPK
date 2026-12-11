package com.kabu.stocktracker.data.local

import com.kabu.stocktracker.data.model.AccountType
import com.kabu.stocktracker.data.model.AppSettings
import com.kabu.stocktracker.data.model.PersistedUserData
import com.kabu.stocktracker.data.model.PortfolioHolding
import com.kabu.stocktracker.data.model.StockThesisNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

interface UserDataStorage {
    suspend fun load(): PersistedUserData
    suspend fun save(data: PersistedUserData)
}

object DefaultSeedData {
    val defaultWatchlist = listOf(
        "7203.T",
        "6758.T",
        "9984.T",
        "8306.T",
        "AAPL",
        "NVDA",
        "MSFT",
    )

    val defaultHoldings = listOf(
        PortfolioHolding(
            id = "seed-7203",
            symbol = "7203.T",
            name = "トヨタ自動車",
            shares = 100.0,
            averageCost = 2650.0,
            currency = "JPY",
            note = "長期保有",
            accountType = AccountType.NISA_GROWTH,
            sector = "輸送用機器",
            annualDividendPerShare = 90.0,
            dividendMonths = listOf(3, 9),
        ),
        PortfolioHolding(
            id = "seed-8306",
            symbol = "8306.T",
            name = "三菱UFJフィナンシャルG",
            shares = 200.0,
            averageCost = 1520.0,
            currency = "JPY",
            note = "高配当インカム",
            accountType = AccountType.NISA_GROWTH,
            sector = "銀行",
            annualDividendPerShare = 60.0,
            dividendMonths = listOf(3, 9),
        ),
        PortfolioHolding(
            id = "seed-aapl",
            symbol = "AAPL",
            name = "Apple Inc.",
            shares = 5.0,
            averageCost = 210.0,
            currency = "USD",
            note = "米国テック",
            accountType = AccountType.SPECIFIC,
            sector = "米国テクノロジー",
            annualDividendPerShare = 1.0,
            dividendMonths = listOf(2, 5, 8, 11),
        ),
    )

    val defaultThesisNotes = listOf(
        StockThesisNote(
            symbol = "7203.T",
            thesis = "ハイブリッド車需要と株主還元強化を評価し長期保有。",
            targetSellPrice = 3800.0,
            stopLossPrice = 2400.0,
        ),
    )

    fun createDefault(): PersistedUserData = PersistedUserData(
        watchlistSymbols = defaultWatchlist,
        holdings = defaultHoldings,
        settings = AppSettings(),
        snapshots = emptyList(),
        alerts = emptyList(),
        thesisNotes = defaultThesisNotes,
    )
}

class FileUserDataStorage(
    private val filesDir: File,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    },
) : UserDataStorage {

    private val mutex = Mutex()
    private val dataFile = File(filesDir, "stockpulse_userdata.json")

    override suspend fun load(): PersistedUserData = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!dataFile.exists()) {
                val seed = DefaultSeedData.createDefault()
                writeAtomic(seed)
                return@withContext seed
            }
            return@withContext runCatching {
                json.decodeFromString<PersistedUserData>(dataFile.readText())
            }.getOrElse {
                val seed = DefaultSeedData.createDefault()
                writeAtomic(seed)
                seed
            }
        }
    }

    override suspend fun save(data: PersistedUserData) = mutex.withLock {
        withContext(Dispatchers.IO) {
            writeAtomic(data)
        }
    }

    private fun writeAtomic(data: PersistedUserData) {
        if (!filesDir.exists()) filesDir.mkdirs()
        val tempFile = File(filesDir, "stockpulse_userdata.json.tmp")
        tempFile.writeText(json.encodeToString(data))
        if (!tempFile.renameTo(dataFile)) {
            tempFile.copyTo(dataFile, overwrite = true)
            tempFile.delete()
        }
    }
}
