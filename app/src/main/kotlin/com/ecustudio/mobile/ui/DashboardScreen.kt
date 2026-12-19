@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.mobile.AppViewModel
import com.ecustudio.mobile.Route

@Composable
private fun RowScope.Tile(title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.weight(1f).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Dim(subtitle)
        }
    }
}

@Composable
fun DashboardScreen(vm: AppViewModel) {
    val profile = vm.selectedProfile
    val registry = vm.registry

    ScreenColumn {
        ModeBanner(vm.connState)

        Panel("Profil ECU aktif") {
            if (profile == null) {
                Text("Belum ada profil dipilih.", color = MaterialTheme.colorScheme.onSurface)
                Dim("Pilih profil agar status kompatibilitas dan kunci fitur dapat dihitung.")
            } else {
                Text(
                    profile.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tag(profile.status.label, statusColor(profile.status))
                }
                if (profile.status.level < CompatibilityStatus.FILE_VERIFIED.level) {
                    Dim(
                        "Belum ada data teknis terverifikasi untuk ECU ini (tipe, protokol, format file, checksum). " +
                            "Edit file ECU dan komunikasi ECU terkunci sampai ada bukti verifikasi."
                    )
                }
            }
            Button(onClick = { vm.route = Route.ECU }) {
                Text(if (profile == null) "Pilih profil" else "Ganti profil")
            }
        }

        Panel("Menu") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("Mapping", "Fuel · Ignition · AFR · 2D/3D") { vm.route = Route.MAPPING }
                Tile("Idle Tuning", "Kurva target idle") { vm.route = Route.IDLE }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("File ECU", "Backup · hex · salinan kerja") { vm.route = Route.FILES }
                Tile("Live & Log", "Data langsung · CSV") { vm.route = Route.LIVE }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("RPM Tester", "Tachometer · SIMULASI") { vm.route = Route.RPM }
                Tile("Koneksi", "USB OTG · Bluetooth") { vm.route = Route.CONNECTION }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("Analisis Log", "Putar ulang · bandingkan") { vm.route = Route.ANALYSIS }
                Tile("Database ECU", "Profil · verifikasi") { vm.route = Route.ECU }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("Status Fitur", "Apa yang sudah jalan") { vm.route = Route.FEATURES }
                Spacer(Modifier.weight(1f))
            }
        }

        Panel("Ringkasan") {
            KeyValue("Profil ECU", "${registry.all().size} (didukung penuh: ${registry.supported().size})")
            KeyValue("File ECU", "${vm.fileList.size}")
            KeyValue("Mapping tersimpan", "${vm.savedMaps.size}")
            KeyValue("File log", "${vm.logFiles.size}")
        }

        Panel("Peringatan keselamatan") {
            Text(
                "Mengubah pemetaan ECU dapat menyebabkan knocking/detonasi, overheating, dan kerusakan mesin, " +
                    "serta dapat memengaruhi emisi dan garansi. Aplikasi ini hanya alat bantu: ia tidak menjamin " +
                    "keamanan mesin, dan peringatan di dalamnya adalah heuristik umum, bukan batas pabrikan.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Dim("Selalu simpan backup ECU original dan uji perubahan secara bertahap di lingkungan terkendali.")
        }
    }
}
