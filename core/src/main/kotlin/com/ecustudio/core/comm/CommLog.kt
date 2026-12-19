package com.ecustudio.core.comm

enum class CommLevel(val label: String) { INFO("INFO"), WARN("PERINGATAN"), ERROR("ERROR") }

data class CommEvent(val timeMs: Long, val level: CommLevel, val message: String)

/**
 * Catatan kejadian komunikasi (izin, koneksi, putus, error baca) dengan kapasitas terbatas: yang terlama dibuang.
 * Hanya mencatat kejadian jalur adapter; tidak pernah memuat data ECU karena tidak ada protokol ECU.
 */
class CommLog(private val capacity: Int = 200) {
    init {
        require(capacity >= 1) { "Kapasitas minimal 1." }
    }

    private val items = ArrayList<CommEvent>()

    val events: List<CommEvent> get() = items.toList()
    val size: Int get() = items.size

    fun add(timeMs: Long, level: CommLevel, message: String) {
        // Satu baris per kejadian dan panjang terbatas, supaya ekspor teks tidak bisa dirusak oleh pesan error.
        val clean = message.replace('\r', ' ').replace('\n', ' ').trim().take(300)
        if (clean.isEmpty()) return
        items.add(CommEvent(timeMs, level, clean))
        if (items.size > capacity) items.subList(0, items.size - capacity).clear()
    }

    fun clear() {
        items.clear()
    }

    /** Teks ekspor; [formatTime] mengubah milidetik epoch menjadi tulisan waktu (diberikan pemanggil agar core tetap murni). */
    fun exportText(formatTime: (Long) -> String): String {
        val sb = StringBuilder()
        sb.append("# ECUSTUDIO COMM-LOG 1\n")
        sb.append("# Hanya kejadian jalur adapter. Tidak ada data ECU karena belum ada protokol ECU yang diimplementasikan.\n")
        for (e in items) sb.append(formatTime(e.timeMs)).append(' ').append(e.level.label).append(' ').append(e.message).append('\n')
        return sb.toString()
    }
}
