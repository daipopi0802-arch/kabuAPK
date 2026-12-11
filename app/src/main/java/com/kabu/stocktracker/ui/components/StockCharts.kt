package com.kabu.stocktracker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kabu.stocktracker.data.model.CandlePoint
import com.kabu.stocktracker.data.model.ChartRange
import com.kabu.stocktracker.data.model.ColorConvention
import com.kabu.stocktracker.data.model.PortfolioSnapshot
import com.kabu.stocktracker.data.repository.TechnicalIndicators
import com.kabu.stocktracker.ui.format.PriceFormatter
import com.kabu.stocktracker.ui.theme.ChartPalette
import com.kabu.stocktracker.ui.theme.MarketColors
import com.kabu.stocktracker.ui.theme.Sky400
import com.kabu.stocktracker.ui.theme.Sma25Color
import com.kabu.stocktracker.ui.theme.Sma5Color
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ChartDisplayMode {
    LINE,
    CANDLE,
}

data class AllocationSlice(
    val label: String,
    val valueJpy: Double,
)

private val BollingerBandColor = Color(0xFFA78BFA)
private val AvgCostLineColor = Color(0xFFFACC15)
private val TargetPriceLineColor = Color(0xFF38BDF8)
private val StopLossLineColor = Color(0xFFFB7185)
private val BenchmarkLineColor = Color(0xFFF59E0B)
private val IchimokuBullColor = Color(0xFF10B981)
private val IchimokuBearColor = Color(0xFFEF4444)

