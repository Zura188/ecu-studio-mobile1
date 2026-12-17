package com.ecustudio.core.session

import com.ecustudio.core.files.OpResult
import com.ecustudio.core.table.CellChange
import com.ecustudio.core.table.Curve1D
import com.ecustudio.core.table.SafetyAdvisor
import com.ecustudio.core.table.SafetyWarning
import java.util.Locale

/** Sesi penyuntingan kurva 1D (misalnya target RPM idle terhadap suhu mesin) dengan riwayat dan peringatan. */
class CurveEditorSession(initial: Curve1D, private val maxVersions: Int = 200) {
    private val versions = mutableListOf(Version("Original", initial))
    private var index = 0

    private class Version(val label: String, val curve: Curve1D)

    var selectedIndex: Int? = null
        private set

    val curve: Curve1D get() = versions[index].curve
    val original: Curve1D get() = versions[0].curve
    val hasChanges: Boolean get() = curve != original
    val canUndo: Boolean get() = index > 0
    val canRedo: Boolean get() = index < versions.size - 1
    val labels: List<String> get() = versions.map { it.label }
    val currentVersion: Int get() = index

    fun select(i: Int?): OpResult {
        if (i != null && i !in 0 until curve.size) return OpResult(false, "Titik di luar kurva.")
        selectedIndex = i
        return OpResult(true, "")
    }

    private fun commit(label: String, newCurve: Curve1D): OpResult {
        if (newCurve == curve) return OpResult(true, "Tidak ada perubahan nilai.")
        while (versions.size - 1 > index) versions.removeAt(versions.size - 1)
        versions.add(Version(label, newCurve))
        index = versions.size - 1
        if (versions.size > maxVersions) {
            versions.removeAt(1)
            index--
        }
        return OpResult(true, label)
    }

    fun setSelected(value: Double): OpResult {
        val i = selectedIndex ?: return OpResult(false, "Pilih satu titik kurva terlebih dahulu.")
        return try {
            commit("Titik ${i + 1} = ${fmt(value)}", curve.withValue(i, value))
        } catch (e: IllegalArgumentException) {
            OpResult(false, e.message ?: "Perubahan ditolak.")
        }
    }

    fun stepSelected(delta: Double): OpResult {
        val i = selectedIndex ?: return OpResult(false, "Pilih satu titik kurva terlebih dahulu.")
        return setSelected(curve[i] + delta)
    }

    fun undo(): OpResult {
        if (!canUndo) return OpResult(false, "Tidak ada yang bisa dibatalkan.")
        index--
        return OpResult(true, "Dibatalkan.")
    }

    fun redo(): OpResult {
        if (!canRedo) return OpResult(false, "Tidak ada yang bisa diulang.")
        index++
        return OpResult(true, "Diulang.")
    }

    fun resetToOriginal(): OpResult {
        if (!hasChanges) return OpResult(true, "Sudah sama dengan original.")
        commit("Kembalikan ke original", original)
        return OpResult(true, "Dikembalikan ke original.")
    }

    /** Memasang kurva hasil pemulihan dari penyimpanan sebagai versi baru. Sumbunya harus sama dengan original. */
    fun restore(saved: Curve1D): OpResult {
        if (!saved.sameShapeAs(original)) return OpResult(false, "Kurva tersimpan tidak cocok dengan sumbu saat ini.")
        return commit("Dipulihkan dari penyimpanan", saved)
    }

    fun warnings(): List<SafetyWarning> = SafetyAdvisor.analyzeIdle(original, curve)

    fun diff(): List<CellChange> = original.diff(curve)

    private fun fmt(v: Double): String = String.format(Locale.ROOT, "%.1f", v)
}
