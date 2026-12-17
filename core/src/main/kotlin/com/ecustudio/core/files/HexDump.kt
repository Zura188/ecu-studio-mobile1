package com.ecustudio.core.files

import java.util.Locale

object HexDump {
    /** Mengurai teks hex ("55 AA 0x10, ff") menjadi byte. Mengembalikan null bila tidak valid atau jumlah digit ganjil. */
    fun parse(text: String): ByteArray? {
        val cleaned = text.trim()
            .replace("0x", "", ignoreCase = true)
            .filter { !it.isWhitespace() && it != ',' }
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        if (!cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return ByteArray(cleaned.length / 2) { i -> cleaned.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    /** Offset: "0x1F" dibaca heksadesimal, selain itu desimal. Negatif atau tidak valid menghasilkan null. */
    fun parseOffset(text: String): Int? {
        val t = text.trim()
        val value = if (t.startsWith("0x", ignoreCase = true)) t.substring(2).toIntOrNull(16) else t.toIntOrNull()
        return value?.takeIf { it >= 0 }
    }

    fun format(bytes: ByteArray, offset: Int = 0, length: Int = 256, bytesPerLine: Int = 16): String {
        require(offset in 0..bytes.size) { "Offset di luar file." }
        require(length >= 0 && bytesPerLine > 0) { "Parameter tidak valid." }
        val end = minOf(bytes.size, offset + length)
        val sb = StringBuilder()
        var i = offset
        while (i < end) {
            sb.append(String.format(Locale.ROOT, "%08X  ", i))
            for (k in 0 until bytesPerLine) {
                if (i + k < end) sb.append(String.format(Locale.ROOT, "%02X ", bytes[i + k].toInt() and 0xFF))
                else sb.append("   ")
            }
            sb.append(' ')
            for (k in 0 until bytesPerLine) {
                if (i + k < end) {
                    val v = bytes[i + k].toInt() and 0xFF
                    sb.append(if (v in 0x20..0x7E) v.toChar() else '.')
                }
            }
            sb.append('\n')
            i += bytesPerLine
        }
        return sb.toString()
    }
}
