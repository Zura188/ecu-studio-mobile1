package com.ecustudio.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.ecustudio.mobile.AppViewModel

/**
 * Menjembatani permintaan ekspor dari ViewModel ke pemilih lokasi simpan sistem (Storage Access Framework).
 * Dipasang satu kali di MainScreen; semua layar cukup memanggil fungsi ekspor di ViewModel.
 *
 * MIME "application/octet-stream" dipilih agar sistem tidak menambah atau mengganti ekstensi
 * (.bin, .ecumap, .csv tetap sesuai nama yang diusulkan).
 */
@Composable
fun ExportHost(vm: AppViewModel) {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        vm.completeExport(uri)
    }

    val requested = vm.pendingExportName
    LaunchedEffect(requested) {
        if (requested != null) {
            val name = vm.consumePendingExportName()
            if (name != null) launcher.launch(name)
        }
    }
}
