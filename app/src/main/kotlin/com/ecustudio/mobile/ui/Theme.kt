package com.ecustudio.mobile.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.FeatureState
import com.ecustudio.core.table.Severity

/** Palet bergaya automotive engineering: latar gelap, aksen kuning-amber. */
object Ecu {
    val Bg = Color(0xFF0E1116)
    val Surface = Color(0xFF161B22)
    val SurfaceHi = Color(0xFF1F2630)
    val Outline = Color(0xFF3A4452)
    val Text = Color(0xFFE6EDF3)
    val TextDim = Color(0xFF8B949E)
    val Amber = Color(0xFFFFB020)
    val Cyan = Color(0xFF4FC3F7)
    val Green = Color(0xFF66BB6A)
    val Red = Color(0xFFFF5252)
    val Blue = Color(0xFF7C9CFF)
}

private val EcuColors = darkColorScheme(
    primary = Ecu.Amber,
    onPrimary = Color(0xFF1A1200),
    secondary = Ecu.Cyan,
    onSecondary = Color(0xFF00212B),
    secondaryContainer = Color(0xFF3A2E10),
    onSecondaryContainer = Ecu.Amber,
    tertiary = Ecu.Green,
    surfaceContainer = Ecu.Surface,
    surfaceContainerHigh = Ecu.SurfaceHi,
    background = Ecu.Bg,
    onBackground = Ecu.Text,
    surface = Ecu.Surface,
    onSurface = Ecu.Text,
    surfaceVariant = Ecu.SurfaceHi,
    onSurfaceVariant = Ecu.TextDim,
    outline = Ecu.Outline,
    error = Ecu.Red
)

@Composable
fun EcuTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = EcuColors, content = content)
}

fun statusColor(s: CompatibilityStatus): Color = when (s) {
    CompatibilityStatus.UNSUPPORTED -> Ecu.TextDim
    CompatibilityStatus.IDENTIFIED -> Ecu.Blue
    CompatibilityStatus.FILE_VERIFIED -> Ecu.Cyan
    CompatibilityStatus.HW_READ_VERIFIED -> Ecu.Green
    CompatibilityStatus.HW_WRITE_VERIFIED -> Ecu.Amber
}

fun featureColor(s: FeatureState): Color = when (s) {
    FeatureState.IMPLEMENTED -> Ecu.Green
    FeatureState.SIMULATION -> Ecu.Amber
    FeatureState.HARDWARE_PENDING -> Ecu.Cyan
    FeatureState.UNSUPPORTED -> Ecu.TextDim
}

fun severityColor(s: Severity): Color = when (s) {
    Severity.INFO -> Ecu.Cyan
    Severity.WARNING -> Ecu.Amber
    Severity.CRITICAL -> Ecu.Red
}

private val heatStops = listOf(
    Color(0xFF1E3A8A),
    Color(0xFF0E7490),
    Color(0xFF15803D),
    Color(0xFFCA8A04),
    Color(0xFFB91C1C)
)

/** Warna heatmap untuk nilai ternormalisasi 0..1 (biru rendah sampai merah tinggi). Cukup gelap agar teks putih terbaca. */
fun heatColor(fraction: Float): Color {
    // NaN lolos dari coerceIn; tanpa penjagaan ini warna bisa tak valid.
    val f = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
    val x = f * (heatStops.size - 1)
    val i = x.toInt().coerceAtMost(heatStops.size - 2)
    return lerp(heatStops[i], heatStops[i + 1], x - i)
}
