package com.ecustudio.core.comm

import com.ecustudio.core.profile.EcuProfile
import java.io.Closeable
import java.io.IOException

enum class TransportKind(val label: String) {
    USB_HOST("USB OTG"),
    BLUETOOTH_CLASSIC("Bluetooth Classic"),
    BLE("Bluetooth LE")
}

/** Identitas sebuah adapter fisik (bukan ECU). */
data class AdapterDescriptor(
    val kind: TransportKind,
    val id: String,
    val displayName: String,
    val usbVendorId: Int? = null,
    val usbProductId: Int? = null,
    val address: String? = null
)

/** Jalur byte ke adapter. Tidak mengetahui apa pun tentang protokol ECU. */
interface Transport : Closeable {
    val descriptor: AdapterDescriptor

    @Throws(IOException::class)
    fun write(data: ByteArray)

    /** Membaca ke [buffer]; mengembalikan jumlah byte, 0 bila timeout, -1 bila ditutup. */
    @Throws(IOException::class)
    fun read(buffer: ByteArray, timeoutMs: Int): Int
}

/**
 * Driver untuk satu keluarga adapter. Sistem driver modular: tiap adapter punya cara buka dan
 * karakteristik sendiri, jadi TIDAK ada asumsi bahwa semua adapter sama.
 */
interface AdapterDriver {
    val id: String
    val displayName: String
    fun supports(descriptor: AdapterDescriptor): Boolean

    @Throws(IOException::class)
    fun open(descriptor: AdapterDescriptor): Transport
}

sealed interface HandshakeResult {
    data object Ok : HandshakeResult
    data class Failed(val reason: String) : HandshakeResult
}

/**
 * Antarmuka protokol ECU. Implementasi hanya boleh ditambahkan setelah protokol sebuah ECU
 * terverifikasi dengan hardware asli. Saat ini TIDAK ADA implementasi.
 */
interface ProtocolAdapter {
    val id: String
    val displayName: String
    fun supports(profile: EcuProfile): Boolean
    fun handshake(transport: Transport, profile: EcuProfile): HandshakeResult
}
