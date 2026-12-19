package com.ecustudio.core.table

/** Hasil pemetaan titik sentuh ke bagian tabel. */
sealed class GridHit {
    /** Sudut kiri-atas (di antara header baris dan header kolom). */
    object Corner : GridHit()
    data class RowHeader(val row: Int) : GridHit()
    data class ColumnHeader(val col: Int) : GridHit()
    data class Body(val row: Int, val col: Int) : GridHit()
    /** Di luar tabel. */
    object Outside : GridHit()
}

/**
 * Geometri tabel mapping untuk pemilihan dengan sentuhan: kolom header selebar [headerWidth], baris header setinggi
 * [headerHeight], lalu [rows] x [cols] sel berukuran [cellWidth] x [cellHeight]. Semua satuan piksel yang sama.
 * Fungsi murni sehingga bisa diuji tanpa Android.
 */
class GridGeometry(
    val rows: Int,
    val cols: Int,
    val headerWidth: Float,
    val headerHeight: Float,
    val cellWidth: Float,
    val cellHeight: Float
) {
    init {
        require(rows > 0 && cols > 0) { "Tabel kosong." }
        require(headerWidth >= 0f && headerHeight >= 0f) { "Ukuran header tidak valid." }
        require(cellWidth > 0f && cellHeight > 0f) { "Ukuran sel harus positif." }
    }

    val totalWidth: Float get() = headerWidth + cellWidth * cols
    val totalHeight: Float get() = headerHeight + cellHeight * rows

    /** Memetakan titik sentuh ke bagian tabel; titik di luar batas menghasilkan [GridHit.Outside]. */
    fun hit(x: Float, y: Float): GridHit {
        if (x.isNaN() || y.isNaN() || x < 0f || y < 0f || x >= totalWidth || y >= totalHeight) return GridHit.Outside
        val inHeaderCol = x < headerWidth
        val inHeaderRow = y < headerHeight
        return when {
            inHeaderCol && inHeaderRow -> GridHit.Corner
            inHeaderRow -> GridHit.ColumnHeader(colAt(x))
            inHeaderCol -> GridHit.RowHeader(rowAt(y))
            else -> GridHit.Body(rowAt(y), colAt(x))
        }
    }

    /**
     * Sel isi terdekat untuk titik mana pun, termasuk di luar tabel atau di atas header. Dipakai saat jari digeser
     * melewati tepi: blok tetap mengikuti sampai sel paling ujung, tidak macet di tepi.
     */
    fun clampedCell(x: Float, y: Float): Cell = Cell(rowAt(y), colAt(x))

    private fun colAt(x: Float): Int = (((x - headerWidth) / cellWidth).toInt()).coerceIn(0, cols - 1)
    private fun rowAt(y: Float): Int = (((y - headerHeight) / cellHeight).toInt()).coerceIn(0, rows - 1)
}
