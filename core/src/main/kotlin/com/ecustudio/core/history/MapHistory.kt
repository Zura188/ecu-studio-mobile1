package com.ecustudio.core.history

import com.ecustudio.core.table.MapTable

data class HistoryEntry(val label: String, val table: MapTable, val timeMs: Long)

/** Riwayat perubahan sebuah tabel: undo, redo, lompat ke versi tertentu. Entri 0 adalah ORIGINAL. */
class MapHistory(
    initial: MapTable,
    private val maxEntries: Int = 200,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val list = mutableListOf(HistoryEntry("Original", initial, clock()))

    var currentIndex: Int = 0
        private set

    val original: MapTable get() = list[0].table
    val current: MapTable get() = list[currentIndex].table
    val canUndo: Boolean get() = currentIndex > 0
    val canRedo: Boolean get() = currentIndex < list.size - 1

    fun entries(): List<HistoryEntry> = list.toList()

    /** Menyimpan versi baru. Mengembalikan false bila tabel identik dengan versi saat ini. */
    fun commit(label: String, table: MapTable): Boolean {
        require(table.sameShapeAs(original)) { "Tabel baru berbeda bentuk dengan tabel original." }
        if (table == current) return false
        while (list.size - 1 > currentIndex) list.removeAt(list.size - 1)
        list.add(HistoryEntry(label, table, clock()))
        currentIndex = list.size - 1
        if (list.size > maxEntries) {
            list.removeAt(1)
            currentIndex--
        }
        return true
    }

    fun undo(): Boolean {
        if (!canUndo) return false
        currentIndex--
        return true
    }

    fun redo(): Boolean {
        if (!canRedo) return false
        currentIndex++
        return true
    }

    fun jumpTo(index: Int): Boolean {
        if (index !in 0 until list.size) return false
        currentIndex = index
        return true
    }
}
