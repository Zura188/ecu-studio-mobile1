@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ecustudio.core.comm.SessionMode
import com.ecustudio.core.profile.Feature
import com.ecustudio.core.profile.FeatureGate
import com.ecustudio.mobile.AppViewModel
import com.ecustudio.mobile.comm.AdapterEntry
import java.util.Locale

@Composable
fun ConnectionScreen(vm: AppViewModel) {
    val mode = vm.connState.mode
    val busy = vm.busy
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.refreshAdapters()
        if (!granted) vm.say("Izin Bluetooth ditolak; daftar adapter tidak bisa ditampilkan.")
    }

    LaunchedEffect(Unit) { vm.refreshAdapters() }

    ScreenColumn {
        ModeBanner(vm.connState)

        Panel("Sesi") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.startSimulation() },
                    enabled = mode == SessionMode.NONE && !busy,
                    modifier = Modifier.weight(1f)
                ) { Text("Mulai SIMULASI") }
                OutlinedButton(
                    onClick = { vm.disconnect() },
                    enabled = mode != SessionMode.NONE && !busy,
                    modifier = Modifier.weight(1f)
                ) { Text("Putuskan") }
            }
            OutlinedButton(
                onClick = { vm.reconnectLast() },
                enabled = vm.canReconnect && !busy
            ) { Text("Sambungkan ulang adapter terakhir") }
            Dim("Mode SIMULASI dan koneksi adapter tidak bisa aktif bersamaan; keduanya selalu ditandai berbeda.")
            if (busy) Dim("Memproses…")
        }

        Panel("USB OTG") {
            if (!vm.hasUsbHost) Dim("Perangkat ini tidak melaporkan dukungan USB host (OTG).")
            Dim(
                "Driver tersedia: adapter yang tampil sebagai CDC-ACM standar. Adapter berchip FTDI, CH34x, atau CP210x " +
                    "belum didukung dan akan ditandai di daftar."
            )
            OutlinedTextField(
                value = vm.baudText,
                onValueChange = { vm.baudText = it },
                label = { Text("Baud rate jalur serial USB") },
                supportingText = { Text("Hanya untuk jalur ke adapter. Bukan klaim tentang protokol atau kecepatan ECU.") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            if (vm.usbEntries.isEmpty()) {
                Dim("Tidak ada perangkat USB terdeteksi. Sambungkan adapter lewat kabel OTG lalu tekan Segarkan.")
            }
            for ((device, entry) in vm.usbEntries) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                AdapterRow(
                    entry = entry,
                    busy = busy,
                    connectable = mode == SessionMode.NONE,
                    onRequestPermission = { vm.requestUsbPermission(device) },
                    onConnect = { vm.connectAdapter(entry.descriptor) }
                )
            }
            OutlinedButton(onClick = { vm.refreshAdapters() }) { Text("Segarkan") }
        }

        Panel("Bluetooth") {
            if (!vm.hasBluetooth) {
                Dim("Perangkat ini tidak punya Bluetooth.")
            } else if (!vm.btPermission) {
                Dim("Untuk menampilkan adapter yang sudah dipasangkan, aplikasi butuh izin Bluetooth.")
                Button(onClick = { btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) }) { Text("Beri izin Bluetooth") }
            } else {
                Dim(
                    "Bluetooth Classic (SPP): pasangkan adapter lebih dulu di pengaturan Bluetooth Android, lalu pilih di sini. " +
                        "Bluetooth LE belum didukung karena tiap adapter BLE memakai UUID layanan sendiri."
                )
                vm.btError?.let { Text(it, color = Ecu.Red, style = MaterialTheme.typography.bodySmall) }
                if (vm.btEntries.isEmpty() && vm.btError == null) {
                    Dim("Belum ada perangkat Bluetooth yang dipasangkan.")
                }
                for (entry in vm.btEntries) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    AdapterRow(
                        entry = entry,
                        busy = busy,
                        connectable = mode == SessionMode.NONE,
                        onRequestPermission = {},
                        onConnect = { vm.connectAdapter(entry.descriptor) }
                    )
                }
                OutlinedButton(onClick = { vm.refreshAdapters() }) { Text("Segarkan") }
            }
        }

        if (mode == SessionMode.ADAPTER_LINK_ONLY || mode == SessionMode.ECU_REAL) {
            Panel("Pantau byte masuk (hanya-baca)") {
                Dim(
                    "Menampilkan byte mentah yang diterima dari adapter, untuk memeriksa jalur. " +
                        "Aplikasi ini tidak punya fungsi kirim data bebas ke adapter."
                )
                Text(
                    vm.rxText.ifEmpty { "(belum ada data masuk)" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                )
                OutlinedButton(onClick = { vm.clearRx() }) { Text("Bersihkan") }
            }
        }

        CommLogPanel(vm)

        Panel("Hubungkan ke ECU") {
            val profile = vm.selectedProfile
            val gate = FeatureGate.check(profile, Feature.HW_READ)
            Text(
                profile?.displayName ?: "Belum ada profil dipilih",
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!gate.allowed) Dim(gate.reason)
            Dim(
                "Protocol adapter terverifikasi yang terpasang: 0. Komunikasi ke ECU hanya dibuka bila profil sudah " +
                    "\"Baca hardware terverifikasi\" dan protocol adapter-nya ada. Jalur adapter yang terbuka BUKAN berarti ECU terhubung."
            )
            Button(
                onClick = { vm.attachEcu() },
                enabled = mode == SessionMode.ADAPTER_LINK_ONLY && !busy
            ) { Text("Hubungkan ke ECU (profil terpilih)") }
        }
    }
}

