package com.ecustudio.core.session

import com.ecustudio.core.codec.MapCodec
import com.ecustudio.core.codec.MapOrigin
import com.ecustudio.core.files.OpResult
import com.ecustudio.core.history.MapHistory
import com.ecustudio.core.table.AdjustMode
import com.ecustudio.core.table.Cell
import com.ecustudio.core.table.MapDiff
import com.ecustudio.core.table.MapTable
import com.ecustudio.core.table.SafetyAdvisor
import com.ecustudio.core.table.SafetyWarning
import java.util.Locale

/**
 * Sesi penyuntingan satu tabel mapping: tabel, riwayat (undo/redo), pilihan sel, dan operasi edit.
 * Semua operasi mengembalikan [OpResult]; edit yang melanggar batas ditolak utuh (tidak ada perubahan sebagian).
 * [origin] tidak pernah berubah: tabel SIMULASI tetap SIMULASI walau diedit atau diekspor.
 */
class MapEditorSession(initial: MapTable, val origin: MapOrigin) {
    val history = MapHistory(initial)

    /** Id baris di database setelah disimpan (null bila belum pernah disimpan). */
    var savedId: Long? = null

    var selection: Set<Cell> = emptySet()
        private set

    val table: MapTable get() = history.current
    val original: MapTable get() = history.original
    val hasChanges: Boolean get() = table != original
    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    // ----- pilihan sel -----

    private fun inBounds(row: Int, col: Int) = row in 0 until table.rows && col in 0 until table.cols

    fun toggle(row: Int, col: Int): OpResult {
        if (!inBounds(row, col)) return OpResult(false, "Sel di luar tabel.")
        val cell = Cell(row, col)
        selection = if (cell in selection) selection - cell else selection + cell
        return OpResult(true, "")
    }

    fun selectAll(): OpResult {
        selection = buildSet { for (r in 0 until table.rows) for (c in 0 until table.cols) add(Cell(r, c)) }
        return OpResult(true, "")
    }

    fun selectRow(row: Int): OpResult {
        if (row !in 0 until table.rows) return OpResult(false, "Baris di luar tabel.")
        selection = (0 until table.cols).map { Cell(row, it) }.toSet()
        return OpResult(true, "")
    }

    fun selectColumn(col: Int): OpResult {
        if (col !in 0 until table.cols) return OpResult(false, "Kolom di luar tabel.")
        selection = (0 until table.rows).map { Cell(it, col) }.toSet()
        return OpResult(true, "")
    }

    fun clearSelection(): OpResult {
        selection = emptySet()
        return OpResult(true, "")
    }

    // ----- edit -----

    private fun commit(label: String, build: () -> MapTable): OpResult {
        if (selection.isEmpty()) return OpResult(false, "Pilih satu atau beberapa sel terlebih dahulu.")
        return try {
            val t = build()
            if (history.commit(label, t)) OpResult(true, label) else OpResult(true, "Tidak ada perubahan nilai.")
        } catch (e: IllegalArgumentException) {
            OpResult(false, e.message ?: "Perubahan ditolak.")
        }
    }

    fun adjustSelected(mode: AdjustMode, amount: Double): OpResult {
        val n = selection.size
        val label = when (mode) {
            AdjustMode.ADD -> "Tambah ${fmt(amount)} pada $n sel"
            AdjustMode.PERCENT -> "Ubah ${fmt(amount)}% pada $n sel"
        }
        return commit(label) { table.adjust(selection, mode, amount) }
    }

    fun setSelected(value: Double): OpResult = commit("Set ${fmt(value)} pada ${selection.size} sel") {
        var t = table
        for (c in selection) t = t.withValue(c.row, c.col, value)
        t
    }

    fun smoothSelected(): OpResult = commit("Haluskan ${selection.size} sel") { table.smooth(selection) }

    // ----- riwayat -----

    fun undo(): OpResult =
        if (history.undo()) OpResult(true, "Dibatalkan.") else OpResult(false, "Tidak ada yang bisa dibatalkan.")

    fun redo(): OpResult =
        if (history.redo()) OpResult(true, "Diulang.") else OpResult(false, "Tidak ada yang bisa diulang.")

    fun jumpTo(index: Int): OpResult =
        if (history.jumpTo(index)) OpResult(true, "Pindah ke versi ${index + 1}.") else OpResult(false, "Versi tidak ada.")

    /** Mengembalikan isi ke original sebagai langkah baru (masih bisa di-undo). */
    fun resetToOriginal(): OpResult {
        if (!hasChanges) return OpResult(true, "Sudah sama dengan original.")
        history.commit("Kembalikan ke original", original)
        return OpResult(true, "Dikembalikan ke original.")
    }

    // ----- analisis & ekspor -----

    fun warnings(): List<SafetyWarning> = SafetyAdvisor.analyze(original, table)

    fun diff(): MapDiff = MapDiff.compare(original, table)

    fun exportText(): String = MapCodec.encode(table, origin)

    private fun fmt(v: Double): String = String.format(Locale.ROOT, "%.2f", v)

    companion object {
        /**
         * Memulihkan sesi tersimpan: [baseText] jadi original (pembanding before/after),
         * [currentText] jadi versi aktif. Melempar [com.ecustudio.core.codec.MapFormatException]
         * atau [IllegalArgumentException] bila isinya tidak valid atau tidak serasi.
         */
        fun fromTexts(baseText: String, currentText: String): MapEditorSession {
            val base = MapCodec.decode(baseText)
            val cur = MapCodec.decode(currentText)
            require(base.origin == cur.origin) { "Asal data (SIMULASI/USER) tidak sama antara original dan versi aktif." }
            val s = MapEditorSession(base.table, base.origin)
            if (cur.table != base.table) s.history.commit("Dimuat dari penyimpanan", cur.table)
            return s
        }

        fun fromText(text: String): MapEditorSession {
            val d = MapCodec.decode(text)
            return MapEditorSession(d.table, d.origin)
        }
    }
}
