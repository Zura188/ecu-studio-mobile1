package com.ecustudio.core.log

import com.ecustudio.core.sim.LiveSample

/** Satu kanal data pada log: [id] dan [unit] diurai dari header kolom bentuk `id[unit]`. */
data class LogChannel(val id: String, val unit: String, val index: Int)

/** Kanal data (tanpa kolom waktu) pada log ini. */
fun LogData.channels(): List<LogChannel> = columns.mapIndexedNotNull { i, name ->
    if (i == 0) null else {
        val open = name.indexOf('[')
        if (open > 0 && name.endsWith("]")) LogChannel(name.substring(0, open), name.substring(open + 1, name.length - 1), i)
        else LogChannel(name, "", i)
    }
}

/** Deret nilai satu kanal (null = sel kosong di log). Kanal tak dikenal menghasilkan daftar kosong. */
fun LogData.series(id: String): List<Double?> {
    val ch = channels().firstOrNull { it.id == id } ?: return emptyList()
    return rows.map { it[ch.index] }
}

data class ChannelStats(val id: String, val unit: String, val count: Int, val min: Double, val max: Double, val mean: Double)

data class ChannelComparison(
    val id: String,
    val unit: String,
    val a: ChannelStats,
    val b: ChannelStats,
    /** b - a untuk rata-rata, minimum, dan maksimum. */
    val meanDelta: Double,
    val minDelta: Double,
    val maxDelta: Double
)

data class LogComparison(
    val modeA: String,
    val modeB: String,
    val common: List<ChannelComparison>,
    val onlyInA: List<String>,
    val onlyInB: List<String>,
    /** Kanal yang id-nya sama tetapi satuannya berbeda: tidak dibandingkan. */
    val unitMismatch: List<String>,
    val warnings: List<String>
)

object LogAnalysis {
    /** Statistik tiap kanal; kanal yang tidak punya satu pun nilai dilewati. Sel kosong tidak dihitung. */
    fun stats(log: LogData): List<ChannelStats> = log.channels().mapNotNull { ch ->
        var n = 0
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        var sum = 0.0
        for (row in log.rows) {
            val v = row[ch.index] ?: continue
            if (!v.isFinite()) continue
            n++
            sum += v
            if (v < lo) lo = v
            if (v > hi) hi = v
        }
        if (n == 0) null else ChannelStats(ch.id, ch.unit, n, lo, hi, sum / n)
    }

    /**
     * Rata-rata sebuah kanal per kelompok RPM (lebar [bucketRpm]), diurutkan menurut RPM. Dipakai untuk grafik
     * "nilai terhadap RPM" (mis. AFR terhadap RPM). Baris tanpa RPM atau tanpa nilai kanal dilewati. Hasil: pasangan
     * (batas bawah kelompok, rata-rata). Ini analisis log yang direkam, BUKAN pengukuran daya.
     */
    fun byRpm(log: LogData, channelId: String, bucketRpm: Double = 500.0): List<Pair<Double, Double>> {
        require(bucketRpm.isFinite() && bucketRpm >= 10.0) { "Lebar kelompok RPM minimal 10." }
        val rpm = log.series("rpm")
        val y = log.series(channelId)
        if (rpm.isEmpty() || y.isEmpty()) return emptyList()
        val sums = java.util.TreeMap<Double, DoubleArray>()
        for (i in rpm.indices) {
            val r = rpm[i] ?: continue
            val v = y[i] ?: continue
            if (!r.isFinite() || !v.isFinite() || r < 0.0) continue
            val key = Math.floor(r / bucketRpm) * bucketRpm
            val acc = sums.getOrPut(key) { DoubleArray(2) }
            acc[0] += v
            acc[1] += 1.0
        }
        return sums.map { (k, a) -> k to a[0] / a[1] }
    }

    /** Membandingkan dua log. Log dengan mode berbeda (SIMULASI vs ECU) tetap dibandingkan tetapi diberi peringatan. */
    fun compare(a: LogData, b: LogData): LogComparison {
        val sa = stats(a).associateBy { it.id }
        val sb = stats(b).associateBy { it.id }
        val common = ArrayList<ChannelComparison>()
        val mismatch = ArrayList<String>()
        for ((id, x) in sa) {
            val y = sb[id] ?: continue
            if (x.unit != y.unit) {
                mismatch.add(id)
                continue
            }
            common.add(ChannelComparison(id, x.unit, x, y, y.mean - x.mean, y.min - x.min, y.max - x.max))
        }
        val warnings = ArrayList<String>()
        if (a.mode != b.mode) warnings.add("Mode log berbeda (${a.mode} vs ${b.mode}): jangan menyimpulkan perbandingan seolah satu sumber data.")
        return LogComparison(
            modeA = a.mode,
            modeB = b.mode,
            common = common,
            onlyInA = sa.keys.filter { it !in sb },
            onlyInB = sb.keys.filter { it !in sa },
            unitMismatch = mismatch,
            warnings = warnings
        )
    }
}

/**
 * Pemutar ulang log: posisi dihitung dari kolom waktu (`time_ms`, harus naik tidak menurun). Tidak memakai jam;
 * kemajuan hanya lewat [advance], sehingga dapat diuji.
 */