@Composable
private fun AdapterRow(
    entry: AdapterEntry,
    busy: Boolean,
    connectable: Boolean,
    onRequestPermission: () -> Unit,
    onConnect: () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                entry.descriptor.displayName,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Tag(entry.descriptor.kind.label, Ecu.Cyan)
        }
        val usb = entry.descriptor.usbVendorId
        if (usb != null) {
            Dim(
                "VID:PID " + String.format(Locale.ROOT, "%04X:%04X", usb, entry.descriptor.usbProductId ?: 0)
            )
        }
        Dim(entry.note)
        if (entry.driverAvailable) {
            if (!entry.permissionGranted) {
                OutlinedButton(onClick = onRequestPermission) { Text("Minta izin USB") }
            } else {
                Button(onClick = onConnect, enabled = connectable && !busy) { Text("Hubungkan adapter") }
            }
        }
    }
}

@Composable
private fun CommLogPanel(vm: AppViewModel) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.commRev
    val events = vm.commLog.events
    val fmt = remember { java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT) }
    Panel("Log komunikasi (${events.size})") {
        Dim(
            "Kejadian jalur adapter: izin, koneksi, putus, dan error baca. Tidak memuat data ECU " +
                "karena belum ada protokol ECU yang diimplementasikan."
        )
        if (events.isEmpty()) {
            Dim("Belum ada kejadian.")
        } else {
            for (e in events.takeLast(12).reversed()) {
                Text(
                    "${fmt.format(java.util.Date(e.timeMs))} ${e.level.label} ${e.message}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = when (e.level) {
                        com.ecustudio.core.comm.CommLevel.ERROR -> Ecu.Red
                        com.ecustudio.core.comm.CommLevel.WARN -> Ecu.Amber
                        com.ecustudio.core.comm.CommLevel.INFO -> MaterialTheme.colorScheme.onSurface
                    }
                )
            }
            if (events.size > 12) Dim("Menampilkan 12 kejadian terbaru; ekspor untuk semuanya.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.exportCommLog() }, enabled = events.isNotEmpty()) { Text("Ekspor") }
            OutlinedButton(onClick = { vm.clearCommLog() }, enabled = events.isNotEmpty()) { Text("Bersihkan") }
        }
    }
}
