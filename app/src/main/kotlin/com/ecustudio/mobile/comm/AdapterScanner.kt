package com.ecustudio.mobile.comm

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.ecustudio.core.comm.AdapterDescriptor
import com.ecustudio.core.comm.TransportKind

/** Daftar adapter yang terlihat oleh sistem, beserta status izin dan ketersediaan driver. */
data class AdapterEntry(
    val descriptor: AdapterDescriptor,
    val driverAvailable: Boolean,
    val permissionGranted: Boolean,
    val note: String
)

class AdapterScanner(
    private val usbManager: UsbManager?,
    private val bluetoothAdapter: BluetoothAdapter?
) {
    fun usbDevices(): List<Pair<UsbDevice, AdapterEntry>> {
        val manager = usbManager ?: return emptyList()
        return manager.deviceList.values.map { device ->
            val cdc = CdcAcm.find(device) != null
            val granted = manager.hasPermission(device)
            val name = listOfNotNull(device.manufacturerName, device.productName)
                .joinToString(" ").ifBlank { "Perangkat USB" }
            val descriptor = AdapterDescriptor(
                kind = TransportKind.USB_HOST,
                id = device.deviceName,
                displayName = name,
                usbVendorId = device.vendorId,
                usbProductId = device.productId
            )
            val note = when {
                !cdc -> "Driver belum tersedia (bukan CDC-ACM standar)"
                !granted -> "Izin USB belum diberikan"
                else -> "Siap dihubungkan"
            }
            device to AdapterEntry(descriptor, cdc, granted, note)
        }
    }

    /** Hanya perangkat yang sudah dipasangkan. Butuh izin BLUETOOTH_CONNECT di Android 12+. */
    @SuppressLint("MissingPermission")
    fun bondedBluetooth(): Result<List<AdapterEntry>> {
        val adapter = bluetoothAdapter ?: return Result.failure(IllegalStateException("Perangkat ini tidak punya Bluetooth."))
        return try {
            Result.success(adapter.bondedDevices.map { d ->
                val descriptor = AdapterDescriptor(
                    kind = TransportKind.BLUETOOTH_CLASSIC,
                    id = d.address,
                    displayName = d.name ?: d.address,
                    address = d.address
                )
                AdapterEntry(descriptor, true, true, "Bluetooth Classic (SPP) — ${d.address}")
            })
        } catch (e: SecurityException) {
            Result.failure(e)
        }
    }
}
