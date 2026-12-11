package com.kabu.stocktracker.data.local

import com.kabu.stocktracker.data.model.AccountType
import com.kabu.stocktracker.data.model.PersistedUserData
import com.kabu.stocktracker.data.model.PortfolioHolding
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.UUID

object PortfolioBackupManager {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun exportJson(data: PersistedUserData): String = json.encodeToString(data)

    fun importJson(rawText: String): PersistedUserData = json.decodeFromString(rawText)

    fun exportHoldingsCsv(holdings: List<PortfolioHolding>): String {
        val sb = StringBuilder()
        sb.appendLine("銘柄コード,銘柄名,保有株数,平均取得単価,通貨,口座区分,セクター,年間配当(1株),メモ")
        holdings.forEach { h ->
            sb.appendLine(
                listOf(
                    escapeCsv(h.symbol),
                    escapeCsv(h.name),
                    h.shares.toString(),
                    h.averageCost.toString(),
                    h.currency,
                    h.accountType.label,
                    escapeCsv(h.sector),
                    h.annualDividendPerShare.toString(),
                    escapeCsv(h.note),
                ).joinToString(","),
            )
        }
        return sb.toString()
    }

    fun decodeBytesAutoCharset(bytes: ByteArray): String {
        val cleanBytes = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            bytes.copyOfRange(3, bytes.size)
        } else {
            bytes
        }

        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        return runCatching {
            utf8Decoder.decode(ByteBuffer.wrap(cleanBytes)).toString()
        }.getOrElse {
            val shiftJis = runCatching { Charset.forName("MS932") }
                .getOrElse { Charset.forName("Shift_JIS") }
            String(cleanBytes, shiftJis)
        }
    }

    /**
     * SBI証券 / 楽天証券 / 汎用保有銘柄CSVを解析して PortfolioHolding リストを返す。
     */
    fun parseBrokerageHoldingsCsv(csvText: String): List<PortfolioHolding> {
        val lines = csvText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) return emptyList()

        // ヘッダー行を探す（証券会社CSVは先頭数行にメタ情報が入る場合がある）
        var headerIndex = -1
        var headerCols: List<String> = emptyList()
        for (i in lines.indices) {
            val cols = parseCsvLine(lines[i]).map { it.trim() }
            val hasCode = cols.any { col ->
                col.contains("銘柄コード") || col.contains("ティッカー") || col.equals("コード", true) ||
                    col.equals("symbol", true) || col.equals("ticker", true)
            }
            val hasShares = cols.any { col ->
                col.contains("保有株数") || col.contains("保有数量") || col.contains("数量") ||
                    col.contains("株数") || col.equals("shares", true)
            }
            if (hasCode && hasShares) {
                headerIndex = i
                headerCols = cols
                break
            }
        }

        if (headerIndex < 0) return emptyList()

        fun findCol(vararg keywords: String): Int =
            headerCols.indexOfFirst { col ->
                keywords.any { kw -> col.contains(kw, ignoreCase = true) }
            }

        val codeIdx = findCol("銘柄コード", "ティッカー", "コード", "symbol", "ticker")
        val nameIdx = findCol("銘柄名", "銘柄", "name")
        val sharesIdx = findCol("保有株数", "保有数量", "数量", "株数", "shares")
        val costIdx = findCol("平均取得単価", "取得単価", "取得価格", "買付単価", "cost", "averageCost")
        val currencyIdx = findCol("通貨", "currency")
        val accountIdx = findCol("口座", "account")
        val sectorIdx = findCol("セクター", "業種", "sector")
        val divIdx = findCol("配当", "dividend")
        val noteIdx = findCol("メモ", "note")

        if (codeIdx < 0 || sharesIdx < 0) return emptyList()

        val result = mutableListOf<PortfolioHolding>()
        for (rowIdx in (headerIndex + 1) until lines.size) {
            val cols = parseCsvLine(lines[rowIdx])
            if (cols.size <= maxOf(codeIdx, sharesIdx)) continue

            val rawCode = cols[codeIdx].trim().uppercase()
            if (rawCode.isEmpty() || rawCode.contains("合計") || rawCode.contains("TOTAL")) continue

            val shares = parseNumber(cols.getOrNull(sharesIdx)) ?: continue
            if (shares <= 0.0) continue

            val avgCost = parseNumber(cols.getOrNull(costIdx)) ?: 0.0
            val rawCurrency = cols.getOrNull(currencyIdx)?.trim()?.uppercase().orEmpty()

            val normalizedSymbol = normalizeSymbol(rawCode, rawCurrency)
            val currency = when {
                rawCurrency == "USD" || rawCurrency == "米ドル" || rawCurrency == "$" -> "USD"
                rawCurrency == "JPY" || rawCurrency == "円" -> "JPY"
                normalizedSymbol.endsWith(".T") -> "JPY"
                else -> "USD"
            }

            val name = cols.getOrNull(nameIdx)?.trim().orEmpty().ifEmpty { normalizedSymbol }
            val accountText = cols.getOrNull(accountIdx)?.trim().orEmpty()
            val accountType = parseAccountType(accountText)
            val sector = cols.getOrNull(sectorIdx)?.trim().orEmpty()
            val annualDiv = parseNumber(cols.getOrNull(divIdx)) ?: 0.0
            val note = cols.getOrNull(noteIdx)?.trim().orEmpty()

            result.add(
                PortfolioHolding(
                    id = UUID.randomUUID().toString(),
                    symbol = normalizedSymbol,
                    name = name,
                    shares = shares,
                    averageCost = avgCost,
                    currency = currency,
                    note = note,
                    accountType = accountType,
                    sector = sector,
                    annualDividendPerShare = annualDiv,
                ),
            )
        }
        return result
    }

    internal fun normalizeSymbol(rawCode: String, currencyHint: String): String {
        val cleaned = rawCode.trim().uppercase()
        if (cleaned.contains(".")) return cleaned
        // 日本の4桁数字コード or 4文字英数字東証コード (例: 7203, 285A)
        val isFourDigitJp = cleaned.length == 4 && cleaned.all { it.isDigit() }
        val isAlnumTse = cleaned.length == 4 &&
            cleaned.first().isDigit() &&
            cleaned.last().isLetter() &&
            currencyHint != "USD"
        return if (isFourDigitJp || isAlnumTse) "$cleaned.T" else cleaned
    }

    private fun parseAccountType(raw: String): AccountType = when {
        raw.contains("つみたて") || raw.contains("積立") -> AccountType.NISA_TSUMITATE
        raw.contains("NISA", ignoreCase = true) || raw.contains("ニーサ") -> AccountType.NISA_GROWTH
        raw.contains("一般") -> AccountType.GENERAL
        else -> AccountType.SPECIFIC
    }

    private fun parseNumber(raw: String?): Double? {
        if (raw == null) return null
        val cleaned = raw.replace(",", "")
            .replace("¥", "")
            .replace("$", "")
            .replace("株", "")
            .replace("円", "")
            .trim()
        return cleaned.toDoubleOrNull()
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    out.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        out.add(current.toString())
        return out
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
