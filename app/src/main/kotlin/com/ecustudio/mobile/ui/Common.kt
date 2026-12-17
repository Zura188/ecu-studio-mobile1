@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ecustudio.core.comm.ConnectionState
import com.ecustudio.core.comm.SessionMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

fun fmtNum(v: Double, decimals: Int): String = String.format(Locale.ROOT, "%.${decimals}f", v)

fun fmtAxis(v: Double): String =
    if (v == floor(v)) v.toLong().toString() else String.format(Locale.ROOT, "%.1f", v)

fun fmtChart(v: Double): String =
    if (abs(v) >= 100.0) String.format(Locale.ROOT, "%.0f", v) else String.format(Locale.ROOT, "%.1f", v)

/** Mengurai angka desimal dari input pengguna; koma diterima sebagai pemisah desimal. */
fun parseD(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

fun fmtBytes(n: Long): String = when {
    n >= 1024 * 1024 -> String.format(Locale.ROOT, "%.2f MiB", n / 1048576.0)
    n >= 1024 -> String.format(Locale.ROOT, "%.1f KiB", n / 1024.0)
    else -> "$n B"
}

@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
fun Panel(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            content()
        }
    }
}

@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .border(1.dp, color, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
fun Dim(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier
    )
}

@Composable
fun KeyValue(key: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            key,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.width(110.dp)
        )
        Text(
            value,
            color = valueColor,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Pita status mode sesi. Mode SIMULASI dan ECU asli selalu tampil berbeda dan tidak bisa tertukar. */
@Composable
fun ModeBanner(state: ConnectionState, modifier: Modifier = Modifier) {
    val color: Color
    val title: String
    when (state.mode) {
        SessionMode.SIMULATION -> {
            color = Ecu.Amber
            title = "MODE SIMULASI"
        }
        SessionMode.ECU_REAL -> {
            color = Ecu.Green
            title = "ECU ASLI TERHUBUNG"
        }
        SessionMode.ADAPTER_LINK_ONLY -> {
            color = Ecu.Cyan
            title = "ADAPTER TERHUBUNG, ECU BELUM"
        }
        SessionMode.NONE -> {
            color = Ecu.TextDim
            title = "TIDAK TERHUBUNG"
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
            .border(1.dp, color, RoundedCornerShape(10.dp))
    ) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(color))
        Column(Modifier.padding(12.dp)) {
            Text(title, color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            val detail = state.message ?: when (state.mode) {
                SessionMode.NONE -> "Pilih mode SIMULASI atau hubungkan adapter di tab Koneksi."
                else -> ""
            }
            if (detail.isNotBlank()) Dim(detail)
        }
    }
}

@Composable
fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}
