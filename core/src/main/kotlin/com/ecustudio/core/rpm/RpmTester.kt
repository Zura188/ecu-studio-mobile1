package com.ecustudio.core.rpm

import com.ecustudio.core.profile.BuildPolicy
import com.ecustudio.core.profile.EcuProfile
import com.ecustudio.core.profile.Feature
import com.ecustudio.core.profile.FeatureGate
import kotlin.math.abs

/** Asal angka RPM. Dua sumber tidak pernah dicampur. */
enum class RpmSource(val label: String) {
    SIMULASI("RPM SIMULASI"),
    ECU("RPM ECU")
}

/**
 * Status RPM asli dari ECU. Saat ini selalu tidak tersedia: tidak ada protokol ECU yang diimplementasikan.
 * Angka RPM ECU TIDAK PERNAH diisi dari simulasi.
 */
sealed class ActualRpmStatus {
    data class Unavailable(val reason: String) : ActualRpmStatus()
    /** Cadangan untuk masa depan; tidak dapat dibuat selama [BuildPolicy.ECU_LIVE_READ_IMPLEMENTED] false. */
    data class Available(val rpm: Double) : ActualRpmStatus()
}

object ActualRpm {
    fun status(profile: EcuProfile?): ActualRpmStatus {
        val gate = FeatureGate.check(profile, Feature.LIVE_DATA_REAL)
        if (!gate.allowed) return ActualRpmStatus.Unavailable(gate.reason)
        if (!BuildPolicy.ECU_LIVE_READ_IMPLEMENTED) {
            return ActualRpmStatus.Unavailable("Pembacaan RPM dari ECU belum diimplementasikan: belum ada protokol ECU yang diverifikasi.")
        }
        return ActualRpmStatus.Unavailable("Belum ada pembaca RPM ECU yang terhubung.")
    }
}

data class RpmPoint(val timeMs: Long, val rpm: Double)

/**
 * Penguji RPM SIMULASI: jarum bergerak menuju target dengan laju naik/turun yang bisa diatur, dengan penahan di
 * batas limiter bila diaktifkan. Tidak membaca apa pun dari ECU; semua angkanya buatan pengguna.
 *
 * Deterministik: kemajuan hanya terjadi lewat [step], sehingga bisa diuji tanpa jam.
 */
class RpmTester(
    val scaleMax: Double = 12000.0,
    private val maxHistory: Int = 600
) {
    init {
        require(scaleMax in 1000.0..30000.0) { "Skala maksimum tidak masuk akal." }
        require(maxHistory >= 2) { "Riwayat minimal 2 titik." }
    }

    val source: RpmSource = RpmSource.SIMULASI

    var currentRpm: Double = 0.0
        private set
    var targetRpm: Double = 0.0
        private set
    var riseRate: Double = 3000.0
        private set
    var fallRate: Double = 4000.0
        private set
    var limiterRpm: Double = 9000.0
        private set
    var limiterEnabled: Boolean = true
        private set
    var running: Boolean = false
        private set
    var limiterActive: Boolean = false
        private set
    var sweeping: Boolean = false
        private set
    var elapsedMs: Long = 0
        private set

    private var sweepLow = 0.0
    private var sweepHigh = 0.0
    private val points = ArrayList<RpmPoint>()

    val history: List<RpmPoint> get() = points.toList()

    fun setTarget(rpm: Double): Result {
        if (!rpm.isFinite() || rpm < 0.0 || rpm > scaleMax) return Result(false, "Target RPM harus 0 sampai ${scaleMax.toInt()}.")
        if (sweeping) return Result(false, "Hentikan uji sapuan dulu sebelum mengatur target manual.")
        targetRpm = rpm
        return Result(true, "")
    }

    fun setRates(rise: Double, fall: Double): Result {
        if (!rise.isFinite() || !fall.isFinite() || rise < 10.0 || fall < 10.0 || rise > 50000.0 || fall > 50000.0) {
            return Result(false, "Laju harus 10 sampai 50000 rpm/detik.")
        }
        riseRate = rise
        fallRate = fall
        return Result(true, "")
    }

    fun setLimiter(rpm: Double, enabled: Boolean): Result {
        if (!rpm.isFinite() || rpm < 500.0 || rpm > scaleMax) return Result(false, "Limiter harus 500 sampai ${scaleMax.toInt()} rpm.")
        limiterRpm = rpm
        limiterEnabled = enabled
        if (!enabled) limiterActive = false
        return Result(true, "")
    }

    fun start(): Result {
        running = true
        return Result(true, "")
    }

    /** Berhenti: jarum diam di posisi sekarang (tidak turun sendiri) sampai Start lagi atau Reset. */
    fun stop() {
        running = false
        sweeping = false
    }

    /** Kembali ke keadaan awal: RPM 0, target 0, riwayat kosong. Pengaturan laju dan limiter tetap. */
    fun reset() {
        running = false
        sweeping = false
        limiterActive = false
        currentRpm = 0.0
        targetRpm = 0.0
        elapsedMs = 0
        points.clear()
    }

    /**
     * Uji respons tampilan: target bergantian antara [low] dan [high] begitu jarum sampai. Memulai pengujian
     * sekaligus menjalankan penguji.
     */
    fun startSweep(low: Double, high: Double): Result {
        if (!low.isFinite() || !high.isFinite() || low < 0.0 || high > scaleMax || high - low < 100.0) {
            return Result(false, "Sapuan butuh batas bawah >= 0, batas atas <= ${scaleMax.toInt()}, dan selisih minimal 100 rpm.")
        }
        sweepLow = low
        sweepHigh = high
        sweeping = true
        targetRpm = high
        running = true
        return Result(true, "")
    }

    /** Memajukan simulasi sebesar [dtMs] milidetik. Tidak berbuat apa pun bila berhenti. */
    fun step(dtMs: Long) {
        if (!running || dtMs <= 0) return
        val dt = dtMs / 1000.0
        val ceiling = if (limiterEnabled) limiterRpm else scaleMax
        val goal = targetRpm.coerceAtMost(scaleMax)
        if (currentRpm < goal) {
            currentRpm = (currentRpm + riseRate * dt).coerceAtMost(goal)
        } else if (currentRpm > goal) {
            currentRpm = (currentRpm - fallRate * dt).coerceAtLeast(goal)
        }
        limiterActive = false
        if (limiterEnabled && currentRpm >= ceiling) {
            currentRpm = ceiling
            limiterActive = goal >= ceiling
        }
        if (sweeping && (abs(currentRpm - targetRpm) < 1.0 || limiterActive)) {
            targetRpm = if (targetRpm >= sweepHigh) sweepLow else sweepHigh
        }
        elapsedMs += dtMs
        points.add(RpmPoint(elapsedMs, currentRpm))
        if (points.size > maxHistory) points.subList(0, points.size - maxHistory).clear()
    }

    class Result(val ok: Boolean, val message: String)
}
