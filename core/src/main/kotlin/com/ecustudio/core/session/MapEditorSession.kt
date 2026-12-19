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

/** Isi papan klip: kotak persegi nilai (baris x kolom) yang disalin dari tabel. */
class MapClipboard(val values: List<List<Double>>) {
    init {
        require(values.isNotEmpty() && values.all { it.size == values[0].size && it.isNotEmpty() }) { "Isi papan klip tidak valid." }
    }
    val rows: Int get() = values.size
    val cols: Int get() = values[0].size
}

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

    /** Papan klip sesi ini; null bila belum ada yang disalin. */
    var clipboard: MapClipboard? = null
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

    /**
     * Memilih kotak sel dari ([row0],[col0]) sampai ([row1],[col1]); urutan sudut bebas. Bila [additive] benar,
     * kotak ditambahkan ke pilihan yang ada; bila tidak, menggantikannya. Dipakai untuk blok dengan geser jari
     * maupun mode dua ketukan.
     */
    fun selectRect(row0: Int, col0: Int, row1: Int, col1: Int, additive: Boolean = false): OpResult {
        if (!inBounds(row0, col0) || !inBounds(row1, col1)) return OpResult(false, "Blok di luar tabel.")
        val box = buildSet {
            for (r in minOf(row0, row1)..maxOf(row0, row1)) for (c in minOf(col0, col1)..maxOf(col0, col1)) add(Cell(r, c))
        }
        selection = if (additive) selection + box else box
        return OpResult(true, "")
    }

    // Dasar pilihan untuk satu gerakan geser blok: kosong, atau pilihan lama bila mode "tambah".
    private var blockBase: Set<Cell> = emptySet()

    /**
     * Memulai satu gerakan geser blok. Bila [additive] benar, pilihan yang ada dipertahankan dan blok
     * ditambahkan di atasnya; bila tidak, blok menggantikan pilihan.
     */
    fun beginBlock(additive: Boolean) {
        blockBase = if (additive) selection else emptySet()
    }

    /**
     * Memperbarui blok dari sel awal ke sel jari saat ini. Selalu dihitung ulang dari dasar gerakan, sehingga
     * menggeser balik mengecilkan blok (tidak hanya membesar).
     */
    fun dragBlock(row0: Int, col0: Int, row1: Int, col1: Int): OpResult {
        if (!inBounds(row0, col0) || !inBounds(row1, col1)) return OpResult(false, "Blok di luar tabel.")
        val box = buildSet {
            for (r in minOf(row0, row1)..maxOf(row0, row1)) for (c in minOf(col0, col1)..maxOf(col0, col1)) add(Cell(r, c))
        }
        selection = blockBase + box
        return OpResult(true, "")
    }

    /** Menukar pilihan: sel yang tidak terpilih menjadi terpilih dan sebaliknya. */
    fun invertSelection(): OpResult {
        val all = buildSet { for (r in 0 until table.rows) for (c in 0 until table.cols) add(Cell(r, c)) }
        selection = all - selection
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

    /** Mengembalikan sel terpilih ke nilai original (langkah baru, bisa di-undo). */
    fun resetSelectedToOriginal(): OpResult = commit("Kembalikan ${selection.size} sel ke original") {
        table.setCells(selection.associateWith { original[it.row, it.col] })
    }

    /** Interpolasi bilinear sel terpilih dari empat sudut kotak pilihan. */
    fun interpolateSelected(): OpResult = commit("Interpolasi ${selection.size} sel") { table.interpolate(selection) }

    // ----- papan klip -----

    /** Menyalin kotak yang membungkus sel terpilih (nilai semua sel di dalam kotak). */
    fun copySelection(): OpResult {
        if (selection.isEmpty()) return OpResult(false, "Pilih satu atau beberapa sel terlebih dahulu.")
        val r0 = selection.minOf { it.row }
        val r1 = selection.maxOf { it.row }
        val c0 = selection.minOf { it.col }
        val c1 = selection.maxOf { it.col }
        clipboard = MapClipboard((r0..r1).map { r -> (c0..c1).map { c -> table[r, c] } })
        return OpResult(true, "Disalin ${r1 - r0 + 1}x${c1 - c0 + 1} sel.")
    }

    /**
     * Menempel di pojok kiri-atas kotak pilihan. Papan klip 1x1 mengisi semua sel terpilih. Tempelan yang
     * melewati tepi tabel atau berisi nilai di luar batas DITOLAK utuh (tidak ada perubahan sebagian).
     */
    fun paste(): OpResult {
        val clip = clipboard ?: return OpResult(false, "Papan klip kosong. Salin dulu.")
        if (selection.isEmpty()) return OpResult(false, "Pilih sel tujuan terlebih dahulu.")
        if (clip.rows == 1 && clip.cols == 1) {
            val v = clip.values[0][0]
            return commit("Tempel ${fmt(v)} pada ${selection.size} sel") { table.setCells(selection.associateWith { v }) }
        }
        val r0 = selection.minOf { it.row }
        val c0 = selection.minOf { it.col }
        if (r0 + clip.rows > table.rows || c0 + clip.cols > table.cols) {
            return OpResult(false, "Tempelan ${clip.rows}x${clip.cols} melewati tepi tabel dari sel (${r0 + 1}, ${c0 + 1}).")
        }
        val values = LinkedHashMap<Cell, Double>()
        for (r in 0 until clip.rows) for (c in 0 until clip.cols) values[Cell(r0 + r, c0 + c)] = clip.values[r][c]
        return commit("Tempel ${clip.rows}x${clip.cols} di (${r0 + 1}, ${c0 + 1})") { table.setCells(values) }
    }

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
