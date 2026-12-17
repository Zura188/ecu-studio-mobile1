package com.ecustudio.core.log

import com.ecustudio.core.sim.ChannelDef
import com.ecustudio.core.sim.LiveSample
import java.io.Closeable
import java.io.File

/** Logger CSV untuk live data. Header selalu mencatat mode (SIMULASI atau ECU) agar log tidak tertukar. */
class LiveDataLogger(file: File, val mode: String, private val channels: List<ChannelDef>) : Closeable {
    init {
        require(mode == MODE_SIM || mode == MODE_ECU) { "Mode log harus $MODE_SIM atau $MODE_ECU." }
        require(channels.isNotEmpty()) { "Daftar kanal kosong." }
    }

    private val writer = file.bufferedWriter(Charsets.UTF_8)

    var rowsWritten: Int = 0
        private set

    init {
        writer.write("# ECUSTUDIO-LOG 1\n")
        writer.write("# mode=$mode\n")
        writer.write("time_ms," + channels.joinToString(",") { "${it.id}[${it.unit}]" } + "\n")
    }

    fun append(sample: LiveSample) {
        val sb = StringBuilder()
        sb.append(sample.timeMs)
        for (ch in channels) {
            sb.append(',')
            sample.values[ch.id]?.let { sb.append(it) }
        }
        sb.append('\n')
        writer.write(sb.toString())
        rowsWritten++
    }

    override fun close() {
        writer.close()
    }

    companion object {
        const val MODE_SIM = "SIMULASI"
        const val MODE_ECU = "ECU"
    }
}

data class LogData(val mode: String, val columns: List<String>, val rows: List<List<Double?>>)

object LiveDataLogReader {
    fun read(file: File): LogData {
        var mode: String? = null
        var columns: List<String>? = null
        val rows = ArrayList<List<Double?>>()
        file.useLines { lines ->
            for (line in lines) {
                if (line.isBlank()) continue
                if (line.startsWith("# mode=")) {
                    mode = line.removePrefix("# mode=").trim()
                } else if (line.startsWith("#")) {
                    continue
                } else {
                    val header = columns
                    if (header == null) {
                        columns = line.split(',')
                    } else {
                        val parts = line.split(',')
                        require(parts.size == header.size) { "Jumlah kolom pada baris log tidak cocok dengan header." }
                        rows.add(parts.map { it.toDoubleOrNull() })
                    }
                }
            }
        }
        val m = mode ?: throw IllegalArgumentException("Header mode tidak ditemukan; bukan log ECU Studio.")
        val c = columns ?: throw IllegalArgumentException("Header kolom tidak ditemukan.")
        return LogData(m, c, rows)
    }
}
