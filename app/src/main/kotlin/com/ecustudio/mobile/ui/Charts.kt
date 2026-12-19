package com.ecustudio.mobile.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ecustudio.core.table.Cell
import com.ecustudio.core.table.MapTable
import kotlin.math.cos
import kotlin.math.sin

// ------------------------------------------------------------------------------------ heatmap

internal fun valueRange(table: MapTable): Pair<Double, Double> {
    var lo = Double.MAX_VALUE
    var hi = -Double.MAX_VALUE
    for (r in 0 until table.rows) for (c in 0 until table.cols) {
        val v = table[r, c]
        if (v < lo) lo = v
        if (v > hi) hi = v
    }
    return lo to hi
}

@Composable
private fun HeaderBox(text: String, onClick: (() -> Unit)? = null) {
    val base = Modifier.padding(1.dp).size(width = 58.dp, height = 32.dp)
    Box(
        if (onClick != null) base.clickable(onClick = onClick) else base,
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Ecu.TextDim
        )
    }
}

@Composable
private fun GridCell(
    text: String,
    color: Color,
    selected: Boolean,
    changed: Boolean,
    anchor: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .padding(1.dp)
            .size(width = 58.dp, height = 38.dp)
            .background(color, shape)
            .then(
                when {
                    anchor -> Modifier.border(2.dp, Ecu.Cyan, shape)
                    selected -> Modifier.border(2.dp, Color.White, shape)
                    else -> Modifier
                }
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White)
        if (changed) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(6.dp)
                    .background(Ecu.Amber, CircleShape)
            )
        }
    }
}

/**
 * Tabel mapping interaktif: sel diwarnai menurut nilai, titik amber menandai sel yang berbeda dari original,
 * ketuk sel untuk memilih, ketuk header baris/kolom untuk memilih satu baris/kolom penuh. [anchor] (mode Rentang)
 * ditandai dengan bingkai cyan. Tabel digeser mendatar bila lebih lebar dari layar; untuk memilih blok dengan
 * geser jari lihat [BlockGrid].
 */