@Composable
fun SparklineChart(
    points: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minVal = points.min()
        val maxVal = points.max()
        val span = max(maxVal - minVal, 1e-6)
        val stepX = size.width / (points.size - 1).toFloat()

        val linePath = Path()
        val fillPath = Path()

        points.forEachIndexed { index, value ->
            val x = index * stepX
            val normalizedY = ((value - minVal) / span).toFloat()
            val y = size.height - (normalizedY * size.height * 0.85f) - (size.height * 0.075f)
            if (index == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.25f), Color.Transparent),
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun InteractiveStockChart(
    candles: List<CandlePoint>,
    currency: String,
    range: ChartRange,
    displayMode: ChartDisplayMode,
    showSma: Boolean,
    showBollinger: Boolean = false,
    showIchimoku: Boolean = false,
    averageCostPrice: Double? = null,
    targetSellPrice: Double? = null,
    stopLossPrice: Double? = null,
    benchmarkCandles: List<CandlePoint> = emptyList(),
    benchmarkLabel: String? = null,
    colorConvention: ColorConvention,
    onSelectedCandleChanged: (CandlePoint?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (candles.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = "チャートデータがありません",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    var selectedIndex by remember(candles) { mutableStateOf<Int?>(null) }

    val upColor = MarketColors.upColor(colorConvention)
    val downColor = MarketColors.downColor(colorConvention)
    val overallPositive = candles.last().close >= candles.first().open
    val lineColor = if (overallPositive) upColor else downColor
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val crosshairColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)

    val isBenchmarkMode = benchmarkLabel != null && benchmarkCandles.isNotEmpty()

    val benchmarkComparison = remember(candles, benchmarkCandles, isBenchmarkMode) {
        if (isBenchmarkMode) {
            TechnicalIndicators.normalizeBenchmarkComparison(candles, benchmarkCandles)
        } else {
            emptyList<Double>() to emptyList()
        }
    }

    val sma5 = remember(candles, showSma) {
        if (showSma) TechnicalIndicators.calculateSma(candles, 5) else emptyList()
    }
    val sma25 = remember(candles, showSma) {
        if (showSma) TechnicalIndicators.calculateSma(candles, 25) else emptyList()
    }
    val bollinger = remember(candles, showBollinger) {
        if (showBollinger) TechnicalIndicators.calculateBollingerBands(candles) else null
    }
    val ichimoku = remember(candles, showIchimoku) {
        if (showIchimoku) TechnicalIndicators.calculateIchimokuCloud(candles) else null
    }

    val (minAxisVal, maxAxisVal) = remember(
        candles,
        bollinger,
        ichimoku,
        averageCostPrice,
        targetSellPrice,
        stopLossPrice,
        isBenchmarkMode,
        benchmarkComparison,
    ) {
        if (isBenchmarkMode) {
            val allVals = (benchmarkComparison.first + benchmarkComparison.second.filterNotNull())
            val mn = min(allVals.minOrNull() ?: -1.0, 0.0)
            val mx = max(allVals.maxOrNull() ?: 1.0, 0.0)
            mn to mx
        } else {
            var mn = candles.minOf { it.low }
            var mx = candles.maxOf { it.high }
            bollinger?.lower?.filterNotNull()?.minOrNull()?.let { mn = min(mn, it) }
            bollinger?.upper?.filterNotNull()?.maxOrNull()?.let { mx = max(mx, it) }
            ichimoku?.spanA?.filterNotNull()?.let { list ->
                list.minOrNull()?.let { mn = min(mn, it) }
                list.maxOrNull()?.let { mx = max(mx, it) }
            }
            ichimoku?.spanB?.filterNotNull()?.let { list ->
                list.minOrNull()?.let { mn = min(mn, it) }
                list.maxOrNull()?.let { mx = max(mx, it) }
            }
            averageCostPrice?.takeIf { it > 0.0 }?.let {
                mn = min(mn, it)
                mx = max(mx, it)
            }
            targetSellPrice?.takeIf { it > 0.0 }?.let { mx = max(mx, it) }
            stopLossPrice?.takeIf { it > 0.0 }?.let { mn = min(mn, it) }
            mn to mx
        }
    }

    val midAxisVal = (minAxisVal + maxAxisVal) / 2.0
    val maxVolume = remember(candles) { max(candles.maxOfOrNull { it.volume } ?: 1L, 1L) }

    Column(modifier = modifier) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(candles) {
                        detectTapGestures(
                            onTap = { offset ->
                                val idx = ((offset.x / size.width) * (candles.size - 1))
                                    .roundToInt()
                                    .coerceIn(0, candles.lastIndex)
                                selectedIndex = if (selectedIndex == idx) null else idx
                                onSelectedCandleChanged(selectedIndex?.let { candles[it] })
                            },
                        )
                    }
                    .pointerInput(candles) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val idx = ((offset.x / size.width) * (candles.size - 1))
                                    .roundToInt()
                                    .coerceIn(0, candles.lastIndex)
                                selectedIndex = idx
                                onSelectedCandleChanged(candles[idx])
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val idx = ((change.position.x / size.width) * (candles.size - 1))
                                    .roundToInt()
                                    .coerceIn(0, candles.lastIndex)
                                selectedIndex = idx
                                onSelectedCandleChanged(candles[idx])
                            },
                            onDragEnd = {
                                selectedIndex = null
                                onSelectedCandleChanged(null)
                            },
                            onDragCancel = {
                                selectedIndex = null
                                onSelectedCandleChanged(null)
                            },
                        )
                    },
            ) {
                val chartHeight = size.height * 0.80f
                val volumeTop = size.height * 0.84f
                val volumeHeight = size.height - volumeTop
                val paddingY = 8.dp.toPx()
                val usableHeight = max(chartHeight - paddingY * 2, 1f)
                val span = max(maxAxisVal - minAxisVal, 1e-6)

                fun valueToY(v: Double): Float {
                    val ratio = ((v - minAxisVal) / span).toFloat()
                    return paddingY + usableHeight * (1f - ratio)
                }

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                listOf(0f, 0.5f, 1f).forEach { frac ->
                    val y = paddingY + usableHeight * frac
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashEffect,
                    )
                }

                val count = candles.size
                val slotWidth = if (count > 1) size.width / count else size.width

                // Volume bars
                candles.forEachIndexed { index, candle ->
                    val xCenter = if (count > 1) index * (size.width / (count - 1)) else size.width / 2f
                    val volRatio = (candle.volume.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
                    val barHeight = volRatio * volumeHeight
                    val barWidth = max(slotWidth * 0.55f, 2f)
                    val volColor = if (candle.close >= candle.open) {
                        upColor.copy(alpha = 0.35f)
                    } else {
                        downColor.copy(alpha = 0.35f)
                    }
                    drawRect(
                        color = volColor,
                        topLeft = Offset(xCenter - barWidth / 2f, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                    )
                }

                if (isBenchmarkMode) {
                    val zeroY = valueToY(0.0)
                    drawLine(
                        color = Color.White.copy(alpha = 0.45f),
                        start = Offset(0f, zeroY),
                        end = Offset(size.width, zeroY),
                        strokeWidth = 1.dp.toPx(),
                    )
                    drawNullableSeries(
                        series = benchmarkComparison.first.map { it },
                        count = count,
                        width = size.width,
                        valueToY = ::valueToY,
                        color = Sky400,
                        strokeDp = 2.2f,
                    )
                    drawNullableSeries(
                        series = benchmarkComparison.second,
                        count = count,
                        width = size.width,
                        valueToY = ::valueToY,
                        color = BenchmarkLineColor,
                        strokeDp = 2.0f,
                    )
                } else {
                    // Ichimoku Cloud fill & lines
                    if (showIchimoku && ichimoku != null) {
                        for (i in 0 until (count - 1)) {
                            val a1 = ichimoku.spanA[i]
                            val b1 = ichimoku.spanB[i]
                            val a2 = ichimoku.spanA[i + 1]
                            val b2 = ichimoku.spanB[i + 1]
                            if (a1 != null && b1 != null && a2 != null && b2 != null) {
                                val x1 = i * (size.width / (count - 1))
                                val x2 = (i + 1) * (size.width / (count - 1))
                                val cloudPath = Path().apply {
                                    moveTo(x1, valueToY(a1))
                                    lineTo(x2, valueToY(a2))
                                    lineTo(x2, valueToY(b2))
                                    lineTo(x1, valueToY(b1))
                                    close()
                                }
                                val cloudColor = if (a1 >= b1) {
                                    IchimokuBullColor.copy(alpha = 0.16f)
                                } else {
                                    IchimokuBearColor.copy(alpha = 0.16f)
                                }
                                drawPath(cloudPath, color = cloudColor)
                            }
                        }
                        drawNullableSeries(ichimoku.spanA, count, size.width, ::valueToY, IchimokuBullColor.copy(alpha = 0.7f), 1.0f)
                        drawNullableSeries(ichimoku.spanB, count, size.width, ::valueToY, IchimokuBearColor.copy(alpha = 0.7f), 1.0f)
                    }

                    // Bollinger Bands
                    if (showBollinger && bollinger != null) {
                        drawNullableSeries(bollinger.upper, count, size.width, ::valueToY, BollingerBandColor, 1.2f)
                        drawNullableSeries(bollinger.middle, count, size.width, ::valueToY, BollingerBandColor.copy(alpha = 0.6f), 1.0f)
                        drawNullableSeries(bollinger.lower, count, size.width, ::valueToY, BollingerBandColor, 1.2f)
                    }

                    // Reference price lines (Average cost / Target sell / Stop loss)
                    averageCostPrice?.takeIf { it > 0.0 }?.let { cost ->
                        val y = valueToY(cost)
                        drawLine(
                            color = AvgCostLineColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 6f), 0f),
                        )
                    }
                    targetSellPrice?.takeIf { it > 0.0 }?.let { target ->
                        val y = valueToY(target)
                        drawLine(
                            color = TargetPriceLineColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = dashEffect,
                        )
                    }
                    stopLossPrice?.takeIf { it > 0.0 }?.let { stop ->
                        val y = valueToY(stop)
                        drawLine(
                            color = StopLossLineColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = dashEffect,
                        )
                    }

                    // Price series (Line or Candlestick)
                    if (displayMode == ChartDisplayMode.LINE) {
                        val linePath = Path()
                        val areaPath = Path()
                        candles.forEachIndexed { index, candle ->
                            val x = if (count > 1) index * (size.width / (count - 1)) else size.width / 2f
                            val y = valueToY(candle.close)
                            if (index == 0) {
                                linePath.moveTo(x, y)
                                areaPath.moveTo(x, chartHeight)
                                areaPath.lineTo(x, y)
                            } else {
                                linePath.lineTo(x, y)
                                areaPath.lineTo(x, y)
                            }
                        }
                        areaPath.lineTo(size.width, chartHeight)
                        areaPath.close()

                        drawPath(
                            path = areaPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                                startY = 0f,
                                endY = chartHeight,
                            ),
                        )
                        drawPath(
                            path = linePath,
                            color = lineColor,
                            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    } else {
                        val bodyWidth = max(min(slotWidth * 0.62f, 14.dp.toPx()), 2.dp.toPx())
                        candles.forEachIndexed { index, candle ->
                            val xCenter = if (count > 1) index * (size.width / (count - 1)) else size.width / 2f
                            val isUp = candle.close >= candle.open
                            val candleColor = if (isUp) upColor else downColor
                            val highY = valueToY(candle.high)
                            val lowY = valueToY(candle.low)
                            val openY = valueToY(candle.open)
                            val closeY = valueToY(candle.close)

                            drawLine(
                                color = candleColor,
                                start = Offset(xCenter, highY),
                                end = Offset(xCenter, lowY),
                                strokeWidth = 1.4.dp.toPx(),
                            )

                            val topBody = min(openY, closeY)
                            val bottomBody = max(openY, closeY)
                            val rectHeight = max(bottomBody - topBody, 1.5.dp.toPx())
                            drawRect(
                                color = candleColor,
                                topLeft = Offset(xCenter - bodyWidth / 2f, topBody),
                                size = Size(bodyWidth, rectHeight),
                            )
                        }
                    }

                    if (showSma) {
                        drawNullableSeries(sma5, count, size.width, ::valueToY, Sma5Color, 1.4f)
                        drawNullableSeries(sma25, count, size.width, ::valueToY, Sma25Color, 1.4f)
                    }
                }

                // Crosshair
                selectedIndex?.let { idx ->
                    val x = if (count > 1) idx * (size.width / (count - 1)) else size.width / 2f
                    val yVal = if (isBenchmarkMode) {
                        benchmarkComparison.first[idx]
                    } else {
                        candles[idx].close
                    }
                    val y = valueToY(yVal)
                    drawLine(
                        color = crosshairColor,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashEffect,
                    )
                    drawLine(
                        color = crosshairColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashEffect,
                    )
                    drawCircle(
                        color = if (isBenchmarkMode) Sky400 else lineColor,
                        radius = 5.dp.toPx(),
                        center = Offset(x, y),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 4.dp, top = 2.dp, bottom = 44.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                AxisPriceBadge(
                    if (isBenchmarkMode) PriceFormatter.formatSignedPercent(maxAxisVal)
                    else PriceFormatter.formatPrice(maxAxisVal, currency),
                )
                Spacer(modifier = Modifier.weight(1f))
                AxisPriceBadge(
                    if (isBenchmarkMode) PriceFormatter.formatSignedPercent(midAxisVal)
                    else PriceFormatter.formatPrice(midAxisVal, currency),
                )
                Spacer(modifier = Modifier.weight(1f))
                AxisPriceBadge(
                    if (isBenchmarkMode) PriceFormatter.formatSignedPercent(minAxisVal)
                    else PriceFormatter.formatPrice(minAxisVal, currency),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val firstTs = candles.first().timestampSec
            val midTs = candles[candles.size / 2].timestampSec
            val lastTs = candles.last().timestampSec
            Text(
                text = PriceFormatter.formatAxisTimestamp(firstTs, range),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = PriceFormatter.formatAxisTimestamp(midTs, range),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = PriceFormatter.formatAxisTimestamp(lastTs, range),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun RsiSubChart(
    candles: List<CandlePoint>,
    modifier: Modifier = Modifier,
) {
    val rsiValues = remember(candles) { TechnicalIndicators.calculateRsi(candles, 14) }
    val latestRsi = rsiValues.lastOrNull { it != null }
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "RSI (14)",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = latestRsi?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    (latestRsi ?: 50.0) >= 70.0 -> Color(0xFFEF4444)
                    (latestRsi ?: 50.0) <= 30.0 -> Color(0xFF10B981)
                    else -> Sky400
                },
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(64.dp)) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            fun rsiY(v: Double): Float = size.height * (1f - (v / 100.0).toFloat().coerceIn(0f, 1f))

            drawLine(Color(0xFFEF4444).copy(alpha = 0.45f), Offset(0f, rsiY(70.0)), Offset(size.width, rsiY(70.0)), 1.dp.toPx(), pathEffect = dash)
            drawLine(gridColor, Offset(0f, rsiY(50.0)), Offset(size.width, rsiY(50.0)), 1.dp.toPx(), pathEffect = dash)
            drawLine(Color(0xFF10B981).copy(alpha = 0.45f), Offset(0f, rsiY(30.0)), Offset(size.width, rsiY(30.0)), 1.dp.toPx(), pathEffect = dash)

            drawNullableSeries(rsiValues, candles.size, size.width, ::rsiY, Sky400, 1.6f)
        }
    }
}

