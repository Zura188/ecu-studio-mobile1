@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ecustudio.core.profile.EcuProfile
import com.ecustudio.core.profile.Feature
import com.ecustudio.core.profile.FeatureGate
import com.ecustudio.mobile.AppViewModel

private const val UNVERIFIED = "belum terverifikasi"

@Composable
fun EcuScreen(vm: AppViewModel) {
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    val registry = vm.registry
    val list = remember(registry, query) { registry.search(query) }

    ScreenColumn {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Cari profil") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { showAdd = true }) { Text("Tambah") }
        }
        Dim("${list.size} profil. Didukung penuh (minimal \"File terverifikasi\"): ${registry.supported().size}.")
        Dim(
            "Status naik hanya dengan bukti (hash dump atau log komunikasi). Semua Honda Vario di bawah ini " +
                "berstatus \"Belum didukung\" karena belum ada data ECU yang diverifikasi."
        )
        for (p in list) {
            ProfileCard(p, selected = p.id == vm.selectedProfileId, onSelect = { vm.selectProfile(p.id) })
        }
    }

    if (showAdd) {
        AddProfileDialog(
            onDismiss = { showAdd = false },
            onAdd = { m, mo, v ->
                vm.addProfile(m, mo, v)
                showAdd = false
            }
        )
    }
}

@Composable
private fun ProfileCard(p: EcuProfile, selected: Boolean, onSelect: () -> Unit) {
    var expanded by remember(p.id) { mutableStateOf(false) }

    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    p.displayName,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag(p.status.label, statusColor(p.status))
                    if (selected) Tag("TERPILIH", Ecu.Amber)
                }
            }
            if (selected) {
                OutlinedButton(onClick = onSelect, enabled = false) { Text("Dipilih") }
            } else {
                Button(onClick = onSelect) { Text("Pilih") }
            }
        }
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Sembunyikan detail" else "Lihat detail")
        }
        if (expanded) ProfileDetails(p)
    }
}

@Composable
private fun ProfileDetails(p: EcuProfile) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KeyValue("Tahun", p.years ?: UNVERIFIED)
        KeyValue("Tipe ECU", p.ecuType ?: UNVERIFIED)
        KeyValue("No. part", p.partNumber ?: UNVERIFIED)
        KeyValue("Protokol", p.protocol ?: UNVERIFIED)
        KeyValue("Format file", p.fileFormat ?: UNVERIFIED)
        KeyValue("Ukuran file", p.expectedFileSize?.let { "$it byte" } ?: UNVERIFIED)
        KeyValue("Checksum", p.checksum?.let { "terdefinisi (${it.algorithm.name})" } ?: UNVERIFIED)
        p.notes?.let { Dim(it) }

        Text(
            "Kunci fitur untuk profil ini",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp)
        )
        for (f in Feature.entries) {
            val gate = FeatureGate.check(p, f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag(if (gate.allowed) "BOLEH" else "KUNCI", if (gate.allowed) Ecu.Green else Ecu.Amber)
                Column(Modifier.weight(1f)) {
                    Text(f.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    if (!gate.allowed) Dim(gate.reason)
                }
            }
        }

        Text(
            "Catatan verifikasi",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp)
        )
        if (p.verifications.isEmpty()) {
            Dim("Belum ada catatan verifikasi.")
        } else {
            for (v in p.verifications) {
                Dim("${v.level.label}: ${v.verifiedBy}, ${v.dateIso}. ${v.note}")
            }
        }
    }
}

@Composable
private fun AddProfileDialog(onDismiss: () -> Unit, onAdd: (String, String, String) -> Unit) {
    var maker by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var variant by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah profil ECU") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Dim(
                    "Untuk merek atau model lain. Profil baru selalu mulai dari \"Belum didukung\" tanpa data teknis; " +
                        "tidak ada protokol atau alamat memori yang diisi otomatis."
                )
                OutlinedTextField(
                    value = maker, onValueChange = { maker = it }, label = { Text("Pabrikan (mis. Yamaha)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model, onValueChange = { model = it }, label = { Text("Model") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = variant, onValueChange = { variant = it }, label = { Text("Varian (opsional)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(maker, model, variant) },
                enabled = maker.isNotBlank() && model.isNotBlank()
            ) { Text("Tambah") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
