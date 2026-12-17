package com.ecustudio.mobile.comm

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothSocket
import com.ecustudio.core.comm.AdapterDescriptor
import com.ecustudio.core.comm.AdapterDriver
import com.ecustudio.core.comm.Transport
import com.ecustudio.core.comm.TransportKind
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Driver Bluetooth Classic memakai profil serial standar (SPP, UUID 00001101-...).
 * Adapter harus sudah dipasangkan (pairing) lewat pengaturan Bluetooth Android.
 * Bluetooth LE BELUM didukung: tiap adapter BLE memakai UUID layanan sendiri dan tidak boleh diasumsikan.
 */
@SuppressLint("MissingPermission")
class BluetoothSppDriver(private val adapterProvider: () -> BluetoothAdapter?) : AdapterDriver {
    override val id = "bt-classic-spp"
    override val displayName = "Bluetooth Classic (SPP)"

    override fun supports(descriptor: AdapterDescriptor): Boolean =
        descriptor.kind == TransportKind.BLUETOOTH_CLASSIC && descriptor.address != null

    override fun open(descriptor: AdapterDescriptor): Transport {
        val adapter = adapterProvider() ?: throw IOException("Perangkat ini tidak punya Bluetooth.")
        if (!adapter.isEnabled) throw IOException("Bluetooth mati. Nyalakan terlebih dahulu.")
        val address = descriptor.address ?: throw IOException("Alamat adapter tidak ada.")
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            throw IOException("Alamat Bluetooth tidak valid.")
        }
        // Aplikasi ini tidak pernah memulai discovery. Pembatalan hanya berjaga-jaga bila aplikasi lain sedang
        // mencari perangkat (discovery memperlambat koneksi). Di Android 12+ panggilan ini butuh izin
        // BLUETOOTH_SCAN yang sengaja tidak diminta, jadi SecurityException tidak boleh menggagalkan koneksi.
        try {
            adapter.cancelDiscovery()
        } catch (_: SecurityException) {
        }
        val socket = try {
            device.createRfcommSocketToServiceRecord(SPP_UUID)
        } catch (e: SecurityException) {
            throw IOException("Izin Bluetooth belum diberikan.")
        }
        try {
            socket.connect()
        } catch (e: IOException) {
            try { socket.close() } catch (_: IOException) {}
            throw IOException("Gagal terhubung ke ${descriptor.displayName}: ${e.message}")
        }
        return BluetoothSppTransport(descriptor, socket)
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}

private class BluetoothSppTransport(
    override val descriptor: AdapterDescriptor,
    private val socket: BluetoothSocket
) : Transport {
    private val input: InputStream = socket.inputStream
    private val output: OutputStream = socket.outputStream

    @Volatile
    private var closed = false

    override fun write(data: ByteArray) {
        if (closed) throw IOException("Koneksi sudah ditutup.")
        output.write(data)
        output.flush()
    }

    override fun read(buffer: ByteArray, timeoutMs: Int): Int {
        if (closed) return -1
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            if (closed) return -1
            val available = input.available()
            if (available > 0) return input.read(buffer, 0, minOf(available, buffer.size))
            if (System.currentTimeMillis() >= deadline) return 0
            try {
                Thread.sleep(10)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return 0
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            socket.close()
        } catch (_: IOException) {
        }
    }
}