@Composable
fun HeatGrid(
    table: MapTable,
    original: MapTable,
    selection: Set<Cell>,
    onCell: (Int, Int) -> Unit,
    onRow: (Int) -> Unit,
    onColumn: (Int) -> Unit,
    anchor: Cell? = null
) {
    val (lo, hi) = valueRange(table)
    val span = if (hi > lo) hi - lo else 1.0
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        Row {
            HeaderBox("")
            for (c in 0 until table.cols) HeaderBox(fmtAxis(table.rpmAxis[c])) { onColumn(c) }
        }
        for (r in 0 until table.rows) {
            Row {
                HeaderBox(fmtAxis(table.loadAxis[r])) { onRow(r) }
                for (c in 0 until table.cols) {
                    val v = table[r, c]
                    GridCell(
                        text = fmtNum(v, table.decimals),
                        color = heatColor(((v - lo) / span).toFloat()),
                        selected = Cell(r, c) in selection,
                        changed = v != original[r, c],
                        anchor = anchor != null && anchor.row == r && anchor.col == c,
                        onClick = { onCell(r, c) }
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------ garis 2D

data class ChartSeries(val label: String, val values: List<Double>, val color: Color)

@Composable
fun LineChart(
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    xStartLabel: String = "",
    xEndLabel: String = "",
    fixedMin: Double? = null,
    fixedMax: Double? = null
) {
    val all = series.flatMap { it.values }
    if (all.isEmpty()) return

    var lo = fixedMin ?: all.min()
    var hi = fixedMax ?: all.max()
    if (hi - lo < 1e-9) {
        lo -= 1.0
        hi += 1.0
    } else if (fixedMin == null && fixedMax == null) {
        val pad = (hi - lo) * 0.08
        lo -= pad
        hi += pad
    }
    val yLow = lo
    val yHigh = hi
    val strokePx = with(LocalDensity.current) { 2.dp.toPx() }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(height)) {
            Column(
                Modifier.fillMaxHeight().width(46.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(fmtChart(yHigh), fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = Ecu.TextDim)
                Text(fmtChart(yLow), fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = Ecu.TextDim)
            }
            Canvas(Modifier.weight(1f).fillMaxHeight()) {
                val w = size.width
                val h = size.height
                for (i in 0..4) {
                    val y = h * i / 4f
                    drawLine(Ecu.Outline, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                }
                for (s in series) {
                    val n = s.values.size
                    if (n >= 2) {
                        val path = Path()
                        for ((i, v) in s.values.withIndex()) {
                            val x = w * i / (n - 1).toFloat()
                            val y = h - ((v - yLow) / (yHigh - yLow)).toFloat() * h
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path,
                            s.color,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }
        }
        if (xStartLabel.isNotEmpty() || xEndLabel.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 46.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(xStartLabel, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = Ecu.TextDim)
                Text(xEndLabel, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = Ecu.TextDim)
            }
        }
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (s in series) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(10.dp).background(s.color, CircleShape))
                    Text(s.label, style = MaterialTheme.typography.labelSmall, color = Ecu.TextDim)
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------ permukaan 3D

private class Quad(val i0: Int, val i1: Int, val i2: Int, val i3: Int, val depth: Float, val color: Color)

/**
 * Permukaan 3D tabel mapping, digambar sendiri dengan Canvas (algoritma pelukis, tanpa library 3D).
 * Seret jari untuk memutar. Tinggi dan warna = nilai sel.
 */
@Composable
fun Surface3D(table: MapTable, modifier: Modifier = Modifier) {
    var yaw by remember { mutableFloatStateOf(0.75f) }
    var pitch by remember { mutableFloatStateOf(0.95f) }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(300.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    yaw += dragAmount.x * 0.01f
                    pitch = (pitch + dragAmount.y * 0.01f).coerceIn(0.1f, 1.5f)
                }
            }
    ) {
        val rows = table.rows
        val cols = table.cols
        if (rows < 2 || cols < 2) return@Canvas

        val (lo, hi) = valueRange(table)
        val cYaw = cos(yaw)
        val sYaw = sin(yaw)
        val cPitch = cos(pitch)
        val sPitch = sin(pitch)
        val scale = minOf(size.width, size.height) / 3.3f
        val cx = size.width / 2f
        val cy = size.height / 2f

        val n = rows * cols
        val sx = FloatArray(n)
        val sy = FloatArray(n)
        val depth = FloatArray(n)
        for (r in 0 until rows) for (c in 0 until cols) {
            val x = c.toFloat() / (cols - 1) * 2f - 1f
            val y = r.toFloat() / (rows - 1) * 2f - 1f
            val z = (if (hi > lo) ((table[r, c] - lo) / (hi - lo)).toFloat() else 0.5f) - 0.5f
            val xr = x * cYaw - y * sYaw
            val yr = x * sYaw + y * cYaw
            val zs = z * 1.2f
            val y2 = yr * cPitch - zs * sPitch
            val z2 = yr * sPitch + zs * cPitch
            val i = r * cols + c
            sx[i] = cx + xr * scale
            sy[i] = cy - z2 * scale
            depth[i] = y2
        }

        val quads = ArrayList<Quad>((rows - 1) * (cols - 1))
        for (r in 0 until rows - 1) for (c in 0 until cols - 1) {
            val i0 = r * cols + c
            val i1 = i0 + 1
            val i2 = (r + 1) * cols + c + 1
            val i3 = (r + 1) * cols + c
            val avg = (table[r, c] + table[r, c + 1] + table[r + 1, c + 1] + table[r + 1, c]) / 4.0
            val frac = if (hi > lo) ((avg - lo) / (hi - lo)).toFloat() else 0.5f
            quads.add(Quad(i0, i1, i2, i3, (depth[i0] + depth[i1] + depth[i2] + depth[i3]) / 4f, heatColor(frac)))
        }
        quads.sortByDescending { it.depth }

        for (q in quads) {
            val path = Path()
            path.moveTo(sx[q.i0], sy[q.i0])
            path.lineTo(sx[q.i1], sy[q.i1])
            path.lineTo(sx[q.i2], sy[q.i2])
            path.lineTo(sx[q.i3], sy[q.i3])
            path.close()
            drawPath(path, q.color)
            drawPath(path, Color(0x66000000), style = Stroke(width = 1f))
        }
    }
}
