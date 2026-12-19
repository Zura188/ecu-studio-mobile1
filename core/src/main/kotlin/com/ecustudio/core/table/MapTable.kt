package com.ecustudio.core.table

import kotlin.math.pow

enum class MapKind { FUEL, IGNITION, AFR_TARGET, OTHER }

enum class AdjustMode { ADD, PERCENT }

data class Cell(val row: Int, val col: Int)

internal fun roundTo(v: Double, decimals: Int): Double {
    val f = 10.0.pow(decimals)
    return Math.round(v * f) / f
}

internal fun checkAxis(axis: List<Double>, label: String) {
    require(axis.isNotEmpty()) { "Sumbu $label kosong." }
    require(axis.all { it.isFinite() }) { "Sumbu $label berisi nilai tidak valid." }
    for (i in 1 until axis.size) {
        require(axis[i] > axis[i - 1]) { "Sumbu $label harus naik ketat." }
    }
}

/** Mencari dua indeks pengapit dan fraksi interpolasi. Di luar rentang, nilai dijepit ke tepi. */
internal fun bracket(axis: List<Double>, x: Double): Triple<Int, Int, Double> {
    if (axis.size == 1 || x <= axis.first()) return Triple(0, 0, 0.0)
    if (x >= axis.last()) return Triple(axis.size - 1, axis.size - 1, 0.0)
    var hi = 1
    while (axis[hi] < x) hi++
    val lo = hi - 1
    return Triple(lo, hi, (x - axis[lo]) / (axis[hi] - axis[lo]))
}

/**
 * Tabel mapping 2D (sumbu RPM x sumbu beban/TPS). Immutable: setiap edit menghasilkan tabel baru,
 * sehingga undo/redo dan perbandingan before/after aman. Nilai selalu divalidasi terhadap batas
 * [minValue]..[maxValue]; edit di luar batas DITOLAK (tidak dijepit diam-diam).
 *
 * Baris = sumbu beban ([loadAxis]), kolom = sumbu RPM ([rpmAxis]).
 */
