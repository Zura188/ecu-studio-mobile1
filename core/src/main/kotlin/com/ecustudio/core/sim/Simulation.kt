package com.ecustudio.core.sim

import com.ecustudio.core.table.Curve1D
import com.ecustudio.core.table.MapKind
import com.ecustudio.core.table.MapTable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Data SIMULASI untuk menguji aplikasi tanpa ECU. Semua rumus di sini buatan sendiri,
 * tidak diturunkan dari ECU mana pun. Setiap objek yang dihasilkan diberi label "SIMULASI".
 */
object Simulation {
    const val LABEL = "SIMULASI"
    const val DISCLAIMER = "Data buatan untuk menguji aplikasi. BUKAN data ECU asli dan tidak boleh dipakai untuk tuning motor."

    private val rpmAxis: List<Double> = (1..11).map { it * 1000.0 }
    private val loadAxis: List<Double> = (0..10).map { it * 10.0 }

    fun fuelCorrection(): MapTable = MapTable.fromFunction(
        "$LABEL Fuel Correction", MapKind.FUEL, "%", "TPS %", rpmAxis, loadAxis, -25.0, 25.0, 1
    ) { rpm, load ->
        val l = load / 100.0
        6.0 * sin(rpm / 11000.0 * PI) * l - 2.0 * (1 - l) * cos(rpm / 11000.0 * PI)
    }

    fun ignitionAdvance(): MapTable = MapTable.fromFunction(
        "$LABEL Ignition Advance", MapKind.IGNITION, "°", "TPS %", rpmAxis, loadAxis, -10.0, 45.0, 1
    ) { rpm, load -> 8.0 + 22.0 * (rpm / 11000.0) - 10.0 * (load / 100.0) }

    fun afrTarget(): MapTable = MapTable.fromFunction(
        "$LABEL AFR Target", MapKind.AFR_TARGET, ":1", "TPS %", rpmAxis, loadAxis, 10.0, 16.0, 1
    ) { _, load -> 14.7 - 2.4 * (load / 100.0).pow(1.5) }

    fun idleTargetRpm(): Curve1D = Curve1D.create(
        "$LABEL Idle Target RPM", "ECT °C", "rpm",
        listOf(0.0, 20.0, 40.0, 60.0, 80.0, 100.0),
        listOf(1900.0, 1700.0, 1500.0, 1350.0, 1250.0, 1300.0),
        800.0, 3000.0, 0
    )

    fun tables(): List<MapTable> = listOf(fuelCorrection(), ignitionAdvance(), afrTarget())

    /** File biner buatan 4096 byte dengan header "SIMULASI". Bukan format ECU apa pun. */
    fun dummyFileBytes(): ByteArray {
        val bytes = ByteArray(4096)
        val header = "SIMULASI-DUMMY-IMAGE-BUKAN-ECU-ASLI".toByteArray(Charsets.US_ASCII)
        header.copyInto(bytes)
        for (i in header.size until bytes.size) bytes[i] = ((i * 31 + 7) and 0xFF).toByte()
        return bytes
    }
}

data class ChannelDef(val id: String, val label: String, val unit: String)

data class LiveSample(val timeMs: Long, val values: Map<String, Double>)

/** Status kewajaran satu sensor, dinilai dari rentang fisik umum (bukan batas pabrikan ECU mana pun). */
enum class SensorStatus(val label: String) {
    OK("Wajar"),
    OUT_OF_RANGE("Di luar rentang"),
    NO_DATA("Tidak ada data")
}

/**
 * Pemeriksa kewajaran nilai kanal. Rentangnya adalah batas fisik yang sangat longgar (mis. suhu -40..150 °C,
 * tegangan aki 6..16 V) supaya nilai mustahil atau NaN terdeteksi; ini BUKAN spesifikasi sensor atau ECU tertentu.
 */
object SensorCheck {
    private val ranges: Map<String, ClosedFloatingPointRange<Double>> = mapOf(
        "rpm" to 0.0..15000.0,
        "tps" to 0.0..100.0,
        "map" to 10.0..110.0,
        "iat" to -40.0..150.0,
        "ect" to -40.0..150.0,
        "afr" to 8.0..22.0,
        "batt" to 6.0..16.0,
        "inj_pw" to 0.0..30.0,
        "inj_duty" to 0.0..100.0,
        "ign" to -10.0..60.0,
        "load" to 0.0..100.0
    )

    fun rangeOf(channelId: String): ClosedFloatingPointRange<Double>? = ranges[channelId]

    fun status(channelId: String, value: Double?): SensorStatus {
        if (value == null || !value.isFinite()) return SensorStatus.NO_DATA
        val r = ranges[channelId] ?: return SensorStatus.NO_DATA
        return if (value in r) SensorStatus.OK else SensorStatus.OUT_OF_RANGE
    }
}

/** Sumber data langsung SIMULASI (deterministik terhadap waktu). Semua rumus buatan sendiri, bukan dari ECU. */
object SimLive {
    val channels: List<ChannelDef> = listOf(
        ChannelDef("rpm", "RPM", "rpm"),
        ChannelDef("tps", "TPS", "%"),
        ChannelDef("map", "MAP", "kPa"),
        ChannelDef("iat", "IAT", "°C"),
        ChannelDef("ect", "ECT", "°C"),
        ChannelDef("afr", "AFR", ":1"),
        ChannelDef("batt", "Aki", "V"),
        ChannelDef("inj_pw", "Injector PW", "ms"),
        ChannelDef("inj_duty", "Injector duty", "%"),
        ChannelDef("ign", "Pengapian", "°"),
        ChannelDef("load", "Beban mesin", "%")
    )

    fun sample(timeMs: Long): LiveSample {
        val t = timeMs.toDouble()
        val rpm = 1500.0 + 4500.0 * (0.5 + 0.5 * sin(2 * PI * t / 12000.0))
        val tps = (100.0 * ((rpm - 1500.0) / 4500.0)).coerceIn(0.0, 100.0)
        val map = 30.0 + 65.0 * (tps / 100.0)
        val iat = 32.0 + 6.0 * (1 - exp(-t / 90000.0))
        val afr = 14.7 - 2.4 * (tps / 100.0).pow(1.5)
        val ect = 60.0 + 30.0 * (1 - exp(-t / 60000.0))
        val batt = 13.8 + 0.2 * sin(2 * PI * t / 5000.0)
        val load = 20.0 + 80.0 * (tps / 100.0)
        val pw = 1.5 + 6.5 * (load - 20.0) / 80.0
        // Mesin 4-tak: satu injeksi per 2 putaran -> duty% = pw(ms) * rpm / 1200.
        val duty = pw * rpm / 1200.0
        val ign = 8.0 + 22.0 * (rpm - 1500.0) / 4500.0
        return LiveSample(
            timeMs,
            mapOf(
                "rpm" to rpm, "tps" to tps, "map" to map, "iat" to iat, "ect" to ect, "afr" to afr, "batt" to batt,
                "inj_pw" to pw, "inj_duty" to duty, "ign" to ign, "load" to load
            )
        )
    }

    /** Status kewajaran tiap kanal pada sampel ini (label SIMULASI; rentangnya hanya kewajaran fisik umum). */
    fun sensorStatus(sample: LiveSample): Map<String, SensorStatus> =
        channels.associate { it.id to SensorCheck.status(it.id, sample.values[it.id]) }
}
