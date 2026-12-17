package com.ecustudio.mobile.comm

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.ecustudio.core.comm.AdapterDescriptor
import com.ecustudio.core.comm.AdapterDriver
import com.ecustudio.core.comm.Transport
import com.ecustudio.core.comm.TransportKind
import java.io.IOException

/** Pasangan antarmuka USB yang dipakai driver CDC-ACM. */
internal class CdcAcmLayout(
    val comm: UsbInterface,
    val data: UsbInterface,
    val bulkIn: UsbEndpoint,
    val bulkOut: UsbEndpoint
)

internal object CdcAcm {
    private const val SUBCLASS_ACM = 2

    /** Mencari antarmuka CDC-ACM standar (kelas COMM subkelas ACM + kelas CDC DATA dengan endpoint bulk). */
    fun find(device: UsbDevice): CdcAcmLayout? {
        var comm: UsbInterface? = null
        var data: UsbInterface? = null
        for (i in 0 until device.interfaceCount) {
            val itf = device.getInterface(i)
            if (itf.interfaceClass == UsbConstants.USB_CLASS_COMM && itf.interfaceSubclass == SUBCLASS_ACM && comm == null) {
                comm = itf
            }
            if (itf.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA && data == null) {
                data = itf
            }
        }
        if (comm == null || data == null) return null
        var bulkIn: UsbEndpoint? = null
        var bulkOut: UsbEndpoint? = null
        for (e in 0 until data.endpointCount) {
            val ep = data.getEndpoint(e)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_IN) bulkIn = ep else bulkOut = ep
            }
        }
        if (bulkIn == null || bulkOut == null) return null
        return CdcAcmLayout(comm, data, bulkIn, bulkOut)
    }
}

/**
 * Driver USB OTG untuk adapter yang tampil sebagai CDC-ACM standar (serial USB generik).
 * Hanya memakai permintaan kelas CDC standar (SET_LINE_CODING 0x20, SET_CONTROL_LINE_STATE 0x22).
 * Adapter dengan chip khusus (FTDI, CH34x, CP210x, dst.) BELUM didukung: butuh driver sendiri.
 *
 * [baudRate] hanya mengatur kecepatan jalur serial USB ke adapter untuk uji jalur.
 * Ini BUKAN klaim tentang kecepatan atau protokol ECU mana pun.
 */
class UsbCdcAcmDriver(private val usbManager: UsbManager) : AdapterDriver {
    override val id = "usb-cdc-acm"
    override val displayName = "USB OTG (CDC-ACM standar)"

    @Volatile
    var baudRate: Int = 115200

    override fun supports(descriptor: AdapterDescriptor): Boolean {
        if (descriptor.kind != TransportKind.USB_HOST) return false
        val device = usbManager.deviceList[descriptor.id] ?: return false
        return CdcAcm.find(device) != null
    }

    override fun open(descriptor: AdapterDescriptor): Transport {
        val device = usbManager.deviceList[descriptor.id]
            ?: throw IOException("Perangkat USB tidak ditemukan (kabel OTG terlepas?).")
        if (!usbManager.hasPermission(device)) {
            throw SecurityException("Izin USB belum diberikan untuk ${descriptor.displayName}.")
        }
        val layout = CdcAcm.find(device)
            ?: throw IOException("Perangkat ini bukan CDC-ACM standar; driver belum tersedia.")
        val connection = usbManager.openDevice(device)
            ?: throw IOException("Gagal membuka perangkat USB.")
        var commClaimed = false
        var dataClaimed = false
        try {
            commClaimed = connection.claimInterface(layout.comm, true)
            if (!commClaimed) throw IOException("Gagal mengklaim antarmuka kontrol USB.")
            dataClaimed = connection.claimInterface(layout.data, true)
            if (!dataClaimed) throw IOException("Gagal mengklaim antarmuka data USB.")

            val baud = baudRate
            if (baud <= 0) {
                throw IOException("Baud rate harus lebih besar dari 0.")
            }
            val lineCoding = byteArrayOf(
                (baud and 0xFF).toByte(),
                ((baud shr 8) and 0xFF).toByte(),
                ((baud shr 16) and 0xFF).toByte(),
                ((baud shr 24) and 0xFF).toByte(),
                0, // 1 stop bit
                0, // tanpa paritas
                8  // 8 bit data
            )
            val r1 = connection.controlTransfer(0x21, 0x20, 0, layout.comm.id, lineCoding, lineCoding.size, 1000)
            if (r1 != lineCoding.size) {
                throw IOException("Adapter tidak menerima seluruh pengaturan line coding (SET_LINE_CODING).")
            }
            // Kontrol DTR+RTS; sebagian adapter menolaknya dan tetap bekerja, jadi hasilnya tidak dianggap fatal.
            connection.controlTransfer(0x21, 0x22, 0x03, layout.comm.id, null, 0, 1000)
        } catch (t: Throwable) {
            // Lepaskan hanya interface yang berhasil diklaim; jangan tinggalkan resource USB
            // dalam keadaan tertahan jika proses setup gagal di tengah jalan.
            if (dataClaimed) {
                try { connection.releaseInterface(layout.data) } catch (_: Exception) {}
            }
            if (commClaimed) {
                try { connection.releaseInterface(layout.comm) } catch (_: Exception) {}
            }
            try { connection.close() } catch (_: Exception) {}
            throw t
        }
        return UsbCdcAcmTransport(descriptor, connection, layout)
    }
}

private class UsbCdcAcmTransport(
    override val descriptor: AdapterDescriptor,
    private val connection: UsbDeviceConnection,
    private val layout: CdcAcmLayout
) : Transport {
    @Volatile
    private var closed = false

    override fun write(data: ByteArray) {
        if (closed) throw IOException("Koneksi sudah ditutup.")
        var offset = 0
        while (offset < data.size) {
            val chunk = minOf(layout.bulkOut.maxPacketSize.coerceAtLeast(64), data.size - offset)
            val part = data.copyOfRange(offset, offset + chunk)
            val n = connection.bulkTransfer(layout.bulkOut, part, part.size, 1000)
            when {
                n < 0 -> throw IOException("Gagal mengirim data ke adapter USB.")
                n == 0 -> throw IOException("Pengiriman USB tidak membuat kemajuan (0 byte); operasi dihentikan agar tidak macet.")
                n > part.size -> throw IOException("Adapter mengembalikan jumlah byte terkirim yang tidak valid.")
                else -> offset += n
            }
        }
    }

    override fun read(buffer: ByteArray, timeoutMs: Int): Int {
        if (closed) return -1
        val n = connection.bulkTransfer(layout.bulkIn, buffer, buffer.size, timeoutMs)
        // bulkTransfer mengembalikan -1 untuk timeout maupun galat; di sini keduanya dianggap "tidak ada data".
        return if (n < 0) 0 else n
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            connection.releaseInterface(layout.data)
            connection.releaseInterface(layout.comm)
        } finally {
            connection.close()
        }
    }
}
