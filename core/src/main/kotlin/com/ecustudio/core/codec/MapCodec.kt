package com.ecustudio.core.codec

import com.ecustudio.core.checksum.Hashing
import com.ecustudio.core.table.MapKind
import com.ecustudio.core.table.MapTable

/** Asal data sebuah tabel. SIMULASI tidak boleh pernah dianggap data ECU asli. */
enum class MapOrigin { SIMULASI, USER }

class MapFormatException(message: String) : Exception(message)

data class DecodedMap(val table: MapTable, val origin: MapOrigin)

/**
 * Format ekspor/impor mapping MILIK APLIKASI (teks, bukan format ECU Honda atau merek apa pun).
 * Baris terakhir berisi SHA-256 dari seluruh isi sebelumnya untuk mendeteksi file rusak atau diubah.
 */
object MapCodec {
    const val MAGIC = "ECUSTUDIO-MAP 1"
    private const val SHA_PREFIX = "sha256: "

    fun encode(table: MapTable, origin: MapOrigin): String {
        val sb = StringBuilder()
        sb.append(MAGIC).append('\n')
        sb.append("origin: ").append(origin.name).append('\n')
        sb.append("name: ").append(clean(table.name)).append('\n')
        sb.append("kind: ").append(table.kind.name).append('\n')
        sb.append("unit: ").append(clean(table.unit)).append('\n')
        sb.append("load_label: ").append(clean(table.loadLabel)).append('\n')
        sb.append("decimals: ").append(table.decimals).append('\n')
        sb.append("min: ").append(table.minValue).append('\n')
        sb.append("max: ").append(table.maxValue).append('\n')
        sb.append("rpm: ").append(table.rpmAxis.joinToString(",")).append('\n')
        sb.append("load: ").append(table.loadAxis.joinToString(",")).append('\n')
        for (r in 0 until table.rows) {
            sb.append("row: ").append(table.rowValues(r).joinToString(",")).append('\n')
        }
        val body = sb.toString()
        return body + SHA_PREFIX + Hashing.sha256Hex(body.toByteArray(Charsets.UTF_8)) + "\n"
    }

    fun decode(text: String): DecodedMap {
        try {
            val normalized = text.replace("\r\n", "\n")
            val idx = normalized.lastIndexOf("\n$SHA_PREFIX")
            if (idx < 0) throw MapFormatException("Baris sha256 tidak ditemukan; bukan file mapping ECU Studio.")
            val body = normalized.substring(0, idx + 1)
            val declared = normalized.substring(idx + 1).trim().removePrefix(SHA_PREFIX).trim()
            if (declared != Hashing.sha256Hex(body.toByteArray(Charsets.UTF_8))) {
                throw MapFormatException("Checksum file tidak cocok: file rusak atau diubah di luar aplikasi.")
            }
            val lines = body.split('\n').filter { it.isNotEmpty() }
            if (lines.firstOrNull() != MAGIC) throw MapFormatException("Header file tidak dikenali.")

            val kv = LinkedHashMap<String, String>()
            val rowLines = ArrayList<String>()
            for (line in lines.drop(1)) {
                val i = line.indexOf(": ")
                val key = if (i >= 0) line.substring(0, i) else line.removeSuffix(":")
                val value = if (i >= 0) line.substring(i + 2) else ""
                if (key == "row") rowLines.add(value) else kv[key] = value
            }

            fun req(k: String): String = kv[k] ?: throw MapFormatException("Field \"$k\" tidak ada.")
            fun nums(s: String): List<Double> = s.split(',').map {
                it.trim().toDoubleOrNull() ?: throw MapFormatException("Angka tidak valid: \"$it\".")
            }

            val origin = MapOrigin.valueOf(req("origin"))
            val kind = MapKind.valueOf(req("kind"))
            val table = MapTable.create(
                name = req("name"),
                kind = kind,
                unit = req("unit"),
                loadLabel = req("load_label"),
                rpmAxis = nums(req("rpm")),
                loadAxis = nums(req("load")),
                values = rowLines.map { nums(it) },
                minValue = req("min").toDoubleOrNull() ?: throw MapFormatException("Field min tidak valid."),
                maxValue = req("max").toDoubleOrNull() ?: throw MapFormatException("Field max tidak valid."),
                decimals = req("decimals").toIntOrNull() ?: throw MapFormatException("Field decimals tidak valid.")
            )
            return DecodedMap(table, origin)
        } catch (e: MapFormatException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw MapFormatException("Isi file tidak valid: ${e.message}")
        }
    }

    private fun clean(s: String): String = s.replace('\n', ' ').replace('\r', ' ')
}