class MapTable private constructor(
    val name: String,
    val kind: MapKind,
    val unit: String,
    val loadLabel: String,
    val rpmAxis: List<Double>,
    val loadAxis: List<Double>,
    private val data: DoubleArray,
    val minValue: Double,
    val maxValue: Double,
    val decimals: Int
) {
    val cols: Int get() = rpmAxis.size
    val rows: Int get() = loadAxis.size

    private fun checkCell(row: Int, col: Int) {
        require(row in 0 until rows && col in 0 until cols) { "Sel ($row, $col) di luar tabel ${rows}x$cols." }
    }

    operator fun get(row: Int, col: Int): Double {
        checkCell(row, col)
        return data[row * cols + col]
    }

    fun rowValues(row: Int): List<Double> = (0 until cols).map { this[row, it] }

    fun toRows(): List<List<Double>> = (0 until rows).map { rowValues(it) }

    private fun withCells(newValues: Map<Cell, Double>): MapTable {
        val copy = data.copyOf()
        for ((cell, raw) in newValues) {
            checkCell(cell.row, cell.col)
            require(raw.isFinite()) { "Nilai tidak valid." }
            val v = roundTo(raw, decimals)
            require(v >= minValue && v <= maxValue) {
                "Nilai $v di luar batas $minValue..$maxValue $unit (baris ${cell.row + 1}, kolom ${cell.col + 1})."
            }
            copy[cell.row * cols + cell.col] = v
        }
        return MapTable(name, kind, unit, loadLabel, rpmAxis, loadAxis, copy, minValue, maxValue, decimals)
    }

    fun withValue(row: Int, col: Int, value: Double): MapTable =
        withCells(mapOf(Cell(row, col) to value))

    /** Mengisi banyak sel sekaligus dengan nilai masing-masing. Semua-atau-tidak-sama-sekali, divalidasi batas. */
    fun setCells(values: Map<Cell, Double>): MapTable {
        require(values.isNotEmpty()) { "Tidak ada sel yang diisi." }
        return withCells(values)
    }

    /**
     * Interpolasi bilinear untuk sel terpilih, dari empat sudut kotak yang membungkus pilihan.
     * Nilai di sudut dipakai sebagai jangkar (tidak diubah bila tidak dipilih). Posisi dihitung dari nilai sumbu,
     * bukan dari nomor sel, sehingga sumbu yang jaraknya tidak merata tetap benar.
     */
    fun interpolate(cells: Set<Cell>): MapTable {
        require(cells.isNotEmpty()) { "Tidak ada sel yang dipilih." }
        cells.forEach { checkCell(it.row, it.col) }
        val r0 = cells.minOf { it.row }
        val r1 = cells.maxOf { it.row }
        val c0 = cells.minOf { it.col }
        val c1 = cells.maxOf { it.col }
        require(r1 > r0 || c1 > c0) { "Interpolasi butuh pilihan minimal dua sel yang berbeda posisi." }
        val tl = this[r0, c0]
        val tr = this[r0, c1]
        val bl = this[r1, c0]
        val br = this[r1, c1]
        val out = LinkedHashMap<Cell, Double>()
        for (cell in cells) {
            val fc = if (c1 == c0) 0.0 else (rpmAxis[cell.col] - rpmAxis[c0]) / (rpmAxis[c1] - rpmAxis[c0])
            val fr = if (r1 == r0) 0.0 else (loadAxis[cell.row] - loadAxis[r0]) / (loadAxis[r1] - loadAxis[r0])
            val top = tl * (1 - fc) + tr * fc
            val bottom = bl * (1 - fc) + br * fc
            out[cell] = top * (1 - fr) + bottom * fr
        }
        return withCells(out)
    }

    /** Menambah atau mengalikan banyak sel sekaligus. Semua-atau-tidak-sama-sekali. */
    fun adjust(cells: Set<Cell>, mode: AdjustMode, amount: Double): MapTable {
        require(cells.isNotEmpty()) { "Tidak ada sel yang dipilih." }
        require(amount.isFinite()) { "Jumlah penyesuaian tidak valid." }
        return withCells(cells.associateWith { c ->
            val old = this[c.row, c.col]
            when (mode) {
                AdjustMode.ADD -> old + amount
                AdjustMode.PERCENT -> old * (1.0 + amount / 100.0)
            }
        })
    }

    /** Haluskan sel terpilih dengan rata-rata 3x3 (memakai nilai sebelum penghalusan). */
    fun smooth(cells: Set<Cell>): MapTable {
        require(cells.isNotEmpty()) { "Tidak ada sel yang dipilih." }
        val out = LinkedHashMap<Cell, Double>()
        for (c in cells) {
            checkCell(c.row, c.col)
            var sum = 0.0
            var n = 0
            for (dr in -1..1) for (dc in -1..1) {
                val r = c.row + dr
                val k = c.col + dc
                if (r in 0 until rows && k in 0 until cols) {
                    sum += data[r * cols + k]
                    n++
                }
            }
            out[c] = sum / n
        }
        return withCells(out)
    }

    /** Interpolasi bilinear; di luar rentang sumbu nilai dijepit ke tepi. */
    fun valueAt(rpm: Double, load: Double): Double {
        val (c0, c1, tc) = bracket(rpmAxis, rpm)
        val (r0, r1, tr) = bracket(loadAxis, load)
        val top = data[r0 * cols + c0] * (1 - tc) + data[r0 * cols + c1] * tc
        val bottom = data[r1 * cols + c0] * (1 - tc) + data[r1 * cols + c1] * tc
        return top * (1 - tr) + bottom * tr
    }

    fun sameShapeAs(other: MapTable): Boolean = rpmAxis == other.rpmAxis && loadAxis == other.loadAxis

    override fun equals(other: Any?): Boolean =
        other is MapTable && name == other.name && kind == other.kind && unit == other.unit &&
            loadLabel == other.loadLabel && rpmAxis == other.rpmAxis && loadAxis == other.loadAxis &&
            minValue == other.minValue && maxValue == other.maxValue && decimals == other.decimals &&
            data.contentEquals(other.data)

    override fun hashCode(): Int = 31 * name.hashCode() + data.contentHashCode()

    override fun toString(): String = "MapTable($name, ${rows}x$cols $unit)"

    companion object {
        fun create(
            name: String,
            kind: MapKind,
            unit: String,
            loadLabel: String,
            rpmAxis: List<Double>,
            loadAxis: List<Double>,
            values: List<List<Double>>,
            minValue: Double,
            maxValue: Double,
            decimals: Int
        ): MapTable {
            require(name.isNotBlank()) { "Nama tabel kosong." }
            require(decimals in 0..4) { "Jumlah desimal harus 0..4." }
            require(minValue < maxValue) { "Batas min harus lebih kecil dari max." }
            checkAxis(rpmAxis, "RPM")
            checkAxis(loadAxis, loadLabel)
            require(values.size == loadAxis.size) { "Jumlah baris (${values.size}) tidak sama dengan sumbu beban (${loadAxis.size})." }
            val data = DoubleArray(rpmAxis.size * loadAxis.size)
            for ((r, row) in values.withIndex()) {
                require(row.size == rpmAxis.size) { "Baris ${r + 1} berisi ${row.size} nilai, seharusnya ${rpmAxis.size}." }
                for ((c, raw) in row.withIndex()) {
                    require(raw.isFinite()) { "Nilai tidak valid di baris ${r + 1}, kolom ${c + 1}." }
                    val v = roundTo(raw, decimals)
                    require(v >= minValue && v <= maxValue) {
                        "Nilai $v di luar batas $minValue..$maxValue $unit (baris ${r + 1}, kolom ${c + 1})."
                    }
                    data[r * rpmAxis.size + c] = v
                }
            }
            return MapTable(name, kind, unit, loadLabel, rpmAxis.toList(), loadAxis.toList(), data, minValue, maxValue, decimals)
        }

        fun fromFunction(
            name: String,
            kind: MapKind,
            unit: String,
            loadLabel: String,
            rpmAxis: List<Double>,
            loadAxis: List<Double>,
            minValue: Double,
            maxValue: Double,
            decimals: Int,
            fn: (rpm: Double, load: Double) -> Double
        ): MapTable = create(
            name, kind, unit, loadLabel, rpmAxis, loadAxis,
            loadAxis.map { load -> rpmAxis.map { rpm -> fn(rpm, load) } },
            minValue, maxValue, decimals
        )
    }
}
