@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ecustudio.core.files.EcuFileRecord
import com.ecustudio.core.files.FileOrigin
import com.ecustudio.mobile.AppViewModel
import com.ecustudio.mobile.FileDetail
import com.ecustudio.mobile.HexSource

@Composable
fun FilesScreen(vm: AppViewModel) {
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFile(uri)
    }
    val detail = vm.detail

    ScreenColumn {
        Panel("Backup & file ECU") {
            Dim(
                "Setiap file yang diimpor langsung disimpan sebagai backup original hanya-baca (nama = SHA-256 isinya). " +
                    "Semua pengeditan hanya terjadi pada salinan kerja."
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("Impor file ECU") }
                OutlinedButton(onClick = { vm.createSimulatedFile() }) { Text("Buat file SIMULASI") }
            }
        }

        if (vm.fileList.isEmpty()) {
            Panel { Dim("Belum ada file. Impor file ECU, atau buat file SIMULASI untuk mencoba alurnya.") }
        } else {
            for (rec in vm.fileList) {
                FileRow(rec, selected = rec.sha256 == vm.selectedSha) { vm.selectFile(rec.sha256) }
            }
        }

        if (detail != null) FileDetailPanels(vm, detail)
    }
}

@Composable
private fun FileRow(rec: EcuFileRecord, selected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    rec.displayName,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (rec.origin == FileOrigin.SIMULATION) Tag("SIMULASI", Ecu.Amber)
            }
            Dim("${fmtBytes(rec.sizeBytes)} · SHA-256 ${rec.sha256.take(12)}…")
        }
    }
}

@Composable
private fun FileDetailPanels(vm: AppViewModel, d: FileDetail) {
    val profile = vm.selectedProfile
    val rec = d.record
    val integrity = d.integrity

    Panel("Detail file") {
        KeyValue("Nama", rec.displayName)
        KeyValue("Ukuran", "${rec.sizeBytes} byte")
        KeyValue("SHA-256", rec.sha256)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (integrity.originalHealthy) Tag("ORIGINAL UTUH", Ecu.Green) else Tag("ORIGINAL RUSAK ATAU HILANG", Ecu.Red)
            if (rec.origin == FileOrigin.SIMULATION) Tag("SIMULASI", Ecu.Amber)
        }
        KeyValue(
            "Salinan kerja",
            when {
                !integrity.workingPresent -> "belum dibuat"
                integrity.workingDiffersFromOriginal -> "ada, berbeda dari original"
                else -> "ada, sama dengan original"
            }
        )
    }

    Panel("Kecocokan dengan profil") {
        Text(
            profile?.displayName ?: "Belum ada profil dipilih",
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        val check = d.check
        if (check == null) {
            Dim("Tidak bisa diperiksa: original rusak atau hilang.")
        } else {
            Dim("Diperiksa pada ${d.checkedSource}.")
            Text(check.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            if (check.editAllowed) Tag("EDIT DIIZINKAN", Ecu.Green) else Tag("EDIT TERKUNCI", Ecu.Amber)
        }
    }

    Panel("Aksi") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.createWorkingCopy() },
                enabled = integrity.originalHealthy && !integrity.workingPresent,
                modifier = Modifier.weight(1f)
            ) { Text("Buat salinan kerja") }
            OutlinedButton(
                onClick = { vm.restoreWorkingCopy() },
                enabled = integrity.originalHealthy && integrity.workingPresent,
                modifier = Modifier.weight(1f)
            ) { Text("Pulihkan") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { vm.exportOriginal() },
                enabled = integrity.originalHealthy,
                modifier = Modifier.weight(1f)
            ) { Text("Ekspor backup") }
            OutlinedButton(
                onClick = { vm.exportWorking() },
                enabled = integrity.workingPresent,
                modifier = Modifier.weight(1f)
            ) { Text("Ekspor kerja") }
        }
        Dim("Pulihkan = kembalikan salinan kerja ke isi original. Original tidak bisa diubah atau dihapus dari aplikasi.")
    }

    HexPanel(vm, d, integrity.workingPresent)

    if (d.check?.editAllowed == true) {
        ByteEditorPanel(vm, integrity.workingPresent)
    } else {
        Panel("Editor byte") {
            Text("TERKUNCI", color = Ecu.Amber, fontWeight = FontWeight.Bold)
            Dim(
                "Editor byte hanya aktif bila profil terverifikasi dipilih dan file lolos validasi ukuran serta checksum. " +
                    "Aplikasi tidak menebak format atau alamat ECU."
            )
        }
    }
}

@Composable
private fun HexPanel(vm: AppViewModel, d: FileDetail, workingPresent: Boolean) {
    var goto by remember { mutableStateOf("") }

    Panel("Pembaca hex") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = d.source == HexSource.ORIGINAL,
                onClick = { vm.updateHexSource(HexSource.ORIGINAL) },
                label = { Text("Original") }
            )
            FilterChip(
                selected = d.source == HexSource.WORKING,
                onClick = { vm.updateHexSource(HexSource.WORKING) },
                enabled = workingPresent,
                label = { Text("Salinan kerja") }
            )
        }
        Dim("Offset 0x${Integer.toHexString(d.offset).uppercase()} dari ${d.totalSize} byte")
        Text(
            d.hexText,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            softWrap = false,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.horizontalScroll(rememberScrollState())
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.hexMove(-256) }) { Text("◀ 256") }
            OutlinedButton(onClick = { vm.hexMove(256) }) { Text("256 ▶") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = goto,
                onValueChange = { goto = it },
                label = { Text("Ke offset (0x1F0 atau 496)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { vm.hexGoto(goto) }) { Text("Pergi") }
        }
    }
}

@Composable
private fun ByteEditorPanel(vm: AppViewModel, workingPresent: Boolean) {
    var offset by remember { mutableStateOf("") }
    var bytes by remember { mutableStateOf("") }

    Panel("Editor byte (salinan kerja)") {
        Dim(
            "File lolos validasi ukuran dan checksum profil. Byte ditulis ke salinan kerja; wilayah checksum tidak bisa " +
                "diedit manual dan dihitung ulang otomatis."
        )
        if (!workingPresent) Dim("Buat salinan kerja terlebih dahulu.")
        OutlinedTextField(
            value = offset,
            onValueChange = { offset = it },
            label = { Text("Offset (0x10 atau 16)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = bytes,
            onValueChange = { bytes = it },
            label = { Text("Byte hex (mis. 55 AA 10)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { vm.patchWorking(offset, bytes) }, enabled = workingPresent) {
            Text("Tulis ke salinan kerja")
        }
    }
}
