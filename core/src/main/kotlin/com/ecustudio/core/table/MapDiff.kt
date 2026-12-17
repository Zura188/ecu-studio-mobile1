package com.ecustudio.core.table

import kotlin.math.abs

data class CellChange(val row: Int, val col: Int, val before: Double, val after: Double) {
    val delta: Double get() = after - before
}

/** Perbandingan before/after dua tabel yang bentuk dan sumbunya sama. */
data class MapDiff(val changes: List<CellChange>) {
    val changedCount: Int get() = changes.size
    val maxAbsDelta: Double get() = changes.maxOfOrNull { abs(it.delta) } ?: 0.0

    companion object {
        fun compare(before: MapTable, after: MapTable): MapDiff {
            require(before.sameShapeAs(after)) { "Tabel tidak bisa dibandingkan: sumbu RPM atau beban berbeda." }
            val out = ArrayList<CellChange>()
            for (r in 0 until before.rows) for (c in 0 until before.cols) {
                val b = before[r, c]
                val a = after[r, c]
                if (a != b) out.add(CellChange(r, c, b, a))
            }
            return MapDiff(out)
        }
    }
}
