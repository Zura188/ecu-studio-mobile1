package com.ecustudio.core.table

import kotlin.math.abs

enum class Severity { INFO, WARNING, CRITICAL }

data class SafetyWarning(val severity: Severity, val row: Int?, val col: Int?, val message: String)

/**
 * Ambang peringatan GENERIK milik aplikasi. Ini heuristik untuk mengingatkan tuner,
 * BUKAN batas pabrikan dan BUKAN jaminan keamanan mesin. Nilai bisa disesuaikan per profil
 * setelah ada data terverifikasi.
 */
data class SafetyLimits(
    val ignitionIncreaseWarn: Double = 2.0,
    val ignitionIncreaseCritical: Double = 4.0,
    val fuelLeanWarnPercent: Double = 5.0,
    val fuelLeanCriticalPercent: Double = 10.0,
    val afrLeanLimit: Double = 14.7,
    val highLoadPercent: Double = 70.0,
    val maxNeighborStepFraction: Double = 0.25,
    val idleMaxStepRpm: Double = 300.0
)

object SafetyAdvisor {
    private const val HEURISTIC = " (heuristik umum aplikasi, bukan batas pabrikan)"

    fun analyze(baseline: MapTable?, current: MapTable, limits: SafetyLimits = SafetyLimits()): List<SafetyWarning> {
        if (baseline != null) require(baseline.sameShapeAs(current)) { "Baseline dan tabel saat ini berbeda bentuk." }
        val out = ArrayList<SafetyWarning>()

        for (r in 0 until current.rows) for (c in 0 until current.cols) {
            val cur = current[r, c]
            val base = baseline?.get(r, c)
            when (current.kind) {
                MapKind.IGNITION -> if (base != null) {
                    val inc = cur - base
                    if (inc >= limits.ignitionIncreaseCritical) {
                        out.add(SafetyWarning(Severity.CRITICAL, r, c,
                            "Ignition maju ${fmt(inc)} lebih dari original: risiko knocking/detonasi dan kerusakan mesin.$HEURISTIC"))
                    } else if (inc >= limits.ignitionIncreaseWarn) {
                        out.add(SafetyWarning(Severity.WARNING, r, c,
                            "Ignition maju ${fmt(inc)} dari original: waspadai knocking.$HEURISTIC"))
                    }
                }
                MapKind.FUEL -> if (base != null) {
                    val leanPct: Double? = when {
                        current.unit.trim() == "%" -> base - cur
                        base != 0.0 -> (base - cur) / abs(base) * 100.0
                        else -> null
                    }
                    if (leanPct != null) {
                        if (leanPct >= limits.fuelLeanCriticalPercent) {
                            out.add(SafetyWarning(Severity.CRITICAL, r, c,
                                "Bahan bakar berkurang ${fmt(leanPct)}% dari original: campuran kurus, risiko overheat dan kerusakan mesin.$HEURISTIC"))
                        } else if (leanPct >= limits.fuelLeanWarnPercent) {
                            out.add(SafetyWarning(Severity.WARNING, r, c,
                                "Bahan bakar berkurang ${fmt(leanPct)}% dari original: campuran lebih kurus.$HEURISTIC"))
                        }
                    }
                }
                MapKind.AFR_TARGET -> {
                    if (current.loadAxis[r] >= limits.highLoadPercent && cur > limits.afrLeanLimit) {
                        val sev = if (cur > limits.afrLeanLimit + 1.0) Severity.CRITICAL else Severity.WARNING
                        out.add(SafetyWarning(sev, r, c,
                            "Target AFR ${fmt(cur)} kurus pada beban tinggi: risiko overheat.$HEURISTIC"))
                    }
                }
                MapKind.OTHER -> Unit
            }
        }

        val limitStep = limits.maxNeighborStepFraction * (current.maxValue - current.minValue)
        for (r in 0 until current.rows) for (c in 0 until current.cols) {
            neighbor(baseline, current, r, c, r, c + 1, limitStep, out)
            neighbor(baseline, current, r, c, r + 1, c, limitStep, out)
        }
        return out
    }

    private fun neighbor(
        baseline: MapTable?, current: MapTable,
        r1: Int, c1: Int, r2: Int, c2: Int,
        limitStep: Double, out: MutableList<SafetyWarning>
    ) {
        if (r2 >= current.rows || c2 >= current.cols) return
        val a = current[r1, c1]
        val b = current[r2, c2]
        val changed = baseline == null || baseline[r1, c1] != a || baseline[r2, c2] != b
        if (changed && abs(a - b) > limitStep) {
            out.add(SafetyWarning(Severity.WARNING, r1, c1,
                "Lompatan nilai tajam antara sel (${r1 + 1},${c1 + 1}) dan (${r2 + 1},${c2 + 1}): ${fmt(abs(a - b))} ${current.unit}; berisiko respons kasar.$HEURISTIC"))
        }
    }

    /** Peringatan untuk kurva idle: lompatan antar titik yang terlalu besar. */
    fun analyzeIdle(baseline: Curve1D?, current: Curve1D, limits: SafetyLimits = SafetyLimits()): List<SafetyWarning> {
        if (baseline != null) require(baseline.sameShapeAs(current)) { "Baseline dan kurva saat ini berbeda sumbu." }
        val out = ArrayList<SafetyWarning>()
        for (i in 0 until current.size - 1) {
            val a = current[i]
            val b = current[i + 1]
            val changed = baseline == null || baseline[i] != a || baseline[i + 1] != b
            if (changed && abs(a - b) > limits.idleMaxStepRpm) {
                out.add(SafetyWarning(Severity.WARNING, 0, i,
                    "Target idle berubah ${fmt(abs(a - b))} ${current.yUnit} antar titik ${i + 1} dan ${i + 2}: risiko idle tidak stabil atau mesin mati.$HEURISTIC"))
            }
        }
        return out
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.ROOT, "%.1f", v)
}
