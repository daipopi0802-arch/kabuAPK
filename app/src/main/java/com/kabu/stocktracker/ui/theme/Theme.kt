package com.kabu.stocktracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.kabu.stocktracker.data.model.ColorConvention

val Slate950 = Color(0xFF0A0F1C)
val Slate900 = Color(0xFF111827)
val Slate850 = Color(0xFF182235)
val Slate800 = Color(0xFF1E293B)
val Slate700 = Color(0xFF334155)
val Sky400 = Color(0xFF38BDF8)
val Indigo400 = Color(0xFF818CF8)

val MarketRed = Color(0xFFEF4444)
val MarketGreen = Color(0xFF10B981)
val MarketNeutral = Color(0xFF94A3B8)
val Sma5Color = Color(0xFFF59E0B)
val Sma25Color = Color(0xFF38BDF8)

val ChartPalette = listOf(
    Color(0xFF38BDF8),
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFFA78BFA),
    Color(0xFFFB7185),
    Color(0xFF2DD4BF),
    Color(0xFF60A5FA),
)

private val DarkColorScheme = darkColorScheme(
    primary = Sky400,
    onPrimary = Slate950,
    secondary = Indigo400,
    onSecondary = Slate950,
    background = Slate950,
    onBackground = Color(0xFFF1F5F9),
    surface = Slate900,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Slate850,
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Slate700,
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    secondary = Color(0xFF4F46E5),
    onSecondary = Color.White,
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
)

object MarketColors {
    fun upColor(convention: ColorConvention): Color = when (convention) {
        ColorConvention.JAPAN_RED_UP -> MarketRed
        ColorConvention.US_GREEN_UP -> MarketGreen
    }

    fun downColor(convention: ColorConvention): Color = when (convention) {
        ColorConvention.JAPAN_RED_UP -> MarketGreen
        ColorConvention.US_GREEN_UP -> MarketRed
    }

    fun changeColor(value: Double, convention: ColorConvention): Color = when {
        value > 0.0001 -> upColor(convention)
        value < -0.0001 -> downColor(convention)
        else -> MarketNeutral
    }
}

@Composable
fun StockPulseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
