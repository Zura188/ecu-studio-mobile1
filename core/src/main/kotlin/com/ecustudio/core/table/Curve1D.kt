package com.ecustudio.core.table

/** Kurva 1D (misalnya target RPM idle terhadap suhu mesin). Immutable, tervalidasi seperti [MapTable]. */
class Curve1D private constructor(
    val name: String,
    val xLabel: String,
    val yUnit: String,
    val xAxis: List<Double>,
    private val data: DoubleArray,
    val minValue: Double,
    val maxValue: Double,
    val decimals: Int
) {
    val size: Int get() = xAxis.size

    operator fun get(index: Int): Double {
        require(index in 0 until size) { "Indeks $index di luar kurva berukuran $size." }
        return data[index]
    }

    fun values(): List<Double> = data.toList()

    fun withValue(index: Int, value: Double): Curve1D {
        require(index in 0 until size) { "Indeks $index di luar kurva berukuran $size." }
        require(value.isFinite()) { "Nilai tidak valid." }
        val v = roundTo(value, decimals)
        require(v >= minValue && v <= maxValue) { "Nilai $v di luar batas $minValue..$maxValue $yUnit." }
        val copy = data.copyOf()
        copy[index] = v
        return Curve1D(name, xLabel, yUnit, xAxis, copy, minValue, maxValue, decimals)
    }

    fun valueAt(x: Double): Double {
        val (lo, hi, t) = bracket(xAxis, x)
        return data[lo] * (1 - t) + data[hi] * t
    }

    fun sameShapeAs(other: Curve1D): Boolean = xAxis == other.xAxis

    fun diff(other: Curve1D): List<CellChange> {
        require(sameShapeAs(other)) { "Sumbu kurva berbeda." }
        return (0 until size).filter { data[it] != other.data[it] }
            .map { CellChange(0, it, data[it], other.data[it]) }
    }

    override fun equals(other: Any?): Boolean =
        other is Curve1D && name == other.name && xAxis == other.xAxis && data.contentEquals(other.data) &&
            minValue == other.minValue && maxValue == other.maxValue && yUnit == other.yUnit

    override fun hashCode(): Int = 31 * name.hashCode() + data.contentHashCode()

    companion object {
        fun create(
            name: String,
            xLabel: String,
            yUnit: String,
            xAxis: List<Double>,
            values: List<Double>,
            minValue: Double,
            maxValue: Double,
            decimals: Int
        ): Curve1D {
            require(name.isNotBlank()) { "Nama kurva kosong." }
            require(decimals in 0..4) { "Jumlah desimal harus 0..4." }
            require(minValue < maxValue) { "Batas min harus lebih kecil dari max." }
            checkAxis(xAxis, xLabel)
            require(values.size == xAxis.size) { "Jumlah nilai (${values.size}) tidak sama dengan sumbu (${xAxis.size})." }
            val data = DoubleArray(values.size)
            for ((i, raw) in values.withIndex()) {
                require(raw.isFinite()) { "Nilai tidak valid pada titik ${i + 1}." }
                val v = roundTo(raw, decimals)
                require(v >= minValue && v <= maxValue) { "Nilai $v di luar batas $minValue..$maxValue $yUnit (titik ${i + 1})." }
                data[i] = v
            }
            return Curve1D(name, xLabel, yUnit, xAxis.toList(), data, minValue, maxValue, decimals)
        }
    }
}