class LogPlayer(val log: LogData) {
    private val times: LongArray

    init {
        require(log.columns.firstOrNull() == "time_ms") { "Kolom pertama log harus time_ms." }
        require(log.rows.isNotEmpty()) { "Log kosong, tidak ada yang bisa diputar." }
        times = LongArray(log.rows.size)
        for ((i, row) in log.rows.withIndex()) {
            val t = row[0]
            require(t != null && t.isFinite() && t >= 0.0) { "Waktu tidak valid pada baris ${i + 1}." }
            times[i] = t.toLong()
            require(i == 0 || times[i] >= times[i - 1]) { "Waktu log harus tidak menurun (baris ${i + 1})." }
        }
    }

    val size: Int get() = times.size
    val durationMs: Long get() = times.last() - times.first()

    var index: Int = 0
        private set
    var playing: Boolean = false
        private set

    /** Waktu relatif terhadap awal log, milidetik. */
    val positionMs: Long get() = times[index] - times.first()

    fun play() {
        if (index >= size - 1) index = 0
        playing = true
    }

    fun pause() {
        playing = false
    }

    /** Lompat ke baris [i]; false bila di luar rentang (posisi tidak berubah). */
    fun seek(i: Int): Boolean {
        if (i !in 0 until size) return false
        index = i
        return true
    }

    /** Lompat ke pecahan 0..1 dari durasi (baris terakhir yang waktunya tidak melebihi titik itu). */
    fun seekFraction(f: Double): Boolean {
        if (!f.isFinite() || f < 0.0 || f > 1.0) return false
        index = rowAtOrBefore(times.first() + (durationMs * f).toLong())
        return true
    }

    /** Memajukan waktu putar sebesar [dtMs] x [speed]. Berhenti otomatis di baris terakhir. */
    fun advance(dtMs: Long, speed: Double = 1.0) {
        if (!playing || dtMs <= 0 || !(speed > 0.0)) return
        val target = times[index] + (dtMs * speed).toLong()
        index = rowAtOrBefore(target)
        if (index >= size - 1) playing = false
    }

    /** Baris saat ini sebagai sampel; sel kosong tidak dimasukkan. */
    fun current(): LiveSample {
        val row = log.rows[index]
        val values = LinkedHashMap<String, Double>()
        for (ch in log.channels()) row[ch.index]?.let { if (it.isFinite()) values[ch.id] = it }
        return LiveSample(times[index] - times.first(), values)
    }

    private fun rowAtOrBefore(timeMs: Long): Int {
        var lo = 0
        var hi = times.size - 1
        var ans = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (times[mid] <= timeMs) {
                ans = mid
                lo = mid + 1
            } else hi = mid - 1
        }
        return ans
    }
}

/** Laporan teks ringkas hasil analisis log untuk diekspor. Selalu menyebut mode log dan bahwa ini bukan data daya. */
object AnalysisReport {
    fun build(name: String, log: LogData, note: String, other: Pair<String, LogData>? = null): String {
        val sb = StringBuilder()
        sb.append("LAPORAN ANALISIS LOG - ECU STUDIO MOBILE\n")
        sb.append("File      : ").append(name).append('\n')
        sb.append("Mode data : ").append(log.mode).append('\n')
        if (log.mode == "SIMULASI") sb.append("PERINGATAN: data SIMULASI buatan aplikasi, BUKAN data ECU asli.\n")
        sb.append("Baris     : ").append(log.rows.size).append('\n')
        sb.append("Catatan: tidak ada klaim daya/torsi; aplikasi ini tidak mengukur dyno.\n\n")
        sb.append("Statistik kanal (n, min, maks, rata-rata)\n")
        for (s in LogAnalysis.stats(log)) {
            sb.append(String.format(java.util.Locale.ROOT, "- %s [%s]: n=%d min=%.3f maks=%.3f rata=%.3f\n", s.id, s.unit, s.count, s.min, s.max, s.mean))
        }
        if (other != null) {
            val c = LogAnalysis.compare(log, other.second)
            sb.append("\nPerbandingan dengan ").append(other.first).append(" (mode ").append(other.second.mode).append(")\n")
            for (w in c.warnings) sb.append("! ").append(w).append('\n')
            for (x in c.common) {
                sb.append(String.format(java.util.Locale.ROOT, "- %s [%s]: selisih rata-rata %+.3f, min %+.3f, maks %+.3f\n", x.id, x.unit, x.meanDelta, x.minDelta, x.maxDelta))
            }
            if (c.onlyInA.isNotEmpty()) sb.append("Hanya di log ini: ").append(c.onlyInA.joinToString(", ")).append('\n')
            if (c.onlyInB.isNotEmpty()) sb.append("Hanya di log pembanding: ").append(c.onlyInB.joinToString(", ")).append('\n')
            if (c.unitMismatch.isNotEmpty()) sb.append("Satuan berbeda (tidak dibandingkan): ").append(c.unitMismatch.joinToString(", ")).append('\n')
        }
        sb.append("\nCatatan uji\n")
        sb.append(if (note.isBlank()) "(kosong)" else note.trim()).append('\n')
        return sb.toString()
    }
}
