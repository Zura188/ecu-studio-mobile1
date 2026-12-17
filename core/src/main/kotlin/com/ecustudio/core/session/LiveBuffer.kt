package com.ecustudio.core.session

import com.ecustudio.core.sim.LiveSample

/**
 * Penyangga sampel live data terakhir untuk grafik (yang terlama dibuang bila melebihi [capacity]).
 *
 * Sengaja hanya memakai ArrayList + add/subList/lastOrNull. API koleksi berurutan seperti addLast,
 * removeFirst, getFirst, dan getLast berperilaku berbeda antar versi Kotlin/JDK (JDK 21 menambah anggota
 * dengan nama yang sama, dan di Android bisa gagal pada perangkat lama), jadi tidak dipakai di sini.
 */
class LiveBuffer(private val capacity: Int = 300) {
    init {
        require(capacity > 0) { "Kapasitas harus positif." }
    }

    private val samples = ArrayList<LiveSample>()

    val size: Int get() = samples.size

    fun append(sample: LiveSample) {
        samples.add(sample)
        val extra = samples.size - capacity
        if (extra > 0) samples.subList(0, extra).clear()
    }

    fun clear() = samples.clear()

    fun latest(): LiveSample? = samples.lastOrNull()

    /** Deret nilai satu kanal, dari yang terlama ke terbaru. Sampel tanpa kanal itu dilewati. */
    fun series(channelId: String): List<Double> = samples.mapNotNull { it.values[channelId] }
}
