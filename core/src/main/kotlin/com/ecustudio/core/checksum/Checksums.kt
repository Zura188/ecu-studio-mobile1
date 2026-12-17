package com.ecustudio.core.checksum

import java.util.zip.CRC32

/**
 * Algoritma checksum GENERIK (matematika standar). Ini bukan klaim bahwa ECU tertentu memakainya.
 * Pemakaian pada ECU tertentu hanya lewat [ChecksumSpec] yang berasal dari profil terverifikasi.
 */
enum class ChecksumAlgorithm(val sizeBytes: Int) {
    SUM8(1), SUM16(2), XOR8(1), CRC16_CCITT_FALSE(2), CRC32(4)
}

/**
 * Spesifikasi checksum sebuah profil ECU. [evidence] wajib berisi rujukan bukti verifikasi
 * (misalnya hash dump + catatan), sehingga spesifikasi tanpa bukti tidak bisa dibuat.
 * Lokasi penyimpanan checksum harus di luar rentang yang dihitung (aturan konservatif;
 * dilonggarkan hanya jika sebuah ECU terverifikasi membutuhkannya).
 */
data class ChecksumSpec(
    val algorithm: ChecksumAlgorithm,
    val rangeStart: Int,
    val rangeEndExclusive: Int,
    val storeOffset: Int,
    val storeSizeBytes: Int,
    val littleEndian: Boolean,
    val evidence: String
) {
    init {
        require(evidence.isNotBlank()) { "Spesifikasi checksum wajib punya bukti verifikasi (evidence)." }
        require(rangeStart >= 0 && rangeEndExclusive > rangeStart) { "Rentang checksum tidak valid." }
        require(storeOffset >= 0) { "Offset penyimpanan checksum tidak valid." }
        require(storeSizeBytes == algorithm.sizeBytes) {
            "Ukuran checksum untuk ${algorithm.name} harus ${algorithm.sizeBytes} byte."
        }
        require(storeOffset + storeSizeBytes <= rangeStart || storeOffset >= rangeEndExclusive) {
            "Lokasi penyimpanan checksum tidak boleh berada di dalam rentang yang dihitung."
        }
    }
}

sealed interface ChecksumResult {
    data class Valid(val value: Long) : ChecksumResult
    data class Mismatch(val stored: Long, val computed: Long) : ChecksumResult
    data class OutOfBounds(val reason: String) : ChecksumResult
}

object Checksums {

    fun compute(algorithm: ChecksumAlgorithm, data: ByteArray, start: Int, endExclusive: Int): Long {
        require(start >= 0 && endExclusive <= data.size && start < endExclusive) {
            "Rentang [$start, $endExclusive) di luar data berukuran ${data.size}."
        }
        return when (algorithm) {
            ChecksumAlgorithm.SUM8 -> {
                var s = 0L
                for (i in start until endExclusive) s += (data[i].toInt() and 0xFF)
                s and 0xFFL
            }
            ChecksumAlgorithm.SUM16 -> {
                var s = 0L
                for (i in start until endExclusive) s += (data[i].toInt() and 0xFF)
                s and 0xFFFFL
            }
            ChecksumAlgorithm.XOR8 -> {
                var x = 0
                for (i in start until endExclusive) x = x xor (data[i].toInt() and 0xFF)
                x.toLong()
            }
            ChecksumAlgorithm.CRC16_CCITT_FALSE -> crc16CcittFalse(data, start, endExclusive).toLong()
            ChecksumAlgorithm.CRC32 -> {
                val crc = CRC32()
                crc.update(data, start, endExclusive - start)
                crc.value
            }
        }
    }

    private fun crc16CcittFalse(data: ByteArray, start: Int, endExclusive: Int): Int {
        var crc = 0xFFFF
        for (i in start until endExclusive) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) (crc shl 1) xor 0x1021 else crc shl 1
                crc = crc and 0xFFFF
            }
        }
        return crc
    }

    fun readStored(data: ByteArray, offset: Int, size: Int, littleEndian: Boolean): Long {
        var v = 0L
        for (k in 0 until size) {
            val b = (data[offset + k].toInt() and 0xFF).toLong()
            v = if (littleEndian) v or (b shl (8 * k)) else (v shl 8) or b
        }
        return v
    }

    private fun writeStored(data: ByteArray, offset: Int, size: Int, littleEndian: Boolean, value: Long) {
        for (k in 0 until size) {
            val shift = if (littleEndian) 8 * k else 8 * (size - 1 - k)
            data[offset + k] = ((value shr shift) and 0xFFL).toByte()
        }
    }

    fun verify(data: ByteArray, spec: ChecksumSpec): ChecksumResult {
        if (spec.rangeEndExclusive > data.size) {
            return ChecksumResult.OutOfBounds("Rentang checksum melewati ukuran file (${data.size} byte).")
        }
        if (spec.storeOffset + spec.storeSizeBytes > data.size) {
            return ChecksumResult.OutOfBounds("Lokasi checksum melewati ukuran file (${data.size} byte).")
        }
        val computed = compute(spec.algorithm, data, spec.rangeStart, spec.rangeEndExclusive)
        val stored = readStored(data, spec.storeOffset, spec.storeSizeBytes, spec.littleEndian)
        return if (computed == stored) ChecksumResult.Valid(computed) else ChecksumResult.Mismatch(stored, computed)
    }

    /** Mengembalikan SALINAN data dengan checksum dihitung ulang. Data asli tidak diubah. */
    fun recompute(data: ByteArray, spec: ChecksumSpec): ByteArray {
        require(spec.rangeEndExclusive <= data.size && spec.storeOffset + spec.storeSizeBytes <= data.size) {
            "Spesifikasi checksum melewati ukuran file."
        }
        val out = data.copyOf()
        val value = compute(spec.algorithm, out, spec.rangeStart, spec.rangeEndExclusive)
        writeStored(out, spec.storeOffset, spec.storeSizeBytes, spec.littleEndian, value)
        return out
    }
}