@Composable
fun MacdSubChart(
    candles: List<CandlePoint>,
    colorConvention: ColorConvention,
    modifier: Modifier = Modifier,
) {
    val macd = remember(candles) { TechnicalIndicators.calculateMacd(candles) }
    val allVals = (macd.macdLine + macd.signalLine + macd.histogram).filterNotNull()
    val upColor = MarketColors.upColor(colorConvention)
    val downColor = MarketColors.downColor(colorConvention)

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "MACD (12, 26, 9)",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
            val lastMacd = macd.macdLine.lastOrNull { it != null }
            val lastSig = macd.signalLine.lastOrNull { it != null }
            Text(
                text = "M:${lastMacd?.let { String.format(Locale.US, "%.2f", it) } ?: "--"}  " +
                    "S:${lastSig?.let { String.format(Locale.US, "%.2f", it) } ?: "--"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(72.dp)) {
            if (allVals.isEmpty() || candles.isEmpty()) return@Canvas
            val maxAbs = max(allVals.maxOf { abs(it) }, 1e-6)
            val minV = -maxAbs
            val maxV = maxAbs
            val span = maxV - minV

            fun valY(v: Double): Float {
                val ratio = ((v - minV) / span).toFloat()
                return size.height * (1f - ratio)
            }

            val zeroY = valY(0.0)
            drawLine(
                color = Color.Gray.copy(alpha = 0.45f),
                start = Offset(0f, zeroY),
                end = Offset(size.width, zeroY),
                strokeWidth = 1.dp.toPx(),
            )

            val count = candles.size
            val barW = max((size.width / max(count, 1)) * 0.55f, 2f)
            macd.histogram.forEachIndexed { idx, h ->
                if (h == null) return@forEachIndexed
                val x = if (count > 1) idx * (size.width / (count - 1)) else size.width / 2f
                val y = valY(h)
                val top = min(zeroY, y)
                val height = max(abs(y - zeroY), 1.dp.toPx())
                drawRect(
                    color = (if (h >= 0) upColor else downColor).copy(alpha = 0.65f),
                    topLeft = Offset(x - barW / 2f, top),
                    size = Size(barW, height),
                )
            }

            drawNullableSeries(macd.macdLine, count, size.width, ::valY, Sky400, 1.5f)
            drawNullableSeries(macd.signalLine, count, size.width, ::valY, Sma5Color, 1.4f)
        }
    }
}

