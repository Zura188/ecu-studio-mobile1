package com.ecustudio.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ecustudio.core.table.Cell
import com.ecustudio.core.table.GridGeometry
import com.ecustudio.core.table.GridHit
import com.ecustudio.core.table.MapTable
import java.util.Locale

/**
 * Tabel mapping untuk memilih BLOK sel dengan geser jari. Seluruh tabel dipaskan ke lebar layar (tanpa gulir
 * mendatar, karena gulir akan berebut gerakan dengan geser blok), sehingga sel kecil; angka di dalam sel diperkecil
 * atau disembunyikan bila tidak muat, dan nilai sel yang terakhir disentuh ditampilkan oleh pemanggil.
 *
 * Gerakan: sentuh sel lalu geser ke sel lawan sudut; blok persegi mengikuti jari (juga saat menggeser balik
 * dan saat jari melewati tepi). Sentuhan tanpa geser memilih satu sel. Ketuk header kolom/baris memilih satu
 * kolom/baris, ketuk sudut kiri-atas memilih semua. Gulir halaman dari area di luar tabel.
 *
 * Pemetaan sentuhan ke sel dihitung oleh [GridGeometry] di :core (diuji unit).
 */
@Composable
fun BlockGrid(
    table: MapTable,
    original: MapTable,
    selection: Set<Cell>,
    onBegin: () -> Unit,
    onBlock: (start: Cell, end: Cell) -> Unit,
    onRow: (Int) -> Unit,
    onColumn: (Int) -> Unit,
    onAll: () -> Unit,
    onTouch: (Cell) -> Unit
) {
    val (lo, hi) = valueRange(table)
    val span = if (hi > lo) hi - lo else 1.0
    val density = LocalDensity.current

    val begin by rememberUpdatedState(onBegin)
    val block by rememberUpdatedState(onBlock)
    val rowTap by rememberUpdatedState(onRow)
    val colTap by rememberUpdatedState(onColumn)
    val allTap by rememberUpdatedState(onAll)
    val touch by rememberUpdatedState(onTouch)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val headerW = 34.dp
        val headerH = 22.dp
        val cellH = 28.dp
        val cellW = (maxWidth - headerW) / table.cols
        // PENTING: geo harus stabil antar-rekomposisi. Ia menjadi kunci pointerInput; objek baru tiap rekomposisi
        // (setiap perubahan pilihan merekomposisi layar) akan memulai ulang penangan sentuhan di tengah geseran.
        val geo = remember(maxWidth, density.density, table.rows, table.cols) {
            with(density) {
                GridGeometry(
                    rows = table.rows,
                    cols = table.cols,
                    headerWidth = headerW.toPx(),
                    headerHeight = headerH.toPx(),
                    cellWidth = cellW.toPx(),
                    cellHeight = cellH.toPx()
                )
            }
        }
        val numberSize = when {
            cellW >= 34.dp -> 10.sp
            cellW >= 28.dp -> 9.sp
            cellW >= 22.dp -> 7.sp
            else -> null
        }

        Column(
            Modifier
                .fillMaxWidth()
                .pointerInput(geo) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val hit = geo.hit(down.position.x, down.position.y)
                        if (hit is GridHit.Body) {
                            // Gerakan blok: kita yang memegang sentuhan ini sampai jari diangkat.
                            val start = Cell(hit.row, hit.col)
                            down.consume()
                            begin()
                            touch(start)
                            block(start, start)
                            var last = start
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val cell = geo.clampedCell(change.position.x, change.position.y)
                                if (cell != last) {
                                    last = cell
                                    touch(cell)
                                    block(start, cell)
                                }
                                change.consume()
                            }
                        } else if (hit != GridHit.Outside) {
                            // Header: dihitung sebagai ketukan bila jari diangkat di header yang sama dan
                            // sentuhan tidak diambil alih (misalnya oleh gulir halaman).
                            var released: GridHit? = null
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                if (!change.pressed) {
                                    released = geo.hit(change.position.x, change.position.y)
                                    break
                                }
                            }
                            if (released == hit) {
                                when (hit) {
                                    is GridHit.RowHeader -> rowTap(hit.row)
                                    is GridHit.ColumnHeader -> colTap(hit.col)
                                    GridHit.Corner -> allTap()
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
        ) {
            Row {
                HeaderCell("", headerW, headerH)
                for (c in 0 until table.cols) HeaderCell(fmtAxisShort(table.rpmAxis[c]), cellW, headerH)
            }
            for (r in 0 until table.rows) {
                Row {
                    HeaderCell(fmtAxisShort(table.loadAxis[r]), headerW, cellH)
                    for (c in 0 until table.cols) {
                        val v = table[r, c]
                        val selected = Cell(r, c) in selection
                        BlockCell(
                            width = cellW,
                            height = cellH,
                            color = heatColor(((v - lo) / span).toFloat()),
                            selected = selected,
                            changed = v != original[r, c],
                            text = if (numberSize != null) fmtNum(v, table.decimals) else null,
                            textSize = numberSize
                        )
                    }
                }
            }
        }
    }
}

/** Label sumbu singkat: 1000 menjadi "1k", 2500 menjadi "2.5k"; nilai kecil tetap apa adanya. */
private fun fmtAxisShort(v: Double): String =
    if (v >= 1000.0) {
        val k = v / 1000.0
        if (k == Math.floor(k)) "${k.toInt()}k" else String.format(Locale.ROOT, "%.1fk", k)
    } else fmtAxis(v)

@Composable
private fun HeaderCell(text: String, width: Dp, height: Dp) {
    Box(Modifier.size(width, height), contentAlignment = Alignment.Center) {
        Text(
            text,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = Ecu.TextDim,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun BlockCell(
    width: Dp,
    height: Dp,
    color: Color,
    selected: Boolean,
    changed: Boolean,
    text: String?,
    textSize: TextUnit?
) {
    Box(
        Modifier
            .size(width, height)
            .padding(0.5.dp)
            .background(color)
            .then(if (selected) Modifier.border(1.5.dp, Color.White) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (text != null && textSize != null) {
            Text(
                text,
                fontFamily = FontFamily.Monospace,
                fontSize = textSize,
                color = Color.White,
                maxLines = 1,
                softWrap = false
            )
        }
        if (changed) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(1.dp)
                    .size(4.dp)
                    .background(Ecu.Amber, CircleShape)
            )
        }
    }
}