@Composable
fun PortfolioHistoryChart(
    snapshots: List<PortfolioSnapshot>,
    modifier: Modifier = Modifier,
) {
    if (snapshots.size < 2) {
        Text(
            text = "日次スナップショットが2日分以上たまると資産推移グラフが表示されます（現在 ${snapshots.size}日分）。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
        return
    }

    val allValues = snapshots.flatMap { listOf(it.totalValueJpy, it.totalCostJpy) }
    val minV = allValues.minOrNull() ?: 0.0
    val maxV = allValues.maxOrNull() ?: 1.0
    val span = max(maxV - minV, 1.0)
    val fmt = remember { DateTimeFormatter.ofPattern("MM/dd", Locale.JAPAN) }

    Column(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxWidth().height(120.dp)) {
            val count = snapshots.size
            fun toY(v: Double): Float =
                size.height - (((v - minV) / span).toFloat() * size.height * 0.84f) - size.height * 0.08f

            val costPath = Path()
            val valPath = Path()
            snapshots.forEachIndexed { idx, snap ->
                val x = idx * (size.width / (count - 1))
                val cy = toY(snap.totalCostJpy)
                val vy = toY(snap.totalValueJpy)
                if (idx == 0) {
                    costPath.moveTo(x, cy)
                    valPath.moveTo(x, vy)
                } else {
                    costPath.lineTo(x, cy)
                    valPath.lineTo(x, vy)
                }
            }
            drawPath(
                path = costPath,
                color = Color(0xFF94A3B8),
                style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)),
            )
            drawPath(
                path = valPath,
                color = Sky400,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = fmt.format(LocalDate.ofEpochDay(snapshots.first().epochDay)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "青: 評価額 / 点線: 取得総額",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = fmt.format(LocalDate.ofEpochDay(snapshots.last().epochDay)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun MonthlyDividendsBarChart(
    monthlyDividendsJpy: List<Double>,
    modifier: Modifier = Modifier,
) {
    val maxDiv = max(monthlyDividendsJpy.maxOrNull() ?: 1.0, 1.0)
    Column(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxWidth().height(92.dp)) {
            val slotW = size.width / 12f
            val barW = slotW * 0.56f
            for (m in 0 until 12) {
                val valJpy = monthlyDividendsJpy.getOrElse(m) { 0.0 }
                val ratio = (valJpy / maxDiv).toFloat().coerceIn(0f, 1f)
                val barH = max(ratio * (size.height * 0.85f), if (valJpy > 0) 4.dp.toPx() else 1.dp.toPx())
                val x = m * slotW + (slotW - barW) / 2f
                drawRect(
                    color = if (valJpy > 0) Color(0xFF10B981) else Color(0xFF334155),
                    topLeft = Offset(x, size.height - barH),
                    size = Size(barW, barH),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (1..12).forEach { month ->
                Text(
                    text = "${month}月",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun GenericAllocationDonut(
    slices: List<AllocationSlice>,
    centerTitle: String,
    centerSubtitle: String,
    modifier: Modifier = Modifier,
) {
    val totalValueJpy = slices.sumOf { it.valueJpy }
    if (slices.isEmpty() || totalValueJpy <= 0.0) return

    val sorted = slices.filter { it.valueJpy > 0.0 }.sortedByDescending { it.valueJpy }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(124.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                var startAngle = -90f
                val strokeWidth = 22.dp.toPx()
                sorted.forEachIndexed { index, item ->
                    val sweep = ((item.valueJpy / totalValueJpy) * 360.0).toFloat()
                    if (sweep > 0.5f) {
                        drawArc(
                            color = ChartPalette[index % ChartPalette.size],
                            startAngle = startAngle,
                            sweepAngle = max(sweep - 1.5f, 1f),
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                        )
                        startAngle += sweep
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = centerTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = centerSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            sorted.take(5).forEachIndexed { index, item ->
                val pct = (item.valueJpy / totalValueJpy) * 100.0
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.size(10.dp),
                        shape = CircleShape,
                        color = ChartPalette[index % ChartPalette.size],
                    ) {}
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f%%", pct),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (sorted.size > 5) {
                Text(
                    text = "他 ${sorted.size - 5} 項目",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun DrawScope.drawNullableSeries(
    series: List<Double?>,
    count: Int,
    width: Float,
    valueToY: (Double) -> Float,
    color: Color,
    strokeDp: Float,
) {
    if (series.isEmpty()) return
    val path = Path()
    var started = false
    series.forEachIndexed { index, value ->
        if (value == null) return@forEachIndexed
        val x = if (count > 1) index * (width / (count - 1)) else width / 2f
        val y = valueToY(value)
        if (!started) {
            path.moveTo(x, y)
            started = true
        } else {
            path.lineTo(x, y)
        }
    }
    if (started) {
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokeDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun AxisPriceBadge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
